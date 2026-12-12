package codeblockmod.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class RemoteTransferBlockEntity extends BlockEntity {

    private String ownId = "";
    private String pairedId = "";
    private int sendFace = -1;
    private int recvFace = -1;

    private static final Map<String, BlockPos> ID_REGISTRY = new ConcurrentHashMap<>();
    private static final Map<String, String> PAIR_MAP = new ConcurrentHashMap<>();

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
        String ownId = PAIR_MAP.get(pairedId);
        if (ownId == null) return null;
        return ID_REGISTRY.get(ownId);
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
