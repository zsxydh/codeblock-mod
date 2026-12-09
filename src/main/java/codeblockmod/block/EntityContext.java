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
import codeblockmod.api.CodeContext;
import codeblockmod.util.CodeBlockPaths;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.AudioFormat;
import javazoom.spi.mpeg.sampled.file.MpegAudioFileReader;
import javazoom.spi.mpeg.sampled.convert.MpegFormatConversionProvider;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.permissions.PermissionSet;

/**
 * 把代码方块的红石 I/O 接到 CodeContext 上：channel = Direction 的 id（0=下 1=上 2=北 3=南 4=西 5=东）。
 *
 * 重要线程模型：用户脚本运行在独立的后台线程（见 CodeBlockEntity），因此本类里任何会触碰世界、
 * 红石或网络的操作（读信号、写输出、发包、放音）都【不能】在后台线程直接调用，必须经由
 * runOnMain() 通过 server.execute 调度回服务端主线程执行。否则会抛并发异常或读到脏数据。
 * 这样即使用户写了死循环 / Thread.sleep(1000秒)，被拖慢的也只是后台线程，主线程（挖方块、
 * 方块更新、红石重算）照常工作，游戏无需退出重进。
 */
public class EntityContext implements CodeContext {
    private final CodeBlockEntity entity;
    /** 跨 tick 持久化状态表（计时器 / 计数器 / 标志位）。仅由后台线程访问，无需同步。 */
    private final Map<String, Integer> state = new HashMap<>();
    /** 跨 tick 持久化字符串表（存玩家名、文本等）。仅由后台线程访问，无需同步。 */
    private final Map<String, String> stringState = new HashMap<>();
    /** 跨 tick 持久化字符串数组（一维）。仅由后台线程访问。 */
    private final Map<String, List<String>> stringLists = new HashMap<>();
    /** 跨 tick 持久化字符串二维数组（行 × 列表格）。仅由后台线程访问。 */
    private final Map<String, List<List<String>>> stringTables = new HashMap<>();
    /** 二维数组每列的列数（初始化时设定；没设过时按最长行推）。 */
    private final Map<String, Integer> array2DCols = new HashMap<>();
    /** 当前 tick（由方块实体每 tick 写入，供 sleepTicks 计算目标 tick）。 */
    private volatile long currentTick = 0;
    /** 协作式等待：currentTick < sleepUntil 时该方块本 tick 不执行 onTick。 */
    private volatile long sleepUntil = 0;
    /** 真阻塞等待标志：sleep() 调用时为 true，sleep 结束后重置。看门狗据此跳过 sleeping 状态。 */
    private volatile boolean sleeping = false;
    /** 最近一次「让出 CPU」的时间戳（进入 sleep 时刷新）。看门狗据此区分：
     *  ① 合法永久循环（while + 等待，每轮都 sleep）→ 持续让出 CPU → 永不超时，可一直跑；
     *  ② 真·死循环（无等待积木、纯空转占满核心）→ 从不让出 → 超过 WATCHDOG_MS 判定卡死并掐断。 */
    private volatile long lastYieldTime = System.currentTimeMillis();
    void noteYield() { lastYieldTime = System.currentTimeMillis(); }
    void resetYield() { lastYieldTime = System.currentTimeMillis(); }
    long sinceLastYield() { return System.currentTimeMillis() - lastYieldTime; }

    /** 聊天消息冷却：同一条消息在 N 毫秒内不重复发送（防止 onTick 每秒刷 20 条）。 */
    private long lastChatTime = 0;
    private String lastChatKey = "";
    private static final long CHAT_COOLDOWN_MS = 3000L; // 3 秒冷却

    // ===== 音频播放：严格按代码逻辑播放 / 停止 =====
    // playAudio 的调用与次数完全由用户代码决定：调一次播一次、调 N 次播 N 次。代码方块只在
    // "手动运行 / 检测到更改运行" 两种时机跑用户程序、不再每 tick 轮询，故不会有自作主张的循环。
    // playing：正在播放的真实线路，供 stopAudio() 精准停止；仅 MAX_AUDIO_LINES 作为资源耗尽的护栏。
    private static final class AudioLine {
        final SourceDataLine line;
        final Thread thread;
        AudioLine(SourceDataLine line, Thread thread) { this.line = line; this.thread = thread; }
    }
    private final Map<String, AudioLine> playing = new ConcurrentHashMap<>();
    private final Set<String> harpPlaying = ConcurrentHashMap.newKeySet();
    private static final int MAX_AUDIO_LINES = 8; // 每方块允许的最大并发音频线路数（防资源耗尽）

    public EntityContext(CodeBlockEntity entity) {
        this.entity = entity;
    }

    // ===== 把必须在服务端主线程做的事，通过 server.execute 调度回去 =====

    /** 带返回值的主线程调度（后台线程调用，阻塞等结果；主线程则直接执行）。 */
    <T> T runOnMain(Supplier<T> task, T def) {
        Level level = entity.getLevel();
        if (level == null) return def;
        MinecraftServer server = level.getServer();
        if (server == null) return def;
        if (server.isSameThread()) return task.get();   // 兜底：已在主线程
        CompletableFuture<T> f = new CompletableFuture<>();
        server.execute(() -> {
            try { f.complete(task.get()); }
            catch (Throwable t) { f.completeExceptionally(t); }
        });
        try {
            return f.get();
        } catch (InterruptedException ie) {
            // 看门狗/重载中断了本后台线程：保留中断标志并抛出，使 onTick 立即终止
            Thread.currentThread().interrupt();
            throw new RuntimeException("代码方块执行被中断（超时/取消）", ie);
        } catch (Exception e) {
            return def;
        }
    }

    /** 无返回值的主线程调度。 */
    void runOnMain(Runnable task) {
        Level level = entity.getLevel();
        if (level == null) return;
        MinecraftServer server = level.getServer();
        if (server == null) return;
        if (server.isSameThread()) { task.run(); return; }
        CompletableFuture<Void> f = new CompletableFuture<>();
        server.execute(() -> {
            try { task.run(); f.complete(null); }
            catch (Throwable t) { f.completeExceptionally(t); }
        });
        try {
            f.get();
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("代码方块执行被中断（超时/取消）", ie);
        } catch (Exception ignored) { }
    }

    /** 上次 inputChanged() 调用时各通道的值，用于边沿检测（按钮去抖）。 */
    private final int[] lastChangedInputs = new int[6];
    /** valueChanged() 中各 key 上次记录的值，用于通用边沿检测。 */
    private final java.util.Map<String, Integer> lastChangedValues = new java.util.HashMap<>();

    /** 心跳：后台线程若被中断（看门狗/重载触发），立即抛出终止用户程序，避免死循环拖死。 */
    private void checkInterrupted() {
        if (Thread.currentThread().isInterrupted()) {
            throw new RuntimeException("代码方块执行被中断（超时/包含死循环）");
        }
    }

    @Override
    public int readInput(int channel) {
        checkInterrupted();
        return runOnMain(() -> {
            Level level = entity.getLevel();
            if (level == null) return 0;
            Direction d = dirOf(channel);
            // 读取「外部」输入（排除本方块自身在该方向发出的信号），避免输出经红石线反馈回输入造成自激振荡
            return entity.externalInput(d);
        }, 0);
    }

    @Override
    public String debugInputs() {
        checkInterrupted();
        if (entity == null) return "调试: 无实体";
        String[] names = {"下", "上", "北", "南", "西", "东"};
        StringBuilder sb = new StringBuilder("§6[输入调试] ");
        for (int i = 0; i < 6; i++) {
            int v = entity.externalInput(Direction.values()[i]);
            sb.append(names[i]).append("(").append(i).append(")=").append(v).append("  ");
        }
        return sb.toString();
    }

    @Override
    public void writeOutput(int channel, int value) {
        checkInterrupted();
        runOnMain(() -> {
            Level level = entity.getLevel();
            if (level == null) return;
            Direction d = dirOf(channel);
            entity.setOutput(d, value);
            // 通知相邻方块，使信号传播出去：updateNeighborsAt 触发活塞/比较器等完整重算，
            // updateNeighbourForOutputSignal 让红石线重读本方块输出强度。
            level.updateNeighborsAt(entity.getBlockPos(), entity.getBlockState().getBlock());
            level.updateNeighbourForOutputSignal(entity.getBlockPos(), entity.getBlockState().getBlock());
        });
    }

    /** channel 即 Direction.id（0-5），用 values()[id] 取得对应方向。 */
    private static Direction dirOf(int channel) {
        Direction[] vals = Direction.values();
        int i = Math.max(0, Math.min(vals.length - 1, channel));
        return vals[i];
    }

    @Override
    public int getStateInt(String key) {
        checkInterrupted();
        Integer x = state.get(key);
        return x == null ? 0 : x;
    }

    @Override
    public void setState(String key, int value) {
        checkInterrupted();
        state.put(key, value);
    }

    @Override
    public void sleepTicks(long n) {
        checkInterrupted();
        if (n <= 0) return;
        // 真正阻塞当前（用户脚本所在的后台）线程，让出 CPU：一个 tick = 50ms（MC 引擎上限，
        // 红石线/红石灯最快 ~20Hz，所谓「1ms」物理上做不到）。
        // 旧架构 onTick 每 tick 调用，sleepUntil 机制有效；现 onTick 仅在触发时跑一次，
        // 若此处不真实 sleep，「永久循环 + 等待N刻」就会退化成不睡眠的死循环空转 → 占满一个核心
        // → 10 秒看门狗判定卡死并掐断（表现为「跑一两秒就定死/没反应」）。
        // sleeping 置位期间看门狗跳过超时检查，故循环可持续运行。
        sleeping = true;
        noteYield();
        try {
            Thread.sleep(n * 50L);
        } catch (InterruptedException e) {
            // 被中断（看门狗/重载）：保留中断标志，立即退出循环
            Thread.currentThread().interrupt();
            throw new RuntimeException("代码方块执行被中断（超时/取消）", e);
        } finally {
            sleeping = false;
        }
    }

    @Override
    public void sleep(long millis) {
        if (millis <= 0) return;
        sleeping = true;
        noteYield();
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            // 被中断（看门狗/重载）：保留中断标志，立即退出
            Thread.currentThread().interrupt();
            throw new RuntimeException("代码方块执行被中断（超时/取消）", e);
        } finally {
            sleeping = false;
        }
    }

    /** 由方块实体在每 tick 调用 onTick 之前写入当前 tick。 */
    void beginTick(long tick) {
        currentTick = tick;
    }

    /** 当前是否处于协作式等待中（该 tick 跳过 onTick）。 */
    boolean shouldSkip() {
        return currentTick < sleepUntil || sleeping;
    }

    /** 当前是否正在睡眠（真阻塞）。用于看门狗判断是否跳过超时检查。 */
    boolean isSleeping() {
        return sleeping;
    }

    // ===== 控制台 / 聊天框输出实现（发包必须在主线程） =====

    /** 搜索范围：方圆 64 格内的所有玩家。必须在主线程调用。 */
    private List<ServerPlayer> nearbyPlayers() {
        Level level = entity.getLevel();
        if (level == null || level.isClientSide()) return List.of();
        BlockPos pos = entity.getBlockPos();
        return level.getEntitiesOfClass(ServerPlayer.class,
                new AABB(pos).inflate(64), p -> true);
    }

    @Override
    public void sendMessage(String text) {
        checkInterrupted();
        // 轻量冷却：同一条消息 1 秒内不重复发送
        String key = "msg:" + (text != null ? text : "");
        long now = System.currentTimeMillis();
        if (key.equals(lastChatKey) && (now - lastChatTime) < 1000L) {
            return;
        }
        lastChatKey = key;
        lastChatTime = now;

        Component msg = Component.literal(text != null ? text : "");
        runOnMain(() -> {
            for (ServerPlayer p : nearbyPlayers()) {
                p.sendSystemMessage(msg);
            }
        });
    }

    @Override
    public void sendClickable(String text, String url) {
        checkInterrupted();
        String display = (text != null && !text.isEmpty()) ? text : "链接";
        String target = (url != null && !url.isEmpty()) ? url : "";

        // 冷却检查：同一条（text+url）3 秒内不重复发送，避免 onTick 每秒刷 20 条
        String key = display + "\00" + target;
        long now = System.currentTimeMillis();
        if (key.equals(lastChatKey) && (now - lastChatTime) < CHAT_COOLDOWN_MS) {
            return;
        }
        lastChatKey = key;
        lastChatTime = now;

        try {
            Component msg = buildClickable(display, target);
            runOnMain(() -> {
                for (ServerPlayer p : nearbyPlayers()) {
                    p.sendSystemMessage(msg);
                }
            });
        } catch (Throwable t) {
            // 任何 API 不兼容都降级为纯文本（不带原始 URL）
            Component fallback = Component.literal(display);
            runOnMain(() -> {
                for (ServerPlayer p : nearbyPlayers()) {
                    p.sendSystemMessage(fallback);
                }
            });
        }
    }

    /**
     * 构建可点击聊天组件（MC 26.2 原生 API）。详见 CodeBlockMod 的聊天组件约定。
     */
    private Component buildClickable(String display, String target) {
        boolean isUrl = target.startsWith("http://") || target.startsWith("https://");

        ClickEvent clickEvent;
        if (isUrl) {
            clickEvent = new ClickEvent.OpenUrl(java.net.URI.create(target));
        } else {
            String cmd = target.startsWith("/") ? target : "/" + target;
            clickEvent = new ClickEvent.RunCommand(cmd);
        }

        HoverEvent hoverEvent = new HoverEvent.ShowText(
                Component.translatable(isUrl ? "codeblockmod.msg.click_open" : "codeblockmod.msg.click_run"));

        Style style = Style.EMPTY
                .withColor(isUrl ? net.minecraft.ChatFormatting.BLUE : net.minecraft.ChatFormatting.GREEN)
                .withUnderlined(true)
                .withClickEvent(clickEvent)
                .withHoverEvent(hoverEvent);

        return Component.literal(display).withStyle(style);
    }

    @Override
    public void playSound(String soundId) {
        checkInterrupted();
        // 反射查音效 + 真正播放都必须在主线程（反射本身无害，统一进主线程最省事）
        runOnMain(() -> {
            Level level = entity.getLevel();
            if (level == null || level.isClientSide()) return;
            BlockPos pos = entity.getBlockPos();
            try {
                var sound = (net.minecraft.sounds.SoundEvent) SoundEvents.class
                        .getField(soundId.replace(".", "_")).get(null);
                if (sound != null) {
                    level.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                            sound, SoundSource.BLOCKS, 1.0f, 1.0f);
                    return;
                }
            } catch (Exception ignored) { }
            // 找不到有效音效 ID：用 note_block.harp 作为默认音效
            level.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                    SoundEvents.NOTE_BLOCK_HARP, SoundSource.BLOCKS, 1.0f, 1.0f);
        });
    }

    @Override
    public void sendActionBar(String text) {
        checkInterrupted();
        Component msg = Component.literal(text != null ? text : "");
        runOnMain(() -> {
            for (ServerPlayer p : nearbyPlayers()) {
                p.sendOverlayMessage(msg);
            }
        });
    }

    @Override
    public void sendTitle(String text) {
        checkInterrupted();
        Component msg = Component.literal(text != null ? text : "");
        runOnMain(() -> {
            for (ServerPlayer p : nearbyPlayers()) {
                p.sendOverlayMessage(msg);
            }
        });
    }

    @Override
    public int readInputMax() {
        checkInterrupted();
        return runOnMain(() -> {
            Level level = entity.getLevel();
            if (level == null) return 0;
            int max = 0;
            for (int i = 0; i < 6; i++) {
                Direction d = dirOf(i);
                int sig = entity.externalInput(d);
                if (sig > max) max = sig;
            }
            return max;
        }, 0);
    }

    @Override
    public boolean inputChanged(int channel) {
        checkInterrupted();
        int cur = runOnMain(() -> {
            Level level = entity.getLevel();
            if (level == null) return 0;
            Direction d = dirOf(channel);
            return entity.externalInput(d);
        }, 0);
        int idx = Math.max(0, Math.min(5, channel));
        boolean changed = (cur != lastChangedInputs[idx]);
        lastChangedInputs[idx] = cur;
        return changed;
    }

    @Override
    public boolean valueChanged(String key, int value) {
        checkInterrupted();
        if (key == null) key = "";
        Integer prev = lastChangedValues.get(key);
        lastChangedValues.put(key, value);
        return prev == null || (int) prev != value;
    }

    @Override
    public void writeOutputAll(int value) {
        checkInterrupted();
        runOnMain(() -> {
            Level level = entity.getLevel();
            if (level == null) return;
            int clamped = Math.max(0, Math.min(15, value));
            for (int i = 0; i < 6; i++) {
                entity.setOutput(dirOf(i), clamped);
            }
            level.updateNeighborsAt(entity.getBlockPos(), entity.getBlockState().getBlock());
            level.updateNeighbourForOutputSignal(entity.getBlockPos(), entity.getBlockState().getBlock());
        });
    }

    /** 文件名消毒（防目录穿越）：只保留文件名本身，去掉路径分隔与 ".."。 */
    private static String sanitizeName(String filename) {
        return (filename != null ? filename : "").replace("..", "")
                .replace("/", "").replace("\\", "").trim();
    }

    /**
     * 仅用于文件缺失时的 harp 占位提示音：去重播放，避免每秒刷 20 声。
     * 占位音不进 playing map（无 SourceDataLine 可停止），故无法被 stopAudio 停止。
     */
    private void playHarpOrIgnore(String key, Runnable task) {
        if (!harpPlaying.add(key)) return; // 同一 key 已在播，去重
        new Thread(() -> {
            try { task.run(); }
            finally { harpPlaying.remove(key); }
        }, "CodeBlock-Audio").start();
    }

    @Override
    public void playAudio(String filename, float volume) {
        checkInterrupted();
        Level level = entity.getLevel();
        if (level == null || level.isClientSide()) return;
        String safeName = sanitizeName(filename);
        if (safeName.isEmpty()) return;
        // 音量语义：>1 视为百分比（100=满音量，50=一半），否则按 0~1 直接取。
        float vol = volume > 1f
                ? Math.max(0f, Math.min(1f, volume / 100f))
                : Math.max(0f, Math.min(1f, volume));
        Path f = CodeBlockPaths.mediaDir().resolve(safeName);
        if (!Files.exists(f)) {
            CodeBlockMod.LOGGER.warn("[代码方块] 媒体文件不存在：{}", f);
            // 文件缺失：退回 note_block 占位音（必须在主线程发包）。用 key 去重避免每秒刷 20 声。
            playHarpOrIgnore("harp:" + safeName, () -> {
                Level lv = entity.getLevel();
                if (lv == null || lv.isClientSide()) return;
                BlockPos p = entity.getBlockPos();
                lv.playSound(null, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5,
                        SoundEvents.NOTE_BLOCK_HARP, SoundSource.BLOCKS, vol, 1.0f);
            });
            return;
        }
        final Path file = f;
        final float v = vol;
        // 同一文件正在播放（或正在启动解码），直接去重：不重复开播，避免多线程叠播。
        // 用占位 AudioLine(line=null,thread=null) 占坑，playFile 开播后替换为真实线路。
        if (playing.putIfAbsent(safeName, new AudioLine(null, null)) != null) return;
        // 占坑后再检查并发上限，超限则撤坑丢弃，防资源耗尽。
        if (playing.size() > MAX_AUDIO_LINES) {
            playing.remove(safeName);
            return;
        }
        new Thread(() -> playFile(safeName, file, v), "CodeBlock-Audio").start();
    }

    @Override
    public void stopAudio() {
        checkInterrupted();
        // 复制快照后停止，避免边遍历边改 map；占位音（line 为 null）直接跳过
        for (AudioLine al : new ArrayList<>(playing.values())) {
            if (al.line != null) {
                try { al.line.stop(); al.line.close(); } catch (Exception ignored) {}
            }
            if (al.thread != null) al.thread.interrupt();
        }
        playing.clear();
    }

    @Override
    public void stopAudio(String filename) {
        checkInterrupted();
        String key = sanitizeName(filename);
        if (key.isEmpty()) return;
        AudioLine al = playing.get(key);
        if (al != null) {
            if (al.line != null) {
                try { al.line.stop(); al.line.close(); } catch (Exception ignored) {}
            }
            if (al.thread != null) al.thread.interrupt();
            playing.remove(key);
        }
    }

    /**
     * 用 SourceDataLine 流式播放（不要求确定帧长，规避 Clip 的坑）。key 用于停止：
     * 真正开播后把真实线路+线程注册进 playing map，stopAudio 据此停止。
     */
    private void playFile(String key, Path f, float vol) {
        SourceDataLine line = null;
        try {
            AudioInputStream ais = decodeAudio(f);
            AudioFormat fmt = ais.getFormat();
            // 某些声卡/系统对精确采样率或声道数挑剔，统一兜底成标准 16-bit PCM 更稳
            if (!AudioSystem.isLineSupported(new DataLine.Info(SourceDataLine.class, fmt))) {
                float rate = fmt.getSampleRate() > 0 ? fmt.getSampleRate() : 44100f;
                int ch = fmt.getChannels() > 0 ? fmt.getChannels() : 2;
                AudioFormat pcm = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED,
                        rate, 16, ch, ch * 2, rate, false);
                ais = AudioSystem.getAudioInputStream(pcm, ais);
                fmt = pcm;
            }
            line = AudioSystem.getSourceDataLine(fmt);
            line.open(fmt);
            if (line.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
                FloatControl gain = (FloatControl) line.getControl(FloatControl.Type.MASTER_GAIN);
                float db = (float) (20 * Math.log10(Math.max(vol, 1e-4)));
                db = Math.max(gain.getMinimum(), Math.min(gain.getMaximum(), db));
                gain.setValue(db);
            }
            line.start();
            // 注册真实线路，供 stopAudio 精准停止
            playing.put(key, new AudioLine(line, Thread.currentThread()));
            byte[] buf = new byte[8192];
            int n;
            while ((n = ais.read(buf, 0, buf.length)) != -1) {
                line.write(buf, 0, n);
            }
            line.drain();
            line.stop();
        } catch (Exception e) {
            CodeBlockMod.LOGGER.warn("[代码方块] 播放音频失败 {}: {}", f, e.toString());
        } finally {
            if (line != null) {
                try { line.close(); } catch (Exception ignored) {}
            }
            playing.remove(key);
        }
    }

    /**
     * 解码媒体文件为可播放的 PCM AudioInputStream。
     * MP3 必须直接用 mp3spi 的类解码——Fabric 把 mp3spi 封进 META-INF/jars 嵌套 jar，
     * JDK 的 AudioSystem 通过 ServiceLoader 扫不到它的 SPI，走 AudioSystem.getAudioInputStream 会静默抛
     * UnsupportedAudioFileException。这里显式 new MpegAudioFileReader + MpegFormatConversionProvider 解码。
     */
    private AudioInputStream decodeAudio(Path f) throws Exception {
        String name = f.getFileName().toString().toLowerCase();
        if (name.endsWith(".mp3")) {
            MpegAudioFileReader reader = new MpegAudioFileReader();
            AudioInputStream mpeg = reader.getAudioInputStream(f.toFile());
            AudioFormat base = mpeg.getFormat();
            float rate = base.getSampleRate() > 0 ? base.getSampleRate() : 44100f;
            int channels = base.getChannels() > 0 ? base.getChannels() : 2;
            AudioFormat pcm = new AudioFormat(
                    AudioFormat.Encoding.PCM_SIGNED,
                    rate, 16, channels,
                    channels * 2, rate, false);
            return new MpegFormatConversionProvider().getAudioInputStream(pcm, mpeg);
        }
        // wav/ogg 等：优先 AudioSystem，失败再试 mp3spi 兜底
        try {
            return AudioSystem.getAudioInputStream(f.toFile());
        } catch (Exception e) {
            return new MpegAudioFileReader().getAudioInputStream(f.toFile());
        }
    }

    // ===== B 命令功能：执行命令方块式命令 =====

    @Override
    public void executeCommand(String command) {
        checkInterrupted();
        if (command == null || command.isBlank()) return;
        runOnMain(() -> {
            Level level = entity.getLevel();
            if (level == null || level.isClientSide()) return;
            if (!(level instanceof net.minecraft.server.level.ServerLevel sl)) return;
            MinecraftServer server = sl.getServer();
            if (server == null) return;
            String cmd = command.trim();
            if (cmd.startsWith("/")) cmd = cmd.substring(1);
            // 最高权限：ALL_PERMISSIONS —— 无视 OP 等级 / 服务器是否启用命令，一律放行
            dispatch(server, blockSource(server, sl), cmd);
        });
    }

    @Override
    public void executeCommandAs(String playerName, String command) {
        checkInterrupted();
        if (command == null || command.isBlank()) return;
        if (playerName == null || playerName.isBlank()) return;
        runOnMain(() -> {
            Level level = entity.getLevel();
            if (level == null || level.isClientSide()) return;
            if (!(level instanceof net.minecraft.server.level.ServerLevel sl)) return;
            MinecraftServer server = sl.getServer();
            if (server == null) return;
            ServerPlayer target = findPlayer(server, playerName);
            if (target == null) return;
            String cmd = command.trim();
            if (cmd.startsWith("/")) cmd = cmd.substring(1);
            // 以该玩家为执行实体（命令里的 @s 指向他）+ 权限拉满（不需要他是 OP）
            dispatch(server,
                    target.createCommandSourceStack().withPermission(PermissionSet.ALL_PERMISSIONS), cmd);
        });
    }

    /**
     * 真正派发一条命令并返回结果值。必须在主线程调用。
     * 条件不成立（execute if 判定为假）时 Brigadier 会抛 CommandSyntaxException，此处归一为 0。
     */
    private static int dispatch(MinecraftServer server,
                                net.minecraft.commands.CommandSourceStack source,
                                String cmd) {
        try {
            return server.getCommands().getDispatcher().execute(cmd, source);
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            // execute if / unless 条件不成立、目标选择器为空等 → 视为"假"，返回 0
            return 0;
        } catch (Throwable t) {
            CodeBlockMod.LOGGER.warn("[代码方块] 执行命令异常 [{}]：{}", cmd, t.toString());
            return 0;
        }
    }

    /** 构造一个「最高权限 + 位于方块中心」的命令源。必须在主线程调用。 */
    private net.minecraft.commands.CommandSourceStack blockSource(
            MinecraftServer server, net.minecraft.server.level.ServerLevel sl) {
        return server.createCommandSourceStack()
                .withPermission(PermissionSet.ALL_PERMISSIONS)
                .withPosition(net.minecraft.world.phys.Vec3.atCenterOf(entity.getBlockPos()))
                .withLevel(sl);
    }

    @Override
    public int executeCommandResult(String command) {
        checkInterrupted();
        if (command == null || command.isBlank()) return 0;
        final String cmd = command.trim().startsWith("/") ? command.trim().substring(1) : command.trim();
        return runOnMain(() -> {
            Level level = entity.getLevel();
            if (level == null || level.isClientSide()) return 0;
            if (!(level instanceof net.minecraft.server.level.ServerLevel sl)) return 0;
            MinecraftServer server = sl.getServer();
            if (server == null) return 0;
            return dispatch(server, blockSource(server, sl), cmd);
        }, 0);
    }

    @Override
    public boolean executeCommandTest(String command) {
        return executeCommandResult(command) > 0;
    }

    @Override
    public int executeCommandResultAs(String playerName, String command) {
        checkInterrupted();
        if (command == null || command.isBlank()) return 0;
        if (playerName == null || playerName.isBlank()) return 0;
        final String cmd = command.trim().startsWith("/") ? command.trim().substring(1) : command.trim();
        return runOnMain(() -> {
            Level level = entity.getLevel();
            if (level == null || level.isClientSide()) return 0;
            if (!(level instanceof net.minecraft.server.level.ServerLevel sl)) return 0;
            MinecraftServer server = sl.getServer();
            if (server == null) return 0;
            ServerPlayer target = findPlayer(server, playerName);
            if (target == null) return 0;
            return dispatch(server,
                    target.createCommandSourceStack().withPermission(PermissionSet.ALL_PERMISSIONS), cmd);
        }, 0);
    }

    /** 按名字查在线玩家（忽略大小写，允许带前后空格）。找不到返回 null。 */
    private static ServerPlayer findPlayer(MinecraftServer server, String name) {
        String want = name.trim().toLowerCase();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            String n = p.getName().getString();
            if (n.toLowerCase().equals(want)) return p;
        }
        // 再兜底比对字符串形式的 GameProfile（26.2 的 GameProfile 无 getName()，统一走 toString 匹配）
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            String gp = p.getGameProfile() == null ? null : String.valueOf(p.getGameProfile());
            if (gp != null && gp.toLowerCase().contains(want)) return p;
        }
        return null;
    }

    // ===== 记分板读写（复用 dispatch，命令返回值即分数本身）=====

    @Override
    public int getScore(String objective, String player) {
        checkInterrupted();
        if (objective == null || objective.isBlank() || player == null || player.isBlank()) return 0;
        final String cmd = "scoreboard players get " + player.trim() + " " + objective.trim();
        return runOnMain(() -> {
            Level level = entity.getLevel();
            if (level == null || level.isClientSide()) return 0;
            if (!(level instanceof net.minecraft.server.level.ServerLevel sl)) return 0;
            MinecraftServer server = sl.getServer();
            if (server == null) return 0;
            // scoreboard players get 的返回值就是分数；目标/玩家无分 → 抛异常被 dispatch 归一为 0
            return dispatch(server, blockSource(server, sl), cmd);
        }, 0);
    }

    @Override
    public void setScore(String objective, String player, int value) {
        checkInterrupted();
        if (objective == null || objective.isBlank() || player == null || player.isBlank()) return;
        final String obj = objective.trim();
        final String p = player.trim();
        runOnMain(() -> {
            Level level = entity.getLevel();
            if (level == null || level.isClientSide()) return;
            if (!(level instanceof net.minecraft.server.level.ServerLevel sl)) return;
            MinecraftServer server = sl.getServer();
            if (server == null) return;
            int r = dispatch(server, blockSource(server, sl),
                    "scoreboard players set " + p + " " + obj + " " + value);
            if (r == 0) {
                // 目标不存在 → 自动建一个 dummy 目标，再重试一次
                dispatch(server, blockSource(server, sl), "scoreboard objectives add " + obj + " dummy");
                dispatch(server, blockSource(server, sl),
                        "scoreboard players set " + p + " " + obj + " " + value);
            }
        });
    }

    @Override
    public void addScore(String objective, String player, int delta) {
        checkInterrupted();
        if (objective == null || objective.isBlank() || player == null || player.isBlank()) return;
        final String obj = objective.trim();
        final String p = player.trim();
        runOnMain(() -> {
            Level level = entity.getLevel();
            if (level == null || level.isClientSide()) return;
            if (!(level instanceof net.minecraft.server.level.ServerLevel sl)) return;
            MinecraftServer server = sl.getServer();
            if (server == null) return;
            int r = dispatch(server, blockSource(server, sl),
                    "scoreboard players add " + p + " " + obj + " " + delta);
            if (r == 0) {
                // 目标不存在 → 自动建一个 dummy 目标，再重试一次
                dispatch(server, blockSource(server, sl), "scoreboard objectives add " + obj + " dummy");
                dispatch(server, blockSource(server, sl),
                        "scoreboard players add " + p + " " + obj + " " + delta);
            }
        });
    }

    // ===== 字符串状态 =====

    @Override
    public void setString(String key, String value) {
        checkInterrupted();
        if (key == null) return;
        stringState.put(key, value == null ? "" : value);
    }

    @Override
    public String getString(String key) {
        checkInterrupted();
        if (key == null) return "";
        String v = stringState.get(key);
        return v == null ? "" : v;
    }

    // ===== 字符串数组（一维）=====

    /** 取（或创建）某个数组。 */
    private List<String> array(String key) {
        if (key == null) key = "";
        List<String> l = stringLists.get(key);
        if (l == null) { l = new ArrayList<>(); stringLists.put(key, l); }
        return l;
    }

    @Override
    public void arrayAdd(String key, String value) {
        checkInterrupted();
        if (value == null) return;
        array(key).add(value);
    }

    @Override
    public void arrayAddOnce(String key, String value) {
        checkInterrupted();
        if (value == null) return;
        List<String> l = array(key);
        if (!l.contains(value)) l.add(value);
    }

    @Override
    public void arrayRemove(String key, String value) {
        checkInterrupted();
        if (value == null) return;
        array(key).remove(value);   // 只删第一个匹配
    }

    @Override
    public void arrayClear(String key) {
        checkInterrupted();
        array(key).clear();
    }

    @Override
    public int arraySize(String key) {
        checkInterrupted();
        return array(key).size();
    }

    @Override
    public String arrayGet(String key, int index) {
        checkInterrupted();
        List<String> l = array(key);
        if (index < 0 || index >= l.size()) return "";
        return l.get(index);
    }

    @Override
    public int arrayFind(String key, String value) {
        checkInterrupted();
        if (value == null) return -1;
        return array(key).indexOf(value);
    }

    @Override
    public String arrayJoin(String key, String separator) {
        checkInterrupted();
        return String.join(separator == null ? "" : separator, array(key));
    }

    // ===== 字符串二维数组（行 × 列）=====

    /** 取（或创建）某个二维数组，元素为「行」的列表。 */
    private List<List<String>> array2D(String key) {
        if (key == null) key = "";
        List<List<String>> t = stringTables.get(key);
        if (t == null) { t = new ArrayList<>(); stringTables.put(key, t); }
        return t;
    }

    /** 确保行数够（补空行），返回对应行。 */
    private List<String> array2DRow(List<List<String>> table, int row) {
        if (row < 0) row = 0;
        while (table.size() <= row) table.add(new ArrayList<>());
        return table.get(row);
    }

    @Override
    public void array2DClear(String key) {
        checkInterrupted();
        array2D(key).clear();
        array2DCols.remove(key == null ? "" : key);
    }

    @Override
    public void array2DSetCols(String key, int cols) {
        checkInterrupted();
        array2DCols.put(key == null ? "" : key, Math.max(0, cols));
    }

    @Override
    public void array2DSet(String key, int row, int col, String value) {
        checkInterrupted();
        if (row < 0 || col < 0) return;
        List<String> r = array2DRow(array2D(key), row);
        while (r.size() <= col) r.add("");
        r.set(col, value == null ? "" : value);
        // 列数取「设定值」与「实际写入过的最大列」的较大者
        String k = key == null ? "" : key;
        int cur = array2DCols.getOrDefault(k, 0);
        if (col + 1 > cur) array2DCols.put(k, col + 1);
    }

    @Override
    public String array2DGet(String key, int row, int col) {
        checkInterrupted();
        List<List<String>> t = array2D(key);
        if (row < 0 || row >= t.size()) return "";
        List<String> r = t.get(row);
        if (col < 0 || col >= r.size()) return "";
        return r.get(col);
    }

    @Override
    public int array2DRows(String key) {
        checkInterrupted();
        return array2D(key).size();
    }

    @Override
    public int array2DCols(String key) {
        checkInterrupted();
        Integer c = array2DCols.get(key == null ? "" : key);
        if (c != null && c > 0) return c;
        // 没显式设过列数：取所有行里最长的一行
        int max = 0;
        for (List<String> r : array2D(key)) max = Math.max(max, r.size());
        return max;
    }

    @Override
    public int array2DFind(String key, String value) {
        checkInterrupted();
        if (value == null) return -1;
        List<List<String>> t = array2D(key);
        for (int r = 0; r < t.size(); r++) {
            if (t.get(r).contains(value)) return r;
        }
        return -1;
    }

    @Override
    public String array2DRowJoin(String key, int row, String separator) {
        checkInterrupted();
        List<List<String>> t = array2D(key);
        if (row < 0 || row >= t.size()) return "";
        return String.join(separator == null ? "" : separator, t.get(row));
    }

    // ===== 玩家查询：识别"是谁按了按钮" =====

    @Override
    public String nearestPlayer() {
        return nearestPlayer(64.0);
    }

    @Override
    public String nearestPlayer(double radius) {
        checkInterrupted();
        return runOnMain(() -> {
            Level level = entity.getLevel();
            if (level == null) return "";
            BlockPos pos = entity.getBlockPos();
            double r = radius > 0 ? radius : 64.0;
            List<ServerPlayer> ps = level.getEntitiesOfClass(ServerPlayer.class,
                    new AABB(pos).inflate(r), p -> true);
            ServerPlayer best = null;
            double bestD = Double.MAX_VALUE;
            double cx = pos.getX() + 0.5, cy = pos.getY() + 0.5, cz = pos.getZ() + 0.5;
            for (ServerPlayer p : ps) {
                double d = p.distanceToSqr(cx, cy, cz);
                if (d < bestD) { bestD = d; best = p; }
            }
            return best == null ? "" : best.getName().getString();
        }, "");
    }

    @Override
    public int playerCount() {
        checkInterrupted();
        return runOnMain(() -> {
            Level level = entity.getLevel();
            if (level == null) return 0;
            BlockPos pos = entity.getBlockPos();
            return level.getEntitiesOfClass(ServerPlayer.class,
                    new AABB(pos).inflate(64), p -> true).size();
        }, 0);
    }

    // ===== 精确识别"是谁按了按钮"（读 PlayerUseTracker 记录）=====

    @Override
    public String whoUsed(int dx, int dy, int dz) {
        return whoUsed(dx, dy, dz, 20);
    }

    @Override
    public String whoUsed(int dx, int dy, int dz, int withinTicks) {
        checkInterrupted();
        return runOnMain(() -> {
            Level level = entity.getLevel();
            if (level == null) return "";
            BlockPos target = entity.getBlockPos().offset(dx, dy, dz);
            return PlayerUseTracker.whoUsed(level, target, withinTicks);
        }, "");
    }

    @Override
    public String whoUsedNearby(double radius) {
        return whoUsedNearby(radius, 20);
    }

    @Override
    public String whoUsedNearby(double radius, int withinTicks) {
        checkInterrupted();
        return runOnMain(() -> {
            Level level = entity.getLevel();
            if (level == null) return "";
            return PlayerUseTracker.whoUsedNearby(level, entity.getBlockPos(),
                    radius > 0 ? radius : 3.0, withinTicks);
        }, "");
    }

    // ===== 多方块通信总线：全局共享 Map，代码方块之间极速直传 =====
    // 用静态字段，所有方块实例共享同一 JVM 内的同一张表。读写为纯内存操作，不触碰世界/红石/网络，
    // 故不走 runOnMain（runOnMain 仅给"触碰世界"的操作用），直接在用户脚本线程读写即可，
    // 因此"毫秒内到达、完全不受游戏 tick 影响"——这正是比红石线快得多的原因。
    // 并发：用户脚本跑在后台线程池，多个方块可能同时读写，用 ConcurrentHashMap 保证原子安全。
    private static final java.util.concurrent.ConcurrentHashMap<String, Integer> BUS_INT = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.ConcurrentHashMap<String, String> BUS_STR = new java.util.concurrent.ConcurrentHashMap<>();

    @Override
    public void busSend(String channel, int value) {
        checkInterrupted();
        if (channel == null || channel.isEmpty()) return;
        BUS_INT.put(channel, value);
    }

    @Override
    public int busReceive(String channel) {
        checkInterrupted();
        if (channel == null || channel.isEmpty()) return 0;
        Integer v = BUS_INT.get(channel);
        return v == null ? 0 : v;
    }

    @Override
    public void busSendString(String channel, String value) {
        checkInterrupted();
        if (channel == null || channel.isEmpty()) return;
        BUS_STR.put(channel, value == null ? "" : value);
    }

    @Override
    public String busReceiveString(String channel) {
        checkInterrupted();
        if (channel == null || channel.isEmpty()) return "";
        String v = BUS_STR.get(channel);
        return v == null ? "" : v;
    }

    // ===== 第二窗口特效控制（客户端渲染）=====
    // 用户脚本经独立 ClassLoader 在客户端侧编译执行，可访问 codeblockmod.client 包；
    // 多人服/纯服务端无渲染窗口，统一 no-op（委托 CodeBlockModClient，内部判空 secondWindowRenderer）。

    @Override
    public void setLipColor(int r, int g, int b, int a) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.requestLipColor(r, g, b, a);
    }

    @Override
    public void clearLipColor() {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.clearLipColor();
    }

    @Override
    public void renderSecondWindow() {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.requestRenderUpdate();
    }

    @Override
    public void setSecondWindowSource(String source) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.setSecondWindowSource(source);
    }

    // ===== 可配置第二窗口（多窗口 + 自定义大小/位置/全屏/可关闭）=====
    // 委托 CodeBlockModClient → SecondWindowManager；仅客户端执行有效，多人服/纯服务端 no-op。
    // 这些调用是纯 GLFW 操作（不触碰世界/红石/网络），故不走 runOnMain，直接在脚本线程调用即可。

    @Override
    public String createSecondWindow(String id, int width, int height, int x, int y,
                                     boolean closable, boolean fullscreenCap, boolean resizable,
                                     boolean focusable) {
        checkInterrupted();
        return codeblockmod.client.CodeBlockModClient.createSecondWindow(id, width, height, x, y, closable, fullscreenCap, resizable, focusable);
    }

    @Override
    public void resizeSecondWindow(String id, int width, int height) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.resizeSecondWindow(id, width, height);
    }

    @Override
    public void toggleSecondWindowFullscreen(String id) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.toggleSecondWindowFullscreen(id);
    }

    @Override
    public void setSecondWindowColor(String id, float r, float g, float b, float a) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.setSecondWindowColor(id, r, g, b, a);
    }

    @Override
    public void setSecondWindowText(String id, String text) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.setSecondWindowText(id, text);
    }

    @Override
    public void setSecondWindowTextEx(String id, String text, int fontSize, int anchorX, int anchorY, int baseColor, int posX, int posY) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.setSecondWindowTextEx(id, text, fontSize, anchorX, anchorY, baseColor, posX, posY);
    }

    @Override
    public void setSecondWindowTextPos(String id, int posX, int posY) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.setSecondWindowTextPos(id, posX, posY);
    }

    @Override
    public void setSecondWindowTitle(String id, String title) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.setSecondWindowTitle(id, title);
    }

    @Override
    public void closeSecondWindow(String id) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.closeSecondWindow(id);
    }

    @Override
    public boolean hasSecondWindow(String id) {
        checkInterrupted();
        return codeblockmod.client.CodeBlockModClient.hasSecondWindow(id);
    }

    @Override
    public void clearSecondWindow(String id) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.clearSecondWindow(id);
    }

    @Override
    public void moveSecondWindow(String id, int x, int y) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.moveSecondWindow(id, x, y);
    }

    @Override
    public void moveSecondWindowBy(String id, int dx, int dy) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.moveSecondWindowBy(id, dx, dy);
    }

    @Override
    public void scaleSecondWindow(String id, int percent) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.scaleSecondWindow(id, percent);
    }

    @Override
    public void setSuppressMainRender(boolean suppress) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.setSuppressMainRender(suppress);
    }

    @Override
    public boolean isSuppressMainRender() {
        checkInterrupted();
        return codeblockmod.client.CodeBlockModClient.isSuppressMainRender();
    }

    @Override
    public void setSuppressWindow(String id, boolean suppress) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.setSuppressWindow(id, suppress);
    }

    @Override
    public void setWindowRegion(String id, int x, int y, int w, int h, int frameInterval) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.setSecondWindowRegion(id, x, y, w, h, frameInterval);
    }

    @Override
    public void setWindowRegionEffect(String id, int rotation, int mirror) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.setSecondWindowRegionEffect(id, rotation, mirror);
    }

    @Override
    public void setWindowRegionEffectDeg(String id, float degrees, int mirror) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.setSecondWindowRegionEffectDeg(id, degrees, mirror);
    }

    @Override
    public void setWindowCustomScreen(String id, String screenName, int frameInterval) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.setSecondWindowCustomScreen(id, screenName, frameInterval);
    }

    @Override
    public void setWindowRegionWarp(String id, String warpCsv) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.setSecondWindowRegionWarp(id, warpCsv);
    }

    @Override
    public void setWindowTaskbarGroup(String id, String group, String iconPath) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.setSecondWindowTaskbarGroup(id, group, iconPath);
    }

    @Override
    public boolean isWindowSuppressed(String id) {
        checkInterrupted();
        return codeblockmod.client.CodeBlockModClient.isWindowSuppressed(id);
    }

    @Override
    public String getF3Text() {
        checkInterrupted();
        return codeblockmod.client.CodeBlockModClient.getF3Text();
    }

    @Override
    public void setWindowRegionLasso(String id, String lassoCsv) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.setSecondWindowRegionLasso(id, lassoCsv);
    }

    @Override
    public void setWindowPicture(String id, String pictureName) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.setSecondWindowPicture(id, pictureName);
    }

    @Override
    public void setWindowVideo(String id, String videoName, boolean loop) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.setSecondWindowVideo(id, videoName, loop);
    }

    @Override
    public boolean playOrchestration(String file) {
        checkInterrupted();
        String t = file == null ? "" : file.trim();
        if (t.isEmpty()) return false;
        java.io.File f = new java.io.File(t);
        if (!f.isAbsolute()) {
            f = codeblockmod.util.CodeBlockPaths.programsDir().resolve(t).toFile();
        }
        return codeblockmod.client.CodeBlockModClient.playTimeline(f);
    }

    @Override
    public void stopOrchestration() {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.stopTimeline();
    }

    @Override
    public boolean hasF3Content() {
        checkInterrupted();
        return codeblockmod.client.CodeBlockModClient.hasF3Content();
    }

    @Override
    public void setF3MainSuppressed(boolean suppressed) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.setF3MainSuppressed(suppressed);
    }

    @Override
    public void setSecondWindowSource(String id, String source) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.setSecondWindowSource(id, source);
    }

    @Override
    public void setSecondWindowSource(String id, String source, int frameInterval) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.setSecondWindowSource(id, source, frameInterval);
    }

    @Override
    public void setSecondWindowPresetEnabled(boolean enabled) {
        checkInterrupted();
        codeblockmod.client.CodeBlockModClient.setSecondWindowPresetEnabled(enabled);
    }

    // ===== V3.44 Remote Transfer Block API =====

    @Override
    public void setRemoteId(String id) {
        checkInterrupted();
        entity.setRemoteId(id);
    }

    @Override
    public String getRemoteId() {
        checkInterrupted();
        return entity.getRemoteId();
    }

    @Override
    public void setRemotePair(String pairedId) {
        checkInterrupted();
        entity.setRemotePair(pairedId);
    }

    @Override
    public String getRemotePair() {
        checkInterrupted();
        return entity.getRemotePair();
    }

    @Override
    public void setRemoteFace(int face) {
        checkInterrupted();
        entity.setRemoteFace(face);
    }

    @Override
    public int getRemoteSignal(int channel) {
        checkInterrupted();
        if (entity.getLevel() instanceof ServerLevel sl) {
            return codeblockmod.block.RemoteTransferBlockEntity.getSignalForCodeBlock(entity.getRemotePair(), channel, sl);
        }
        return 0;
    }

    @Override
    public void setRemoteSignal(int channel, int value) {
        checkInterrupted();
        if (entity.getLevel() instanceof ServerLevel sl) {
            codeblockmod.block.RemoteTransferBlockEntity.sendToPaired(entity.getRemotePair(), channel, value, sl);
        }
    }

    @Override
    public void unbindRemote() {
        checkInterrupted();
        entity.setRemotePair("");
    }
}
