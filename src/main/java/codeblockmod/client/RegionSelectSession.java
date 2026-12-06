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
    /** V3.35 扭曲 4 点（V3.40 升级：屏幕像素，int[16]=x,y 交替，顺时针 LT T RT R RB B LB L；null=未扭曲）。 */
    public static volatile int[] warp;
    /** V3.40 套索点（屏幕像素，int[2n]=x,y 交替，n≥3；null=未套索）。 */
    public static volatile int[] lasso;

    private RegionSelectSession() {}

    /** 开始新会话（LocalServer start 调，开 Screen 成功后标记）。 */
    public static void begin() {
        state = State.SELECTING;
        x = y = w = h = 0;
        rot = 0;
        mirror = 0;
        warp = null;
        lasso = null;
    }

    /** 完成并记录结果（RegionSelectScreen 打勾时调，主线程）。
     *  pWarp=null=无扭曲；pLasso=null=无套索（两者互斥，Screen 侧保证）。 */
    public static void finish(int px, int py, int pw, int ph, int pRot, int pMirror, int[] pWarp, int[] pLasso) {
        x = px; y = py; w = pw; h = ph;
        rot = pRot; mirror = pMirror;
        warp = pWarp;
        lasso = pLasso;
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
