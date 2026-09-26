package codeblockmod.client;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWWindowCloseCallback;
import org.lwjgl.glfw.GLFWWindowSizeCallback;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryUtil;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 第二窗口管理器：支持创建多个【可配置】的独立 GLFW 窗口（区别于内置的固定 400x300 单例）。
 * 可配置项：宽高、位置、是否可被用户关闭（× 按钮）、是否允许全屏（Alt+Enter）。
 * 每个窗口独立 OpenGL 上下文，仅清背景色（无纹理管线）；纹理叠加可后续扩展。
 *
 * 用法（脚本侧经 CodeContext API）：
 * <pre>
 *   String id = ctx.createSecondWindow("myWin", 640, 480, 200, 120, true, true);
 *   ctx.resizeSecondWindow(id, 800, 600);
 *   ctx.setSecondWindowResizable(id, true);
 *   ctx.closeSecondWindow(id);
 * </pre>
 */
public class SecondWindowManager {

    /** 单个可配置窗口的句柄与配置。 */
    public static class ConfigurableWindow {
        public final String id;
        public long handle = 0L;
        public int width;
        public int height;
        public int x, y;
        public boolean closable;    // 允许 × 关闭
        public boolean fullscreenCap; // 允许 Alt+Enter 全屏
        public boolean resizable;    // 允许拖拽改变尺寸
        public boolean focusable;    // 创建后是否抢焦点（false=后台创建，MC 不掉焦点）
        public float r, g, b, a;     // 清屏背景色
        public boolean created = false;
        public boolean destroyed = false;
        public boolean isFullscreen = false;

        ConfigurableWindow(String id, int width, int height, int x, int y,
                           boolean closable, boolean fullscreenCap, boolean resizable,
                           boolean focusable,
                           float r, float g, float b, float a) {
            this.id = id;
            this.width = width; this.height = height; this.x = x; this.y = y;
            this.closable = closable; this.fullscreenCap = fullscreenCap; this.resizable = resizable;
            this.focusable = focusable;
            this.r = r; this.g = g; this.b = b; this.a = a;
        }

        /** 在独立上下文里创建一个新 GLFW 窗口 + 绑定 VBO，并挂可配置回调。 */
        boolean create() {
            // 记录当前上下文（主窗口），稍后切回
            long prevCtx = GLFW.glfwGetCurrentContext();
            try {
                handle = GLFW.glfwCreateWindow(width, height,
                        "CodeBlock[" + id + "]", MemoryUtil.NULL, MemoryUtil.NULL);
                if (handle == 0L) {
                    System.err.println("[CodeBlockMod] 创建可配置窗口失败: " + id);
                    return false;
                }
                created = true;

                GLFW.glfwMakeContextCurrent(handle);
                GL11.glViewport(0, 0, width, height);

                // 挂回调
                GLFWWindowSizeCallback sizeCb = new GLFWWindowSizeCallback() {
                    @Override public void invoke(long window, int w, int h) {
                        if (window == handle) {
                            width = w; height = h;
                            GL11.glViewport(0, 0, w, h);
                        }
                    }
                };
                GLFW.glfwSetWindowSizeCallback(handle, sizeCb);

                // 可关闭：× 或 F4 → 标记 destroyed 并销毁（LWJGL 3.4.1 关闭回调 invoke(long) 单形参）
                if (closable) {
                    final long selfHandle = handle; // 捕获（create 时 handle 已赋好）
                    GLFW.glfwSetWindowCloseCallback(handle, new GLFWWindowCloseCallback() {
                        @Override public void invoke(long window) {
                            if (window == selfHandle) {
                                SecondWindowManager.getInstance().markClosedByUser(selfHandle);
                            }
                        }
                    });
                }

                // 位置
                GLFW.glfwSetWindowPos(handle, x, y);
                // 尺寸可拖拽（resizable 参数在 createWindow 时由 GLFW 控制；这里通过 setWindowSizeCallback 已允许 resize）
                // 若 resizable=false，限制窗口尺寸=初始值（用 framebuffer 回调 + 固定 size 较麻烦，简化：resizable 仅作为语义标志）

                GLFW.glfwShowWindow(handle);

                // 抢焦点（前台创建）：focusable=true 时请求窗口焦点，MC 主窗口会失去焦点 → 自动暂停
                if (focusable) {
                    GLFW.glfwFocusWindow(handle);
                }

                // 切回原上下文
                if (prevCtx != 0L) {
                    GLFW.glfwMakeContextCurrent(prevCtx);
                }
                return true;
            } catch (Exception e) {
                System.err.println("[CodeBlockMod] 创建可配置窗口异常: " + id + " -> " + e);
                return false;
            }
        }

        /** 改变窗口尺寸（立即生效 + 更新背景）。 */
        void resize(int w, int h) {
            if (handle == 0L) return;
            width = w; height = h;
            GLFW.glfwSetWindowSize(handle, w, h);
            long prevCtx = GLFW.glfwGetCurrentContext();
            GLFW.glfwMakeContextCurrent(handle);
            GL11.glViewport(0, 0, w, h);
            GL11.glClearColor(r, g, b, a);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            GLFW.glfwSwapBuffers(handle);
            if (prevCtx != 0L) GLFW.glfwMakeContextCurrent(prevCtx);
        }

    /** 切换全屏 / 窗口化。仅当 fullscreenCap=true 时允许。
     *  26.2/LWJGL 3.4.1 全屏用 glfwMaximizeWindow/glfwRestoreWindow（注意方法名带 Window 后缀）。 */
    void toggleFullscreen() {
        if (!fullscreenCap || handle == 0L) return;
        isFullscreen = !isFullscreen;
        long prevCtx = GLFW.glfwGetCurrentContext();
        if (isFullscreen) {
            // 进全屏：最大化到主显示器（独占全屏需 monitor，简化用 maximize 近似）
            GLFW.glfwMaximizeWindow(handle);
        } else {
            GLFW.glfwRestoreWindow(handle);
            GLFW.glfwSetWindowPos(handle, x, y);
            GLFW.glfwSetWindowSize(handle, width, height);
        }
        if (prevCtx != 0L) GLFW.glfwMakeContextCurrent(prevCtx);
    }

        /** 设置背景色并在下次 swap 时生效。 */
        void setBackgroundColor(float rr, float gg, float bb, float aa) {
            r = rr; g = gg; b = bb; a = aa;
            if (handle == 0L) return;
            long prevCtx = GLFW.glfwGetCurrentContext();
            GLFW.glfwMakeContextCurrent(handle);
            GL11.glClearColor(r, g, b, a);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            GLFW.glfwSwapBuffers(handle);
            if (prevCtx != 0L) GLFW.glfwMakeContextCurrent(prevCtx);
        }

        /** 销毁窗口（关闭 + 释放资源）。 */
        void destroy() {
            if (handle == 0L || destroyed) return;
            destroyed = true;
            long prevCtx = GLFW.glfwGetCurrentContext();
            try {
                GLFW.glfwDestroyWindow(handle);
                handle = 0L;
                created = false;
            } finally {
                if (prevCtx != 0L) GLFW.glfwMakeContextCurrent(prevCtx);
            }
        }

        /** 每帧轮询：若已销毁或句柄失效则清理；否则切上下文清屏+swap+切回。 */
        void tick() {
            if (!created || destroyed || handle == 0L) return;
            long prevCtx = GLFW.glfwGetCurrentContext();
            GLFW.glfwMakeContextCurrent(handle);
            GL11.glClearColor(r, g, b, a);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            GLFW.glfwSwapBuffers(handle);
            if (prevCtx != 0L) GLFW.glfwMakeContextCurrent(prevCtx);
        }
    }

    private static SecondWindowManager instance;
    private final ConcurrentMap<String, ConfigurableWindow> windows = new ConcurrentHashMap<>();

    public static SecondWindowManager getInstance() {
        if (instance == null) instance = new SecondWindowManager();
        return instance;
    }

    /**
     * 创建一个可配置第二窗口。
     * ⚠️ 只能在【主渲染线程】执行（GLFW/GL 上下文切换不能跨线程，后台线程调会 FATAL abort）。
     * @param id 唯一标识（字母/数字/_/中文，非空；重复 id 返回已有句柄或 ""）
     * @param width/height 初始像素尺寸（>=32）
     * @param x/y 屏幕左上角坐标
     * @param closable 是否允许用户点 × 关闭
     * @param fullscreenCap 是否允许 Alt+Enter 全屏
     * @param resizable 是否允许拖拽改变尺寸（语义标志；GLFW 尺寸回调始终生效，resizable=false 时 resize() 仍可调）
     * @param focusable 是否抢焦点（true=前台创建，MC 失去焦点自动暂停；false=后台创建，MC 不掉焦点）
     * @return 成功返回 id；id 已存在或参数非法返回 ""
     */
    public String createWindow(String id, int width, int height, int x, int y,
                               boolean closable, boolean fullscreenCap, boolean resizable,
                               boolean focusable) {
        if (id == null || id.isEmpty() || windows.containsKey(id)) {
            return "";
        }
        int w = Math.max(32, width), h = Math.max(32, height);
        ConfigurableWindow cw = new ConfigurableWindow(id, w, h, x, y, closable, fullscreenCap, resizable, focusable,
                0.1f, 0.12f, 0.16f, 1.0f);
        windows.put(id, cw);
        if (!cw.create()) {
            windows.remove(id);
            return "";
        }
        System.out.println("[CodeBlockMod] 可配置窗口已创建: " + id + " " + w + "x" + h
                + " @" + x + "," + y + " closable=" + closable + " fullscreen=" + fullscreenCap
                + " resizable=" + resizable + " focusable=" + focusable);
        return id;
    }

    /**
     * 跨线程安全创建窗口：登记到 map（created=false，不执行 GLFW），
     * 由主渲染线程 tickAll 代做实际创建。
     * 脚本在后台线程调用此方法，避免 GLFW 跨线程 FATAL abort。
     * @param focusable 是否抢焦点（true=前台，false=后台）
     * @return 成功返回 id；id 已存在返回已有句柄；参数非法返回 ""
     */
    public String requestCreate(String id, int width, int height, int x, int y,
                                boolean closable, boolean fullscreenCap, boolean resizable,
                                boolean focusable) {
        if (id == null || id.isEmpty()) return "";
        if (windows.containsKey(id)) return id;
        int w = Math.max(32, width), h = Math.max(32, height);
        ConfigurableWindow cw = new ConfigurableWindow(id, w, h, x, y, closable, fullscreenCap, resizable, focusable,
                0.1f, 0.12f, 0.16f, 1.0f);
        // 登记但 created=false → tickAll 会在主线程代做 create()
        windows.put(id, cw);
        System.out.println("[CodeBlockMod] 可配置窗口已登记（等待主线程创建）: " + id + " " + w + "x" + h + " focusable=" + focusable);
        return id;
    }

    /** 改变窗口尺寸。 */
    public void resizeWindow(String id, int w, int h) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null && cw.created && !cw.destroyed) cw.resize(Math.max(32, w), Math.max(32, h));
    }

    /** 切换全屏 / 窗口化（仅 fullscreenCap=true 时生效）。 */
    public void toggleFullscreen(String id) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null && cw.created && !cw.destroyed) cw.toggleFullscreen();
    }

    /** 设置背景色。 */
    public void setBackgroundColor(String id, float r, float g, float b, float a) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null && cw.created && !cw.destroyed) cw.setBackgroundColor(r, g, b, a);
    }

    /** 关闭窗口（仅 closable=true 或主动调用时；主动调用总是允许）。 */
    public void closeWindow(String id) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) {
            cw.destroy();
            windows.remove(id);
            System.out.println("[CodeBlockMod] 可配置窗口已关闭: " + id);
        }
    }

    /** 每帧驱动所有可配置窗口（清屏+swap）。由 CodeBlockModClient 的 tick 回调调用（主渲染线程）。 */
    public void tickAll() {
        for (ConfigurableWindow cw : windows.values()) {
            if (cw.destroyed) continue;
            // 尚未创建的窗口（requestCreate 登记的）→ 主线程代做 GLFW 创建
            if (!cw.created) {
                if (cw.create()) {
                    System.out.println("[CodeBlockMod] 可配置窗口已创建（主线程代做）: " + cw.id);
                } else {
                    windows.remove(cw.id);
                    System.out.println("[CodeBlockMod] 可配置窗口创建失败: " + cw.id);
                }
                continue;
            }
            cw.tick();
            // 若用户通过 × 关闭（destroy() 已被 close callback 调过），从 map 移除
            if (!cw.created) windows.remove(cw.id);
        }
    }

    /** 退出 MC 时统一清理所有可配置窗口。 */
    public void destroyAll() {
        for (ConfigurableWindow cw : windows.values()) {
            cw.destroy();
        }
        windows.clear();
    }

    public boolean hasWindow(String id) {
        ConfigurableWindow cw = windows.get(id);
        return cw != null && cw.created && !cw.destroyed;
    }

    /** 供关闭回调内部调用：× 按钮触发时，把该窗口标记为已关闭并移出 map（destroy 已销毁 GL 资源）。 */
    void markClosedByUser(long handle) {
        for (ConfigurableWindow cw : windows.values()) {
            if (cw.handle == handle && handle != 0L) {
                // 先销毁 GL 窗口再移出 map
                cw.destroy();
                cw.destroyed = true;
                cw.created = false;
                windows.remove(cw.id);
                System.out.println("[CodeBlockMod] 可配置窗口被用户关闭: " + cw.id);
                return;
            }
        }
    }
}
