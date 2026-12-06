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

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.gui.render.pip.GuiBannerResultRenderer;
import net.minecraft.client.gui.render.pip.GuiBookModelRenderer;
import net.minecraft.client.gui.render.pip.GuiEntityRenderer;
import net.minecraft.client.gui.render.pip.GuiSkinRenderer;
import net.minecraft.client.renderer.state.gui.GuiRenderState;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;
import org.joml.Vector4f;

/**
 * 界面层（Screen）单独渲染器（V3.31）：小窗口「背包界面复制」「暂停界面复制」不截屏，
 * 而是把当前打开的 Screen 界面指令单独录制到自己的 GuiRenderState，再用自己的 GuiRenderer
 * 实例渲到离屏纹理 → 读回 → 小窗口显示。
 *
 * 与 HUD 特写（HudLayerRenderer）同构，但更简单：26.2 的 Screen 有独立提取入口
 * Screen.extractRenderStateWithTooltipAndSubtitles(extractor, mx, my, partialTick)（javap 实证，
 * final public），直接把自己构造的 GuiGraphicsExtractor 传进去 → 界面指令全部录进私有 state，
 * 无需元素过滤（HUD 特写靠白名单过滤一锅炖的录制流，Screen 入口天然只含本界面）。
 *
 * PIP（PictureInPicture）：背包界面的玩家模型预览/皮肤预览/书/旗帜是 PIP 渲染，
 * 游戏自己的 GuiRenderer 构造时现场 new 四个 PIP 渲染器（javap GameRenderer 实证）——
 * 我们照抄同款四件套（构造全 public）：GuiEntityRenderer(entityRenderDispatcher)/GuiSkinRenderer/
 * GuiBookModelRenderer/GuiBannerResultRenderer。
 *
 * 帧中时机（GuiExtractMixin @ Gui.extractRenderState RETURN）调用：帧级 GUI 资源活着
 * （V3.23 教训），与游戏自己的提取同环境。
 */
public final class ScreenLayerRenderer {

    /** 界面层录制状态（每帧 reset → extractRenderStateWithTooltipAndSubtitles → 自己的 GuiRenderer 消费）。 */
    private static GuiRenderState screenState;
    /** 自己的 GUI 渲染器（带完整 PIP 四件套，背包玩家预览可见）。 */
    private static GuiRenderer screenGuiRenderer;
    /** 离屏渲染目标：尺寸跟主画面（GUI 坐标按窗口 GUI 缩放布局，同尺寸元素才落对位置）。 */
    private static TextureTarget screenRT;
    /** 重定向标志：非 null 时 GuiRendererMixin 让 GuiRenderer.draw() 的 mainRenderTarget() 返回它。
     *  仅渲染线程帧中钩子内短暂置位（try/finally 必清）。 */
    private static volatile RenderTarget redirect;

    /** 诊断日志节流。 */
    private static volatile long lastDiagMs = 0;

    private ScreenLayerRenderer() {}

    /** Mixin GuiRenderer.draw 内查询当前重定向目标（null=不重定向）。 */
    public static RenderTarget redirectTarget() {
        return redirect;
    }

    /** 离屏界面渲染目标（queueScreenCapture 读回用；未初始化时 null）。 */
    public static RenderTarget screenRenderTarget() {
        return screenRT;
    }

    /**
     * 帧中捕获当前 Screen 界面层（GuiExtractMixin 钩子调用；主 context current、渲染线程、
     * 帧级 GUI 资源活着）。mc 无打开界面时返回 false（调用方保留旧画面）。
     * 调用方需先按显示源做 Screen 类型门控（inventory=容器界面 / pause=暂停菜单）。
     */
    public static boolean captureFrame(Minecraft mc) {
        if (mc == null || mc.gui == null || mc.gui.screen() == null
                || mc.gameRenderer == null || mc.getWindow() == null) return false;
        try {
            RenderTarget mainRT = mc.gameRenderer.mainRenderTarget();
            if (mainRT == null) return false;
            net.minecraft.client.gui.screens.Screen s = mc.gui.screen();
            // 惰性初始化：状态 + 渲染器（PIP 五件套照抄游戏自己的构造，javap GameRenderer 字节码实证：
            // GuiEntityRenderer(entityRenderDispatcher)/GuiSkinRenderer()/GuiBookModelRenderer()/
            // GuiBannerResultRenderer(mc.getAtlasManager())（AtlasManager implements SpriteGetter）/
            // GuiProfilerChartRenderer()）
            if (screenState == null) {
                screenState = new GuiRenderState();
                java.util.List<Object> pips = java.util.Arrays.asList(
                        new GuiEntityRenderer(mc.getEntityRenderDispatcher()),
                        new GuiSkinRenderer(),
                        new GuiBookModelRenderer(),
                        new GuiBannerResultRenderer(mc.getAtlasManager()),
                        new net.minecraft.client.gui.render.pip.GuiProfilerChartRenderer());
                @SuppressWarnings("unchecked")
                java.util.List<net.minecraft.client.gui.render.pip.PictureInPictureRenderer<?>> pipList =
                        (java.util.List<net.minecraft.client.gui.render.pip.PictureInPictureRenderer<?>>) (java.util.List<?>) pips;
                screenGuiRenderer = new GuiRenderer(screenState,
                        mc.gameRenderer.featureRenderDispatcher(), pipList);
            }
            // 离屏 RT 跟主画面尺寸（同 HudLayerRenderer 理由）
            int w = Math.max(16, mainRT.width);
            int h = Math.max(16, mainRT.height);
            if (screenRT == null) {
                screenRT = new TextureTarget("CodeBlockScreenLayer", w, h, true, GpuFormat.RGBA8_UNORM);
            } else if (screenRT.width != w || screenRT.height != h) {
                screenRT.resize(w, h);
            }
            // 1) 二次录制界面层到自己的状态（游戏帧中已录过一遍进主状态，此为独立副本）。
            //    鼠标 GUI 坐标与 HudLayerRenderer 同算法（tooltip 跟鼠标位置走）
            screenState.reset();
            int mx = (int) mc.mouseHandler.getScaledXPos(mc.getWindow());
            int my = (int) mc.mouseHandler.getScaledYPos(mc.getWindow());
            net.minecraft.client.gui.GuiGraphicsExtractor extractor =
                    new net.minecraft.client.gui.GuiGraphicsExtractor(mc, screenState, mx, my);
            s.extractRenderStateWithTooltipAndSubtitles(extractor, mx, my,
                    mc.getDeltaTracker().getGameTimeDeltaPartialTick(true));
            // 2) 清离屏：颜色全透明 + 深度 0（同 HUD 特写；深度必清防 z-reject 撞脏数据）
            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
            encoder.clearColorTexture(screenRT.getColorTexture(), new Vector4f(0f, 0f, 0f, 0f));
            encoder.clearDepthTexture(screenRT.getDepthTexture(), 0.0);
            // 3) 重定向 → 自己的 GuiRenderer 渲界面指令 → finally 复位（防主管线被劫持）
            redirect = screenRT;
            try {
                screenGuiRenderer.render();   // 内部自带 reset()（消费 screenState）
            } finally {
                redirect = null;
            }
            return true;
        } catch (Throwable t) {
            redirect = null;   // 兜底
            if (System.currentTimeMillis() - lastDiagMs > 2000) {
                lastDiagMs = System.currentTimeMillis();
                System.out.println("[CodeBlockMod] 界面层渲染异常: " + t);
            }
            return false;
        }
    }
}
