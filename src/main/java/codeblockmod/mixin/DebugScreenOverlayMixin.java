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

import codeblockmod.client.F3TextCapture;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * F3 文字提取 Mixin：捕获 DebugScreenOverlay 的 F3 文本行，存到静态字段供小窗口读取。
 *
 * 两种模式（同一个注入点按开关切换）：
 * - 正常模式（mainF3Suppressed=false）：@At("RETURN") 尾部捕获，不影响主窗口 F3 正常绘制。
 * - 镜像模式（mainF3Suppressed=true，用户开了"小窗口显示F3"）：
 *   HEAD 捕获 + ci.cancel()——数据仍捕获（参数 lines），但不提交给 GuiGraphicsExtractor，
 *   主窗口不再绘制 F3 文字（F3 完整迁移到小窗口）。
 */
@Mixin(value = DebugScreenOverlay.class, priority = 1100)
public abstract class DebugScreenOverlayMixin {

    @Inject(method = "extractLines",
            at = @At("HEAD"), cancellable = true)
    private void codeblockmod$captureF3Lines(GuiGraphicsExtractor gfx, List<String> lines, boolean left,
                                             CallbackInfo ci) {
        // 只在 F3 overlay 真正打开时捕获（isOverlayVisible）。
        // F3 关闭时 26.2 仍会提取 ALWAYS_ON 的 fps 条目（2 行版），不能让它污染/覆盖数据。
        if (F3TextCapture.isF3Visible() && lines != null && !lines.isEmpty()) {
            codeblockmod.client.F3TextCapture.captureLines(lines, left);
        }
        // 镜像模式：主窗口不画 F3 文字（数据已在上面捕获）
        if (F3TextCapture.isMainF3Suppressed()) {
            ci.cancel();
        }
    }
}
