package codeblockmod.mixin;

import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * V3.30 世界渲染钩子（world 显示源）：
 * GameRenderer.renderLevel RETURN = 3D 世界（实体/粒子/手臂/迷雾）已画进 mainRenderTarget、
 * HUD/GUI（暂停菜单、箱子界面等）尚未叠加——此刻发起 PBO DMA 读，读到的就是"纯 3D 世界"。
 *
 * 原理：GL 命令流按序执行——注入的 glReadPixels(PACK_BUFFER) 排在 HUD 绘制命令之前，
 * GPU 执行到它时 mainRT 只含世界层 → 小窗口镜像无 HUD 无界面，与主画面所见一致。
 * 多层需求自动覆盖：暂停时按 ESC 列界面叠在主画面上，但 world 窗口抓的是 ESC 之前的
 * 世界层 → 暂停期间 world 窗口持续显示静止世界（无暂停菜单蒙层）。
 */
@Mixin(value = GameRenderer.class, priority = 1100)
public abstract class GameRendererMixin {

    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void codeblockmod$onWorldRendered(CallbackInfo ci) {
        codeblockmod.client.SecondWindowManager.getInstance().onWorldRendered();
    }
}
