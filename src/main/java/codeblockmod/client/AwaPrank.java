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

/**
 * AWA 彩蛋流程控制：置前 → 全屏 → 临时解除主窗口黑屏 → 显示 AwaPrankScreen →
 * 约 2.2 秒后自动关闭、恢复黑屏并授予成就。
 */
public final class AwaPrank {

    private static final long DURATION_MS = 2200L;

    private static boolean active = false;
    private static long startMs = 0L;
    private static AwaPrankScreen screen = null;
    /** 彩蛋开始前主窗口是否已是全屏（结束后还原）。 */
    private static boolean wasFullscreen = false;

    private AwaPrank() {}

    /** 由本地 HTTP 线程投递到客户端主线程执行。 */
    public static void trigger() {
        if (!AwaMode.isEnabled() || active) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        try {
            ForegroundHelper.bringToFront(mc.getWindow().handle());
        } catch (Throwable ignored) {
        }
        try {
            wasFullscreen = mc.getWindow().isFullscreen();
            if (!wasFullscreen) {
                mc.getWindow().toggleFullScreen();
            }
        } catch (Throwable ignored) {
        }

        // AWA 平时主窗口黑屏；彩蛋必须让主窗口可见，临时解除
        RenderRedirect.setSuppressMainRender(false);

        AwaWindowManager.setPrankActive(true);
        screen = new AwaPrankScreen();
        active = true;
        startMs = System.currentTimeMillis();
        try {
            mc.setScreenAndShow(screen);
        } catch (Throwable t) {
            // 极端情况下失败：回滚状态，避免 AWA 黑屏/镜像永久错乱
            active = false;
            screen = null;
            AwaWindowManager.setPrankActive(false);
            RenderRedirect.setSuppressMainRender(AwaMode.isEnabled() && SecondWindowManager.isGlAvailable());
        }
    }

    /** 彩蛋是否正在进行（供 AWA 拦截逻辑判断，彩蛋期间需放行主窗口显示）。 */
    public static boolean isActive() {
        return active;
    }

    /** 彩蛋已进行的毫秒数；不在彩蛋中返回 -1。 */
    public static long elapsedMs() {
        return active ? System.currentTimeMillis() - startMs : -1L;
    }

    public static void tick(Minecraft mc) {
        if (!active) return;

        // 被别的界面顶掉（例如玩家按 ESC）：只收尾，不弹成就
        if (mc.gui.screen() != screen) {
            finish(mc, false);
            return;
        }
        if (System.currentTimeMillis() - startMs >= DURATION_MS) {
            finish(mc, true);
        }
    }

    private static void finish(Minecraft mc, boolean award) {
        AwaPrankScreen closing = screen;
        active = false;
        screen = null;

        // 先恢复 AWA 的主窗口黑屏，再关界面，避免收尾瞬间漏出世界画面
        RenderRedirect.setSuppressMainRender(AwaMode.isEnabled() && SecondWindowManager.isGlAvailable());
        AwaWindowManager.setPrankActive(false);

        if (closing != null && mc.gui.screen() == closing) {
            mc.setScreenAndShow(null);
        }

        // 还原彩蛋前的全屏状态
        if (!wasFullscreen) {
            try {
                if (mc.getWindow().isFullscreen()) {
                    mc.getWindow().toggleFullScreen();
                }
            } catch (Throwable ignored) {
            }
        }
        wasFullscreen = false;

        if (award) {
            RenamePacket.sendAwaAward();
        }
    }
}
