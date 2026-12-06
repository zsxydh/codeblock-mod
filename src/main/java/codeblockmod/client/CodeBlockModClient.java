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

import codeblockmod.block.CodeBlockEntity;
import codeblockmod.loader.InGameJavaCompiler;
import codeblockmod.util.CodeBlockPaths;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.lwjgl.glfw.GLFW;

import java.util.UUID;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Map;
import java.util.Optional;

/**
 * 客户端入口：注册 B 键与右键代码方块两种方式打开游戏内 Blockly 编辑器，
 * 并起一个仅监听 127.0.0.1 的本地 HTTP 服务给内嵌浏览器提供页面与读写接口。
 */
public class CodeBlockModClient implements ClientModInitializer {
    /** MCEF Modern 的 modid（注意是带横杠的 mcef-modern）。 */
    private static final String MCEF_MOD_ID = "mcef-modern";

    public static final KeyMapping KEY_BLOCKLY = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.codeblockmod.blockly_editor",
                    InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, KeyMapping.Category.MISC));

    /** 对准代码方块按 O：在（单人）服务端手动重新加载并运行一次程序。 */
    public static final KeyMapping KEY_RUN = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.codeblockmod.run",
                    InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_O, KeyMapping.Category.MISC));

    public static int httpPort = 0;
    private static boolean mcefAvailable = false;
    private static LocalServer server;
    /** 第二原生窗口渲染器：共享主窗口 OpenGL 上下文，渐进式验证纯色→纹理→唇色。 */
    private static SecondWindowRenderer secondWindowRenderer;

    @Override
    public void onInitializeClient() {
        // 注册 S2C 包：接收服务端回传的远程编译结果
        RenamePacket.registerClientHandlers();

        // AWA 模式（启动参数 --codeblock-AWA）：主窗口黑屏，界面全部外置到自动小窗
        if (AwaMode.isEnabled()) {
            RenderRedirect.setSuppressMainRender(true);
        }
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            AwaPrank.tick(client);
            AwaWindowManager.tick(client);
        });

        // 初始化第二原生窗口渲染器（但延迟 Vulkan 检测）
        secondWindowRenderer = new SecondWindowRenderer();

        // ⚠️ 必须在 Minecraft 初始化后再检测 Vulkan（否则 GLFW 过早初始化会崩溃）
        // 使用下一个 tick 延迟执行，确保 Minecraft 的 GLFW 已经完成初始化
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (secondWindowRenderer != null && !secondWindowRenderer.isBackendSelected()) {
                secondWindowRenderer.initBackendSelection();
            }
        });

        // 注册渲染循环
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (secondWindowRenderer != null) {
                secondWindowRenderer.hudRender();
            }
            // 管理轮询（20Hz）：创建/销毁/移动代做。V3.30 起渲染已挪帧级
            // （MinecraftRenderMixin renderFrame RETURN → renderAllWindows，每渲染帧）
            SecondWindowManager.getInstance().tickAll();
        });

        mcefAvailable = FabricLoader.getInstance().isModLoaded(MCEF_MOD_ID);
        if (mcefAvailable) {
            try {
                McefBridge.init();
            } catch (Throwable t) {
                mcefAvailable = false;
                System.err.println("[代码方块] MCEF 初始化失败，游戏内编辑器不可用：" + t);
            }
        }

        server = new LocalServer();
        try {
            server.start(0);
            httpPort = server.getPort();
        } catch (Exception e) {
            System.err.println("[代码方块] 本地编辑器服务启动失败：" + e);
        }
        // 游戏内（MCEF）编辑器里的「在浏览器打开」按钮回调：在系统浏览器中打开同一编辑器
        LocalServer.browserOpener = (id) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                openInBrowserById(id, mc.player);
            }
        };

        // 方式一：右键代码方块 -> 默认用系统默认浏览器打开编辑器（独立窗口，无需下载 Chromium）
        //   右 Shift+右键 -> 打开游戏内改名界面（RenameScreen，支持中文输入法）
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (level.isClientSide() && hand == InteractionHand.MAIN_HAND) {
                BlockEntity be = level.getBlockEntity(hit.getBlockPos());
                if (be instanceof CodeBlockEntity cbe) {
                    if (player.isShiftKeyDown()) {
                        Minecraft.getInstance().setScreenAndShow(new RenameScreen(cbe.getBlockId(), cbe.isPaused()));
                    } else {
                        openInBrowser(cbe, player);
                    }
                }
            }
            return InteractionResult.PASS;
        });

        // 方式二：准星对着代码方块按 B -> 系统浏览器；Shift+B -> 游戏内编辑器（需 MCEF Modern）
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            boolean pressed = false;
            while (KEY_BLOCKLY.consumeClick()) {
                pressed = true;
            }
            if (!pressed || client.level == null || client.player == null || client.gui.screen() != null) {
                return;
            }
            HitResult hr = client.hitResult;
            if (hr == null || hr.getType() != HitResult.Type.BLOCK || !(hr instanceof BlockHitResult bhr)) {
                return;
            }
            BlockEntity be = client.level.getBlockEntity(bhr.getBlockPos());
            if (!(be instanceof CodeBlockEntity cbe)) {
                return;
            }
            if (client.player.isShiftKeyDown()) {
                openInGameEditor(cbe, client.player);
            } else {
                openInBrowser(cbe, client.player);
            }
        });

        // 方式三：准星对着代码方块按 O -> 在（单人）服务端手动重新加载并运行一次程序
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            boolean runPressed = false;
            while (KEY_RUN.consumeClick()) {
                runPressed = true;
            }
            if (!runPressed || client.level == null || client.player == null || client.gui.screen() != null) {
                return;
            }
            HitResult hr = client.hitResult;
            if (hr == null || hr.getType() != HitResult.Type.BLOCK || !(hr instanceof BlockHitResult bhr)) {
                return;
            }
            BlockEntity be = client.level.getBlockEntity(bhr.getBlockPos());
            if (!(be instanceof CodeBlockEntity cbe)) {
                return;
            }
            manualRun(client, bhr.getBlockPos(), cbe.getBlockId());
        });

        // 游戏内编辑器请求关闭（保存并应用后触发）：消费标志并关掉 BlocklyScreen
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (server != null && server.takeCloseRequest()
                    && client.gui.screen() instanceof BlocklyScreen) {
                client.setScreenAndShow(null);
            }
        });
    }

    /**
     * 对准代码方块按 O：在（单人）集成服务端线程里对该方块 forceReload()（重新编译 .java 并运行一次）。
     * 走集成服务端通道而非 Fabric 网络包——本模组的浏览器编辑器流程本身只支持单人，
     * 这样可避免 26.2 网络包 API 的版本差异坑；多人服下给出友好提示。
     */
    private static void manualRun(Minecraft client, BlockPos pos, String blockId) {
        Player clientPlayer = client.player;
        IntegratedServer server = client.getSingleplayerServer();
        if (server == null) {
            if (blockId == null || blockId.isEmpty()) {
                clientPlayer.sendSystemMessage(Component.translatable("codeblockmod.msg.id_wait"));
                return;
            }
            RenamePacket.sendManualRun(blockId);
            clientPlayer.sendSystemMessage(Component.translatable("codeblockmod.msg.run_requested", blockId));
            return;
        }
        ResourceKey<Level> dim = client.level.dimension();
        ServerLevel slevel = server.getLevel(dim);
        UUID uuid = clientPlayer.getUUID();
        if (slevel == null) return;
        server.execute(() -> {
            BlockEntity e = slevel.getBlockEntity(pos);
            if (!(e instanceof CodeBlockEntity cbe)) return;
            cbe.forceReload();
            slevel.updateNeighbourForOutputSignal(pos, slevel.getBlockState(pos).getBlock());
            ServerPlayer sp = server.getPlayerList().getPlayer(uuid);
            if (sp != null) {
                sp.sendSystemMessage(cbe.isError()
                        ? Component.translatable("codeblockmod.msg.manual_run_err", cbe.getBlockId(), clientPlayer.getName().getString(), cbe.getStatus())
                        : Component.translatable("codeblockmod.msg.manual_run", cbe.getBlockId(), clientPlayer.getName().getString()));
            }
        });
    }

    /** 默认入口：用系统默认浏览器打开编辑器（独立窗口，IME/快捷键/右键菜单原生正常）。 */
    public static void openInBrowser(CodeBlockEntity cbe, Player player) {
        String id = cbe.getBlockId();
        if (id == null || id.isEmpty()) {
            player.sendSystemMessage(Component.translatable("codeblockmod.msg.id_wait"));
            return;
        }
        if (httpPort <= 0) {
                player.sendSystemMessage(Component.translatable("codeblockmod.msg.editor_off"));
            return;
        }
        String url = "http://127.0.0.1:" + httpPort + "/editor.html?id=" + id + "&_t=" + System.currentTimeMillis();
        try {
            openUri(url);
            player.sendSystemMessage(Component.literal(
                    "§a[代码方块] 已在系统浏览器打开编辑器（独立窗口）§7——输入法、Ctrl+C/V/X、Delete、右键菜单均正常；"
                            + "对准方块按 " + KEY_RUN.getTranslatedKeyMessage().getString()
                            + " 可手动运行一次，保存后 MC 约 1 秒自动应用。"));
        } catch (Exception e) {
            player.sendSystemMessage(Component.literal("§e[代码方块] 无法自动打开浏览器，请手动访问：§b" + url));
                player.sendSystemMessage(Component.translatable("codeblockmod.msg.reason", e.getMessage()));
        }
    }

    /** 右 Shift+右键：在系统浏览器打开"改名"界面（?rename=1）。 */
    public static void openInBrowserRename(CodeBlockEntity cbe, Player player) {
        String id = cbe.getBlockId();
        if (id == null || id.isEmpty()) {
            player.sendSystemMessage(Component.translatable("codeblockmod.msg.id_wait"));
            return;
        }
        if (httpPort <= 0) {
            player.sendSystemMessage(Component.translatable("codeblockmod.msg.editor_off2"));
            return;
        }
        String url = "http://127.0.0.1:" + httpPort + "/editor.html?id=" + id + "&rename=1&_t=" + System.currentTimeMillis();
        try {
            openUri(url);
            player.sendSystemMessage(Component.literal(
                    "§a[代码方块] 已打开改名界面§7——改完名字后代码文件变为 §bCB_" + id + ".java§7（输入名字点「改名」即可）"));
        } catch (Exception e) {
            player.sendSystemMessage(Component.literal("§e[代码方块] 无法自动打开浏览器，请手动访问：§b" + url));
        }
    }

    /** 供 LocalServer 的 /openBrowser 回调：按 blockId 在系统浏览器打开。 */
    public static void openInBrowserById(String id, Player player) {
        if (id == null || id.isEmpty() || httpPort <= 0) {
            return;
        }
        String url = "http://127.0.0.1:" + httpPort + "/editor.html?id=" + id + "&_t=" + System.currentTimeMillis();
        try {
            openUri(url);
        } catch (Exception ignored) {
        }
    }

    /** 调起系统默认浏览器（不依赖 AWT，避免与 MC 的 GLFW 窗口抢焦点导致输入法异常）。 */
    private static void openUri(String url) throws Exception {
        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("win")) {
            new ProcessBuilder("cmd", "/c", "start", "", url).start();
        } else if (os.contains("mac") || os.contains("darwin")) {
            new ProcessBuilder("open", url).start();
        } else {
            new ProcessBuilder("xdg-open", url).start();
        }
    }

    /** 编辑器「用默认应用打开 Java 代码」：打开该方块对应的 CB_<id>.java；文件不存在则退回打开程序目录。 */
    public static void openJavaFile(String id) {
        Path f = CodeBlockPaths.programsDir().resolve("CB_" + id + ".java");
        if (Files.exists(f)) openPath(f);
        else openPath(CodeBlockPaths.programsDir());
    }

    /** 编辑器「打开代码文件夹」：在文件管理器打开程序目录。 */
    public static void openFolder() {
        openPath(CodeBlockPaths.programsDir());
    }

    /** 调起系统文件管理器/默认应用打开给定路径（文件或目录均可）。 */
    private static void openPath(Path p) {
        if (p == null) return;
        String path = p.toAbsolutePath().toString();
        String os = System.getProperty("os.name", "").toLowerCase();
        try {
            if (os.contains("win")) new ProcessBuilder("cmd", "/c", "start", "", path).start();
            else if (os.contains("mac") || os.contains("darwin")) new ProcessBuilder("open", path).start();
            else new ProcessBuilder("xdg-open", path).start();
        } catch (Exception e) {
            System.err.println("[代码方块] 打开路径失败：" + path + " -> " + e);
        }
    }

    // ===== 远程编译：结果由网络线程写入，界面（渲染线程）读取 =====
    /** 每次收到编译结果自增，界面据此判断"来了新结果"。 */
    public static volatile int compileResultSeq = 0;
    public static volatile boolean compileResultOk = false;
    public static volatile String compileResultMsg = "";

    /** 服务端回传编译结果（S2C 回调，运行在客户端网络线程）。 */
    public static void onCompileResult(boolean ok, String msg) {
        compileResultOk = ok;
        compileResultMsg = msg == null ? "" : msg;
        compileResultSeq++;
    }

    /**
     * 远程编译：读取客户端本地的 CB_<id>.java，上传到服务端由服务端 javac 编译。
     * 单人（集成服务端）直接在本地服务端线程编译；多人则走 C2S 包，结果由 S2C 回传。
     * @return null 表示已发起（结果稍后通过 compileResultSeq 通知）；否则返回即时错误信息
     */
    public static String remoteCompile(String blockId) {
        Minecraft mc = Minecraft.getInstance();
        if (blockId == null || blockId.isEmpty()) return "方块 ID 尚未同步，无法编译。";
        java.nio.file.Path f = CodeBlockPaths.programsDir().resolve("CB_" + blockId + ".java");
        if (!java.nio.file.Files.exists(f)) {
            return "本地没有代码文件 CB_" + blockId + ".java（请先在编辑器里保存一次）";
        }
        String code;
        try {
            code = java.nio.file.Files.readString(f, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "读取本地代码失败：" + e.getMessage();
        }
        IntegratedServer server = mc.getSingleplayerServer();
        if (server != null) {
            // 单人：直接在服务端线程编译，结果同样写进上面的字段供界面显示
            final String src = code;
            server.execute(() -> {
                String err = codeblockmod.CodeBlockMod.compileFromCode(blockId, src);
                onCompileResult(err == null, err == null ? "编译成功，已载入新程序。" : err);
            });
            return null;
        }
        RenamePacket.sendRemoteCompile(blockId, code);
        return null;
    }

    /**
     * 改名：在（单人）集成服务端线程里找到对应方块实体，把它的名字（即文件键）改为 newName，
     * 同步重命名 CB_<old>.* 程序文件、改写 .java 内的类名、更新 NBT 并广播。多人服暂不支持（提示）。
     */
    public static void renameBlock(String oldId, String newName) {
        Minecraft mc = Minecraft.getInstance();
        IntegratedServer server = mc.getSingleplayerServer();
        if (server == null) {
            if (oldId == null || oldId.isEmpty() || newName == null || newName.isEmpty()) {
                if (mc.player != null) mc.player.sendSystemMessage(Component.translatable("codeblockmod.msg.id_not_synced2"));
                return;
            }
            RenamePacket.sendRename(oldId, newName);
            if (mc.player != null) mc.player.sendSystemMessage(Component.translatable("codeblockmod.msg.rename_requested"));
            return;
        }
        ResourceKey<Level> dim = mc.level.dimension();
        server.execute(() -> {
            CodeBlockEntity be = CodeBlockEntity.findById(oldId);
            if (be == null) {
                if (mc.player != null) mc.player.sendSystemMessage(Component.translatable("codeblockmod.msg.rename_not_found", oldId));
                return;
            }
            String before = be.getBlockId();
            be.setBlockName(newName);
            if (mc.player != null) mc.player.sendSystemMessage(Component.literal(
                    "§a[代码方块] 已改名：" + before + " → " + be.getBlockId() + "（文件 CB_" + be.getBlockId() + ".java）"));
        });
    }

    /**
     * 切换方块的暂停/继续状态（在集成服务端线程执行）。
     * 暂停时中断后台程序 + 清零红石输出；不存 NBT，重进存档自动恢复运行。
     */
    public static void togglePause(String blockId) {
        Minecraft mc = Minecraft.getInstance();
        IntegratedServer server = mc.getSingleplayerServer();
        if (server == null) {
            if (blockId == null || blockId.isEmpty()) {
                if (mc.player != null) mc.player.sendSystemMessage(Component.translatable("codeblockmod.msg.id_not_synced3"));
                return;
            }
            RenamePacket.sendTogglePause(blockId);
            if (mc.player != null) mc.player.sendSystemMessage(Component.translatable("codeblockmod.msg.pause_toggled"));
            return;
        }
        server.execute(() -> {
            CodeBlockEntity be = CodeBlockEntity.findById(blockId);
            if (be == null) return;
            be.togglePause();
            ServerPlayer sp = mc.player == null ? null : server.getPlayerList().getPlayer(mc.player.getUUID());
            if (sp != null) {
                sp.sendSystemMessage(Component.literal(
                        be.isPaused() ? "§e[代码方块] 已暂停 id=" + blockId + "（重进存档恢复运行）"
                                : "§a[代码方块] 已继续运行 id=" + blockId));
            }
        });
    }

    /** 游戏内嵌编辑器（可选，需安装 MCEF Modern 提供 Chromium 内核）。 */
    private static void openInGameEditor(CodeBlockEntity cbe, Player player) {
        if (!mcefAvailable) {
            player.sendSystemMessage(Component.literal(
                    "§e[代码方块] 游戏内编辑器需要额外安装 §bMCEF Modern §e模组（提供内嵌 Chromium）。"));
            player.sendSystemMessage(Component.literal(
                    "§7默认用系统浏览器更省事：对准方块按 §bB§7 即可。https://modrinth.com/project/mcef-modern"));
            return;
        }
        String id = cbe.getBlockId();
        if (id == null || id.isEmpty()) {
            player.sendSystemMessage(Component.translatable("codeblockmod.msg.id_wait"));
            return;
        }
        var init = McefBridge.initialization;
        if (init != null && !init.isDone()) {
            player.sendSystemMessage(Component.literal(
                    "§e[代码方块] Chromium 内核下载/解压中（仅此一次），请稍候…"));
            McefBridge.openEditor(id, loadProgram(id).orElse(""));
            return;
        }
        McefBridge.openEditor(id, loadProgram(id).orElse(""));
    }

    /** 读取该方块已有的程序（优先 .java，其次 .codescript）。 */
    public static Optional<String> loadProgram(String id) {
        if (id == null || id.isEmpty()) {
            return Optional.empty();
        }
        Path dir = CodeBlockPaths.programsDir();
        Path java = dir.resolve("CB_" + id + ".java");
        Path dsl = dir.resolve("CB_" + id + ".codescript");
        try {
            if (Files.exists(java)) {
                return Optional.of(Files.readString(java, StandardCharsets.UTF_8));
            }
            if (Files.exists(dsl)) {
                return Optional.of(Files.readString(dsl, StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
        }
        return Optional.empty();
    }

    // ===== 第二窗口特效控制：供 Blockly 积木 set_lip_color / render_second_window 调用 =====

    /**
     * 设置第二窗口的唇色叠加层（文档阶段3）。
     * 由 Blockly 积木 set_lip_color 生成的代码经本地 HTTP 服务调用，或直接经脚本调用。
     * 参数取 0~255 的整型 RGBA；a=0 表示关闭叠加。
     */
    public static void requestLipColor(int r, int g, int b, int a) {
        if (AwaMode.isEnabled()) return; // AWA 模式：脚本不得控制小窗口
        if (secondWindowRenderer != null) {
            secondWindowRenderer.setLipColor(r, g, b, a);
        }
    }

    /** 清除唇色叠加层（恢复纯纹理/背景渲染）。 */
    public static void clearLipColor() {
        if (AwaMode.isEnabled()) return; // AWA 模式：脚本不得控制小窗口
        if (secondWindowRenderer != null) {
            secondWindowRenderer.clearLipColor();
        }
    }

    /**
     * 请求第二窗口立即重绘（文档：供 Blockly 积木 render_second_window 触发）。
     * 当前 renderSecondWindow 每帧被 hudRender 调用，此方法预留作未来按需重绘入口。
     */
    public static void requestRenderUpdate() {
        if (AwaMode.isEnabled()) return; // AWA 模式：脚本不得控制小窗口
        if (secondWindowRenderer != null) {
            secondWindowRenderer.requestRenderUpdate();
        }
    }

    /**
     * 切换第二窗口显示源："blocks"=方块贴图集, "ui"=背包UI元素, "screenshot"=主画面（占位）。
     * 下一帧自动重建纹理并显示。
     */
    public static void setSecondWindowSource(String source) {
        if (AwaMode.isEnabled()) return; // AWA 模式：脚本不得控制小窗口
        if (secondWindowRenderer != null) {
            secondWindowRenderer.setDisplaySource(source);
        }
    }

    // ===== 可配置第二窗口（多窗口 + 自定义大小/位置/全屏/可关闭）=====
    // 经 SecondWindowManager 管理，区别于上面内置的固定 400x300 单例 secondWindowRenderer。
    // 创建走 requestCreate（后台线程登记，主线程 tick 代做 GLFW 创建，避免跨线程 FATAL abort）；
    // 缩放/全屏/改色/关闭也是纯 GLFW 操作，后台线程调用安全（只改数值/不切上下文）。

    /** 创建可配置第二窗口（跨线程安全）。成功返回 id；已存在/非法返回 ""。
     * @param focusable 是否抢焦点（true=前台创建，MC 失去焦点自动暂停；false=后台创建，MC 不掉焦点） */
    public static String createSecondWindow(String id, int width, int height, int x, int y,
                                             boolean closable, boolean fullscreenCap, boolean resizable,
                                             boolean focusable) {
        if (AwaMode.isEnabled()) return ""; // AWA 模式：脚本不得创建/控制小窗口
        return SecondWindowManager.getInstance().requestCreate(id, width, height, x, y, closable, fullscreenCap, resizable, focusable);
    }

    /** 设置可配置第二窗口内显示的文字（支持 § 颜色码）。 */
    public static void setSecondWindowText(String id, String text) {
        if (AwaMode.isEnabled()) return;
        SecondWindowManager.getInstance().setWindowText(id, text);
    }

    /** 完整设置文字：文字 + 大小(px) + 九宫格位置(0左/上 1中 2右/下) + 基础色(0xAARRGGBB) + 数字坐标位置(posX/posY, -1=跟随九宫格)。 */
    public static void setSecondWindowTextEx(String id, String text, int fontSize, int anchorX, int anchorY, int baseColor, int posX, int posY) {
        if (AwaMode.isEnabled()) return;
        SecondWindowManager.getInstance().setWindowTextEx(id, text, fontSize, anchorX, anchorY, baseColor, posX, posY);
    }

    /** 只改文字位置（px/py 像素坐标，-1=跟随九宫格）。 */
    public static void setSecondWindowTextPos(String id, int posX, int posY) {
        if (AwaMode.isEnabled()) return;
        SecondWindowManager.getInstance().setWindowTextPos(id, posX, posY);
    }

    /** 修改可配置第二窗口的标题栏文字（去 § 码后显示）。 */
    public static void setSecondWindowTitle(String id, String title) {
        if (AwaMode.isEnabled()) return;
        SecondWindowManager.getInstance().setWindowTitle(id, title);
    }

    /** 缩放可配置第二窗口。 */
    public static void resizeSecondWindow(String id, int width, int height) {
        if (AwaMode.isEnabled()) return;
        SecondWindowManager.getInstance().resizeWindow(id, width, height);
    }

    /** 切换可配置第二窗口全屏/窗口化。 */
    public static void toggleSecondWindowFullscreen(String id) {
        if (AwaMode.isEnabled()) return;
        SecondWindowManager.getInstance().toggleFullscreen(id);
    }

    /** 设置可配置第二窗口背景色。 */
    public static void setSecondWindowColor(String id, float r, float g, float b, float a) {
        if (AwaMode.isEnabled()) return;
        SecondWindowManager.getInstance().setBackgroundColor(id, r, g, b, a);
    }

    /** 关闭并销毁可配置第二窗口。 */
    public static void closeSecondWindow(String id) {
        if (AwaMode.isEnabled()) return;
        SecondWindowManager.getInstance().closeWindow(id);
    }

    /** 播放多窗口编排（JSON 时间轴）。 */
    public static boolean playTimeline(java.io.File file) {
        if (AwaMode.isEnabled()) return false;
        return TimelinePlayer.start(file);
    }

    /** 停止多窗口编排。 */
    public static void stopTimeline() {
        TimelinePlayer.stop();
    }

    /** 保存编排运行时 JSON（与 CB_<id>.java 同目录）。 */
    public static void saveTimeline(String id, String json) {
        try {
            java.nio.file.Path p = codeblockmod.util.CodeBlockPaths.programsDir().resolve(id + ".timeline.json");
            java.nio.file.Files.writeString(p, json, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Throwable t) {
            System.out.println("[CodeBlockMod] 编排 JSON 保存失败: " + t);
        }
    }

    /** 查询可配置第二窗口是否存活。 */
    public static boolean hasSecondWindow(String id) {
        if (AwaMode.isEnabled()) return false;
        return SecondWindowManager.getInstance().hasWindow(id);
    }

    /** 清屏：清掉可配置第二窗口内的文字与画面镜像，恢复纯背景色（窗口不关闭）。 */
    public static void clearSecondWindow(String id) {
        if (AwaMode.isEnabled()) return;
        SecondWindowManager.getInstance().clearWindow(id);
    }

    /** 移动可配置第二窗口到屏幕坐标 (x,y)。比关闭+重建轻量（不重建 GL 上下文/纹理）。 */
    public static void moveSecondWindow(String id, int x, int y) {
        if (AwaMode.isEnabled()) return;
        SecondWindowManager.getInstance().moveWindow(id, x, y);
    }

    /** 按增量移动可配置第二窗口（当前位置 + dx/dy）。 */
    public static void moveSecondWindowBy(String id, int dx, int dy) {
        if (AwaMode.isEnabled()) return;
        SecondWindowManager.getInstance().moveWindowBy(id, dx, dy);
    }

    /** 按百分比缩放可配置第二窗口（100=原尺寸；相对当前尺寸连续缩放）。 */
    public static void scaleSecondWindow(String id, int percent) {
        if (AwaMode.isEnabled()) return;
        SecondWindowManager.getInstance().scaleWindowBy(id, percent);
    }

    /** 主窗口黑屏开关（true=黑屏跳过渲染，false=正常）。游戏逻辑始终继续运行。 */
    public static void setSuppressMainRender(boolean suppress) {
        if (AwaMode.isEnabled() && !AwaPrank.isActive()) {
            // AWA 模式：脚本不得解除主窗口黑屏（彩蛋期间除外——彩蛋要临时显示主窗口，
            // 内部直接操作 RenderRedirect，这里不能把脚本的调用重新盖上黑屏）
            RenderRedirect.setSuppressMainRender(true);
            return;
        }
        RenderRedirect.setSuppressMainRender(suppress);
    }

    /** 查询主窗口是否黑屏。 */
    public static boolean isSuppressMainRender() {
        return RenderRedirect.isSuppressMainRender();
    }

    /** 小窗口黑屏开关（true=黑屏跳过内容渲染，false=正常）。 */
    public static void setSuppressWindow(String id, boolean suppress) {
        if (AwaMode.isEnabled()) return;
        RenderRedirect.setSuppressWindow(id, suppress);
    }

    /** 查询某小窗口是否黑屏。 */
    public static boolean isWindowSuppressed(String id) {
        return RenderRedirect.isWindowSuppressed(id);
    }

    /** 获取当前 F3 文本（左列+右列合并，\n 分隔）。F3 未开返回空字符串。 */
    public static String getF3Text() {
        return F3TextCapture.getF3Text();
    }

    /** 查询 F3 是否已显示（有内容）。 */
    public static boolean hasF3Content() {
        return F3TextCapture.hasF3Content();
    }

    /** 主窗口 F3 抑制：true=小窗口镜像 F3 时主窗口不画 F3 文字；false=恢复主窗口 F3。 */
    public static void setF3MainSuppressed(boolean suppressed) {
        F3TextCapture.setMainF3Suppressed(suppressed);
    }

    /** 设置可配置第二窗口显示源+抓帧间隔：""=纯背景+文字；"screen"=实时镜像主画面（任意界面含模组GUI都会复刻）。
     *  frameInterval=每多少帧抓一次（1=每帧最流畅，10=默认，越大越省），<=0 用默认 10。 */
    public static void setSecondWindowSource(String id, String source, int frameInterval) {
        if (AwaMode.isEnabled()) return;
        SecondWindowManager.getInstance().setWindowSource(id, source, frameInterval);
    }

    /** 旧版兼容：设置显示源，用默认 10 帧间隔。 */
    public static void setSecondWindowSource(String id, String source) {
        if (AwaMode.isEnabled()) return;
        SecondWindowManager.getInstance().setWindowSource(id, source);
    }

    /** V3.34：设置框选区域显示源：从主画面裁剪 (x,y,w,h) 区域实时复制到窗口（屏幕像素坐标，左上原点）。 */
    public static void setSecondWindowRegion(String id, int x, int y, int w, int h, int frameInterval) {
        if (AwaMode.isEnabled()) return;
        SecondWindowManager.getInstance().setWindowRegion(id, x, y, w, h, frameInterval);
    }

    /** V3.34：设置区域显示效果：rotation 0/1/2/3=0°/90°/180°/270°顺时针；mirror 0=无 1=左右 2=上下。 */
    public static void setSecondWindowRegionEffect(String id, int rotation, int mirror) {
        if (AwaMode.isEnabled()) return;
        SecondWindowManager.getInstance().setWindowRegionEffect(id, rotation, mirror);
    }

    /** V3.35：设置区域显示效果（任意角度）：degrees 顺时针度数（任意浮点值，自动归一）；mirror 同上。 */
    public static void setSecondWindowRegionEffectDeg(String id, float degrees, int mirror) {
        if (AwaMode.isEnabled()) return;
        SecondWindowManager.getInstance().setWindowRegionEffectDeg(id, degrees, mirror);
    }

    /** V3.34：设置任意界面显示源：界面类简单名匹配（忽略大小写，Screen 后缀可省略），关闭界面后定格。 */
    public static void setSecondWindowCustomScreen(String id, String screenName, int frameInterval) {
        if (AwaMode.isEnabled()) return;
        SecondWindowManager.getInstance().setWindowCustomScreen(id, screenName, frameInterval);
    }

    /** V3.35：设置四角扭曲（CSV "x1,y1,...,x4,y4" 顺时针 LT/RT/RB/LB，屏幕像素坐标）；空串清除。 */
    public static void setSecondWindowRegionWarp(String id, String warpCsv) {
        if (AwaMode.isEnabled()) return;
        SecondWindowManager.getInstance().setWindowRegionWarp(id, warpCsv);
    }

    /** V3.36：设置任务栏分组：同组窗口堆叠为一个独立任务栏图标（与 MC 主窗口分开）。
     *  group 相同=同组；空串=恢复默认。iconPath 空=自动生成彩色图标；非空=png/jpg 文件路径。 */
    public static void setSecondWindowTaskbarGroup(String id, String group, String iconPath) {
        if (AwaMode.isEnabled()) return;
        SecondWindowManager.getInstance().setWindowTaskbarGroup(id, group, iconPath);
    }

    /** V3.40：设置套索（CSV "x1,y1,x2,y2,..." 屏幕像素，≥3 点）；空串清除。
     *  圈内显示画面、圈外=窗口背景色；与扭曲互斥。 */
    public static void setSecondWindowRegionLasso(String id, String lassoCsv) {
        if (AwaMode.isEnabled()) return;
        SecondWindowManager.getInstance().setWindowRegionLasso(id, lassoCsv);
    }

    /** V3.41：窗口显示图片：name=res/pictures/ 相对路径或绝对路径；窗口尺寸自动跟随图片分辨率。 */
    public static void setSecondWindowPicture(String id, String name) {
        if (AwaMode.isEnabled()) return;
        SecondWindowManager.getInstance().setWindowPicture(id, name);
    }

    /** V3.41：窗口播放视频：name=res/videos/ 相对路径或绝对路径（mp4/H.264）；窗口尺寸自动跟随视频分辨率。 */
    public static void setSecondWindowVideo(String id, String name, boolean loop) {
        if (AwaMode.isEnabled()) return;
        SecondWindowManager.getInstance().setWindowVideo(id, name, loop);
    }

    /** 开启/关闭「预设自动识别」（作用于内置单例第二窗口）：按主窗口当前界面自动切 screenshot 并自动对齐尺寸。 */
    public static void setSecondWindowPresetEnabled(boolean enabled) {
        if (AwaMode.isEnabled()) return;
        if (secondWindowRenderer != null) {
            secondWindowRenderer.setPresetEnabled(enabled);
        }
    }

    /** 退出 MC 时统一清理所有可配置窗口（在 onServerAboutToStop 调用）。 */
    public static void destroySecondWindows() {
        SecondWindowManager.getInstance().destroyAll();
    }

    /** 读取该方块已保存的 Blockly 积木 XML（编辑器重开时据此还原图形）。 */
    public static Optional<String> loadBlocks(String id) {
        if (id == null || id.isEmpty()) {
            return Optional.empty();
        }
        Path blocks = CodeBlockPaths.programsDir().resolve("CB_" + id + ".blocks");
        try {
            if (Files.exists(blocks)) {
                return Optional.of(Files.readString(blocks, StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
        }
        return Optional.empty();
    }

    /** 保存程序：先写临时文件再原子改名，避免服务端读到半截文件。同时落一份 Blockly XML 供重编辑。 */
    public static void saveProgram(String id, String ext, String code, String xml) {
        if (id == null || id.isEmpty()) {
            return;
        }
        String safeExt = "java".equals(ext) ? "java" : "codescript";
        Path dir = CodeBlockPaths.programsDir();
        Path target = dir.resolve("CB_" + id + "." + safeExt);
        Path tmp = dir.resolve("CB_" + id + "." + safeExt + ".tmp");
        Path blocksTarget = dir.resolve("CB_" + id + ".blocks");
        Path blocksTmp = dir.resolve("CB_" + id + ".blocks.tmp");
        try {
            Files.createDirectories(dir);
            Files.writeString(tmp, code, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (Exception atomicFailed) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            if (xml != null && !xml.isEmpty()) {
                Files.writeString(blocksTmp, xml, StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
                try {
                    Files.move(blocksTmp, blocksTarget, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (Exception atomicFailed) {
                    Files.move(blocksTmp, blocksTarget, StandardCopyOption.REPLACE_EXISTING);
                }
            } else if (xml != null) {
                // V3.41c：xml 明确传空串 = 源码模式（删掉积木缓存，防止旧积木回写覆盖手改源码）
                try {
                    Files.deleteIfExists(blocksTarget);
                } catch (Exception ignored) {
                }
            }
        } catch (Exception e) {
            System.err.println("[代码方块] 保存程序失败：" + e);
        }
    }

    /** 读取命令面板程序（CB_<id>.cmdprog.json，结构化积木 JSON）。 */
    public static Optional<String> loadCmdProg(String id) {
        if (id == null || id.isEmpty()) {
            return Optional.empty();
        }
        Path f = CodeBlockPaths.programsDir().resolve("CB_" + id + ".cmdprog.json");
        try {
            if (Files.exists(f)) {
                return Optional.of(Files.readString(f, StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
        }
        return Optional.empty();
    }

    /** 保存命令面板程序：写 CB_<id>.cmdprog.json（临时文件+原子改名）。 */
    public static void saveCmdProg(String id, String json) {
        if (id == null || id.isEmpty() || json == null || json.isEmpty()) {
            return;
        }
        Path dir = CodeBlockPaths.programsDir();
        Path target = dir.resolve("CB_" + id + ".cmdprog.json");
        Path tmp = dir.resolve("CB_" + id + ".cmdprog.json.tmp");
        try {
            Files.createDirectories(dir);
            Files.writeString(tmp, json, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (Exception atomicFailed) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception e) {
            System.err.println("[代码方块] 保存命令面板失败：" + e);
        }
    }

    /**
     * 读取方块的命令配置（命令文本 + 模式 + 是否始终激活）。
     * 存在 CB_<id>.cmdconfig 文件时从文件读，否则返回默认空配置。
     */
    public static String loadCmdConfig(String id) {
        if (id == null || id.isEmpty()) {
            return "{\"command\":\"\",\"mode\":0,\"auto\":false}";
        }
        Path f = CodeBlockPaths.programsDir().resolve("CB_" + id + ".cmdconfig");
        try {
            if (Files.exists(f)) {
                String json = Files.readString(f, StandardCharsets.UTF_8);
                return json.isBlank() ? "{\"command\":\"\",\"mode\":0,\"auto\":false}" : json;
            }
        } catch (Exception ignored) {
        }
        return "{\"command\":\"\",\"mode\":0,\"auto\":false}";
    }

    /**
     * 保存方块的命令配置：写 .cmdconfig 文件 + 通知服务端更新方块实体的命令字段。
     */
    public static void saveCmdConfig(String id, String command, int mode, boolean auto) {
        if (id == null || id.isEmpty()) return;
        Path dir = CodeBlockPaths.programsDir();
        Path target = dir.resolve("CB_" + id + ".cmdconfig");
        String json = "{\"command\":" + jsonLit(command) + ",\"mode\":" + mode + ",\"auto\":" + auto + "}";
        try {
            Files.createDirectories(dir);
            Files.writeString(target, json, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (Exception e) {
            System.err.println("[代码方块] 保存命令配置失败：" + e);
        }
        // 通知服务端更新方块实体
        Minecraft mc = Minecraft.getInstance();
        IntegratedServer server = mc.getSingleplayerServer();
        if (server == null) return;
        ResourceKey<Level> dim = mc.level.dimension();
        server.execute(() -> {
            CodeBlockEntity be = CodeBlockEntity.findById(id);
            if (be != null) {
                be.setCommandConfig(command, mode, auto);
            }
        });
    }

    /**
     * 编译某方块的程序（游戏内 javac，无 JDK 时回退 ECJ 附加模组），
     * 把产物 .class 写在 Java 源码同目录、同名（CB_<id>.class，内部类用全限定名）。
     * 返回 JSON：{"ok":bool,"output":str}。
     */
    public static String compileProgram(String id) {
        Path dir = CodeBlockPaths.programsDir();
        Path java = dir.resolve("CB_" + id + ".java");
        if (!Files.exists(java)) {
            return "{\"ok\":false,\"output\":\"找不到 CB_" + id + ".java，请先保存程序。\"}";
        }
        String src;
        try {
            src = Files.readString(java, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "{\"ok\":false,\"output\":\"读取源码失败：" + e + "\"}";
        }
        InGameJavaCompiler.Result r = InGameJavaCompiler.compile(src);
        if (!r.ok) {
            return "{\"ok\":false,\"output\":" + jsonLit(r.error) + "}";
        }
        StringBuilder written = new StringBuilder();
        try {
            for (Map.Entry<String, byte[]> e : r.classes.entrySet()) {
                String fname = e.getKey().replace('.', '/') + ".class";
                Path out = dir.resolve(fname);
                Files.createDirectories(out.getParent());
                Files.write(out, e.getValue());
                written.append(out.getFileName()).append(" ");
            }
        } catch (Exception e) {
            return "{\"ok\":false,\"output\":\"编译成功但写出 .class 失败：" + e + "\"}";
        }
        return "{\"ok\":true,\"output\":" + jsonLit("编译成功 ✓\n已写出：" + written.toString().trim()) + "}";
    }

    /** 把任意字符串转成 JSON 字符串字面量（转义双引号、反斜杠、控制字符）。 */
    private static String jsonLit(String s) {
        if (s == null) return "\"\"";
        StringBuilder sb = new StringBuilder(s.length() + 2).append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
                }
            }
        }
        return sb.append('"').toString();
    }
}
