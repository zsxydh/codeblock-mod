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
import org.lwjgl.glfw.GLFWImage;
import org.lwjgl.glfw.GLFWNativeWin32;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * V3.36：任务栏分组（Windows AppUserModelID）+ 窗口图标。
 * 原理：Windows 任务栏按 AppUserModelID 分组——同 AUMID 的窗口堆叠为一个图标，
 * 不同的 AUMID 各占一个任务栏坑（与 MC 主窗口分开）。
 * 设置走窗口属性：SHGetPropertyStoreForWindow(hwnd, IID_IPropertyStore) →
 * IPropertyStore::SetValue(PKEY_AppUserModel_ID, VT_LPWSTR) → Commit（COM vtable 调用，FFM 实现）。
 * 窗口走组图标：glfwSetWindowIcon(GLFWImage)。
 * 图标来源：用户文件（png/jpg，ImageIO 读+Graphics2D 缩放到 32）或按组名哈希自动生成彩色方块。
 */
public final class TaskbarGroupHelper {

    private TaskbarGroupHelper() {}

    /** PKEY_AppUserModel_ID = {9F4C2855-9F79-4B39-{A8D0-E1D42DE1D5F3}}, pid=5。 */
    private static final int KEY_D1 = 0x9F4C2855;
    private static final short KEY_D2 = (short) 0x9F79, KEY_D3 = (short) 0x4B39;
    private static final byte[] KEY_D4 = {(byte) 0xA8, (byte) 0xD0, (byte) 0xE1, (byte) 0xD4,
            (byte) 0x2D, (byte) 0xE1, (byte) 0xD5, (byte) 0xF3};
    /** IID_IPropertyStore = {886D8EEB-8CF2-4446-8D02-{CDBA1DBDCF99}}。 */
    private static final int IID_D1 = 0x886D8EEB;
    private static final short IID_D2 = (short) 0x8CF2, IID_D3 = (short) 0x4446;
    private static final byte[] IID_D4 = {(byte) 0x8D, (byte) 0x02, (byte) 0xCD, (byte) 0xBA,
            (byte) 0x1D, (byte) 0xBD, (byte) 0xCF, (byte) 0x99};
    /** VT_LPWSTR。 */
    private static final short VT_LPWSTR = 31;

    /** 让窗口点击时不抢焦点（WS_EX_NOACTIVATE）：点小窗口不会把 MC 主窗口挤到后台/触发暂停。
     *  仅 Windows 有效，其余平台静默返回 false。 */
    public static boolean setNoActivate(long glfwHandle, boolean on) {
        if (glfwHandle == 0) return false;
        if (!System.getProperty("os.name", "").toLowerCase().contains("win")) return false;
        long hwnd = GLFWNativeWin32.glfwGetWin32Window(glfwHandle);
        if (hwnd == 0) return false;
        final int gwlExStyle = -20;           // GWL_EXSTYLE
        final long wsExNoActivate = 0x08000000L; // WS_EX_NOACTIVATE
        try (Arena arena = Arena.ofConfined()) {
            Linker linker = Linker.nativeLinker();
            SymbolLookup user32 = SymbolLookup.libraryLookup("user32", arena);
            MethodHandle getStyle = linker.downcallHandle(
                    user32.find("GetWindowLongPtrW").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_LONG,
                            ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT));
            MethodHandle setStyle = linker.downcallHandle(
                    user32.find("SetWindowLongPtrW").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_LONG,
                            ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG));
            long ex = (long) getStyle.invoke(hwnd, gwlExStyle);
            if (!on && ex == 0L) return false; // 读不到原样式就别写，避免把整个扩展样式清空
            long next = on ? (ex | wsExNoActivate) : (ex & ~wsExNoActivate);
            setStyle.invoke(hwnd, gwlExStyle, next);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 运行时切换窗口置顶（topmost）。GLFW 3.5 起 GLFW_FLOATING 是 hint-only 属性，
     *  不能用 glfwSetWindowAttrib 运行时改，这里走 Win32 SetWindowPos。
     *  仅 Windows 有效，其余平台静默返回 false。 */
    public static boolean setTopMost(long glfwHandle, boolean on) {
        if (glfwHandle == 0) return false;
        if (!System.getProperty("os.name", "").toLowerCase().contains("win")) return false;
        long hwnd = GLFWNativeWin32.glfwGetWin32Window(glfwHandle);
        if (hwnd == 0) return false;
        final long hwndTopMost = -1L;      // HWND_TOPMOST
        final long hwndNoTopMost = -2L;    // HWND_NOTOPMOST
        final int swpFlags = 0x0002 | 0x0001 | 0x0010; // SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE
        try (Arena arena = Arena.ofConfined()) {
            Linker linker = Linker.nativeLinker();
            SymbolLookup user32 = SymbolLookup.libraryLookup("user32", arena);
            MethodHandle setWindowPos = linker.downcallHandle(
                    user32.find("SetWindowPos").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_BOOLEAN,
                            ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG,
                            ValueLayout.JAVA_INT, ValueLayout.JAVA_INT,
                            ValueLayout.JAVA_INT, ValueLayout.JAVA_INT,
                            ValueLayout.JAVA_INT));
            return (boolean) setWindowPos.invoke(hwnd, on ? hwndTopMost : hwndNoTopMost,
                    0, 0, 0, 0, swpFlags);
        } catch (Throwable t) {
            return false;
        }
    }

    /** 把窗口提到同层级最前（不置顶、不抢焦点）。用于编排里的层级抬升。仅 Windows 有效。 */
    public static boolean raise(long glfwHandle) {
        if (glfwHandle == 0) return false;
        if (!System.getProperty("os.name", "").toLowerCase().contains("win")) return false;
        long hwnd = GLFWNativeWin32.glfwGetWin32Window(glfwHandle);
        if (hwnd == 0) return false;
        final long hwndTop = 0L;           // HWND_TOP
        final int swpFlags = 0x0002 | 0x0001 | 0x0010; // SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE
        try (Arena arena = Arena.ofConfined()) {
            Linker linker = Linker.nativeLinker();
            SymbolLookup user32 = SymbolLookup.libraryLookup("user32", arena);
            MethodHandle setWindowPos = linker.downcallHandle(
                    user32.find("SetWindowPos").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_BOOLEAN,
                            ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG,
                            ValueLayout.JAVA_INT, ValueLayout.JAVA_INT,
                            ValueLayout.JAVA_INT, ValueLayout.JAVA_INT,
                            ValueLayout.JAVA_INT));
            return (boolean) setWindowPos.invoke(hwnd, hwndTop, 0, 0, 0, 0, swpFlags);
        } catch (Throwable t) {
            return false;
        }
    }

    /** 设置窗口的任务栏组（AppUserModelID）。aumid=null/空=清除（恢复与 MC 主窗口同组）。
     *  仅 Windows 有效，其余平台静默返回 false。 */
    public static boolean setGroup(long glfwHandle, String aumid) {
        if (glfwHandle == 0) return false;
        if (!System.getProperty("os.name", "").toLowerCase().contains("win")) return false;
        long hwnd = GLFWNativeWin32.glfwGetWin32Window(glfwHandle);
        if (hwnd == 0) return false;
        try (Arena arena = Arena.ofConfined()) {
            Linker linker = Linker.nativeLinker();
            SymbolLookup shell32 = SymbolLookup.libraryLookup("shell32", arena);
            MethodHandle getStore = linker.downcallHandle(
                    shell32.find("SHGetPropertyStoreForWindow").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT,
                            ValueLayout.JAVA_LONG, ValueLayout.ADDRESS, ValueLayout.ADDRESS));

            MemorySegment iid = guid(arena, IID_D1, IID_D2, IID_D3, IID_D4);
            MemorySegment ppStore = arena.allocate(ValueLayout.ADDRESS);
            int hr = (int) getStore.invoke(hwnd, iid, ppStore);
            if (hr != 0) return false;
            MemorySegment store = ppStore.get(ValueLayout.ADDRESS, 0).reinterpret(1024);
            // IPropertyStore vtable：QI(0) AddRef(1) Release(2) GetCount(3) GetAt(4) GetValue(5) SetValue(6) Commit(7)
            MemorySegment vtbl = store.get(ValueLayout.ADDRESS, 0).reinterpret(128);
            MemorySegment fnSetValue = vtbl.getAtIndex(ValueLayout.ADDRESS, 6);
            MemorySegment fnCommit = vtbl.getAtIndex(ValueLayout.ADDRESS, 7);
            MemorySegment fnRelease = vtbl.getAtIndex(ValueLayout.ADDRESS, 2);
            MethodHandle setValueMH = linker.downcallHandle(FunctionDescriptor.of(
                    ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
            MethodHandle commitMH = linker.downcallHandle(FunctionDescriptor.of(
                    ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
            MethodHandle releaseMH = linker.downcallHandle(FunctionDescriptor.of(
                    ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
            try {
                // PROPERTYKEY {fmtid(16B), pid(4B)}
                MemorySegment key = guid(arena, KEY_D1, KEY_D2, KEY_D3, KEY_D4);
                MemorySegment keyFull = key.reinterpret(24);
                keyFull.set(ValueLayout.JAVA_INT, 16, 5); // pid
                // PROPVARIANT（24B，全零=VT_EMPTY 清除）
                MemorySegment pv = arena.allocate(24);
                if (aumid != null && !aumid.isEmpty()) {
                    pv.set(ValueLayout.JAVA_SHORT, 0, VT_LPWSTR);
                    pv.set(ValueLayout.ADDRESS, 8, utf16(arena, aumid));
                }
                hr = (int) setValueMH.invoke(fnSetValue, store, keyFull, pv);
                if (hr == 0) {
                    commitMH.invoke(fnCommit, store);
                }
            } finally {
                releaseMH.invoke(fnRelease, store);
            }
            return hr == 0;
        } catch (Throwable t) {
            System.out.println("[CodeBlockMod] 任务栏分组设置失败: " + t);
            return false;
        }
    }

    /** GUI Buffer 分配的 16 字节 GUID。 */
    private static MemorySegment guid(Arena arena, int d1, short d2, short d3, byte[] d4) {
        MemorySegment g = arena.allocate(16);
        g.set(ValueLayout.JAVA_INT, 0, d1);
        g.set(ValueLayout.JAVA_SHORT, 4, d2);
        g.set(ValueLayout.JAVA_SHORT, 6, d3);
        for (int i = 0; i < 8; i++) {
            g.set(ValueLayout.JAVA_BYTE, 8L + i, d4[i]);
        }
        return g;
    }

    /** UTF-16LE null 结尾字符串（C 宽字符串）。AUMID 长度由调用方保证（Windows 上限 129）。 */
    private static MemorySegment utf16(Arena arena, String s) {
        MemorySegment m = arena.allocate((s.length() + 1) * 2L);
        for (int i = 0; i < s.length(); i++) {
            m.setAtIndex(ValueLayout.JAVA_CHAR, i, s.charAt(i));
        }
        return m;
    }

    // ===== 图标 =====

    /** 从图片文件加载图标（png/jpg，缩放到 32x32）并设置到窗口。失败返回 false。 */
    public static boolean setIconFromFile(long glfwHandle, String path) {
        try {
            File f = new File(path);
            if (!f.isFile()) return false;
            BufferedImage src = ImageIO.read(f);
            if (src == null) return false;
            setIconFromArgb(glfwHandle, argbScaled(src), 32, 32);
            return true;
        } catch (Throwable t) {
            System.out.println("[CodeBlockMod] 图标加载失败(" + path + "): " + t);
            return false;
        }
    }

    /** 图片缩放到 32x32 ARGB 像素（bilinear）。 */
    private static int[] argbScaled(BufferedImage src) {
        BufferedImage img = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,
                    java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(src, 0, 0, 32, 32, null);
        } finally {
            g.dispose();
        }
        return img.getRGB(0, 0, 32, 32, null, 0, 32);
    }

    /** V3.37：mod 默认图标（CodeBlock LOGO，assets/codeblockmod/icon.png，读一次缓存；失败不重试）。 */
    private static int[] modIconArgb = null;
    private static boolean modIconTried = false;

    /** 设置窗口图标为 mod 默认 LOGO（任务栏分组未指定图标/图标找不到时的默认）。 */
    public static boolean setIconFromMod(long glfwHandle) {
        if (glfwHandle == 0) return false;
        if (modIconArgb == null) {
            if (modIconTried) return false;
            modIconTried = true;
            try (java.io.InputStream in = TaskbarGroupHelper.class
                    .getClassLoader().getResourceAsStream("assets/codeblockmod/icon.png")) {
                if (in == null) return false;
                BufferedImage src = ImageIO.read(in);
                if (src == null) return false;
                modIconArgb = argbScaled(src);
            } catch (Throwable t) {
                System.out.println("[CodeBlockMod] mod 图标读取失败: " + t);
                return false;
            }
        }
        setIconFromArgb(glfwHandle, modIconArgb, 32, 32);
        return true;
    }

    /** ARGB int[] → GLFWImage（RGBA 字节）设置窗口图标。 */
    private static void setIconFromArgb(long glfwHandle, int[] argb, int w, int h) {
        if (glfwHandle == 0) return;
        ByteBuffer px = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
        for (int p : argb) {
            px.put((byte) ((p >>> 16) & 0xFF));
            px.put((byte) ((p >>> 8) & 0xFF));
            px.put((byte) (p & 0xFF));
            px.put((byte) ((p >>> 24) & 0xFF));
        }
        px.flip();
        GLFWImage.Buffer imgs = GLFWImage.malloc(1);
        try {
            GLFWImage img = imgs.get(0);
            img.set(w, h, px);
            GLFW.glfwSetWindowIcon(glfwHandle, imgs);
        } finally {
            imgs.free(); // GLFW 复制了像素数据，可立即释放
        }
    }

    /** 恢复窗口默认图标（清除自定义图标）。 */
    public static void resetIcon(long glfwHandle) {
        if (glfwHandle == 0) return;
        GLFW.nglfwSetWindowIcon(glfwHandle, 0, 0L);
    }

    /** HSL → RGB（h∈[0,1), s/l∈[0,1]）——V3.37 起无调用方（默认图标改用 mod LOGO），保留待用。 */
    private static int[] hslToRgb(float h, float s, float l) {
        float r, g, b;
        if (s == 0) {
            r = g = b = l;
        } else {
            float q = l < 0.5f ? l * (1 + s) : l + s - l * s;
            float p = 2 * l - q;
            r = hue2rgb(p, q, h + 1f / 3);
            g = hue2rgb(p, q, h);
            b = hue2rgb(p, q, h - 1f / 3);
        }
        return new int[]{Math.round(r * 255), Math.round(g * 255), Math.round(b * 255)};
    }

    private static float hue2rgb(float p, float q, float t) {
        if (t < 0) t += 1;
        if (t > 1) t -= 1;
        if (t < 1f / 6) return p + (q - p) * 6 * t;
        if (t < 1f / 2) return q;
        if (t < 2f / 3) return p + (q - p) * (2f / 3 - t) * 6;
        return p;
    }
}
