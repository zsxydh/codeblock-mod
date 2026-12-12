package codeblockmod.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

public class RemoteTransferBlockEntity extends BlockEntity {

    private String ownId = "";
    private String pairedId = "";

    /**
     * 多组端口配置。索引=组号，值=端口号(0下 1上 2北 3南 4西 5东)。
     * 配对规则：A 与 B 的「同组号」端口互相桥接（A 第 i 组端口 ↔ B 第 i 组端口）。
     * 有效组数 = min(A.ports.size, B.ports.size)——单边缺失的组不配对、不生效。
     * 列表为空 = 全向模式（兼容旧行为：任意面输入 → 对方任意面输出）。
     */
    private final List<Integer> ports = new ArrayList<>();

    /** 每组本地输入状态（组 i 的端口面检测到红石信号）。 */
    private boolean[] localPowered = new boolean[0];

    /** 旧字段兼容：曾用 sendFace 单值，迁移为第一组端口。 */
    private int legacySendFace = -2; // -2 = 未读旧存档

    private static final Map<String, BlockPos> ID_REGISTRY = new ConcurrentHashMap<>();
    private static final Map<String, String> PAIR_MAP = new ConcurrentHashMap<>();

    /** 待处理的配置更新（由 Screen 在客户端入队，服务端 tick 出队处理）。 */
    private static final Queue<int[]> PENDING_POS = new ConcurrentLinkedQueue<>();
    private static final Queue<String[]> PENDING_DATA = new ConcurrentLinkedQueue<>();

    /** 待信号评估的方块（BE 加载进世界时入队，服务端 tick 出队评估——覆盖红石块早已存在的场景）。 */
    private static final java.util.Set<BlockPos> PENDING_EVAL = ConcurrentHashMap.newKeySet();

    public RemoteTransferBlockEntity(BlockPos pos, BlockState state) {
        super(codeblockmod.CodeBlockMod.REMOTE_TRANSFER_ENTITY, pos, state);
    }

    @Override
    public void setLevel(net.minecraft.world.level.Level level) {
        super.setLevel(level);
        // 服务端方块加载进世界：红石块可能早就摆在旁边（neighborChanged 不会触发），排队主动评估一次
        if (level != null && !level.isClientSide()) {
            PENDING_EVAL.add(getBlockPos());
        }
    }

    public String getOwnId() { return ownId; }
    public String getPairedId() { return pairedId; }

    /** 兼容单端口场景：第一组端口（无组返回 -1=全向）。 */
    public int getSendFace() {
        migrateLegacy();
        return ports.isEmpty() ? -1 : ports.get(0);
    }

    public List<Integer> getPorts() {
        migrateLegacy();
        return ports;
    }

    public void setPorts(List<Integer> list) {
        ports.clear();
        if (list != null) {
            for (Integer v : list) {
                if (v == null) continue;
                int p = v;
                if (p < -1 || p > 5) p = -1;
                ports.add(p);
            }
        }
        syncStateSize();
    }

    /** 旧存档迁移：sendFace >= 0 → [sendFace]；-1 → 空（全向）。 */
    private void migrateLegacy() {
        if (legacySendFace != -2) return;
        // legacySendFace 由 loadAdditional 设置；构造时默认 -2 表示"尚未迁移"
        // 首次 getPorts/getSendFace 触发迁移
        if (legacySendFace >= 0 && ports.isEmpty()) {
            ports.add(legacySendFace);
        }
        legacySendFace = -3; // 已迁移
        syncStateSize();
    }

    private void syncStateSize() {
        if (localPowered.length != ports.size()) {
            boolean[] old = localPowered;
            localPowered = new boolean[ports.size()];
            for (int i = 0; i < Math.min(old.length, localPowered.length); i++) {
                localPowered[i] = old[i];
            }
        }
    }

    public void setLocalPowered(int group, boolean p) {
        syncStateSize();
        if (group >= 0 && group < localPowered.length) localPowered[group] = p;
    }

    public boolean isLocalPowered(int group) {
        syncStateSize();
        return group >= 0 && group < localPowered.length && localPowered[group];
    }

    /** 全向模式（无端口组）：任意面有信号即本地通电。 */
    public void setLocalPowered(boolean p) {
        // 保留给全向模式的旧接口：设置所有组
        syncStateSize();
        for (int i = 0; i < localPowered.length; i++) localPowered[i] = p;
    }

    public boolean isLocalPowered() {
        syncStateSize();
        for (boolean b : localPowered) if (b) return true;
        return false;
    }

    /** 查询指定端口面是否有本组输入（按输出面反查：自己第 i 组端口=该面 且 local[i]）。 */
    public boolean isPortPowered(int face) {
        migrateLegacy();
        for (int i = 0; i < ports.size(); i++) {
            if (ports.get(i) == face && isLocalPowered(i)) return true;
        }
        return false;
    }

    /** 端口列表序列化（网络/队列传输用）："0,1,2" 形式；空列表=""（全向）。 */
    public static String serializePorts(List<Integer> list) {
        if (list == null || list.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(list.get(i));
        }
        return sb.toString();
    }

    public static List<Integer> parsePorts(String s) {
        List<Integer> out = new ArrayList<>();
        if (s == null || s.isBlank()) return out;
        for (String part : s.split(",")) {
            try {
                int v = Integer.parseInt(part.trim());
                if (v >= -1 && v <= 5) out.add(v);
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    public void setOwnId(String id) {
        if (ownId != null && !ownId.isEmpty()) ID_REGISTRY.remove(ownId, getBlockPos());
        this.ownId = (id == null) ? "" : id.trim();
        if (!this.ownId.isEmpty()) ID_REGISTRY.put(this.ownId, getBlockPos().immutable());
    }

    public void setPairedId(String id) {
        this.pairedId = (id == null) ? "" : id.trim();
        if (!this.pairedId.isEmpty()) PAIR_MAP.put(this.pairedId, this.ownId);
    }

    public static BlockPos findPaired(String pairedId) {
        if (pairedId == null || pairedId.isEmpty()) return null;
        return ID_REGISTRY.get(pairedId);
    }

    /** 客户端 Screen 保存时调用：入队配置更新，服务端下一 tick 处理。 */
    public static void queueUpdate(BlockPos pos, String ownId, String pairedId, List<Integer> portList) {
        PENDING_POS.add(new int[]{pos.getX(), pos.getY(), pos.getZ()});
        PENDING_DATA.add(new String[]{ownId, pairedId, serializePorts(portList)});
    }

    /** 找到方块所在的服务端 level（先主世界，再匹配玩家所在维度）。 */
    private static ServerLevel findLevel(net.minecraft.server.MinecraftServer server, BlockPos pos) {
        ServerLevel level = server.overworld();
        if (level.getBlockEntity(pos) != null) return level;
        for (var p : server.getPlayerList().getPlayers()) {
            if (p.level() instanceof ServerLevel sl && sl.getBlockEntity(pos) != null) return sl;
        }
        return null;
    }

    /** 对单个方块触发信号评估（含传输到配对方块）。 */
    private static void evaluate(ServerLevel level, BlockPos pos) {
        if (level.getBlockState(pos).getBlock() instanceof RemoteTransferBlock rtb) {
            rtb.evaluateSignal(level, pos);
        }
    }

    /** 服务端 tick 时调用：处理配置更新 + 方块加载后的首次信号评估。 */
    public static void processPendingUpdates(net.minecraft.server.MinecraftServer server) {
        // ① 配置更新：写 NBT 后立即对自身和配对方块触发信号评估
        while (!PENDING_POS.isEmpty()) {
            int[] posArr = PENDING_POS.poll();
            String[] data = PENDING_DATA.poll();
            if (data == null) continue;
            BlockPos pos = new BlockPos(posArr[0], posArr[1], posArr[2]);
            ServerLevel level = findLevel(server, pos);
            if (level == null) continue;
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof RemoteTransferBlockEntity rbe) {
                System.err.println("[RTB] pending update applied pos=" + pos + " ownId=" + data[0]
                        + " pairedId=" + data[1] + " ports=" + data[2]);
                rbe.setOwnId(data[0]);
                rbe.setPairedId(data[1]);
                rbe.setPorts(parsePorts(data[2]));
                rbe.setChanged();
                level.sendBlockUpdated(pos, level.getBlockState(pos), level.getBlockState(pos), Block.UPDATE_ALL);
                // 配置就绪：立即评估自身信号并传输
                evaluate(level, pos);
                // 配对方块也评估一次（它可能也早就有电源在旁边）
                BlockPos paired = findPaired(data[1]);
                if (paired != null) evaluate(level, paired);
            }
        }
        // ② BE 加载进世界后的首次评估（红石块早已存在的场景）
        if (!PENDING_EVAL.isEmpty()) {
            for (BlockPos pos : PENDING_EVAL) {
                ServerLevel level = findLevel(server, pos);
                if (level != null) {
                    evaluate(level, pos);
                }
                PENDING_EVAL.remove(pos);
            }
        }
    }

    public int getRemoteSignal(int channel) {
        if (pairedId == null || pairedId.isEmpty()) return 0;
        BlockPos pairedPos = findPaired(pairedId);
        if (pairedPos == null || getLevel() == null) return 0;
        var pairedBe = ((net.minecraft.world.level.Level) getLevel()).getBlockEntity(pairedPos);
        if (pairedBe instanceof RemoteTransferBlockEntity rbe) {
            return rbe.isLocalPowered() ? 15 : 0;
        }
        return 0;
    }

    @Override
    protected void saveAdditional(net.minecraft.world.level.storage.ValueOutput tag) {
        super.saveAdditional(tag);
        tag.putString("ownId", ownId);
        tag.putString("pairedId", pairedId);
        tag.putString("ports", serializePorts(ports));
        tag.putBoolean("allLocalPowered", isLocalPowered());
    }

    @Override
    protected void loadAdditional(net.minecraft.world.level.storage.ValueInput tag) {
        super.loadAdditional(tag);
        ownId = tag.getStringOr("ownId", "");
        pairedId = tag.getStringOr("pairedId", "");
        String portsStr = tag.getStringOr("ports", null);
        if (portsStr != null) {
            ports.clear();
            ports.addAll(parsePorts(portsStr));
        } else {
            // 旧存档：sendFace 单值迁移
            ports.clear();
            int legacy = tag.getIntOr("sendFace", -1);
            if (legacy >= 0) ports.add(legacy);
        }
        syncStateSize();
        if (tag.getBooleanOr("allLocalPowered", false)) {
            for (int i = 0; i < localPowered.length; i++) localPowered[i] = true;
        }
        if (!ownId.isEmpty()) ID_REGISTRY.put(ownId, getBlockPos().immutable());
        if (!pairedId.isEmpty()) PAIR_MAP.put(pairedId, ownId);
    }

    /** 把配置同步到客户端（照搬 CodeBlockEntity 的模式），否则 Screen 读的客户端 BE 永远是空值。 */
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = saveCustomOnly(registries);
        tag.putString("ownId", ownId);
        tag.putString("pairedId", pairedId);
        tag.putString("ports", serializePorts(ports));
        return tag;
    }

    public static void clearRegistry(BlockPos pos) {
        ID_REGISTRY.entrySet().removeIf(e -> e.getValue().equals(pos));
    }

    public static int getSignalForCodeBlock(String pairedId, int channel, ServerLevel level) {
        if (pairedId == null || pairedId.isEmpty() || level == null) return 0;
        BlockPos pairedPos = findPaired(pairedId);
        if (pairedPos == null) return 0;
        BlockEntity be = level.getBlockEntity(pairedPos);
        if (be instanceof RemoteTransferBlockEntity rbe) {
            return rbe.isLocalPowered() ? 15 : 0;
        }
        return 0;
    }

    /** 代码 API：向配对方块发送信号（设置对方所有组为接收态——供代码方块输出）。 */
    public static void sendToPaired(String pairedId, int channel, int value, ServerLevel level) {
        // 代码 API 暂用全向语义：让对方以"任意端口输出"
        if (pairedId == null || pairedId.isEmpty() || level == null) return;
        BlockPos pairedPos = findPaired(pairedId);
        if (pairedPos == null) return;
        BlockEntity pairedBe = level.getBlockEntity(pairedPos);
        if (pairedBe instanceof RemoteTransferBlockEntity pairedRbe) {
            pairedRbe.setLocalPowered(value > 0);
        }
        level.updateNeighbourForOutputSignal(pairedPos, codeblockmod.CodeBlockMod.REMOTE_TRANSFER_BLOCK);
    }
}
