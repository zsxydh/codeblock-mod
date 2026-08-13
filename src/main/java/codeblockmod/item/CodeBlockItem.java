package codeblockmod.item;

import codeblockmod.CodeBlockMod;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

public class CodeBlockItem extends BlockItem {
    public CodeBlockItem(Block block) {
        super(block, new Item.Properties().setId(
                ResourceKey.create(BuiltInRegistries.ITEM.key(),
                        Identifier.fromNamespaceAndPath(CodeBlockMod.MOD_ID, "code_block"))));
    }
}
