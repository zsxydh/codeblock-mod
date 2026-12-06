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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.network.chat.Component;

public class CodeBlock extends Block implements EntityBlock {
    /** 仅当方块真正加载了程序时才作为红石源；没有程序则是惰性方块，绝不导电/传导。 */
    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");

    public CodeBlock(BlockBehaviour.Properties settings) {
        super(settings);
        this.registerDefaultState(this.stateDefinition.any().setValue(ACTIVE, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(ACTIVE);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CodeBlockEntity(pos, state);
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return state.getValue(ACTIVE);
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        // MC 26.2 红石源约定（实测）：红石粉在「本方块东侧」时，查询信号传入的 direction = WEST
        //   （= 从请求方红石粉指向本方块的方向，而非本方块指向红石粉）。
        // 故取 direction.getOpposite()：writeOutput(东5,15) 时东侧粉传入 direction=WEST，
        //   out[WEST.getOpposite()=EAST] = out[5] = 15，东侧粉方能持续收到信号。
        if (level.getBlockEntity(pos) instanceof CodeBlockEntity be) return be.getOutput(direction.getOpposite());
        return 0;
    }

    @Override
    protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        if (level.getBlockEntity(pos) instanceof CodeBlockEntity be) return be.getOutput(direction.getOpposite());
        return 0;
    }

    /** 邻居（如压力板）变化时重新跑一次程序，使 cin 读到的输入即时反映到 cout 输出。
     *  这是事件驱动（仅在邻居状态翻转时触发），不是每 tick 循环，符合「不偷偷每 tick 重跑」的约定。 */
    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock, Orientation orientation, boolean isMoving) {
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof CodeBlockEntity be) {
            be.rerunProgram();
        }
    }

    // 注：26.2 中 Block.getTicker 已移除，方块的每 tick 执行改由
    // CodeBlockMod 注册的 ServerTickEvents.END_SERVER_TICK 统一驱动（见 CodeBlockEntity.tickAll）。

    private InteractionResult interact(BlockState state, Level level, BlockPos pos, Player player) {
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (level.getBlockEntity(pos) instanceof CodeBlockEntity be) {
            be.forceReload();
            level.updateNeighbourForOutputSignal(pos, state.getBlock());
            player.sendSystemMessage(be.isError()
                    ? Component.translatable("codeblockmod.msg.block_info_err", be.getBlockId(), be.getStatus())
                    : Component.translatable("codeblockmod.msg.block_info", be.getBlockId()));
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return interact(state, level, pos, player);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return interact(state, level, pos, player);
    }
}
