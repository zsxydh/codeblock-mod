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

    /** Vulkan 后端无 GL 上下文提示只打一次，避免刷屏。 */
    private static boolean noGlContextWarned = false;
    /** 当前渲染后端能否创建 GL 小窗（Vulkan 后端下为 false，一旦确认为 false 就不再尝试）。 */
    private static volatile boolean glUnavailable = false;

    public static boolean isGlAvailable() {
        return !glUnavailable;
    }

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
        public volatile boolean alwaysOnTop = true; // 置顶（GLFW_FLOATING），防止被主窗口盖住；
        // 默认 true：分屏镜像小窗与 MC 主窗口同 z 层会周期性互抢前台（"窗口搏斗"实测），
        // 置顶让两者分属不同 z 层彻底终止互抢；setAlwaysOnTop(id,false) 积木可关。
        public volatile boolean noActivate = false;  // 点击不抢焦点（Windows WS_EX_NOACTIVATE）
        public float r, g, b, a;     // 清屏背景色
        public boolean created = false;
        public boolean destroyed = false;
        public boolean isFullscreen = false;
        // GLFW 回调（持有 native thunk，destroy 时必须 free，否则 native 内存泄漏）
        private GLFWWindowSizeCallback sizeCb;
        private GLFWWindowCloseCallback closeCb;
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

        /** 已应用的 vsync 状态（-1=未初始化）。动态 VSync：有焦点 1，无焦点 0。 */
        int appliedVSync = -1;

        // ===== 诊断统计（黑屏排查用，每 5 秒打一行）=====
        long pboStatIssue = 0, pboStatConsume = 0, pboStatUpload = 0, pboStatFenceWait = 0, pboStatMapNull = 0, pboStatDraw = 0;
        long pboStatLastLog = 0;

        // ===== V3.29 阶段二：share context 零拷贝（-Dcodeblock.mirrorshare=true）=====
        boolean createdShared = false;   // 本窗口是否以共享上下文创建
        int shareTex = 0;                // 镜像纹理（窗口 context 对象，GPU blit 目标）
        int shareTexW = 0, shareTexH = 0;
        int shareReadFbo = 0, shareDrawFbo = 0; // blit 用 FBO（窗口 context 对象）
        boolean shareBroken = false;     // share 路径不可用 → 回落 PBO/同步截图
        boolean shareModeLogged = false;

        // ===== V3.34：region（框选区域复制）+ custom（任意界面复制）显示源 =====
        // region：复用 screen 的 PBO 完整画面读回，绘制时按区域 UV 裁剪（改区域零额外抓帧成本）；
        // 效果（旋转/镜像）为 UV/顶点变换，零渲染开销。扭曲（四角变形）留 V3.35 交互框选一起做。
        volatile int regionX = 0, regionY = 0, regionW = 320, regionH = 240; // 框选区域（屏幕像素坐标，左上原点，与 GUI 一致）
        volatile float effectRotationDeg = 0f; // 旋转角度（度，顺时针；V3.35 任意角度，旧 0-3 步进归一到此）
        volatile int effectMirror = 0;   // 镜像：0=无, 1=左右, 2=上下
        /** V3.40 四角+四边中 8 点扭曲：int[16]=x,y 交替，顺时针 LT T RT R RB B LB L（屏幕像素）。
 *  null=无扭曲；显示时窗口内位置 = 窗口 3x3 基准点 + (扭曲点-选框对应点)×(窗口尺寸/区域尺寸)，Coons patch 网格平滑变形。 */
        volatile int[] regionWarp = null;
        /** V3.40 套索：int[2n]=x,y 交替（n≥3，屏幕像素）；null=无。圈内显示画面、圈外=窗口背景色；ear-clipping 三角化绘制。
 *  优先级：lasso > warp > 常规矩形。 */
        volatile int[] regionLasso = null;

        // ===== V3.41 picture/video 媒体显示源 =====
        volatile String pictureName = "";   // picture 源：图片名（存档 res/pictures/ 下相对路径或绝对路径）
        volatile boolean pictureLoaded = false; // 图片已解码上传（一次）
        volatile String videoName = "";     // video 源：视频名（存档 res/videos/ 下 mp4）
        volatile VideoPlayer videoPlayer = null; // 播放器实例（video 源独占，null=未播）
        volatile boolean videoLoop = true;  // 循环播放
        volatile boolean mediaResizePending = false; // 待按媒体尺寸重设窗口（主线程 tick 消费）
        volatile boolean autoSizeFromSource = true;  // 窗口是否跟随图片/视频分辨率（编排窗口=false）
        volatile int mediaW = 0, mediaH = 0; // 媒体原始尺寸（resize 目标）
        volatile boolean mediaResizeApplied = false; // video 首帧 resize 已触发（防每帧重设）
        volatile boolean videoBroken = false;   // 视频打开失败（本源在本窗口不再重试，换源重置）

        /** 媒体路径解析：绝对路径直用；相对=dir/名；全路径化。 */
        private static String resolveMediaPath(String name, java.nio.file.Path dir) {
            String t = (name == null) ? "" : name.trim();
            if (t.isEmpty()) return "";
            boolean abs = t.matches("^[A-Za-z]:[\\\\/].*") || t.startsWith("\\\\\\\\") || t.startsWith("/");
            if (abs) return t;
            return dir.resolve(t).toString();
        }
        volatile String customScreenName = ""; // custom 显示源：目标界面类简单名（忽略大小写；Screen 后缀可省略）
        /** AWA：world 源画面中心叠加反色十字准星（仅 displaySource="world" 时生效）。 */
        volatile boolean crosshairOverlay = false;
        /** AWA：界面层捕获按内容包围盒裁剪（alpha>200 像素范围），窗口只包实际控件 → 长扁界面配长扁窗。 */
        volatile boolean cropToContent = false;
        int whiteTex = 0;              // 1x1 白色纹理（准星纯色矩形用，本窗口 context 对象）

        // 主线程代做标志：脚本在后台线程调用 close/move 时只设标志，主线程 tickAll 代做 GLFW（防跨线程 FATAL/静默失败）
        volatile boolean pendingDestroy = false;  // 待销毁（主线程 tickAll 代做 destroy+remove）
        volatile int pendingMoveX = -999, pendingMoveY = -999;  // 待移动（-999=无待办）
        // 待缩放（-1=无待办）：脚本线程只写数值，主线程 tickAll 代做 glfwSetWindowSize
        // （resize() 内部会切 GL 上下文+清屏+swap，跨线程直接调不安全，逐帧缩放会抖）
        volatile int pendingResizeW = -1, pendingResizeH = -1;
        // ===== 编排扩展：显隐 / 透明度 / 层级 / 锚点缩放 / 帧级补间 =====
        volatile int pendingVisible = 0;      // 0=无 1=显示 2=隐藏（主线程代做 glfwShowWindow/HideWindow）
        volatile boolean scriptHidden = false; // 当前是否被编排隐藏（隐藏期间不渲染）
        volatile double targetOpacity = 1.0;   // 目标整体透明度（0~1，glfwSetWindowOpacity）
        double appliedOpacity = 1.0;           // 已应用值（值级去重，避免每帧调 GLFW）
        volatile boolean raisePending = false; // 待抬升层级
        volatile float contentAlpha = 1.0f;    // 基础画面透明度（入场/退场淡入淡出用）
        volatile int resizeAnchor = 0;         // 尺寸动画锚点：0=左上，1=中心
        volatile Anim anim = null;             // 当前补间（位置/尺寸/透明度）
        volatile boolean initialHidden = false; // 创建时就不显示（编排窗口，等 show 指令）
        volatile int shakeAmp = 0, shakeIntervalMs = 33;
        volatile boolean shakeOn = false;
        int shakeDx = 0, shakeDy = 0;
        long shakeLastMs = 0L;

        // ===== 编排扩展：序列帧 / 内容交叉淡化 / 内容旋转 =====
        volatile SequenceFrames seq = null;     // 序列帧解码器（sequence 源）
        volatile String seqName = "";
        volatile float seqFps = 30f;
        volatile int seqStep = 1;
        volatile boolean seqLoop = true;
        volatile boolean seqSizeApplied = false;
        int prevTex = 0, prevTexW = 0, prevTexH = 0; // 内容切换时保留的上一张底图（交叉淡化）
        volatile boolean crossfadePending = false;
        long crossfadeStartNs = 0L;
        long crossfadeDurNs = 120_000_000L;
        volatile float contentRotDegPerSec = 0f;
        double contentRotDeg = 0;
        long lastRotNs = System.nanoTime();
        ByteBuffer frameBuf = null;              // 序列帧上传复用缓冲（避免每帧分配）

        // ===== 编排扩展：装饰层（AWT 画布：自定义字体/混排/字距/图形） =====
        volatile WindowCanvas canvas = null;
        int canvasTex = 0, canvasTexW = 0, canvasTexH = 0;
        volatile boolean canvasDirty = false;
        volatile boolean canvasRendering = false;
        volatile java.awt.image.BufferedImage canvasPending = null;
        long canvasLastRenderNs = 0L;

        /** 帧级补间：位置、尺寸、整体透明度。由渲染帧驱动（不是 20Hz tick）。 */
        static final class Anim {
            long startNs, durNs;
            long alphaStartNs, alphaDurNs;
            boolean hasPos, hasSize, hasAlpha, anchorCenter;
            int x0, y0, x1, y1, w0, h0, w1, h1, ccx, ccy;
            float a0, a1;
            int ease;
        }

        private static double ease(double t, int kind) {
            switch (kind) {
                case 1: { double u = 1 - t; return 1 - u * u * u; } // outCubic
                case 2: return t * t * t;                            // inCubic
                case 3: return 1 - (1 - t) * (1 - t);                // outQuad
                default: return t;                                   // linear
            }
        }

        /** 推进补间到 nowNs，直接应用几何/透明度（必须在主线程渲染帧调用）。 */
        void stepAnim(long nowNs) {
            Anim a = anim;
            if (a == null || handle == 0L) return;
            double t = a.durNs <= 0 ? 1.0 : (nowNs - a.startNs) / (double) a.durNs;
            if (t < 0) t = 0;
            if (t > 1) t = 1;
            double e = ease(t, a.ease);
            int nx = x, ny = y, nw = width, nh = height;
            boolean geo = false;
            if (a.hasSize) {
                nw = Math.max(32, (int) Math.round(a.w0 + (a.w1 - a.w0) * e));
                nh = Math.max(32, (int) Math.round(a.h0 + (a.h1 - a.h0) * e));
                geo = true;
            }
            if (a.hasPos) {
                nx = (int) Math.round(a.x0 + (a.x1 - a.x0) * e);
                ny = (int) Math.round(a.y0 + (a.y1 - a.y0) * e);
                geo = true;
            } else if (a.hasSize && a.anchorCenter) {
                nx = a.ccx - nw / 2;
                ny = a.ccy - nh / 2;
                geo = true;
            }
            if (a.hasAlpha) {
                double ta = a.alphaDurNs <= 0 ? 1.0 : (nowNs - a.alphaStartNs) / (double) a.alphaDurNs;
                if (ta < 0) ta = 0;
                if (ta > 1) ta = 1;
                double ea = ease(ta, a.ease);
                targetOpacity = a.a0 + (a.a1 - a.a0) * ea;
            }
            if (geo) {
                if (nw != width || nh != height) {
                    width = nw; height = nh;
                    GLFW.glfwSetWindowSize(handle, nw, nh);
                }
                if (nx != x || ny != y) {
                    x = nx; y = ny;
                    GLFW.glfwSetWindowPos(handle, nx, ny);
                }
            }
            if (t >= 1.0 && (!a.hasAlpha || (nowNs - a.alphaStartNs) >= a.alphaDurNs)) anim = null;
        }

        /** 启动位置动画。 */
        void animateTo(int tx, int ty, long durNs, int easeKind) {
            Anim a = new Anim();
            a.startNs = System.nanoTime();
            a.durNs = Math.max(1, durNs);
            a.hasPos = true;
            a.x0 = baseX(); a.y0 = baseY();
            a.x1 = tx; a.y1 = ty;
            a.ease = easeKind;
            anim = a;
        }

        /** 启动尺寸动画（anchorCenter=true 时中心不动）。 */
        void animateSize(int tw, int th, long durNs, int easeKind, boolean anchorCenter) {
            Anim a = new Anim();
            a.startNs = System.nanoTime();
            a.durNs = Math.max(1, durNs);
            a.hasSize = true;
            a.w0 = baseWidth(); a.h0 = baseHeight();
            a.w1 = Math.max(32, tw); a.h1 = Math.max(32, th);
            a.anchorCenter = anchorCenter;
            a.ccx = baseX() + baseWidth() / 2;
            a.ccy = baseY() + baseHeight() / 2;
            a.ease = easeKind;
            anim = a;
        }

        /** 从指定起始尺寸补间到目标尺寸（入场 0.94→1.0 用）。 */
        void animateSizeFrom(int fromW, int fromH, int tw, int th, long durNs, int easeKind, boolean anchorCenter) {
            animateSize(tw, th, durNs, easeKind, anchorCenter);
            Anim a = anim;
            if (a != null) { a.w0 = Math.max(32, fromW); a.h0 = Math.max(32, fromH); }
        }

        /** 启动整体透明度动画。 */
        void fadeTo(double to, long durNs, int easeKind) {
            Anim a = new Anim();
            a.startNs = System.nanoTime();
            a.durNs = Math.max(1, durNs);
            a.hasAlpha = true;
            a.alphaStartNs = a.startNs;
            a.alphaDurNs = a.durNs;
            a.a0 = (float) targetOpacity; a.a1 = (float) Math.max(0, Math.min(1, to));
            a.ease = easeKind;
            anim = a;
        }

        /** 入场：尺寸从 fromScale 放大到 1.0 + 透明度 0→1（同一时长）。 */
        void animateEnter(double fromScale, long durNs, int easeKind) {
            Anim a = new Anim();
            a.startNs = System.nanoTime();
            a.durNs = Math.max(1, durNs);
            a.hasSize = true;
            a.w0 = Math.max(32, (int) Math.round(baseWidth() * fromScale));
            a.h0 = Math.max(32, (int) Math.round(baseHeight() * fromScale));
            a.w1 = baseWidth(); a.h1 = baseHeight();
            a.anchorCenter = true;
            a.ccx = baseX() + baseWidth() / 2;
            a.ccy = baseY() + baseHeight() / 2;
            a.hasAlpha = true;
            a.alphaStartNs = a.startNs;
            a.alphaDurNs = a.durNs;
            a.a0 = 0f; a.a1 = 1f;
            a.ease = easeKind;
            targetOpacity = 1.0;
            anim = a;
        }

        /** 缩放入场：尺寸补间与透明度补间可用不同时长。 */
        void animateZoomIn(double fromScale, long sizeDurNs, long alphaDurNs, int easeKind) {
            Anim a = new Anim();
            a.startNs = System.nanoTime();
            a.durNs = Math.max(1, sizeDurNs);
            a.hasSize = true;
            a.w0 = Math.max(32, (int) Math.round(baseWidth() * fromScale));
            a.h0 = Math.max(32, (int) Math.round(baseHeight() * fromScale));
            a.w1 = baseWidth(); a.h1 = baseHeight();
            a.anchorCenter = true;
            a.ccx = baseX() + baseWidth() / 2;
            a.ccy = baseY() + baseHeight() / 2;
            a.hasAlpha = true;
            a.alphaStartNs = a.startNs;
            a.alphaDurNs = Math.max(1, alphaDurNs);
            a.a0 = 0f; a.a1 = 1f;
            a.ease = easeKind;
            targetOpacity = 0.0;
            anim = a;
        }

        /** 位置+尺寸同时补间（窗口缩放同时保持中心/左上逻辑）。 */
        void animateBox(int tx, int ty, int tw, int th, long durNs, int easeKind, boolean anchorCenter) {
            Anim a = new Anim();
            a.startNs = System.nanoTime();
            a.durNs = Math.max(1, durNs);
            a.hasPos = true; a.hasSize = true;
            a.x0 = baseX(); a.y0 = baseY(); a.x1 = tx; a.y1 = ty;
            a.w0 = baseWidth(); a.h0 = baseHeight();
            a.w1 = Math.max(32, tw); a.h1 = Math.max(32, th);
            a.anchorCenter = anchorCenter;
            a.ccx = baseX() + baseWidth() / 2;
            a.ccy = baseY() + baseHeight() / 2;
            a.ease = easeKind;
            anim = a;
        }

        /** 主线程：应用显隐/透明度/抬升（每帧一次，值级去重）。 */
        void applyWindowState() {
            if (handle == 0L) return;
            int v = pendingVisible;
            if (v != 0) {
                pendingVisible = 0;
                if (v == 2 && !scriptHidden) {
                    scriptHidden = true;
                    GLFW.glfwHideWindow(handle);
                } else if (v == 1 && scriptHidden) {
                    scriptHidden = false;
                    GLFW.glfwShowWindow(handle);
                }
            }
            if (raisePending) {
                raisePending = false;
                TaskbarGroupHelper.raise(handle);
            }
            if (Math.abs(appliedOpacity - targetOpacity) > 0.002) {
                appliedOpacity = targetOpacity;
                GLFW.glfwSetWindowOpacity(handle, (float) Math.max(0.0, Math.min(1.0, appliedOpacity)));
            }
            // 抖动：围绕当前基准位置随机偏移，关闭时归位
            if (shakeOn && shakeAmp > 0) {
                long nowMs = System.currentTimeMillis();
                if (nowMs - shakeLastMs >= Math.max(16, shakeIntervalMs)) {
                    shakeLastMs = nowMs;
                    java.util.Random rnd = new java.util.Random();
                    shakeDx = rnd.nextInt(shakeAmp * 2 + 1) - shakeAmp;
                    shakeDy = rnd.nextInt(shakeAmp * 2 + 1) - shakeAmp;
                }
                GLFW.glfwSetWindowPos(handle, x + shakeDx, y + shakeDy);
            } else if (shakeDx != 0 || shakeDy != 0) {
                shakeDx = 0; shakeDy = 0;
                GLFW.glfwSetWindowPos(handle, x, y);
            }
        }

        // V3.36 任务栏分组代做（跨线程安全：只存值，主线程 tickAll 消费调 AUMID/图标）
        // null=无待办；""=恢复默认（与 MC 主窗口同组）；非空=组名
        volatile String pendingTaskbarGroup = null;
        volatile String pendingTaskbarIcon = null;  // 图标文件路径（空=mod 默认 LOGO；相对路径按存档 res/icons/ 解析）
        String currentTaskbarSig = null;     // 已应用的 组名+图标 签名（V3.37 值级去重：改任一项都重新应用，循环重复设同值才跳过）

        /** 设置显示源+抓帧间隔：""=纯背景+文字；"screen"=实时镜像主画面；"snapshot"=抓一帧后定格。 */
        void setSource(String src, int interval) {
            this.displaySource = (src == null) ? "" : src;
            this.screenInterval = interval > 0 ? interval : 10;
        }

        /** V3.34：设置 region 显示源（框选区域复制）+区域+抓帧间隔。 */
        void setRegion(int x, int y, int w, int h, int interval) {
            this.regionX = Math.max(0, x);
            this.regionY = Math.max(0, y);
            this.regionW = Math.max(1, w);
            this.regionH = Math.max(1, h);
            this.screenInterval = interval > 0 ? interval : 10;
            this.displaySource = "region";
        }

        /** V3.34：设置 region 显示效果（步进兼容版）：rotation 0-3=0°/90°/180°/270°顺时针；mirror 0=无 1=左右 2=上下。 */
        void setRegionEffect(int rotation, int mirror) {
            this.effectRotationDeg = (((rotation % 4) + 4) % 4) * 90f;
            this.effectMirror = mirror;
        }

        /** V3.35：设置 region 显示效果（任意角度）：degrees 顺时针度数（任意值，自动归一到 0-360）；mirror 同上。 */
        void setRegionEffectDeg(float degrees, int mirror) {
            this.effectRotationDeg = ((degrees % 360f) + 360f) % 360f;
            this.effectMirror = mirror;
        }

        /** V3.35：设置任意界面显示源：界面类简单名匹配（忽略大小写；Screen 后缀可省略）+抓帧间隔。 */
        void setCustomScreen(String name, int interval) {
            this.customScreenName = (name == null) ? "" : name.trim();
            this.screenInterval = interval > 0 ? interval : 10;
            this.displaySource = "custom";
        }

        /** V3.40：设置 8 点扭曲（CSV "x1,y1,...,x8,y8" 顺时针 LT T RT R RB B LB L，屏幕像素）；
 *  兼容旧 4 点（8 数，LT RT RB LB，边中自动=邻角中点）；空串/null 清除；非法清除。自动切 region 显示源。 */
        void setRegionWarp(String csv) {
            if (csv == null) { this.regionWarp = null; return; }
            String t = csv.trim();
            if (t.isEmpty()) { this.regionWarp = null; return; }
            String[] parts = t.split(",");
            int[] pts;
            if (parts.length == 16) {
                pts = new int[16];
                try {
                    for (int i = 0; i < 16; i++) pts[i] = Integer.parseInt(parts[i].trim());
                } catch (NumberFormatException e) { this.regionWarp = null; return; }
            } else if (parts.length == 8) {
                // 旧 4 角（LT RT RB LB）→ 扩展为 8 点（边中=邻角中点）
                int[] q = new int[8];
                try {
                    for (int i = 0; i < 8; i++) q[i] = Integer.parseInt(parts[i].trim());
                } catch (NumberFormatException e) { this.regionWarp = null; return; }
                pts = new int[16];
                // LT T RT R RB B LB L
                pts[0]=q[0]; pts[1]=q[1];
                pts[2]=(q[0]+q[2])/2; pts[3]=q[1];
                pts[4]=q[2]; pts[5]=q[3];
                pts[6]=q[2]; pts[7]=(q[3]+q[5])/2;
                pts[8]=q[4]; pts[9]=q[5];
                pts[10]=(q[6]+q[4])/2; pts[11]=q[5];
                pts[12]=q[6]; pts[13]=q[7];
                pts[14]=q[0]; pts[15]=(q[1]+q[7])/2;
            } else {
                this.regionWarp = null;
                return;
            }
            this.regionWarp = pts;
            this.regionLasso = null; // 互斥
            if (!"region".equals(this.displaySource)) this.displaySource = "region";
        }

        /** V3.40：设置套索（CSV "x1,y1,x2,y2,..." 屏幕像素，≥3 点即 ≥6 数）；
 *  空串/null 清除；非法/点数不足清除。圈内显示画面、圈外=窗口背景色。自动切 region 显示源。 */
        void setRegionLasso(String csv) {
            if (csv == null) { this.regionLasso = null; return; }
            String t = csv.trim();
            if (t.isEmpty()) { this.regionLasso = null; return; }
            String[] parts = t.split(",");
            if (parts.length < 6 || (parts.length % 2) != 0) { this.regionLasso = null; return; }
            int[] pts = new int[parts.length];
            try {
                for (int i = 0; i < parts.length; i++) pts[i] = Integer.parseInt(parts[i].trim());
            } catch (NumberFormatException e) {
                this.regionLasso = null;
                return;
            }
            this.regionLasso = pts;
            this.regionWarp = null; // 互斥
            if (!"region".equals(this.displaySource)) this.displaySource = "region";
        }

        /** V3.41：设置图片显示源：name=res/pictures/ 下相对路径或绝对路径；窗口尺寸自动跟随图片分辨率。 */
        void setPicture(String name) {
            stopVideo();
            stopSeq();
            beginContentSwitch();
            this.pictureName = (name == null) ? "" : name.trim();
            this.pictureLoaded = false;
            this.displaySource = "picture";
        }

        /** V3.41：设置视频显示源：name=res/videos/ 下 mp4；窗口尺寸自动跟随视频分辨率。失败=切回图片空屏并留日志。 */
        void setVideo(String name, boolean loop) {
            stopVideo();
            stopSeq();
            beginContentSwitch();
            this.videoName = (name == null) ? "" : name.trim();
            this.videoLoop = loop;
            this.displaySource = "video";
        }

        /** 编排：设置序列帧源：name=res/sequences/ 下目录名或绝对路径。 */
        void setSequence(String name, float fps, int step, boolean loop) {
            stopVideo();
            String n = (name == null) ? "" : name.trim();
            boolean reuse = seq != null && n.equals(seqName)
                    && seqFps == (fps <= 0 ? 30f : fps) && seqStep == Math.max(1, step) && seqLoop == loop;
            if (!reuse) stopSeq();
            seqName = n;
            seqFps = fps <= 0 ? 30f : fps;
            seqStep = Math.max(1, step);
            seqLoop = loop;
            if (!reuse) seqSizeApplied = false;
            beginContentSwitch();
            displaySource = "sequence";
        }

        /** 预载：只建解码器并解前几帧，不切显示源（编排 preload 用）。 */
        void prepareSequence(String name, float fps, int step, boolean loop) {
            String n = (name == null) ? "" : name.trim();
            if (seq != null && n.equals(seqName)) return;
            stopSeq();
            seqName = n;
            seqFps = fps <= 0 ? 30f : fps;
            seqStep = Math.max(1, step);
            seqLoop = loop;
            seqSizeApplied = false;
            java.io.File d = resolveSeqDir(n);
            if (d.isDirectory()) {
                seq = new SequenceFrames(d, seqFps, seqStep, seqLoop);
                seq.preload(6);
            }
        }

        /** 停掉序列帧（切源/清屏时调）。 */
        void stopSeq() {
            SequenceFrames s = seq;
            seq = null;
            if (s != null) s.close();
        }

        /** 内容切换：让上一张底图参与 120ms 交叉淡化（主线程渲染时真正搬运纹理）。 */
        void beginContentSwitch() {
            if (imgTex != 0 || prevTex != 0) crossfadePending = true;
        }

        /** 停止视频播放（切源/清屏时调）。 */
        void stopVideo() {
            VideoPlayer vp = this.videoPlayer;
            this.videoPlayer = null;
            if (vp != null) {
                vp.stop();
            }
        }

        /** 请求销毁（主线程代做）。跨线程安全：只设标志。 */
        void requestDestroy() { this.pendingDestroy = true; }

        /** 请求移动到 (x,y)（主线程代做 glfwSetWindowPos）。跨线程安全：只设数值。 */
        void requestMove(int x, int y) { this.pendingMoveX = x; this.pendingMoveY = y; }

        /** 请求缩放到 (w,h)（主线程代做 glfwSetWindowSize+清屏）。跨线程安全：只设数值。 */
        void requestResize(int w, int h) {
            this.pendingResizeW = Math.max(32, w);
            this.pendingResizeH = Math.max(32, h);
        }

        /** 当前基准尺寸：有未消费的缩放请求时以请求值为准（连续逐帧缩放不丢增量）。 */
        int baseWidth() { return pendingResizeW > 0 ? pendingResizeW : width; }

        int baseHeight() { return pendingResizeH > 0 ? pendingResizeH : height; }

        /** 当前基准位置：有未消费的移动请求时以请求值为准（连续逐帧移动不丢增量）。 */
        int baseX() { return pendingMoveX != -999 ? pendingMoveX : x; }

        int baseY() { return pendingMoveY != -999 ? pendingMoveY : y; }

        /** V3.36：请求设置任务栏分组（主线程代做 AUMID+图标）。group 空串=恢复默认（与 MC 主窗口同组）。
 *  V3.37：iconPath 相对路径=存档 res/icons/ 下（如 map.png）；绝对路径直用；空/找不到=mod 默认 LOGO。 */
        void requestTaskbarGroup(String group, String iconPath) {
            this.pendingTaskbarGroup = (group == null) ? "" : group;
            this.pendingTaskbarIcon = iconPath;
        }

        /** 主线程消费：应用任务栏分组（AUMID 分组+图标）。值级去重（图标可重复设置，改了就生效）；
 *  图标三级：①指定文件（相对→res/icons/，绝对→直用）→ ②空/找不到=mod 默认 LOGO → ③组名空=恢复默认+清图标。 */
        void applyTaskbarGroup() {
            if (destroyed || !created || handle == 0L) {
                pendingTaskbarGroup = null;
                return;
            }
            String group = pendingTaskbarGroup;
            String icon = pendingTaskbarIcon;
            pendingTaskbarGroup = null;
            pendingTaskbarIcon = null;
            if (group == null) return;
            String sig = group + "\u0000" + (icon == null ? "" : icon);
            if (sig.equals(currentTaskbarSig)) return; // 值完全相同才跳过（改图标会重应用）
            currentTaskbarSig = sig;
            try {
                if (group.isEmpty()) {
                    // 恢复默认：清 AUMID（回到 MC 主窗口组）+清图标
                    TaskbarGroupHelper.setGroup(handle, null);
                    TaskbarGroupHelper.resetIcon(handle);
                } else {
                    // AUMID：CodeBlockMod.<sanitized>.<hash 防碰撞>
                    String safe = group.replaceAll("[^A-Za-z0-9._-]", "_");
                    if (safe.isEmpty() || !Character.isLetter(safe.charAt(0))) safe = "G" + safe;
                    String aumid = "CodeBlockMod." + safe + "." + Integer.toHexString(group.hashCode());
                    TaskbarGroupHelper.setGroup(handle, aumid);
                    boolean iconOk = false;
                    if (icon != null && !icon.isEmpty()) {
                        String path = icon;
                        boolean abs = icon.matches("^[A-Za-z]:[\\\\/].*") || icon.startsWith("\\\\\\\\") || icon.startsWith("/");
                        if (!abs) {
                            path = codeblockmod.util.CodeBlockPaths.iconsDir().resolve(icon).toString();
                        }
                        iconOk = TaskbarGroupHelper.setIconFromFile(handle, path);
                        if (!iconOk) {
                            System.out.println("[CodeBlockMod] 图标未找到，使用默认 LOGO: " + icon
                                    + (abs ? "（绝对路径）" : "（已按存档 res/icons/ 相对路径解析）"));
                        }
                    }
                    if (!iconOk) {
                        TaskbarGroupHelper.setIconFromMod(handle);
                    }
                }
            } catch (Throwable t) {
                System.out.println("[CodeBlockMod] 任务栏分组应用失败(" + group + "): " + t);
            }
        }

        /** 清屏：清掉窗口内所有显示内容（文字 + 画面镜像），恢复纯背景色；窗口本身不关闭。跨线程安全。 */
        void clearContent() {
            setText("");
            this.displaySource = "";
            stopVideo();
            pictureLoaded = false;
            videoBroken = false;
            mediaResizeApplied = false;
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
                // 重置 hint 到默认值，避免上一个窗口的 GLFW_FLOATING/FOCUS_ON_SHOW 等 hint
                // 泄漏到后续创建的窗口（hint 是 GLFW 全局状态）
                GLFW.glfwDefaultWindowHints();
                // 编排窗口：创建即隐藏，等时间轴 show
                if (initialHidden) {
                    GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
                    scriptHidden = true;
                }
                // 创建前设 hint：默认后台模式 → 显示时不抢焦点、初始不获焦点
                if (!focusable) {
                    GLFW.glfwWindowHint(GLFW.GLFW_FOCUS_ON_SHOW, GLFW.GLFW_FALSE);
                    GLFW.glfwWindowHint(GLFW.GLFW_FOCUSED, GLFW.GLFW_FALSE);
                }
                // 置顶：GLFW 3.5 起 GLFW_FLOATING 是 hint-only 属性，必须在创建前设
                GLFW.glfwWindowHint(GLFW.GLFW_FLOATING, alwaysOnTop ? GLFW.GLFW_TRUE : GLFW.GLFW_FALSE);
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
                // Vulkan 渲染后端下 MC 主窗口是 GLFW_NO_API，新建窗口同样没有 OpenGL 上下文，
                // 此时直接调 GL 会让 JVM 原生层 FATAL abort（整个游戏崩掉）。
                // 这里先确认上下文真的切换成功，失败就销毁窗口并放弃创建。
                if (GLFW.glfwGetCurrentContext() != handle) {
                    glUnavailable = true;
                    if (!noGlContextWarned) {
                        noGlContextWarned = true;
                        System.err.println("[CodeBlockMod] 当前渲染后端没有可用的 OpenGL 上下文（Vulkan 后端），"
                                + "已跳过第二窗口创建；如需第二窗口功能，请在视频设置/options.txt 里把图形后端切回 OpenGL。");
                    }
                    GLFW.glfwDestroyWindow(handle);
                    handle = 0L;
                    created = false;
                    return false;
                }
                GL11.glViewport(0, 0, width, height);

                // 兜底：创建后显式设置焦点属性（对已存在的窗口同样生效）
                if (!focusable) {
                    GLFW.glfwSetWindowAttrib(handle, GLFW.GLFW_FOCUS_ON_SHOW, GLFW.GLFW_FALSE);
                    // 注：GLFW_FOCUSED 是只读属性不能 set（原 set 是 65539 GLFW 错误来源，已移除）
                    // noActivate 不自动设——用户需要点击窗口聚焦操作（触屏场景）
                }

                // 挂回调（注意：回调在主线程 poll 时执行，此时 current context 是主窗口——
                // 这里只更新尺寸字段，绝不能调 GL（会设到主窗口 context）。
                // 小窗口 context 的 viewport 由 tick() 每帧按最新字段同步）
                sizeCb = new GLFWWindowSizeCallback() {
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
                    closeCb = new GLFWWindowCloseCallback() {
                        @Override public void invoke(long window) {
                            if (window == selfHandle) {
                                SecondWindowManager.getInstance().markClosedByUser(selfHandle);
                            }
                        }
                    };
                    GLFW.glfwSetWindowCloseCallback(handle, closeCb);
                }

                // 位置
                GLFW.glfwSetWindowPos(handle, x, y);
                // 点击不抢焦点（WS_EX_NOACTIVATE）：点小窗不把主窗口挤到后台、不触发 MC 暂停
                if (noActivate) TaskbarGroupHelper.setNoActivate(handle, true);
                // 尺寸可拖拽（resizable 参数在 createWindow 时由 GLFW 控制；这里通过 setWindowSizeCallback 已允许 resize）
                // 若 resizable=false，限制窗口尺寸=初始值（用 framebuffer 回调 + 固定 size 较麻烦，简化：resizable 仅作为语义标志）

                if (!initialHidden) GLFW.glfwShowWindow(handle);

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

        /** 改变窗口尺寸（立即生效）。只改窗口尺寸，不再在这里清屏+swap：
         *  逐帧缩放动画时每帧多一次 swap 会闪，且 viewport 由 renderTick 每帧同步。 */
        void resize(int w, int h) {
            if (handle == 0L) return;
            width = w; height = h;
            GLFW.glfwSetWindowSize(handle, w, h);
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
                if (prevTex != 0) { GL11.glDeleteTextures(prevTex); prevTex = 0; }
                if (canvasTex != 0) { GL11.glDeleteTextures(canvasTex); canvasTex = 0; }
                if (whiteTex != 0) { GL11.glDeleteTextures(whiteTex); whiteTex = 0; }
                stopSeq();
                frameBuf = null;
                releaseShareResources();
                if (textVao != 0) { GL30.glDeleteVertexArrays(textVao); textVao = 0; }
                if (textVbo != 0) { GL15.glDeleteBuffers(textVbo); textVbo = 0; }
                if (textShader != 0) { GL20.glDeleteProgram(textShader); textShader = 0; }
            } finally {
                GLFW.glfwDestroyWindow(selfHandle);
                handle = 0L;
                created = false;
                // 释放 GLFW 回调持有的 native thunk（不 free 会持续泄漏 native 内存，
                // AWA 的 GUI/F3 窗频繁创建销毁尤甚）
                if (sizeCb != null) { sizeCb.free(); sizeCb = null; }
                if (closeCb != null) { closeCb.free(); closeCb = null; }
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

        /** V3.30：渲染一帧窗口内容（由 renderFrame RETURN 帧级驱动，替代旧 END_CLIENT_TICK 20Hz）。
         *  切上下文清屏+渲染镜像+文字+swap+恢复主 ctx。 */
        void renderTick() {
            if (!created || destroyed || handle == 0L) return;
            long prevCtx = GLFW.glfwGetCurrentContext();
            GLFW.glfwMakeContextCurrent(handle);
            try {
                // 动态 VSync（防双窗 VSync 互锁掉帧）：
                // 前提——游戏设置里开了垂直同步；没开则小窗口也一律不开（跟随玩家设置）。
                // 开了的情况下：小窗有焦点开 vsync（流畅），无焦点关（不与主窗口互锁等同步信号）。
                // 值级去重，状态切换才调 glfwSwapInterval。
                boolean focusedNow = GLFW.glfwGetWindowAttrib(handle, GLFW.GLFW_FOCUSED) != 0;
                int wantVsync = (gameVsyncOn() && focusedNow) ? 1 : 0;
                if (wantVsync != appliedVSync) {
                    appliedVSync = wantVsync;
                    GLFW.glfwSwapInterval(wantVsync);
                }
                // ⚠️ 每帧同步 viewport 到当前窗口尺寸：viewport 是 context 状态，resize 回调无法设到本 context
                //（回调时 current 是主窗口），不同步会导致窗口拖大后内容卡在创建尺寸的 viewport 区域里，
                // 字相对窗口反向缩放（窗口大字占比小）。纹理尺寸=width×height，viewport 同步保证 1:1 显示。
                GL11.glViewport(0, 0, Math.max(1, width), Math.max(1, height));
                // 内容切换：把上一帧底图纹理转存为交叉淡化用的 prevTex（必须在清屏前，纹理属于本 context）
                if (crossfadePending) {
                    crossfadePending = false;
                    if (prevTex != 0) GL11.glDeleteTextures(prevTex);
                    prevTex = imgTex; prevTexW = imgTexW; prevTexH = imgTexH;
                    imgTex = 0; imgTexW = 0; imgTexH = 0;
                    crossfadeStartNs = System.nanoTime();
                }
                if (canvasTexReleasePending) {
                    canvasTexReleasePending = false;
                    if (canvasTex != 0) { GL11.glDeleteTextures(canvasTex); canvasTex = 0; canvasTexW = 0; canvasTexH = 0; }
                }
                GL11.glClearColor(r, g, b, a);
                GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
                renderScreenMirror();   // 主画面镜像打底（displaySource="screen" 时）
                renderCanvasOverlay();  // 装饰层（文字/图形）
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
            drawFittedQuad(texId, texW, texH, 1f, 0f);
        }

        /** letterbox 绘制 + 透明度/旋转。 */
        private void drawFittedQuad(int texId, int texW, int texH, float alpha, float rotRad) {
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
            drawQuad(texId, hw, hh, alpha, rotRad);
        }

        /** 序列帧目录解析：绝对路径直用；相对=res/sequences/名。 */
        private static java.io.File resolveSeqDir(String name) {
            String p = resolveMediaPath(name, codeblockmod.util.CodeBlockPaths.sequencesDir());
            return new java.io.File(p);
        }

        /** 内容旋转角度（弧度，顺时针）；按时间累积，只对图片/序列帧生效。 */
        private float rotationRadians() {
            long now = System.nanoTime();
            double dt = Math.min(0.25, (now - lastRotNs) / 1_000_000_000.0);
            lastRotNs = now;
            if (contentRotDegPerSec != 0f) contentRotDeg += contentRotDegPerSec * dt;
            double deg = ((contentRotDeg % 360.0) + 360.0) % 360.0;
            return (float) Math.toRadians(deg);
        }

        /** 内容交叉淡化：把上一张底图按剩余透明度叠在新内容上；结束即释放。 */
        private void drawCrossfadeOverlay() {
            if (prevTex == 0) return;
            double t = (System.nanoTime() - crossfadeStartNs) / (double) Math.max(1, crossfadeDurNs);
            if (t >= 1.0) {
                GL11.glDeleteTextures(prevTex);
                prevTex = 0; prevTexW = 0; prevTexH = 0;
                return;
            }
            drawFittedQuad(prevTex, prevTexW, prevTexH, (float) (1.0 - t), 0f);
        }

        /** 设置装饰层（null=清除）。 */
        void setCanvas(WindowCanvas c) {
            canvas = c;
            canvasDirty = true;
            canvasLastRenderNs = 0L;
        }

        /** 清除装饰层。 */
        void clearCanvas() {
            canvas = null;
            canvasDirty = false;
            canvasPending = null;
            canvasTexReleasePending = true;
        }

        /** 渲染装饰层：后台 AWT 出图，渲染线程只负责上传与贴图。 */
        private void renderCanvasOverlay() {
            WindowCanvas c = canvas;
            if (c == null || c.isEmpty()) {
                if (canvasTex != 0) { GL11.glDeleteTextures(canvasTex); canvasTex = 0; canvasTexW = 0; canvasTexH = 0; }
                return;
            }
            long now = System.nanoTime();
            boolean due = canvasDirty || (c.hasJitter() && now - canvasLastRenderNs > 80_000_000L);
            if (due && !canvasRendering) {
                canvasRendering = true;
                canvasDirty = false;
                canvasLastRenderNs = now;
                final int w = Math.max(1, width), h = Math.max(1, height);
                final WindowCanvas cc = c;
                CANVAS_EXEC.submit(() -> {
                    try {
                        canvasPending = cc.render(w, h, now);
                    } catch (Throwable ignored) {
                    } finally {
                        canvasRendering = false;
                    }
                });
            }
            java.awt.image.BufferedImage img = canvasPending;
            if (img != null) {
                canvasPending = null;
                uploadCanvas(img);
            }
            if (canvasTex != 0) drawFullscreenQuad(canvasTex);
        }

        volatile boolean canvasTexReleasePending = false;

        /** 上传装饰层画布到本窗口纹理。 */
        private void uploadCanvas(java.awt.image.BufferedImage img) {
            int w = img.getWidth(), h = img.getHeight();
            int[] argb = img.getRGB(0, 0, w, h, null, 0, w);
            int need = w * h * 4;
            ByteBuffer buf = frameBuf;
            if (buf == null || buf.capacity() < need) {
                buf = ByteBuffer.allocateDirect(need).order(ByteOrder.nativeOrder());
                frameBuf = buf;
            }
            fillRgbaFlipped(buf, argb, w, h);
            if (canvasTex == 0 || w != canvasTexW || h != canvasTexH) {
                if (canvasTex != 0) GL11.glDeleteTextures(canvasTex);
                canvasTex = GL11.glGenTextures();
                canvasTexW = w; canvasTexH = h;
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, canvasTex);
                GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, w, h, 0,
                        GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
            } else {
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, canvasTex);
                GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
                GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, w, h,
                        GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
            }
        }

        /** ARGB 像素 → 复用缓冲 → 上传（序列帧用）。 */
        private void uploadArgb(int[] argb, int w, int h) {
            if (argb == null || w <= 0 || h <= 0) return;
            int need = w * h * 4;
            ByteBuffer buf = frameBuf;
            if (buf == null || buf.capacity() < need) {
                buf = ByteBuffer.allocateDirect(need).order(ByteOrder.nativeOrder());
                frameBuf = buf;
            }
            fillRgbaFlipped(buf, argb, w, h);
            uploadImageTexture(buf, w, h);
        }

        /** ARGB(int, 行 0=图片顶部) → RGBA 字节，并按行倒序写入。
         *  共用四边形的 UV(0,0) 落在窗口底部，纹理第 0 行显示在最下方，
         *  所以顶部优先的图片必须倒序上传（与 rebuildTextTexture 的 Y 翻转同一约定），否则画面上下颠倒。 */
        private static void fillRgbaFlipped(ByteBuffer buf, int[] argb, int w, int h) {
            if (buf == null || argb == null || w <= 0 || h <= 0) return;
            if (argb.length < w * h) return;
            buf.clear();
            for (int y = h - 1; y >= 0; y--) {
                int base = y * w;
                for (int x = 0; x < w; x++) {
                    int p = argb[base + x];
                    buf.put((byte) ((p >>> 16) & 0xFF));
                    buf.put((byte) ((p >>> 8) & 0xFF));
                    buf.put((byte) (p & 0xFF));
                    buf.put((byte) ((p >>> 24) & 0xFF));
                }
            }
            buf.flip();
        }

        /** V3.40：8 点扭曲网格绘制（Coons patch）。窗口内 3x3 基准点+偏移缩放 → 4 条二次贝塞尔边界曲线
         *  （每边=两角+边中共 3 控制点）→ Coons 补间内部 → 8x8 网格每格 2 三角形，TRIANGLES 一次画完。
         *  4 点时代（4 角等价）退化检查：边中=直线控制 → 双线性，语义与旧版一致且更平滑（无对角折痕）。 */
        private void drawWarpedMesh(int texId, int rw, int rh, int rx, int ry) {
            int[] wp = regionWarp;
            if (wp == null || wp.length < 16 || texId == 0 || imgTexW <= 0 || imgTexH <= 0) return;
            float winW = Math.max(1, width), winH = Math.max(1, height);
            float kx = winW / rw, ky = winH / rh;
            int cx = rx + rw / 2, cy = ry + rh / 2;
            // 选框基准 3x3（屏幕像素，顺时针 LT T RT R RB B LB L）
            int[][] selB = {{rx, ry}, {cx, ry}, {rx + rw, ry}, {rx + rw, cy}, {rx + rw, ry + rh}, {cx, ry + rh}, {rx, ry + rh}, {rx, cy}};
            // 窗口基准 3x3（像素，y 向下）
            float hw = winW / 2f, hh = winH / 2f;
            float[][] winB = {{0, 0}, {hw, 0}, {winW, 0}, {winW, hh}, {winW, winH}, {hw, winH}, {0, winH}, {0, hh}};
            // 窗口实际 8 控制点 Q[i] = 基准 + (wp - selBase)×k
            float[] qx = new float[8], qy = new float[8];
            for (int i = 0; i < 8; i++) {
                qx[i] = winB[i][0] + (wp[i * 2] - selB[i][0]) * kx;
                qy[i] = winB[i][1] + (wp[i * 2 + 1] - selB[i][1]) * ky;
            }
            // 纹理区域 UV（u 参数 0→1 = 区域左→右；v 参数 0=顶边(v1 大)→1=底边(v0)）
            float u0 = rx / (float) imgTexW, u1 = (rx + rw) / (float) imgTexW;
            float vTop = (imgTexH - ry) / (float) imgTexH, vBot = (imgTexH - ry - rh) / (float) imgTexH;
            // 网格
            final int N = 8;
            float[] verts = new float[N * N * 6 * 4];
            int vi = 0;
            for (int j = 0; j < N; j++) {
                float v0 = j / (float) N, v1p = (j + 1) / (float) N;
                for (int i = 0; i < N; i++) {
                    float u0p = i / (float) N, u1p = (i + 1) / (float) N;
                    float[] s00 = coons(qx, qy, u0p, v0), s10 = coons(qx, qy, u1p, v0);
                    float[] s01 = coons(qx, qy, u0p, v1p), s11 = coons(qx, qy, u1p, v1p);
                    float[][] sq = {s00, s10, s01, s11}; // 00 10 01 11（窗口像素）
                    float[][] uv = {
                            {u0p, v0}, {u1p, v0}, {u0p, v1p}, {u1p, v1p}
                    };
                    // 两三角形：00-10-11 与 00-11-01（NDC 转换在顶点拾取时做）
                    int[] t1 = {0, 1, 3}, t2 = {0, 3, 2};
                    for (int t : t1) {
                        verts[vi++] = sq[t][0] / winW * 2f - 1f;
                        verts[vi++] = 1f - sq[t][1] / winH * 2f;
                        verts[vi++] = uvToTex(uv[t][0], u0, u1);
                        verts[vi++] = uvToTexV(uv[t][1], vTop, vBot);
                    }
                    for (int t : t2) {
                        verts[vi++] = sq[t][0] / winW * 2f - 1f;
                        verts[vi++] = 1f - sq[t][1] / winH * 2f;
                        verts[vi++] = uvToTex(uv[t][0], u0, u1);
                        verts[vi++] = uvToTexV(uv[t][1], vTop, vBot);
                    }
                }
            }
            ensureQuadPipeline();
            if (textShader == 0 || textVao == 0) return;
            GL11.glClearColor(0f, 0f, 0f, 1f);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            drawTriangleSoup(texId, verts, vi / 4);
        }

        /** u 参数→纹理 u；v 参数→纹理 v（0=顶边 vTop，1=底边 vBot，线性）。 */
        private static float uvToTex(float u, float tu0, float tu1) { return tu0 + (tu1 - tu0) * u; }
        private static float uvToTexV(float v, float vTop, float vBot) { return vTop + (vBot - vTop) * v; }

        /** Coons patch：四条二次贝塞尔边 + 双线性修正。qx/qy=8 控制点（LT T RT R RB B LB L）。 */
        private static float[] coons(float[] qx, float[] qy, float u, float v) {
            // 边曲线（屏幕像素 y 向下）：top(u)=LT→T→RT；bottom(u)=LB→B→RB；left(v)=LT→L→LB；right(v)=RT→R→RB
            float[] top = qBez(qx, qy, 0, 1, 2, u);   // LT T RT
            float[] bot = qBez(qx, qy, 6, 5, 4, u);   // LB B RB
            float[] lef = qBez(qx, qy, 0, 7, 6, v);   // LT L LB
            float[] rig = qBez(qx, qy, 2, 3, 4, v);   // RT R RB
            // Coons：S = (1-v)top + v*bottom + (1-u)left + u*right - bilinear(四角)
            float x = (1 - v) * top[0] + v * bot[0] + (1 - u) * lef[0] + u * rig[0]
                    - bilin(qx[0], qx[2], qx[6], qx[4], u, v);
            float y = (1 - v) * top[1] + v * bot[1] + (1 - u) * lef[1] + u * rig[1]
                    - bilin(qy[0], qy[2], qy[6], qy[4], u, v);
            return new float[]{x, y};
        }

        /** 双线性：LT RT LB RB 四角。 */
        private static float bilin(float lt, float rt, float lb, float rb, float u, float v) {
            return (1 - u) * (1 - v) * lt + u * (1 - v) * rt + (1 - u) * v * lb + u * v * rb;
        }

        /** 二次贝塞尔：控制点 a,b,c（qx/qy 数组下标），t∈[0,1]。 */
        private static float[] qBez(float[] q, float[] r, int a, int b, int c, float t) {
            float it = 1 - t;
            return new float[]{
                    it * it * q[a] + 2 * it * t * q[b] + t * t * q[c],
                    it * it * r[a] + 2 * it * t * r[b] + t * t * r[c]
            };
        }

        /** V3.40：套索绘制——ear-clipping 三角化多边形，圈内显示画面、圈外=窗口背景色。
         *  显示映射：套索包围盒 letterbox 等比居中到窗口；三角形顶点=多边形点映射，UV=点直接对应整幅纹理。 */
        private void drawLassoMesh(int texId) {
            int[] lp = regionLasso;
            if (lp == null || lp.length < 6 || texId == 0 || imgTexW <= 0 || imgTexH <= 0) return;
            int n = lp.length / 2;
            float winW = Math.max(1, width), winH = Math.max(1, height);
            // 包围盒
            float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
            for (int i = 0; i < n; i++) {
                minX = Math.min(minX, lp[i * 2]); maxX = Math.max(maxX, lp[i * 2]);
                minY = Math.min(minY, lp[i * 2 + 1]); maxY = Math.max(maxY, lp[i * 2 + 1]);
            }
            float bw = maxX - minX, bh = maxY - minY;
            if (bw < 1 || bh < 1) return;
            float sc = Math.min(winW / bw, winH / bh);
            float offX = (winW - bw * sc) / 2f, offY = (winH - bh * sc) / 2f;
            // 窗口像素坐标点集
            float[] xs = new float[n], ys = new float[n];
            for (int i = 0; i < n; i++) {
                xs[i] = offX + (lp[i * 2] - minX) * sc;
                ys[i] = offY + (lp[i * 2 + 1] - minY) * sc;
            }
            // 统一绕向（area>0）
            if (polyArea(xs, ys) < 0) {
                for (int i = 0, j = n - 1; i < j; i++, j--) {
                    float t = xs[i]; xs[i] = xs[j]; xs[j] = t;
                    t = ys[i]; ys[i] = ys[j]; ys[j] = t;
                }
            }
            int[] tris = earClip(xs, ys, n);
            if (tris == null || tris.length < 3) return;
            // 三角形顶点（NDC+UV）；UV：点=屏幕像素=纹理像素坐标（v 翻转：行0=底部）
            float[] verts = new float[tris.length * 4];
            int vi = 0;
            for (int idx : tris) {
                float nx = xs[idx] / winW * 2f - 1f;
                float ny = 1f - ys[idx] / winH * 2f;
                float u = lp[idx * 2] / (float) imgTexW;
                float v = 1f - lp[idx * 2 + 1] / (float) imgTexH;
                verts[vi++] = nx; verts[vi++] = ny; verts[vi++] = u; verts[vi++] = v;
            }
            ensureQuadPipeline();
            if (textShader == 0 || textVao == 0) return;
            // 圈外=窗口背景色（用户可设 setBackgroundColor）
            GL11.glClearColor(r, g, b, a);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            drawTriangleSoup(texId, verts, vi / 4);
        }

        /** 多边形有向面积（2×面积，未除2）。 */
        private static float polyArea(float[] xs, float[] ys) {
            float s = 0;
            int n = xs.length;
            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n;
                s += xs[i] * ys[j] - xs[j] * ys[i];
            }
            return s;
        }

        /** 叉积 (B-A)×(C-A) 在 2D。 */
        private static float cross2(float ax, float ay, float bx, float by, float cx, float cy) {
            return (bx - ax) * (cy - ay) - (by - ay) * (cx - ax);
        }

        /** 点 p 是否在三角形 abc 内（含边，用同侧法，三角形已被保证方向一致）。 */
        private static boolean pointInTri(float[] xs, float[] ys, int p, int a, int b, int c) {
            float d1 = cross2(xs[a], ys[a], xs[b], ys[b], xs[p], ys[p]);
            float d2 = cross2(xs[b], ys[b], xs[c], ys[c], xs[p], ys[p]);
            float d3 = cross2(xs[c], ys[c], xs[a], ys[a], xs[p], ys[p]);
            boolean neg = d1 < 0 || d2 < 0 || d3 < 0;
            boolean pos = d1 > 0 || d2 > 0 || d3 > 0;
            return !(neg && pos);
        }

        /** 耳剪法三角化（返回索引三角形 [i0,i1,i2,...]，失败 null）。要求点序 area>0（drawLassoMesh 已统一）。 */
        private static int[] earClip(float[] xs, float[] ys, int n) {
            if (n < 3) return null;
            int[] idx = new int[n];
            for (int i = 0; i < n; i++) idx[i] = i;
            int m = n;
            int[] tris = new int[(n - 2) * 3];
            int tc = 0;
            int guard = 0;
            int limit = n * n + n;
            while (m > 2 && guard++ < limit) {
                boolean clipped = false;
                for (int k = 0; k < m; k++) {
                    int i0 = idx[(k + m - 1) % m];
                    int i1 = idx[k];
                    int i2 = idx[(k + 1) % m];
                    if (cross2(xs[i0], ys[i0], xs[i1], ys[i1], xs[i2], ys[i2]) <= 1e-6f) continue; // 凹/共线
                    boolean bad = false;
                    for (int t = 0; t < m; t++) {
                        int p = idx[t];
                        if (p == i0 || p == i1 || p == i2) continue;
                        if (pointInTri(xs, ys, p, i0, i1, i2)) { bad = true; break; }
                    }
                    if (bad) continue;
                    tris[tc++] = i0; tris[tc++] = i1; tris[tc++] = i2;
                    System.arraycopy(idx, k + 1, idx, k, m - k - 1);
                    m--;
                    clipped = true;
                    break;
                }
                if (!clipped) {
                    // 退化（共线点过多）：剪掉一个点防死循环
                    if (m > 3) {
                        System.arraycopy(idx, 1, idx, 0, m - 1);
                        m--;
                    } else {
                        break;
                    }
                }
            }
            if (tc < tris.length) {
                int[] trimmed = new int[tc];
                System.arraycopy(tris, 0, trimmed, 0, tc);
                return tc >= 3 ? trimmed : null;
            }
            return tris;
        }

        /** 公共：三角面 soup 一次绘制（verts=[x,y,u,v]*count，GL_TRIANGLES）。 */
        private void drawTriangleSoup(int texId, float[] verts, int count) {
            if (texId == 0 || count < 3) return;
            ByteBuffer qb = ByteBuffer.allocateDirect(count * 16).order(ByteOrder.nativeOrder());
            for (int i = 0; i < count * 4; i++) qb.putFloat(verts[i]);
            qb.flip();
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, textVbo);
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, qb, GL15.GL_DYNAMIC_DRAW);
            GL20.glUseProgram(textShader);
            int uTex = GL20.glGetUniformLocation(textShader, "uTex");
            GL20.glUniform1i(uTex, 0);
            GL20.glUniform1f(GL20.glGetUniformLocation(textShader, "uAlpha"), 1f);
            GL20.glUniform1f(GL20.glGetUniformLocation(textShader, "uRot"), 0f);
            GL30.glBindVertexArray(textVao);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texId);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, count);
            GL30.glBindVertexArray(0);
            GL20.glUseProgram(0);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        }

        /** 绘制带纹理的 NDC 四边形（halfW/halfH=1 为铺满窗口）。
         *  每次重写 VBO 数据（GL_DYNAMIC_DRAW）：HUD letterbox 与文字铺满共用同一 VBO，靠每次写入保证不串。 */
        private void drawQuad(int texId, float halfW, float halfH) {
            drawQuad(texId, halfW, halfH, 1f, 0f);
        }

        /** 带整体透明度与纹理旋转（弧度）的四边形绘制。 */
        private void drawQuad(int texId, float halfW, float halfH, float alpha, float rotRad) {
            pboStatDraw++;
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
            GL20.glUniform1f(GL20.glGetUniformLocation(textShader, "uAlpha"), Math.max(0f, Math.min(1f, alpha)));
            GL20.glUniform1f(GL20.glGetUniformLocation(textShader, "uRot"), rotRad);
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

        /** AWA：窗口中心叠加反色十字准星（1x1 白纹理 + ONE_MINUS_DST_COLOR 反色混合，
         *  与 vanilla 准星反色效果一致：亮底显黑、暗底显白，任何世界画面下都可见）。
         *  尺寸跟窗口短边 1/17（≈vanilla 15px/255 GUI 高），clamp [14,64]。需已 makeContextCurrent。 */
        private void drawCrosshairOverlay() {
            if (width < 8 || height < 8) return;   // 最小化/极小尺寸除零防护
            ensureQuadPipeline();
            if (textShader == 0 || textVao == 0) return;
            if (whiteTex == 0) {
                whiteTex = GL11.glGenTextures();
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, whiteTex);
                GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
                ByteBuffer px = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder());
                px.put((byte) 0xFF).put((byte) 0xFF).put((byte) 0xFF).put((byte) 0xFF).flip();
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, 1, 1, 0,
                        GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, px);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
            }
            float len = Math.max(14f, Math.min(64f, Math.min(width, height) / 17f)); // 十字总长(px)
            float th = Math.max(2f, len / 6f);                                       // 臂粗(px)
            // 像素 → NDC 半尺寸（NDC ±1 = 窗口半宽/半高，即 px 宽/窗口宽）
            drawSolidRectNDC(-len / width, -th / height, len / width, th / height);   // 横臂
            drawSolidRectNDC(-th / width, -len / height, th / width, len / height);   // 竖臂
        }

        /** 用共享四边形管线画一个反色混合的纯色 NDC 矩形（准星用；画完恢复常规 alpha 混合）。 */
        private void drawSolidRectNDC(float x0, float y0, float x1, float y1) {
            float[] quad = {
                x0, y0, 0f, 0f,   // 左下
                x1, y0, 1f, 0f,   // 右下
                x0, y1, 0f, 1f,   // 左上
                x1, y1, 1f, 1f    // 右上
            };
            ByteBuffer qb = ByteBuffer.allocateDirect(quad.length * 4).order(ByteOrder.nativeOrder());
            for (float f : quad) qb.putFloat(f);
            qb.flip();
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, textVbo);
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, qb, GL15.GL_DYNAMIC_DRAW);
            GL20.glUseProgram(textShader);
            int uTex = GL20.glGetUniformLocation(textShader, "uTex");
            GL20.glUniform1i(uTex, 0);
            GL20.glUniform1f(GL20.glGetUniformLocation(textShader, "uAlpha"), 1f);
            GL20.glUniform1f(GL20.glGetUniformLocation(textShader, "uRot"), 0f);
            GL30.glBindVertexArray(textVao);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, whiteTex);
            GL11.glEnable(GL11.GL_BLEND);
            // 反色混合：src=白 → dst' = 1-dst（同 vanilla 准星 RENDER_TYPE_CROSSHAIR 视觉）
            GL11.glBlendFunc(GL11.GL_ONE_MINUS_DST_COLOR, GL11.GL_ONE_MINUS_SRC_COLOR);
            GL11.glDrawArrays(GL11.GL_TRIANGLE_STRIP, 0, 4);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL30.glBindVertexArray(0);
            GL20.glUseProgram(0);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        }

        /** V3.34：绘制框选区域（UV 子矩形裁剪 + 旋转/镜像效果 + letterbox 保比例居中）。
         *  坐标系：regionX/Y/W/H 为屏幕像素坐标（左上原点，与 GUI 一致）；imgTex 行 0=画面底部（GL 原序）。
         *  效果零渲染开销：区域裁剪=UV 子矩形；旋转 0/90/180/270=UV 角标重排；镜像=u/v 轴翻转。
         *  letterbox 宽高比按旋转后区域宽高算（90/270 时宽高互换），不匹配时黑边居中。 */
        private void drawRegionQuad(int texId) {
            if (texId == 0 || imgTexW <= 0 || imgTexH <= 0) return;
            // 区域裁剪到纹理范围内
            int rw = Math.min(Math.max(1, regionW), imgTexW);
            int rh = Math.min(Math.max(1, regionH), imgTexH);
            int rx = Math.min(Math.max(0, regionX), imgTexW - rw);
            int ry = Math.min(Math.max(0, regionY), imgTexH - rh);
            // 屏幕坐标（左上原点）→ 纹理 UV：纹理行 0=画面底部 → 屏 y 大 = v 大（顶部）
            float u0 = rx / (float) imgTexW;
            float u1 = (rx + rw) / (float) imgTexW;
            float v0 = (imgTexH - ry - rh) / (float) imgTexH; // 区域底边（屏幕 y+rh 处）
            float v1 = (imgTexH - ry) / (float) imgTexH;      // 区域顶边（屏幕 y 处）
            // V3.40 优先级：lasso（圈内截屏圈外背景色）> warp（8 点 Coons 变形）> 常规矩形（旋转/镜像）
            if (regionLasso != null) {
                drawLassoMesh(texId);
                return;
            }
            if (regionWarp != null) {
                drawWarpedMesh(texId, rw, rh, rx, ry);
                return;
            }
            // 镜像（先镜像后旋转，UV 轴翻转）
            if (effectMirror == 1) { float t = u0; u0 = u1; u1 = t; }
            else if (effectMirror == 2) { float t = v0; v0 = v1; v1 = t; }
            // 旋转（V3.35：任意角度顶点旋转，替代旧 UV 角标重排——0/90/180/270 为特例，语义不变：画面顺时针）。
            // 位置顶点绕窗口中心旋转 θ，UV 角标不动；letterbox 先按区域宽高比最大化，再按旋转后包围盒缩到窗口内。
            float deg = ((effectRotationDeg % 360f) + 360f) % 360f;
            double rad = Math.toRadians(deg);
            float rc = (float) Math.cos(rad), rs = (float) Math.sin(rad);
            float winW = Math.max(1, width), winH = Math.max(1, height);
            float k = Math.min(winW / rw, winH / rh);         // 保比例最大化（像素）
            float wPx = rw * k, hPx = rh * k;
            float ac = Math.abs(rc), as = Math.abs(rs);
            float bw = wPx * ac + hPx * as, bh = wPx * as + hPx * ac; // 旋转后包围盒
            float fit = Math.min(Math.min(winW / bw, winH / bh), 1f);   // ≤1：只在越界时缩小（不越界不放大）
            wPx *= fit; hPx *= fit;
            float hw = wPx / winW, hh = hPx / winH;
            ensureQuadPipeline();
            if (textShader == 0 || textVao == 0) return;
            // 黑底：letterbox 空区不残留旧内容
            GL11.glClearColor(0f, 0f, 0f, 1f);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            float[] pos = {-hw, -hh, hw, -hh, -hw, hh, hw, hh};
            float[] uv = {u0, v0, u1, v0, u0, v1, u1, v1};
            float[] quad = new float[16];
            for (int i = 0; i < 4; i++) {
                float x = pos[i * 2], y = pos[i * 2 + 1];
                quad[i * 4] = x * rc - y * rs;   // 绕窗口中心旋转 θ
                quad[i * 4 + 1] = x * rs + y * rc;
                quad[i * 4 + 2] = uv[i * 2];
                quad[i * 4 + 3] = uv[i * 2 + 1];
            }
            ByteBuffer qb = ByteBuffer.allocateDirect(quad.length * 4).order(ByteOrder.nativeOrder());
            for (float f : quad) qb.putFloat(f);
            qb.flip();
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, textVbo);
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, qb, GL15.GL_DYNAMIC_DRAW);
            GL20.glUseProgram(textShader);
            int uTex = GL20.glGetUniformLocation(textShader, "uTex");
            GL20.glUniform1i(uTex, 0);
            GL20.glUniform1f(GL20.glGetUniformLocation(textShader, "uAlpha"), 1f);
            GL20.glUniform1f(GL20.glGetUniformLocation(textShader, "uRot"), 0f);
            GL30.glBindVertexArray(textVao);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texId);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            // 顶点序（左下→右下→左上→右上）TRIANGLE_STRIP 满铺（同 drawQuad，勿用 FAN）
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
                    + "in vec2 vUV; uniform sampler2D uTex; uniform float uAlpha; uniform float uRot; out vec4 frag;\n"
                    + "void main(){ vec2 p=vUV-0.5; float c=cos(uRot), s=sin(uRot);\n"
                    + " p=vec2(p.x*c-p.y*s, p.x*s+p.y*c)+0.5;\n"
                    + " vec4 col=texture(uTex,clamp(p,0.0,1.0)); col.a*=uAlpha; frag=col; }";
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
            // 非图片/序列帧/视频源：交叉淡化残留纹理直接释放，避免泄漏
            if (prevTex != 0 && !"picture".equals(src) && !"sequence".equals(src) && !"video".equals(src)) {
                GL11.glDeleteTextures(prevTex);
                prevTex = 0; prevTexW = 0; prevTexH = 0;
            }
            if (src == null || src.isEmpty()) {
            // 关闭：释放镜像纹理（定格模式下 imgTex 保留，只有显式关才删）
            if (imgTex != 0) {
                GL11.glDeleteTextures(imgTex); imgTex = 0;
                imgTexW = 0; imgTexH = 0;
            }
            if ("video".equals(displaySource)) {
                stopVideo();
            }
            stopSeq();
            if (prevTex != 0) { GL11.glDeleteTextures(prevTex); prevTex = 0; }
            pictureLoaded = false; // 图片源关闭后重开需重解
            videoBroken = false;
            mediaResizeApplied = false;
                // V3.29：同时释放镜像管线资源（PBO 属主 context；share 属本窗口 context）
                releasePboResources();
                releaseShareResources();
                return;
            }
            // HUD 模式：抓取由帧中钩子入队（GuiExtractMixin），此处只消费 hudCaptureOut 上传+letterbox 绘制
            if (src.equals("hud")) {
                byte[] px = hudCaptureOut;
                int hw = hudCaptureW, hh = hudCaptureH;
                if (px != null && hw > 0 && hh > 0) {
                    uploadScreenBytes(px, hw, hh);
                }
            } else if (src.equals("inventory") || src.equals("pause") || src.equals("custom")) {
                // V3.31 界面镜像 / V3.34 custom（任意界面）：帧中钩子已按类型/类名门控捕获
                //（背包/暂停/指定界面开着才更新），此处只消费缓存上传+letterbox 绘制；不匹配期间保留旧画面
                byte[] px = screenCaptureOut;
                int sw = screenCaptureW, sh = screenCaptureH;
                if (px != null && sw > 0 && sh > 0) {
                    uploadScreenBytes(px, sw, sh);
                }
            } else if (src.equals("picture")) {
                // V3.41 图片：ImageIO 解码一次→上传纹理→铺满；首帧携带媒体尺寸触发窗口 resize
                if (!pictureLoaded) {
                    java.awt.image.BufferedImage img = null;
                    try {
                        String p = resolveMediaPath(pictureName, codeblockmod.util.CodeBlockPaths.picturesDir());
                        java.io.File f = new java.io.File(p);
                        if (f.isFile()) {
                            img = javax.imageio.ImageIO.read(f);
                        } else {
                            System.out.println("[CodeBlockMod] 图片未找到，窗口置空: " + pictureName);
                        }
                    } catch (Throwable t) {
                        System.out.println("[CodeBlockMod] 图片解码失败(" + pictureName + "): " + t);
                    }
                    if (img != null) {
                        int iw = img.getWidth(), ih = img.getHeight();
                        int[] argb = img.getRGB(0, 0, iw, ih, null, 0, iw);
                        ByteBuffer buf = java.nio.ByteBuffer.allocateDirect(argb.length * 4).order(ByteOrder.nativeOrder());
                        fillRgbaFlipped(buf, argb, iw, ih);
                        uploadImageTexture(buf, iw, ih);
                        mediaW = iw; mediaH = ih;
                        mediaResizePending = true;
                    } else {
                        if (imgTex != 0) { GL11.glDeleteTextures(imgTex); imgTex = 0; }
                        imgTexW = 0; imgTexH = 0;
                    }
                    pictureLoaded = true;
                }
                if (imgTex != 0) {
                    drawFittedQuad(imgTex, imgTexW, imgTexH, contentAlpha, rotationRadians());
                    drawCrossfadeOverlay();
                }
            } else if (src.equals("sequence")) {
                // 序列帧：后台解码 + 有限缓存；每帧只取当前步并上传（不阻塞渲染线程）
                if (seq == null && !seqName.isEmpty()) {
                    java.io.File d = resolveSeqDir(seqName);
                    if (d.isDirectory()) {
                        seq = new SequenceFrames(d, seqFps, seqStep, seqLoop);
                        seq.preload(3);
                    } else {
                        System.out.println("[CodeBlockMod] 序列帧目录未找到: " + seqName);
                        seqName = "";
                    }
                }
                if (seq != null) {
                    SequenceFrames.Frame f = seq.current();
                    if (f != null) {
                        uploadArgb(f.argb, f.width, f.height);
                        if (!seqSizeApplied) {
                            seqSizeApplied = true;
                            mediaW = f.width; mediaH = f.height;
                            mediaResizePending = true;
                        }
                    }
                }
                if (imgTex != 0) {
                    drawFittedQuad(imgTex, imgTexW, imgTexH, contentAlpha, rotationRadians());
                    drawCrossfadeOverlay();
                }
            } else if (src.equals("video")) {
                // V3.41 视频：懒启动 VideoPlayer（主线程开文件）→每 tick pollFrame→上传→铺满
                if (videoPlayer == null && !videoName.isEmpty() && !videoBroken) {
                    try {
                        String p = resolveMediaPath(videoName, codeblockmod.util.CodeBlockPaths.videosDir());
                        VideoPlayer vp = VideoPlayer.open(new java.io.File(p), videoLoop);
                        if (vp != null) {
                            videoPlayer = vp;
                        } else {
                            videoBroken = true;
                            System.out.println("[CodeBlockMod] 视频无法打开（切回空画面）: " + videoName + "（支持 mp4/H.264，放存档 res/videos/）");
                        }
                    } catch (Throwable t) {
                        videoBroken = true;
                        System.out.println("[CodeBlockMod] 视频启动异常(" + videoName + "): " + t);
                    }
                }
                VideoPlayer vp = videoPlayer;
                if (vp != null) {
                    VideoPlayer.Frame f = vp.pollFrame();
                    if (f != null) {
                        ByteBuffer buf = ByteBuffer.allocateDirect(f.rgba.length).order(ByteOrder.nativeOrder());
                        buf.put(f.rgba);
                        buf.flip();
                        uploadImageTexture(buf, f.w, f.h);
                        if (!mediaResizeApplied) {
                            mediaW = f.w; mediaH = f.h;
                            mediaResizePending = true;
                            mediaResizeApplied = true;
                        }
                    }
                    if (!vp.isRunning() && imgTex != 0) {
                        // 播完（非循环）：保留最后一帧（定格）
                    }
                }
                if (imgTex != 0) {
                    drawFittedQuad(imgTex, imgTexW, imgTexH, contentAlpha, 0f);
                    drawCrossfadeOverlay();
                }
            } else if (src.equals("snapshot")) {
                // 快照：当帧同步抓一帧后定格（displaySource 切回 ""，imgTex 保留继续显示）。
                // 同步路径需拖动保护（glReadPixels 同步阻塞会卡主线程）。
                displaySource = "";
                if (!isAnyWindowBeingDragged()) {
                    int[] srcSize = new int[2];
                    byte[] px = captureScreenPixelsFull(srcSize);
                    if (px != null && srcSize[0] > 0 && srcSize[1] > 0) {
                        uploadScreenBytes(px, srcSize[0], srcSize[1]);
                    }
                }
            } else {
                // ===== V3.30：screen / world 帧级镜像 =====
                // 抓取改帧内钩子发起（world=GameRenderer.renderLevel RETURN 纯世界；
                // screen=Minecraft.renderFrame RETURN 完整画面），PBO DMA 异步零阻塞，
                // 此处（窗口 ctx）只消费 stage 上传+绘制，无需拖动保护。
                // 节流已随发起时机移到钩子处（screenFrameCounter 在钩子递增）。
                // share 零拷贝（实验）：仅 screen 模式（blit 时机在帧尾=完整画面，world 无纯世界可用）
                if (src.equals("screen") && MIRROR_SHARE_FLAG && createdShared && !shareBroken) {
                    if ((screenFrameCounter++ % Math.max(1, screenInterval)) == 0) captureViaShareBlit();
                    if (shareTex != 0) {
                        drawFullscreenQuad(shareTex);
                        return;
                    }
                }
                if (!pboBroken) {
                    // 上传钩子消费好的整帧（窗口 ctx；首帧数据未到时黑一帧无妨）
                    if (pboStageReady) {
                        uploadImageTexture(pboStage, pboStageW, pboStageH);
                        pboStageReady = false;
                    }
                    if (imgTex != 0) {
                        // V3.34：region 用 UV 子矩形裁剪+效果绘制；screen/world 铺满
                        // V3.44：world/screen 设了旋转/镜像效果时也走效果管线（整图区域）
                        if (src.equals("region")) drawRegionQuad(imgTex);
                        else if (effectRotationDeg != 0f || effectMirror != 0) {
                            int ox = regionX, oy = regionY, ow = regionW, oh = regionH;
                            regionX = 0; regionY = 0; regionW = imgTexW; regionH = imgTexH;
                            try { drawRegionQuad(imgTex); } finally {
                                regionX = ox; regionY = oy; regionW = ow; regionH = oh;
                            }
                        }
                        else drawFullscreenQuad(imgTex);
                        // AWA：world 源叠加反色十字准星（3D 画面带准星）
                        if (src.equals("world") && crosshairOverlay) drawCrosshairOverlay();
                    }
                    return;
                }
                // PBO 不可用回退：同步截图（含拖动保护；world 妥协抓完整画面）
                if (!isAnyWindowBeingDragged()) {
                    int[] srcSize = new int[2];
                    byte[] px = captureScreenPixelsFull(srcSize);
                    if (px != null && srcSize[0] > 0 && srcSize[1] > 0) {
                        uploadScreenBytes(px, srcSize[0], srcSize[1]);
                    }
                }
            }
            drawHudOrFullscreen(src);
            // AWA：world 源叠加反色十字准星（PBO 回退路径同样生效）
            if (src.equals("world") && crosshairOverlay) drawCrosshairOverlay();
        }

        /** V3.30：全帧 RGBA 字节上传到镜像纹理（尺寸变化重建；同步截图/快照/HUD 消费共用）。
         *  px 行序=画面底部在上（与 uploadImageTexture 同）；HUD 路径上传前已按显示方向翻转。 */
        private void uploadScreenBytes(byte[] px, int w, int h) {
            ByteBuffer buf = ByteBuffer.allocateDirect(px.length).order(ByteOrder.nativeOrder());
            buf.put(px);
            buf.flip();
            if (imgTex == 0 || w != imgTexW || h != imgTexH) {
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
                GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
                GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, w, h,
                        GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
            }
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
            // ⚠️ 不手动 memFree(buf)：allocateDirect 由 GC cleaner 托管（防 jemalloc double-free）
        }

        /** 按源类型选择绘制方式：hud/inventory/pause=纯黑底 letterbox 保比例居中
         *  （HUD 与界面层图像带透明背景），其他=铺满窗口。 */
        private void drawHudOrFullscreen(String src) {
            if (imgTex == 0) {
                return;
            }
            if (src.equals("hud") || src.equals("inventory") || src.equals("pause") || src.equals("custom")) {
                // 纯黑背景：窗口平时不逐帧清屏，letterbox 空区不残留旧内容；透明层透出黑底
                GL11.glClearColor(0f, 0f, 0f, 1f);
                GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
                drawFittedQuad(imgTex, imgTexW, imgTexH);
            } else {
                drawFullscreenQuad(imgTex);
            }
        }

        /** 帧尾入队 HUD/界面层抓取（帧中 GuiExtractMixin RETURN / 帧尾 renderFrame RETURN 钩子调用，
         *  主 context 已 current，渲染线程）。
         *  节流（每 screenInterval 帧一次）+ in-flight 防洪水。V3.31 扩展：inventory/pause 走界面层管线。 */
        void frameEndQueueHudCapture() {
            String src = displaySource;
            if (src == null || src.isEmpty()) return;
            boolean isHud = src.equals("hud");
            boolean isInv = src.equals("inventory");
            boolean isPause = src.equals("pause");
            boolean isCustom = src.equals("custom");
            if (!isHud && !isInv && !isPause && !isCustom) return;
            if ((hudQueueCounter++ % Math.max(1, screenInterval)) != 0) return;
            if (isHud) {
                queueHudCapture();
            } else {
                queueScreenCapture(isInv ? SCREEN_MATCH_INVENTORY
                        : (isPause ? SCREEN_MATCH_PAUSE : SCREEN_MATCH_CUSTOM));
            }
        }

        /** 入队界面层（Screen）捕获下载命令（帧中时机；主 context current）。
         *  门控：当前打开的界面类型不匹配显示源 → 不抓（保留旧画面继续显示）。
         *  读回全帧（ScreenLayerRenderer.screenRT 跟主画面尺寸），行序翻转成显示方向存缓存。 */
        private void queueScreenCapture(int matchType) {
            if (screenCapturePending) return;
            screenCapturePending = true;
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            if (mc == null || mc.gui == null) {
                screenCapturePending = false;
                return;
            }
            net.minecraft.client.gui.screens.Screen s = mc.gui.screen();
            if (s == null) {
                screenCapturePending = false;
                return;
            }
            boolean match;
            if (matchType == SCREEN_MATCH_INVENTORY) {
                match = s instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
            } else if (matchType == SCREEN_MATCH_CUSTOM) {
                // V3.34 任意界面：按类简单名匹配（忽略大小写；填的名字可省略 Screen 后缀自动补全）
                // AWA 模式用 "*" 通配任意界面（每个界面只截自己的 GUI 层）
                String want = customScreenName;
                String sn = s.getClass().getSimpleName();
                match = !want.isEmpty() && ("*".equals(want) || sn.equalsIgnoreCase(want)
                        || (!want.endsWith("Screen") && sn.equalsIgnoreCase(want + "Screen")));
            } else {
                match = s instanceof net.minecraft.client.gui.screens.PauseScreen;
            }
            if (!match) {
                screenCapturePending = false;
                return;
            }
            if (!codeblockmod.client.ScreenLayerRenderer.captureFrame(mc)) {
                screenCapturePending = false;
                return;
            }
            com.mojang.blaze3d.pipeline.RenderTarget rt = codeblockmod.client.ScreenLayerRenderer.screenRenderTarget();
            if (rt == null) {
                screenCapturePending = false;
                return;
            }
            try {
                net.minecraft.client.Screenshot.takeScreenshot(rt, (img) -> {
                    try {
                        int iw = img.getWidth(), ih = img.getHeight();
                        int[] pix = img.getPixels();
                        // 内容包围盒（AWA cropToContent）：alpha>200 的像素才算内容——
                        // 界面全屏半透明蒙版 alpha≈128 不计入，这样命令方块/聊天输入条等
                        // 长扁界面只包实际控件 → 窗口又长又扁；全透明兜底整帧。
                        int bx0 = 0, by0 = 0, bx1 = iw - 1, by1 = ih - 1;
                        if (cropToContent) {
                            int mx0 = iw, my0 = ih, mx1 = -1, my1 = -1;
                            // 隔 2 行/列采样（精度 ±2px，4px 外扩边距兜底；全扫在渲染线程太贵）
                            for (int yy = 0; yy < ih; yy += 2) {
                                int row = yy * iw;
                                for (int xx = 0; xx < iw; xx += 2) {
                                    if (((pix[row + xx] >>> 24) & 0xFF) > 200) {
                                        if (xx < mx0) mx0 = xx;
                                        if (xx > mx1) mx1 = xx;
                                        if (yy < my0) my0 = yy;
                                        if (yy > my1) my1 = yy;
                                    }
                                }
                            }
                            if (mx1 >= 0) {
                                // 外扩 4px（抗锯齿边缘/阴影），clamp 到图像内
                                bx0 = Math.max(0, mx0 - 4); by0 = Math.max(0, my0 - 4);
                                bx1 = Math.min(iw - 1, mx1 + 4); by1 = Math.min(ih - 1, my1 + 4);
                            }
                        }
                        int bw = bx1 - bx0 + 1, bh = by1 - by0 + 1;
                        int bytes = bw * bh * 4;
                        if (screenCaptureOut == null || screenCaptureOut.length != bytes) {
                            screenCaptureOut = new byte[bytes];
                        }
                        // 行序翻转（NativeImage 行0=顶部 → imgTex 约定行0=底部，drawQuad UV 匹配正立）+ 保留 alpha
                        for (int y = 0; y < bh; y++) {
                            int srcRow = (by1 - y) * iw;
                            for (int x = 0; x < bw; x++) {
                                int argb = pix[srcRow + bx0 + x];
                                int o = (y * bw + x) * 4;
                                screenCaptureOut[o]     = (byte) ((argb >>> 16) & 0xFF);
                                screenCaptureOut[o + 1] = (byte) ((argb >>> 8) & 0xFF);
                                screenCaptureOut[o + 2] = (byte) (argb & 0xFF);
                                screenCaptureOut[o + 3] = (byte) ((argb >>> 24) & 0xFF);
                            }
                        }
                        screenCaptureW = bw; screenCaptureH = bh;
                    } finally {
                        screenCapturePending = false;
                        try { img.close(); } catch (Exception ignored) {}
                    }
                });
            } catch (Exception e) {
                screenCapturePending = false;
                System.out.println("[CodeBlockMod] 界面层抓取异常: " + id + " -> " + e);
            }
        }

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
        private volatile int hudCaptureW = 0, hudCaptureH = 0;   // 渲染线程写/主线程 getContentSize 读
        /** in-flight 标志：上一个 Screenshot 下载命令回调完成前不再入队（防命令队列洪水丢弃）。 */
        private volatile boolean hudCapturePending = false;
        /** 帧中抓取节流计数（每 screenInterval 帧入队一次）。 */
        private int hudQueueCounter = 0;

        // ===== V3.31：界面层（背包/暂停）抓取缓存 =====
        /** 界面层抓取结果缓存（全帧 RGBA，行0=画面底部；复用防全帧 8MB/次 GC 压力）。 */
        private byte[] screenCaptureOut = null;
        private volatile int screenCaptureW = 0, screenCaptureH = 0;   // 渲染线程写/主线程 getContentSize 读
        private volatile boolean screenCapturePending = false;
        /** 门控类型常量：1=容器界面（背包/箱子/熔炉等 AbstractContainerScreen）；2=PauseScreen。 */
        static final int SCREEN_MATCH_INVENTORY = 1;
        static final int SCREEN_MATCH_PAUSE = 2;
        static final int SCREEN_MATCH_CUSTOM = 3;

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

        /** V3.30：PBO 消费（⚠️要求主 ctx current，由钩子调用）：fence 已 signaled 则 map 拷入 stage。
         *  非阻塞（timeout=0）：GPU 未执行完则留到下一个钩子时机。 */
        private void pboConsumeOnly() {
            if (pboBroken || !pboPending || pboFence == 0) return;
            try {
                int st = GL32.glClientWaitSync(pboFence, 0, 0L);
                if (st != GL32.GL_ALREADY_SIGNALED && st != GL32.GL_CONDITION_SATISFIED) {
                    pboStatFenceWait++;
                    maybeLogPboStats();
                    return;   // 未完成 → 留待下帧钩子
                }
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
                        pboStatConsume++;
                    } else {
                        pboStatMapNull++;
                    }
                    GL15.glUnmapBuffer(GL21.GL_PIXEL_PACK_BUFFER);
                    GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
                }
                pboPending = false;
            } catch (Throwable t) {
                pboBroken = true;
                releasePboResources();
                System.out.println("[CodeBlockMod] PBO 消费异常，回退同步截图路径: " + id + " -> " + t);
            }
        }

        /** V3.30：PBO 发起（⚠️要求主 ctx current 且 !pboPending，由钩子调用）：从 mainRT 取尺寸
         *  与颜色纹理，自建只读 FBO attach + glReadPixels 写 PACK_BUFFER（DMA 异步）+ fence。
         *  GL 命令流顺序保证：readPixels 排在当前队列尾，其后 HUD/GUI 绘制命令不会污染本次读到的内容
         *  （world 模式在 renderLevel RETURN 调用 = 读到纯 3D 世界；screen 模式在 renderFrame RETURN
         *  调用 = 读到含 HUD/GUI 的完整画面）。失败置 pboBroken 永久回退同步截图。 */
        private boolean pboIssueFromMainRT() {
            if (pboBroken || pboPending) return false;
            try {
                net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
                com.mojang.blaze3d.pipeline.RenderTarget mainRT =
                        (mc != null && mc.gameRenderer != null) ? mc.gameRenderer.mainRenderTarget() : null;
                if (mc == null || mainRT == null || mc.getWindow() == null) return false;
                int w = Math.max(1, mainRT.width), h = Math.max(1, mainRT.height);
                int gbufTex = mainColorGlId(mainRT);
                if (gbufTex == 0) {
                    pboBroken = true;
                    System.out.println("[CodeBlockMod] 拿不到主 RT 颜色纹理（非 GL 后端？），回退同步截图: " + id);
                    return false;
                }
                if (pboIds[0] == 0) {
                    pboIds[0] = GL15.glGenBuffers();
                    pboIds[1] = GL15.glGenBuffers();
                    pboReadFbo = GL30.glGenFramebuffers();
                }
                if (w != pboAllocW || h != pboAllocH) {
                    // 主画面尺寸变了（主窗口 resize）→ 重分配 PBO
                    pboAllocW = w;
                    pboAllocH = h;
                    int bytes = w * h * 4;
                    for (int p : pboIds) {
                        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, p);
                        GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, (long) bytes, GL15.GL_STREAM_READ);
                    }
                    GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
                if (!pboModeLogged) {
                    pboModeLogged = true;
                    System.out.println("[CodeBlockMod] screen 镜像 PBO 异步读回模式: " + id + " " + w + "x" + h
                            + " gbufTex=" + gbufTex + " mainRT=" + (mainRT != null ? mainRT.getClass().getSimpleName() : "null"));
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
                    return false;
                }
                GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pboIds[pboWriteIdx]);
                GL11.glReadPixels(0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, 0L);
                GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, 0);   // 只解 READ（不动主 ctx 的 DRAW 绑定）
                pboFence = GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
                pboPending = true;
                pboWriteIdx ^= 1;
                pboStatIssue++;
                maybeLogPboStats();
                return true;
            } catch (Throwable t) {
                pboBroken = true;
                releasePboResources();
                System.out.println("[CodeBlockMod] PBO 发起异常，回退同步截图路径: " + id + " -> " + t);
                return false;
            }
        }

        /** 黑屏排查：每 5 秒打一行 PBO 统计（issue=发起帧数 consume=map成功帧数 upload=上传帧数 draw=绘制帧数 fenceWait=fence未完成次数 mapNull=map失败次数）+ 5 像素采样。 */
        private void maybeLogPboStats() {
            long now = System.currentTimeMillis();
            if (now - pboStatLastLog < 5000) return;
            pboStatLastLog = now;
            String sample = "";
            if (pboStageReady && pboStage != null && pboStageW > 0 && pboStageH > 0) {
                try {
                    int w = pboStageW, h = pboStageH;
                    int[][] pts = {{0, 0}, {w - 1, 0}, {0, h - 1}, {w - 1, h - 1}, {w / 2, h / 2}};
                    StringBuilder sb = new StringBuilder(" px=");
                    for (int[] p : pts) {
                        int idx = (p[1] * w + p[0]) * 4;
                        if (idx + 3 < pboStage.limit()) {
                            sb.append(String.format("(%d,%d,%d,a%d) ", pboStage.get(idx), pboStage.get(idx + 1), pboStage.get(idx + 2), pboStage.get(idx + 3)));
                        }
                    }
                    // 全帧统计：非黑像素比例（快速扫 64 个样本点）
                    int nonBlack = 0, samples = 0;
                    for (int i = 0; i < 64; i++) {
                        int idx = (int)((pboStage.limit() / 64L) * i / 4) * 4;
                        if (idx + 2 < pboStage.limit()) {
                            samples++;
                            if ((pboStage.get(idx) | pboStage.get(idx + 1) | pboStage.get(idx + 2)) != 0) nonBlack++;
                        }
                    }
                    sb.append(" nonBlack=").append(nonBlack).append('/').append(samples);
                    sample = sb.toString();
                } catch (Throwable ignored) {
                }
            }
            System.out.println("[CodeBlockMod] PBO诊断 " + id + " issue=" + pboStatIssue
                    + " consume=" + pboStatConsume + " upload=" + pboStatUpload
                    + " draw=" + pboStatDraw
                    + " fenceWait=" + pboStatFenceWait + " mapNull=" + pboStatMapNull
                    + " imgTex=" + imgTex + sample);
        }

        /** 上传 RGBA 整帧（行 0=画面底部）到镜像纹理（窗口 context；尺寸变化自动重建）。 */
        private void uploadImageTexture(ByteBuffer rgba, int w, int h) {
            if (rgba == null || w <= 0 || h <= 0) return;
            pboStatUpload++;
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
    /** 装饰层渲染线程（AWT，单线程串行；不阻塞渲染线程）。 */
    private static final java.util.concurrent.ExecutorService CANVAS_EXEC =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "CodeBlock-Canvas");
                t.setDaemon(true);
                return t;
            });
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
        if (glUnavailable) {
            // Vulkan 渲染后端：没有 GL 上下文，小窗口根本无法创建（再尝试会 FATAL 崩游戏）
            return "";
        }
        if (windows.containsKey(id)) return id;
        int w = Math.max(32, width), h = Math.max(32, height);
        ConfigurableWindow cw = new ConfigurableWindow(id, w, h, x, y, closable, fullscreenCap, resizable, focusable,
                0.1f, 0.12f, 0.16f, 1.0f);
        // 登记但 created=false → tickAll 会在主线程代做 create()
        windows.put(id, cw);
        System.out.println("[CodeBlockMod] 可配置窗口已登记（等待主线程创建）: " + id + " " + w + "x" + h + " focusable=" + focusable);
        return id;
    }

    /** 编排：跨线程创建“创建即隐藏”的窗口（等时间轴 show）。 */
    public String requestCreateHidden(String id, int width, int height, int x, int y,
                                      boolean closable, boolean fullscreenCap, boolean resizable,
                                      boolean focusable) {
        String wid = requestCreate(id, width, height, x, y, closable, fullscreenCap, resizable, focusable);
        ConfigurableWindow cw = windows.get(wid);
        if (cw != null) {
            cw.initialHidden = true;
            cw.scriptHidden = true;
        }
        return wid;
    }

    /** 编排：窗口抖动开关。 */
    public void setWindowShake(String id, boolean on, int amplitude, int intervalMs) {
        ConfigurableWindow cw = windows.get(id);
        if (cw == null) return;
        cw.shakeAmp = Math.max(0, amplitude);
        cw.shakeIntervalMs = Math.max(16, intervalMs);
        cw.shakeOn = on;
        if (!on) cw.shakeLastMs = 0L;
    }

    /** 编排：预载序列帧（不切显示源）。 */
    public void prepareWindowSequence(String id, String dir, float fps, int step, boolean loop) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) cw.prepareSequence(dir, fps, step, loop);
    }

    /** 改变窗口尺寸。 */
    public void resizeWindow(String id, int w, int h) {
        ConfigurableWindow cw = windows.get(id);
        // 跨线程安全：只写待办，主线程 tickAll 代做（resize 内含 GL 上下文切换）
        if (cw != null && cw.created && !cw.destroyed) cw.requestResize(w, h);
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

    /** V3.30 世界渲染钩子（GameRendererMixin @Inject renderLevel RETURN，渲染线程，主 ctx current）。
     *  此刻 mainRT = 结3D 世界（含实体/粒子/手臂），HUD/GUI 尚未叠加——world 显示源在此
     *  发起 PBO 读（GL 命令流顺序保证读到纯世界），延迟同帧可用。 */
    public void onWorldRendered() {
        for (ConfigurableWindow cw : windows.values()) {
            if (!cw.created || cw.destroyed || cw.handle == 0L) continue;
            if (!"world".equals(cw.displaySource) || cw.pboBroken) continue;
            // 消费每帧做（fence ready 就 map，节流只管发起新读——否则消费频率=节流频率，显示卡顿）
            cw.pboConsumeOnly();
            if ((cw.screenFrameCounter++ % Math.max(1, cw.screenInterval)) != 0) continue;
            cw.pboIssueFromMainRT();
        }
    }

    /** 帧尾钩子（MinecraftRenderMixin @Inject renderFrame RETURN，渲染线程，主 ctx current）。
     *  V3.18-V3.29：仅 HUD 兜底补抓；V3.30 扩展为帧级总驱动：
     *  1) HUD 兜底（特殊帧 Gui.extractRenderState 没跑时补一次）
     *  2) screen 模式：消费上一帧 PBO + 按节流发起新读（完整画面=HUD+GUI 已画，此刻发起下帧收）
     *  3) renderAllWindows：全部窗口渲染+swap（帧级镜像显示，替代旧 END_CLIENT_TICK 20Hz） */
    public void onFrameEndCapture() {
        if (hudCapturedThisFrame) {
            hudCapturedThisFrame = false;
        } else {
            for (ConfigurableWindow cw : windows.values()) {
                if (!cw.created || cw.destroyed || cw.handle == 0L) continue;
                cw.frameEndQueueHudCapture();
            }
        }
        // screen/region 模式：每帧消费（fence ready 就 map）+ 按节流发起新一轮 DMA 读
        // V3.34：region 与 screen 共用完整画面 PBO 读回（region 绘制时 UV 裁剪）
        for (ConfigurableWindow cw : windows.values()) {
            if (!cw.created || cw.destroyed || cw.handle == 0L) continue;
            if ((!"screen".equals(cw.displaySource) && !"region".equals(cw.displaySource)) || cw.pboBroken) continue;
            cw.pboConsumeOnly();
            if ((cw.screenFrameCounter++ % Math.max(1, cw.screenInterval)) != 0) continue;
            cw.pboIssueFromMainRT();
        }
        renderAllWindows();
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

    /** V3.34：设置框选区域显示源：从主画面裁剪 (x,y,w,h) 区域实时复制到窗口（屏幕像素坐标，左上原点）。
     *  绘制时 UV 裁剪实现——改区域零额外抓帧成本，可放循环里逐帧动态改（跟踪镜头效果）。 */
    public void setWindowRegion(String id, int x, int y, int w, int h, int interval) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) {
            cw.setRegion(x, y, w, h, interval);
        }
    }

    /** V3.34：设置区域显示效果：rotation 0/1/2/3=0°/90°/180°/270°顺时针；mirror 0=无 1=左右 2=上下。 */
    public void setWindowRegionEffect(String id, int rotation, int mirror) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) {
            cw.setRegionEffect(rotation, mirror);
        }
    }

    /** V3.35：设置区域显示效果（任意角度）：degrees 顺时针度数（任意浮点值）；mirror 0=无 1=左右 2=上下。
     *  顶点旋转实现，0/90/180/270 与步进版语义一致；旋转越界自动等比缩小适配窗口。 */
    public void setWindowRegionEffectDeg(String id, float degrees, int mirror) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) {
            cw.setRegionEffectDeg(degrees, mirror);
        }
    }

    /** V3.34：设置任意界面显示源：界面类简单名匹配（忽略大小写，Screen 后缀可省略），
     *  打开匹配界面时小窗实时复刻（等比黑底居中），关闭后定格（同背包/暂停界面行为）。 */
    public void setWindowCustomScreen(String id, String screenName, int interval) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) {
            cw.setCustomScreen(screenName, interval);
        }
    }

    /** V3.35：设置四角扭曲（CSV "x1,y1,...,x4,y4" 顺时针 LT/RT/RB/LB，屏幕像素）；空串清除。
     *  V3.40 同时兼容 8 点 16 数格式（LT T RT R RB B LB L）。 */
    public void setWindowRegionWarp(String id, String warpCsv) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) {
            cw.setRegionWarp(warpCsv);
        }
    }

    /** V3.40：设置套索（CSV "x1,y1,x2,y2,..." 屏幕像素，≥3 点）；空串清除。
     *  圈内显示画面、圈外=窗口背景色；与扭曲互斥（设置一个清另一个）。 */
    public void setWindowRegionLasso(String id, String lassoCsv) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) {
            cw.setRegionLasso(lassoCsv);
        }
    }

    /** 编排：窗口是否跟随图片/视频分辨率自动改尺寸。 */
    public void setWindowAutoSize(String id, boolean auto) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) cw.autoSizeFromSource = auto;
    }

    /** 编排：显示/隐藏窗口（不销毁，保留已解码内容）。 */
    public void setWindowVisible(String id, boolean visible) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) cw.pendingVisible = visible ? 1 : 2;
    }

    /** 编排：整体窗口透明度 0~1（Windows 走 glfwSetWindowOpacity）。 */
    public void setWindowOpacity(String id, double opacity) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) cw.targetOpacity = Math.max(0.0, Math.min(1.0, opacity));
    }

    /** 编排：把窗口提到同层最前。 */
    public void raiseWindow(String id) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) cw.raisePending = true;
    }

    /** 编排：位置补间（ease: 0=linear 1=outCubic 2=inCubic 3=outQuad）。 */
    public void animateWindowMove(String id, int x, int y, int durMs, int ease) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) cw.animateTo(x, y, Math.max(0, durMs) * 1_000_000L, ease);
    }

    /** 编排：尺寸补间（center=true 时中心不动）。 */
    public void animateWindowSize(String id, int w, int h, int durMs, int ease, boolean center) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) cw.animateSize(w, h, Math.max(0, durMs) * 1_000_000L, ease, center);
    }

    /** 编排：入场（尺寸 1.0 缩放 + 透明度 0→1，同时长）。 */
    public void animateWindowEnter(String id, double fromScale, int durMs, int ease) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) cw.animateEnter(fromScale, Math.max(1, durMs) * 1_000_000L, ease);
    }

    /** 编排：缩放入场（尺寸与透明度不同时长）。 */
    public void animateWindowZoomIn(String id, double fromScale, int sizeDurMs, int alphaDurMs, int ease) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) cw.animateZoomIn(fromScale, Math.max(1, sizeDurMs) * 1_000_000L,
                Math.max(1, alphaDurMs) * 1_000_000L, ease);
    }

    /** 编排：从指定起始尺寸补间到目标尺寸。 */
    public void animateWindowSizeFrom(String id, int fromW, int fromH, int w, int h, int durMs, int ease, boolean center) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) cw.animateSizeFrom(fromW, fromH, w, h, Math.max(0, durMs) * 1_000_000L, ease, center);
    }

    /** 编排：位置+尺寸同时补间。 */
    public void animateWindowBox(String id, int x, int y, int w, int h, int durMs, int ease, boolean center) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) cw.animateBox(x, y, w, h, Math.max(0, durMs) * 1_000_000L, ease, center);
    }

    /** 编排：整体透明度补间。 */
    public void fadeWindow(String id, double to, int durMs, int ease) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) cw.fadeTo(to, Math.max(0, durMs) * 1_000_000L, ease);
    }

    /** 编排：基础画面透明度（入场/退场淡入淡出，不影响窗口背景）。 */
    public void setWindowContentAlpha(String id, float alpha) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) cw.contentAlpha = Math.max(0f, Math.min(1f, alpha));
    }

    /** V3.41：窗口显示图片：name=res/pictures/ 相对路径或绝对路径；窗口尺寸自动跟随图片分辨率。 */
    public void setWindowPicture(String id, String name) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) {
            cw.setPicture(name);
        }
    }

    /** V3.41：窗口播放视频：name=res/videos/ 相对路径或绝对路径（mp4/H.264，JCodec 解码）；
     *  窗口尺寸自动跟随视频分辨率；loop=true 循环；播完非循环定格末帧。 */
    public void setWindowVideo(String id, String name, boolean loop) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) {
            cw.setVideo(name, loop);
        }
    }

    /** 编排：窗口播放序列帧（dir=res/sequences/ 下目录名或绝对路径）。 */
    public void setWindowSequence(String id, String dir, float fps, int step, boolean loop) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) cw.setSequence(dir, fps, step, loop);
    }

    /** 编排：停止序列帧。 */
    public void stopWindowSequence(String id) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) cw.stopSeq();
    }

    /** 编排：从头播放序列帧。 */
    public void restartWindowSequence(String id) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null && cw.seq != null) cw.seq.restart();
    }

    /** 编排：内容旋转速度（度/秒，顺时针，0=停）。 */
    public void setWindowContentRotation(String id, float degPerSec) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) cw.contentRotDegPerSec = degPerSec;
    }

    /** 编排：设置窗口装饰层（文字/图形画布）。 */
    public void setWindowCanvas(String id, WindowCanvas canvas) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) cw.setCanvas(canvas);
    }

    /** 编排：清除窗口装饰层。 */
    public void clearWindowCanvas(String id) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) cw.clearCanvas();
    }

    /** V3.36：设置任务栏分组：同组窗口堆叠为一个独立任务栏图标（与 MC 主窗口分开）。
 *  group 相同=同组；空串=恢复默认（回到与 MC 主窗口同组）。
 *  iconPath 空=按组名自动生成彩色图标；非空=png/jpg 文件路径。 */
    public void setWindowTaskbarGroup(String id, String group, String iconPath) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) {
            cw.requestTaskbarGroup(group, iconPath);
        }
    }

    /** 清屏：清掉窗口内的文字与画面镜像，恢复纯背景色（窗口本身不关闭）。 */
    public void clearWindow(String id) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) cw.clearContent();
    }

    /** 设置背景色。窗口已创建=立即清屏生效；尚未创建=先存字段，create() 后按该色清屏。 */
    public void setBackgroundColor(String id, float r, float g, float b, float a) {
        ConfigurableWindow cw = windows.get(id);
        if (cw == null || cw.destroyed) return;
        if (cw.created) {
            cw.setBackgroundColor(r, g, b, a);
        } else {
            cw.r = r; cw.g = g; cw.b = b; cw.a = a;
        }
    }

    /** 让窗口几何等于指定值：尺寸变了立即 resize；位置变了走主线程代做（tickAll）。
     *  已创建且未在销毁流程中的窗口才处理。 */
    public void ensureWindowGeometry(String id, int x, int y, int w, int h) {
        ConfigurableWindow cw = windows.get(id);
        if (cw == null || !cw.created || cw.destroyed || cw.pendingDestroy) return;
        int ww = Math.max(32, w), hh = Math.max(32, h);
        // 容差 4px：用户手动拖拽改尺寸时不要每 tick 抢回去（resize 会同步清屏+swap，很贵）
        if (Math.abs(cw.width - ww) > 4 || Math.abs(cw.height - hh) > 4) cw.resize(ww, hh);
        if (cw.x != x || cw.y != y) cw.requestMove(x, y);
    }

    /** 当前窗口实际尺寸（未创建/不存在返回 null）。AWA 用它检测用户手动拖拽改尺寸。 */
    public int[] getWindowSize(String id) {
        ConfigurableWindow cw = windows.get(id);
        if (cw == null || !cw.created || cw.destroyed) return null;
        return new int[]{cw.width, cw.height};
    }

    /** 当前窗口实际位置（未创建/不存在返回 null）。AWA 用它检测用户手动拖动窗口。 */
    public int[] getWindowPos(String id) {
        ConfigurableWindow cw = windows.get(id);
        if (cw == null || !cw.created || cw.destroyed || cw.handle == 0L) return null;
        int[] px = new int[1], py = new int[1];
        GLFW.glfwGetWindowPos(cw.handle, px, py);
        return new int[]{px[0], py[0]};
    }

    /** 显示源最近一帧捕获内容尺寸（hud=HUD 区域；inventory/pause/custom=界面层，cropToContent
     *  开启时为内容包围盒裁剪后尺寸）。无窗口或未捕获到时返回 null。AWA 窗口尺寸自适应用。 */
    public int[] getContentSize(String id) {
        ConfigurableWindow cw = windows.get(id);
        if (cw == null) return null;
        if ("hud".equals(cw.displaySource)) {
            return (cw.hudCaptureW > 0 && cw.hudCaptureH > 0) ? new int[]{cw.hudCaptureW, cw.hudCaptureH} : null;
        }
        return (cw.screenCaptureW > 0 && cw.screenCaptureH > 0) ? new int[]{cw.screenCaptureW, cw.screenCaptureH} : null;
    }

    /** AWA：world 源画面中心叠加反色十字准星（仅 displaySource="world" 时生效）。 */
    public void setWindowCrosshair(String id, boolean on) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) cw.crosshairOverlay = on;
    }

    /** AWA：界面层捕获按内容包围盒裁剪（仅 inventory/pause/custom 源生效）。 */
    public void setWindowCropToContent(String id, boolean on) {
        ConfigurableWindow cw = windows.get(id);
        if (cw != null) cw.cropToContent = on;
    }

    /** 设置窗口点击不抢焦点：已创建则立即生效，未创建则在 create() 时应用（仅 Windows）。 */
    public void setNoActivate(String id, boolean on) {
        ConfigurableWindow cw = windows.get(id);
        if (cw == null || cw.noActivate == on) return;
        cw.noActivate = on;
        if (cw.created && !cw.destroyed && cw.handle != 0L) {
            TaskbarGroupHelper.setNoActivate(cw.handle, on);
        }
    }

    /** 设置窗口置顶：窗口未创建则在 create() 时用 GLFW_FLOATING hint 应用；
     *  已创建则走 Win32 SetWindowPos(HWND_TOPMOST) 运行时切换（GLFW 3.5 起 FLOATING 是 hint-only）。
     *  跨线程安全：volatile 字段写 + Win32 API（非 GLFW 上下文操作）。 */
    public void setAlwaysOnTop(String id, boolean onTop) {
        ConfigurableWindow cw = windows.get(id);
        if (cw == null || cw.alwaysOnTop == onTop) return;
        cw.alwaysOnTop = onTop;
        if (cw.created && !cw.destroyed && cw.handle != 0L) {
            // GLFW 3.5 起 GLFW_FLOATING 是 hint-only，不能 glfwSetWindowAttrib 运行时改，
            // 走 Win32 SetWindowPos(HWND_TOPMOST/NOTOPMOST)。
            TaskbarGroupHelper.setTopMost(cw.handle, onTop);
        }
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

    /** 按增量移动窗口（相对当前位置偏移 dx/dy）。跨线程安全：只写待办。
     *  逐帧调用即持续移动；dx/dy 由变量驱动时，变量每 tick 变化即形成轨迹/加速。 */
    public void moveWindowBy(String id, int dx, int dy) {
        ConfigurableWindow cw = windows.get(id);
        if (cw == null || !cw.created || cw.destroyed) return;
        cw.requestMove(cw.baseX() + dx, cw.baseY() + dy);
    }

    /** 按百分比缩放窗口（相对当前尺寸；100=原大小，110=放大 10%，90=缩小 10%）。
     *  跨线程安全：只写待办。逐帧调用即持续缩放；低于 32 或高于 4096 自动钳制。 */
    public void scaleWindowBy(String id, int percent) {
        ConfigurableWindow cw = windows.get(id);
        if (cw == null || !cw.created || cw.destroyed) return;
        int p = Math.max(1, Math.min(400, percent));
        int nw = (int) Math.round(cw.baseWidth() * (p / 100.0));
        int nh = (int) Math.round(cw.baseHeight() * (p / 100.0));
        cw.requestResize(Math.max(32, Math.min(4096, nw)), Math.max(32, Math.min(4096, nh)));
    }

    /** V3.30 管理轮询（END_CLIENT_TICK，20Hz）：创建/销毁/移动代做（渲染已挪 renderFrame RETURN 帧级）。 */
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
            // 待移动/待缩放：已挪到 tickFrame（渲染帧驱动，60+fps），这里不再处理
            // V3.36 待分组：主线程代做 AUMID+图标（任务栏独立分组/同组堆叠）
            if (cw.pendingTaskbarGroup != null) {
                cw.applyTaskbarGroup();
            }
            // V3.41 待媒体 resize：窗口尺寸跟随图片/视频分辨率（限 1600x900 防屏占满）。
            // V3.41c 容差≥4px：同尺寸反复 setPicture/setVideo（循环脚本）不再每帧 glfwSetWindowSize+清屏闪动
            if (cw.mediaResizePending) {
                cw.mediaResizePending = false;
                if (cw.autoSizeFromSource) {
                    int mw = Math.min(Math.max(1, cw.mediaW), 1600);
                    int mh = Math.min(Math.max(1, cw.mediaH), 900);
                    if (Math.abs(cw.width - mw) > 4 || Math.abs(cw.height - mh) > 4) {
                        cw.resize(mw, mh);
                    }
                }
            }
            // 若用户通过 × 关闭（destroy() 已被 close callback 调过），从 map 移除
            if (!cw.created) windows.remove(cw.id);
        }
        // 排查诊断：每 20 tick（约 1 秒）检查一次前台窗口变化（"换位/失焦"问题定位）
        if ((++focusProbeTick & 63) == 0) {
            codeblockmod.client.WindowInfoProbe.checkForegroundChange();
        }
    }

    /** 焦点监测节流计数。 */
    private static int focusProbeTick = 0;

    /** 反射缓存：Options.vsync() 方法。 */
    private static java.lang.reflect.Method vsyncMethod;

    /** 读取游戏设置里的垂直同步开关（反射兼容 OptionInstance<Boolean>/Boolean 两种形态；读不到按开保守处理）。 */
    private static boolean gameVsyncOn() {
        try {
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            if (mc == null || mc.options == null) return true;
            if (vsyncMethod == null) {
                vsyncMethod = mc.options.getClass().getMethod("vsync");
            }
            Object v = vsyncMethod.invoke(mc.options);
            if (v instanceof Boolean b) return b;
            Object val = v.getClass().getMethod("get").invoke(v);
            return !Boolean.FALSE.equals(val) && !"false".equals(String.valueOf(val));
        } catch (Throwable t) {
            return true; // 读不到：保守按开（维持原行为）
        }
    }

    /** 帧级管理（渲染帧驱动，60+fps）：补间 → 移动/缩放 → 显隐/透明度/层级。
     *  与 20Hz 的 tickAll 分离，保证编排动画不是 20fps 台阶。 */
    public void tickFrame() {
        long now = System.nanoTime();
        for (ConfigurableWindow cw : windows.values()) {
            if (!cw.created || cw.destroyed || cw.handle == 0L) continue;
            cw.stepAnim(now);
            if (cw.pendingMoveX != -999) {
                GLFW.glfwSetWindowPos(cw.handle, cw.pendingMoveX, cw.pendingMoveY);
                cw.x = cw.pendingMoveX; cw.y = cw.pendingMoveY;
                cw.pendingMoveX = -999; cw.pendingMoveY = -999;
            }
            if (cw.pendingResizeW > 0 && cw.pendingResizeH > 0) {
                int nw = cw.pendingResizeW, nh = cw.pendingResizeH;
                cw.pendingResizeW = -1; cw.pendingResizeH = -1;
                cw.resize(nw, nh);
            }
            cw.applyWindowState();
        }
        codeblockmod.client.TimelinePlayer.tick();
    }

    /** V3.30：全窗口渲染（onFrameEndCapture/renderFrame RETURN 驱动，每渲染帧 60+fps）。
     *  帧级驱动替代旧 END_CLIENT_TICK（20Hz）——镜像延迟从 ~100ms 降到 ≤1 帧。
     *  黑屏窗口只清背景+swap。 */
    private void renderAllWindows() {
        tickFrame();
        for (ConfigurableWindow cw : windows.values()) {
            if (!cw.created || cw.destroyed || cw.handle == 0L || cw.scriptHidden) continue;
            if (codeblockmod.client.RenderRedirect.isWindowSuppressed(cw.id)) {
                // 黑屏窗口：清背景+swap（轻量路径）
                long prevCtx = GLFW.glfwGetCurrentContext();
                try {
                    GLFW.glfwMakeContextCurrent(cw.handle);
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
                cw.renderTick();
            }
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
