package codeblockmod.client;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWWindowCloseCallback;
import org.lwjgl.glfw.GLFWWindowSizeCallback;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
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

    /** V3.29 阶段二实验开关：-Dcodeblock.mirrorshare=true 时小窗口与主窗口共享 GL 上下文，
     *  screen 镜像走 GPU 直拷（glBlitFramebuffer）零 CPU 读回。默认关闭（历史 AMD 驱动多上下文问题），
     *  不可用时自动回落 PBO/同步截图路径。 */
    static final boolean MIRROR_SHARE_FLAG = Boolean.getBoolean("codeblock.mirrorshare");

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
        // 窗口内显示的文字（支持 § 颜色码，如 §c红 §a绿 §b青 §7灰 §l粗体）
        public volatile String text = "";
        public volatile boolean textDirty = false; // 文字/字体/位置任一变了需重建文字纹理
        // 文字样式：字体大小(像素高)、九宫格位置、基础色(0xAARRGGBB)
        public volatile int textFontSize = 24;       // 字体高（px），默认 24
        public volatile int textAnchorX = 0;         // 水平：0=左 1=中 2=右
        public volatile int textAnchorY = 0;         // 垂直：0=上 1=中 2=下
        public volatile int textBaseColor = 0xFFFFFFFF; // 未写 § 码时的基础颜色
        // 数字坐标定位（task #47：文字位置可填数字做动效，从 0,0 → 10,10）
        public volatile int textPosX = -1;           // -1=跟随九宫格；>=0=按像素坐标
        public volatile int textPosY = -1;
        public volatile boolean textPosUsed = false; // 最近一次是否用过坐标定位
        // 文字渲染管线 GL 资源（独立上下文，本窗口专属）
        int textTex = 0;       // 文字 RGBA 纹理 id
        int textVao = 0;      // 全屏四边形 VAO
        int textVbo = 0;      // 全屏四边形 VBO
        int textShader = 0;   // 全屏四边形 shader program（文字与画面镜像共用）
        int textTexW = 0, textTexH = 0; // 文字纹理实际尺寸

        // ===== 主画面镜像（“复刻界面”显示源）=====
        // displaySource：""=纯背景+文字（默认）；"screen"=实时镜像主窗口画面（含任意界面/模组GUI）。
        // 机制：主画面每帧由 MC 完整渲染（3D世界+当前Screen/GUI层叠加），
        // Screenshot.takeScreenshot 把它读回 CPU → 缩放到窗口尺寸 → 上传本窗口纹理铺满。
        // 因为任何界面（原版/模组）都画在主画面上，所以镜像=任意界面都能复刻。
        volatile String displaySource = "";
        int imgTex = 0;              // 主画面镜像 RGBA 纹理 id
        int imgTexW = 0, imgTexH = 0; // 已上传镜像尺寸（窗口 resize 后自动重建）
        int screenFrameCounter = 0;  // 节流计数：每 screenInterval 帧抓一帧
        volatile int screenInterval = 10; // 每多少帧抓一次主画面（1=每帧，越大越越省钱），默认 10

        // ===== V3.29 阶段一：screen 镜像 PBO 异步读回（默认启用）=====
        // 与 GlCommandEncoder.copyTextureToBuffer 同构（官方读回路径）：自建只读 FBO attach 主 RT 颜色纹理
        // → glReadPixels 写入 GL_PIXEL_PACK_BUFFER（双 PBO 交替）→ fence 完成后下 tick map 拷贝 → 窗口 ctx 上传。
        // 相比旧 Screenshot.takeScreenshot：免 NativeImage 分配与逐像素 int→byte 转换循环，readPixels 不再同步阻塞。
        // 行序：glReadPixels 行 0 = 画面底部（GL 原序）→ 不翻转直接上传，与 drawQuad UV(0,0)=窗口底部匹配 → 正立。
        // （旧 takeScreenshot 产物 NativeImage 行 0=画面顶部且 screen 路径未翻转，理论上倒立；PBO 路径顺便修正。）
        final int[] pboIds = new int[2];  // 双 PBO（主 context 对象）
        int pboWriteIdx = 0;             // 下一次 readPixels 写入的下标
        boolean pboPending = false;      // 有已发起未消费的读回（数据在 pboIds[pboWriteIdx^1]）
        long pboFence = 0;               // 读回命令的 fence（0=无）
        int pboAllocW = 0, pboAllocH = 0; // PBO 分配尺寸（跟随主画面，变了重建）
        int pboReadFbo = 0;              // 只读 FBO（主 context 对象，attach 主 RT 颜色纹理）
        java.nio.ByteBuffer pboStage = null; // 消费暂存（窗口 ctx 上传源，尺寸=分配尺寸）
        int pboStageW = 0, pboStageH = 0;
        boolean pboStageReady = false;   // stage 有一帧完整数据待上传
        boolean pboBroken = false;       // PBO 路径不可用（attach 失败/异常）→ 永久回退同步截图
        boolean pboModeLogged = false;   // 模式日志只打一次

        // ===== V3.29 阶段二：share context 零拷贝（-Dcodeblock.mirrorshare=true）=====
        boolean createdShared = false;   // 本窗口是否以共享上下文创建
        int shareTex = 0;                // 镜像纹理（窗口 context 对象，GPU blit 目标）
        int shareTexW = 0, shareTexH = 0;
        int shareReadFbo = 0, shareDrawFbo = 0; // blit 用 FBO（窗口 context 对象）
        boolean shareBroken = false;     // share 路径不可用 → 回落 PBO/同步截图
        boolean shareModeLogged = false;

        // 主线程代做标志：脚本在后台线程调用 close/move 时只设标志，主线程 tickAll 代做 GLFW（防跨线程 FATAL/静默失败）
        volatile boolean pendingDestroy = false;  // 待销毁（主线程 tickAll 代做 destroy+remove）
        volatile int pendingMoveX = -999, pendingMoveY = -999;  // 待移动（-999=无待办）

        /** 设置显示源+抓帧间隔：""=纯背景+文字；"screen"=实时镜像主画面；"snapshot"=抓一帧后定格。 */
        void setSource(String src, int interval) {
            this.displaySource = (src == null) ? "" : src;
            this.screenInterval = interval > 0 ? interval : 10;
        }

        /** 请求销毁（主线程代做）。跨线程安全：只设标志。 */
        void requestDestroy() { this.pendingDestroy = true; }

        /** 请求移动到 (x,y)（主线程代做 glfwSetWindowPos）。跨线程安全：只设数值。 */
        void requestMove(int x, int y) { this.pendingMoveX = x; this.pendingMoveY = y; }

        /** 清屏：清掉窗口内所有显示内容（文字 + 画面镜像），恢复纯背景色；窗口本身不关闭。跨线程安全。 */
        void clearContent() {
            setText("");
            this.displaySource = "";
        }

        /** 设置要显示的文字（跨线程安全：只改数值+标志，不碰 GL；GL 上传在主线程 tick 做）。
         *  防抖：文本相同则不标脏，避免 while(true) 每帧调用导致文字纹理疯狂重建堵死主线程。 */
        void setText(String s) {
            String newText = (s == null) ? "" : s;
            if (newText.equals(this.text)) {
                return; // 文本相同，不重建纹理
            }
            this.text = newText;
            this.textDirty = true;
        }

        /** 完整设置文字显示：文字 + 大小 + 九宫格位置 + 基础色 + 数字坐标位置 + § 码仍可覆盖基础色。
         *  fontSize=-2 特殊值=自动字号（跟窗口尺寸：窗口高/12，窗口越大字越大）；其余 clamp 到 >=8。
         *  防抖：所有参数与当前相同则跳过，避免 while(true) 高频调用导致每帧重建纹理堵主线程。 */
        void setTextEx(String s, int fontSize, int anchorX, int anchorY, int baseColor, int posX, int posY) {
            String newText = (s == null) ? "" : s;
            int newFontSize = (fontSize == -2) ? -2 : Math.max(8, fontSize);
            int newAnchorX = Math.max(0, Math.min(2, anchorX));
            int newAnchorY = Math.max(0, Math.min(2, anchorY));
            if (newText.equals(this.text) && newFontSize == this.textFontSize
                    && newAnchorX == this.textAnchorX && newAnchorY == this.textAnchorY
                    && baseColor == this.textBaseColor && posX == this.textPosX && posY == this.textPosY) {
                return; // 全部参数相同，不重建纹理
            }
            this.text = newText;
            this.textFontSize = newFontSize;
            this.textAnchorX = newAnchorX;
            this.textAnchorY = newAnchorY;
            this.textBaseColor = baseColor;
            this.textPosX = posX;
            this.textPosY = posY;
            this.textPosUsed = (posX >= 0 || posY >= 0);
            this.textDirty = true;
        }

        /** 只改文字位置（px/py 坐标），保留其他样式。-1 表示跟随九宫格。 */
        void setTextPos(int posX, int posY) {
            this.textPosX = posX;
            this.textPosY = posY;
            this.textPosUsed = (posX >= 0 || posY >= 0);
            this.textDirty = true;
        }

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
                // 创建前设 hint：默认后台模式 → 显示时不抢焦点、初始不获焦点
                if (!focusable) {
                    GLFW.glfwWindowHint(GLFW.GLFW_FOCUS_ON_SHOW, GLFW.GLFW_FALSE);
                    GLFW.glfwWindowHint(GLFW.GLFW_FOCUSED, GLFW.GLFW_FALSE);
                }
                // share 参数：
                //  - 默认 NULL（不共享上下文）：共享后 GL 对象 ID 命名空间统一，
                //    早期曾因误删/覆盖 MC 纹理与 shader 导致 F3 绿色描边、渲染乱码等污染怪象，
                //    加上 AMD 多上下文驱动问题，宁可走 CPU 读回。
                //  - -Dcodeblock.mirrorshare=true（V3.29 实验）：传主窗口 handle 共享，
                //    screen 镜像走 glBlitFramebuffer GPU 直拷零读回；attach 失败自动回落。
                long share = MemoryUtil.NULL;
                if (MIRROR_SHARE_FLAG) {
                    try {
                        net.minecraft.client.Minecraft mc0 = net.minecraft.client.Minecraft.getInstance();
                        if (mc0 != null && mc0.getWindow() != null && mc0.getWindow().handle() != 0L) {
                            share = mc0.getWindow().handle();
                        }
                    } catch (Throwable ignored) {}
                }
                handle = GLFW.glfwCreateWindow(width, height,
                        windowTitle(id), share, MemoryUtil.NULL);
                if (handle == 0L) {
                    System.err.println("[CodeBlockMod] 创建可配置窗口失败: " + id);
                    return false;
                }
                created = true;
                createdShared = (share != MemoryUtil.NULL);
                if (createdShared) {
                    System.out.println("[CodeBlockMod] 窗口以共享上下文创建（mirrorshare 实验模式）: " + id);
                }

                GLFW.glfwMakeContextCurrent(handle);
                GL11.glViewport(0, 0, width, height);

                // 兜底：创建后显式设置焦点属性（对已存在的窗口同样生效）
                if (!focusable) {
                    GLFW.glfwSetWindowAttrib(handle, GLFW.GLFW_FOCUS_ON_SHOW, GLFW.GLFW_FALSE);
                    GLFW.glfwSetWindowAttrib(handle, GLFW.GLFW_FOCUSED, GLFW.GLFW_FALSE);
                }

                // 挂回调（注意：回调在主线程 poll 时执行，此时 current context 是主窗口——
                // 这里只更新尺寸字段，绝不能调 GL（会设到主窗口 context）。
                // 小窗口 context 的 viewport 由 tick() 每帧按最新字段同步）
                GLFWWindowSizeCallback sizeCb = new GLFWWindowSizeCallback() {
                    @Override public void invoke(long window, int w, int h) {
                        if (window == handle) {
                            width = w; height = h;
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

                // 切回原上下文 + 修复 viewport 污染（create 时在主 context 设过 viewport）
                if (prevCtx != 0L) {
                    GLFW.glfwMakeContextCurrent(prevCtx);
                    int[] mw = new int[1], mh = new int[1];
                    GLFW.glfwGetFramebufferSize(prevCtx, mw, mh);
                    GL11.glViewport(0, 0, mw[0], mh[0]);
                    // (LWJGL 3.4.1 未暴露 GL_FRAMEBUFFER 常量，FBO 解绑跳过)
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
            if (prevCtx != 0L) {
                GLFW.glfwMakeContextCurrent(prevCtx);
                // 修复 viewport 污染：切回主 context 后恢复主窗口 viewport，解绑 FBO
                int[] mw = new int[1], mh = new int[1];
                GLFW.glfwGetFramebufferSize(prevCtx, mw, mh);
                GL11.glViewport(0, 0, mw[0], mh[0]);
                    // (LWJGL 3.4.1 未暴露 GL_FRAMEBUFFER 常量，FBO 解绑跳过)
            }
        }

    /** 切换全屏 / 窗口化。仅当 fullscreenCap=true 时允许。
     *  26.2/LWJGL 3.4.1 全屏用 glfwMaximizeWindow/glfwRestoreWindow（注意方法名带 Window 后缀）。 */
    void toggleFullscreen() {
        if (!fullscreenCap || handle == 0L) return;
        isFullscreen = !isFullscreen;
        long prevCtx = GLFW.glfwGetCurrentContext();
        if (isFullscreen) {
            GLFW.glfwMaximizeWindow(handle);
        } else {
            GLFW.glfwRestoreWindow(handle);
            GLFW.glfwSetWindowPos(handle, x, y);
            GLFW.glfwSetWindowSize(handle, width, height);
        }
        if (prevCtx != 0L) {
            GLFW.glfwMakeContextCurrent(prevCtx);
            // 修复 viewport 污染：恢复主窗口 viewport + 解绑 FBO
            int[] mw = new int[1], mh = new int[1];
            GLFW.glfwGetFramebufferSize(prevCtx, mw, mh);
            GL11.glViewport(0, 0, mw[0], mh[0]);
                    // (LWJGL 3.4.1 未暴露 GL_FRAMEBUFFER 常量，FBO 解绑跳过)
        }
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
            if (prevCtx != 0L) {
                GLFW.glfwMakeContextCurrent(prevCtx);
                // 修复 viewport 污染
                int[] mw = new int[1], mh = new int[1];
                GLFW.glfwGetFramebufferSize(prevCtx, mw, mh);
                GL11.glViewport(0, 0, mw[0], mh[0]);
                    // (LWJGL 3.4.1 未暴露 GL_FRAMEBUFFER 常量，FBO 解绑跳过)
            }
        }

        /** 销毁窗口（关闭 + 释放资源）。GL 资源必须在【所属上下文】里删：
         *  文字/镜像/管线对象属本窗口 context；PBO 读回对象属主 context（releasePboResources 自管）。
         *  ⚠️ V3.29 修复旧 bug：旧代码切到 prevCtx（通常是主 ctx）删窗口资源——在主 ctx 里删别的
         *  context 的纹理 id 会误删主 ctx 同 id 的无关对象（偶发误删 MC 纹理的根源之一），
         *  现改为强制切本窗口 context 删自己的资源。 */
        void destroy() {
            if (handle == 0L || destroyed) return;
            destroyed = true;
            // PBO/fence 属主 context，先释放（方法内部自管上下文切换）
            releasePboResources();
            long selfHandle = handle;
            long prevCtx = GLFW.glfwGetCurrentContext();
            try {
                GLFW.glfwMakeContextCurrent(selfHandle);
                if (textTex != 0) { GL11.glDeleteTextures(textTex); textTex = 0; }
                if (imgTex != 0) { GL11.glDeleteTextures(imgTex); imgTex = 0; }
                releaseShareResources();
                if (textVao != 0) { GL30.glDeleteVertexArrays(textVao); textVao = 0; }
                if (textVbo != 0) { GL15.glDeleteBuffers(textVbo); textVbo = 0; }
                if (textShader != 0) { GL20.glDeleteProgram(textShader); textShader = 0; }
            } finally {
                GLFW.glfwDestroyWindow(selfHandle);
                handle = 0L;
                created = false;
                if (prevCtx != 0L && prevCtx != selfHandle) {
                    GLFW.glfwMakeContextCurrent(prevCtx);
                    // 修复 viewport 污染：恢复主窗口 viewport，解绑 FBO
                    int[] mw = new int[1], mh = new int[1];
                    GLFW.glfwGetFramebufferSize(prevCtx, mw, mh);
                    GL11.glViewport(0, 0, mw[0], mh[0]);
                    // (LWJGL 3.4.1 未暴露 GL_FRAMEBUFFER 常量，FBO 解绑跳过)
                }
            }
        }

        /** 每帧轮询：若已销毁或句柄失效则清理；否则切上下文清屏+渲染镜像+文字+swap+切回。 */
        void tick() {
            if (!created || destroyed || handle == 0L) return;
            long prevCtx = GLFW.glfwGetCurrentContext();
            GLFW.glfwMakeContextCurrent(handle);
            try {
                // ⚠️ 每帧同步 viewport 到当前窗口尺寸：viewport 是 context 状态，resize 回调无法设到本 context
                //（回调时 current 是主窗口），不同步会导致窗口拖大后内容卡在创建尺寸的 viewport 区域里，
                // 字相对窗口反向缩放（窗口大字占比小）。纹理尺寸=width×height，viewport 同步保证 1:1 显示。
                GL11.glViewport(0, 0, Math.max(1, width), Math.max(1, height));
                GL11.glClearColor(r, g, b, a);
                GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
                renderScreenMirror();   // 主画面镜像打底（displaySource="screen" 时）
                renderText();           // 文字叠加在上层
                GLFW.glfwSwapBuffers(handle);
            } finally {
                if (prevCtx != 0L) {
                    GLFW.glfwMakeContextCurrent(prevCtx);
                    // 修复 viewport/FBO 状态污染：viewport 是 context 状态，第二窗口改过会残留到主窗口。
                    // 切回主 context 后实时读主窗口 framebuffer 尺寸并恢复 viewport，解绑 FBO 到默认。
                    int[] mw = new int[1], mh = new int[1];
                    GLFW.glfwGetFramebufferSize(prevCtx, mw, mh);
                    GL11.glViewport(0, 0, mw[0], mh[0]);
                    // (LWJGL 3.4.1 未暴露 GL_FRAMEBUFFER 常量，FBO 解绑跳过)
                }
            }
        }

        /** 在本窗口的独立上下文里渲染文字（需已 makeContextCurrent）。文字/字体/位置/窗口尺寸任一变化时重建纹理。 */
        private void renderText() {
            String t = text == null ? "" : text;
            if (t.isEmpty()) {
                // 只释放文字纹理；VAO/VBO/shader 是与画面镜像共用的管线，不能在这里删
                if (textTex != 0) {
                    GL11.glDeleteTextures(textTex); textTex = 0;
                    textDirty = false;
                }
                return;
            }
            // 窗口尺寸变化 → 标脏重建（纹理=窗口尺寸，文字/字号跟随窗口缩放）
            String sizeKey = width + "x" + height;
            if (!sizeKey.equals(textDirtySize)) {
                textDirty = true;
            }
            if (textDirty || textTex == 0) {
                rebuildTextTexture(t);
                textDirty = false;
            }
            drawFullscreenQuad(textTex);
        }

        /** 用共享全屏四边形管线把一张 RGBA 纹理铺满窗口绘制（需已 makeContextCurrent）。 */
        private void drawFullscreenQuad(int texId) {
            drawQuad(texId, 1f, 1f);
        }

        /** letterbox 绘制：保持纹理宽高比、最大化居中显示（HUD 特写用，避免任意窗口比例下图标变形）。 */
        private void drawFittedQuad(int texId, int texW, int texH) {
            if (texId == 0 || texW <= 0 || texH <= 0) return;
            float winW = Math.max(1, width), winH = Math.max(1, height);
            float texAR = texW / (float) texH;
            float winAR = winW / winH;
            float hw, hh;   // NDC 半宽/半高（≤1）
            if (winAR > texAR) {
                hh = 1f; hw = texAR / winAR;   // 窗口更宽：上下顶满，左右留边
            } else {
                hw = 1f; hh = winAR / texAR;   // 窗口更高：左右顶满，上下留边
            }
            drawQuad(texId, hw, hh);
        }

        /** 绘制带纹理的 NDC 四边形（halfW/halfH=1 为铺满窗口）。
         *  每次重写 VBO 数据（GL_DYNAMIC_DRAW）：HUD letterbox 与文字铺满共用同一 VBO，靠每次写入保证不串。 */
        private void drawQuad(int texId, float halfW, float halfH) {
            if (texId == 0) return;
            ensureQuadPipeline();
            if (textShader == 0 || textVao == 0) return;
            // 写入本次 quad 数据（位置随 halfW/halfH 变化；UV 布局固定，配合纹理行序方向正确）
            float[] quad = {
                -halfW, -halfH, 0f, 0f,  // 左下：UV(0,0)
                 halfW, -halfH, 1f, 0f,  // 右下：UV(1,0)
                -halfW,  halfH, 0f, 1f,  // 左上：UV(0,1)
                 halfW,  halfH, 1f, 1f   // 右上：UV(1,1)
            };
            ByteBuffer qb = ByteBuffer.allocateDirect(quad.length * 4).order(ByteOrder.nativeOrder());
            for (float f : quad) qb.putFloat(f);
            qb.flip();
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, textVbo);
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, qb, GL15.GL_DYNAMIC_DRAW);
            GL20.glUseProgram(textShader);
            int uTex = GL20.glGetUniformLocation(textShader, "uTex");
            GL20.glUniform1i(uTex, 0);
            GL30.glBindVertexArray(textVao);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texId);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            // ⚠️ 顶点序（左下→右下→左上→右上）是 TRIANGLE_STRIP 序：三角形(左下,右下,左上)+(右下,左上,右上)=满铺。
            // 旧版误用 GL_TRIANGLE_FAN：只画(左下,右下,左上)+(左下,左上,右上)，漏画(右下,中心,右上)楔形——
            // HUD 特写实测表现为右侧 ~25% 黑三角（两条斜边交汇于宽度 50% 处的左向尖端，切掉饥饿条/快捷栏右端）
            GL11.glDrawArrays(GL11.GL_TRIANGLE_STRIP, 0, 4);
            GL30.glBindVertexArray(0);
            GL20.glUseProgram(0);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        }

        /** 确保全屏四边形渲染管线（shader+VAO+VBO）就绪，文字与画面镜像共用（需已 makeContextCurrent）。 */
        private void ensureQuadPipeline() {
            if (textShader != 0 && textVao != 0) return;
            // ⚠️ 必须声明 #version 330 core：MC 26.2 用 OpenGL 3.3 Core Profile，
            // 无 #version 时按 GLSL 110 解析，Core Profile 不支持 → layout(location=0) 静默编译失败
            String vs = "#version 330 core\n"
                    + "layout(location=0) in vec2 aPos; layout(location=1) in vec2 aUV; out vec2 vUV;\n"
                    + "void main(){ vUV=aUV; gl_Position=vec4(aPos,0.0,1.0); }";
            String fs = "#version 330 core\n"
                    + "in vec2 vUV; uniform sampler2D uTex; out vec4 frag;\n"
                    + "void main(){ frag=texture(uTex,vUV); }";
            int vsId = GL20.glCreateShader(GL20.GL_VERTEX_SHADER);
            GL20.glShaderSource(vsId, vs);
            GL20.glCompileShader(vsId);
            // 编译检查（失败时打日志，不再静默）
            if (GL20.glGetShaderi(vsId, GL20.GL_COMPILE_STATUS) == 0) {
                System.out.println("[CodeBlockMod] VS 编译失败: " + GL20.glGetShaderInfoLog(vsId, 512));
            }
            int fsId = GL20.glCreateShader(GL20.GL_FRAGMENT_SHADER);
            GL20.glShaderSource(fsId, fs);
            GL20.glCompileShader(fsId);
            if (GL20.glGetShaderi(fsId, GL20.GL_COMPILE_STATUS) == 0) {
                System.out.println("[CodeBlockMod] FS 编译失败: " + GL20.glGetShaderInfoLog(fsId, 512));
            }
            textShader = GL20.glCreateProgram();
            GL20.glAttachShader(textShader, vsId);
            GL20.glAttachShader(textShader, fsId);
            GL20.glLinkProgram(textShader);
            if (GL20.glGetProgrami(textShader, GL20.GL_LINK_STATUS) == 0) {
                System.out.println("[CodeBlockMod] Shader 链接失败: " + GL20.glGetProgramInfoLog(textShader, 512));
            }
            GL20.glDeleteShader(vsId);
            GL20.glDeleteShader(fsId);
            // VAO/VBO 全屏四边形（NDC -1..1 直接拉伸到整个窗口）
            // UV 布局 (x,y,u,v)：标准 UV，配合 rebuildTextTexture 里的像素 Y 翻转上传，方向正确
            textVao = GL30.glGenVertexArrays();
            GL30.glBindVertexArray(textVao);
            textVbo = GL15.glGenBuffers();
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, textVbo);
            float[] initQuad = {
                -1f, -1f, 0f, 0f,  // 左下：UV(0,0)
                 1f, -1f, 1f, 0f,  // 右下：UV(1,0)
                -1f,  1f, 0f, 1f,  // 左上：UV(0,1)
                 1f,  1f, 1f, 1f   // 右上：UV(1,1)
            };
            ByteBuffer qb = ByteBuffer.allocateDirect(initQuad.length * 4).order(ByteOrder.nativeOrder());
            for (float f : initQuad) qb.putFloat(f);
            qb.flip();
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, qb, GL15.GL_DYNAMIC_DRAW);
            GL20.glVertexAttribPointer(0, 2, GL11.GL_FLOAT, false, 16, 0);
            GL20.glEnableVertexAttribArray(0);
            GL20.glVertexAttribPointer(1, 2, GL11.GL_FLOAT, false, 16, 8);
            GL20.glEnableVertexAttribArray(1);
            GL30.glBindVertexArray(0);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        }

        /** 检测主窗口或本窗口是否正在被拖动（鼠标左键按下 + 窗口有焦点）。
         *  拖动窗口时 GLFW 会持续触发鼠标按键事件，用此状态暂停抓屏避免主线程阻塞。 */
        private boolean isAnyWindowBeingDragged() {
            try {
                long mainHandle = 0L;
                net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
                if (mc != null && mc.getWindow() != null) {
                    mainHandle = mc.getWindow().handle();
                }
                // 主窗口鼠标左键按下 = 可能正在拖动主窗口
                if (mainHandle != 0L && GLFW.glfwGetMouseButton(mainHandle, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS) {
                    return true;
                }
                // 本窗口鼠标左键按下 = 可能正在拖动本窗口
                if (handle != 0L && GLFW.glfwGetMouseButton(handle, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS) {
                    return true;
                }
            } catch (Throwable ignored) {}
            return false;
        }

        /** 主画面镜像渲染（需已 makeContextCurrent）。
         *  displaySource："screen"=每 N 帧抓一帧实时跟随；"hud"=HUD 层单独渲染（V3.21：不再截主画面，
         *  而是把 HUD 绘制指令二次录进自己的 GuiRenderState、自己的 GuiRenderer 渲到离屏透明 RT 再读回——
         *  纯 HUD 元素，无世界画面、无 ESC 菜单蒙版、黑屏不影响）实时跟随；
         *  "snapshot"=抓一帧后定格（自动切回""）；""=关掉释放纹理。
         *  拖动窗口时自动暂停抓屏（避免 GPU→CPU 像素读回阻塞主线程导致拖动延迟 20-30 秒）。 */
        private void renderScreenMirror() {
            String src = displaySource;
            if (src == null || src.isEmpty()) {
                // 关闭：释放镜像纹理（定格模式下 imgTex 保留，只有显式关才删）
                if (imgTex != 0) {
                    GL11.glDeleteTextures(imgTex); imgTex = 0;
                    imgTexW = 0; imgTexH = 0;
                }
                // V3.29：同时释放镜像管线资源（PBO 属主 context；share 属本窗口 context）
                releasePboResources();
                releaseShareResources();
                return;
            }
            // 拖动窗口时暂停抓屏：GLFW 拖动事件堆积 + glReadPixels 同步阻塞 = 主线程卡死 20-30 秒
            // 检测主窗口或本窗口正在被拖动（GLFW 没有直接的"正在拖动"标志，用鼠标按键状态近似）
            if (isAnyWindowBeingDragged()) {
                // 拖动期间跳过抓屏，保留上一帧镜像（不更新但不卡）；HUD 模式继续画上一帧纹理
                if (imgTex != 0) {
                    drawHudOrFullscreen(src);
                }
                return;
            }
            // 决定本帧是否抓新画面（screen/snapshot 用；HUD 的抓取在帧中钩子 onGuiExtractEnd 入队）
            boolean captureThisFrame;
            if (src.equals("snapshot")) {
                // 快照模式：本帧抓一次，之后定格（displaySource 切回 ""，imgTex 保留继续显示）
                captureThisFrame = true;
                displaySource = "";
            } else if (src.equals("hud")) {
                // HUD：抓取在帧中入队（GuiExtractMixin），这里不直接抓屏
                captureThisFrame = false;
            } else {
                // screen 模式：每 screenInterval 帧抓一次
                captureThisFrame = (screenFrameCounter++ % Math.max(1, screenInterval)) == 0;
            }
            if (src.equals("hud")) {
                // HUD：消费帧中抓取的数据（每帧检查；hudCaptureOut 由入队的异步回调更新）
                byte[] px = hudCaptureOut;
                int hw = hudCaptureW, hh = hudCaptureH;
                if (px != null && hw > 0 && hh > 0) {
                    ByteBuffer buf = ByteBuffer.allocateDirect(px.length).order(ByteOrder.nativeOrder());
                    buf.put(px);
                    buf.flip();
                    if (imgTex == 0 || hw != imgTexW || hh != imgTexH) {
                        if (imgTex != 0) GL11.glDeleteTextures(imgTex);
                        imgTex = GL11.glGenTextures();
                        imgTexW = hw; imgTexH = hh;
                        GL11.glBindTexture(GL11.GL_TEXTURE_2D, imgTex);
                        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
                        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, hw, hh, 0,
                                GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
                        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
                        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
                    } else {
                        GL11.glBindTexture(GL11.GL_TEXTURE_2D, imgTex);
                        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, hw, hh,
                                GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
                    }
                    GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
                }
            } else {
                // ===== V3.29：screen/snapshot 镜像三级路径 =====
                // 阶段二：share context GPU 直拷（实验开关开启且窗口按共享创建且未损坏）
                if (MIRROR_SHARE_FLAG && createdShared && !shareBroken) {
                    // blit 同步完成，当帧即可绘制（screen 节流 / snapshot 单次都即时）
                    if (captureThisFrame) captureViaShareBlit();
                    if (shareTex != 0) {
                        drawFullscreenQuad(shareTex);
                        return;
                    }
                }
                // 阶段一：PBO 异步读回（screen 持续镜像的默认路径；snapshot 需当帧同步显示不走此路）
                if (src.equals("screen") && !pboBroken) {
                    // 1) 先上传上一轮消费好的整帧（窗口 context）
                    if (pboStageReady) {
                        uploadImageTexture(pboStage, pboStageW, pboStageH);
                        pboStageReady = false;
                    }
                    // 2) 主 context：消费完成的 PBO + 按节流发起下一轮 DMA 读（内部自切主 ctx 再切回）
                    pboCaptureStep(captureThisFrame);
                    if (imgTex != 0) drawFullscreenQuad(imgTex);
                    return;
                }
                // 兜底：snapshot（一次性同步抓取）或 PBO 路径不可用 → V3.28 同步截图路径
                if (captureThisFrame) {
                // V3.28：抓全帧（主画面尺寸），CPU 只做格式转换，缩放交给绘制端 GL_LINEAR 硬件完成
                int[] srcSize = new int[2];
                byte[] px = captureScreenPixelsFull(srcSize);
                int w = srcSize[0], h = srcSize[1];
                if (px != null && w > 0 && h > 0) {
                    ByteBuffer buf = ByteBuffer.allocateDirect(px.length).order(ByteOrder.nativeOrder());
                    buf.put(px);
                    buf.flip();
                    if (imgTex == 0 || w != imgTexW || h != imgTexH) {
                        // 窗口尺寸变了（拖拽/缩放）→ 重建镜像纹理
                        if (imgTex != 0) GL11.glDeleteTextures(imgTex);
                        imgTex = GL11.glGenTextures();
                        imgTexW = w; imgTexH = h;
                        GL11.glBindTexture(GL11.GL_TEXTURE_2D, imgTex);
                        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
                        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, w, h, 0,
                                GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
                        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
                        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
                    } else {
                        GL11.glBindTexture(GL11.GL_TEXTURE_2D, imgTex);
                        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, w, h,
                                GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
                    }
                    GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
                    // ⚠️ 不手动 memFree(buf)：allocateDirect 由 GC cleaner 托管（防 jemalloc double-free）
                }
                }
            }
            drawHudOrFullscreen(src);
        }

        /** 按源类型选择绘制方式：hud=纯黑底 letterbox 保比例居中（HUD 层图像带透明背景），其他=铺满窗口。 */
        private void drawHudOrFullscreen(String src) {
            if (imgTex == 0) {
                return;
            }
            if (src.equals("hud")) {
                // 纯黑背景：窗口平时不逐帧清屏，letterbox 空区不残留旧内容；透明 HUD 透出黑底
                GL11.glClearColor(0f, 0f, 0f, 1f);
                GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
                drawFittedQuad(imgTex, imgTexW, imgTexH);
            } else {
                drawFullscreenQuad(imgTex);
            }
        }

        /** 帧尾入队 HUD 层抓取（Mixin renderFrame RETURN 调用，主 context 已 current，渲染线程）。
         *  节流（每 screenInterval 帧一次）+ 拖动跳过 + in-flight 防洪水。 */
        void frameEndQueueHudCapture() {
            String src = displaySource;
            if (src == null || !src.equals("hud")) return;
            if (isAnyWindowBeingDragged()) return;
            if ((hudQueueCounter++ % Math.max(1, screenInterval)) != 0) return;
            queueHudCapture();        }

        /** 入队 HUD 层下载命令（帧中时机：Gui.extractRenderState RETURN 后、帧级资源活着；
         *  V3.23 起读回的是 HudLayerRenderer 的离屏透明 RT，不再截主画面）。
         *  原比例裁剪 HUD 区域（GUI 182×52 居中贴底），行序按显示方向翻转后存 hudCaptureOut/W/H。
         *  不清空旧数据（回调帧内异步执行，保留上次数据供消费端读取）。 */
        private void queueHudCapture() {
            // in-flight 防洪水：上一个下载命令的回调完成前不再入队（每帧入队会被 GPU 命令队列丢弃）
            if (hudCapturePending) return;
            hudCapturePending = true;
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            if (mc == null || mc.getWindow() == null) {
                hudCapturePending = false;
                return;
            }
            // 1) HUD 层渲染到离屏 RT（二次录制 HUD 指令 + 自有 GuiRenderer + mainRenderTarget 重定向）
            if (!codeblockmod.client.HudLayerRenderer.captureFrame(mc)) {
                hudCapturePending = false;
                return;
            }
            com.mojang.blaze3d.pipeline.RenderTarget hudRT = codeblockmod.client.HudLayerRenderer.hudRenderTarget();
            if (hudRT == null) {
                hudCapturePending = false;
                return;
            }
            // 2) 读回离屏 RT（帧尾：主 context current，无需上下文切换）
            try {
                net.minecraft.client.Screenshot.takeScreenshot(hudRT, (img) -> {
                    try {
                        int iw = img.getWidth(), ih = img.getHeight();
                        int[] pix = img.getPixels();   // packed int[]：每 int=1 像素（0xAARRGGBB），长度=宽×高
                        int stride = iw;
                        // GUI 缩放：RT 像素尺寸 ÷ GUI 坐标系宽（窗口极小时 clamp≥1）
                        int guiW = Math.max(1, mc.getWindow().getGuiScaledWidth());
                        int guiH = Math.max(1, mc.getWindow().getGuiScaledHeight());
                        float scale = iw / (float) guiW;
                        // HUD 区域（GUI px）：宽 220（快捷栏标准宽 182 + 两侧各 19 留白，
                        // 用户要求两侧黑边多一点不拘束），高 52（护甲顶→快捷栏底）；居中贴底
                        int regionWGui = 220, regionHGui = 52;
                        if (guiH < regionHGui) regionHGui = guiH;   // 极小窗口退化
                        int x0 = Math.max(0, (int) Math.round((guiW - regionWGui) / 2.0 * scale));
                        int y0 = Math.max(0, (int) Math.round((guiH - regionHGui) * scale));
                        int rw = Math.min(iw - x0, (int) Math.round(regionWGui * scale));
                        int rh = Math.min(ih - y0, (int) Math.round(regionHGui * scale));
                        if (rw < 4 || rh < 4) return;
                        // 按图像行序（上→下）裁出，保留真实 alpha（离屏 RT 透明背景，HUD 元素自带半透明）
                        byte[] upright = new byte[rw * rh * 4];
                        for (int y = 0; y < rh; y++) {
                            for (int x = 0; x < rw; x++) {
                                int si = (y0 + y) * stride + (x0 + x);   // packed 像素索引
                                int argb = (si >= 0 && si < pix.length) ? pix[si] : 0;
                                int o = (y * rw + x) * 4;
                                upright[o]     = (byte) ((argb >>> 16) & 0xFF);
                                upright[o + 1] = (byte) ((argb >>> 8) & 0xFF);
                                upright[o + 2] = (byte) (argb & 0xFF);
                                upright[o + 3] = (byte) ((argb >>> 24) & 0xFF);
                            }
                        }
                        // 翻转行序：drawQuad 的 UV(0,0) 落在窗口底部（数据第 0 行画在底部），
                        // 而 NativeImage 第 0 行是画面顶部 → 翻转后画面正立（修复 V3.20 倒立）
                        byte[] out = new byte[rw * rh * 4];
                        for (int y = 0; y < rh; y++) {
                            System.arraycopy(upright, (rh - 1 - y) * rw * 4, out, y * rw * 4, rw * 4);
                        }
                        hudCaptureOut = out; hudCaptureW = rw; hudCaptureH = rh;
                    } finally {
                        hudCapturePending = false;   // 完成（含异常/早退），允许下一次入队
                        try { img.close(); } catch (Exception ignored) {}
                    }
                });
            } catch (Exception e) {
                hudCapturePending = false;
                System.out.println("[CodeBlockMod] HUD 层抓取异常: " + id + " -> " + e);
            }
        }
        /** HUD 抓取结果缓存（帧中入队回调写，renderScreenMirror 读）。 */
        private byte[] hudCaptureOut = null;
        private int hudCaptureW = 0, hudCaptureH = 0;
        /** in-flight 标志：上一个 Screenshot 下载命令回调完成前不再入队（防命令队列洪水丢弃）。 */
        private volatile boolean hudCapturePending = false;
        /** 帧中抓取节流计数（每 screenInterval 帧入队一次）。 */
        private int hudQueueCounter = 0;

        /** 抓主窗口画面（含 GUI 层）全帧 RGBA 字节（V3.28：不再 CPU 缩放，上传全帧纹理，
         *  绘制端 GL_LINEAR 硬件缩放铺满——砍掉每次抓屏 12 万像素的 CPU 最近邻采样循环；
         *  拉伸视觉效果与旧版一致且更平滑）。自含上下文切换：切主上下文抓像素，抓完切回本窗口。
         *  sizeOut[0]/[1] 返回宽高（主画面尺寸，随窗口 resize 变化）。
         *  26.2 API：Minecraft.gameRenderer（public 字段）→ GameRenderer.mainRenderTarget() →
         *  Screenshot.takeScreenshot(RT, Consumer<NativeImage>)（int 参版是缩放级别不是宽高，勿用）。 */
        private byte[] captureScreenPixelsFull(int[] sizeOut) {
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            com.mojang.blaze3d.pipeline.RenderTarget mainRT =
                    (mc != null && mc.gameRenderer != null) ? mc.gameRenderer.mainRenderTarget() : null;
            if (mc == null || mainRT == null || mc.getWindow() == null) return null;
            long selfHandle = handle;
            java.util.concurrent.atomic.AtomicReference<byte[]> result = new java.util.concurrent.atomic.AtomicReference<>();
            GLFW.glfwMakeContextCurrent(mc.getWindow().handle());
            try {
                net.minecraft.client.Screenshot.takeScreenshot(mainRT, (img) -> {
                    try {
                        int iw = img.getWidth(), ih = img.getHeight();
                        int[] pix = img.getPixels();   // packed int[]：每 int=1 像素，长度=宽×高（像素单位索引，dump 实证）
                        byte[] out = new byte[pix.length * 4];
                        for (int i = 0; i < pix.length; i++) {
                            int argb = pix[i];
                            int o = i * 4;
                            out[o]     = (byte) ((argb >>> 16) & 0xFF);
                            out[o + 1] = (byte) ((argb >>> 8) & 0xFF);
                            out[o + 2] = (byte) (argb & 0xFF);
                            out[o + 3] = (byte) 0xFF;   // 主画面不透明
                        }
                        sizeOut[0] = iw; sizeOut[1] = ih;
                        result.set(out);
                    } finally {
                        try { img.close(); } catch (Exception ignored) {}
                    }
                });
            } catch (Exception e) {
                System.out.println("[CodeBlockMod] 窗口镜像抓取异常: " + id + " -> " + e);
            }
            GLFW.glfwMakeContextCurrent(selfHandle);
            return result.get();
        }

        /** V3.29 阶段一核心：主 context 里消费完成的 PBO 读回 + 按节流发起下一轮 DMA 读。
         *  自含上下文切换（本窗口 → 主 → 本窗口）；issueNew=false 时只消费不发起。
         *  路径与 GlCommandEncoder.copyTextureToBuffer 同构（官方读回实现）：自建只读 FBO attach 主 RT
         *  颜色纹理 → glReadPixels 写 PACK_BUFFER（双 PBO 交替）→ fence 完成后下一 tick 消费。 */
        private void pboCaptureStep(boolean issueNew) {
            if (pboBroken) return;
            try {
                net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
                com.mojang.blaze3d.pipeline.RenderTarget mainRT =
                        (mc != null && mc.gameRenderer != null) ? mc.gameRenderer.mainRenderTarget() : null;
                if (mc == null || mainRT == null || mc.getWindow() == null) return;
                long mainHandle = mc.getWindow().handle();
                if (mainHandle == 0L || mainHandle == handle) return;
                int w = Math.max(1, mainRT.width), h = Math.max(1, mainRT.height);
                long selfTarget = handle;
                GLFW.glfwMakeContextCurrent(mainHandle);
                try {
                    // A) 消费上一轮已完成的 DMA（fence 完成 → map → 拷入 stage → unmap）
                    if (pboPending && pboFence != 0) {
                        int st = GL32.glClientWaitSync(pboFence, 0, 0L);
                        if (st == GL32.GL_ALREADY_SIGNALED || st == GL32.GL_CONDITION_SATISFIED) {
                            GL32.glDeleteSync(pboFence);
                            pboFence = 0;
                            int srcPbo = pboIds[pboWriteIdx ^ 1];
                            if (srcPbo != 0) {
                                int bytes = pboAllocW * pboAllocH * 4;
                                if (pboStage == null || pboStage.capacity() != bytes) {
                                    pboStage = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder());
                                }
                                GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, srcPbo);
                                ByteBuffer mapped = GL30.glMapBufferRange(GL21.GL_PIXEL_PACK_BUFFER, 0, bytes, GL30.GL_MAP_READ_BIT);
                                if (mapped != null) {
                                    pboStage.clear();
                                    pboStage.put(mapped);   // 行序保持：行 0=画面底部，上传后与 drawQuad UV 匹配正立
                                    pboStage.flip();
                                    pboStageW = pboAllocW;
                                    pboStageH = pboAllocH;
                                    pboStageReady = true;
                                }
                                GL15.glUnmapBuffer(GL21.GL_PIXEL_PACK_BUFFER);
                                GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
                            }
                            pboPending = false;
                        }
                        // 未完成 → 留待下 tick（不阻塞）
                    }
                    if (!issueNew || pboPending) {
                        return;   // 前一轮还没消费完，不叠新读
                    }
                    // B) 发起新一轮 DMA 读
                    int gbufTex = mainColorGlId(mainRT);
                    if (gbufTex == 0) {
                        pboBroken = true;
                        System.out.println("[CodeBlockMod] 拿不到主 RT 颜色纹理（非 GL 后端？），回退同步截图: " + id);
                        return;
                    }
                    if (pboIds[0] == 0) {
                        pboIds[0] = GL15.glGenBuffers();
                        pboIds[1] = GL15.glGenBuffers();
                        pboReadFbo = GL30.glGenFramebuffers();
                    }
                    if (w != pboAllocW || h != pboAllocH) {
                        // 主画面尺寸变了（主窗口 resize）→ 重分配 PBO，丢弃未消费的旧读回
                        pboAllocW = w;
                        pboAllocH = h;
                        int bytes = w * h * 4;
                        for (int p : pboIds) {
                            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, p);
                            GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, (long) bytes, GL15.GL_STREAM_READ);
                        }
                        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
                        if (pboPending) {
                            if (pboFence != 0) { GL32.glDeleteSync(pboFence); pboFence = 0; }
                            pboPending = false;
                        }
                        if (!pboModeLogged) {
                            pboModeLogged = true;
                            System.out.println("[CodeBlockMod] screen 镜像 PBO 异步读回模式: " + id + " " + w + "x" + h);
                        }
                    }
                    // attach 主 RT 颜色纹理到只读 FBO（与官方 copyTextureToBuffer 同构）
                    GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, pboReadFbo);
                    GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                            GL11.GL_TEXTURE_2D, gbufTex, 0);
                    int status = GL30.glCheckFramebufferStatus(GL30.GL_READ_FRAMEBUFFER);
                    int err = GL11.glGetError();
                    if (status != GL30.GL_FRAMEBUFFER_COMPLETE || err != GL11.GL_NO_ERROR) {
                        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, 0);
                        pboBroken = true;
                        System.out.println("[CodeBlockMod] 读 FBO attach 失败(st=0x" + Integer.toHexString(status)
                                + " gl=0x" + Integer.toHexString(err) + ")，回退同步截图: " + id);
                        return;
                    }
                    GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pboIds[pboWriteIdx]);
                    GL11.glReadPixels(0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, 0L);
                    GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
                    GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, 0);   // 只解 READ（不动主 ctx 的 DRAW 绑定）
                    pboFence = GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
                    pboPending = true;
                    pboWriteIdx ^= 1;
                } finally {
                    GLFW.glfwMakeContextCurrent(selfTarget);
                }
            } catch (Throwable t) {
                pboBroken = true;
                releasePboResources();
                System.out.println("[CodeBlockMod] PBO 读回异常，回退同步截图路径: " + id + " -> " + t);
            }
        }

        /** 上传 RGBA 整帧（行 0=画面底部）到镜像纹理（窗口 context；尺寸变化自动重建）。 */
        private void uploadImageTexture(ByteBuffer rgba, int w, int h) {
            if (rgba == null || w <= 0 || h <= 0) return;
            rgba.position(0);
            rgba.limit(w * h * 4);
            if (imgTex == 0 || w != imgTexW || h != imgTexH) {
                if (imgTex != 0) GL11.glDeleteTextures(imgTex);
                imgTex = GL11.glGenTextures();
                imgTexW = w; imgTexH = h;
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, imgTex);
                GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, w, h, 0,
                        GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, rgba);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
            } else {
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, imgTex);
                GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
                GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, w, h,
                        GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, rgba);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
            }
        }

        /** V3.29 阶段二：share 零拷贝镜像——本窗口 context 里 GPU blit（主 RT 颜色纹理 → 镜像纹理）。
         *  需窗口以共享上下文创建（-Dcodeblock.mirrorshare=true）；失败置 shareBroken 回落 PBO/同步截图。 */
        private void captureViaShareBlit() {
            try {
                net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
                com.mojang.blaze3d.pipeline.RenderTarget mainRT =
                        (mc != null && mc.gameRenderer != null) ? mc.gameRenderer.mainRenderTarget() : null;
                if (mc == null || mainRT == null) return;
                int gbufTex = mainColorGlId(mainRT);
                if (gbufTex == 0) { shareBroken = true; return; }
                int w = Math.max(1, mainRT.width), h = Math.max(1, mainRT.height);
                // 镜像纹理/双 FBO 惰性重建（尺寸跟随主画面）
                if (shareTex == 0 || w != shareTexW || h != shareTexH) {
                    if (shareTex != 0) GL11.glDeleteTextures(shareTex);
                    shareTex = GL11.glGenTextures();
                    shareTexW = w; shareTexH = h;
                    GL11.glBindTexture(GL11.GL_TEXTURE_2D, shareTex);
                    GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
                    GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, w, h, 0,
                            GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, 0L);   // 只分配存储
                    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
                    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
                    GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
                    if (shareReadFbo == 0) {
                        shareReadFbo = GL30.glGenFramebuffers();
                        shareDrawFbo = GL30.glGenFramebuffers();
                    }
                    if (!shareModeLogged) {
                        shareModeLogged = true;
                        System.out.println("[CodeBlockMod] screen 镜像 share 零拷贝模式（GPU blit）: " + id + " " + w + "x" + h);
                    }
                }
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, shareReadFbo);
                GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                        GL11.GL_TEXTURE_2D, gbufTex, 0);
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, shareDrawFbo);
                GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                        GL11.GL_TEXTURE_2D, shareTex, 0);
                int s1 = GL30.glCheckFramebufferStatus(GL30.GL_READ_FRAMEBUFFER);
                int s2 = GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER);
                if (s1 != GL30.GL_FRAMEBUFFER_COMPLETE || s2 != GL30.GL_FRAMEBUFFER_COMPLETE) {
                    GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
                    shareBroken = true;
                    System.out.println("[CodeBlockMod] share blit FBO 不完整(0x" + Integer.toHexString(s1)
                            + "/0x" + Integer.toHexString(s2) + ")，回落 PBO/同步截图: " + id);
                    return;
                }
                GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
                GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);   // 本窗口 ctx 解绑，回到窗口默认帧缓冲
            } catch (Throwable t) {
                shareBroken = true;
                System.out.println("[CodeBlockMod] share 零拷贝异常，回落 PBO/同步截图: " + id + " -> " + t);
            }
        }

        /** 释放 PBO 读回资源（主 context 对象：双 PBO / 只读 FBO / fence；自含上下文切换）。 */
        private void releasePboResources() {
            if (pboIds[0] == 0 && pboIds[1] == 0 && pboReadFbo == 0 && pboFence == 0) {
                pboStage = null;
                pboStageReady = false;
                return;
            }
            try {
                net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
                if (mc == null || mc.getWindow() == null || mc.getWindow().handle() == 0L) return;
                long prev = GLFW.glfwGetCurrentContext();
                long mainHandle = mc.getWindow().handle();
                if (prev == mainHandle && mainHandle == 0L) return;
                GLFW.glfwMakeContextCurrent(mainHandle);
                try {
                    if (pboFence != 0) { GL32.glDeleteSync(pboFence); pboFence = 0; }
                    for (int i = 0; i < 2; i++) {
                        if (pboIds[i] != 0) { GL15.glDeleteBuffers(pboIds[i]); pboIds[i] = 0; }
                    }
                    if (pboReadFbo != 0) { GL30.glDeleteFramebuffers(pboReadFbo); pboReadFbo = 0; }
                    pboPending = false;
                    pboAllocW = 0;
                    pboAllocH = 0;
                    pboStage = null;
                    pboStageReady = false;
                } finally {
                    if (prev != 0L) GLFW.glfwMakeContextCurrent(prev);
                }
            } catch (Throwable ignored) {}
        }

        /** 释放 share 零拷贝资源（镜像纹理/双 FBO，属本窗口 context；需窗口 ctx current）。 */
        private void releaseShareResources() {
            if (shareTex != 0) { GL11.glDeleteTextures(shareTex); shareTex = 0; }
            if (shareReadFbo != 0) { GL30.glDeleteFramebuffers(shareReadFbo); shareReadFbo = 0; }
            if (shareDrawFbo != 0) { GL30.glDeleteFramebuffers(shareDrawFbo); shareDrawFbo = 0; }
            shareTexW = 0;
            shareTexH = 0;
        }

        /** 取主 RT 颜色纹理的 GL id。GlTexture 是 package-private，走反射 glId()；
         *  非 GL 后端（Vulkan 等）或异常返回 0 → 决定回退路径。 */
        private static int mainColorGlId(com.mojang.blaze3d.pipeline.RenderTarget mainRT) {
            try {
                Object t = mainRT.getColorTexture();
                if (t == null) return 0;
                Object r = t.getClass().getMethod("glId").invoke(t);
                return (r instanceof Integer) ? (Integer) r : 0;
            } catch (Throwable e) {
                return 0;
            }
        }

        /** 把文字（支持 § 颜色码）光栅化成 RGBA 纹理。
         *  纹理尺寸=窗口当前尺寸（窗口缩放时由 renderText 标脏重建）。
         *  字号规则：fontSize=-2 自动字号=窗口高/12（F3 积木用，比例恒定）；
         *  固定字号=按窗口高 400 基准等比换算（400 高窗口=设定字号原样）。
         *  完整显示保障：超宽自动折行 + 垂直放不下时字号自适应缩小（下限 10px），文字永远完整显示在窗口内，不裁切、不用遮罩。 */
        private void rebuildTextTexture(String t) {
            // 释放旧资源
            if (textTex != 0) { GL11.glDeleteTextures(textTex); textTex = 0; }
            // 纹理尺寸=窗口尺寸（窗口变了 renderText 会标脏重建，文字跟窗口缩放）
            int pxW = Math.max(16, width), pxH = Math.max(16, height);
            textTexW = pxW; textTexH = pxH;
            // 目标字号：纹理尺寸=窗口尺寸，字号必须随窗口高换算，否则窗口放大后固定像素字占比变小→视觉字变小（反向缩放）
            int targetFs;
            if (textFontSize == -2) {
                targetFs = Math.max(14, pxH / 12);                                      // F3 自动：窗口高/12
            } else {
                targetFs = Math.max(8, (int) Math.round(textFontSize * (double) pxH / 400.0));  // 固定字号：窗口高 400 基准（用户要求“字号再调大”）
            }
            java.awt.image.BufferedImage bi = new java.awt.image.BufferedImage(pxW, pxH, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            java.awt.Graphics2D gfx = bi.createGraphics();
            gfx.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            // 可用高度：坐标定位时从定位点往下算；锚点定位时留边距
            int clampedY = textPosUsed ? Math.max(0, Math.min(textPosY, pxH - 2)) : 0;
            int clampedX = textPosUsed ? Math.max(0, Math.min(textPosX, pxW - 2)) : 0;
            int availW = textPosUsed ? Math.max(20, pxW - clampedX - 6) : pxW - 12;
            int availH = textPosUsed ? Math.max(12, pxH - clampedY - 4) : pxH - 8;
            // 字号自适应：从目标字号往下试，折行后所有行能完整放下为止（文字自然显示在窗口内，不裁切）
            int fontSize = targetFs;
            java.util.List<String> physLines;
            while (true) {
                gfx.setFont(new java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.PLAIN, fontSize));
                physLines = wrapText(t, gfx.getFontMetrics(), availW);
                int needH = physLines.size() * (fontSize + 2);
                if (needH <= availH || fontSize <= 10) break;
                fontSize--;
            }
            int lineH = fontSize + 2;
            int baseColor = textBaseColor;
            int totalH = physLines.size() * lineH;
            // 垂直定位：优先数字坐标（task #47，可动效 0,0→10,10）；越界按窗口像素钳制
            int startY;
            if (textPosUsed) {
                startY = clampedY;
            } else if (textAnchorY == 1) startY = Math.max(0, (pxH - totalH) / 2);
            else if (textAnchorY == 2) startY = Math.max(0, pxH - totalH - 4);
            else startY = 4;
            for (int li = 0; li < physLines.size(); li++) {
                String ln = physLines.get(li);
                int color = baseColor;
                // 整行画字符串（不是逐字符），避免 MONOSPACED 逐字符渲染字形错误
                // 先按 § 颜色码分段，每段一种颜色整行画
                int txtW = Math.max(0, gfx.getFontMetrics().stringWidth(ln));
                // 水平定位：优先数字坐标；越界按窗口像素钳制
                int startX;
                if (textPosUsed) {
                    startX = clampedX;
                } else if (textAnchorX == 1) startX = Math.max(0, (pxW - txtW) / 2);
                else if (textAnchorX == 2) startX = Math.max(0, pxW - txtW - 6);
                else startX = 6;
                int curY = startY + li * lineH + fontSize; // 基线
                // 按 § 颜色码分段渲染
                int curX = startX;
                int segStart = 0;
                int curColor = baseColor;
                for (int i = 0; i <= ln.length(); i++) {
                    boolean isEnd = (i == ln.length());
                    boolean colorChange = false;
                    if (!isEnd && ln.charAt(i) == '§' && i + 1 < ln.length()) {
                        int c = parseMinecraftColor(ln.charAt(i + 1));
                        if (c == -2) { colorChange = true; i++; }
                        else if (c != -1) { colorChange = true; i++; }
                    }
                    if (isEnd || colorChange) {
                        // 画 segStart..i 段
                        String seg = ln.substring(segStart, isEnd ? i : (i - 1 < segStart ? segStart : i - 1));
                        if (!seg.isEmpty()) {
                            gfx.setColor(new java.awt.Color(curColor, true));
                            gfx.drawString(seg, curX, curY);
                            curX += gfx.getFontMetrics().stringWidth(seg);
                        }
                        segStart = i + 1;
                        if (!isEnd) {
                            int c = parseMinecraftColor(ln.charAt(i));
                            if (c == -2) curColor = baseColor;
                            else if (c != -1) curColor = c;
                        }
                    }
                }
            }
            gfx.dispose();
            int[] pixels = new int[pxW * pxH];
            bi.getRGB(0, 0, pxW, pxH, pixels, 0, pxW);
            // 上传 RGBA 纹理（LWJGL 需要 java.nio.ByteBuffer）
            // 修复上下镜像：BufferedImage 像素 Y 向下，OpenGL 纹理 Y 向上，行序翻转
            ByteBuffer buf = ByteBuffer.allocateDirect(pixels.length * 4).order(ByteOrder.nativeOrder());
            for (int y = pxH - 1; y >= 0; y--) {  // 倒序行：底部行先上传
                for (int x = 0; x < pxW; x++) {
                    int argb = pixels[y * pxW + x];
                    buf.put((byte) ((argb >> 16) & 0xFF));
                    buf.put((byte) ((argb >> 8) & 0xFF));
                    buf.put((byte) (argb & 0xFF));
                    buf.put((byte) ((argb >>> 24) & 0xFF));
                }
            }
            buf.flip();
            textTex = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, textTex);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, pxW, pxH, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            // 窗口尺寸变了要标脏（纹理是铺满窗口尺寸的）。与 renderText 的 sizeKey 格式严格一致（纯 WxH），
            // 定位/锚点变化由 setTextPos/setTextEx 标脏承担，不混进 key（否则永不匹配→每帧重建纹理浪费）。
            this.textDirtySize = width + "x" + height;
            // 全屏四边形管线（shader+VAO+VBO）已抽到 ensureQuadPipeline()，文字与画面镜像共用，此处不再重复创建
        }

        /** 记录纹理对应的窗口尺寸，尺寸变了要重建（铺满窗口式渲染）。 */
        volatile String textDirtySize = "";
        /** 上次设置的窗口标题（防抖用，标题相同则不调 GLFW）。 */
        volatile String lastTitle = "";

        /** 解析 Minecraft § 颜色码为 0xAARRGGBB（带 alpha 255）。支持 §0-§9 §a-§f §k-§o §r；§x 十六进制。 */
        /** 把文本按像素宽度自动折行（§ 颜色码零宽、颜色状态延续到折行行首）。返回折行后的物理行列表。 */
        static java.util.List<String> wrapText(String t, java.awt.FontMetrics fm, int maxW) {
            java.util.List<String> out = new java.util.ArrayList<>();
            if (t == null || t.isEmpty()) { out.add(""); return out; }
            for (String raw : t.split("\n", -1)) {
                if (raw.isEmpty()) { out.add(""); continue; }
                StringBuilder cur = new StringBuilder();
                int curW = 0;
                int i = 0, n = raw.length();
                while (i < n) {
                    // § 颜色码单元：零宽，直接附上
                    if (raw.charAt(i) == '§' && i + 1 < n && parseMinecraftColor(raw.charAt(i + 1)) != -1) {
                        cur.append(raw.charAt(i)).append(raw.charAt(i + 1));
                        i += 2;
                        continue;
                    }
                    int cw = fm.charWidth(raw.charAt(i));
                    if (curW + cw > maxW && cur.length() > 0) {
                        // 折行：行尾生效的颜色码带到新行首（颜色延续）
                        String carry = lastActiveColorCode(cur.toString());
                        out.add(cur.toString());
                        cur = new StringBuilder(carry);
                        curW = 0;
                    }
                    cur.append(raw.charAt(i));
                    curW += cw;
                    i++;
                }
                out.add(cur.toString());
            }
            return out;
        }

        /** 找文本行尾生效的 § 颜色码（含重置码），无则返回空串——折行时颜色延续用。 */
        static String lastActiveColorCode(String s) {
            for (int j = s.length() - 2; j >= 0; j--) {
                if (s.charAt(j) == '§' && j + 1 < s.length() && parseMinecraftColor(s.charAt(j + 1)) != -1) {
                    return s.substring(j, j + 2);
                }
            }
            return "";
        }

        static int parseMinecraftColor(char c) {
            switch (c) {
                case '0': return 0xFF000000; case '1': return 0xFF0000AA;
                case '2': return 0xFF00AA00; case '3': return 0xFF00AAAA;
                case '4': return 0xFFAA0000; case '5': return 0xFFAA00AA;
                case '6': return 0xFFAA5500; case '7': return 0xFFAAAAAA;
                case '8': return 0xFF555555; case '9': return 0xFF5555FF;
                case 'a': case 'A': return 0xFF55FF55;
                case 'b': case 'B': return 0xFF55FFFF;
                case 'c': case 'C': return 0xFFFF5555;
                case 'd': case 'D': return 0xFFFF55FF;
                case 'e': case 'E': return 0xFFFFFF55;
                case 'f': case 'F': return 0xFFFFFFFF;
                case 'r': case 'R': return -2; // 重置→返回 -2 标记重置为默认白
                default: return -1;
            }
        }

        /** 把 § 颜色码还原成系统窗口标题（去掉颜色码，保留纯文本）。 */
        static String windowTitle(String s) {
            if (s == null) return "";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c == '§') { if (i + 1 < s.length()) i++; continue; }
                sb.append(c);
            }
            return sb.toString();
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

    /** 设置窗口内显示的文字（支持 § 颜色码）。跨线程安全：只改标志，主线程 tick 时重建纹理。 */
    public void setWindowText(String id, String text) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) cw.setText(text);
    }

    /** 完整设置文字：文字 + 字体大小(像素高) + 九宫格位置(anchorX/anchorY 各 0=左/上 1=中 2=右/下) + 基础色(0xAARRGGBB) + 数字坐标位置(posX/posY, -1=跟随九宫格)。 */
    public void setWindowTextEx(String id, String text, int fontSize, int anchorX, int anchorY, int baseColor, int posX, int posY) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) cw.setTextEx(text, fontSize, anchorX, anchorY, baseColor, posX, posY);
    }

    /** 只改文字位置（px/py 像素坐标，-1 表示跟随九宫格 anchor）。跨线程安全。 */
    public void setWindowTextPos(String id, int posX, int posY) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) cw.setTextPos(posX, posY);
    }

    /** 修改窗口标题（去掉 § 码，纯文本显示在标题栏）。防抖：标题相同则不调 GLFW。 */
    public void setWindowTitle(String id, String title) {
        ConfigurableWindow cw = windows.get(id);
        if (cw == null) return;
        String t = ConfigurableWindow.windowTitle(title);
        // 防抖：标题相同则不调 GLFW（避免 while(true) 每帧调 glfwSetWindowTitle 堵主线程）
        if (t.equals(cw.lastTitle)) return;
        cw.lastTitle = t;
        if (cw.created && !cw.destroyed && cw.handle != 0L) {
            long prevCtx = GLFW.glfwGetCurrentContext();
            try {
                if (t.isEmpty()) GLFW.glfwSetWindowTitle(cw.handle, (CharSequence) null);
                else GLFW.glfwSetWindowTitle(cw.handle, t);
            } finally {
                if (prevCtx != 0L) GLFW.glfwMakeContextCurrent(prevCtx);
            }
        }
    }

    /** 帧中 HUD 捕获钩子（GuiExtractMixin @Inject Gui.extractRenderState RETURN 调用，渲染线程）。
     *  V3.23：帧尾时机二次提取会撞上帧级资源释放（GraphicsResourceAllocator 帧中分配的 GUI 图集
     *  帧尾已失效→blit/文字元素渲染丢弃、只剩走模型系统的物品——dump 实证）。
     *  此处=游戏自己的 GUI 提取刚完成，帧级资源全部活着，与主窗口提取同环境。 */
    public void onGuiExtractEnd() {
        hudCapturedThisFrame = true;
        for (ConfigurableWindow cw : windows.values()) {
            if (!cw.created || cw.destroyed || cw.handle == 0L) continue;
            cw.frameEndQueueHudCapture();
        }
    }

    /** 帧尾抓取钩子（MinecraftRenderMixin @Inject renderFrame RETURN 调用，渲染线程）。
     *  V3.23 起退化为兜底：仅当本帧 Gui.extractRenderState 没跑（特殊帧）时补一次；
     *  跑过后置 hudCapturedThisFrame=true（onGuiExtractEnd），此处跳过并复位。 */
    public void onFrameEndCapture() {
        if (hudCapturedThisFrame) {
            hudCapturedThisFrame = false;
            return;
        }
        for (ConfigurableWindow cw : windows.values()) {
            if (!cw.created || cw.destroyed || cw.handle == 0L) continue;
            cw.frameEndQueueHudCapture();
        }
    }

    /** 本帧是否已在帧中捕获过 HUD（onGuiExtractEnd 置位、onFrameEndCapture 消费复位）。 */
    private boolean hudCapturedThisFrame = false;

    /** 设置可配置窗口显示源+抓帧间隔：""=纯背景+文字（默认）；"screen"=实时镜像主画面（含任意界面/模组GUI，任意界面都能复刻）。
     *  interval=每多少帧抓一次（1=每帧最流畅最贵，10=默认，越大越省 CPU/GPU），<=0 用默认 10。跨线程安全：只改数值，主线程 tick 抓屏。 */
    public void setWindowSource(String id, String source, int interval) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) {
            cw.setSource(source, interval);
        } else if (System.currentTimeMillis() - lastSrcNotFoundMs > 5000) {
            // 窗口不存在：创建是异步的（主线程代做），脚本开头（创建完成前）的调用会到不了；
            // 持续出现则说明 id 不匹配或窗口创建失败——5 秒节流防 while(true) 刷爆日志
            lastSrcNotFoundMs = System.currentTimeMillis();
            System.out.println("[CodeBlockMod] setWindowSource: 窗口不存在 id=" + id + " src=" + source
                    + "（若持续出现=窗口未创建或 id 不匹配）");
        }
    }
    /** setWindowSource 窗口不存在日志节流。 */
    private static volatile long lastSrcNotFoundMs = 0;

    /** 旧版兼容：设置显示源，用默认 10 帧间隔。 */
    public void setWindowSource(String id, String source) {
        setWindowSource(id, source, 10);
    }

    /** 清屏：清掉窗口内的文字与画面镜像，恢复纯背景色（窗口本身不关闭）。 */
    public void clearWindow(String id) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) cw.clearContent();
    }

    /** 设置背景色。 */
    public void setBackgroundColor(String id, float r, float g, float b, float a) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null && cw.created && !cw.destroyed) cw.setBackgroundColor(r, g, b, a);
    }

    /** 关闭窗口（仅 closable=true 或主动调用时；主动调用总是允许）。
     *  跨线程安全：只标记 pendingDestroy，由主线程 tickAll 代做 destroy+remove（修复后台线程调 destroy 静默失败的 bug）。 */
    public void closeWindow(String id) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) {
            cw.requestDestroy();
            System.out.println("[CodeBlockMod] 可配置窗口已请求关闭（主线程代做）: " + id);
        }
    }

    /** 移动窗口到屏幕坐标 (x,y)。比关闭+重建轻量得多（不重建 GL 上下文/纹理）。
     *  跨线程安全：只标记 pendingMoveX/Y，由主线程 tickAll 代做 glfwSetWindowPos。 */
    public void moveWindow(String id, int x, int y) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) cw.requestMove(x, y);
    }

    /** 每帧驱动所有可配置窗口（清屏+swap）。由 CodeBlockModClient 的 tick 回调调用（主渲染线程）。 */
    public void tickAll() {
        for (ConfigurableWindow cw : windows.values()) {
            if (cw.destroyed) continue;
            // 待销毁：主线程代做 destroy + remove（脚本后台线程只标记，不直接调 GLFW）
            if (cw.pendingDestroy) {
                cw.destroy();
                windows.remove(cw.id);
                System.out.println("[CodeBlockMod] 可配置窗口已关闭（主线程代做）: " + cw.id);
                continue;
            }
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
            // 待移动：主线程代做 glfwSetWindowPos（比关闭+重建轻量）
            if (cw.pendingMoveX != -999) {
                GLFW.glfwSetWindowPos(cw.handle, cw.pendingMoveX, cw.pendingMoveY);
                cw.x = cw.pendingMoveX; cw.y = cw.pendingMoveY;
                cw.pendingMoveX = -999; cw.pendingMoveY = -999;
            }
            // 小窗口黑屏：跳过内容渲染（renderScreenMirror + renderText），只清背景色 + swap
            if (codeblockmod.client.RenderRedirect.isWindowSuppressed(cw.id)) {
                long prevCtx = GLFW.glfwGetCurrentContext();
                GLFW.glfwMakeContextCurrent(cw.handle);
                try {
                    GL11.glClearColor(cw.r, cw.g, cw.b, cw.a);
                    GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
                    GLFW.glfwSwapBuffers(cw.handle);
                } finally {
                    if (prevCtx != 0L) {
                        GLFW.glfwMakeContextCurrent(prevCtx);
                        int[] mw = new int[1], mh = new int[1];
                        GLFW.glfwGetFramebufferSize(prevCtx, mw, mh);
                        GL11.glViewport(0, 0, mw[0], mh[0]);
                    }
                }
            } else {
                cw.tick();
            }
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
