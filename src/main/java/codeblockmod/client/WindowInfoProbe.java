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

import net.fabricmc.loader.api.FabricLoader;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 窗口信息采集（Windows）。
 * 编辑器点按钮后进入捕获状态：用户在任意应用里把目标窗口切到前台，本类检测焦点切换并读取
 * 标题 / 进程名 / 进程 ID / 窗口句柄 / 窗口类名 / 窗口矩形 / 最大化最小化状态，输出到编辑器控制台。
 *
 * 规则：
 * - 只认焦点切换（GetForegroundWindow 值变化），同一窗口停留不重复采集；
 * - 本进程（Minecraft 主窗口 + 本模组派生的所有小窗口）自过滤，不采集；
 * - 采集流程（用户指定）：点按钮 → 控制台提示 2 秒 → 自动最小化编辑器浏览器 + MC 主窗口
 *   （让用户能点击目标窗口）→ 捕获到目标后自动恢复编辑器浏览器并显示信息；
 *   本模组派生的镜像小窗口与其他应用一律不动；只有一个总开关；
 * - 轮询在独立守护线程，原生调用走 FFM（user32/kernel32），不阻塞渲染线程。
 *
 * 配置：config/codeblock/window-info.properties（首次运行自动生成，可改）。
 */
public final class WindowInfoProbe {

    private WindowInfoProbe() {
    }

    private static final int SW_MINIMIZE = 6;
    private static final int SW_RESTORE = 9;
    private static final String DEFAULT_CONFIG =
            "# 窗口信息采集：采集完成后自动最小化（每次点按钮重新读取，无需重启）\n"
          + "# 最小化范围固定为：承载编辑器页面的浏览器窗口 + Minecraft 客户端主窗口\n"
          + "# 本模组派生的镜像小窗口与其他应用不受影响\n"
          + "autoMinimize=true\n";
    private static final int PROCESS_QUERY_LIMITED_INFORMATION = 0x1000;

    private static volatile String state = "idle";   // idle / waiting / captured / timeout / unsupported
    private static volatile String text = "";
    private static volatile boolean running = false;
    private static volatile long lastSeenHwnd = 0L;
    private static volatile long editorHwnd = 0L;
    private static Thread watcher = null;
    private static volatile int session = 0;   // 每次开始捕获 +1，旧会话的残余任务据此作废
    private static ScheduledExecutorService scheduler = null;

    private static volatile boolean autoMinimize = true;
    private static final int MINIMIZE_DELAY_MS = 2000;
    private static final int GA_ROOT = 2;
    private static volatile long editorPid = 0L;   // 点按钮时前台窗口所属进程
    private static volatile long mcMainHwnd = 0L;  // Minecraft 主窗口 HWND（主线程取一次后缓存）

    /** 开始捕获（重复调用会重启会话）。 */
    public static synchronized void start() {
        cancelInternal();
        if (!isWindows()) {
            state = "unsupported";
            text = "当前系统不是 Windows，暂不支持窗口信息采集。";
            return;
        }
        try {
            loadConfig();
            long fg = getForegroundWindow();
            lastSeenHwnd = fg;
            editorHwnd = fg; // 点按钮时的前台窗口 = 承载编辑器页面的浏览器窗口
            editorPid = pidOfWindow(fg);
            requestMcMainHandle();
            state = "waiting";
            text = "";
            running = true;
            final int sid = ++session;
            watcher = new Thread(() -> watchLoop(sid), "codeblock-window-info");
            watcher.setDaemon(true);
            watcher.start();
            // 点击后 2 秒最小化（控制台先显示提示），让用户能点击目标窗口
            scheduleMinimize(sid);
        } catch (Throwable t) {
            state = "unsupported";
            text = "窗口信息采集初始化失败: " + t;
        }
    }

    /** 停止当前捕获。 */
    public static synchronized void cancel() {
        cancelInternal();
        session++; // 作废已排队的自动最小化任务
        if ("waiting".equals(state)) {
            state = "idle";
            text = "";
        }
    }

    private static void cancelInternal() {
        running = false;
        Thread w = watcher;
        watcher = null;
        if (w != null) w.interrupt();
    }

    /** 状态 JSON：{"state":"waiting|captured|timeout|unsupported|idle","text":"..."} */
    public static String statusJson() {
        return "{\"state\":" + LocalServer.jsonStringLit(state)
                + ",\"text\":" + LocalServer.jsonStringLit(text) + "}";
    }

    // ===== 排查诊断：前台窗口变化监测（换位/失焦问题定位用）=====
    private static long monitorLastHwnd = 0;

    /** 前台窗口变化时打一行日志（由主线程 tick 周期调用；首次不打印避免启动噪声）。
     *  变化瞬间同时记录鼠标左键状态（GetAsyncKeyState）——区分真实/幽灵触摸点击（有按键）与系统级激活（无按键）。 */
    public static void checkForegroundChange() {
        if (!isWindows() || nativeBroken) return;
        try {
            long fg = getForegroundWindow();
            if (fg != 0L && fg != monitorLastHwnd) {
                boolean first = (monitorLastHwnd == 0L);
                monitorLastHwnd = fg;
                if (!first) {
                    boolean lbtn = isKeyDown(0x01);   // VK_LBUTTON
                    boolean touch = isKeyDown(0x02);  // VK_RBUTTON（触屏长按合成右键也常见）
                    System.out.println("[CodeBlockMod] 焦点变化 -> hwnd=0x" + String.format("%08X", fg)
                            + " 标题=[" + windowTitle(fg) + "] 类=[" + className(fg) + "] pid=" + pidOfWindow(fg)
                            + (lbtn ? " [鼠标左键按下]" : "") + (touch ? " [右键按下]" : "")
                            + (!lbtn && !touch ? " [无按键]" : "")
                            + (fg == editorHwnd ? " (编辑器浏览器)" : ""));
                }
            }
        } catch (Throwable ignored) {
        }
    }

    /** GetAsyncKeyState：高位=按下。 */
    private static boolean isKeyDown(int vk) {
        if (!ready()) return false;
        try {
            Object r = Win.getAsyncKeyState.invoke(vk);
            return (((Number) r).intValue() & 0x8000) != 0;
        } catch (Throwable t) {
            return false;
        }
    }

    // ===== 采集循环（独立守护线程）=====

    private static void watchLoop(int sid) {
        long deadline = System.currentTimeMillis() + 60_000L;
        while (running && session == sid && System.currentTimeMillis() < deadline) {
            try {
                long fg = getForegroundWindow();
                if (fg != 0L && fg != lastSeenHwnd) {
                    lastSeenHwnd = fg;
                    int pid = pidOfWindow(fg);
                    int[] rect = windowRect(fg);
                    if (pid > 0 && pid != myPid() && !isShellWindow(fg)
                            && rect != null && rect[2] > 8 && rect[3] > 8) {
                        // 目标窗口（非本模组/非 Minecraft 进程、非外壳窗口、可见）
                        String info = describe(fg, pid, rect);
                        text = info;
                        state = "captured";
                        running = false;
                        System.out.println("[CodeBlockMod] 窗口信息采集完成:\n" + info);
                        // 捕获完成：恢复编辑器浏览器窗口（自动回来显示信息）
                        scheduleRestore(sid);
                        return;
                    }
                    // 本进程窗口（MC 主窗口 / 派生小窗口 / 内嵌浏览器）→ 自过滤，继续等
                }
                Thread.sleep(100L);
            } catch (InterruptedException ie) {
                return;
            } catch (Throwable t) {
                // 单次读取失败不终止（窗口可能刚销毁）
                try {
                    Thread.sleep(100L);
                } catch (InterruptedException ie) {
                    return;
                }
            }
        }
        if (running && session == sid) {
            running = false;
            state = "timeout";
            text = "未检测到焦点切换（60 秒超时）。请确认已切换到目标窗口。";
        }
    }

    /**
     * 点击开始后延迟 2 秒最小化两个窗口：
     * 1) 承载编辑器页面的浏览器窗口（整个顶层窗口，连同它的其它标签页）；
     * 2) Minecraft 客户端主窗口。
     * 让用户能点击目标窗口；本模组派生的镜像小窗口、目标窗口、其他应用都不动。
     */
    private static void scheduleMinimize(final int sid) {
        if (!autoMinimize) return;
        final long editor = editorHwnd;
        try {
            ScheduledExecutorService sch = scheduler;
            if (sch == null) {
                sch = Executors.newSingleThreadScheduledExecutor(r -> {
                    Thread t = new Thread(r, "codeblock-window-info-min");
                    t.setDaemon(true);
                    return t;
                });
                scheduler = sch;
            }
            sch.schedule(() -> {
                if (session != sid) return; // 会话已重启/取消，旧任务的窗口引用作废
                final int firePid = pidOfWindow(editor);
                final boolean editorValid = editor != 0L && editorPid > 0
                        && firePid == editorPid          // 句柄未被系统回收给别的窗口
                        && firePid != myPid()            // 不是本模组自己的窗口
                        && !isShellWindow(editor)
                        && isTopLevelWindow(editor);
                if (editorValid) {
                    showMinimize(editor);
                }
                showMinimize(mcMainHwnd);
            }, MINIMIZE_DELAY_MS, TimeUnit.MILLISECONDS);
        } catch (Throwable ignored) {
        }
    }

    /** 捕获完成后恢复编辑器浏览器窗口（自动回来，信息已在控制台显示）。 */
    private static void scheduleRestore(final int sid) {
        if (!autoMinimize) return;
        final long editor = editorHwnd;
        try {
            ScheduledExecutorService sch = scheduler;
            if (sch == null) {
                sch = Executors.newSingleThreadScheduledExecutor(r -> {
                    Thread t = new Thread(r, "codeblock-window-info-min");
                    t.setDaemon(true);
                    return t;
                });
                scheduler = sch;
            }
            sch.schedule(() -> {
                if (session != sid) return; // 会话已重启/取消
                final int firePid = pidOfWindow(editor);
                final boolean editorValid = editor != 0L && editorPid > 0
                        && firePid == editorPid && firePid != myPid()
                        && !isShellWindow(editor) && isTopLevelWindow(editor);
                if (editorValid) {
                    showRestore(editor);
                }
            }, 400, TimeUnit.MILLISECONDS);
        } catch (Throwable ignored) {
        }
    }

    /** 主线程取一次 Minecraft 主窗口 HWND 并缓存，避免在调度线程碰 GLFW。 */
    private static void requestMcMainHandle() {
        try {
            final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            if (mc == null) return;
            mc.execute(() -> {
                try {
                    long glfw = mc.getWindow().handle();
                    if (glfw != 0L) {
                        mcMainHwnd = org.lwjgl.glfw.GLFWNativeWin32.glfwGetWin32Window(glfw);
                    }
                } catch (Throwable ignored) {
                }
            });
        } catch (Throwable ignored) {
        }
    }

    /** 是否为顶层窗口（GetAncestor(hwnd, GA_ROOT) == hwnd）。 */
    private static boolean isTopLevelWindow(long hwnd) {
        if (!ready() || hwnd == 0L) return false;
        try {
            return ((long) Win.getAncestor.invoke(hwnd, GA_ROOT)) == hwnd;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 任务栏/桌面/开始菜单等外壳窗口：点任务栏切应用时会短暂成为前台，不应被当成目标采集。 */
    private static boolean isShellWindow(long hwnd) {
        String cls = className(hwnd);
        if (cls.isEmpty()) return true;
        if (cls.equals("Progman") || cls.equals("WorkerW") || cls.equals("Btn")
                || cls.equals("Windows.UI.Core.CoreWindow")) return true;
        return cls.startsWith("Shell_");
    }

    /** 组装窗口信息文本。 */
    private static String describe(long hwnd, int pid, int[] r) {
        StringBuilder sb = new StringBuilder();
        sb.append("窗口标题: ").append(windowTitle(hwnd)).append('\n');
        sb.append("窗口类名: ").append(className(hwnd)).append('\n');
        sb.append("窗口句柄: 0x").append(String.format("%08X", hwnd)).append('\n');
        sb.append("进程名: ").append(processName(pid)).append('\n');
        sb.append("进程 ID: ").append(pid).append('\n');
        if (r != null) {
            sb.append("窗口矩形: X=").append(r[0]).append(" Y=").append(r[1])
                    .append(" 宽=").append(r[2]).append(" 高=").append(r[3]).append('\n');
        } else {
            sb.append("窗口矩形: 读取失败\n");
        }
        sb.append("窗口状态: ");
        if (isMinimized(hwnd)) sb.append("最小化");
        else if (isMaximized(hwnd)) sb.append("最大化");
        else sb.append("普通");
        sb.append('\n');
        return sb.toString();
    }

    // ===== 配置 =====

    private static void loadConfig() {
        try {
            Path f = FabricLoader.getInstance().getConfigDir().resolve("codeblock").resolve("window-info.properties");
            if (!Files.exists(f)) {
                Files.createDirectories(f.getParent());
                Files.writeString(f, DEFAULT_CONFIG, StandardCharsets.UTF_8);
            }
            Properties p = new Properties();
            try (java.io.InputStream in = Files.newInputStream(f)) {
                p.load(in);
            }
            if (!p.containsKey("autoMinimize")) {
                // 旧版的两个拆分开关不再生效，重写为单开关
                Files.writeString(f, DEFAULT_CONFIG, StandardCharsets.UTF_8);
                p.clear();
                try (java.io.InputStream in = Files.newInputStream(f)) {
                    p.load(in);
                }
            }
            autoMinimize = Boolean.parseBoolean(p.getProperty("autoMinimize", "true").trim());
        } catch (Throwable ignored) {
        }
    }

    // ===== Win32（FFM）=====

    private static volatile boolean nativeBroken = false;

    private static final class Win {
        static Linker linker;
        static Arena arena;
        static SymbolLookup user32;
        static SymbolLookup kernel32;
        static MethodHandle getForegroundWindow;
        static MethodHandle getWindowTextW;
        static MethodHandle getClassNameW;
        static MethodHandle getWindowRect;
        static MethodHandle getWindowThreadProcessId;
        static MethodHandle isIconic;
        static MethodHandle isZoomed;
        static MethodHandle getAncestor;
        static MethodHandle showWindow;
        static MethodHandle openProcess;
        static MethodHandle queryFullProcessImageNameW;
        static MethodHandle closeHandle;
        static MethodHandle getAsyncKeyState;

        static synchronized boolean init() {
            if (linker != null) return true;
            try {
                Linker l = Linker.nativeLinker();
                Arena a = Arena.ofShared();
                SymbolLookup u32 = SymbolLookup.libraryLookup("user32", a);
                SymbolLookup k32 = SymbolLookup.libraryLookup("kernel32", a);
                getForegroundWindow = l.downcallHandle(u32.find("GetForegroundWindow").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.JAVA_LONG));
                getWindowTextW = l.downcallHandle(u32.find("GetWindowTextW").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG,
                                ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
                getClassNameW = l.downcallHandle(u32.find("GetClassNameW").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG,
                                ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
                getWindowRect = l.downcallHandle(u32.find("GetWindowRect").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));
                getWindowThreadProcessId = l.downcallHandle(u32.find("GetWindowThreadProcessId").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));
                isIconic = l.downcallHandle(u32.find("IsIconic").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG));
                isZoomed = l.downcallHandle(u32.find("IsZoomed").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG));
                getAncestor = l.downcallHandle(u32.find("GetAncestor").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT));
                showWindow = l.downcallHandle(u32.find("ShowWindow").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT));
                openProcess = l.downcallHandle(k32.find("OpenProcess").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT,
                                ValueLayout.JAVA_INT, ValueLayout.JAVA_INT));
                queryFullProcessImageNameW = l.downcallHandle(k32.find("QueryFullProcessImageNameW").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG,
                                ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
                closeHandle = l.downcallHandle(k32.find("CloseHandle").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG));
                getAsyncKeyState = l.downcallHandle(u32.find("GetAsyncKeyState").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.JAVA_SHORT, ValueLayout.JAVA_INT));
                linker = l;
                arena = a;
                user32 = u32;
                kernel32 = k32;
                return true;
            } catch (Throwable t) {
                nativeBroken = true;
                return false;
            }
        }
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }

    private static boolean ready() {
        if (nativeBroken) return false;
        return isWindows() && Win.init();
    }

    private static long getForegroundWindow() {
        if (!ready()) return 0L;
        try {
            return (long) Win.getForegroundWindow.invoke();
        } catch (Throwable t) {
            return 0L;
        }
    }

    private static int pidOfWindow(long hwnd) {
        if (!ready()) return 0;
        try (Arena a = Arena.ofConfined()) {
            MemorySegment buf = a.allocate(ValueLayout.JAVA_INT, 1);
            int tid = (int) Win.getWindowThreadProcessId.invoke(hwnd, buf);
            if (tid == 0) return 0;
            return buf.get(ValueLayout.JAVA_INT, 0L);
        } catch (Throwable t) {
            return 0;
        }
    }

    private static long myPid() {
        return ProcessHandle.current().pid();
    }

    private static String windowTitle(long hwnd) {
        if (!ready()) return "";
        try (Arena a = Arena.ofConfined()) {
            int cap = 1024;
            MemorySegment buf = a.allocate(cap * 2L);
            int n = (int) Win.getWindowTextW.invoke(hwnd, buf, cap);
            return n <= 0 ? "" : readWide(buf, n);
        } catch (Throwable t) {
            return "";
        }
    }

    private static String className(long hwnd) {
        if (!ready()) return "";
        try (Arena a = Arena.ofConfined()) {
            int cap = 512;
            MemorySegment buf = a.allocate(cap * 2L);
            int n = (int) Win.getClassNameW.invoke(hwnd, buf, cap);
            return n <= 0 ? "" : readWide(buf, n);
        } catch (Throwable t) {
            return "";
        }
    }

    /** 读取 UTF-16LE 宽字符（length 为字符数）。 */
    private static String readWide(MemorySegment seg, int length) {
        StringBuilder sb = new StringBuilder(Math.max(0, length));
        for (int i = 0; i < length; i++) {
            short c = seg.get(ValueLayout.JAVA_SHORT, i * 2L);
            if (c == 0) break;
            sb.append((char) c);
        }
        return sb.toString();
    }

    private static int[] windowRect(long hwnd) {
        if (!ready()) return null;
        try (Arena a = Arena.ofConfined()) {
            MemorySegment r = a.allocate(ValueLayout.JAVA_INT, 4);
            int ok = (int) Win.getWindowRect.invoke(hwnd, r);
            if (ok == 0) return null;
            int left = r.get(ValueLayout.JAVA_INT, 0L);
            int top = r.get(ValueLayout.JAVA_INT, 4L);
            int right = r.get(ValueLayout.JAVA_INT, 8L);
            int bottom = r.get(ValueLayout.JAVA_INT, 12L);
            return new int[]{left, top, right - left, bottom - top};
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean isMinimized(long hwnd) {
        if (!ready()) return false;
        try {
            return ((int) Win.isIconic.invoke(hwnd)) != 0;
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean isMaximized(long hwnd) {
        if (!ready()) return false;
        try {
            return ((int) Win.isZoomed.invoke(hwnd)) != 0;
        } catch (Throwable t) {
            return false;
        }
    }

    private static void showMinimize(long hwnd) {
        if (!ready() || hwnd == 0L) return;
        try {
            Win.showWindow.invoke(hwnd, SW_MINIMIZE);
        } catch (Throwable ignored) {
        }
    }

    private static void showRestore(long hwnd) {
        if (!ready() || hwnd == 0L) return;
        try {
            Win.showWindow.invoke(hwnd, SW_RESTORE);
        } catch (Throwable ignored) {
        }
    }

    private static String processName(int pid) {
        if (!ready() || pid <= 0) return "";
        long handle = 0L;
        try (Arena a = Arena.ofConfined()) {
            handle = (long) Win.openProcess.invoke(PROCESS_QUERY_LIMITED_INFORMATION, 0, pid);
            if (handle == 0L) return "";
            int cap = 1024;
            MemorySegment buf = a.allocate(cap * 2L);
            MemorySegment size = a.allocate(ValueLayout.JAVA_INT, 1);
            size.set(ValueLayout.JAVA_INT, 0L, cap);
            int ok = (int) Win.queryFullProcessImageNameW.invoke(handle, 0, buf, size);
            if (ok == 0) return "";
            int n = size.get(ValueLayout.JAVA_INT, 0L);
            String full = readWide(buf, Math.min(n, cap));
            int slash = Math.max(full.lastIndexOf('\\'), full.lastIndexOf('/'));
            return slash >= 0 ? full.substring(slash + 1) : full;
        } catch (Throwable t) {
            return "";
        } finally {
            if (handle != 0L) {
                try {
                    Win.closeHandle.invoke(handle);
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
