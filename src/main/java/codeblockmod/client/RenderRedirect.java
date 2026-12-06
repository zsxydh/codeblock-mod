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

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 渲染重定向控制入口：主窗口 + 小窗口黑屏状态管理。
 *
 * - 主窗口黑屏：Mixin MinecraftRenderMixin 拦截 blitFromTexture，blit 后清屏为黑。
 * - 小窗口黑屏：SecondWindowManager.tickAll 读取此标志，跳过对应窗口的 tick（不渲染内容，只清背景色）。
 */
public final class RenderRedirect {

    /** 主窗口渲染抑制开关。Mixin 读取此标志。 */
    private static volatile boolean suppressMainRender = false;

    /** 小窗口黑屏集合：存被黑屏的小窗口 id。tickAll 读取此集合决定是否跳过渲染。 */
    private static final Set<String> suppressedWindows = ConcurrentHashMap.newKeySet();

    private RenderRedirect() {}

    /**
     * 主窗口黑屏开关。防抖：状态变化才打日志（while(true) 高频调用防刷屏）。
     * @param suppress true=黑屏；false=正常
     */
    public static void setSuppressMainRender(boolean suppress) {
        if (suppressMainRender == suppress) return;
        suppressMainRender = suppress;
        System.out.println("[CodeBlockMod] 主窗口渲染抑制: " + suppress);
    }

    /** 查询主窗口是否黑屏。 */
    public static boolean isSuppressMainRender() {
        return suppressMainRender;
    }

    /**
     * 小窗口黑屏开关。
     * @param id       窗口编号
     * @param suppress true=黑屏（跳过内容渲染，只清背景色）；false=正常
     */
    public static void setSuppressWindow(String id, boolean suppress) {
        if (id == null || id.isEmpty()) return;
        if (suppress) {
            suppressedWindows.add(id);
        } else {
            suppressedWindows.remove(id);
        }
        System.out.println("[CodeBlockMod] 小窗口渲染抑制: " + id + " -> " + suppress);
    }

    /** 查询某小窗口是否黑屏。 */
    public static boolean isWindowSuppressed(String id) {
        return id != null && suppressedWindows.contains(id);
    }

    /** 黑屏专用纯黑纹理（懒创建，尺寸跟随主窗口）。 */
    private static com.mojang.blaze3d.textures.GpuTexture blackTex = null;
    private static com.mojang.blaze3d.textures.GpuTextureView blackView = null;
    private static int blackW = 0, blackH = 0;
    /** 黑屏失败日志节流（5s 一次，防每帧刷日志——旧版教训）。 */
    private static volatile long lastBlackErrMs = 0;

    /** 获取纯黑纹理视图（懒创建+尺寸跟随主窗口+每次调用清黑）。
     *  黑屏模式 blit 它到主窗口——完全不碰 mainRenderTarget。
     *  ⚠️ usage 四标志全给（V3.33 全链字节码实锤，不再挤牙膏）：
     *  - TEXTURE_BINDING(4)：blitFromTexture 内部 GL 采样；
     *  - COPY_SRC(2)：GpuSurface.blitFromTexture 接口校验"presented to the screen"；
     *  - COPY_DST(1)：CommandEncoder.clearColorTexture 接口校验（第三轮日志实锤 must have USAGE_COPY_DST）；
     *  - RENDER_ATTACHMENT(8)：clearColorTexture 接口校验（第二轮日志实锤）。
     *  校验全在接口层（CommandEncoder.verifyColorTexture / GpuSurface.blitFromTexture）；
     *  GL 实现 GlCommandEncoder.clearColorTexture 本身无校验（FBO attach+clear）。
     *  挤牙膏三轮的教训：V3.17=TEXTURE_BINDING|COPY_DST(5)→clear 挂 RENDER_ATTACHMENT；
     *  V3.30b 删 COPY_DST 换 COPY_SRC(6)→还是挂 RENDER_ATTACHMENT；V3.32 补 RENDER_ATTACHMENT(14)
     *  →挂 COPY_DST（COPY_DST 删早了！）；V3.33 四全给(15)——根因是从不一次性给全 usage。
     *  另：present 有"Must blit before presenting"硬校验——不能跳过 blit 纯不渲染，必须 blit 黑图。
     *  ⚠️ 旧方案是 blit 后 GL clear “当前绑定的 FBO”，但 26.2 的 blitFromTexture 是抽象 API，
     *  调用后 GL 绑定状态不可预期，实测清掉的是 mainRenderTarget 本身→
     *  黑屏模式下 screen 镜像/HUD 特写抓到的全是黑（数据实证：HUD dump 全黑）。 */
    public static com.mojang.blaze3d.textures.GpuTextureView getBlackView(com.mojang.blaze3d.systems.CommandEncoder encoder, int w, int h) {
        try {
            if (blackTex == null || blackTex.isClosed() || blackW != w || blackH != h) {
                if (blackView != null && !blackView.isClosed()) blackView.close();
                if (blackTex != null && !blackTex.isClosed()) blackTex.close();
                com.mojang.blaze3d.systems.GpuDevice device = com.mojang.blaze3d.systems.RenderSystem.getDevice();
                blackTex = device.createTexture(() -> "codeblockmod-black-screen",
                        com.mojang.blaze3d.textures.GpuTexture.USAGE_TEXTURE_BINDING
                                | com.mojang.blaze3d.textures.GpuTexture.USAGE_COPY_SRC
                                | com.mojang.blaze3d.textures.GpuTexture.USAGE_COPY_DST
                                | com.mojang.blaze3d.textures.GpuTexture.USAGE_RENDER_ATTACHMENT,
                        com.mojang.blaze3d.GpuFormat.RGBA8_UNORM, Math.max(1, w), Math.max(1, h), 1, 1);
                blackView = device.createTextureView(blackTex);
                blackW = w; blackH = h;
            }
            encoder.clearColorTexture(blackTex, new org.joml.Vector4f(0f, 0f, 0f, 1f));
            return blackView;
        } catch (Throwable t) {
            if (System.currentTimeMillis() - lastBlackErrMs > 5000) {
                lastBlackErrMs = System.currentTimeMillis();
                System.out.println("[CodeBlockMod] 黑屏纹理获取失败（回退正常 blit）: " + t);
            }
            return null;
        }
    }
}
