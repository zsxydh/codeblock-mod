package codeblockmod.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.Orientation;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * V3.43 远程传输方块：零延迟零衰减红石中继。
 * 任意 RemoteTransferBlock 收到红石信号 → 立即广播到所有其他 RemoteTransferBlock（同刻），
 * 信号强度不衰减（全 15），不受 15 格线缆限制（无线中继，无"压线"问题）。
 */
public class RemoteTransferBlock extends Block {

    private static final Set<BlockPos> PLACED = ConcurrentHashMap.newKeySet();

    public RemoteTransferBlock(net.minecraft.resources.ResourceKey<net.minecraft.world.level.block.Block> key) {
        super(Properties.of()
                .strength(2.0f, 6.0f)
                .sound(net.minecraft.world.level.block.SoundType.METAL)
                .isRedstoneConductor((state, level, pos) -> false)
                .setId(key));
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return ((Level) level).hasNeighborSignal(pos) ? 15 : 0;
    }

    @Override
    protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return ((Level) level).hasNeighborSignal(pos) ? 15 : 0;
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos,
                                  Block neighborBlock, Orientation orientation, boolean isMoving) {
        super.neighborChanged(state, level, pos, neighborBlock, orientation, isMoving);
        if (level.isClientSide()) return;
        PLACED.add(pos.immutable());
        for (BlockPos other : PLACED) {
            if (other.equals(pos)) continue;
            BlockState s = level.getBlockState(other);
            if (s.getBlock() instanceof RemoteTransferBlock) {
                level.updateNeighborsAt(other, this);
            }
        }
    }
}
