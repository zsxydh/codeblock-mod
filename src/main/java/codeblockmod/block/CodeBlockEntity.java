/*
 * Copyright (C) 2026 zsxydh
 * 
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 * 
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 * 
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package codeblockmod.block;

import codeblockmod.CodeBlockMod;
import codeblockmod.api.CodeBlockProgram;
import codeblockmod.loader.ProgramLoader;
import codeblockmod.util.CodeBlockPaths;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

public class CodeBlockEntity extends BlockEntity {
    private String blockId = null;
    private final int[] out = new int[6];
    private CodeBlockProgram program = null;
    private volatile boolean error = false;
    private volatile String status = "";
    private long lastLoadedMtime = -1;
    private long tickCount = 0;
    private int reloadTimer = 0;
    /** 防止同一 tick 内重复执行 / 邻居更新导致递归重入。 */
    private long lastRunTick = -1;
    /** 邻居变化去抖：红石信号经红石粉逐 tick 传播，一次拉杆翻转会触发一串 neighborChanged。
     *  lastEventTick 记录最近一次邻居变化所在 tick；pendingRerun 标记「有待运行」。
     *  主线程 tick 里：自最近一次邻居变化起冷却 RERUN_COOLDOWN 个 tick（信号已稳定）后才跑一次程序，
     *  避免「无循环程序被当成运行很多次」。无循环 = 一次翻转跑一次，且读到的是稳定值。 */
    private long lastEventTick = -100;
    private boolean pendingRerun = false;
    private static final int RERUN_COOLDOWN = 4; // ~200ms，覆盖红石传播稳定时间
    // 开服/区块载入后置 true，首个服务端 tick 才真正编译加载一次程序（延后于地形加载阶段，
    // 避免在 setLevel 地形生成期同步编译卡死主线程）。加载后清零，之后只扫 mtime 等文件变更。
    private boolean pendingInitialLoad = true;
    private final EntityContext context = new EntityContext(this);

    // ===== 暂停/继续（单次有效，不存 NBT，重进存档恢复运行）=====
    // 用户在改名界面点「暂停」→ paused=true：跳过程序执行 + 命令执行 + 程序重载，
    // 中断当前后台任务并清零红石输出（让方块"安静"）。重新进存档后 paused 自动回 false。
    private boolean paused = false;

    // ===== B 命令功能（类命令方块：命令与代码合一）=====
    // 命令方块式命令能力：可填一条 MC 命令，按模式(脉冲/重复)与供电/始终激活触发执行，
    // 与用户图形化程序并存——程序仍按原有「手动运行/检测到更改」时机跑，命令按命令方块语义跑。
    private String command = "";          // 要执行的命令（可省略前缀 /）
    private boolean autoExec = false;     // Always Active：无需红石也每 tick 触发（repeat 模式）
    private int cmdMode = 0;               // 0=impulse（脉冲，红石上升沿执行一次）/ 1=repeat（每 tick）
    // V3.44 Remote transfer
    private String remoteId = "";
    private String remotePair = "";
    private int remoteFace = -1;
    private boolean wasCmdPowered = false; // 上升沿检测：上一 tick 是否已供电
    private String lastOutput = "";        // 上次命令输出（仅记录，未在 UI 展示）
    private boolean trackOutput = true;    // 是否记录上次输出

    // ===== C2 钻石镐挖 30 秒「消失」=====
    // 因方块 strength(-1) 不可破坏，原版破坏进度不可用，故自管计时：
    // 玩家持钻石镐对准本方块持续满 600 tick(30s) → 隐藏（移除方块，但程序文件与配置不动）。
    private UUID miningPlayer = null;      // 正在挖本方块的玩家（左键攻击时登记）
    private int mineProgress = 0;          // 已持续挖掘的 tick 数
    private static final int MINE_TICKS = 600; // 30 秒 = 600 tick

    // ===== C3 幽灵回归：隐藏后等所有人视线离开才还原 =====
    // 隐藏时方块被 setBlock(air)，方块实体随之 setRemoved 从 ACTIVE 移除；
    // 但还原数据（位置/维度/blockId/命令配置）保存在 PENDING_RESTORE 静态映射里，
    // 由 tickAll → tickHiddenRestores 在服务端每 tick 检查「是否仍有任何玩家能看见原空位」：
    // 全部玩家都看不见 → 还原方块 + 授予成就「你被骗了」。一直盯着看就一直不回来。
    static final class HiddenState {
        final ResourceKey<Level> dim;
        final BlockPos pos;
        final boolean active;
        final String blockId;
        final String command;
        final boolean autoExec;
        final int cmdMode;
        HiddenState(ResourceKey<Level> dim, BlockPos pos, boolean active, String blockId,
                    String command, boolean autoExec, int cmdMode) {
            this.dim = dim; this.pos = pos; this.active = active; this.blockId = blockId;
            this.command = command; this.autoExec = autoExec; this.cmdMode = cmdMode;
        }
    }
    private static final Map<String, HiddenState> PENDING_RESTORE = new ConcurrentHashMap<>();
    /** 视锥可见性判定的半锥角余弦（约 53°，匹配 MC 默认视野内的「看得见」）。 */
    private static final double VIEW_DOT = 0.55;
    /** 视线判定最大距离（超出即视为看不见，触发还原）。 */
    private static final double VIEW_DIST = 64.0;

    // ===== 用户脚本在独立后台线程执行，绝不阻塞服务端主线程 =====
    // 主线程每 tick 只做「调度」（提交任务），实际 program.onTick(ctx, tick) 在守护线程跑。
    // 这样即使用户写了死循环 / Thread.sleep(1000秒)，被拖慢的也只是某个后台线程，
    // 挖方块、方块更新、红石重算等主线程逻辑照常进行，游戏无需退出重进。
    // 世界操作（读/写红石、发包、放音）一律由 EntityContext 通过 server.execute 回主线程执行。
    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "CodeBlock-UserScript");
        t.setDaemon(true);
        return t;
    });
    /** 当前是否有后台任务在跑（CAS 防同一方块并发提交）。 */
    private final AtomicBoolean running = new AtomicBoolean(false);
    /** 被看门狗终止后，暂停自动运行，直到 reload 程序才重置（防纯死循环线程无限累积占满核心）。 */
    private volatile boolean terminated = false;
    /** 看门狗去重：已对「长期未让出 CPU」打过 WARN 则不再重复打。 */
    private boolean slowWarned = false;
    /** 重入保护：externalInput 内部触发局部红石重算会回调 neighborChanged→rerunProgram，
     *  此时应直接跳过，避免递归风暴。 */
    private volatile boolean measuring = false;
    /** 当前后台任务所在线程（供看门狗中断）。 */
    private volatile Thread taskThread = null;
    /** 当前 Future（供看门狗取消）。 */
    private volatile Future<?> currentTask = null;
    /** 单次 onTick 执行超过此毫秒数视为卡死/死循环，强制中断。 */
    private static final long WATCHDOG_MS = 10000L;

    // 所有已加载的方块实体（用于服务端每 tick 统一驱动）。setRemoved 时移除，避免泄漏。
    private static final Set<CodeBlockEntity> ACTIVE = ConcurrentHashMap.newKeySet();

    public CodeBlockEntity(BlockPos pos, BlockState state) {
        super(CodeBlockMod.CODE_BLOCK_ENTITY, pos, state);
        ACTIVE.add(this);
    }

    public int getOutput(Direction d) {
        return out[d.ordinal()];
    }

    public void setOutput(Direction d, int v) {
        out[d.ordinal()] = Math.max(0, Math.min(15, v));
    }

    public String getBlockId() {
        return blockId == null ? "" : blockId;
    }

    public boolean isError() {
        return error;
    }

    public String getStatus() {
        return status;
    }

    public void ensureId() {
        if (blockId == null) {
            blockId = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
            setChanged();
            // 立刻广播给客户端：游戏内 Blockly 编辑器靠 BlockId 找到对应的程序文件
            Level lvl = getLevel();
            if (lvl != null && !lvl.isClientSide()) {
                lvl.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), Block.UPDATE_ALL);
            }
        }
    }

    /** 按名字（即文件键）在所有已加载方块实体中查找（改名时用）。 */
    public static CodeBlockEntity findById(String id) {
        if (id == null) return null;
        for (CodeBlockEntity e : ACTIVE) {
            if (e.getLevel() != null && !e.getLevel().isClientSide() && id.equals(e.blockId)) return e;
        }
        return null;
    }

    // ===== B 命令功能：getters/setters（编辑器通过 LocalServer 调用）=====

    public String getCommand() { return command == null ? "" : command; }
    public boolean isAutoExec() { return autoExec; }
    public int getCmdMode() { return cmdMode; }
    // V3.44 Remote transfer
    public String getRemoteId() { return remoteId; }
    public void setRemoteId(String id) { this.remoteId = id; }
    public String getRemotePair() { return remotePair; }
    public void setRemotePair(String id) { this.remotePair = id; }
    public int getRemoteFace() { return remoteFace; }
    public void setRemoteFace(int face) { this.remoteFace = face; }
    public String getLastOutput() { return lastOutput == null ? "" : lastOutput; }

    /** 编辑器保存命令配置：命令文本 + 模式(0脉冲/1重复) + 是否始终激活。 */
    public void setCommandConfig(String cmd, int mode, boolean auto) {
        this.command = cmd == null ? "" : cmd.trim();
        this.cmdMode = (mode == 1) ? 1 : 0;
        this.autoExec = auto;
        this.wasCmdPowered = false;
        setChanged();
    }

    /**
     * 命令方块式执行：构造权限等级 2 的命令源（命令方块权限），位置=方块中心，
     * 调 server.getCommands().performCommand。必须由服务端主线程调用（serverTick 内调用）。
     * 失败/无权限均安全吞掉，仅把输出存入 lastOutput。
     */
    private void executeCommandNow(String rawCmd) {
        Level lvl = getLevel();
        if (lvl == null || lvl.isClientSide() || !(lvl instanceof ServerLevel sl)) return;
        MinecraftServer server = sl.getServer();
        if (server == null) return;
        String cmd = rawCmd;
        if (cmd == null) return;
        cmd = cmd.trim();
        if (cmd.isEmpty()) return;
        if (cmd.startsWith("/")) cmd = cmd.substring(1);
        try {
            CommandSourceStack source = server.createCommandSourceStack()
                    .withPosition(Vec3.atCenterOf(getBlockPos()))
                    .withLevel(sl);
            int result = server.getCommands().getDispatcher().execute(cmd, source);
            if (trackOutput) lastOutput = (result >= 0 ? "成功(" + result + ")" : "失败");
        } catch (Throwable t) {
            if (trackOutput) lastOutput = "错误: " + t.getMessage();
        }
    }

    /** 每 tick 的命令触发判定：脉冲=红石上升沿执行一次；重复=供电或始终激活时每 tick 执行。 */
    private void tickCommand() {
        if (command == null || command.isEmpty()) return;
        Level lvl = getLevel();
        if (lvl == null || lvl.isClientSide()) return;
        boolean powered = lvl.hasNeighborSignal(getBlockPos());
        if (cmdMode == 1) {
            // 重复：始终激活或被供电时每 tick 执行
            if (autoExec || powered) executeCommandNow(command);
        } else {
            // 脉冲：仅上升沿执行一次
            if (powered && !wasCmdPowered) executeCommandNow(command);
        }
        wasCmdPowered = powered;
    }

    // ===== C2 钻石镐挖掘计时 =====

    /** 玩家左键攻击本方块时由 AttackBlockCallback 登记「正在挖掘」。 */
    public void startMining(ServerPlayer player) {
        if (player == null) return;
        ItemStack hand = player.getMainHandItem();
        if (!hand.is(Items.DIAMOND_PICKAXE)) return;   // 必须钻石镐
        miningPlayer = player.getUUID();
        // 不清零 mineProgress：允许玩家短暂松开后继续累计（30s 总时长内）
    }

    /**
     * 每 tick 校验登记的挖掘玩家是否仍「对准本方块且手持钻石镐」。
     * 因方块不可破坏，原版无破坏进度事件，故用「视线对准 + 钻石镐」作为「仍在挖」的代理判定。
     * 持续满 600 tick(30s) 触发 hide()；玩家走开/换工具则清零。
     */
    private void tickMining() {
        if (miningPlayer == null) return;
        Level lvl = getLevel();
        if (lvl == null || lvl.isClientSide()) { miningPlayer = null; mineProgress = 0; return; }
        MinecraftServer server = lvl.getServer();
        if (server == null) return;
        ServerPlayer p = server.getPlayerList().getPlayer(miningPlayer);
        if (p == null || p.isRemoved() || !p.isAlive()) { miningPlayer = null; mineProgress = 0; return; }
        // 跨维度/超出距离视为已离开
        if (p.level().dimension() != lvl.dimension() || !p.level().equals(lvl)) {
            miningPlayer = null; mineProgress = 0; return;
        }
        if (!isPlayerMiningThis(p)) {
            miningPlayer = null; mineProgress = 0; return;
        }
        mineProgress++;
        if (mineProgress >= MINE_TICKS) {
            hide(p);
            miningPlayer = null;
            mineProgress = 0;
        }
    }

    /** 代理判定：玩家手持钻石镐且视线对准本方块（距离在挖掘范围内）。 */
    private boolean isPlayerMiningThis(ServerPlayer p) {
        ItemStack hand = p.getMainHandItem();
        if (!hand.is(Items.DIAMOND_PICKAXE)) return false;
        Vec3 eye = p.getEyePosition(1.0f);
        Vec3 center = Vec3.atCenterOf(getBlockPos());
        double dist = eye.distanceTo(center);
        if (dist > 6.0) return false;   // 超出挖掘距离
        if (dist < 0.5) return true;    // 紧贴方块
        Vec3 look = p.getLookAngle();
        double dot = look.dot(center.subtract(eye).normalize());
        return dot > 0.95;   // 准星大致对准（窄锥，模拟「正在挖这个方块」）
    }

    // ===== C3 隐藏 / 幽灵回归 =====

    /** 挖满 30s：把方块从世界移除（air），但配置存进 PENDING_RESTORE，程序文件不动。 */
    private void hide(ServerPlayer miner) {
        Level lvl = getLevel();
        if (lvl == null || lvl.isClientSide()) return;
        interruptTask();
        boolean active = program != null && !error;
        HiddenState hs = new HiddenState(lvl.dimension(), getBlockPos(),
                active, getBlockId(), getCommand(), isAutoExec(), getCmdMode());
        PENDING_RESTORE.put(restoreKey(hs.dim, hs.pos), hs);
        lvl.removeBlock(getBlockPos(), false);   // setBlock(air) → 触发 setRemoved（从 ACTIVE 移除）
        if (miner != null) {
            miner.sendSystemMessage(Component.translatable("codeblockmod.msg.trick_dug"));
        }
    }

    /** 维度+位置组合键，避免不同维度同坐标碰撞。 */
    private static String restoreKey(ResourceKey<Level> dim, BlockPos pos) {
        return (dim != null ? dim.toString() : "?") + "@" + pos;
    }

    /** 服务端每 tick 检查所有隐藏方块：当没有任何玩家能看见原空位时还原。 */
    private static void tickHiddenRestores(MinecraftServer server) {
        if (PENDING_RESTORE.isEmpty()) return;
        for (HiddenState hs : PENDING_RESTORE.values().toArray(new HiddenState[0])) {
            ServerLevel sl = server.getLevel(hs.dim);
            if (sl == null) continue;
            boolean anySeeing = false;
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (p.level().dimension() != hs.dim) continue;
                if (playerCanSee(p, hs.pos)) { anySeeing = true; break; }
            }
            if (!anySeeing) {
                restoreHidden(sl, hs);
            }
        }
    }

    /** 玩家是否能在视野内看见某方块位置（视锥半锥角 + 距离 + 简单遮挡近似）。 */
    private static boolean playerCanSee(ServerPlayer p, BlockPos pos) {
        Vec3 eye = p.getEyePosition(1.0f);
        Vec3 center = Vec3.atCenterOf(pos);
        double dist = eye.distanceTo(center);
        if (dist > VIEW_DIST) return false;       // 超出可见距离
        if (dist < 1.5) return true;              // 紧挨着，默认看得见
        Vec3 look = p.getLookAngle();
        double dot = look.dot(center.subtract(eye).normalize());
        return dot > VIEW_DOT;                   // 在视锥半锥角内
    }

    /** 还原：把代码方块放回原位、恢复配置、授予成就、广播提示。 */
    private static void restoreHidden(ServerLevel sl, HiddenState hs) {
        PENDING_RESTORE.remove(restoreKey(hs.dim, hs.pos));
        BlockState st = CodeBlockMod.CODE_BLOCK.defaultBlockState().setValue(CodeBlock.ACTIVE, hs.active);
        sl.setBlock(hs.pos, st, Block.UPDATE_ALL);
        if (sl.getBlockEntity(hs.pos) instanceof CodeBlockEntity cbe) {
            // 恢复配置：blockId 与命令。程序文件仍在磁盘原处（未改名/未删）。
            cbe.restoreHiddenState(hs);
        }
        Component msg = Component.translatable("codeblockmod.msg.why");
        // 向附近玩家广播提示并授予成就「你被骗了」
        for (ServerPlayer p : sl.getServer().getPlayerList().getPlayers()) {
            if (p.level().dimension() != hs.dim) continue;
            if (p.position().distanceTo(Vec3.atCenterOf(hs.pos)) <= 64.0) {
                p.sendSystemMessage(msg);
            }
            awardTrick(p, sl.getServer());
        }
    }

    /** 隐藏还原后恢复字段（blockId/命令配置），程序文件保持不动。 */
    private void restoreHiddenState(HiddenState hs) {
        this.blockId = hs.blockId;
        this.command = hs.command == null ? "" : hs.command;
        this.autoExec = hs.autoExec;
        this.cmdMode = hs.cmdMode;
        this.pendingInitialLoad = true;  // 还原后下一 tick 自动重新加载程序
        setChanged();
    }

    /** 授予成就「你被骗了」（impossible 触发器靠 award 直接完成）+ 延迟 0.5 秒打开 B 站参考视频。 */
    private static void awardTrick(ServerPlayer p, MinecraftServer server) {
        try {
            AdvancementHolder holder = server.getAdvancements().get(
                    Identifier.fromNamespaceAndPath(CodeBlockMod.MOD_ID, "trick"));
            if (holder != null) {
                p.getAdvancements().award(holder, "tricked");
            }
        } catch (Throwable ignored) {
            // 成就系统不可用时不影响还原
        }
        // 等 0.5 秒让玩家看到「吗？」后再弹网页
        new Thread(() -> {
            try { Thread.sleep(500); } catch (InterruptedException ignored) {}
            openTrickVideo();
        }, "trick-video").start();
    }

    /** 用 ProcessBuilder 调系统浏览器打开「你被骗了」参考视频（单人游戏，服务端可直接启动进程）。 */
    private static void openTrickVideo() {
        String url = "https://www.bilibili.com/video/BV1UT42167xb/";
        try {
            String os = System.getProperty("os.name", "").toLowerCase();
            if (os.contains("win")) {
                new ProcessBuilder("cmd", "/c", "start", "", url).start();
            } else if (os.contains("mac") || os.contains("darwin")) {
                new ProcessBuilder("open", url).start();
            } else {
                new ProcessBuilder("xdg-open", url).start();
            }
        } catch (Throwable ignored) {
            // 浏览器打开失败不影响游戏
        }
    }

    /**
     * 改名：把方块的"名字"（即程序文件键）改为 newName，并同步重命名磁盘上的程序文件。
     * - 名字约束：仅字母/数字/下划线/中文；为空或与当前相同则忽略；与别的方块重名则忽略（防覆盖）。
     * - .java：改写内部的 `public class CB_<old>` 为 `CB_<new>` 再重命名（Java 要求类名=文件名）。
     * - .codescript / .blocks / .cmdprog.json：直接重命名。
     * - .class（含内部类 $）：删除陈旧的（下次保存/编译会重新生成），避免类名与文件名不符导致加载失败。
     * 最后写 NBT 并广播，使游戏内编辑器按新 id 重新定位程序。
     */
    public void setBlockName(String newName) {
        if (newName == null || newName.isBlank()) return;
        String safe = newName.replaceAll("[^\\w\\u4e00-\\u9fff]", "_");
        if (safe.isEmpty() || safe.equals(blockId)) return;
        // 重名检查：别的方块已用此名则拒绝
        for (CodeBlockEntity e : ACTIVE) {
            if (e != this && safe.equals(e.blockId)) return;
        }
        Path dir = CodeBlockPaths.programsDir();
        String old = blockId;
        // .java：改写类名后重命名
        Path javaOld = dir.resolve("CB_" + old + ".java");
        if (Files.exists(javaOld)) {
            try {
                String src = Files.readString(javaOld, StandardCharsets.UTF_8);
                src = src.replace("public class CB_" + old, "public class CB_" + safe);
                Path javaNew = dir.resolve("CB_" + safe + ".java");
                Files.writeString(javaNew, src, StandardCharsets.UTF_8);
                Files.delete(javaOld);
            } catch (IOException ignored) {
            }
        }
        // .codescript / .blocks / .cmdprog.json：直接重命名
        for (String ext : new String[]{"codescript", "blocks", "cmdprog.json"}) {
            Path o = dir.resolve("CB_" + old + "." + ext);
            if (Files.exists(o)) {
                try {
                    Files.move(o, dir.resolve("CB_" + safe + "." + ext), StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException ignored) {
                }
            }
        }
        // .class（含内部类）：删除陈旧编译产物（下次编译重建）
        try (Stream<Path> s = Files.list(dir)) {
            s.filter(p -> {
                String fn = p.getFileName().toString();
                return fn.startsWith("CB_" + old) && fn.endsWith(".class");
            }).forEach(p -> {
                try {
                    Files.delete(p);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
        blockId = safe;
        setChanged();
        if (getLevel() != null && !getLevel().isClientSide()) {
            getLevel().sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), Block.UPDATE_ALL);
        }
    }

    public void serverTick() {
        if (getLevel() == null || getLevel().isClientSide()) return;
        ensureId();
        tickCount++;
        // 暂停时：跳过程序/命令/重载，仅保留挖掘计时（钻石镐30秒机制不受暂停影响）
        if (paused) {
            tickMining();
            return;
        }
        // B 命令功能：每 tick 判定命令触发（脉冲上升沿 / 重复每 tick）
        tickCommand();
        // C2 钻石镐挖掘计时：校验登记的玩家是否仍对准本方块持钻石镐
        tickMining();
        // 程序运行时机严格限定为两种，绝不每 tick 轮询：
        // ① 手动运行：forceReload()（首次载入 / 按 O / 右键重载）；
        // ② 检测到更改运行：reloadIfChanged() 扫到程序文件 mtime 变化 或 邻居变化 rerunProgram()。
        // 用户代码没写循环就绝不自动循环——onTick 仅在以上时机被调用一次。
        if (pendingInitialLoad) {
            pendingInitialLoad = false;
            forceReload();   // 首次载入即运行一次（手动运行语义）
        } else if (reloadTimer-- <= 0) {
            reloadIfChanged(); // 每 20 tick 扫一次 mtime，变化才算"检测到更改"
            reloadTimer = 20;
        }
        // 邻居变化去抖：自最近一次邻居变化起冷却 RERUN_COOLDOWN tick 后，跑一次程序。
        // 一个拉杆翻转引发的一连串 neighborChanged 被合并成「跑一次」，且读到的是稳定值。
        if (pendingRerun && tickCount - lastEventTick >= RERUN_COOLDOWN) {
            if (!running.get()) {
                pendingRerun = false;
                runProgramOnce();
            }
            // 后台仍在跑则保持 pendingRerun，下 tick 重试
        }
        // 看门狗：超时杀掉卡死的后台任务（单次运行若死循环/超长延时）
        watchdog();
    }

    private void reloadIfChanged() {
        Path f = ProgramLoader.bestFile(blockId);
        try {
            long m = (f == null) ? -1 : Files.getLastModifiedTime(f).toMillis();
            if (m != lastLoadedMtime) {
                try {
                    // 重新解析前，先中断可能还在跑的旧程序线程（例如死循环），避免新旧并发
                    interruptTask();
                    terminated = false;
                    program = ProgramLoader.resolve(blockId);
                    error = false;
                    status = "";
                    context.stopAudio();   // 程序重新加载：停掉上一轮仍在播的旧音频
                    runProgramOnce();   // 文件（重新）加载后运行一次程序（后台线程）
                } catch (Exception e) {
                    // 关键：解析/编译失败时把 program 清空，避免"清空积木后保存失败"
                    // 导致旧程序残留在内存里继续驱动红石（活塞一直伸）。
                    interruptTask();
                    program = null;
                    error = true;
                    status = e.getMessage();
                    clearOutputs();      // 加载失败同时清零输出，旧信号不再发（主线程）
                    syncActive();        // 翻转 active=false，使方块不再是红石源
                    CodeBlockMod.LOGGER.warn("[代码方块 {}] 加载失败: {}", blockId, e.getMessage());
                }
                lastLoadedMtime = m;
                syncActive();
            }
        } catch (Exception e) {
            error = true;
            status = e.getMessage();
        }
    }

    /**
     * 运行一次用户程序。提交到后台线程池执行（不直接在主线程跑），世界操作由 EntityContext
     * 经 server.execute 回主线程完成。running / terminated / taskThread 三重保护防止：
     * ① 同一方块并发执行；② 被看门狗终止的死循环程序反复重建线程占满核心。
     * 后台任务开始时会先在主线程清零 out[]，再跑 onTick，因此「改了 cout 目标 / 清空程序」
     * 后不会残留旧信号（不会表现为「还在导电 / 活塞不收回」）。
     */
    private void runProgramOnce() {
        if (program == null) return;
        if (running.get()) return;                              // 上一次还没跑完
        if (terminated) return;                                 // 上次被看门狗终止，暂停自动运行
        if (taskThread != null && taskThread.isAlive()) return; // 残存线程仍在跑，不重复提交
        context.beginTick(tickCount);
        if (context.shouldSkip()) return;                      // 协作式等待中跳过
        if (tickCount == lastRunTick) return;                  // 同 tick 已跑过，防邻居更新递归
        lastRunTick = tickCount;

        if (!running.compareAndSet(false, true)) return;
        context.resetYield();
        final long myTick = tickCount;
        currentTask = EXECUTOR.submit(() -> {
            Thread th = Thread.currentThread();
            taskThread = th;
            try {
                // 后台线程里：先在主线程清掉旧输出，再跑用户程序
                context.runOnMain(this::clearOutputs);
                program.onTick(context, myTick);
                error = false;
                status = "";
            } catch (Throwable t) {
                // 用户程序异常只在后台线程捕获，不影响主线程；标记错误并清零输出
                error = true;
                Throwable cause = (t.getCause() instanceof InterruptedException) ? t.getCause() : t;
                status = (cause instanceof InterruptedException)
                        ? "程序被终止：执行超时或包含死循环"
                        : (t.getMessage() == null ? t.toString() : t.getMessage());
                context.runOnMain(this::clearOutputs);
            } finally {
                running.set(false);
                if (taskThread == th) taskThread = null;
            }
        });
    }

    /** 清零所有面输出。必须在主线程调用（红石 getOutput 也在主线程读）。 */
    void clearOutputs() {
        for (int i = 0; i < out.length; i++) out[i] = 0;
    }

    /** 看门狗：按用户设定，后台循环「永不自动终止」，程序怎么写就怎么一直跑。
     *  仅当程序连续 WATCHDOG_MS 从未让出 CPU（循环体内缺少「等待」积木的纯空转）时，
     *  打一条 WARN 日志作提示，但绝不 interrupt / 不terminated / 不清输出 / 不停止导电——
     *  用户要求「让它一直运行」，故任何循环都持续运行，卡死风险由用户自己用「等待」积木规避。 */
    private void watchdog() {
        if (!running.get()) { slowWarned = false; return; }
        if (context.isSleeping()) return;                    // 正在 sleep：让出 CPU，健康
        if (context.sinceLastYield() <= WATCHDOG_MS) { slowWarned = false; return; }
        // 超过 10 秒从未让出 CPU：仅提示，不终止（用户要求永久运行不中断）
        if (slowWarned) return;
        slowWarned = true;
        CodeBlockMod.LOGGER.warn(
                "[代码方块 {}] 程序已连续 {}ms 未让出 CPU（循环体内可能缺少「等待」积木）。按设定仍持续运行不中断。",
                blockId, WATCHDOG_MS);
    }

    /** 中断当前后台任务线程（看门狗/重载/移除时调用）。 */
    private void interruptTask() {
        if (taskThread != null && taskThread.isAlive()) taskThread.interrupt();
        if (currentTask != null) currentTask.cancel(true);
    }

    /** 把"是否加载了有效程序"同步到方块状态：无程序 -> active=false -> 不是红石源 -> 不导电。 */
    private void syncActive() {
        Level lvl = getLevel();
        if (lvl == null || lvl.isClientSide()) return;
        BlockState st = getBlockState();
        if (!(st.getBlock() instanceof CodeBlock)) return;
        boolean active = program != null && !error;
        if (st.getValue(CodeBlock.ACTIVE) != active) {
            lvl.setBlock(getBlockPos(), st.setValue(CodeBlock.ACTIVE, active), Block.UPDATE_ALL);
        }
    }

    public boolean isPaused() { return paused; }

    /** 切换暂停/继续：暂停时中断后台任务 + 清零红石输出，让方块安静。不存 NBT，重进存档恢复。 */
    public void togglePause() {
        paused = !paused;
        Level lvl = getLevel();
        if (paused) {
            interruptTask();
            clearOutputs();
            if (lvl != null && !lvl.isClientSide()) {
                lvl.updateNeighborsAt(getBlockPos(), CodeBlockMod.CODE_BLOCK);
            }
        }
        setChanged();
        if (lvl != null && !lvl.isClientSide()) {
            lvl.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), Block.UPDATE_ALL);
        }
    }

    public void forceReload() {
        // 中断可能仍在跑的旧程序线程（如死循环），并重置终止标记，给程序一次重新运行的机会
        interruptTask();
        terminated = false;
        lastLoadedMtime = -1;
        // 同步命令配置到 .cmdconfig 文件（仅当文件不存在时，确保编辑器能读到 NBT 里的值）
        syncCmdConfigFile();
        reloadIfChanged();
    }

    /** 若 .cmdconfig 文件不存在，从当前实体字段写出一份（让编辑器能读到 NBT 里的命令配置）。 */
    private void syncCmdConfigFile() {
        if (blockId == null || blockId.isEmpty()) return;
        try {
            Path f = CodeBlockPaths.programsDir().resolve("CB_" + blockId + ".cmdconfig");
            if (!Files.exists(f)) {
                StringBuilder sb = new StringBuilder();
                sb.append("{\"command\":\"");
                if (command != null) {
                    for (char c : command.toCharArray()) {
                        if (c == '"') sb.append("\\\"");
                        else if (c == '\\') sb.append("\\\\");
                        else if (c == '\n') sb.append("\\n");
                        else if (c == '\r') sb.append("\\r");
                        else sb.append(c);
                    }
                }
                sb.append("\",\"mode\":").append(cmdMode).append(",\"auto\":").append(autoExec).append("}");
                Files.createDirectories(CodeBlockPaths.programsDir());
                Files.writeString(f, sb.toString(), StandardCharsets.UTF_8);
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * 邻居（拉杆/压力板/红石粉等）状态变化时，标记「有待运行」——但【不立即跑】。
     * 红石信号在 toggle 时会经红石粉逐 tick 传播，触发一连串本方法的调用；
     * 若每次都立即重跑，一个拉杆翻转会被当成「运行很多次」。
     * 真正的运行由 serverTick 在信号稳定（冷却 RERUN_COOLDOWN tick）后统一执行一次，
     * 即「无循环程序：一次翻转 = 跑一次」，且读到的是稳定后的输入值。
     * 程序本身的循环（while true）仍由用户代码自己驱动，模组绝不擅自加循环。
     */
    public void rerunProgram() {
        if (measuring) return;   // 红石重算回调中重入，跳过，避免递归风暴
        lastEventTick = tickCount;
        pendingRerun = true;
    }

    /**
     * 读取某方向的「外部」红石输入：把本方块在该方向自身发射的强度临时置 0 并触发一次局部红石重算，
     * 让邻居（红石粉等）按「不含本方块输出」的真实状态计算，从而排除「输出经红石线反馈回输入」
     * 造成的自激振荡（典型：输出东、读东共用同一段红石粉，自己发的信号又被自己读回来）。
     * 读完后立即恢复自身输出并再次重算，保证不残留。带重入保护，防止重算回调造成递归。
     * 必须在主线程调用（rerunProgram / snapshotInputs / readInput 均经主线程执行）。
     */
    int externalInput(Direction d) {
        Level level = getLevel();
        if (level == null) return 0;
        if (measuring) {
            // 重算回调中重入：直接读远侧朝本方的信号，不再递归
            return Math.max(0, level.getSignal(getBlockPos().relative(d), d.getOpposite()));
        }
        measuring = true;
        try {
            // 纯读取外部（邻居）朝本方块的信号，【不扰动红石网络】。
            // 旧实现曾在此把 out[] 清零并 updateNeighborsAt，会把「out=0」状态排进红石
            // 异步重算队列，导致输出侧红石粉在 out 恢复前被重算读到 0 而灭
            // （表现为「亮 1-2 秒消失」）。去掉扰动后，输出稳定持久。
            // 注意：若用户把「输出」与「读取」接到同一段红石粉（物理自激），纯读会读到
            // 自身输出反馈；该情况请物理分离输入/输出端（如本布局：读西、写东）。
            return Math.max(0, level.getSignal(getBlockPos().relative(d), d.getOpposite()));
        } finally {
            measuring = false;
        }
    }

    @Override
    protected void saveAdditional(ValueOutput view) {
        super.saveAdditional(view);
        if (blockId != null) view.putString("BlockId", blockId);
        // B 命令功能持久化
        view.putString("Command", command == null ? "" : command);
        view.putBoolean("AutoExec", autoExec);
        view.putInt("CmdMode", cmdMode);
        // V3.44 Remote transfer
        view.putString("RemoteId", remoteId == null ? "" : remoteId);
        view.putString("RemotePair", remotePair == null ? "" : remotePair);
        view.putInt("RemoteFace", remoteFace);
    }

    @Override
    protected void loadAdditional(ValueInput view) {
        super.loadAdditional(view);
        String id = view.getStringOr("BlockId", "");
        blockId = id.isEmpty() ? null : id;
        // B 命令功能加载
        command = view.getStringOr("Command", "");
        autoExec = view.getBooleanOr("AutoExec", false);
        cmdMode = view.getIntOr("CmdMode", 0);
        // V3.44 Remote transfer
        remoteId = view.getStringOr("RemoteId", "");
        remotePair = view.getStringOr("RemotePair", "");
        remoteFace = view.getIntOr("RemoteFace", -1);
        // 暂停状态：从 update 包同步到客户端；磁盘存档不含此字段 → 重进默认 false
        paused = view.getBooleanOr("Paused", false);
    }

    /**
     * 方块实体被置入世界（开服/区块载入）时调用。此处【只置标记】，不做编译——
     * 因为 setLevel 发生在区块/地形生成阶段，同步编译会卡死主线程（卡在"正在加载地形"）。
     * 真正的首次编译加载延后到世界就绪后的首个服务端 tick（见 serverTick 的 pendingInitialLoad）。
     */
    @Override
    public void setLevel(net.minecraft.world.level.Level level) {
        super.setLevel(level);
        if (level != null && !level.isClientSide()) {
            pendingInitialLoad = true;
        }
    }

    /** 把 BlockId 同步到客户端，供游戏内 Blockly 编辑器定位程序文件。 */
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = saveCustomOnly(registries);
        tag.putBoolean("Paused", paused);
        return tag;
    }

    @Override
    public void setRemoved() {
        // 移除时中断后台任务，避免方块消失后线程还在跑
        interruptTask();
        ACTIVE.remove(this);
        super.setRemoved();
    }

    /** 服务端每 tick 调用：驱动所有已加载方块实体执行其所绑定的程序，并检查隐藏方块的还原。 */
    public static void tickAll(MinecraftServer server) {
        for (CodeBlockEntity e : ACTIVE) {
            if (e.getLevel() != null && !e.getLevel().isClientSide()) e.serverTick();
        }
        // C3 幽灵回归：检查所有隐藏方块是否已无人能看见
        tickHiddenRestores(server);
    }
}
