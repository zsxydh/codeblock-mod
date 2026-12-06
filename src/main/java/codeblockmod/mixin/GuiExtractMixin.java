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

import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 帧中 HUD 捕获钩子（V3.23）：注入 Gui.extractRenderState RETURN。
 *
 * 背景（V3.22b 树诊断+dump 实证）：帧尾时机二次提取 HUD 时，blitSprite（快捷栏背景/血心/
 * 饥饿图标）和文字（数量数字）录制的元素渲染不出来，而 item（物品图标，走模型系统）正常——
 * 26.2 有帧级资源管理（GraphicsResourceAllocator），帧中分配的 GUI 图集等纹理资源帧尾已释放，
 * 纯录制的元素引用死纹理→渲染丢弃。物品走 ItemModelResolver/itemAtlas 不依赖帧级纹理所以存活。
 *
 * 修复：把 HUD 层捕获挪到【帧中、游戏自己的 GUI 提取刚完成处】——此刻帧级资源全部活着，
 * 与主窗口提取同环境。renderFrame 帧尾钩子退化为兜底（防 Gui.extractRenderState 不跑的帧）。
 */
@Mixin(Gui.class)
abstract class GuiExtractMixin {

    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void codeblockmod$onGuiExtractEnd(CallbackInfo ci) {
        codeblockmod.client.SecondWindowManager.getInstance().onGuiExtractEnd();
    }
}
