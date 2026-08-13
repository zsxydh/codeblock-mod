package codeblockmod.block;

import codeblockmod.CodeBlockMod;
import codeblockmod.api.CodeBlockProgram;
import codeblockmod.loader.ProgramLoader;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class CodeBlockEntity extends BlockEntity {
    private String blockId = null;
    private final int[] out = new int[6];
    private CodeBlockProgram program = null;
    private boolean error = false;
    private String status = "";
    private long lastLoadedMtime = -1;
    private long tickCount = 0;
    private int reloadTimer = 0;
    private final EntityContext context = new EntityContext(this);

    // 所有已加载的方块实体（用于服务端每 tick 统一驱动）。setRemoved 时移除，避免泄漏。
    private static final Set<CodeBlockEntity> ACTIVE = ConcurrentHashMap.newKeySet();

    public CodeBlockEntity(BlockPos pos, BlockState state) {
        super(CodeBlockMod.CODE_BLOCK_ENTITY, pos, state);
        ACTIVE.add(this);
    }

    public int getOutput(Direction d) {
        return out[d.ordinal()];
    }

    public void setOutput(Direction d, int v) {
        out[d.ordinal()] = Math.max(0, Math.min(15, v));
    }

    public String getBlockId() {
        return blockId == null ? "" : blockId;
    }

    public boolean isError() {
        return error;
    }

    public String getStatus() {
        return status;
    }

    public void ensureId() {
        if (blockId == null) {
            blockId = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
            setChanged();
        }
    }

    public void serverTick() {
        if (getLevel() == null || getLevel().isClientSide()) return;
        ensureId();
        tickCount++;
        if (reloadTimer-- <= 0) {
            reloadIfChanged();
            reloadTimer = 20;
        }
        if (program != null) {
            try {
                program.onTick(context, tickCount);
                error = false;
            } catch (Throwable t) {
                error = true;
                status = t.getMessage();
                CodeBlockMod.LOGGER.warn("[代码方块 {}] 执行异常: {}", blockId, t);
            }
        }
    }

    private void reloadIfChanged() {
        Path f = ProgramLoader.bestFile(blockId);
        try {
            long m = (f == null) ? -1 : Files.getLastModifiedTime(f).toMillis();
            if (m != lastLoadedMtime) {
                program = ProgramLoader.resolve(blockId);
                lastLoadedMtime = m;
                error = false;
                status = "";
            }
        } catch (Exception e) {
            error = true;
            status = e.getMessage();
            CodeBlockMod.LOGGER.warn("[代码方块 {}] 加载失败: {}", blockId, e.getMessage());
        }
    }

    public void forceReload() {
        lastLoadedMtime = -1;
        reloadIfChanged();
    }

    @Override
    protected void saveAdditional(ValueOutput view) {
        super.saveAdditional(view);
        if (blockId != null) view.putString("BlockId", blockId);
    }

    @Override
    protected void loadAdditional(ValueInput view) {
        super.loadAdditional(view);
        String id = view.getStringOr("BlockId", "");
        blockId = id.isEmpty() ? null : id;
    }

    @Override
    public void setRemoved() {
        ACTIVE.remove(this);
        super.setRemoved();
    }

    /** 服务端每 tick 调用：驱动所有已加载方块实体执行其所绑定的程序。 */
    public static void tickAll() {
        for (CodeBlockEntity e : ACTIVE) {
            if (e.getLevel() != null && !e.getLevel().isClientSide()) e.serverTick();
        }
    }
}
