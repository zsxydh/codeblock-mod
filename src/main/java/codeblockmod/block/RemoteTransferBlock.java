package codeblockmod.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;

public class RemoteTransferBlock extends Block implements EntityBlock {

    public RemoteTransferBlock(net.minecraft.resources.ResourceKey<net.minecraft.world.level.block.Block> key) {
        super(Properties.of()
                .strength(-1.0f, 3_600_000.0f)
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

    private static long lastSigLog = 0;

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        if (level instanceof Level l) {
            BlockEntity be = l.getBlockEntity(pos);
            if (be instanceof RemoteTransferBlockEntity rbe) {
                int sendFace = rbe.getSendFace();
                // sendFace >= 0 时只从指定面输出信号；-1 时全面输出
                int result;
                if (sendFace >= 0 && direction.getOpposite().ordinal() != sendFace) {
                    result = 0;
                } else {
                    result = rbe.isPowered() ? 15 : 0;
                }
                // 调试日志：节流 300ms，红石粉查询频繁避免刷屏
                long now = System.currentTimeMillis();
                if (now - lastSigLog > 300) {
                    lastSigLog = now;
                    System.err.println("[RTB] getSignal pos=" + pos + " dir=" + direction
                            + " sendFace=" + sendFace + " powered=" + rbe.isPowered()
                            + " ownId=" + rbe.getOwnId() + " -> returns " + result);
                }
                return result;
            }
        }
        return 0;
    }

    @Override
    protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return getSignal(state, level, pos, direction);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock, Orientation orientation, boolean isMoving) {
        System.err.println("[RTB] neighborChanged fired pos=" + pos + " client=" + level.isClientSide() + " neighbor=" + neighborBlock);
        super.neighborChanged(state, level, pos, neighborBlock, orientation, isMoving);
        if (!level.isClientSide()) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof RemoteTransferBlockEntity rbe) {
                // 检查邻居是否有红石信号（getSignal 检测强信号+弱信号，getDirectSignal 只检测强信号）
                boolean p = false;
                int maxSig = 0;
                for (Direction dir : Direction.values()) {
                    int s = level.getSignal(pos.relative(dir), dir.getOpposite());
                    if (s > maxSig) maxSig = s;
                    if (s > 0) {
                        p = true;
                    }
                }
                boolean wasPowered = rbe.isPowered();
                System.err.println("[RTB] neighborChanged pos=" + pos
                        + " ownId=" + rbe.getOwnId() + " pairedId=" + rbe.getPairedId()
                        + " maxNeighborSignal=" + maxSig
                        + " powered: " + wasPowered + " -> " + p);
                rbe.setPowered(p);

                // 自身供电状态变化时通知自己的红石网络
                if (p != wasPowered) {
                    level.updateNeighbourForOutputSignal(pos, codeblockmod.CodeBlockMod.REMOTE_TRANSFER_BLOCK);
                }

                // 把供电状态镜像到配对方块，并通知其红石网络
                String pairedId = rbe.getPairedId();
                if (pairedId != null && !pairedId.isEmpty()) {
                    BlockPos pairedPos = RemoteTransferBlockEntity.findPaired(pairedId);
                    System.err.println("[RTB] findPaired(" + pairedId + ") = " + pairedPos);
                    if (pairedPos != null) {
                        BlockEntity pairedBe = level.getBlockEntity(pairedPos);
                        System.err.println("[RTB] paired BE at " + pairedPos + " = "
                                + (pairedBe == null ? "null" : pairedBe.getClass().getSimpleName()));
                        if (pairedBe instanceof RemoteTransferBlockEntity pairedRbe) {
                            System.err.println("[RTB] mirror powered=" + p + " to " + pairedPos
                                    + " (was " + pairedRbe.isPowered() + ")");
                            pairedRbe.setPowered(p);
                        }
                        level.updateNeighbourForOutputSignal(pairedPos, codeblockmod.CodeBlockMod.REMOTE_TRANSFER_BLOCK);
                    }
                }
            }
        }
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return openPanel(level, pos, player);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return openPanel(level, pos, player);
    }

    private InteractionResult openPanel(Level level, BlockPos pos, Player player) {
        System.err.println("[CodeBlockMod] RTB right-click: client=" + level.isClientSide() + " pos=" + pos);
        if (level.isClientSide()) {
            BlockEntity be = level.getBlockEntity(pos);
            System.err.println("[CodeBlockMod] RTB BE: " + (be != null ? be.getClass().getSimpleName() : "null"));
            if (be instanceof RemoteTransferBlockEntity rbe) {
                System.err.println("[CodeBlockMod] Opening RTB screen...");
                net.minecraft.client.Minecraft.getInstance().setScreenAndShow(
                    new codeblockmod.client.RemoteTransferScreen(rbe));
                System.err.println("[CodeBlockMod] setScreenAndShow done.");
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.SUCCESS;
    }
}
