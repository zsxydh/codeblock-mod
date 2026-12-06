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
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.object.banner.BannerFlagModel;
import net.minecraft.client.model.object.book.BookModel;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.MapRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.profiling.ResultField;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import org.joml.Quaternionfc;
import org.joml.Vector3fc;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * HUD 层捕获专用的白名单过滤录制器（V3.22 引入，V3.24 修复内部链截胡）。
 *
 * ⚠️ V3.22-V3.23 的重大教训（树诊断 element=0/text=0 实证）：
 * GuiGraphicsExtractor 的重载之间存在【虚分派内部链】——
 *   blitSprite(Identifier 版) → this.blitSprite(TextureAtlasSprite 版) → this.blit(图集ID 版) → innerBlit
 *   text(String) → this.text(FormattedCharSequence) → addText
 *   fill(纯色版) → this.fill(TextureSetup 版)（可能）
 * 把内部链上的重载 override 成空实现=把自己放行的内容截胡在半路（element/text 全进不了树，
 * 只有 item（内部走 private 6 参版，无法 override 也不受影响）幸存——物品渲染出来、其余全丢）。
 *
 * V3.24 修复：白名单放行时置 insideAllowedCall 标志（runAllowed 包装），
 * 内部链重载（TAS 版/图集 blit/text(FCS)/text(Component)/fill(TextureSetup)）标志为 true 才放行；
 * 外部直调（模组内容、死亡地点文字、聊天）标志恒 false → 一律丢弃。
 *
 * 白名单（反编译自 26.2 vanilla 快捷栏家族录制调用）：
 *  - blitSprite(Identifier)：minecraft:hud/ 下快捷栏家族前缀（hud/hotbar|armor_|food_|air|heart/|experience_bar），
 *    排除 crosshair/effect_background/locator_bar；资源包换皮不改路径
 *  - item/fakeItem/itemDecorations：快捷栏物品+装饰
 *  - fill(纯色)：y 在快捷栏带内（耐久条+冷却遮罩，itemBar/itemCooldown 经此）
 *  - text(String)：y 在快捷栏带内且纯数字（数量数字，itemCount 经此）
 * 丢弃：等级数字（与模组文字同走 text(FCS) 外部直调，无法区分，宁缺毋滥）、tooltip、
 *  PIP（与 HudLayerRenderer 空 PIP 列表自洽）、形状线系、部件文字渲染器（黑洞）。
 */
public class FilteredHudExtractor extends GuiGraphicsExtractor {

    public FilteredHudExtractor(Minecraft mc, net.minecraft.client.renderer.state.gui.GuiRenderState state,
                                int mouseX, int mouseY) {
        super(mc, state, mouseX, mouseY);
    }

    /** 放行窗口标志：白名单放行的调用在执行期间为 true；内部链重载据此放行，外部直调恒 false。 */
    private boolean insideAllowedCall = false;

    /** 放行包装：执行 body 期间置内部链标志（支持嵌套，finally 恢复）。 */
    private void runAllowed(Runnable body) {
        boolean old = insideAllowedCall;
        insideAllowedCall = true;
        try {
            body.run();
        } finally {
            insideAllowedCall = old;
        }
    }

    /** 快捷栏家族精灵白名单：minecraft 命名空间 + hud/ 下指定前缀。 */
    private static boolean isHotbarFamilySprite(Identifier id) {
        if (id == null || !"minecraft".equals(id.getNamespace())) return false;
        String p = id.getPath();
        return p.startsWith("hud/hotbar") || p.startsWith("hud/armor_") || p.startsWith("hud/food_")
                || p.startsWith("hud/air") || p.startsWith("hud/heart/") || p.startsWith("hud/experience_bar");
    }

    /** 快捷栏本体 y 带（GUI 坐标，含余量）：文字/耐久条/冷却放行带。 */
    private boolean inHotbarBand(int y) {
        return y >= guiHeight() - 24 && y <= guiHeight();
    }

    // ===== 物品：全放行（内部 private 链，无截胡风险） =====

    @Override public void item(ItemStack stack, int x, int y) { super.item(stack, x, y); }
    @Override public void item(ItemStack stack, int x, int y, int seed) { super.item(stack, x, y, seed); }
    @Override public void item(LivingEntity entity, ItemStack stack, int x, int y, int seed) {
        super.item(entity, stack, x, y, seed);
    }
    @Override public void fakeItem(ItemStack stack, int x, int y) { super.fakeItem(stack, x, y); }
    @Override public void fakeItem(ItemStack stack, int x, int y, int seed) { super.fakeItem(stack, x, y, seed); }
    @Override public void itemDecorations(Font font, ItemStack stack, int x, int y) {
        super.itemDecorations(font, stack, x, y);
    }
    @Override public void itemDecorations(Font font, ItemStack stack, int x, int y, String text) {
        super.itemDecorations(font, stack, x, y, text);
    }

    // ===== 纯色矩形：仅快捷栏带内放行（耐久条/冷却遮罩）；放行走 runAllowed（内部可能虚调 fill(TextureSetup)） =====

    @Override public void fill(int x1, int y1, int x2, int y2, int color) {
        if (!inHotbarBand(y1)) return;
        runAllowed(() -> super.fill(x1, y1, x2, y2, color));
    }
    @Override public void fill(RenderPipeline pipeline, int x1, int y1, int x2, int y2, int color) {
        if (!inHotbarBand(y1)) return;
        runAllowed(() -> super.fill(pipeline, x1, y1, x2, y2, color));
    }
    @Override public void fill(RenderPipeline pipeline, TextureSetup setup, int x1, int y1, int x2, int y2) {
        // 内部链终点之一：仅在放行窗口内转发（外部直调=其他界面/模组→丢弃）
        if (!insideAllowedCall) return;
        super.fill(pipeline, setup, x1, y1, x2, y2);
    }

    // ===== 精灵 blit：入口按白名单，内部链（TAS 版/图集 blit）按放行窗口 =====

    @Override public void blitSprite(RenderPipeline pipeline, Identifier id, int x, int y, int w, int h) {
        if (!isHotbarFamilySprite(id)) return;
        runAllowed(() -> super.blitSprite(pipeline, id, x, y, w, h));
    }
    @Override public void blitSprite(RenderPipeline pipeline, Identifier id, int x, int y, int w, int h, float alpha) {
        if (!isHotbarFamilySprite(id)) return;
        runAllowed(() -> super.blitSprite(pipeline, id, x, y, w, h, alpha));
    }
    @Override public void blitSprite(RenderPipeline pipeline, Identifier id, int x, int y, int w, int h, int u) {
        if (!isHotbarFamilySprite(id)) return;
        runAllowed(() -> super.blitSprite(pipeline, id, x, y, w, h, u));
    }
    @Override public void blitSprite(RenderPipeline pipeline, Identifier id, int x, int y, int w, int h,
                                     int u1, int v1, int u2, int v2) {
        if (!isHotbarFamilySprite(id)) return;
        runAllowed(() -> super.blitSprite(pipeline, id, x, y, w, h, u1, v1, u2, v2));
    }
    @Override public void blitSprite(RenderPipeline pipeline, Identifier id, int x, int y, int w, int h,
                                     int u1, int v1, int u2, int v2, int a) {
        if (!isHotbarFamilySprite(id)) return;
        runAllowed(() -> super.blitSprite(pipeline, id, x, y, w, h, u1, v1, u2, v2, a));
    }
    // TAS 版=Identifier 版的内部链终点：仅放行窗口内转发；外部直调（模组）丢弃
    @Override public void blitSprite(RenderPipeline pipeline, TextureAtlasSprite sprite, int x, int y, int w, int h) {
        if (!insideAllowedCall) return;
        super.blitSprite(pipeline, sprite, x, y, w, h);
    }
    @Override public void blitSprite(RenderPipeline pipeline, TextureAtlasSprite sprite, int x, int y, int w, int h, int u) {
        if (!insideAllowedCall) return;
        super.blitSprite(pipeline, sprite, x, y, w, h, u);
    }

    // blit(RP,Identifier,...) 的 Identifier 语义=图集位置（如 textures/atlas/gui），不能按 hud/ 判 →
    // 仅放行窗口内转发（vanilla 快捷栏家族全部经 blitSprite 内部链走到这里；外部直调=模组→丢弃）
    @Override public void blit(RenderPipeline pipeline, Identifier atlas, int x, int y,
                               float u, float v, int w, int h, int uW, int uH) {
        if (!insideAllowedCall) return;
        super.blit(pipeline, atlas, x, y, u, v, w, h, uW, uH);
    }
    @Override public void blit(RenderPipeline pipeline, Identifier atlas, int x, int y,
                               float u, float v, int w, int h, int uW, int uH, int s) {
        if (!insideAllowedCall) return;
        super.blit(pipeline, atlas, x, y, u, v, w, h, uW, uH, s);
    }
    @Override public void blit(RenderPipeline pipeline, Identifier atlas, int x, int y,
                               float u, float v, int w, int h, int uW, int uH, int s, int t) {
        if (!insideAllowedCall) return;
        super.blit(pipeline, atlas, x, y, u, v, w, h, uW, uH, s, t);
    }
    @Override public void blit(RenderPipeline pipeline, Identifier atlas, int x, int y,
                               float u, float v, int w, int h, int uW, int uH, int s, int t, int a) {
        if (!insideAllowedCall) return;
        super.blit(pipeline, atlas, x, y, u, v, w, h, uW, uH, s, t, a);
    }
    @Override public void blit(Identifier atlas, int x, int y, int w, int h,
                               float u, float v, float uW, float uH) {
        if (!insideAllowedCall) return;
        super.blit(atlas, x, y, w, h, u, v, uW, uH);
    }
    // 离屏纹理 blit：快捷栏家族不用；外部直调（模组）丢弃
    @Override public void blit(GpuTextureView view, GpuSampler sampler, int x, int y, int w, int h,
                               float u, float v, float uW, float uH) { }

    // ===== 文字：text(String) 入口白名单（数量数字）；内部链 text(FCS) 按放行窗口；外部 FCS/Component（死亡文字/聊天/物品名/等级数字）丢弃 =====

    @Override public void text(Font font, String text, int x, int y, int color) {
        if (!(inHotbarBand(y) && isNumeric(text))) return;
        runAllowed(() -> super.text(font, text, x, y, color));
    }
    @Override public void text(Font font, String text, int x, int y, int color, boolean shadow) {
        if (!(inHotbarBand(y) && isNumeric(text))) return;
        runAllowed(() -> super.text(font, text, x, y, color, shadow));
    }
    @Override public void text(Font font, FormattedCharSequence text, int x, int y, int color) {
        // 外部直调（聊天/物品名/死亡地点文字/等级数字）丢弃；内部链（数量数字经 text(String) 转入）放行
        if (!insideAllowedCall) return;
        super.text(font, text, x, y, color);
    }
    @Override public void text(Font font, FormattedCharSequence text, int x, int y, int color, boolean shadow) {
        if (!insideAllowedCall) return;
        super.text(font, text, x, y, color, shadow);
    }
    @Override public void text(Font font, Component text, int x, int y, int color) {
        if (!insideAllowedCall) return;
        super.text(font, text, x, y, color);
    }
    @Override public void text(Font font, Component text, int x, int y, int color, boolean shadow) {
        if (!insideAllowedCall) return;
        super.text(font, text, x, y, color, shadow);
    }
    @Override public void textWithWordWrap(Font font, FormattedText text, int x, int y, int w, int color) { }
    @Override public void textWithWordWrap(Font font, FormattedText text, int x, int y, int w, int color, boolean shadow) { }
    @Override public void textWithBackdrop(Font font, Component text, int x, int y, int w, int color) { }
    @Override public void textHighlight(int x1, int y1, int x2, int y2, boolean hasBackground) { }

    /** 纯数字校验（数量数字；空串放行——数量为 1 时 vanilla 不画）。 */
    private static boolean isNumeric(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    // ===== 形状/线：快捷栏家族不用，全丢 =====

    @Override public void fillGradient(int x1, int y1, int x2, int y2, int from, int to) { }
    @Override public void outline(int x1, int y1, int x2, int y2, int color) { }
    @Override public void horizontalLine(int x1, int x2, int y, int color) { }
    @Override public void verticalLine(int x, int y1, int y2, int color) { }

    // ===== 画中画/复杂内容：HUD 家族不用（与 HudLayerRenderer 空 PIP 列表自洽），全丢 =====

    @Override public void map(MapRenderState state) { }
    @Override public void entity(EntityRenderState state, float tickDelta, Vector3fc pos,
                                  Quaternionfc rotation, Quaternionfc rotationY, int x, int y, int w, int h) { }
    @Override public void skin(Model.Simple model, Identifier texture,
                                float x, float y, float scale, float uv, int u, int v, int w, int h) { }
    @Override public void book(BookModel model, Identifier texture, float x, float y, float z,
                              int u, int v, int w, int h) { }
    @Override public void bannerPattern(BannerFlagModel model, DyeColor base,
                                        BannerPatternLayers layers, int x, int y, int w, int h) { }
    @Override public void profilerChart(List<ResultField> results, int x, int y, int w, int h) { }

    // ===== 提示框/输入法覆盖/延迟元素：与小窗口无关，全丢 =====

    @Override public void setTooltipForNextFrame(Component text, int x, int y) { }
    @Override public void setTooltipForNextFrame(List<FormattedCharSequence> text, int x, int y) { }
    @Override public void setTooltipForNextFrame(Font font, ItemStack stack, int x, int y) { }
    @Override public void setTooltipForNextFrame(Font font, List<Component> text,
                                                 Optional<TooltipComponent> itemComponent, int x, int y) { }
    @Override public void setTooltipForNextFrame(Font font, List<Component> text,
                                                 Optional<TooltipComponent> itemComponent, int x, int y, Identifier background) { }
    @Override public void setTooltipForNextFrame(Font font, List<FormattedCharSequence> text,
                                                 Optional<TooltipComponent> itemComponent,
                                                 ClientTooltipPositioner positioner, int x, int y,
                                                 boolean includePadding, Identifier background) { }
    @Override public void setTooltipForNextFrame(Font font, Component text, int x, int y) { }
    @Override public void setTooltipForNextFrame(Font font, Component text, int x, int y, Identifier background) { }
    @Override public void setTooltipForNextFrame(Font font, List<? extends FormattedCharSequence> text, int x, int y) { }
    @Override public void setTooltipForNextFrame(Font font, List<? extends FormattedCharSequence> text,
                                                 int x, int y, Identifier background) { }
    @Override public void setTooltipForNextFrame(Font font, List<FormattedCharSequence> text,
                                                 ClientTooltipPositioner positioner, int x, int y, boolean includePadding) { }
    @Override public void setComponentTooltipForNextFrame(Font font, List<Component> text, int x, int y) { }
    @Override public void setComponentTooltipForNextFrame(Font font, List<Component> text,
                                                         int x, int y, Identifier background) { }
    @Override public void tooltip(Font font, List<ClientTooltipComponent> components, int x, int y,
                                  ClientTooltipPositioner positioner, Identifier background) { }
    @Override public void setPreeditOverlay(Renderable overlay) { }
    @Override public void extractDeferredElements(int mouseX, int mouseY, float partialTick) { }

    // ===== 部件文字渲染器（ActiveTextCollector）：返回黑洞，一律丢弃 =====

    private final net.minecraft.client.gui.ActiveTextCollector blackholeCollector =
            new net.minecraft.client.gui.ActiveTextCollector() {
                private net.minecraft.client.gui.ActiveTextCollector.Parameters params =
                        new net.minecraft.client.gui.ActiveTextCollector.Parameters(new org.joml.Matrix3x2f());
                @Override public net.minecraft.client.gui.ActiveTextCollector.Parameters defaultParameters() {
                    return params;
                }
                @Override public void defaultParameters(net.minecraft.client.gui.ActiveTextCollector.Parameters p) {
                    this.params = p;
                }
                @Override public void accept(net.minecraft.client.gui.TextAlignment alignment, int x, int y,
                                            net.minecraft.client.gui.ActiveTextCollector.Parameters p,
                                            net.minecraft.util.FormattedCharSequence text) {
                }
                @Override public void acceptScrolling(net.minecraft.network.chat.Component text,
                                                       int x, int y, int w, int h, int color,
                                                       net.minecraft.client.gui.ActiveTextCollector.Parameters p) {
                }
            };

    @Override public net.minecraft.client.gui.ActiveTextCollector textRendererForWidget(
            AbstractWidget widget, GuiGraphicsExtractor.HoveredTextEffects effects) {
        return blackholeCollector;
    }
    @Override public net.minecraft.client.gui.ActiveTextCollector textRenderer() {
        return blackholeCollector;
    }
    @Override public net.minecraft.client.gui.ActiveTextCollector textRenderer(
            GuiGraphicsExtractor.HoveredTextEffects effects) {
        return blackholeCollector;
    }
    @Override public net.minecraft.client.gui.ActiveTextCollector textRenderer(
            GuiGraphicsExtractor.HoveredTextEffects effects, Consumer<net.minecraft.network.chat.Style> hoveredStyleHandler) {
        return blackholeCollector;
    }
}
