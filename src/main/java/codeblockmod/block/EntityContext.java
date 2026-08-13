package codeblockmod.block;

import codeblockmod.api.CodeContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

/** 把代码方块的红石 I/O 接到 CodeContext 上：channel = Direction 的 id（0=下 1=上 2=北 3=南 4=西 5=东）。 */
public class EntityContext implements CodeContext {
    private final CodeBlockEntity entity;

    public EntityContext(CodeBlockEntity entity) {
        this.entity = entity;
    }

    @Override
    public int readInput(int channel) {
        Level level = entity.getLevel();
        if (level == null) return 0;
        Direction d = dirOf(channel);
        BlockPos neighbor = entity.getBlockPos().relative(d);
        // 邻居朝我们这一面发出的红石强度，即该通道输入信号
        return level.getSignal(neighbor, d.getOpposite());
    }

    @Override
    public void writeOutput(int channel, int value) {
        Level level = entity.getLevel();
        if (level == null) return;
        Direction d = dirOf(channel);
        entity.setOutput(d, value);
        // 通知相邻方块，使信号传播出去（26.2 用 updateNeighbourForOutputSignal 替代旧的 updateNeighbor）
        level.updateNeighbourForOutputSignal(entity.getBlockPos().relative(d), entity.getBlockState().getBlock());
        level.updateNeighbourForOutputSignal(entity.getBlockPos(), entity.getBlockState().getBlock());
    }

    /** channel 即 Direction.id（0-5），用 values()[id] 取得对应方向。 */
    private static Direction dirOf(int channel) {
        Direction[] vals = Direction.values();
        int i = Math.max(0, Math.min(vals.length - 1, channel));
        return vals[i];
    }
}
