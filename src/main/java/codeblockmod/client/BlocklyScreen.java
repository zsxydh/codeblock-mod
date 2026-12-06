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

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.dimaskama.mcef.api.MCEFApi;
import net.dimaskama.mcef.api.MCEFBrowser;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.network.chat.Component;
import org.joml.Matrix3x2f;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * 游戏内 Blockly 图形化编程界面：用 MCEF（内嵌 Chromium）把本地 HTTP 服务上的
 * editor.html 整屏渲染进 MC 画面，鼠标/键盘事件全部转发给浏览器。
 * 内核尚未就绪时，整屏渲染一个带百分比 / 速度 / 剩余时间的进度条，避免下载时干等。
 */
public class BlocklyScreen extends Screen {
    private final String blockId;
    private final String program;
    private MCEFBrowser browser;
    private String status = "正在启动内置浏览器…";
    /** 内核异步就绪后由 MCEF 完成时回调赋值；只在异步线程写、主线程每帧读，避免跨线程渲染崩溃。 */
    private volatile MCEFApi readyApi = null;
    private String lastError = null;
    /**
     * 浏览器纹理相对于 MC GUI 的缩放倍数（>=1）。
     * 用更大的分辨率建浏览器纹理以缓解模糊；同时鼠标/滚轮坐标须同倍缩放再转发，
     * 否则会出现"点 A 处却选中 B 处"的偏移。
     */
    private int browserScale = 1;

    // ===== 下载进度条采样（MCEF 只给 0~1 的百分比，速度/剩余时间按估计总大小推算）=====
    /** Chromium 内核估计总大小（仅用于推算速度与剩余时间，标注"约"）。 */
    private static final float DL_EST_TOTAL = 180f * 1024 * 1024; // ~180 MB
    private long dlLastTime = -1;
    private float dlLastPct = 0f;
    private float dlSpeed = 0f; // 平滑后的下载速度（字节/秒）
    private MCEFApi.Initialization.Stage lastStage = null;

    public BlocklyScreen(String blockId, String program) {
        super(Component.translatable("codeblockmod.screen.editor"));
        this.blockId = blockId;
        this.program = program == null ? "" : program;
    }

    private String editorUrl() {
        StringBuilder u = new StringBuilder("http://127.0.0.1:")
                .append(CodeBlockModClient.httpPort)
                .append("/editor.html?id=").append(blockId);
        if (!program.isEmpty()) {
            u.append("&prog=").append(URLEncoder.encode(program, StandardCharsets.UTF_8).replace("+", "%20"));
        }
        return u.toString();
    }

    @Override
    protected void init() {
        // 解锁 Windows IME（中文输入法）：游戏窗口默认锁英文，导致编辑器里打不了中文
        ImeSupport.enable();
        registerReadyCallback();
        tryCreateBrowser();
    }

    /**
     * 内核异步初始化（下载→解压→安装→启动）完成时由 MCEF 回调。
     * 这里只在完成线程给 volatile 字段赋值，绝不碰 GL/浏览器对象；
     * 真正的 createBrowser 交给主线程每帧的 tryCreateBrowser，避免跨线程渲染崩溃。
     * 同时：初始化一旦失败就把原因记下来，否则会像旧版一样"进度到 100% 却永远不弹编辑器"。
     */
    private void registerReadyCallback() {
        var init = McefBridge.initialization;
        if (init == null || init.isDone()) {
            return;
        }
        init.getFuture().whenComplete((api, err) -> {
            if (err != null) {
                lastError = err.getClass().getSimpleName();
            } else {
                readyApi = api;
            }
        });
    }

    /** 主线程每帧调用：内核已就绪就立即创建浏览器；未就绪只更新进度文字；失败则明确报错。 */
    private void tryCreateBrowser() {
        if (browser != null) {
            return;
        }
        if (lastError != null) {
            status = "浏览器内核启动失败：" + lastError + "（请检查 MCEF Modern 是否已安装，或重启游戏重试）";
            return;
        }
        var init = McefBridge.initialization;
        if (init == null) {
            status = "MCEF 尚未初始化，请重启游戏后再试。";
            return;
        }
        if (!init.isDone()) {
            return;
        }
        MCEFApi api = readyApi;
        if (api == null) {
            try {
                api = MCEFApi.getInstance(); // 此时已 DONE，join 不阻塞
            } catch (Throwable t) {
                status = "浏览器内核启动失败：" + t.getClass().getSimpleName();
                return;
            }
        }
        if (api == null) {
            status = "浏览器内核启动失败：实例为空";
            return;
        }
        try {
            browser = api.createBrowser(editorUrl(), false);
            // 高分屏清晰化：按 GUI 缩放倍数建立浏览器纹理，
            // MC 再把原生纹理缩进 GUI 框，避免被放大成糊。
            // 同时把倍数存到 browserScale，鼠标/滚轮坐标须同倍缩放再转发给浏览器。
            browserScale = 1;
            try {
                browserScale = Math.min(2, Math.max(1, Minecraft.getInstance().getWindow().getGuiScale()));
            } catch (Throwable ignored) {
            }
            browser.resize(Math.max(1, width * browserScale), Math.max(1, height * browserScale));
            browser.setFocus(true);
        } catch (Throwable t) {
            status = "浏览器内核启动失败：" + t.getClass().getSimpleName() + " " + String.valueOf(t.getMessage());
        }
    }

    @Override
    protected void repositionElements() {
        super.repositionElements();
        if (browser != null) {
            browser.resize(Math.max(1, width * browserScale), Math.max(1, height * browserScale));
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        tryCreateBrowser();
        if (browser == null) {
            renderInitScreen(guiGraphics);
            return;
        }
        GpuTextureView view = browser.getTextureView();
        if (view != null) {
            guiGraphics.guiRenderState.addGuiElement(new BlitRenderState(
                    RenderPipelines.GUI_TEXTURED,
                    TextureSetup.singleTexture(view,
                            RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR)),
                    new Matrix3x2f(guiGraphics.pose()),
                    0, 0, width, height,
                    0.0F, 1.0F, 0.0F, 1.0F,
                    0xFFFFFFFF,
                    guiGraphics.scissorStack.peek()));
        }
        guiGraphics.requestCursor(browser.getCursorType());
    }

    /** 内核未就绪 / 出错时整屏渲染进度条 + 百分比 +（下载阶段）速度/剩余时间。 */
    private void renderInitScreen(GuiGraphicsExtractor g) {
        g.fill(0, 0, width, height, 0xFF101018);

        float pct;
        String title;
        String detail;
        if (lastError != null) {
            pct = 0f;
            title = "浏览器内核启动失败：" + lastError;
            detail = "请检查 MCEF Modern 是否已安装，或重启游戏重试";
        } else {
            var init = McefBridge.initialization;
            if (init == null) {
                pct = 0f;
                title = "MCEF 尚未初始化，请重启游戏后再试。";
                detail = "";
            } else if (!init.isDone()) {
                pct = Math.max(0f, Math.min(1f, init.getPercentage()));
                var stage = init.getStage();
                if (stage != lastStage) { // 阶段切换：重置速度采样，避免跨阶段速度失真
                    dlLastTime = -1;
                    dlSpeed = 0f;
                    lastStage = stage;
                }
                title = stageTitle(stage, pct);
                detail = stageSpeedEta(stage, pct);
            } else {
                pct = 1f;
                title = "内核已就绪，正在打开编辑器…";
                detail = "";
            }
        }

        int barW = Math.min(440, width - 80);
        int barH = 20;
        int bx = (width - barW) / 2;
        int by = height / 2 - 40;

        // 百分比数字
        g.centeredText(font, Math.round(pct * 100) + "%", width / 2, by - 24, 0xFFFFFFFF);
        // 进度条边框 + 背景 + 填充
        g.fill(bx - 2, by - 2, bx + barW + 2, by + barH + 2, 0xFF2a2a33);
        g.fill(bx, by, bx + barW, by + barH, 0xFF1c1c24);
        int fillW = (int) (barW * pct);
        if (fillW > 0) {
            int col = (lastError != null) ? 0xFFe05555 : (pct >= 0.999f ? 0xFF3ad06a : 0xFF4aa3ff);
            g.fill(bx, by, bx + fillW, by + barH, col);
        }
        // 文案
        g.centeredText(font, title, width / 2, by + barH + 12, 0xFFdde3ea);
        if (!detail.isEmpty()) {
            g.centeredText(font, detail, width / 2, by + barH + 30, 0xFF9ad0ff);
        }
        g.centeredText(font, "代码方块 ID：" + blockId, width / 2, by + barH + 54, 0xFF9AA0A6);
        g.centeredText(font, "按 Esc 返回游戏", width / 2, by + barH + 70, 0xFF9AA0A6);
    }

    private static String stageTitle(MCEFApi.Initialization.Stage s, float pct) {
        return switch (s) {
            case NOT_STARTED -> "正在准备浏览器内核…";
            case DOWNLOADING -> "首次使用需下载 Chromium 内核（约 180 MB，仅一次）：" + Math.round(pct * 100) + "%";
            case EXTRACTING -> "正在解压 Chromium 内核：" + Math.round(pct * 100) + "%";
            case INSTALL -> "正在安装 Chromium 内核：" + Math.round(pct * 100) + "%";
            case INITIALIZING -> "正在启动 Chromium 内核…";
            case DONE -> "内核已就绪，正在打开编辑器…";
        };
    }

    /** 仅 DOWNLOADING 阶段推算速度与剩余时间（按估计总大小）；其余阶段给阶段说明。 */
    private String stageSpeedEta(MCEFApi.Initialization.Stage s, float pct) {
        if (s != MCEFApi.Initialization.Stage.DOWNLOADING) {
            dlLastTime = -1;
            return switch (s) {
                case EXTRACTING -> "解压中（速度不可估算）";
                case INSTALL -> "安装中";
                case INITIALIZING -> "启动内核中…";
                default -> "";
            };
        }
        long now = System.currentTimeMillis();
        if (dlLastTime > 0 && now > dlLastTime) {
            float dt = (now - dlLastTime) / 1000f;
            float bytesNow = pct * DL_EST_TOTAL;
            float bytesPrev = dlLastPct * DL_EST_TOTAL;
            float inst = (bytesNow - bytesPrev) / dt;
            if (inst > 0f) dlSpeed = dlSpeed * 0.6f + inst * 0.4f;
        }
        dlLastTime = now;
        dlLastPct = pct;
        if (dlSpeed < 1024f) {
            return "正在下载…（大小为估计值）";
        }
        float remain = (DL_EST_TOTAL - pct * DL_EST_TOTAL) / dlSpeed;
        return "约 " + fmtSize(dlSpeed) + "/s · 剩余约 " + fmtTime(remain) + "（大小为估计值）";
    }

    private static String fmtSize(float bytesPerSec) {
        if (bytesPerSec >= 1024f * 1024f) return String.format("%.1f MB", bytesPerSec / (1024f * 1024f));
        return String.format("%.0f KB", bytesPerSec / 1024f);
    }

    private static String fmtTime(float seconds) {
        if (seconds < 1f) return "不到 1 秒";
        if (seconds < 60f) return String.format("%.0f 秒", seconds);
        long m = (long) (seconds / 60f);
        long s = (long) (seconds - m * 60f);
        return m + " 分 " + s + " 秒";
    }

    @Override
    public void removed() {
        // 锁回英文输入法：编辑器关闭后让游戏窗口恢复英文直输
        ImeSupport.disable();
        if (browser != null) {
            try {
                browser.close();
            } catch (Throwable ignored) {
            }
            browser = null;
        }
        super.removed();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (browser != null) {
            browser.onMouseClicked(scaleMouse(event), doubled);
            return true;
        }
        return super.mouseClicked(event, doubled);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (browser != null) {
            browser.onMouseReleased(scaleMouse(event));
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (browser != null) {
            browser.onMouseScrolled((int) (mouseX * browserScale), (int) (mouseY * browserScale), verticalAmount);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        if (browser != null) {
            browser.onMouseMoved((int) (mouseX * browserScale), (int) (mouseY * browserScale));
        }
        super.mouseMoved(mouseX, mouseY);
    }

    /**
     * 把 MC 鼠标点击事件坐标按 browserScale 缩放，对齐浏览器内部坐标系。
     * MouseButtonEvent 是 record(x, y, buttonInfo)，直接 new 一个缩放版。
     */
    private MouseButtonEvent scaleMouse(MouseButtonEvent event) {
        if (browserScale <= 1) return event;
        return new MouseButtonEvent(
                event.x() * browserScale,
                event.y() * browserScale,
                event.buttonInfo());
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        // Esc 交给原生逻辑关闭界面，其余按键全部交给网页
        if (browser != null && !isEscape(event)) {
            browser.onKeyPressed(event);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (browser != null && !isEscape(event)) {
            browser.onKeyReleased(event);
            return true;
        }
        return super.keyReleased(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (browser != null) {
            browser.onCharTyped(event);
            return true;
        }
        return super.charTyped(event);
    }

    private static boolean isEscape(KeyEvent event) {
        return event.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
