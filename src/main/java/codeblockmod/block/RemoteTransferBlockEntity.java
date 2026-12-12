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

    /** 客户端 Screen 保存时调用：入队配置更新，服务端下一 tick 处理。 */
    public static void queueUpdate(BlockPos pos, String ownId, String pairedId, int sendFace) {
        PENDING_POS.add(new int[]{pos.getX(), pos.getY(), pos.getZ()});
        PENDING_DATA.add(new String[]{ownId, pairedId, String.valueOf(sendFace)});
    }

    /** 服务端 tick 时调用：处理所有待更新的配置，直接改服务端 BlockEntity 并写 NBT。 */
    public static void processPendingUpdates(net.minecraft.server.MinecraftServer server) {
        while (!PENDING_POS.isEmpty()) {
            int[] posArr = PENDING_POS.poll();
            String[] data = PENDING_DATA.poll();
            if (data == null) continue;
            BlockPos pos = new BlockPos(posArr[0], posArr[1], posArr[2]);
            // 单人模式：主世界；先试 overworld，找不到再遍历玩家所在维度
            ServerLevel level = server.overworld();
            BlockEntity be = level.getBlockEntity(pos);
            if (!(be instanceof RemoteTransferBlockEntity)) {
                // 尝试其他维度（玩家所在的 level）
                for (var p : server.getPlayerList().getPlayers()) {
                    if (p.level() instanceof ServerLevel sl) {
                        BlockEntity be2 = sl.getBlockEntity(pos);
                        if (be2 instanceof RemoteTransferBlockEntity) {
                            be = be2;
                            level = sl;
                            break;
                        }
                    }
                }
            }
            if (be instanceof RemoteTransferBlockEntity rbe) {
                System.err.println("[RTB] pending update applied pos=" + pos + " ownId=" + data[0]
                        + " pairedId=" + data[1] + " face=" + data[2]);
                rbe.setOwnId(data[0]);
                rbe.setPairedId(data[1]);
                try { rbe.setSendFace(Integer.parseInt(data[2])); } catch (Exception e) { rbe.setSendFace(0); }
                rbe.setChanged();
                level.updateNeighbourForOutputSignal(pos, codeblockmod.CodeBlockMod.REMOTE_TRANSFER_BLOCK);
                // 触发 BE 数据同步到客户端（照搬 CodeBlockEntity 的模式）
                level.sendBlockUpdated(pos, level.getBlockState(pos), level.getBlockState(pos), Block.UPDATE_ALL);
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

    /** Read neighbor signal on a specific face without calling getSignal (avoids recursion). */
    public int getSignalFromNeighbors(int channel) {
        // Check if this block is powered by redstone (stored state, updated by neighborChanged)
        return powered ? 15 : 0;
    }

    private boolean powered = false;

    public void setPowered(boolean p) { this.powered = p; }
    public boolean isPowered() { return powered; }

    public void sendRemoteSignal(int channel, int value) {
        if (pairedId == null || pairedId.isEmpty()) return;
        BlockPos pairedPos = findPaired(pairedId);
        if (pairedPos == null || getLevel() == null) return;
        BlockEntity pairedBe = getLevel().getBlockEntity(pairedPos);
        if (pairedBe instanceof RemoteTransferBlockEntity pairedRbe) {
            pairedRbe.setPowered(value > 0);
        }
        getLevel().updateNeighbourForOutputSignal(pairedPos, codeblockmod.CodeBlockMod.REMOTE_TRANSFER_BLOCK);
    }

    @Override
    protected void saveAdditional(net.minecraft.world.level.storage.ValueOutput tag) {
        super.saveAdditional(tag);
        tag.putString("ownId", ownId);
        tag.putString("pairedId", pairedId);
        tag.putInt("sendFace", sendFace);
        tag.putBoolean("powered", powered);
    }

    @Override
    protected void loadAdditional(net.minecraft.world.level.storage.ValueInput tag) {
        super.loadAdditional(tag);
        ownId = tag.getStringOr("ownId", "");
        pairedId = tag.getStringOr("pairedId", "");
        sendFace = tag.getIntOr("sendFace", -1);
        powered = tag.getBooleanOr("powered", false);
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
        tag.putBoolean("powered", powered);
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
            pairedRbe.setPowered(value > 0);
        }
        level.updateNeighbourForOutputSignal(pairedPos, codeblockmod.CodeBlockMod.REMOTE_TRANSFER_BLOCK);
    }
}
