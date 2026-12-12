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
                    // 输出 = 配对方块传来的信号（remotePowered），不是自己的本地输入
                    result = rbe.isRemotePowered() ? 15 : 0;
                }
                // 调试日志：节流 300ms，红石粉查询频繁避免刷屏
                long now = System.currentTimeMillis();
                if (now - lastSigLog > 300) {
                    lastSigLog = now;
                    System.err.println("[RTB] getSignal pos=" + pos + " dir=" + direction
                            + " sendFace=" + sendFace + " remote=" + rbe.isRemotePowered()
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
        super.neighborChanged(state, level, pos, neighborBlock, orientation, isMoving);
        if (!level.isClientSide()) {
            evaluateSignal(level, pos);
        }
    }

    /**
     * 评估本方块的红石供电状态并镜像到配对方块。
     * 三个触发场景：①邻居变化（neighborChanged）②方块加载进世界（BE setLevel）③配置保存后（processPendingUpdates）。
     * 场景②③至关重要：红石块早就摆在旁边、进游戏后不变 → neighborChanged 永不触发，
     * 必须在加载/保存时主动评估一次，否则信号永远传不过去。
     */
    public void evaluateSignal(Level level, BlockPos pos) {
        if (level.isClientSide()) return;
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof RemoteTransferBlockEntity rbe)) return;

        // 检查邻居是否有红石信号（getSignal 检测强信号+弱信号）
        boolean p = false;
        int maxSig = 0;
        for (Direction dir : Direction.values()) {
            int s = level.getSignal(pos.relative(dir), dir.getOpposite());
            if (s > maxSig) maxSig = s;
            if (s > 0) {
                p = true;
            }
        }
        boolean wasLocal = rbe.isLocalPowered();
        System.err.println("[RTB] evaluate pos=" + pos + " localSignal=" + maxSig
                + " local: " + wasLocal + " -> " + p);
        rbe.setLocalPowered(p);

        // 把本地输入传输给配对方块（对方输出 remotePowered = 本地输入 localPowered），并通知其红石网络
        String pairedId = rbe.getPairedId();
        if (pairedId != null && !pairedId.isEmpty()) {
            BlockPos pairedPos = RemoteTransferBlockEntity.findPaired(pairedId);
            if (pairedPos != null) {
                BlockEntity pairedBe = level.getBlockEntity(pairedPos);
                if (pairedBe instanceof RemoteTransferBlockEntity pairedRbe) {
                    System.err.println("[RTB] transfer local=" + p + " to " + pairedPos);
                    pairedRbe.setRemotePowered(p);
                }
                // 双保险通知：updateNeighbourForOutputSignal 走红石网络，
                // updateNeighborsAt 直接触发邻居方块（活塞/粉）的 neighborChanged——活塞只认这个
                level.updateNeighbourForOutputSignal(pairedPos, codeblockmod.CodeBlockMod.REMOTE_TRANSFER_BLOCK);
                level.updateNeighborsAt(pairedPos, codeblockmod.CodeBlockMod.REMOTE_TRANSFER_BLOCK);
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
