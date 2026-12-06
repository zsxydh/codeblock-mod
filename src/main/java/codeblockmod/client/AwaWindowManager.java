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

import org.lwjgl.glfw.GLFW;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * AWA 模式（启动参数 --codeblock-AWA）单窗口完整帧镜像：
 * 主窗口黑屏只留输入，全部画面镜像进唯一的 GLFW 窗口。
 *
 * 显示源 displaySource="screen"：帧尾直接 glReadPixels 读主 framebuffer（PBO 异步），
 * 主画面上有啥就显示啥——3D 世界、准星、HUD、小地图、成就 toast、任意界面、
 * 标题界面资源包全景背景（直画在主 framebuffer 上，天然在帧里）。
 * 这消除了旧多层小窗（world/hud/inv/gui/f3 各抓各的）的渲染分层问题。
 *
 * 窗口默认尺寸/位置跟随主窗口（覆盖在主窗口之上，主窗口黑屏在底层只留输入）；
 * 可拖拽调整大小与位置——用户改过尺寸或位置后不再抢回几何（USER_RESIZED）。
 * 全部置顶、不可关闭、不抢焦点。
 */
public final class AwaWindowManager {

    private static final String ID_VIEW = "codeblock_awa_view";

    /** 抓帧间隔（帧）。screen 源 PBO 异步读回较便宜，2 帧≈30fps 镜像。 */
    private static final int INTERVAL = 2;
    /** 创建失败/刚销毁后的重试间隔，避免每 tick 狂建窗口。 */
    private static final long RETRY_BACKOFF_MS = 500L;

    /** 最近一次创建尝试时间。 */
    private static final Map<String, Long> LAST_ATTEMPT = new ConcurrentHashMap<>();
    /** 最近一次由我们应用的尺寸（检测用户拖拽用）。 */
    private static final Map<String, int[]> LAST_SIZE = new ConcurrentHashMap<>();
    /** 最近一次由我们应用的位置（检测用户拖动用）。 */
    private static final Map<String, int[]> LAST_POS = new ConcurrentHashMap<>();
    /** 用户已手动拖拽接管几何的窗口（不再强制定尺寸/位置）。 */
    private static final Set<String> USER_RESIZED = ConcurrentHashMap.newKeySet();

    private static boolean prankActive = false;
    private static int lastSw = -1, lastSh = -1;

    private AwaWindowManager() {}

    /** 彩蛋期间暂停自动窗口（彩蛋界面走主窗口，不镜像）。 */
    static void setPrankActive(boolean active) {
        prankActive = active;
    }

    public static void tick(Minecraft mc) {
        if (!AwaMode.isEnabled()) return;
        if (mc == null || mc.getWindow() == null) return;

        SecondWindowManager mgr = SecondWindowManager.getInstance();

        if (prankActive) {
            closeAll(mgr);
            return;
        }

        if (!SecondWindowManager.isGlAvailable()) {
            // Vulkan 后端没有 GL 上下文：小窗做不出来，恢复主窗口显示，别让玩家整屏黑
            RenderRedirect.setSuppressMainRender(false);
            closeAll(mgr);
            return;
        }

        // 资源加载完成前不建窗：标题界面全景图纹理/着色器还没就绪。
        // 注意 isGameLoadFinished 在资源加载完成时置 true（标题界面之前），
        // 标题界面本身已为 true，所以这里不阻塞标题背景的镜像。
        if (!mc.isGameLoadFinished()) {
            closeAll(mgr);
            return;
        }

        int sw = Math.max(480, mc.getWindow().getScreenWidth());
        int sh = Math.max(320, mc.getWindow().getScreenHeight());
        if (sw != lastSw || sh != lastSh) {
            // 主窗口尺寸变了（全屏切换/手动缩放）：旧几何作废，按新尺寸重建
            closeAll(mgr);
            lastSw = sw;
            lastSh = sh;
        }

        // 跟随主窗口位置（覆盖在主窗口之上；主窗口黑屏在底层只留输入）
        int[] mp = mainWindowPos(mc);
        int mx = (mp != null) ? mp[0] : 100;
        int my = (mp != null) ? mp[1] : 100;

        ensure(mgr, ID_VIEW, "screen", INTERVAL, mx, my, sw, sh);
    }

    /** 主窗口屏幕坐标（GLFW 查询；handle=0 返回 null）。 */
    private static int[] mainWindowPos(Minecraft mc) {
        long h = mc.getWindow().handle();
        if (h == 0L) return null;
        int[] px = new int[1], py = new int[1];
        GLFW.glfwGetWindowPos(h, px, py);
        return new int[]{px[0], py[0]};
    }

    /** 确保窗口存在且几何正确，并配置显示源为完整帧镜像。
     *  用户拖过尺寸或位置的窗不再抢回几何；主窗口尺寸变化重建后恢复自动。 */
    private static void ensure(SecondWindowManager mgr, String id, String src, int interval,
                               int x, int y, int w, int h) {
        int ww = Math.max(80, w);
        int hh = Math.max(24, h);
        if (mgr.hasWindow(id)) {
            if (USER_RESIZED.contains(id)) return;   // 用户接管了几何（顺带可拖动）
            // 尺寸：用户手动拖拽改了 → 接管
            int[] cur = mgr.getWindowSize(id);
            int[] last = LAST_SIZE.get(id);
            if (cur != null && last != null
                    && (Math.abs(cur[0] - last[0]) > 4 || Math.abs(cur[1] - last[1]) > 4)) {
                USER_RESIZED.add(id);
                return;
            }
            // 位置：用户手动拖动改了 → 接管
            // 注：ensureWindowGeometry 的 requestMove 由同 tick 的 tickAll 代做 glfwSetWindowPos，
            // 所以下一 tick actual==target；若 tickAll 被移除/改序，主窗口移动会误判接管（脆弱点）。
            int[] cpos = mgr.getWindowPos(id);
            int[] lpos = LAST_POS.get(id);
            if (cpos != null && lpos != null
                    && (Math.abs(cpos[0] - lpos[0]) > 4 || Math.abs(cpos[1] - lpos[1]) > 4)) {
                USER_RESIZED.add(id);
                return;
            }
            mgr.ensureWindowGeometry(id, x, y, ww, hh);
            LAST_SIZE.put(id, new int[]{ww, hh});
            LAST_POS.put(id, new int[]{x, y});
            return;
        }
        if (!spawnWindow(mgr, id, x, y, ww, hh)) return;
        LAST_SIZE.put(id, new int[]{ww, hh});
        LAST_POS.put(id, new int[]{x, y});
        mgr.setWindowSource(id, src, interval);
    }

    /** 登记创建窗口；成功返回 true（窗口可能尚未真正创建，配置字段照样生效）。 */
    private static boolean spawnWindow(SecondWindowManager mgr, String id, int x, int y, int w, int h) {
        long now = System.currentTimeMillis();
        Long last = LAST_ATTEMPT.get(id);
        if (last != null && now - last < RETRY_BACKOFF_MS) return false;
        LAST_ATTEMPT.put(id, now);
        // resizable=true：用户可拖拽调整大小
        String created = mgr.requestCreate(id, w, h, x, y, false, false, true, false);
        if (created.isEmpty()) return false;
        mgr.setAlwaysOnTop(created, true);
        mgr.setNoActivate(created, true);   // 点击小窗不抢焦点，主窗口继续吃输入
        mgr.setBackgroundColor(created, 0f, 0f, 0f, 1f);
        return true;
    }

    /** 关闭指定窗口（重建由 tickAll 销毁后自然发生），并清掉它的几何记忆。 */
    private static void close(SecondWindowManager mgr, String id) {
        if (mgr.hasWindow(id)) {
            mgr.closeWindow(id);
        }
        USER_RESIZED.remove(id);
        LAST_SIZE.remove(id);
        LAST_POS.remove(id);
    }

    /** 全部关闭（彩蛋/无 GL/主窗口尺寸变化时）。 */
    private static void closeAll(SecondWindowManager mgr) {
        close(mgr, ID_VIEW);
        lastSw = -1;
        lastSh = -1;
    }
}
