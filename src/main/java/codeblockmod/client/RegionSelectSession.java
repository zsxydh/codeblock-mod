package codeblockmod.client;

/**
 * V3.35：交互式框选会话状态（浏览器 ↔ MC 通道）。
 * 流程：编辑器「框选区域」按钮 → LocalServer /regionSelect/start → MC 开 RegionSelectScreen
 * （窗口自动置前，微信式拖框）→ 编辑器轮询 /regionSelect/status 直到 done/canceled。
 * 数据流：RegionSelectScreen 写结果 → LocalServer 读走 JSON 化。仅主线程写，HTTP 线程 volatile 读。
 */
public final class RegionSelectSession {

    /** 会话状态。 */
    public enum State { IDLE, SELECTING, DONE, CANCELED }

    private static volatile State state = State.IDLE;

    /** 结果（屏幕像素坐标，左上原点；DONE 时有效）。 */
    public static volatile int x, y, w, h;
    /** 旋转 0-3（0°/90°/180°/270° 顺时针）。 */
    public static volatile int rot;
    /** 镜像 0=无 1=左右 2=上下。 */
    public static volatile int mirror;
    /** 扭曲 4 点（屏幕像素，顺时针 LT/RT/RB/LB；null=未扭曲）。 */
    public static volatile int[] warp;

    private RegionSelectSession() {}

    /** 开始新会话（LocalServer start 调，开 Screen 成功后标记）。 */
    public static void begin() {
        state = State.SELECTING;
        x = y = w = h = 0;
        rot = 0;
        mirror = 0;
        warp = null;
    }

    /** 完成并记录结果（RegionSelectScreen 打勾时调，主线程）。 */
    public static void finish(int px, int py, int pw, int ph, int pRot, int pMirror, int[] pWarp) {
        x = px; y = py; w = pw; h = ph;
        rot = pRot; mirror = pMirror;
        warp = pWarp;
        state = State.DONE;
    }

    /** 取消（ESC/取消按钮，主线程）。 */
    public static void cancel() {
        if (state == State.SELECTING) state = State.CANCELED;
    }

    /** 读取状态（HTTP 线程）。 */
    public static State get() {
        return state;
    }

    /** HTTP 读走结果后复位（下次会话重新开始）。 */
    public static void reset() {
        state = State.IDLE;
    }
}
