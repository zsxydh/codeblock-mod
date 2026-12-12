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

package codeblockmod;

import codeblockmod.block.CodeBlock;
import codeblockmod.block.CodeBlockEntity;
import codeblockmod.block.PlayerUseTracker;
import codeblockmod.block.RemoteTransferBlock;
import codeblockmod.block.RemoteTransferBlockEntity;
import codeblockmod.item.CodeBlockItem;
import codeblockmod.loader.DataPackSync;
import codeblockmod.loader.ProgramLoader;
import codeblockmod.util.CodeBlockPaths;
import codeblockmod.client.RenamePacket;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.Registry;
import net.minecraft.world.InteractionResult;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.storage.LevelResource;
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
            new CodeBlock(BlockBehaviour.Properties.of()
                    .strength(-1.0f, 3_600_000.0f)
                    .isRedstoneConductor((state, level, pos) -> false)
                    .setId(CODE_BLOCK_KEY)));
    public static final CodeBlockItem CODE_BLOCK_ITEM = Registry.register(
            BuiltInRegistries.ITEM, CODE_BLOCK_ID,
            new CodeBlockItem(CODE_BLOCK));
    public static final BlockEntityType<CodeBlockEntity> CODE_BLOCK_ENTITY = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE, Identifier.fromNamespaceAndPath(MOD_ID, "code_block"),
            net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder
                    .create(CodeBlockEntity::new, CODE_BLOCK).build());

    public static final Identifier REMOTE_TRANSFER_ID = Identifier.fromNamespaceAndPath(MOD_ID, "remote_transfer");
    public static final ResourceKey<Block> REMOTE_TRANSFER_KEY = ResourceKey.create(BuiltInRegistries.BLOCK.key(), REMOTE_TRANSFER_ID);
    public static final Block REMOTE_TRANSFER_BLOCK = Registry.register(
            BuiltInRegistries.BLOCK, REMOTE_TRANSFER_ID,
            new RemoteTransferBlock(REMOTE_TRANSFER_KEY));
    public static final Identifier REMOTE_TRANSFER_ITEM_ID = Identifier.fromNamespaceAndPath(MOD_ID, "remote_transfer");
    public static final ResourceKey<Item> REMOTE_TRANSFER_ITEM_KEY = ResourceKey.create(BuiltInRegistries.ITEM.key(), REMOTE_TRANSFER_ITEM_ID);
    public static final Item REMOTE_TRANSFER_ITEM = Registry.register(
            BuiltInRegistries.ITEM, REMOTE_TRANSFER_ITEM_ID,
            new net.minecraft.world.item.BlockItem(REMOTE_TRANSFER_BLOCK, new Item.Properties().setId(REMOTE_TRANSFER_ITEM_KEY)));
    public static final BlockEntityType<RemoteTransferBlockEntity> REMOTE_TRANSFER_ENTITY = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE, Identifier.fromNamespaceAndPath(MOD_ID, "remote_transfer"),
            net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder
                    .create(RemoteTransferBlockEntity::new, REMOTE_TRANSFER_BLOCK).build());

    public static final Identifier TRICK_ID = Identifier.fromNamespaceAndPath(MOD_ID, "trick");
    public static final ResourceKey<Item> TRICK_KEY = ResourceKey.create(BuiltInRegistries.ITEM.key(), TRICK_ID);
    public static final Item TRICK_ITEM = Registry.register(
            BuiltInRegistries.ITEM, TRICK_ID,
            new Item(new Item.Properties().setId(TRICK_KEY)));

    /** AWA 彩蛋成就图标物品（不可获取，仅用于 advancement 的 icon）。 */
    public static final Identifier NOTOUCHME_ID = Identifier.fromNamespaceAndPath(MOD_ID, "notouchme");
    public static final ResourceKey<Item> NOTOUCHME_KEY = ResourceKey.create(BuiltInRegistries.ITEM.key(), NOTOUCHME_ID);
    public static final Item NOTOUCHME_ITEM = Registry.register(
            BuiltInRegistries.ITEM, NOTOUCHME_ID,
            new Item(new Item.Properties().setId(NOTOUCHME_KEY)));

    private static ResourceKey<net.minecraft.world.item.CreativeModeTab> tabKey(String name) {
        return ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.fromNamespaceAndPath("minecraft", name));
    }

    public static void handleRename(String oldId, String newName) {
        CodeBlockEntity be = CodeBlockEntity.findById(oldId);
        if (be == null) return;
        be.setBlockName(newName);
    }

    public static void handleTogglePause(String blockId) {
        CodeBlockEntity be = CodeBlockEntity.findById(blockId);
        if (be == null) return;
        be.togglePause();
    }

    public static void handleManualRun(String blockId) {
        CodeBlockEntity be = CodeBlockEntity.findById(blockId);
        if (be == null) return;
        be.forceReload();
        if (be.getLevel() != null) {
            be.getLevel().updateNeighbourForOutputSignal(be.getBlockPos(), be.getBlockState().getBlock());
        }
    }

    /**
     * 远程编译核心（必须在服务端主线程调用）：
     * ① 把客户端传来的代码写入服务端程序目录 CB_<blockId>.java；
     * ② 删除该方块旧的 .class 产物，强制重新编译（否则会命中「.class 不旧于 .java」的编译缓存）；
     * ③ 用服务端 JDK 的 javac 编译并加载（ProgramLoader.resolve）；
     * ④ 让对应方块立刻 forceReload() 用上新程序。
     * @return null 表示成功；否则返回错误信息
     */
    public static String compileFromCode(String blockId, String code) {
        if (blockId == null || blockId.isEmpty()) return "方块 ID 为空，无法编译。";
        if (code == null || code.isBlank()) return "代码内容为空，无法编译。";
        try {
            java.nio.file.Path dir = CodeBlockPaths.programsDir();
            java.nio.file.Files.createDirectories(dir);
            // 变量名不能叫 java，否则会遮蔽 java.* 包名导致后续 Files 调用解析失败
            java.nio.file.Path srcFile = dir.resolve("CB_" + blockId + ".java");
            java.nio.file.Files.writeString(srcFile, code, java.nio.charset.StandardCharsets.UTF_8);

            // 强制重编：清掉旧产物，避免加载到上一次的 .class
            try (var s = java.nio.file.Files.list(dir)) {
                s.filter(p -> {
                    String n = p.getFileName().toString();
                    return n.startsWith("CB_" + blockId) && n.endsWith(".class");
                }).forEach(p -> {
                    try { java.nio.file.Files.deleteIfExists(p); } catch (Exception ignored) { }
                });
            } catch (Exception ignored) { }

            ProgramLoader.resolve(blockId);   // 编译 + 落盘 .class + 加载，失败会抛异常
        } catch (Throwable t) {
            String m = t.getMessage();
            return (m == null || m.isBlank()) ? t.toString() : m;
        }
        // 编译成功：让方块立即换上新程序（找不到实体说明区块没加载，代码已存好，进区块时自动加载）
        try {
            CodeBlockEntity be = CodeBlockEntity.findById(blockId);
            if (be != null) {
                be.forceReload();
                if (be.getLevel() != null) {
                    be.getLevel().updateNeighbourForOutputSignal(
                            be.getBlockPos(), be.getBlockState().getBlock());
                }
            }
        } catch (Throwable t) {
            LOGGER.warn("[代码方块] 远程编译成功但刷新方块失败：{}", t.toString());
        }
        return null;
    }

    /** 收到客户端上传的代码：切回服务端主线程编译，再把结果 S2C 回传给该玩家。 */
    public static void handleRemoteCompile(String blockId, String code, ServerPlayer player) {
        if (player == null) return;
        // 26.2 的 ServerPlayer 没有 getServer()；改从所在 ServerLevel 取服务端实例
        MinecraftServer server = (player.level() instanceof net.minecraft.server.level.ServerLevel sl)
                ? sl.getServer() : null;
        if (server == null) return;
        server.execute(() -> {
            String err = compileFromCode(blockId, code);
            String msg = err == null ? "编译成功，服务端已载入新程序。" : err;
            // 编译报错可能很长，截断后再回传，避免超出包长度上限
            if (msg.length() > 1800) msg = msg.substring(0, 1800) + " …（已截断）";
            try {
                net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player,
                        new RenamePacket.CompileResultPayload(err == null ? "1" : "0", msg));
            } catch (Throwable t) {
                LOGGER.warn("[代码方块] 回传编译结果失败：{}", t.toString());
            }
        });
    }

    /** 远程传输方块：服务端收到客户端保存的配置（多人 C2S 包路径），更新 BlockEntity 并写入 NBT。 */
    public static void handleRemoteTransferConfig(int x, int y, int z, String ownId, String pairedId, String ports, net.minecraft.world.level.Level level) {
        if (level == null) return;
        BlockPos pos = new BlockPos(x, y, z);
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof RemoteTransferBlockEntity rbe) {
            rbe.setOwnId(ownId);
            rbe.setPairedId(pairedId);
            rbe.setPorts(RemoteTransferBlockEntity.parsePorts(ports));
            rbe.setChanged();
            level.updateNeighbourForOutputSignal(pos, REMOTE_TRANSFER_BLOCK);
        }
    }

    /** AWA 彩蛋：授予「不要碰我。」成就（impossible 触发器直接 award）。 */
    public static void handleAwaAward(ServerPlayer player) {
        if (player == null) return;
        MinecraftServer server = (player.level() instanceof net.minecraft.server.level.ServerLevel sl)
                ? sl.getServer() : null;
        if (server == null) return;
        server.execute(() -> {
            try {
                var holder = server.getAdvancements().get(
                        Identifier.fromNamespaceAndPath(MOD_ID, "awa"));
                if (holder != null) {
                    player.getAdvancements().award(holder, "pranked");
                }
            } catch (Throwable t) {
                LOGGER.warn("[代码方块] 授予 AWA 成就失败：{}", t.toString());
            }
        });
    }

    @Override
    public void onInitialize() {
        // V3.42：注入兜底路径（解耦 CodeBlockPaths 与 FabricLoader，为跨平台/跨版本核心模块铺路）
        try {
            CodeBlockPaths.setFallbackPath(
                net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("codeblock"));
        } catch (Throwable ignored) {
        }
        CreativeModeTabEvents.modifyOutputEvent(tabKey("functional_blocks"))
                .register(entries -> {
                    entries.prepend(REMOTE_TRANSFER_ITEM);
                    entries.prepend(CODE_BLOCK_ITEM);
                });
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            // 单人模式：使用存档目录；多人模式（dedicated server）：使用 config/codeblock
            if (server.isDedicatedServer()) {
                CodeBlockPaths.setMultiplayerMode();
            } else {
                CodeBlockPaths.setWorldRoot(server.getWorldPath(LevelResource.ROOT));
            }
            DataPackSync.sync(server);
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            CodeBlockEntity.tickAll(server);
            RemoteTransferBlockEntity.processPendingUpdates(server);
        });
        AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> {
            if (!level.isClientSide() && level.getBlockEntity(pos) instanceof CodeBlockEntity cbe) {
                if (player instanceof ServerPlayer sp) cbe.startMining(sp);
            }
            return InteractionResult.PASS;
        });
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (!level.isClientSide()) {
                PlayerUseTracker.record(level, hit.getBlockPos(),
                        player.getName() == null ? "" : player.getName().getString());
            }
            return InteractionResult.PASS;
        });
        // 注册多人网络包：改名、暂停/继续、手动运行
        RenamePacket.registerServerHandlers();
        // 客户端处理程序由 CodeBlockModClient 统一注册（包含 S2C 包）
        LOGGER.info("CodeBlock Mod 已加载：代码方块可用，红石强度 0-15 = 十六进制 0-F。");
    }
}