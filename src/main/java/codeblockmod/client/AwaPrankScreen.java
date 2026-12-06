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

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * AWA 彩蛋界面：红字警告 + 皮肤大图 + 快速闪烁 5 下，约 2.2 秒后自动关闭。
 * 文字严格按需求，不改动。
 */
public class AwaPrankScreen extends Screen {

    private static final Identifier SKIN =
            Identifier.fromNamespaceAndPath("codeblockmod", "textures/notuchme/notochme1.png");
    private static final int RED = 0xFFFF2B2B;
    private static final int WARN_RED = 0xFFFF5555;
    private static final int FOOTER = 0xFF777777;

    private static final String TITLE = "你不可以干扰我。";
    private static final String WARNING = "光敏性癫痫的话就别看了，闭上眼睛。";
    private static final String FOOTER_TEXT = "CodeBlock 模组彩蛋 · 即将自动关闭";

    public AwaPrankScreen() {
        super(Component.literal(TITLE));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gfx, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(gfx, mouseX, mouseY, partialTick);

        // 全屏纯黑打底（AWA 主窗口本来就是黑的，这里保证彩蛋期间也是黑底）
        gfx.fill(0, 0, width, height, 0xFF000000);

        // 皮肤大图：整数倍最近邻放大，避免糊；同时按高度夹紧，防止超宽窗口里溢出
        int wantW = Math.max(160, width * 38 / 100);
        int maxByHeight = (int) (height * 0.42f) / 47;
        int scale = Math.max(1, Math.min(12, Math.min(wantW / 69, maxByHeight)));
        int imgW = 69 * scale;
        int imgH = 47 * scale;
        int imgX = (width - imgW) / 2;
        int imgY = Math.max(12, height / 14);
        // 26.2 签名：blit(id, x0, y0, x1, y1, u0, u1, v0, v1)，int 为绝对右下角、float 为归一化 UV
        gfx.blit(SKIN, imgX, imgY, imgX + imgW, imgY + imgH, 0f, 1f, 0f, 1f);

        // 红色大字标题
        int titleY = imgY + imgH + Math.max(10, height / 24);
        float titleScale = Math.max(2.0f, Math.min(4.0f, width / 260.0f));
        gfx.pose().pushMatrix();
        gfx.pose().scale(titleScale, titleScale);
        gfx.centeredText(font, TITLE, (int) (width / 2 / titleScale), (int) (titleY / titleScale), RED);
        gfx.pose().popMatrix();

        // 底部红色光敏警告
        gfx.centeredText(font, WARNING, width / 2, height - 44, WARN_RED);
        // 灰色小字：说明是模组彩蛋，避免被误判
        gfx.centeredText(font, FOOTER_TEXT, width / 2, height - 20, FOOTER);

        // 前 800ms 白屏交替 10 段 = 闪 5 下（每下 80ms 亮 + 80ms 灭），画在最上层整屏闪
        long t = AwaPrank.elapsedMs();
        if (t >= 0 && t < 800 && (t / 80) % 2 == 0) {
            gfx.fill(0, 0, width, height, 0xC0FFFFFF);
        }
    }
}
