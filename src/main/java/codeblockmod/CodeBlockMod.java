package codeblockmod;

import codeblockmod.block.CodeBlock;
import codeblockmod.block.CodeBlockEntity;
import codeblockmod.item.CodeBlockItem;
import codeblockmod.loader.DataPackSync;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.Registry;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class CodeBlockMod implements ModInitializer {
    public static final String MOD_ID = "codeblockmod";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static final Identifier CODE_BLOCK_ID = Identifier.fromNamespaceAndPath(MOD_ID, "code_block");
    public static final ResourceKey<Block> CODE_BLOCK_KEY = ResourceKey.create(BuiltInRegistries.BLOCK.key(), CODE_BLOCK_ID);

    public static final Block CODE_BLOCK = Registry.register(
            BuiltInRegistries.BLOCK, CODE_BLOCK_ID,
            new CodeBlock(BlockBehaviour.Properties.of().strength(3.0f).requiresCorrectToolForDrops().setId(CODE_BLOCK_KEY)));
    public static final CodeBlockItem CODE_BLOCK_ITEM = Registry.register(
            BuiltInRegistries.ITEM, CODE_BLOCK_ID,
            new CodeBlockItem(CODE_BLOCK));
    public static final BlockEntityType<CodeBlockEntity> CODE_BLOCK_ENTITY = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE, Identifier.fromNamespaceAndPath(MOD_ID, "code_block"),
            net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder
                    .create(CodeBlockEntity::new, CODE_BLOCK).build());

    private static ResourceKey<net.minecraft.world.item.CreativeModeTab> tabKey(String name) {
        return ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.fromNamespaceAndPath("minecraft", name));
    }

    @Override
    public void onInitialize() {
        // 既放在红石标签页，也放在管理员方块标签页（命令方块同列）
        CreativeModeTabEvents.modifyOutputEvent(tabKey("redstone_blocks"))
                .register(entries -> entries.prepend(CODE_BLOCK_ITEM));
        CreativeModeTabEvents.modifyOutputEvent(tabKey("op_blocks"))
                .register(entries -> entries.prepend(CODE_BLOCK_ITEM));
        ServerLifecycleEvents.SERVER_STARTED.register(server -> DataPackSync.sync(server));
        // 26.2 中 Block.getTicker 已移除，方块每 tick 执行改由服务端统一驱动（见 CodeBlockEntity.tickAll）
        ServerTickEvents.END_SERVER_TICK.register(server -> CodeBlockEntity.tickAll());
        LOGGER.info("CodeBlock Mod 已加载：代码方块可用，红石强度 0-15 = 十六进制 0-F。");
    }
}
