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

package codeblockmod.mixin;

import codeblockmod.client.HudLayerRenderer;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.GameRenderer;
import com.mojang.blaze3d.pipeline.RenderTarget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * HUD 层渲染目标精确重定向（V3.25，替代 GameRendererMixin 的全局 mainRenderTarget() 劫持）。
 *
 * 背景：V3.21-V3.24 全局劫持 GameRenderer.mainRenderTarget()——redirect 置位期间【任何】调用方
 * 都拿到我们的离屏 RT，包括模组直画内容（Xaero waypoint 文字"D/此前死亡地点/357.1m"等
 * 绕过录制层、渲染阶段直画主画面的东西）——它们被误引进 HUD 特写小窗口（树诊断 text=3
 * 只有数量数字、死亡文字却显示=直画旁路实锤）。
 *
 * 修复：只重定向 GuiRenderer.draw() 内部的目标获取（vanilla GUI 渲染唯一入口），
 * 模组直画拿到的恢复为真主画面 → 不再混入 HUD 特写。
 * 标志仍由 HudLayerRenderer.captureFrame 的 try/finally 管理（我们自己 render() 期间置位，
 * 游戏自己的 guiRenderer.draw() 跑的时候标志必已清空，不受影响）。
 */
@Mixin(GuiRenderer.class)
abstract class GuiRendererMixin {

    @Redirect(method = "draw",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/GameRenderer;mainRenderTarget()Lcom/mojang/blaze3d/pipeline/RenderTarget;"))
    private RenderTarget codeblockmod$redirectHudDrawTarget(GameRenderer gameRenderer) {
        // V3.31：界面层（ScreenLayerRenderer）优先于 HUD 层（两者互斥使用：帧中钩子按显示源只跑一个）
        RenderTarget redirected = codeblockmod.client.ScreenLayerRenderer.redirectTarget();
        if (redirected == null) {
            redirected = HudLayerRenderer.redirectTarget();
        }
        return redirected != null ? redirected : gameRenderer.mainRenderTarget();
    }
}
