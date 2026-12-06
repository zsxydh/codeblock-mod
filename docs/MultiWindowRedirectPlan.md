<!--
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
 -->

# 多窗口渲染重定向技术方案（基于 DeepSeek 路线 + 26.2 实测 API）

## 0. 背景与目标

**目标**：主窗口黑屏（或隐藏），将 3D 世界、HUD、F3 文字分别渲染到独立的 GLFW 小窗口中实时显示。

** DeepSeek 路线核心**：将渲染目标与游戏逻辑解耦——主窗口保留游戏逻辑（tick/输入/世界更新），但通过 Mixin 拦截其渲染流程，让渲染输出到独立小窗口。

**前置确认**：主窗口黑屏时游戏逻辑仍正常运行（此前的 bug 已证明，用户确认，跳过验证步骤）。

---

## 1. 26.2 实测 API（javap 反编译 minecraft-merged-043a8b3edf-26.2.jar）

### 1.1 GameRenderer（主渲染入口）
```
public class net.minecraft.client.renderer.GameRenderer {
    private final net.minecraft.client.Minecraft minecraft;
    private final com.mojang.blaze3d.pipeline.RenderTarget mainRenderTarget;  // 主渲染目标
    public final net.minecraft.client.renderer.ItemInHandRenderer itemInHandRenderer;
    
    public void render(net.minecraft.client.DeltaTracker, boolean);  // ★主渲染入口
    public void renderLevel(net.minecraft.client.DeltaTracker);       // ★3D世界渲染
    public com.mojang.blaze3d.pipeline.RenderTarget mainRenderTarget(); // 获取主RT
}
```

### 1.2 LevelRenderer（3D 世界渲染器）
```
public class net.minecraft.client.renderer.LevelRenderer {
    // ⚠️ 复杂签名，需要 GraphicsResourceAllocator + CameraRenderState + Matrix4fc 等
    public void render(
        com.mojang.blaze3d.resource.GraphicsResourceAllocator,
        net.minecraft.client.DeltaTracker,
        boolean,
        net.minecraft.client.renderer.state.level.CameraRenderState,
        org.joml.Matrix4fc,
        com.mojang.blaze3d.buffers.GpuBufferSlice,
        org.joml.Vector4f,
        boolean
    );
}
```

### 1.3 RenderTarget（⚠️ 26.2 重大变化）
```
public abstract class com.mojang.blaze3d.pipeline.RenderTarget {
    public int width;
    public int height;
    public final boolean useDepth;
    protected final com.mojang.blaze3d.GpuFormat format;
    protected com.mojang.blaze3d.textures.GpuTexture colorTexture;
    protected com.mojang.blaze3d.textures.GpuTextureView colorTextureView;
    
    // ⚠️ 26.2 已删除 bind()/bindWrite() 方法！不再是直接 GL FBO 绑定
    public void resize(int, int);
    public void createBuffers(int, int);
    public com.mojang.blaze3d.textures.GpuTexture getColorTexture();
    public com.mojang.blaze3d.textures.GpuTextureView getColorTextureView();
    public void blitAndBlendToTexture(GpuTextureView, GpuTextureView);
}
```
**关键发现**：26.2 的 `RenderTarget` 已从"GL FBO 包装"抽象化为"GPU 纹理资源描述"。没有 `bind()` 方法意味着**不能简单地 `glBindFramebuffer` 重定向**——渲染目标由 Blaze3D 的 `GpuDevice` 统一管理。

### 1.4 Gui / Hud / DebugScreenOverlay（26.2 改 extractRenderState 模式）
```
public class net.minecraft.client.gui.Gui {
    public final net.minecraft.client.gui.Hud hud;        // HUD 元素
    private net.minecraft.client.gui.screens.Screen screen; // 当前界面
    public net.minecraft.client.gui.screens.Screen screen(); // ★当前界面 getter
    public void extractRenderState(...);  // ⚠️ 26.2 用 extract 替代了直接 render
}

public class net.minecraft.client.gui.Hud {
    public void extractRenderState(GuiGraphicsExtractor, DeltaTracker);  // ★HUD 提取
    public void extractDebugOverlay(GuiGraphicsExtractor);              // ★F3 提取
}

public class net.minecraft.client.gui.components.DebugScreenOverlay {
    public void extractRenderState(net.minecraft.client.gui.GuiGraphicsExtractor); // ★F3 文本提取
    private void extractLines(GuiGraphicsExtractor, List<String>, boolean);        // F3 行文本
}
```
**关键发现**：26.2 的 GUI 渲染已改为"extractRenderState 提取渲染状态 → 统一绘制"模式，不是直接 `render()`。这比 DeepSeek 假设的"Mixin Gui.render 重绘"要复杂——需要 hook `extractRenderState` 提取 `GuiGraphicsExtractor` 里的状态。

### 1.5 Minecraft 关键字段
```
public class net.minecraft.client.Minecraft {
    public final net.minecraft.client.gui.Font font;       // 字体（绘制文字用）
    public final net.minecraft.client.gui.Gui gui;         // ★GUI 管理器（public）
    public final net.minecraft.client.renderer.GameRenderer gameRenderer; // 渲染器
}
```

---

## 2. 细化实施步骤（DeepSeek 四步 → 12 子步）

### 第一步：多窗口与上下文共享（✅ 已完成大部分）

| 子步 | 内容 | 状态 |
|------|------|------|
| 1.1 | 创建独立 GLFW 窗口（`glfwCreateWindow`） | ✅ 已有 `SecondWindowManager` |
| 1.2 | 上下文共享（share 参数传主窗口 handle） | ⬜ 当前传 NULL，需改 |
| 1.3 | VAO 等容器对象在共享上下文里重建 | ⬜ 已知限制，已处理 |

**1.2 改进点**：当前 `glfwCreateWindow` 第三参 `share` 传 `MemoryUtil.NULL`。改成传主窗口 handle 后，纹理/缓冲等 GL 对象可跨窗口共享，抓屏镜像时不用拷贝像素到独立纹理。但 VAO 不共享（GLFW 文档明确），需在每个窗口上下文里重建——我们已经在 `ensureQuadPipeline` 里这么做了。

### 第二步：渲染重定向（主窗口黑屏 + 3D 世界到小窗口）

| 子步 | 内容 | 难度 | 风险 |
|------|------|------|------|
| 2.1 | Mixin `GameRenderer.render` 头部 `return`，主窗口黑屏 | ⭐⭐ | 低（已验证可行） |
| 2.2 | 在小窗口上下文里调 `GameRenderer.renderLevel` 渲染 3D 世界 | ⭐⭐⭐⭐⭐ | **极高** |
| 2.3 | 处理 `RenderTarget` 抽象化（26.2 无 `bind`，需绕过或用 Blaze3D API） | ⭐⭐⭐⭐⭐ | **极高** |
| 2.4 | 摄像机矩阵/视口适配小窗口尺寸 | ⭐⭐⭐ | 中 |

**2.2-2.3 是整个方案最难的部分**：26.2 的 `renderLevel` 依赖 `GraphicsResourceAllocator` + `CameraRenderState` + `Matrix4fc` 等复杂参数，且渲染输出由 `RenderTarget`（GpuTexture 抽象）管理，没有简单的 `glBindFramebuffer` 重定向。

**建议的 2.2 替代方案**：不调 `renderLevel`（太复杂），而是：
- 让主窗口正常渲染到 `mainRenderTarget`
- 渲染完成后把 `mainRenderTarget.getColorTextureView()` 的内容 blit 到小窗口的纹理（类似当前 `Screenshot.takeScreenshot` 但用 `blitAndBlendToTexture` 避免读回 CPU）
- 这样 3D 世界仍然在主窗口渲染（但主窗口黑屏不显示），小窗口显示 blit 过来的画面

### 第三步：HUD 与 F3 文字提取到独立窗口

| 子步 | 内容 | 难度 | 风险 | 状态 |
|------|------|------|------|------|
| 3.1 | Mixin `Hud.extractRenderState`，捕获 `GuiGraphicsExtractor` 里的 HUD 状态 | ⭐⭐⭐ | 中 | ✅ V3.21 改方案：帧尾公开 API 二次录制（不用 Mixin 捕获，见下） |
| 3.2 | 在小窗口上下文里用捕获的状态重绘 HUD | ⭐⭐⭐ | 中 | ✅ V3.21：自有 GuiRenderer 渲到离屏 RT + mainRenderTarget 重定向 |
| 3.3 | Mixin `DebugScreenOverlay.extractRenderState`，捕获 F3 文本行 | ⭐⭐ | 低 | ✅ V3.8-V3.11 已实现 |
| 3.4 | 在小窗口用 `Font.draw` 重绘 F3 文字 | ⭐⭐ | 低 | ✅ 已实现（自绘文字管线） |
| 3.5 | GL 状态保存/恢复（跨上下文切换） | ⭐⭐⭐⭐ | 中 | ✅ 已实现 |

**3.1/3.2 实际实现（V3.21，替代原 Mixin 捕获方案）**：
- 帧尾（renderFrame RETURN 钩子）用公开 API 把 HUD 层**二次录制**到自己的 `GuiRenderState`：`new GuiGraphicsExtractor(mc, hudState, mx, my)` + `mc.gui.hud.extractRenderState(ex, mc.getDeltaTracker())`（纯录制、帧内幂等，反编译实证）
- 自有 `GuiRenderer(hudState, mc.gameRenderer.featureRenderDispatcher(), List.of())`（PIP 空列表：实体/皮肤/书/旗帜预览都是 Screen 层，HUD 无 PIP）
- `GuiRenderer.draw()` 写死画到 `gameRenderer.mainRenderTarget()` → 唯一 Mixin：`mainRenderTarget()` 命中重定向标志时返回离屏 `TextureTarget`（RGBA8+D32，尺寸跟主画面）
- 渲染前清离屏为全透明+清深度（HUD 层无 blur 分段，draw() 不会自清深度）
- `Screenshot.takeScreenshot(离屏RT)` 读回 → 裁剪 GUI 182×52 居中贴底 → 行序翻转（drawQuad UV(0,0) 在窗口底部）→ 小窗口纯黑底 + letterbox 显示
- 与 V3.11-V3.20 截屏裁剪方案的区别：不再碰主画面像素 → 无世界画面、无 ESC 菜单蒙版、黑屏完全无关、透明背景纯 HUD 元素

### 第四步：输入事件桥接（已取消——与用户用法不符）

**用户实际用法：操作全在主窗口（键鼠都在主窗口），小窗口纯显示（分屏监视器）**。
小窗口创建时即 focusable=false 不抢焦点不收输入，无需任何桥接。
原设想的"对着小窗口玩"场景不存在，本板块整体作废。

| 子步 | 内容 | 难度 | 风险 | 状态 |
|------|------|------|------|------|
| 4.1 | 为小窗口注册 GLFW 输入回调（key/cursor/mouse） | ⭐⭐ | 低 | ❌ 取消 |
| 4.2 | 桥接到 Minecraft 的 `KeyboardHandler`/`MouseHandler` | ⭐⭐⭐⭐ | 中 | ❌ 取消 |
| 4.3 | 焦点管理（哪个小窗口接收输入） | ⭐⭐⭐ | 中 | ❌ 取消 |

（如未来需要：26.2 的 KeyboardHandler.keyPress(long,int,KeyEvent)/charTyped(long,CharacterEvent) 与
MouseHandler.onButton(long,MouseButtonInfo,int)/onScroll/onMove 均为 private，事件对象 KeyEvent(key,scancode,modifiers)、
CharacterEvent(codepoint) 是 public record，可构造——Mixin @Invoker 暴露即可转发，window 参数传主窗口 handle。）

---

## 3. 推荐实施顺序（按难度递增 + 风险递增）

**阶段 A（低风险，快速验证）**：
1. 子步 1.2：上下文共享改造（改 `share` 参数）
2. 子步 2.1：Mixin 主窗口黑屏
3. 子步 2.2 替代方案：blit `mainRenderTarget` 到小窗口（不调 `renderLevel`）

**阶段 B（中风险，HUD/F3 提取）**：
4. 子步 3.3-3.4：F3 文字提取到小窗口 ✅（V3.8-V3.11）
5. 子步 3.1-3.2：HUD 提取到小窗口 ✅（V3.11 截屏版 → V3.20 修像素索引 → V3.21 纯层渲染，见第三步）
6. 子步 3.5：GL 状态管理 ✅

**阶段 C（高风险，完整重定向）**：
7. 子步 2.2-2.4：直接在小窗口调 `renderLevel`（如果阶段 A 的 blit 方案不够）
8. ~~子步 4.1-4.3：输入桥接~~ ❌ 已取消（用户操作全在主窗口，小窗口纯显示）

## 项目状态（2026-10-11，V3.29）

阶段 A/B 完成（多窗口分屏显示全家桶：复刻主画面/HUD 特写/F3 文字/黑屏），阶段 C 输入桥接取消。
HUD 特写历经 V3.11（截屏版）→V3.20（像素索引修复）→V3.21（纯层渲染）→V3.22-V3.24（元素白名单+内部链修复）
→V3.25（精确重定向堵直画旁路）→V3.26（清理）→V3.27（裁剪加宽）。已推送 Gitee（a2511c5）。

### V3.29：screen 镜像 GPU 直通两阶段（2026-10-11）

**阶段一（默认启用）：PBO 异步读回**——替换 V3.28 的 Screenshot.takeScreenshot 同步路径：
- 路径与 26.2 官方 `GlCommandEncoder.copyTextureToBuffer` 同构（javap 反编译实证：官方也是自建只读 FBO
  attach 主 RT 颜色纹理 + glReadPixels 写 GL_PIXEL_PACK_BUFFER + queueFencedTask）
- 双 PBO 交替：本帧发起 DMA（READ_FBO attach → glReadPixels → fence），下一 tick fence 完成后
  map 拷入 stage 再上传窗口纹理——**主 context 零同步阻塞**，免 NativeImage 分配与 200 万像素 int→byte 循环
- 消费不堵塞：每 tick 先上传上轮整帧再消费已完成 PBO，画面延迟仅 1-2 帧
- 自适应回退：attach 失败/非 GL 后端/异常 → pboBroken 永久回退 V3.28 同步截图路径（snapshot 恒走同步路径）
- 行序修正：glReadPixels 行 0=画面底部（GL 原序）→ 不翻转直接上传与 drawQuad UV(0,0)=窗口底部匹配正立；
  旧路径 takeScreenshot 产物 NativeImage 行 0=画面顶部且 screen 路径未翻转（理论倒立的潜伏问题，PBO 路径自然修正）

**阶段二（实验开关，默认关闭）：share context 零拷贝**——`-Dcodeblock.mirrorshare=true`：
- 窗口创建时 glfwCreateWindow share=主窗口 handle（GL 共享对象命名空间）
- 本窗口 context 里 glBlitFramebuffer（主 RT 颜色纹理 → 自建镜像纹理）GPU 直拷，零 CPU 读回零上传
- 每 screenInterval 帧一次 blit + 每帧绘制；FBO 不完整/异常自动 shareBroken 回落阶段一
- 历史风险（为何默认关）：AMD 驱动多上下文状态混乱（2026-09-13 崩溃史）+ 共享命名空间对象误删怪象——
  现在对象生命周期严格（只删自己 glGen 的），待用户实机验证后考虑转正

**顺手修复两个潜伏 bug**：
1. destroy() 上下文错误：旧代码在 prevCtx（通常是主 ctx）里删窗口 context 的纹理 id → 若同 id 恰好
   命中主 ctx 无关对象会误删 MC 纹理（部分历史"ID 污染"怪象的根源），现强制切本窗口 ctx 删自己资源
2. 旧 create() 注释与实际不符（写反了 share 语义），更正并加实验开关说明

后续可选方向：screen 镜像 GPU 直通优化（blit 替代截图读回，多窗口时更省 CPU）。

---

## 4. 风险与备选

**主要风险**：
- 26.2 渲染管线抽象化（Blaze3D/GpuDevice/RenderTarget 无 bind）——DeepSeek 假设的"mixin + glBindFramebuffer 重定向"可能不适用
- `renderLevel` 签名复杂，依赖内部状态，跨上下文调用极易崩
- 版本更新可能打破 Mixin（26.2 渲染后端正在变动）

**备选方案（如果阶段 A 的 blit 方案可行）**：
- 不做完整渲染重定向，而是用"主窗口正常渲染 + blit 到小窗口"的简化方案
- 主窗口不黑屏，小窗口显示主画面 blit（类似当前镜像但用 GPU blit 替代 CPU 截图，性能更好）
- 这样能避开 2.2-2.3 的高风险部分，且仍然实现"小窗口显示 3D 世界"

---

## 5. 当前进度

- ✅ 子步 1.1：多窗口创建（`SecondWindowManager`）
- ⬜ 子步 1.2：上下文共享改造
- ⬜ 子步 2.1：主窗口黑屏 Mixin（已验证可行，待实现）
- ⬜ 子步 2.2 替代：blit mainRenderTarget 到小窗口
- ⬜ 子步 3.3-3.4：F3 文字提取
- ⬜ 后续...
