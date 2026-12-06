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
import org.lwjgl.glfw.GLFWNativeWin32;
import org.lwjgl.system.JNI;
import org.lwjgl.system.Library;
import org.lwjgl.system.Platform;
import org.lwjgl.system.SharedLibrary;

/**
 * 通过 Imm32.dll 原生调用解锁 / 锁回 Windows IME（中文输入法）。
 *
 * 问题背景：MC 默认会把游戏窗口锁成英文直输，导致内嵌 Chromium 编辑器（MCEF）里
 * 打不了中文、也切不回中文输入法。这里在图形化编辑器打开时把 IME 关联到游戏窗口并打开，
 * 关闭时解除关联强制切回英文。实现走 LWJGL 自带能力（Library.loadNative + JNI），
 * 不引入任何额外依赖（不打包 JNA）。灵感来自 IngameIME（同原理）。
 *
 * 约定：
 * - 仅 Windows 平台生效；其它平台 Platform.get()!=WINDOWS 直接降级为 no-op。
 * - 任何异常都安全吞掉，绝不影响游戏其它功能。
 *
 * JNI 调用约定（LWJGL 3.3.x org.lwjgl.system.JNI）：方法名为 call + 参数类型 + 返回类型，
 * 各参数按 Java 类型编码（P/J=long 指针、I=int），函数指针统一作为【最后一个 long 参数】传入。
 * 64 位 Windows 的 HWND/HIMC 等用户句柄实为 32 位，故 HWND 以 int 传入 ImmGetContext，
 * 其余以 long 零扩展传入（C 侧只读低 32 位，等价）。
 *   ImmGetContext(HWND)->HIMC      : long callP(int hwnd, long fn)
 *   ImmAssociateContext(HWND,HIMC)  : long callPPP(long hwnd, long himc, long fn)
 *   ImmSetOpenStatus(HIMC,BOOL)     : int  callPI(long himc, int open, long fn)
 *   ImmReleaseContext(HWND,HIMC)    : int  callPPI(long hwnd, long himc, long fn)
 *   （不再使用 ImmDisableIME：它会禁用整条线程输入法，导致退出编辑器后无法切回中文）
 */
public final class ImeSupport {
    private ImeSupport() {}

    private static SharedLibrary imm32;
    private static long fnGetContext;
    private static long fnAssociate;
    private static long fnSetOpen;
    private static long fnRelease;
    private static boolean loaded = false;
    private static boolean loadTried = false;

    /** 懒加载 imm32.dll 并取函数地址；只尝试一次，失败则永久降级为 no-op。 */
    private static synchronized boolean ensureLoaded() {
        if (loadTried) return loaded;
        loadTried = true;
        try {
            if (Platform.get() != Platform.WINDOWS) return false;
            // 走 LWJGL 自带加载器（零额外依赖）：从系统加载 imm32.dll
            imm32 = Library.loadNative("org.lwjgl", "imm32");
            fnGetContext = imm32.getFunctionAddress("ImmGetContext");
            fnAssociate = imm32.getFunctionAddress("ImmAssociateContext");
            fnSetOpen = imm32.getFunctionAddress("ImmSetOpenStatus");
            fnRelease = imm32.getFunctionAddress("ImmReleaseContext");
            loaded = fnGetContext != 0L && fnAssociate != 0L && fnSetOpen != 0L && fnRelease != 0L;
        } catch (Throwable t) {
            loaded = false;
        }
        return loaded;
    }

    private static long gameHwnd() {
        try {
            return GLFWNativeWin32.glfwGetWin32Window(Minecraft.getInstance().getWindow().handle());
        } catch (Throwable t) {
            return 0L;
        }
    }

    /** 解锁 IME：允许在游戏窗口内输入中文。图形化编辑器打开 / 获得焦点时调用。 */
    public static void enable() {
        try {
            if (!ensureLoaded()) return;
            long hwnd = gameHwnd();
            if (hwnd == 0L) return;
            int hwnd32 = (int) hwnd; // Windows 用户句柄(HWND)为 32 位，低 32 位即有效
            // 取得窗口当前的输入法上下文（线程默认 IMC），重新关联并打开
            long himc = JNI.callP(hwnd32, fnGetContext);         // ImmGetContext(hwnd)
            if (himc == 0L) return;
            JNI.callPPP(hwnd, himc, fnAssociate);                // ImmAssociateContext(hwnd, himc)
            JNI.callPI(himc, 1, fnSetOpen);                      // ImmSetOpenStatus(himc, TRUE)
            JNI.callPPI(hwnd, himc, fnRelease);                  // ImmReleaseContext(hwnd, himc) 平衡引用计数
        } catch (Throwable ignored) {
        }
    }

    /** 恢复默认 IME：编辑器关闭时调用，让游戏窗口重新关联线程默认输入法上下文，
     *  用户可正常切换中英文（不会卡在英文）。
     *
     * 坑：之前用 ImmAssociateContext(hwnd, NULL) 把 HIMC 置空，结果窗口彻底失去 IME，
     * 关闭改名界面后连按 Shift / Win+Space 都切不回中文（表现为"输入法被锁死"）。
     * 正确做法：用 ImmGetContext 拿线程默认 HIMC 再关联回去，保留 IME 切换能力。
     */
    public static void disable() {
        try {
            if (!ensureLoaded()) return;
            long hwnd = gameHwnd();
            if (hwnd == 0L) return;
            int hwnd32 = (int) hwnd;
            long himc = JNI.callP(hwnd32, fnGetContext);          // ImmGetContext(hwnd)
            if (himc == 0L) return;
            JNI.callPPP(hwnd, himc, fnAssociate);                 // ImmAssociateContext(hwnd, 默认HIMC)
            JNI.callPPI(hwnd, himc, fnRelease);                   // ImmReleaseContext 平衡引用计数
        } catch (Throwable ignored) {
        }
    }
}
