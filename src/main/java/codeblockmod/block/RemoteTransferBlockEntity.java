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

import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

public class RemoteTransferBlockEntity extends BlockEntity {

    private String ownId = "";
    private String pairedId = "";
    private int sendFace = -1;
    private int recvFace = -1;

    private static final Map<String, BlockPos> ID_REGISTRY = new ConcurrentHashMap<>();
    private static final Map<String, String> PAIR_MAP = new ConcurrentHashMap<>();

    /** 待处理的配置更新（由 Screen 在客户端入队，服务端 tick 出队处理）。 */
    private static final Queue<int[]> PENDING_POS = new ConcurrentLinkedQueue<>();
    private static final Queue<String[]> PENDING_DATA = new ConcurrentLinkedQueue<>();

    /** 待信号评估的方块（BE 加载进世界时入队，服务端 tick 出队评估——覆盖红石块早已存在的场景）。 */
    private static final java.util.Set<BlockPos> PENDING_EVAL = ConcurrentHashMap.newKeySet();

    @Override
    public void setLevel(net.minecraft.world.level.Level level) {
        super.setLevel(level);
        // 服务端方块加载进世界：红石块可能早就摆在旁边（neighborChanged 不会触发），排队主动评估一次
        if (level != null && !level.isClientSide()) {
            PENDING_EVAL.add(getBlockPos());
        }
    }

    /** 客户端 Screen 保存时调用：入队配置更新，服务端下一 tick 处理。 */
    public static void queueUpdate(BlockPos pos, String ownId, String pairedId, int sendFace) {
        PENDING_POS.add(new int[]{pos.getX(), pos.getY(), pos.getZ()});
        PENDING_DATA.add(new String[]{ownId, pairedId, String.valueOf(sendFace)});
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

    /** 对单个方块触发信号评估（含镜像到配对方块）。 */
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
                        + " pairedId=" + data[1] + " face=" + data[2]);
                rbe.setOwnId(data[0]);
                rbe.setPairedId(data[1]);
                try { rbe.setSendFace(Integer.parseInt(data[2])); } catch (Exception e) { rbe.setSendFace(-1); }
                rbe.setChanged();
                level.sendBlockUpdated(pos, level.getBlockState(pos), level.getBlockState(pos), Block.UPDATE_ALL);
                // 配置就绪：立即评估自身信号（红石块可能早已在旁边）并镜像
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

    public RemoteTransferBlockEntity(BlockPos pos, BlockState state) {
        super(codeblockmod.CodeBlockMod.REMOTE_TRANSFER_ENTITY, pos, state);
    }

    public String getOwnId() { return ownId; }
    public String getPairedId() { return pairedId; }
    public int getSendFace() { return sendFace; }

    public void setOwnId(String id) {
        if (ownId != null && !ownId.isEmpty()) ID_REGISTRY.remove(ownId, getBlockPos());
        this.ownId = (id == null) ? "" : id.trim();
        if (!this.ownId.isEmpty()) ID_REGISTRY.put(this.ownId, getBlockPos().immutable());
    }

    public void setPairedId(String id) {
        this.pairedId = (id == null) ? "" : id.trim();
        if (!this.pairedId.isEmpty()) PAIR_MAP.put(this.pairedId, this.ownId);
    }

    public void setSendFace(int face) { this.sendFace = face; }

    public static BlockPos findPaired(String pairedId) {
        if (pairedId == null || pairedId.isEmpty()) return null;
        return ID_REGISTRY.get(pairedId);
    }

    public int getRemoteSignal(int channel) {
        if (pairedId == null || pairedId.isEmpty()) return 0;
        BlockPos pairedPos = findPaired(pairedId);
        if (pairedPos == null || getLevel() == null) return 0;
        // Read paired block's signal directly (no recursion via hasSignal)
        var pairedBe = ((net.minecraft.world.level.Level) getLevel()).getBlockEntity(pairedPos);
        if (pairedBe instanceof RemoteTransferBlockEntity rbe) {
            return rbe.getSignalFromNeighbors(channel);
        }
        return 0;
    }

    /** Read own local input signal (for API getRemoteSignal on the paired side). */
    public int getSignalFromNeighbors(int channel) {
        return localPowered ? 15 : 0;
    }

    /** 语义拆分：localPowered = 自己邻居的供电（输入）；remotePowered = 配对方块传来的信号（输出源）。
     * 之前单字段 powered 混两种语义，双向镜像时互相覆盖导致信号丢失。 */
    private boolean localPowered = false;
    private boolean remotePowered = false;

    public void setLocalPowered(boolean p) { this.localPowered = p; }
    public boolean isLocalPowered() { return localPowered; }
    public void setRemotePowered(boolean p) { this.remotePowered = p; }
    public boolean isRemotePowered() { return remotePowered; }

    public void sendRemoteSignal(int channel, int value) {
        if (pairedId == null || pairedId.isEmpty()) return;
        BlockPos pairedPos = findPaired(pairedId);
        if (pairedPos == null || getLevel() == null) return;
        BlockEntity pairedBe = getLevel().getBlockEntity(pairedPos);
        if (pairedBe instanceof RemoteTransferBlockEntity pairedRbe) {
            pairedRbe.setRemotePowered(value > 0);
        }
        getLevel().updateNeighbourForOutputSignal(pairedPos, codeblockmod.CodeBlockMod.REMOTE_TRANSFER_BLOCK);
    }

    @Override
    protected void saveAdditional(net.minecraft.world.level.storage.ValueOutput tag) {
        super.saveAdditional(tag);
        tag.putString("ownId", ownId);
        tag.putString("pairedId", pairedId);
        tag.putInt("sendFace", sendFace);
        tag.putBoolean("localPowered", localPowered);
        tag.putBoolean("remotePowered", remotePowered);
    }

    @Override
    protected void loadAdditional(net.minecraft.world.level.storage.ValueInput tag) {
        super.loadAdditional(tag);
        ownId = tag.getStringOr("ownId", "");
        pairedId = tag.getStringOr("pairedId", "");
        sendFace = tag.getIntOr("sendFace", -1);
        localPowered = tag.getBooleanOr("localPowered", false);
        remotePowered = tag.getBooleanOr("remotePowered", false);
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
        tag.putInt("sendFace", sendFace);
        tag.putBoolean("localPowered", localPowered);
        tag.putBoolean("remotePowered", remotePowered);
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
            return rbe.getRemoteSignal(channel);
        }
        return 0;
    }

    public static void sendToPaired(String pairedId, int channel, int value, ServerLevel level) {
        if (pairedId == null || pairedId.isEmpty() || level == null) return;
        BlockPos pairedPos = findPaired(pairedId);
        if (pairedPos == null) return;
        BlockEntity pairedBe = level.getBlockEntity(pairedPos);
        if (pairedBe instanceof RemoteTransferBlockEntity pairedRbe) {
            pairedRbe.setRemotePowered(value > 0);
        }
        level.updateNeighbourForOutputSignal(pairedPos, codeblockmod.CodeBlockMod.REMOTE_TRANSFER_BLOCK);
    }
}
