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
import org.lwjgl.glfw.GLFWVulkan;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.KHRWin32Surface;
import org.lwjgl.vulkan.VK10;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;

/**
 * 第二原生窗口渲染器 - 支持 OpenGL 和 Vulkan 双后端。
 * 自动检测 Vulkan 支持，优先使用 Vulkan（绕过 AMD 驱动多上下文问题）。
 */
public class SecondWindowRenderer {

    private static final int WINDOW_WIDTH = 400;
    private static final int WINDOW_HEIGHT = 300;
    private static final int WINDOW_X = 100;
    private static final int WINDOW_Y = 100;
    // 纹理尺寸（独立 OpenGL 上下文，资源不跨上下文，自建 800x600 纯色纹理占位）
    private static final int TEX_W = 800;
    private static final int TEX_H = 600;

    private long windowHandle = 0L;
    private boolean initialized = false;
    private boolean backendSelected = false;
    private boolean vulkanAvailable = false;
    private boolean vulkanDead = false;   // 一旦确认 Vulkan 走不通就固化 OpenGL，不再重试

    // OpenGL 资源
    private int textureId = 0;
    private byte[] texturePixels = null;
    private int vaoId = 0;
    private int vboId = 0;
    private int shaderProgram = 0;

    // 特效叠加路线（文档阶段2/3）：纹理 + 唇色 RGBA 覆盖层，由 Blockly 积木控制
    // 默认背景色（阶段1纯色验证用，可被 setLipColor 覆盖）
    private float clearR = 0.9f, clearG = 0.2f, clearB = 0.3f, clearA = 1.0f;
    // 唇色覆盖层 RGBA（0~1f），a=0 表示不叠加
    private float lipR = 0f, lipG = 0f, lipB = 0f, lipA = 0f;
    // 重绘请求标志：Blockly requestRenderUpdate() 置 true，renderSecondWindow 消费
    private volatile boolean redrawRequested = false;

    // 特效纹理（阶段2）：当前显示源（null=默认方块贴图组合）
    private String currentSource = null;
    // 显示源切换：null/"blocks"=方块贴图集, "ui"=背包UI元素, "screenshot"=主窗口画面截图
    private volatile String displaySource = null;
    // 当前纹理实际宽高（默认 TEX_W/TEX_H；预设开启时动态对齐 GUI 尺寸）
    private volatile int texW = TEX_W;
    private volatile int texH = TEX_H;
    // screenshot 实时镜像节流：每 N 帧抓一帧（避免 takeScreenshot 每帧全分辨率读回拖帧）
    private static final int SCREENSHOT_INTERVAL = 10;
    private int screenshotFrameCounter = 0;
    // ===== 预设自动识别：主窗口 Screen 类型 → 自动切 displaySource + 自动对齐尺寸 =====
    // 仅当 displaySource == null（未手动指定源）时生效；一旦手动 setDisplaySource(非 null) 就不再自动。
    // presetEnabled 由 API 开启（默认关闭，需脚本/积木显式开启）；开时 tick 轮询主窗口界面类型。
    private volatile boolean presetEnabled = false;
    private volatile int presetSourceW = 0;   // 预设识别到的 GUI 尺寸（0=未定，跟随主窗口）
    private volatile int presetSourceH = 0;
    private volatile String lastPresetKey = ""; // 上次识别的预设 key（防重复 log）

    /** 预设识别映射：主窗口当前界面 → (预设 key, 是否切 screenshot 实时抓屏)。
     *  26.2 包路径为 net.minecraft.client.gui.screens.*（复数 screens）。
     *  - DFU（调试面板）/ 暂停 → PauseScreen
     *  - 背包 ESC → InventoryScreen（含 CreativeModeInventoryScreen）
     *  - 死亡 → DeathScreen
     *  - 主界面（世界可见）→ 无 Screen（screen()==null）= "world"
     *  各预设都走 screenshot 实时抓屏（主画面已含界面层），尺寸自动对齐主窗口。 */
    private static String detectPreset(net.minecraft.client.Minecraft mc) {
        if (mc == null) return "";
        Object screen = mc.gui != null ? mc.gui.screen() : null;
        if (screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen
                || screen instanceof net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen) {
            return "inv";
        }
        if (screen instanceof net.minecraft.client.gui.screens.PauseScreen) return "pause";
        if (screen instanceof net.minecraft.client.gui.screens.DeathScreen) return "death";
        if (screen instanceof net.minecraft.client.gui.screens.TitleScreen) return "title";
        // 主界面（能看到世界，无全屏界面）→ "world"
        if (screen == null && mc.level != null) return "world";
        return "";
    }

    /** 开启/关闭预设自动识别。开时若 displaySource 为 null，下一帧按主窗口界面自动切 screenshot。 */
    public void setPresetEnabled(boolean enabled) {
        presetEnabled = enabled;
        if (enabled) {
            // 进入预设模式时清掉手动指定的源，让自动识别接管
            displaySource = null;
            lastPresetKey = "";
        }
        redrawRequested = true;
        System.out.println("[CodeBlockMod] 预设自动识别: " + (enabled ? "开启" : "关闭"));
    }

    public boolean isPresetEnabled() { return presetEnabled; }
    public String currentPreset() { return lastPresetKey; }

    // Vulkan 后端
    private SecondWindowVulkanRenderer vulkanRenderer = null;

    private static final boolean BUG_MODE = Boolean.getBoolean("codeblock.bugmode");
    // Vulkan 已被 A/B 对照确证在 AMD 760M + PCL + JDK25 环境下驱动缺陷（vkGetDeviceQueue 不写 out param），
    // 且首次 5 步 native 创建+cleanup 会反复折腾 jemalloc 导致进单人游戏崩溃。
    // 默认禁用 Vulkan 后端，只走 OpenGL 特效叠加；要重试可 -Dcodeblock.vulkan=true。
    private static final boolean VULKAN_ENABLED = Boolean.getBoolean("codeblock.vulkan");

    // 内置固定 400x300 测试窗口【默认不再随游戏自启】（2026-10-06 用户要求：
    // 那个随启动出现、无法关闭的测试窗口太碍事）。主画面镜像/截图功能已迁移到
    // 可配置窗口（SecondWindowManager，ctx.setSecondWindowSource(id, "screen")）。
    // 想找回老测试窗口时给 JVM 加 -Dcodeblock.secondwindow=true。
    private static final boolean SECOND_WINDOW_AUTOSTART = Boolean.getBoolean("codeblock.secondwindow");

    // Shader source - 阶段2纹理采样 + 阶段3唇色 RGBA 叠加
    private static final String VERTEX_SHADER =
            "layout(location = 0) in vec2 aPos;\n" +
            "layout(location = 1) in vec2 aUV;\n" +
            "out vec2 vUV;\n" +
            "void main()\n" +
            "{\n" +
            "    vUV = aUV;\n" +
            "    gl_Position = vec4(aPos, 0.0, 1.0);\n" +
            "}\n";

    private static final String FRAGMENT_SHADER =
            "in vec2 vUV;\n" +
            "out vec4 FragColor;\n" +
            "uniform sampler2D uTex;\n" +
            "uniform vec4 uLipColor;\n" +
            "void main()\n" +
            "{\n" +
            "    vec4 texColor = texture(uTex, vUV);\n" +
            "    // 阶段3：唇色叠加层（a=0 时无影响）\n" +
            "    vec4 finalColor = mix(texColor, uLipColor, uLipColor.a);\n" +
            "    FragColor = vec4(finalColor.rgb, 1.0);\n" +
            "}\n";

    public SecondWindowRenderer() {
        if (BUG_MODE) {
            System.out.println("[CodeBlockMod] ⚠️ Bug模式已启用");
        }
    }

    public void initBackendSelection() {
        if (backendSelected) return;
        backendSelected = true;

        if (!VULKAN_ENABLED) {
            // Vulkan 在 AMD 760M 上已被确证不可用（驱动缺陷 + jemalloc 崩），直接走 OpenGL 特效叠加
            vulkanAvailable = false;
            vulkanDead = true;
            System.out.println("[CodeBlockMod] Vulkan 后端已禁用（codeblock.vulkan=false），使用 OpenGL 特效叠加");
            return;
        }

        // 检测 Vulkan 支持
        try {
            vulkanAvailable = GLFWVulkan.glfwVulkanSupported();
            System.out.println("[CodeBlockMod] Vulkan 支持: " + vulkanAvailable);
        } catch (Exception e) {
            System.err.println("[CodeBlockMod] Vulkan 检测失败: " + e.getMessage());
            vulkanAvailable = false;
        }

        // 如果 Vulkan 可用，使用 Vulkan 后端
        if (vulkanAvailable) {
            System.out.println("[CodeBlockMod] 使用 Vulkan 后端");
            vulkanRenderer = new SecondWindowVulkanRenderer();
            vulkanRenderer.initBackendSelection();
            return;
        }

        // 否则使用 OpenGL 后端
        System.out.println("[CodeBlockMod] 使用 OpenGL 后端");
    }

    public void hudRender() {
        // 内置测试窗口默认禁用（-Dcodeblock.secondwindow=true 才自启）。
        // 禁用时本渲染器完全短路：不创建窗口、不做任何 GLFW/GL 调用。
        if (!SECOND_WINDOW_AUTOSTART) {
            return;
        }

        // Vulkan 后端已就绪 → 走 Vulkan
        if (vulkanRenderer != null && vulkanRenderer.isReady()) {
            vulkanRenderer.hudRender();
            return;
        }

        // Vulkan 后端失败（initFailed）→ 永久固化 OpenGL，不再重试
        if (vulkanRenderer != null && !vulkanRenderer.isBackendReady()) {
            System.out.println("[CodeBlockMod] Vulkan 后端失败，固化 OpenGL fallback（不再重试）");
            vulkanRenderer = null;
            vulkanAvailable = false;
            vulkanDead = true;
        }

        if (!initialized) {
            initWindow();
        }

        if (windowHandle == 0L) {
            return;
        }

        if (BUG_MODE) {
            renderSecondWindowOnly();
            return;
        }

        renderSecondWindow();
    }

    private void initWindow() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) {
            System.err.println("[CodeBlockMod] MC未就绪，跳过第二窗口创建");
            return;
        }

        long mainHandle = mc.getWindow().handle();
        if (mainHandle == 0L) {
            System.err.println("[CodeBlockMod] 主窗口句柄为0");
            return;
        }

        // 独立上下文（不共享），避免 AMD 驱动多上下文崩溃
        windowHandle = GLFW.glfwCreateWindow(WINDOW_WIDTH, WINDOW_HEIGHT,
                "CodeBlockMod" + (BUG_MODE ? " [BUG]" : ""),
                MemoryUtil.NULL, MemoryUtil.NULL);

        if (windowHandle == 0L) {
            System.err.println("[CodeBlockMod] 创建第二窗口失败");
            return;
        }

        // 绑定第二窗口上下文
        GLFW.glfwMakeContextCurrent(windowHandle);
        GL11.glViewport(0, 0, WINDOW_WIDTH, WINDOW_HEIGHT);

        // 初始化 VAO/VBO/Shader
        initVertexArray();

        // 在独立上下文中上传纹理（AMD 安全）
        generateAndUploadTexture();
        System.out.println("[CodeBlockMod] 第二窗口就绪，纹理已上传");

        // 设置位置并显示
        GLFW.glfwSetWindowPos(windowHandle, WINDOW_X, WINDOW_Y);
        GLFW.glfwShowWindow(windowHandle);

        // ⚠️ 不再调 cleanupGLStateForSwitch：
        // 每帧 renderSecondWindow 都会切到第二上下文并在结束时解绑所有 GL 对象（unbind-all），
        // 初始化时那次多余的 glFinish 同步等待 + 跨上下文 GL 调用是 jemalloc 堆损坏的诱因之一。
        // 只需切回主上下文即可，GL 状态每帧会自然重置。
        System.out.println("[CodeBlockMod] >>> 切换回主窗口上下文 <<<");
        GLFW.glfwMakeContextCurrent(mainHandle);
        System.out.println("[CodeBlockMod] >>> 已切换回主窗口 <<<");

        initialized = true;
    }

    private void generateAndUploadTexture() {
        // 阶段2：从 MC 资源管线读贴图，拼成 w×h 图集，在独立上下文重新上传
        // （独立上下文纹理不共享主窗口，必须重传 CPU 像素；像素走 allocateDirect，
        //   但**不手动 memFree**——GC cleaner 托管，手动 free 会 double-free 损坏 jemalloc 堆）
        int w, h;
        if (presetEnabled && presetSourceW > 0 && presetSourceH > 0) {
            w = presetSourceW; h = presetSourceH;
        } else {
            w = TEX_W; h = TEX_H;
        }
        texW = w; texH = h;
        byte[] texData;
        String src = (displaySource == null) ? "blocks" : displaySource;
        if ("ui".equals(src)) {
            texData = buildUiAtlas(w, h);
        } else if ("screenshot".equals(src)) {
            texData = captureScreen(w, h);
        } else {
            texData = buildBlockAtlas(w, h);
        }

        textureId = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, textureId);
        java.nio.ByteBuffer bb = java.nio.ByteBuffer.allocateDirect(texData.length);
        bb.put(texData);
        bb.flip();
        GL11.glTexImage2D(
                GL11.GL_TEXTURE_2D, 0,
                35555,   // GL_SRGB8_ALPHA8 = 35555
                w, h, 0,
                GL11.GL_RGBA,
                GL11.GL_UNSIGNED_BYTE,
                bb
        );
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, 10497);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, 10497);
        // ⚠️ 不手动 memFree(bb)：allocateDirect 的 buffer 由 GC cleaner（LWJGL 分配器）托管，
        // 手动 free 会导致 GC 再 free 一次 → double-free 损坏 jemalloc 堆（进单人游戏崩的根因）。
        System.out.println("[CodeBlockMod] 特效纹理生成: " + w + "x" + h
                + ", textureId=" + textureId + ", source=" + currentSource);
    }

    /** 供 Blockly / 调用方切换第二窗口显示源："blocks" | "ui" | "screenshot"。 */
    public void setDisplaySource(String source) {
        displaySource = source;
        // 若窗口已初始化，下一帧重建纹理
        if (initialized && textureId != 0) {
            // 简单起见：标记需重建（下次 renderSecondWindow 检测到 textureId 为 0 会重新生成）
            textureId = 0;
            redrawRequested = true;
        }
    }

    /** 纹理实际尺寸（texW/texH）是否与期望 (w,h) 不一致 → 不一致返 true（需重建纹理）。 */
    private boolean textureDimsChanged(int w, int h) {
        return w != texW || h != texH;
    }

    /**
     * 阶段2 真正接入 MC 方块贴图：从资源管线读 6 张方块贴图（stone/dirt/wood/iron/glass/moss），
     * 拼成 w×h 灰底图集（每块 128×128，3 列 × 2 行居中，留灰底边距），返回 RGBA 字节（行优先，Y 向下）。
     * 读不到任何资源时回退中性灰（保持管线不崩）。
     */
    private byte[] buildBlockAtlas(int w, int h) {
        byte[] out = new byte[w * h * 4];
        // 默认灰底（0x808080），让留白区可读
        for (int i = 0; i < w * h; i++) {
            out[i * 4]     = (byte) 0x80;
            out[i * 4 + 1] = (byte) 0x80;
            out[i * 4 + 2] = (byte) 0x80;
            out[i * 4 + 3] = (byte) 0xFF;
        }

        String[] names = {"stone", "dirt", "oak_planks", "iron_block", "glass", "moss_block"};
        int cell = 128;                       // 每格贴图尺寸
        int cols = 3, rows = (int) Math.ceil(names.length / (double) cols);
        int totalW = cols * cell, totalH = rows * cell;
        int ox = Math.max(0, (w - totalW) / 2), oy = Math.max(0, (h - totalH) / 2);

        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getResourceManager() == null) {
            System.out.println("[CodeBlockMod] 贴图集：MC 资源管理器未就绪，回退灰底");
            return out;
        }
        int loaded = 0;
        for (int k = 0; k < names.length; k++) {
            String name = names[k];
            int col = k % cols, row = k / cols;
            int x0 = ox + col * cell, y0 = oy + row * cell;
            byte[] px = readBlockTexture(name, cell);
            if (px == null) {
                // 该块读不到：填透明黑占位（alpha=0 → 灰底透出），不崩
                System.out.println("[CodeBlockMod] 贴图读取失败: " + name);
                continue;
            }
            // px: 行优先 Y 向下 RGBA；贴到 (x0,y0)，越界裁剪
            for (int ry = 0; ry < cell; ry++) {
                int dy = y0 + ry;
                if (dy < 0 || dy >= h) continue;
                for (int rx = 0; rx < cell; rx++) {
                    int dx = x0 + rx;
                    if (dx < 0 || dx >= w) continue;
                    int si = (ry * cell + rx) * 4;
                    int di = (dy * w + dx) * 4;
                    out[di]     = px[si];
                    out[di + 1] = px[si + 1];
                    out[di + 2] = px[si + 2];
                    out[di + 3] = px[si + 3];
                }
            }
            loaded++;
        }
        currentSource = "blocks(" + loaded + "/" + names.length + ")";
        return out;
    }

    /** 从 MC 资源管线读指定方块贴图（minecraft:textures/block/<name>.png）为 cell×cell 的 RGBA 字节。 */
    private byte[] readBlockTexture(String name, int cell) {
        return readResourceTexture("textures/block/" + name + ".png", cell, cell);
    }

    /** 通用：从 MC 资源管线读任意贴图（minecraft:<rel>）放大到 cell×cell 的 RGBA 字节；读不到返 null。 */
    private byte[] readResourceTexture(String rel, int cell, int cellH) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getResourceManager() == null) return null;
        Identifier id = Identifier.fromNamespaceAndPath("minecraft", rel);
        try {
            java.util.List<Resource> stack = mc.getResourceManager().getResourceStack(id);
            if (stack == null || stack.isEmpty()) return null;
            Resource res = stack.get(0);
            try (java.io.InputStream in = res.open()) {
                NativeImage img = NativeImage.read(in);
                int iw = img.getWidth(), ih = img.getHeight();
                int[] pixels = img.getPixels();   // 0xAARRGGBB 行优先 Y 向下
                int pitch = img.format().components();
                int stride = iw * pitch;
                int cw = cell, ch = cellH;
                byte[] out = new byte[cw * ch * 4];
                for (int y = 0; y < ch; y++) {
                    for (int x = 0; x < cw; x++) {
                        int sx = x * iw / cw, sy = y * ih / ch;
                        int si = (sy * stride + sx * pitch);
                        int argb = pixels.length >= si + 3 ? pixels[si] : 0;
                        int a = (argb >>> 24) & 0xFF;
                        int r = (argb >>> 16) & 0xFF;
                        int g = (argb >>> 8)  & 0xFF;
                        int b =  argb         & 0xFF;
                        int o = (y * cw + x) * 4;
                        out[o]     = (byte) r;
                        out[o + 1] = (byte) g;
                        out[o + 2] = (byte) b;
                        out[o + 3] = (byte) a;
                    }
                }
                img.close();
                return out;
            }
        } catch (Exception e) {
            System.out.println("[CodeBlockMod] 贴图读取异常: " + rel + " -> " + e);
            return null;
        }
    }

    /** 阶段2 UI 模式：把游戏内界面元素（背包面板/创造标签/成就底纹/熔炉）抠出来拼图集。 */
    private byte[] buildUiAtlas(int w, int h) {
        byte[] out = new byte[w * h * 4];
        for (int i = 0; i < w * h; i++) {
            out[i * 4]     = (byte) 0x1a;
            out[i * 4 + 1] = (byte) 0x1a;
            out[i * 4 + 2] = (byte) 0x20;
            out[i * 4 + 3] = (byte) 0xFF;
        }
        String[] rel = {
            "textures/gui/container/inventory.png",
            "textures/gui/container/creative_inventory/tab_inventory.png",
            "textures/gui/advancements/backgrounds/stone.png",
            "textures/gui/container/furnace.png"
        };
        int cell = 128;
        int cols = 2, rows = 2;
        int ox = Math.max(0, (w - cols * cell) / 2), oy = Math.max(0, (h - rows * cell) / 2);
        int loaded = 0;
        for (int k = 0; k < rel.length; k++) {
            int col = k % cols, row = k / cols;
            int x0 = ox + col * cell, y0 = oy + row * cell;
            byte[] px = readResourceTexture(rel[k], cell, cell);
            if (px == null) {
                System.out.println("[CodeBlockMod] UI贴图读取失败: " + rel[k]);
                continue;
            }
            for (int ry = 0; ry < cell; ry++) {
                int dy = y0 + ry;
                if (dy < 0 || dy >= h) continue;
                for (int rx = 0; rx < cell; rx++) {
                    int dx = x0 + rx;
                    if (dx < 0 || dx >= w) continue;
                    int si = (ry * cell + rx) * 4;
                    int di = (dy * w + dx) * 4;
                    out[di]     = px[si];
                    out[di + 1] = px[si + 1];
                    out[di + 2] = px[si + 2];
                    out[di + 3] = px[si + 3];
                }
            }
            loaded++;
        }
        currentSource = "ui(" + loaded + "/" + rel.length + ")";
        return out;
    }

    /** 截图模式：把主窗口画面（含背包 UI 等界面层）blit 回 CPU，缩放到 800x600 贴到第二窗口。
     *  走 Screenshot.takeScreenshot(mainRenderTarget, Consumer<NativeImage>)——独立上下文不共享主 GPU 纹理，
     *  必须读回 CPU 像素重传；像素经 allocateDirect 但不手动 memFree（防 jemalloc double-free 回归）。
     *  本方法【自含上下文切换】：切到主上下文抓像素，抓完切回调用者当前上下文（第二窗口）交回。 */
    private byte[] captureScreen(int w, int h) {
        Minecraft mc = Minecraft.getInstance();
        com.mojang.blaze3d.pipeline.RenderTarget mainRT =
                (mc != null && mc.gameRenderer != null) ? mc.gameRenderer.mainRenderTarget() : null;
        if (mc == null || mainRT == null || mc.getWindow() == null) {
            System.out.println("[CodeBlockMod] 截图：mainRenderTarget 未就绪");
            return greyScreenPlaceholder(w, h, 0x20, 0x28, 0x30);
        }
        long ourCtx = windowHandle; // 本方法假定在第二窗口上下文调用
        // 切主上下文抓像素
        GLFW.glfwMakeContextCurrent(mc.getWindow().handle());
        java.util.concurrent.atomic.AtomicReference<byte[]> result = new java.util.concurrent.atomic.AtomicReference<>();
        try {
            net.minecraft.client.Screenshot.takeScreenshot(mainRT, (img) -> {
                try {
                    int iw = img.getWidth(), ih = img.getHeight();
                    int[] px = img.getPixels();   // 0xAARRGGBB 行优先 Y 向下
                    int pitch = img.format().components();
                    int stride = iw * pitch;
                    byte[] out = new byte[w * h * 4];
                    for (int y = 0; y < h; y++) {
                        for (int x = 0; x < w; x++) {
                            int sx = x * iw / w, sy = y * ih / h;
                            int si = sy * stride + sx * pitch;
                            int argb = px.length >= si ? px[si] : 0;
                            int a = (argb >>> 24) & 0xFF;
                            int r = (argb >>> 16) & 0xFF;
                            int g = (argb >>> 8)  & 0xFF;
                            int b =  argb         & 0xFF;
                            int o = (y * w + x) * 4;
                            out[o]     = (byte) r;
                            out[o + 1] = (byte) g;
                            out[o + 2] = (byte) b;
                            out[o + 3] = (byte) a;
                        }
                    }
                    result.set(out);
                } finally {
                    try { img.close(); } catch (Exception ignored) {}
                }
            });
        } catch (Exception e) {
            System.out.println("[CodeBlockMod] 截图抓取异常: " + e);
        }
        // 切回第二窗口上下文（上传/后续 GL 调用在此上下文）
        if (ourCtx != 0L) {
            GLFW.glfwMakeContextCurrent(ourCtx);
        }
        if (result.get() != null) {
            currentSource = "screenshot(" + w + "x" + h + ")";
        }
        return result.get();
    }

    /** 截图失败 / 未就绪时的深色占位底。 */
    private byte[] greyScreenPlaceholder(int w, int h, int r, int g, int b) {
        byte[] out = new byte[w * h * 4];
        for (int i = 0; i < w * h; i++) {
            out[i * 4]     = (byte) r;
            out[i * 4 + 1] = (byte) g;
            out[i * 4 + 2] = (byte) b;
            out[i * 4 + 3] = (byte) 0xFF;
        }
        currentSource = "screenshot(placeholder)";
        return out;
    }

    /**
     * 阶段3：唇色 RGBA 叠加。由 Blockly 积木 set_lip_color 触发（经 CodeBlockModClient.requestLipColor）。
     * 参数取 0~255 的整型 RGBA，内部归一到 0~1f；a=0 表示关闭叠加。
     */
    public void setLipColor(int r, int g, int b, int a) {
        lipR = (r & 0xFF) / 255.0f;
        lipG = (g & 0xFF) / 255.0f;
        lipB = (b & 0xFF) / 255.0f;
        lipA = (a & 0xFF) / 255.0f;
        redrawRequested = true;
    }

    /** 重置唇色叠加（a=0），保留背景色。 */
    public void clearLipColor() {
        lipA = 0f;
        redrawRequested = true;
    }

    /** Blockly 积木 render_second_window 触发：请求立即重绘第二窗口。 */
    public void requestRenderUpdate() {
        redrawRequested = true;
    }

    private void initVertexArray() {
        float[] vertices = {
            -1.0f, -1.0f,  0.0f, 0.0f,
             1.0f, -1.0f,  1.0f, 0.0f,
             1.0f,  1.0f,  1.0f, 1.0f,
            -1.0f, -1.0f,  0.0f, 0.0f,
             1.0f,  1.0f,  1.0f, 1.0f,
            -1.0f,  1.0f,  0.0f, 1.0f
        };

        vaoId = GL30.glGenVertexArrays();
        GL30.glBindVertexArray(vaoId);

        vboId = GL15.glGenBuffers();
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vboId);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, vertices, GL15.GL_STATIC_DRAW);

        GL20.glVertexAttribPointer(0, 2, GL11.GL_FLOAT, false, 4 * 4, 0);
        GL20.glEnableVertexAttribArray(0);
        GL20.glVertexAttribPointer(1, 2, GL11.GL_FLOAT, false, 4 * 4, 2 * 4);
        GL20.glEnableVertexAttribArray(1);

        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        GL30.glBindVertexArray(0);

        shaderProgram = compileShaderProgram();
        if (shaderProgram == 0) {
            System.err.println("[CodeBlockMod] Shader 编译失败");
        } else {
            System.out.println("[CodeBlockMod] Shader 编译成功, program=" + shaderProgram);
            System.out.println("[CodeBlockMod] >>> 检查 VAO/VBO 状态 <<<");
            System.out.println("[CodeBlockMod] vaoId=" + vaoId + " vboId=" + vboId + " textureId=" + textureId);
            int err = GL11.glGetError();
            System.out.println("[CodeBlockMod] GL error after compile: " + (err == GL11.GL_NO_ERROR ? "NONE" : err));
        }
    }

    private int compileShaderProgram() {
        int vertexShader = GL20.glCreateShader(GL20.GL_VERTEX_SHADER);
        GL20.glShaderSource(vertexShader, VERTEX_SHADER);
        GL20.glCompileShader(vertexShader);

        if (GL20.glGetShaderi(vertexShader, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            String info = GL20.glGetShaderInfoLog(vertexShader, 1024);
            System.err.println("[CodeBlockMod] Vertex shader compile failed: " + info);
            return 0;
        }

        int fragmentShader = GL20.glCreateShader(GL20.GL_FRAGMENT_SHADER);
        GL20.glShaderSource(fragmentShader, FRAGMENT_SHADER);
        GL20.glCompileShader(fragmentShader);

        if (GL20.glGetShaderi(fragmentShader, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            String info = GL20.glGetShaderInfoLog(fragmentShader, 1024);
            System.err.println("[CodeBlockMod] Fragment shader compile failed: " + info);
            return 0;
        }

        int program = GL20.glCreateProgram();
        GL20.glAttachShader(program, vertexShader);
        GL20.glAttachShader(program, fragmentShader);
        GL20.glLinkProgram(program);

        if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
            String info = GL20.glGetProgramInfoLog(program, 1024);
            System.err.println("[CodeBlockMod] Program link failed: " + info);
            return 0;
        }

        return program;
    }

    private void renderSecondWindow() {
        GLFW.glfwPollEvents();
        GLFW.glfwMakeContextCurrent(windowHandle);

        // ===== 预设自动识别（tick 轮询主窗口界面类型 → 自动切 screenshot + 自动对齐尺寸）=====
        // 仅当 presetEnabled 且 displaySource==null（未手动指定）时生效。
        Minecraft mc0 = Minecraft.getInstance();
        if (presetEnabled && displaySource == null && mc0 != null) {
            String preset = detectPreset(mc0);
            if (!preset.equals(lastPresetKey)) {
                lastPresetKey = preset;
                // 对齐 GUI 尺寸到主窗口渲染缓冲区（窗口物理宽高），让截图填满第二窗口
                if (mc0.getWindow() != null) {
                    com.mojang.blaze3d.platform.Window win = mc0.getWindow();
                    int gw = win.getWidth() > 0 ? win.getWidth() : 0;
                    int gh = win.getHeight() > 0 ? win.getHeight() : 0;
                    presetSourceW = gw;
                    presetSourceH = gh;
                }
                // 凡是识别到预设（含 "world"=主界面世界可见）都走 screenshot 实时抓屏
                if (preset != null && !preset.isEmpty()) {
                    displaySource = "screenshot";
                    // 预设切换：重建纹理（用 GUI 尺寸）
                    if (initialized && textureId != 0) {
                        textureId = 0;
                        redrawRequested = true;
                    }
                    System.out.println("[CodeBlockMod] 预设识别 -> " + preset
                            + " (" + presetSourceW + "x" + presetSourceH + ")");
                }
            }
        }

        // 若切了显示源（setDisplaySource / 预设识别把 textureId 置 0），按需重建纹理
        if (textureId == 0 && initialized && shaderProgram != 0) {
            generateAndUploadTexture();
        }

        // screenshot 实时镜像：每 SCREENSHOT_INTERVAL 帧重抓一帧主画面，原地更新纹理。
        // captureScreen 自含上下文切换（切主上下文抓像素→回第二上下文），此处当前在第二上下文。
        // 尺寸：预设开启时对齐 GUI 尺寸（presetSourceW/H），否则用默认 TEX_W/H。
        if ("screenshot".equals(displaySource) && textureId != 0 && initialized) {
            if ((screenshotFrameCounter++ % SCREENSHOT_INTERVAL) == 0) {
                int cw = presetEnabled && presetSourceW > 0 ? presetSourceW : TEX_W;
                int ch = presetEnabled && presetSourceH > 0 ? presetSourceH : TEX_H;
                // GUI 尺寸变化时纹理也要重建（宽高不匹配 glTexSubImage2D 会失败）
                if (presetEnabled && presetSourceW > 0 && textureDimsChanged(cw, ch)) {
                    generateAndUploadTexture();
                }
                byte[] cap = captureScreen(cw, ch);
                if (cap != null) {
                    java.nio.ByteBuffer bb = java.nio.ByteBuffer.allocateDirect(cap.length);
                    bb.put(cap);
                    bb.flip();
                    GL11.glBindTexture(GL11.GL_TEXTURE_2D, textureId);
                    GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, cw, ch,
                            GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, bb);
                    GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
                    // ⚠️ 不手动 memFree(bb)：allocateDirect 由 GC cleaner 托管（防 jemalloc double-free）
                }
            }
        }

        // 阶段1：清可配置背景色（默认红，setLipColor 可改）
        GL11.glClearColor(clearR, clearG, clearB, clearA);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);

        // 阶段2+3：纹理采样 + 唇色叠加（shader 内 mix）
        if (textureId != 0 && shaderProgram != 0) {
            tryRenderTexture();
        }

        GLFW.glfwSwapBuffers(windowHandle);

        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getWindow() != null) {
            GLFW.glfwMakeContextCurrent(mc.getWindow().handle());
        }
    }

    private void tryRenderTexture() {
        if (shaderProgram == 0 || textureId == 0) return;

        GL20.glUseProgram(shaderProgram);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, textureId);
        int uTexLoc = GL20.glGetUniformLocation(shaderProgram, "uTex");
        GL20.glUniform1i(uTexLoc, 0);

        // 阶段3：把当前唇色传入 shader（未设置时 uLipColor.a=0 → 不叠加）
        int uLipLoc = GL20.glGetUniformLocation(shaderProgram, "uLipColor");
        if (uLipLoc >= 0) {
            GL20.glUniform4f(uLipLoc, lipR, lipG, lipB, lipA);
        }

        GL30.glBindVertexArray(vaoId);
        GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 6);
        GL30.glBindVertexArray(0);

        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        GL20.glUseProgram(0);
    }

    private void renderSecondWindowOnly() {
        GLFW.glfwMakeContextCurrent(windowHandle);
        GL11.glClearColor(0.9f, 0.1f, 0.2f, 1.0f);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        GLFW.glfwSwapBuffers(windowHandle);
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getWindow() != null) {
            GLFW.glfwMakeContextCurrent(mc.getWindow().handle());
        }
    }

    public void cleanup() {
        if (vulkanRenderer != null) {
            vulkanRenderer = null;
        }

        if (windowHandle != 0L) {
            GLFW.glfwDestroyWindow(windowHandle);
            windowHandle = 0L;
            initialized = false;
        }
        texturePixels = null;
    }

    public boolean isBackendSelected() {
        return backendSelected;
    }

    public boolean isReady() {
        return initialized && windowHandle != 0L;
    }

    public long getWindowHandle() {
        return windowHandle;
    }

    public boolean isBugMode() {
        return BUG_MODE;
    }
}
