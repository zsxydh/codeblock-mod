package codeblockmod.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.Orientation;

public class RemoteTransferBlock extends Block implements EntityBlock {

    public RemoteTransferBlock(net.minecraft.resources.ResourceKey<net.minecraft.world.level.block.Block> key) {
        super(Properties.of()
                .strength(2.0f, 6.0f)
                .sound(net.minecraft.world.level.block.SoundType.METAL)
                .isRedstoneConductor((state, level, pos) -> false)
                .setId(key));
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new RemoteTransferBlockEntity(pos, state);
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        if (level instanceof Level l) {
            BlockEntity be = l.getBlockEntity(pos);
            if (be instanceof RemoteTransferBlockEntity rbe) {
                return rbe.getRemoteSignal(direction.ordinal());
            }
        }
        return 0;
    }

    @Override
    protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return getSignal(state, level, pos, direction);
    }
}
