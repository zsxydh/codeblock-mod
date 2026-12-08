# CodeBlockMod 渐进式渲染架构文档

## 1. 概述

CodeBlockMod 26.2 引入了基于 GLFW 的第二原生窗口系统，旨在验证共享 OpenGL 上下文的可行性并为高级图形效果（如唇色/纹理叠加）奠定基础。本文档详细阐述了第二窗口渲染器的设计、实现与集成策略，强调**先验证纯色渲染，再叠加纹理，最终实现唇色效果**的渐进式实现路径。

## 2. 技术背景与需求

### 2.1 架构挑战
- **原始实现**：所有游戏内渲染通过 Fabric `HudRenderCallback` 完成，方块编辑器由 `BlocklyScreen` 通过嵌入式 Chromium 浏览器渲染。
- **扩展需求**：某些高级特效（如唇色覆盖、动态纹理叠加）需要更灵活的 OpenGL 管线，无法通过二维 UI 轻松实现。
- **解决方案**：创建一个共享 OpenGL 上下文的独立 GLFW 窗口，与主窗口共享 textures 与 shader 状态。

### 2.2 设计目标
- **共享上下文**：通过 `Minecraft.getInstance().getWindow().handle()` 实现上下文级共享。
- **渐进验证**：从纯色清空、纹理绑定到最终唇色叠加，分步验证每个渲染阶段。
- **性能保证**：确保第二窗口渲染不会影响主游戏的 20 TPS。

## 3. SecondWindowRenderer 核心实现

### 3.1 架构解析

```java
public class SecondWindowRenderer implements HudRenderCallback {
    private long windowHandle = 0L;
    private final int width = 400;
    private final int height = 300;
    private boolean initialized = false;
    // … hudRender, initWindow, cleanup
}
```

#### 3.1.1 关键成员
| 成员 | 类型 | 用途 |
|------|------|-----|
| `windowHandle` | `long` | GLFW 窗口句柄 |
| `width/height` | `int` | 窗口尺寸（默认 400×300） |
| `initialized` | `boolean` | 是否已完成窗口创建 |

#### 3.1.2 生命周期管理
1. **首次渲染时初始化**：`hudRender` 在 `!initialized` 时调用 `initWindow`。
2. **上下文共享**：`initWindow` 通过 `Minecraft.getInstance().getWindow().handle()` 获取主窗口句柄作为共享参数。
3. **每帧渲染**：`hudRender` 激活 SecondWindow 上下文，清空屏幕，交换缓冲区，最后恢复主上下文。

### 3.2 窗口初始化流程

```java
private void initWindow() {
    long shareHandle = Minecraft.getInstance().getWindow().handle();
    if (shareHandle == 0L) return;  // 主窗口尚未就绪
    GLFW.glfwDefaultWindowHints();
    GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_TRUE);
    GLFW.glfwWindowHint(GLFW.GLFW_DECORATED, GLFW.GLFW_TRUE);
    windowHandle = GLFW.glfwCreateWindow(width, height, "CodeBlockMod Second Window", MemoryUtil.NULL, shareHandle);
    if (windowHandle == 0L) {
        System.err.println("[CodeBlockMod] 创建第二个 GLFW 窗口失败");
        return;
    }
    GLFW.glfwSetWindowPos(windowHandle, 100, 100);
    // 初始化 OpenGL 状态
    GLFW.glfwMakeContextCurrent(windowHandle);
    GL11.glEnable(GL11.GL_TEXTURE_2D);
    GL11.glEnable(GL11.GL_BLEND);
    GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
    GLFW.glfwMakeContextCurrent(shareHandle);
    initialized = true;
}
```

#### 3.2.1 主要注意点
- **共享上下文**：`glfwCreateWindow(..., shareHandle)` 保证了两个窗口的 OpenGL 资源互通。
- **OpenGL 初始化**：SecondWindow 需要启用纹理与混合状态，这是唇色/纹理叠加阶段的基础。
- **窗口定位**：初始位置 `(100, 100)`，可通过配置修改。

### 3.3 渲染循环细节

```java
@Override
public void hudRender(float tickDelta) {
    if (!initialized) {
        initWindow();
        return;
    }
    if (windowHandle == 0L || GLFW.glfwWindowShouldClose(windowHandle)) {
        return;
    }
    // 1. 激活 SecondWindow 上下文
    GLFW.glfwMakeContextCurrent(windowHandle);
    // 2. 清空缓冲区
    GL11.glClearColor(0.1f, 0.2f, 0.4f, 1.0f);  // 当前为深蓝色背景
    GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
    // 3. 绘制内容（渐进式实现分步扩展）
    drawContent();
    // 4. 交换缓冲区以显示
    GLFW.glfwSwapBuffers(windowHandle);
    // 5. 恢复主窗口上下文
    long mainHandle = Minecraft.getInstance().getWindow().handle();
    if (mainHandle != 0L) {
        GLFW.glfwMakeContextCurrent(mainHandle);
    }
}
```

#### 3.3.1 `drawContent` 方法的渐进式扩展

**阶段 1 - 纯色验证**（当前实现）

```java
private void drawContent() {
    // 清空屏幕为纯色，验证窗口是否存在及基本渲染管线
    GL11.glClearColor(0.9f, 0.2f, 0.3f, 1.0f);
    GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
}
```

**阶段 2 - 纹理绑定**（待实现）

```java
private void drawContent() {
    // 清空背景
    GL11.glClearColor(0.9f, 0.2f, 0.3f, 1.0f);
    GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
    
    // 绑定 Minecraft 方块贴图集（先验证是否能访问）
    // 这需要通过 JNI 或其他手段实现，与主窗口共享 texture 对象
    bindMinecraftTextureAt(0, 0);  // 占位符
    
    // 绘制一个四边形展示纹理
    drawTextureQuad(0, 0, width, height, 0, 0, 1, 1);
}
```

**阶段 3 - 唇色叠加**（最终目标）

```java
private void drawContent() {
    // 1. 绘制原始方块纹理（来自 Minecraft 的方块 atlas）
    bindMinecraftTextureAt(blockTexX, blockTexY);
    drawTextureQuad(0, 0, width, height, u, v, u+width, v+height);
    
    // 2. 根据配置的唇色值绘制覆盖层
    Color lipColor = getLipColor(); // 通过 Blockly 获取的 RGBA
    if (lipColor.a > 0) {
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glClearColor(lipColor.r, lipColor.g, lipColor.b, lipColor.a);
        GL11.glDrawPixels(width, height, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, lipsBuffer);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
    }
}
```

## 4. 与 BlocklyScreen 的集成

### 4.1 渲染管线协调

- **主渲染**：游戏内所有 UI（包括 `BlocklyScreen`）均通过 Fabric `HudRenderCallback` 完成。
- **第二窗口**：位于 HUD 层级，但由于拥有独立的 GLFW 窗口，因此不会被 Minecraft 界面遮挡。
- **通信**：`CodeBlockModClient` 持有 `SecondWindowRenderer` 实例引用，提供 `requestRenderUpdate()` 方法供 Blockly 编辑器触发重绘。

### 4.2 数据流

```
[BlocklyScreen (Java + JS)] --(事件)--> CodeBlockModClient.requestRenderUpdate()
                                      ↓
                                  SecondWindowRenderer.drawContent()
                                      ↓
                            [GLFW 窗口] --(OpenGL 绘制)--> 显示唇色/纹理
```

## 5. 渐进式实现策略

### 5.1 阶段目标

| 阶段 | 目标 | 验证方法 |
|------|------|------------|
| 1 | 验证窗口创建与共享上下文 | 启动游戏后查看是否出现独立窗口 |
| 2 | 验证纹理访问与 UV 映射 | 绘制 Minecraft 方块贴图，检查是否能正确显示 |
| 3 | 实现唇色叠加效果 | 绘制半透明 RGBA 覆盖层，显示配置颜色 |
| 4 | 集成 JS 控制（可选） | 通过 Blockly 积木直接控制 SecondWindow 的属性 |

### 5.2 实现步骤

1. **完成 `SecondWindowRenderer`**（已完成阶段 1）。
2. **扩展 `drawContent`**，实现纹理绑定与四边形绘制（阶段 2）。
3. **添加唇色数据结构与获取方法**（`Color getLipColor()`），在 Blockly 中提供 `setLipColor` 积木。
4. **集成 JS 层**（如适用），允许前端直接控制 SecondWindow 的属性（如颜色、纹理坐标、缩放等）。

## 6. 配置与扩展

### 6.1 窗口参数

```java
// 可通过 Fabric 服务器配置或 Blockly 积木修改
public class SecondWindowConfig {
    public int width = 400;
    public int height = 300;
    public int x = 100;
    public int y = 100;
    public boolean visible = true;
    public float clearR = 0.1f;
    public float clearG = 0.2f;
    public float clearB = 0.4f;
}
```

### 6.2 Blockly 积木扩展

新增积木（JavaScript 层示例）：

```javascript
// 设置唇色
Blockly.JavaScript['set_lip_color'] = function(block) {
    var r = Blockly.JavaScript.valueToCode(block, 'R', Blockly.JavaScript.ORDER_ATOMIC);
    var g = Blockly.JavaScript.valueToCode(block, 'G', Blockly.JavaScript.ORDER_ATOMIC);
    var b = Blockly.JavaScript.valueToCode(block, 'B', Blockly.JavaScript.ORDER_ATOMIC);
    var a = Blockly.JavaScript.valueToCode(block, 'A', Blockly.JavaScript.ORDER_ATOMIC);
    return `CodeBlockModClient.requestLipColor(parseFloat(${r}), parseFloat(${g}), parseFloat(${b}), parseFloat(${a}));\n`;
};

// 请求渲染更新（触发 SecondWindow 重绘）
Blockly.JavaScript['render_second_window'] = function(block) {
    return 'CodeBlockModClient.requestRenderUpdate();\n';
};
```

## 7. 性能与稳定性

### 7.1 渲染安全

- **上下文切换**：每次渲染前均使用 `glfwMakeContextCurrent` 切换上下文，渲染结束后恢复主上下文，以避免 Minecraft 渲染异常。
- **资源管理**：窗口句柄在初始化后保持有效，生命周期与 mod 同等。

### 7.2 渲染频率控制

- **触发机制**：仅在 `HudRenderCallback.hudRender` 中进行渲染，频率由 Minecraft 控制（约 20 TPS）。
- **幂等操作**：`drawContent` 应设计为可重复调用的纯函数，防止重复绘制浪费 CPU。

## 8. 未来扩展方向

1. **多窗口支持**：可通过 `SecondaryWindowManager` 扩展，管理多个独立的 GLFW 窗口。
2. **动态纹理加载**：通过网络加载动态贴图（如 GIF、视频帧）并在 SecondWindow 上显示。
3. **手势识别**：结合 Minecraft 输入系统（如鼠标移动、点击），实现 SecondWindow 的交互控制。
4. **性能监控**：添加渲染 FPS、内存使用率等指标，便于调试与优化。

## 9. 开发人员指南

### 9.1 运行测试

1. 确保已安装 Minecraft 1.21.11+ 及 Fabric Loader。
2. 编译项目：`gradlew build`。
3. 将生成的 `codeblock-mod-26.2.jar` 放置到 `.minecraft/mods/`。
4. 启动游戏，验证是否有独立的第二窗口出现。

### 9.2 调试方法

- **日志输出**：`SecondWindowRenderer` 在关键步骤（如窗口创建失败）输出错误日志。
- **控制台命令**：支持 `/cb_render_test` 命令，手动触发 SecondWindow 的绘制测试。
- **断点设置**：在 `initWindow` 与 `drawContent` 中设置断点，便于单步调试。

### 9.3 常见问题

| 问题 | 原因 | 解决方案 |
|------|------|----------|
| 窗口闪现后消失 | 初始化时 `shareHandle` 为 0L | 确保在 Minecraft 客户端完全加载后调用 `initWindow` |
| 渲染无任何内容 | `drawContent` 未实现 | 实现 `drawContent` 方法，至少绘制一个颜色块 |
| OpenGL 状态异常 | 上下文切换错位 | 检查每次 `hudRender` 中 `glfwMakeContextCurrent` 的调用顺序 |

## 10. 总结

SecondWindowRenderer 是 CodeBlockMod 26.2 模组中**验证共享 OpenGL 上下文可行性**的关键组件，也是实现**唇色/纹理叠加等高级渲染特效的基础**。通过**先验证纯色渲染，再叠加纹理，最终实现唇色覆盖**的渐进式实现策略，我们确保了每一步都能安全地验证，降低了系统整体风险。

当前主要任务是完成阶段 2（纹理绑定）与阶段 3（唇色叠加）的功能实现，以及与 Blockly 编辑器的深度集成。这将为用户提供一个功能强大、可扩展的游戏内渲染环境，满足复杂方块特效的需求。

---

*作者：WorkBuddy 助手*
*版本：1.0*
*更新日期：2026-09-12*