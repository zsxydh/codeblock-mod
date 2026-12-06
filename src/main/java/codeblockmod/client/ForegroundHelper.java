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

import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWNativeWin32;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;

/**
 * V3.35：把 MC 主窗口切到前台（Windows）。
 * 框选流程由浏览器发起，点按钮时浏览器在前台——MC 是后台进程，
 * 直接 SetForegroundWindow 会被 Windows 前台锁定拒绝。
 * 标准解法：AttachThreadInput(当前线程, 前台窗口线程) 后再 SetForegroundWindow；
 * 仍失败则 fallback glfwRequestWindowAttention 闪任务栏提示用户点一下。
 * 均失败不影响主流程（框选 Screen 照常开，只是需要用户手动切窗口）。
 */
public final class ForegroundHelper {

    private ForegroundHelper() {}

    /** 尝试把 MC 主窗口置前。返回是否成功（非 Windows 平台恒 false）。 */
    public static boolean bringToFront(org.lwjgl.glfw.GLFW glfwIgnored, long glfwWindowHandle) {
        // 参数仅为可读性占位：无参类不需要 GLFW 实例
        return bringToFront(glfwWindowHandle);
    }

    public static boolean bringToFront(long glfwWindowHandle) {
        if (!System.getProperty("os.name", "").toLowerCase().contains("win")) return false;
        try {
            long hwnd = GLFWNativeWin32.glfwGetWin32Window(glfwWindowHandle);
            if (hwnd == 0) return false;
            try (Arena arena = Arena.ofConfined()) {
                Linker linker = Linker.nativeLinker();
                SymbolLookup user32 = SymbolLookup.libraryLookup("user32", arena);
                SymbolLookup kernel32 = SymbolLookup.libraryLookup("kernel32", arena);

                MethodHandle getForegroundWindow = linker.downcallHandle(
                        user32.find("GetForegroundWindow").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.JAVA_LONG));
                MethodHandle getWindowThreadProcessId = linker.downcallHandle(
                        user32.find("GetWindowThreadProcessId").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));
                MethodHandle attachThreadInput = linker.downcallHandle(
                        user32.find("AttachThreadInput").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.JAVA_BOOLEAN,
                                ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_BOOLEAN));
                MethodHandle setForegroundWindow = linker.downcallHandle(
                        user32.find("SetForegroundWindow").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.JAVA_BOOLEAN, ValueLayout.JAVA_LONG));
                MethodHandle getCurrentThreadId = linker.downcallHandle(
                        kernel32.find("GetCurrentThreadId").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.JAVA_INT));

                long fgHwnd = (long) getForegroundWindow.invoke();
                int myThread = (int) getCurrentThreadId.invoke();
                int fgThread = 0;
                if (fgHwnd != 0) {
                    fgThread = (int) getWindowThreadProcessId.invoke(fgHwnd, arena.allocate(ValueLayout.JAVA_INT, 0));
                }
                boolean attached = false;
                if (fgThread != 0 && fgThread != myThread) {
                    attached = (boolean) attachThreadInput.invoke(myThread, fgThread, true);
                }
                boolean ok;
                try {
                    ok = (boolean) setForegroundWindow.invoke(hwnd);
                } finally {
                    if (attached) {
                        attachThreadInput.invoke(myThread, fgThread, false);
                    }
                }
                if (!ok) {
                    // 兜底：闪任务栏（不置前但明确提示）
                    GLFW.glfwRequestWindowAttention(glfwWindowHandle);
                }
                return ok;
            }
        } catch (Throwable t) {
            try {
                GLFW.glfwRequestWindowAttention(glfwWindowHandle);
            } catch (Throwable ignored) {
            }
            return false;
        }
    }
}
