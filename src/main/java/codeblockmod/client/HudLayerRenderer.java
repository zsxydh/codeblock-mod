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
import net.minecraft.client.renderer.state.gui.GuiRenderState;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;
import org.joml.Vector4f;

/**
 * HUD 层单独渲染器（V3.21）：小窗口「HUD特写」不再截屏裁剪主画面，
 * 而是把 HUD 绘制指令单独录制到自己的 GuiRenderState，再用自己的 GuiRenderer
 * 实例渲到离屏纹理 → 读回 → 小窗口显示。
 *
 * 效果：纯 HUD 元素（快捷栏/血/饥饿/护甲/经验条/bossbar/药水图标/记分板），
 * 透明背景（小窗口端叠加纯黑底）；无世界画面、无 ESC 菜单蒙版、不受主窗口黑屏影响。
 * F3（独立窗口模式已覆盖）和保存指示器天然排除（vanilla 分开录制）。
 *
 * 原理（26.2 GUI 管线，反编译实证）：
 *  - Gui.extractRenderState 帧中把 HUD/Screen/F3 全录进共享 GuiRenderState，帧尾
 *    游戏自己的 GuiRenderer.render() 消费并 reset()——不能复用（会吃掉主画面 GUI）。
 *  - Hud.extractRenderState(extractor, deltaTracker) 是纯录制、公开方法、帧内幂等
 *    （仅两处字段写入 isHudHidden/deferredSubtitles，均在游戏自己的提取流程内先消费）。
 *  - GuiRenderer.draw() 内部调 gameRenderer.mainRenderTarget() 获取画目标 →
 *    GuiRendererMixin 精确重定向【仅这一处调用点】（V3.25）：redirect 置位时返回离屏 RT。
 *    ⚠️ 不能全局劫持 mainRenderTarget()（V3.21-V3.24 教训）：模组直画内容（Xaero waypoint
 *    文字等绕过录制层、渲染阶段直画主画面的东西）会被误引进离屏纹理。
 *  - executeDrawRange(Supplier, RenderTarget, ...) 接收 RT 参数 → 管线本身支持换目标。
 *  - TextureTarget("CodeBlockHudLayer", w, h, useDepth=true, RGBA8_UNORM)：与主画面
 *    同格式（MainTarget = RGBA8 + D32 深度）。
 *
 * ⚠️ 每帧多一次 HUD 录制（百级元素）+ 一张全窗口尺寸离屏纹理 + 一份 item atlas
 *（快捷栏物品烘焙，GuiRenderer 内部缓存，仅 guiScale 变化时失效）。
 */
public final class HudLayerRenderer {

    /** HUD 层录制状态（每帧 reset → extractRenderState → 自己的 GuiRenderer 消费）。 */
    private static GuiRenderState hudState;
    /** 自己的 GUI 渲染器实例（构造签名公开：状态 + featureRenderDispatcher + PIP 列表；
     *  HUD 无 PIP 内容（实体/皮肤/书/旗帜预览都是 Screen 层），传空列表安全）。 */
    private static GuiRenderer hudGuiRenderer;
    /** 离屏渲染目标：尺寸跟主画面，HUD 指令画在这，透明背景。 */
    private static TextureTarget hudRT;
    /** 重定向标志：非 null 时 GameRendererMixin.mainRenderTarget() 返回它。
     *  仅渲染线程帧尾钩子内短暂置位（try/finally 必清，防主管线被劫持）。 */
    private static volatile RenderTarget redirect;

    /** 诊断日志节流。 */
    private static volatile long lastDiagMs = 0;

    private HudLayerRenderer() {}

    /** Mixin GameRenderer.mainRenderTarget() 查询当前重定向目标（null=不重定向）。 */
    public static RenderTarget redirectTarget() {
        return redirect;
    }

    /** 离屏 HUD 渲染目标（queueHudCapture 读回用；未初始化时 null）。 */
    public static RenderTarget hudRenderTarget() {
        return hudRT;
    }

    /**
     * 帧尾捕获一帧 HUD 层（Mixin renderFrame RETURN 调用；主 context current、渲染线程、
     * 游戏自己的 GUI 渲染已完成）。
     * 流程：二次录制 HUD → 离屏清全透明+清深度 → 重定向 → 自己的 GuiRenderer.render()。
     * 成功返回 true（hudRT 可读回）。
     */
    public static boolean captureFrame(Minecraft mc) {
        if (mc == null || mc.level == null || mc.gameRenderer == null || mc.gui == null || mc.getWindow() == null) return false;
        try {
            RenderTarget mainRT = mc.gameRenderer.mainRenderTarget();
            if (mainRT == null) return false;
            // 惰性初始化：状态 + 渲染器（featureRenderDispatcher 复用游戏的，公开 getter）
            if (hudState == null) {
                hudState = new GuiRenderState();
                hudGuiRenderer = new GuiRenderer(hudState,
                        mc.gameRenderer.featureRenderDispatcher(), java.util.List.of());
            }
            // 离屏 RT 跟主画面尺寸（GUI 正交投影按 windowRenderState 全窗口算，
            // RT 尺寸一致才能保证 HUD 元素落在与主画面相同的像素位置）
            int w = Math.max(16, mainRT.width);
            int h = Math.max(16, mainRT.height);
            if (hudRT == null) {
                hudRT = new TextureTarget("CodeBlockHudLayer", w, h, true, GpuFormat.RGBA8_UNORM);
            } else if (hudRT.width != w || hudRT.height != h) {
                hudRT.resize(w, h);
            }
            // 1) 二次录制 HUD 层到自己的状态（游戏帧中已录过一次进主状态，此为独立副本；
            //    用 FilteredHudExtractor 白名单过滤录制入口（V3.22）：只放行快捷栏家族
            //    （hud/ 精灵白名单+物品+带内耐久/冷却+数量数字），聊天/定位条/模组内容一概丢弃；
            //    鼠标 GUI 坐标与 Gui.extractRenderState 同算法）
            hudState.reset();
            int mx = (int) mc.mouseHandler.getScaledXPos(mc.getWindow());
            int my = (int) mc.mouseHandler.getScaledYPos(mc.getWindow());
            FilteredHudExtractor extractor = new FilteredHudExtractor(mc, hudState, mx, my);
            mc.gui.hud.extractRenderState(extractor, mc.getDeltaTracker());
            // 2) 清离屏：颜色全透明（0,0,0,0）+ 深度 0。
            //    ⚠️ 深度必须清：GuiRenderer.draw() 只在 blur 分段时清深度，
            //    HUD 层无 blur 边界（firstDrawIndexAfterBlur=MAX）→ 不清深度会撞脏数据被 z-reject
            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
            encoder.clearColorTexture(hudRT.getColorTexture(), new Vector4f(0f, 0f, 0f, 0f));
            encoder.clearDepthTexture(hudRT.getDepthTexture(), 0.0);
            // 3) 重定向 mainRenderTarget() → 我们的离屏 RT，然后渲染 HUD 指令。
            //    try/finally 必清标志：render() 抛错也不能把主管线劫持留在下一帧
            redirect = hudRT;
            try {
                hudGuiRenderer.render();   // 内部自带 reset()（消费 hudState）
            } finally {
                redirect = null;
            }
            return true;
        } catch (Throwable t) {
            redirect = null;   // 兜底（finally 未覆盖的窗口期）
            if (System.currentTimeMillis() - lastDiagMs > 2000) {
                lastDiagMs = System.currentTimeMillis();
                System.out.println("[CodeBlockMod] HUD层渲染异常: " + t);
            }
            return false;
        }
    }
}
