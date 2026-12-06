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

import codeblockmod.client.RenderRedirect;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuSurface;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 渲染重定向 Mixin：拦截主窗口的画面 blit，实现无闪烁黑屏 + 帧尾抓取钩子。
 *
 * 26.2 渲染流程：render() 正常执行 → Minecraft.renderFrame() 调
 * GpuSurface.blitFromTexture(cmd, mainRT.colorTextureView) 把 mainRenderTarget 复制到主窗口屏幕 →
 * GpuSurface.present() 显示。
 *
 * 黑屏策略（V3.17 改版）：黑屏时 blit 一张纯黑纹理（RenderRedirect 维护，clearColorTexture 清黑），
 * mainRenderTarget 完全不碰——screen 镜像/HUD 特写/小窗口在黑屏模式下继续有完整数据。
 * ⚠️ 旧方案（blit 后 GL clear 当前绑定的 FBO）依赖"blit 后绑定的是屏幕 FBO"这一未验证假设，不可靠。
 *
 * 帧尾抓取钩子（V3.18）：renderFrame RETURN 时通知 SecondWindowManager 入队 HUD 下载命令。
 * 画面此刻完整，且距下一帧开头的 clear 最远——旧时机（clientTick 入队）会撞上帧头清空
 * 导致拷到全黑（dump 实证：主画面血条可见但 HUD dump 纯黑）。
 */
@Mixin(value = Minecraft.class, priority = 1100)
public abstract class MinecraftRenderMixin {

    @Redirect(method = "renderFrame",
            at = @At(value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/systems/GpuSurface;blitFromTexture(Lcom/mojang/blaze3d/systems/CommandEncoder;Lcom/mojang/blaze3d/textures/GpuTextureView;)V"))
    private void codeblockmod$redirectBlit(GpuSurface surface, CommandEncoder encoder, GpuTextureView textureView) {
        if (RenderRedirect.isSuppressMainRender()) {
            // 黑屏：blit 纯黑纹理（与原画面同尺寸），mainRenderTarget 原封不动
            GpuTextureView black = RenderRedirect.getBlackView(encoder, textureView.getWidth(0), textureView.getHeight(0));
            if (black != null) {
                surface.blitFromTexture(encoder, black);
                return;
            }
            // 兜底：黑纹理获取失败时 blit 原画面（黑屏失效但不崩）
        }
        surface.blitFromTexture(encoder, textureView);
    }

    /** 帧尾抓取钩子：renderFrame RETURN（画面完整、present 已做/将做）时入队 HUD 下载。 */
    @Inject(method = "renderFrame", at = @At("RETURN"))
    private void codeblockmod$onFrameEnd(CallbackInfo ci) {
        codeblockmod.client.SecondWindowManager.getInstance().onFrameEndCapture();
    }
}
