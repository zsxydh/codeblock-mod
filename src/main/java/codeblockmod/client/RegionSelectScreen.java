package codeblockmod.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * V3.35：交互式框选界面（微信截图式）。
 * 由编辑器「框选区域」按钮发起（LocalServer /regionSelect/start）：
 * IDLE（十字暗化）→ 拖框 DRAWING → 松手 ADJUST（8 控制点+可整框拖动+底部工具栏）；
 * 工具栏：确认/取消/旋转90°(循环)/左右镜像/上下镜像/扭曲（四角拖动变形 WARP 模式）。
 * ESC=取消。isPauseScreen=false——世界继续渲染（截图内容实时可复现）。
 * 结果（屏幕像素坐标）写入 RegionSelectSession，编辑器轮询取走回填积木。
 */
public class RegionSelectScreen extends Screen {

    private enum Phase { IDLE, DRAWING, ADJUST, WARP }

    private Phase phase = Phase.IDLE;

    // 选框（GUI 坐标，左上原点）
    private int selX, selY, selW, selH;
    // 拖框起点
    private int dragAnchorX, dragAnchorY;
    // 调整基准（拖动开始时的选框快照）
    private int baseX, baseY, baseW, baseH;
    // 拖动目标：0=移动整框 1..8=控制点（NW N NE E SE S SW W）9=开始新框
    private int dragTarget = -1;
    // 扭曲 4 点（GUI 坐标，顺时针 LT/RT/RB/LB），null=矩形未扭曲
    private int[] warpPts;
    // 扭曲拖动的点下标（0-3）
    private int warpDragIdx = -1;
    // 效果（回填「区域效果」）
    private int rotIdx = 0;
    private int mirrorIdx = 0;

    // 工具栏（GUI 坐标；init() 后计算）
    private int barY;
    private static final String[] TOOLS = { "确认", "取消", "旋转", "左右镜像", "上下镜像", "扭曲" };
    private int toolW = 66, toolH = 20, toolGap = 4;

    private static final int COL_OVERLAY = 0x88000000;   // 屏外暗化
    private static final int COL_BORDER  = 0xFF00E5FF;   // 选框青色描边
    private static final int COL_POINT   = 0xFFFFE040;   // 控制点
    private static final int COL_TEXT    = 0xFFFFFFFF;

    public RegionSelectScreen() {
        super(Component.literal("框选区域"));
    }

    @Override
    public boolean isPauseScreen() {
        return false; // 世界继续跑（区域内容实时变化，所见即所得）
    }

    @Override
    protected void init() {
        super.init();
        this.barY = this.height - toolH - 6;
        int barW = TOOLS.length * toolW + (TOOLS.length - 1) * toolGap;
        this.toolW = Math.max(toolW, (this.width - 16 - (TOOLS.length - 1) * toolGap) / TOOLS.length);
        this.barY = this.height - toolH - 6;
        this.barStartX = (this.width - (TOOLS.length * toolW + (TOOLS.length - 1) * toolGap)) / 2;
        if (barStartX < 4) barStartX = 4;
    }

    private int barStartX = 0;

    /** 工具栏第 i 个按钮的 x。 */
    private int toolX(int i) {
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
                gfx.centeredText(this.font, "拖动鼠标框选区域（ESC 取消）", this.width / 2, 8, COL_TEXT);
            }
            case DRAWING -> {
                dimOutside(gfx);
                drawSelectionBox(gfx, false);
                gfx.centeredText(this.font, selW + " x " + selH,
                        Math.min(Math.max(selX + selW / 2, 30), this.width - 30),
                        Math.max(selY - 12, 2), COL_TEXT);
            }
            case ADJUST -> {
                dimOutside(gfx);
                drawSelectionBox(gfx, false);
                drawHandlePoints(gfx);
                drawToolbar(gfx);
            }
            case WARP -> {
                dimOutside(gfx);
                drawWarpQuad(gfx);
                drawToolbar(gfx);
                gfx.centeredText(this.font, "扭曲模式：拖动四个角（点「扭曲」返回）", this.width / 2, 8, COL_TEXT);
            }
        }
    }

    /** IDLE 十字准星。 */
    private void cross(GuiGraphicsExtractor gfx, int x, int y) {
        gfx.fill(0, y - 1, this.width, y + 1, 0x88FFFFFF);
        gfx.fill(x - 1, 0, x + 1, this.height, 0x88FFFFFF);
    }

    /** 选框：外部暗化由调用方决定；此处只画亮区+青色描边。 */
    private void drawSelectionBox(GuiGraphicsExtractor gfx, boolean unused) {
        int x2 = selX + selW, y2 = selY + selH;
        gfx.fill(selX, selY, x2, y2, 0x00000000); // 告诉录制器选区透明（保持底下画面）——仅占位，实际靠不填充
        // 青色边框（4 条 fill）
        gfx.fill(selX - 1, selY - 1, x2 + 1, selY + 1, COL_BORDER);
        gfx.fill(selX - 1, y2 - 1, x2 + 1, y2 + 1, COL_BORDER);
        gfx.fill(selX - 1, selY - 1, selX + 1, y2 + 1, COL_BORDER);
        gfx.fill(x2 - 1, selY - 1, x2 + 1, y2 + 1, COL_BORDER);
        // 尺寸提示
        gfx.centeredText(this.font, selX + "," + selY + "  " + selW + "x" + selH,
                Math.min(Math.max(selX + selW / 2, 40), this.width - 40),
                Math.max(selY - 12, 2), COL_TEXT);
    }

    /** 屏外四块暗化（微信式聚焦）。 */
    private void dimOutside(GuiGraphicsExtractor gfx) {
        int x2 = selX + selW, y2 = selY + selH;
        if (warpPts == null) {
            gfx.fill(0, 0, this.width, selY, COL_OVERLAY);
            gfx.fill(0, y2, this.width, this.height, COL_OVERLAY);
            gfx.fill(0, selY, selX, y2, COL_OVERLAY);
            gfx.fill(x2, selY, this.width, y2, COL_OVERLAY);
        } else {
            gfx.fill(0, 0, this.width, this.height, COL_OVERLAY);
            // 四边形内部重新覆盖成"透明"不可行（fill 只能叠色）——扭曲模式全屏暗化，选区靠青线标识
        }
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

    /** 扭曲四边形：4 点连线+4 角点。 */
    private void drawWarpQuad(GuiGraphicsExtractor gfx) {
        int[] a = warpPts;
        int[][] q = {{a[0], a[1]}, {a[2], a[3]}, {a[4], a[5]}, {a[6], a[7]}, {a[0], a[1]}};
        for (int i = 0; i < 4; i++) {
            line(gfx, q[i][0], q[i][1], q[i + 1][0], q[i + 1][1], COL_BORDER);
        }
        for (int i = 0; i < 4; i++) {
            gfx.fill(q[i][0] - 4, q[i][1] - 4, q[i][0] + 4, q[i][1] + 4, COL_POINT);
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

    /** 底部工具栏。 */
    private void drawToolbar(GuiGraphicsExtractor gfx) {
        for (int i = 0; i < TOOLS.length; i++) {
            int x = toolX(i);
            // 高亮态：旋转/镜像当前值、扭曲模式激活
            boolean active = (i == 2 && rotIdx > 0)
                    || (i == 3 && mirrorIdx == 1) || (i == 4 && mirrorIdx == 2)
                    || (i == 5 && phase == Phase.WARP);
            gfx.fill(x, barY, x + toolW, barY + toolH, active ? 0xFF00838F : 0xEE202020);
            gfx.fill(x, barY, x + toolW, barY + 1, COL_BORDER);
            String label = TOOLS[i];
            if (i == 2) label = "旋转" + (rotIdx * 90) + "°";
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
            case ADJUST, WARP -> {
                // 工具栏优先
                if (imy >= barY && imy <= barY + toolH) {
                    for (int i = 0; i < TOOLS.length; i++) {
                        int x = toolX(i);
                        if (imx >= x && imx <= x + toolW) {
                            onToolClick(i);
                            return true;
                        }
                    }
                }
                if (phase == Phase.WARP) {
                    // 扭曲：找最近角点
                    int idx = nearestWarpPoint(imx, imy);
                    if (idx >= 0) {
                        warpDragIdx = idx;
                        return true;
                    }
                } else {
                    // 控制点 / 框内移动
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
            if (warpPts != null) { // 扭曲点跟随整框平移
                int dx = selX - baseX, dy = selY - baseY;
                for (int i = 0; i < 4; i++) {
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
            default -> {
                dragTarget = -1;
                warpDragIdx = -1;
            }
        }
        return true;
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

    private void onToolClick(int i) {
        switch (i) {
            case 0 -> confirm();          // 确认
            case 1 -> onClose();           // 取消
            case 2 -> rotIdx = (rotIdx + 1) % 4;  // 旋转 0/90/180/270
            case 3 -> mirrorIdx = (mirrorIdx == 1) ? 0 : 1;   // 左右
            case 4 -> mirrorIdx = (mirrorIdx == 2) ? 0 : 2;   // 上下
            case 5 -> {                   // 扭曲切换
                if (phase == Phase.WARP) {
                    phase = Phase.ADJUST;
                } else {
                    if (warpPts == null) {
                        int x2 = selX + selW, y2 = selY + selH;
                        warpPts = new int[]{selX, selY, x2, selY, x2, y2, selX, y2};
                    }
                    phase = Phase.WARP;
                }
            }
        }
    }

    /** 确认：GUI 坐标 → 屏幕像素，写会话。 */
    private void confirm() {
        Minecraft mc = Minecraft.getInstance();
        double scale = (double) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getGuiScaledWidth());
        int px = (int) Math.round(selX * scale);
        int py = (int) Math.round(selY * scale);
        int pw = Math.max(1, (int) Math.round(selW * scale));
        int ph = Math.max(1, (int) Math.round(selH * scale));
        int[] pWarp = null;
        if (warpPts != null) {
            pWarp = new int[8];
            for (int i = 0; i < 8; i++) {
                pWarp[i] = (int) Math.round(warpPts[i] * scale);
            }
        }
        RegionSelectSession.finish(px, py, pw, ph, rotIdx, mirrorIdx, pWarp);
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

    /** 扭曲 4 角最近点命中（半径 8）。 */
    private int nearestWarpPoint(int mx, int my) {
        int best = -1;
        int bestD = 9;
        for (int i = 0; i < 4; i++) {
            int d = Math.abs(mx - warpPts[i * 2]) + Math.abs(my - warpPts[i * 2 + 1]);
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
