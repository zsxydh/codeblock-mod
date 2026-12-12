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

import java.util.List;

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

    /**
     * 输出逻辑：红石组件（粉/活塞）查询本方块时调用。
     * 多组配对：本方块第 i 组端口 == 查询面 且 配对方块第 i 组有输入 → 输出 15。
     * 单边缺失的组不配对（有效组数 = min(双方组数)）。
     * 全向模式（任一方无组配置）：对方任意输入 → 本方块全向输出。
     */
    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        if (level instanceof Level l) {
            BlockEntity be = l.getBlockEntity(pos);
            if (be instanceof RemoteTransferBlockEntity rbe) {
                String pairedId = rbe.getPairedId();
                if (pairedId == null || pairedId.isEmpty()) return 0;
                BlockPos pairedPos = RemoteTransferBlockEntity.findPaired(pairedId);
                if (pairedPos == null) return 0;
                BlockEntity pairedBe = l.getBlockEntity(pairedPos);
                if (!(pairedBe instanceof RemoteTransferBlockEntity pairedRbe)) return 0;

                List<Integer> myPorts = rbe.getPorts();
                List<Integer> pairPorts = pairedRbe.getPorts();
                int queryFace = direction.getOpposite().ordinal();
                int result;

                if (myPorts.isEmpty() || pairPorts.isEmpty()) {
                    // 全向模式：对方有任意输入 → 全向输出
                    result = pairedRbe.isLocalPowered() ? 15 : 0;
                } else {
                    // 端口模式：同组号配对，本方块组端口 == 查询面 且 对方该组有输入
                    result = 0;
                    int n = Math.min(myPorts.size(), pairPorts.size());
                    for (int i = 0; i < n; i++) {
                        if (myPorts.get(i) != null && myPorts.get(i) == queryFace
                                && pairedRbe.isLocalPowered(i)) {
                            result = 15;
                            break;
                        }
                    }
                }

                long now = System.currentTimeMillis();
                if (now - lastSigLog > 300) {
                    lastSigLog = now;
                    System.err.println("[RTB] getSignal pos=" + pos + " dir=" + direction
                            + " queryFace=" + queryFace + " myPorts=" + myPorts
                            + " result=" + result);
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
     * 评估本方块各组端口的红石输入，并通知配对方块的红石网络重查输出。
     * 多组模型：组 i 的端口面检测到信号 → local[i]=true → 对方第 i 组端口输出（getSignal 实时读取）。
     * 全向模式（无组配置）：任意面输入 → 对方全向输出。
     * 三个触发场景：①邻居变化 ②方块加载进世界 ③配置保存后。
     */
    public void evaluateSignal(Level level, BlockPos pos) {
        if (level.isClientSide()) return;
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof RemoteTransferBlockEntity rbe)) return;

        List<Integer> myPorts = rbe.getPorts();
        if (myPorts.isEmpty()) {
            // 全向模式：任意面信号
            boolean p = false;
            int maxSig = 0;
            for (Direction dir : Direction.values()) {
                int s = level.getSignal(pos.relative(dir), dir.getOpposite());
                if (s > maxSig) maxSig = s;
                if (s > 0) p = true;
            }
            System.err.println("[RTB] evaluate pos=" + pos + " mode=all-dir signal=" + maxSig
                    + " local: " + rbe.isLocalPowered() + " -> " + p);
            rbe.setLocalPowered(p);
        } else {
            // 端口模式：逐组检测端口面
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < myPorts.size(); i++) {
                Integer port = myPorts.get(i);
                if (port == null || port < 0 || port > 5) {
                    rbe.setLocalPowered(i, false);
                    continue;
                }
                Direction portDir = Direction.values()[port];
                int s = level.getSignal(pos.relative(portDir), portDir.getOpposite());
                rbe.setLocalPowered(i, s > 0);
                if (i > 0) sb.append(',');
                sb.append("g").append(i).append(":p").append(port).append("=").append(s);
            }
            System.err.println("[RTB] evaluate pos=" + pos + " ports=" + myPorts + " [" + sb + "]");
        }

        // 通知配对方块的红石网络：本方输入变化 → 对方输出变化（getSignal 实时读，只需通知重查）
        String pairedId = rbe.getPairedId();
        if (pairedId != null && !pairedId.isEmpty()) {
            BlockPos pairedPos = RemoteTransferBlockEntity.findPaired(pairedId);
            if (pairedPos != null) {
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
        if (level.isClientSide()) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof RemoteTransferBlockEntity rbe) {
                net.minecraft.client.Minecraft.getInstance().setScreenAndShow(
                    new codeblockmod.client.RemoteTransferScreen(rbe));
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.SUCCESS;
    }
}
