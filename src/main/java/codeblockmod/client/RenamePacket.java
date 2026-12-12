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

package codeblockmod.client;

import codeblockmod.CodeBlockMod;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public class RenamePacket {

    public record RenamePayload(String oldId, String newName) implements CustomPacketPayload {
        public static final Type<RenamePayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("codeblockmod", "rename_block"));
        public static final StreamCodec<FriendlyByteBuf, RenamePayload> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, RenamePayload::oldId,
                ByteBufCodecs.STRING_UTF8, RenamePayload::newName,
                RenamePayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record TogglePausePayload(String blockId) implements CustomPacketPayload {
        public static final Type<TogglePausePayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("codeblockmod", "toggle_pause"));
        public static final StreamCodec<FriendlyByteBuf, TogglePausePayload> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, TogglePausePayload::blockId,
                TogglePausePayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record ManualRunPayload(String blockId) implements CustomPacketPayload {
        public static final Type<ManualRunPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("codeblockmod", "manual_run"));
        public static final StreamCodec<FriendlyByteBuf, ManualRunPayload> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, ManualRunPayload::blockId,
                ManualRunPayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** C2S：请求服务端授予 AWA 彩蛋成就「不要碰我。」（无字段）。 */
    public record AwaAwardPayload() implements CustomPacketPayload {
        public static final Type<AwaAwardPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("codeblockmod", "awa_award"));
        public static final StreamCodec<FriendlyByteBuf, AwaAwardPayload> CODEC = StreamCodec.unit(new AwaAwardPayload());
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * C2S：把客户端本地的代码文件内容同步到服务端，并请求服务端编译。
     * code 用大上限的 UTF-8 编解码（默认 STRING_UTF8 上限 32767 字节，放不下较大的 .java）。
     */
    public record RemoteCompilePayload(String blockId, String code) implements CustomPacketPayload {
        public static final Type<RemoteCompilePayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("codeblockmod", "remote_compile"));
        public static final StreamCodec<FriendlyByteBuf, RemoteCompilePayload> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, RemoteCompilePayload::blockId,
                ByteBufCodecs.stringUtf8(1 << 20), RemoteCompilePayload::code,
                RemoteCompilePayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * S2C：服务端把编译结果回传给发起请求的客户端。
     * ok 用 "1"/"0" 字符串表示（规避不同版本 BOOL 编解码差异）；message 为成功提示或完整报错。
     */
    public record CompileResultPayload(String ok, String message) implements CustomPacketPayload {
        public static final Type<CompileResultPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("codeblockmod", "compile_result"));
        public static final StreamCodec<FriendlyByteBuf, CompileResultPayload> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, CompileResultPayload::ok,
                ByteBufCodecs.STRING_UTF8, CompileResultPayload::message,
                CompileResultPayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
        public boolean isOk() { return "1".equals(ok); }
    }

    public static void sendRemoteCompile(String blockId, String code) {
        ClientPlayNetworking.send(new RemoteCompilePayload(blockId, code));
    }

    /** 请求服务端授予 AWA 彩蛋成就。 */
    public static void sendAwaAward() {
        try {
            ClientPlayNetworking.send(new AwaAwardPayload());
        } catch (Throwable ignored) {
            // 服务端没装本模组时静默失败，不影响彩蛋演出
        }
    }

    public static void sendRename(String oldId, String newName) {
        ClientPlayNetworking.send(new RenamePayload(oldId, newName));
    }

    public static void sendTogglePause(String blockId) {
        ClientPlayNetworking.send(new TogglePausePayload(blockId));
    }

    public static void sendManualRun(String blockId) {
        ClientPlayNetworking.send(new ManualRunPayload(blockId));
    }

    /** C2S：远程传输方块配置保存（编号/配对方块编号/发送面/方块位置）。 */
    public record RemoteTransferConfigPayload(int x, int y, int z, String ownId, String pairedId, int sendFace) implements CustomPacketPayload {
        public static final Type<RemoteTransferConfigPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("codeblockmod", "rtb_config"));
        public static final StreamCodec<FriendlyByteBuf, RemoteTransferConfigPayload> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, RemoteTransferConfigPayload::x,
                ByteBufCodecs.VAR_INT, RemoteTransferConfigPayload::y,
                ByteBufCodecs.VAR_INT, RemoteTransferConfigPayload::z,
                ByteBufCodecs.STRING_UTF8, RemoteTransferConfigPayload::ownId,
                ByteBufCodecs.STRING_UTF8, RemoteTransferConfigPayload::pairedId,
                ByteBufCodecs.VAR_INT, RemoteTransferConfigPayload::sendFace,
                RemoteTransferConfigPayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void sendRemoteTransferConfig(int x, int y, int z, String ownId, String pairedId, int sendFace) {
        ClientPlayNetworking.send(new RemoteTransferConfigPayload(x, y, z, ownId, pairedId, sendFace));
    }

    public static void registerServerHandlers() {
        PayloadTypeRegistry.serverboundPlay().register(RenamePayload.TYPE, RenamePayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(TogglePausePayload.TYPE, TogglePausePayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ManualRunPayload.TYPE, ManualRunPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(RenamePayload.TYPE,
                (payload, context) -> CodeBlockMod.handleRename(payload.oldId(), payload.newName()));
        ServerPlayNetworking.registerGlobalReceiver(TogglePausePayload.TYPE,
                (payload, context) -> CodeBlockMod.handleTogglePause(payload.blockId()));
        ServerPlayNetworking.registerGlobalReceiver(ManualRunPayload.TYPE,
                (payload, context) -> CodeBlockMod.handleManualRun(payload.blockId()));

        PayloadTypeRegistry.serverboundPlay().register(RemoteCompilePayload.TYPE, RemoteCompilePayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(RemoteCompilePayload.TYPE,
                (payload, context) -> CodeBlockMod.handleRemoteCompile(payload.blockId(), payload.code(), context.player()));

        PayloadTypeRegistry.serverboundPlay().register(AwaAwardPayload.TYPE, AwaAwardPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(AwaAwardPayload.TYPE,
                (payload, context) -> CodeBlockMod.handleAwaAward(context.player()));

        PayloadTypeRegistry.serverboundPlay().register(RemoteTransferConfigPayload.TYPE, RemoteTransferConfigPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(RemoteTransferConfigPayload.TYPE,
                (payload, context) -> {
                    var player = context.player();
                    if (player.level() instanceof net.minecraft.server.level.ServerLevel sl) {
                        CodeBlockMod.handleRemoteTransferConfig(payload.x(), payload.y(), payload.z(), payload.ownId(), payload.pairedId(), payload.sendFace(), sl);
                    }
                });
    }

    /** 客户端注册：接收服务端回传的编译结果（S2C），交给 CodeBlockModClient 缓存供界面显示。 */
    public static void registerClientHandlers() {
        // 防止在单人模式重复注册（服务端已注册时跳过）
        try {
            PayloadTypeRegistry.clientboundPlay().register(CompileResultPayload.TYPE, CompileResultPayload.CODEC);
        } catch (IllegalArgumentException ignored) {
            // 已注册，跳过
        }
        ClientPlayNetworking.registerGlobalReceiver(CompileResultPayload.TYPE,
                (payload, context) -> CodeBlockModClient.onCompileResult(payload.isOk(), payload.message()));
    }
}