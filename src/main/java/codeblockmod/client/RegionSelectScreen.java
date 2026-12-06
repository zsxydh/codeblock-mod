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
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * V3.35/V3.40：交互式框选界面（微信截图式）。
 * 由编辑器「框选区域」按钮发起（LocalServer /regionSelect/start）：
 * IDLE（十字暗化）→ 拖框 DRAWING → 松手 ADJUST（8 控制点+可整框拖动+底部工具栏）。
 * 工具栏：确认/取消/旋转90°(循环)/左右镜像/上下镜像/扭曲（8 控制点变形 WARP 模式）/自由圈选（V3.40 LASSO 画笔模式）。
 * V3.40 扭曲升级 4 角→8 点（LT T RT R RB B LB L 顺时针，四角+四边中点），更精细化变形。
 * V3.40 自由圈选：鼠标当画笔勾画闭合区域，圈内截屏圈外透明（渲染端 ear-clipping 三角化）。
 * ESC=取消。isPauseScreen=false——世界继续渲染（截图内容实时可复现）。
 * 结果（屏幕像素坐标）写入 RegionSelectSession，编辑器轮询取走回填积木。
 */
public class RegionSelectScreen extends Screen {

    private enum Phase { IDLE, DRAWING, ADJUST, WARP, LASSO, LASSO_ADJUST }

    private Phase phase = Phase.IDLE;

    // 选框（GUI 坐标，左上原点）
    private int selX, selY, selW, selH;
    // 拖框起点
    private int dragAnchorX, dragAnchorY;
    // 调整基准（拖动开始时的选框快照）
    private int baseX, baseY, baseW, baseH;
    // 拖动目标：0=移动整框 1..8=控制点（NW N NE E SE S SW W）
    private int dragTarget = -1;
    // V3.40 扭曲 8 点（GUI 坐标，int[16]=x,y 交替，顺时针 LT T RT R RB B LB L），null=未扭曲
    private int[] warpPts;
    // 扭曲拖动的点下标（0-7）
    private int warpDragIdx = -1;
    // V3.40 套索点（GUI 坐标，x,y 交替，lsN 点），null=未画
    private int[] lassoPts;
    private int lsN = 0;
    private boolean lassoDrawing = false;
    // 画笔采样缓存（GUI 坐标）
    private final List<Integer> lassoLive = new ArrayList<>();
    // 效果（回填「区域效果」）
    private int rotIdx = 0;
    private int mirrorIdx = 0;

    // 工具栏（GUI 坐标；init() 后计算）。两套按钮：常规框选态 / 套索态
    private int barY;
    // 工具栏按钮改为 i18n key（V3.41b 多语言：绘制时 I18n.get，点击按 key 匹配——文案随 MC 语言切换不断逻辑）
    private static final String[] TOOLS_NORM = { "rs.tool.ok", "rs.tool.cancel", "rs.tool.rot", "rs.tool.mirror_h", "rs.tool.mirror_v", "rs.tool.warp", "rs.tool.lasso" };
    private static final String[] TOOLS_LASSO = { "rs.tool.ok", "rs.tool.cancel", "rs.tool.redo" };
    private int toolW = 66, toolH = 20, toolGap = 4;

    private static final int COL_OVERLAY = 0x88000000;   // 屏外暗化
    private static final int COL_BORDER  = 0xFF00E5FF;   // 选框青色描边
    private static final int COL_POINT   = 0xFFFFE040;   // 控制点
    private static final int COL_LASSO   = 0xFF7CFFB2;   // 套索绿
    private static final int COL_TEXT    = 0xFFFFFFFF;

    public RegionSelectScreen() {
        super(Component.translatable("codeblockmod.screen.regionselect"));
    }

    @Override
    public boolean isPauseScreen() {
        return false; // 世界继续跑（区域内容实时变化，所见即所得）
    }

    @Override
    protected void init() {
        super.init();
        this.toolW = Math.max(toolW, (this.width - 16 - 6 * toolGap) / 7);
        this.barY = this.height - toolH - 6;
        layoutBar();
    }

    private int barStartX = 0;
    private String[] tools = TOOLS_NORM;

    /** 按当前工具数组布置工具栏起始 x。 */
    private void layoutBar() {
        this.tools = (phase == Phase.LASSO || phase == Phase.LASSO_ADJUST) ? TOOLS_LASSO : TOOLS_NORM;
        int barW = tools.length * toolW + (tools.length - 1) * toolGap;
        this.barStartX = (this.width - barW) / 2;
        if (barStartX < 4) barStartX = 4;
    }

    /** 工具栏第 i 个按钮的 x。 */
    private int toolX(int i) {
        layoutBar();
        return barStartX + i * (toolW + toolGap);
    }

    // ===== 渲染（26.2 录制制：extractRenderState） =====

    @Override
    public void extractRenderState(GuiGraphicsExtractor gfx, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(gfx, mouseX, mouseY, partialTick);
        switch (phase) {
            case IDLE -> {
                gfx.fill(0, 0, this.width, this.height, COL_OVERLAY);
                cross(gfx, mouseX, mouseY);
                gfx.centeredText(this.font, net.minecraft.client.resources.language.I18n.get("codeblockmod.rs.hint_idle"), this.width / 2, 8, COL_TEXT);
            }
            case DRAWING -> {
                dimOutside(gfx);
                drawSelectionBox(gfx);
                gfx.centeredText(this.font, selW + " x " + selH,
                        Math.min(Math.max(selX + selW / 2, 30), this.width - 30),
                        Math.max(selY - 12, 2), COL_TEXT);
            }
            case ADJUST -> {
                dimOutside(gfx);
                drawSelectionBox(gfx);
                drawHandlePoints(gfx);
                drawToolbar(gfx);
            }
            case WARP -> {
                dimOutside(gfx);
                drawWarpEdge(gfx);
                drawToolbar(gfx);
                gfx.centeredText(this.font, net.minecraft.client.resources.language.I18n.get("codeblockmod.rs.hint_warp"), this.width / 2, 8, COL_TEXT);
            }
            case LASSO -> {
                gfx.fill(0, 0, this.width, this.height, COL_OVERLAY);
                drawLassoLive(gfx, mouseX, mouseY);
                gfx.centeredText(this.font, net.minecraft.client.resources.language.I18n.get("codeblockmod.rs.hint_lasso"), this.width / 2, 8, COL_TEXT);
            }
            case LASSO_ADJUST -> {
                gfx.fill(0, 0, this.width, this.height, COL_OVERLAY);
                drawLassoShape(gfx);
                drawToolbar(gfx);
                gfx.centeredText(this.font, net.minecraft.client.resources.language.I18n.get("codeblockmod.rs.hint_lasso2"), this.width / 2, 8, COL_TEXT);
            }
        }
    }

    /** IDLE 十字准星。 */
    private void cross(GuiGraphicsExtractor gfx, int x, int y) {
        gfx.fill(0, y - 1, this.width, y + 1, 0x88FFFFFF);
        gfx.fill(x - 1, 0, x + 1, this.height, 0x88FFFFFF);
    }

    /** 选框：青色描边+尺寸提示。 */
    private void drawSelectionBox(GuiGraphicsExtractor gfx) {
        int x2 = selX + selW, y2 = selY + selH;
        gfx.fill(selX - 1, selY - 1, x2 + 1, selY + 1, COL_BORDER);
        gfx.fill(selX - 1, y2 - 1, x2 + 1, y2 + 1, COL_BORDER);
        gfx.fill(selX - 1, selY - 1, selX + 1, y2 + 1, COL_BORDER);
        gfx.fill(x2 - 1, selY - 1, x2 + 1, y2 + 1, COL_BORDER);
        gfx.centeredText(this.font, selX + "," + selY + "  " + selW + "x" + selH,
                Math.min(Math.max(selX + selW / 2, 40), this.width - 40),
                Math.max(selY - 12, 2), COL_TEXT);
    }

    /** 屏外四块暗化（微信式聚焦）。扭曲/套索态由调用方全屏暗化。 */
    private void dimOutside(GuiGraphicsExtractor gfx) {
        int x2 = selX + selW, y2 = selY + selH;
        gfx.fill(0, 0, this.width, selY, COL_OVERLAY);
        gfx.fill(0, y2, this.width, this.height, COL_OVERLAY);
        gfx.fill(0, selY, selX, y2, COL_OVERLAY);
        gfx.fill(x2, selY, this.width, y2, COL_OVERLAY);
    }

    /** 8 控制点（4 角+4 边中点）+ 实心方块绘制。 */
    private void drawHandlePoints(GuiGraphicsExtractor gfx) {
        int[][] pts = handlePoints();
        for (int[] p : pts) {
            gfx.fill(p[0] - 3, p[1] - 3, p[0] + 3, p[1] + 3, COL_POINT);
        }
    }

    /** 8 控制点坐标 [N][2]：NW N NE E SE S SW W。 */
    private int[][] handlePoints() {
        int x2 = selX + selW, y2 = selY + selH;
        return new int[][]{
                {selX, selY}, {selX + selW / 2, selY}, {x2, selY},
                {x2, selY + selH / 2},
                {x2, y2}, {selX + selW / 2, y2}, {selX, y2},
                {selX, selY + selH / 2}
        };
    }

    /** V3.40 扭曲 8 点：闭合折线（平滑预览用折线近似）+8 控制块。 */
    private void drawWarpEdge(GuiGraphicsExtractor gfx) {
        int[] a = warpPts;
        if (a == null) return;
        int n = 8;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            line(gfx, a[i * 2], a[i * 2 + 1], a[j * 2], a[j * 2 + 1], COL_BORDER);
        }
        for (int i = 0; i < n; i++) {
            gfx.fill(a[i * 2] - 4, a[i * 2 + 1] - 4, a[i * 2] + 4, a[i * 2 + 1] + 4, COL_POINT);
        }
    }

    /** 套索正在画：已采样折线+到当前光标的虚连线（预览闭合方向）。 */
    private void drawLassoLive(GuiGraphicsExtractor gfx, int mx, int my) {
        if (lassoLive.size() >= 2) {
            for (int i = 0; i + 3 < lassoLive.size(); i += 2) {
                line(gfx, lassoLive.get(i), lassoLive.get(i + 1), lassoLive.get(i + 2), lassoLive.get(i + 3), COL_LASSO);
            }
        }
        if (!lassoLive.isEmpty()) {
            int first = lassoLive.get(0), fy = lassoLive.get(1);
            line(gfx, mx, my, lassoLive.get(lassoLive.size() - 2), lassoLive.get(lassoLive.size() - 1), COL_LASSO);
            // 起点标记（闭合锚）
            gfx.fill(first - 3, fy - 3, first + 3, fy + 3, 0xFFFF7043);
        }
    }

    /** LASSO_ADJUST：闭合多边形边线+顶点块。 */
    private void drawLassoShape(GuiGraphicsExtractor gfx) {
        if (lassoPts == null || lsN < 3) return;
        for (int i = 0; i < lsN; i++) {
            int j = (i + 1) % lsN;
            line(gfx, lassoPts[i * 2], lassoPts[i * 2 + 1], lassoPts[j * 2], lassoPts[j * 2 + 1], COL_LASSO);
        }
        for (int i = 0; i < lsN; i++) {
            gfx.fill(lassoPts[i * 2] - 3, lassoPts[i * 2 + 1] - 3, lassoPts[i * 2] + 3, lassoPts[i * 2 + 1] + 3, COL_POINT);
        }
    }

    /** 任意线段（像素步进取整，工具级精度足够）。 */
    private void line(GuiGraphicsExtractor gfx, int x1, int y1, int x2, int y2, int color) {
        int dx = Math.abs(x2 - x1), dy = Math.abs(y2 - y1);
        int steps = Math.max(Math.max(dx, dy), 1);
        for (int i = 0; i <= steps; i++) {
            int px = x1 + (x2 - x1) * i / steps;
            int py = y1 + (y2 - y1) * i / steps;
            gfx.fill(px, py, px + 1, py + 1, color);
        }
    }

    /** 底部工具栏（按 phase 选按钮集）。 */
    private void drawToolbar(GuiGraphicsExtractor gfx) {
        layoutBar();
        for (int i = 0; i < tools.length; i++) {
            int x = barStartX + i * (toolW + toolGap);
            boolean active = ("rs.tool.rot".equals(tools[i]) && rotIdx > 0)
                    || ("rs.tool.mirror_h".equals(tools[i]) && mirrorIdx == 1)
                    || ("rs.tool.mirror_v".equals(tools[i]) && mirrorIdx == 2)
                    || ("rs.tool.warp".equals(tools[i]) && phase == Phase.WARP);
            gfx.fill(x, barY, x + toolW, barY + toolH, active ? 0xFF00838F : 0xEE202020);
            gfx.fill(x, barY, x + toolW, barY + 1, COL_BORDER);
            String label;
            if ("rs.tool.rot".equals(tools[i])) {
                label = net.minecraft.client.resources.language.I18n.get("codeblockmod.rs.tool.rot_deg", rotIdx * 90);
            } else {
                label = net.minecraft.client.resources.language.I18n.get("codeblockmod." + tools[i]);
            }
            gfx.centeredText(this.font, label, x + toolW / 2, barY + (toolH - 8) / 2, COL_TEXT);
        }
    }

    // ===== 鼠标/键盘事件 =====

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        double mx = event.x(), my = event.y();
        int imx = (int) mx, imy = (int) my;
        if (event.button() != 0) return true; // 只处理左键
        switch (phase) {
            case IDLE -> {
                dragAnchorX = imx;
                dragAnchorY = imy;
                selX = imx;
                selY = imy;
                selW = 0;
                selH = 0;
                phase = Phase.DRAWING;
            }
            case LASSO -> {
                // 起笔（工具栏区不落笔——进入 LASSO 时点过按钮的那次 click 不会到这，此处直接起笔）
                if (imy >= barY && imy <= barY + toolH) return true;
                lassoLive.clear();
                lassoLive.add(imx);
                lassoLive.add(imy);
                lassoDrawing = true;
            }
            case ADJUST, WARP, LASSO_ADJUST -> {
                // 工具栏优先
                if (imy >= barY && imy <= barY + toolH) {
                    layoutBar();
                    for (int i = 0; i < tools.length; i++) {
                        int x = barStartX + i * (toolW + toolGap);
                        if (imx >= x && imx <= x + toolW) {
                            onToolClick(tools[i]);
                            return true;
                        }
                    }
                }
                if (phase == Phase.WARP) {
                    int idx = nearestWarpPoint(imx, imy);
                    if (idx >= 0) {
                        warpDragIdx = idx;
                        return true;
                    }
                } else if (phase == Phase.ADJUST) {
                    int hit = hitHandle(imx, imy);
                    if (hit >= 0) {
                        dragTarget = hit;
                        baseX = selX; baseY = selY; baseW = selW; baseH = selH;
                        dragAnchorX = imx;
                        dragAnchorY = imy;
                        return true;
                    }
                    if (imx >= selX && imx <= selX + selW && imy >= selY && imy <= selY + selH) {
                        dragTarget = 0; // 移动整框
                        baseX = selX; baseY = selY; baseW = selW; baseH = selH;
                        dragAnchorX = imx;
                        dragAnchorY = imy;
                        return true;
                    }
                }
                // LASSO_ADJUST 点多边形外/内：无操作（只有工具栏）
            }
        }
        return true; // 本界面内吞掉一切点击（不透传游戏）
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        int imx = (int) event.x(), imy = (int) event.y();
        switch (phase) {
            case DRAWING -> {
                selX = Math.min(dragAnchorX, imx);
                selY = Math.min(dragAnchorY, imy);
                selW = Math.abs(imx - dragAnchorX);
                selH = Math.abs(imy - dragAnchorY);
            }
            case ADJUST -> dragResize(imx, imy);
            case WARP -> {
                if (warpDragIdx >= 0 && warpPts != null) {
                    int i = warpDragIdx * 2;
                    warpPts[i] = clamp(imx, 0, this.width);
                    warpPts[i + 1] = clamp(imy, 0, this.height);
                }
            }
            case LASSO -> {
                if (lassoDrawing && !lassoLive.isEmpty()) {
                    int lx = lassoLive.get(lassoLive.size() - 2);
                    int ly = lassoLive.get(lassoLive.size() - 1);
                    if (Math.abs(imx - lx) + Math.abs(imy - ly) >= 3) {
                        lassoLive.add(clamp(imx, 0, this.width));
                        lassoLive.add(clamp(imy, 0, this.height));
                    }
                }
            }
        }
        return true;
    }

    /** ADJUST 拖动：dragTarget 0=移动 1..8=NW N NE E SE S SW W。 */
    private void dragResize(int mx, int my) {
        if (dragTarget < 0) return;
        if (dragTarget == 0) { // 移动整框
            int nx = baseX + (mx - dragAnchorX);
            int ny = baseY + (my - dragAnchorY);
            selX = clamp(nx, 0, this.width - selW);
            selY = clamp(ny, 0, this.height - selH);
            if (warpPts != null) { // 扭曲 8 点跟随整框平移
                int dx = selX - baseX, dy = selY - baseY;
                for (int i = 0; i < 8; i++) {
                    warpPts[i * 2] += dx;
                    warpPts[i * 2 + 1] += dy;
                }
            }
            return;
        }
        int right = baseX + baseW, bottom = baseY + baseH;
        boolean L = dragTarget == 1 || dragTarget == 7 || dragTarget == 8;
        boolean R = dragTarget == 3 || dragTarget == 4 || dragTarget == 5;
        boolean T = dragTarget == 1 || dragTarget == 2 || dragTarget == 3;
        boolean B = dragTarget == 5 || dragTarget == 6 || dragTarget == 7;
        int nx1 = baseX, ny1 = baseY, nx2 = right, ny2 = bottom;
        if (L) nx1 = clamp(mx, 0, nx2 - 4);
        if (R) nx2 = clamp(mx, nx1 + 4, this.width);
        if (T) ny1 = clamp(my, 0, ny2 - 4);
        if (B) ny2 = clamp(my, ny1 + 4, this.height);
        selX = nx1;
        selY = ny1;
        selW = nx2 - nx1;
        selH = ny2 - ny1;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        switch (phase) {
            case DRAWING -> {
                if (selW >= 4 && selH >= 4) {
                    phase = Phase.ADJUST;
                } else {
                    phase = Phase.IDLE; // 太小忽略
                }
            }
            case LASSO -> {
                if (lassoDrawing) {
                    lassoDrawing = false;
                    finishLassoStroke();
                }
            }
            default -> {
                dragTarget = -1;
                warpDragIdx = -1;
            }
        }
        return true;
    }

    /** 一笔画完：≥3 点转 LASSO_ADJUST，否则留在 LASSO 重画。 */
    private void finishLassoStroke() {
        int n = lassoLive.size() / 2;
        if (n >= 3) {
            lassoPts = new int[n * 2];
            for (int i = 0; i < n * 2; i++) {
                lassoPts[i] = lassoLive.get(i);
            }
            lsN = n;
            phase = Phase.LASSO_ADJUST;
            layoutBar();
        }
        // 点太少：留在 LASSO，提示继续画（lassoLive 已清或保留？重新起笔时 mouseClicked 会 clear）
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        // ESC 由父类路由到 onClose；其余键吞掉
        if (event.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
            return super.keyPressed(event);
        }
        return true;
    }

    @Override
    public void onClose() {
        RegionSelectSession.cancel();
        super.onClose();
    }

    // ===== 工具行为 =====

    private void onToolClick(String key) {
        if ("rs.tool.ok".equals(key)) {
            confirm();
        } else if ("rs.tool.cancel".equals(key)) {
            onClose();
        } else if ("rs.tool.redo".equals(key)) {
            startLasso();
        } else if ("rs.tool.rot".equals(key)) {
            rotIdx = (rotIdx + 1) % 4;  // 旋转 0/90/180/270
        } else if ("rs.tool.mirror_h".equals(key)) {
            mirrorIdx = (mirrorIdx == 1) ? 0 : 1;
        } else if ("rs.tool.mirror_v".equals(key)) {
            mirrorIdx = (mirrorIdx == 2) ? 0 : 2;
        } else if ("rs.tool.warp".equals(key)) {
            if (phase == Phase.WARP) {
                phase = Phase.ADJUST;
            } else {
                ensureWarp8();
                phase = Phase.WARP;
            }
        } else if ("rs.tool.lasso".equals(key)) {
            startLasso();
        }
    }

    /** 进入套索模式（清扭曲互斥+清旧点）。 */
    private void startLasso() {
        warpPts = null;   // 套索与扭曲互斥
        lassoPts = null;
        lsN = 0;
        lassoLive.clear();
        phase = Phase.LASSO;
        layoutBar();
    }

    /** 扭曲 8 点初始化（四角+四边中=选框 3x3 边界点）。 */
    private void ensureWarp8() {
        if (warpPts != null) return;
        lassoPts = null; // 互斥
        lsN = 0;
        int x2 = selX + selW, y2 = selY + selH;
        int cx = selX + selW / 2, cy = selY + selH / 2;
        // 顺时针 LT T RT R RB B LB L
        warpPts = new int[]{
                selX, selY, cx, selY, x2, selY,
                x2, cy,
                x2, y2, cx, y2, selX, y2,
                selX, cy
        };
    }

    /** 确认：GUI 坐标 → 屏幕像素，写会话。 */
    private void confirm() {
        Minecraft mc = Minecraft.getInstance();
        double scale = (double) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getGuiScaledWidth());
        // 套索态：区域=套索包围盒；warp 态：区域=当前选框
        if (phase == Phase.LASSO_ADJUST && lassoPts != null && lsN >= 3) {
            int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;
            for (int i = 0; i < lsN; i++) {
                minX = Math.min(minX, lassoPts[i * 2]);
                maxX = Math.max(maxX, lassoPts[i * 2]);
                minY = Math.min(minY, lassoPts[i * 2 + 1]);
                maxY = Math.max(maxY, lassoPts[i * 2 + 1]);
            }
            selX = minX; selY = minY;
            selW = Math.max(1, maxX - minX); selH = Math.max(1, maxY - minY);
        }
        int px = (int) Math.round(selX * scale);
        int py = (int) Math.round(selY * scale);
        int pw = Math.max(1, (int) Math.round(selW * scale));
        int ph = Math.max(1, (int) Math.round(selH * scale));
        int[] pWarp = null;
        if (warpPts != null) {
            pWarp = new int[16];
            for (int i = 0; i < 16; i++) {
                pWarp[i] = (int) Math.round(warpPts[i] * scale);
            }
        }
        int[] pLasso = null;
        if (lassoPts != null && lsN >= 3) {
            pLasso = new int[lsN * 2];
            for (int i = 0; i < lsN * 2; i++) {
                pLasso[i] = (int) Math.round(lassoPts[i] * scale);
            }
        }
        RegionSelectSession.finish(px, py, pw, ph, rotIdx, mirrorIdx, pWarp, pLasso);
        mc.setScreenAndShow(null);
    }

    // ===== 命中检测 =====

    /** 8 控制点命中（半径 5），返回下标或 -1。 */
    private int hitHandle(int mx, int my) {
        int[][] pts = handlePoints();
        for (int i = 0; i < pts.length; i++) {
            if (Math.abs(mx - pts[i][0]) <= 5 && Math.abs(my - pts[i][1]) <= 5) return i;
        }
        return -1;
    }

    /** 扭曲 8 点最近点命中（切比雪夫距离半径 8）。 */
    private int nearestWarpPoint(int mx, int my) {
        if (warpPts == null) return -1;
        int best = -1;
        int bestD = 9;
        for (int i = 0; i < 8; i++) {
            int d = Math.max(Math.abs(mx - warpPts[i * 2]), Math.abs(my - warpPts[i * 2 + 1]));
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    private static int clamp(int v, int min, int max) {
        return v < min ? min : (v > max ? max : v);
    }
}
