# CodeBlock Mod 26.2 Documentation

> [中文 README](README.md) | English default

## Overview

CodeBlock Mod 是一个基于 Fabric 的 Minecraft 模组，允许玩家通过 Blockly 编辑器在游戏内编写 Java 代码，实时编译并加载为自定义方块行为。模组提供红石 API（cin/cout），支持热重载、自定义 ClassLoader、以及浏览器内的 Blockly 编辑器集成。

## 架构说明

- **代码方块方块 (CodeBlock)**：世界中放置的方块，内部持有一段 Java 代码（存储为 NBT）。
- **代码方块实体 (CodeBlockEntity)**：负责方块的 ticking、代码编译、加载与执行。
- **客户端 (CodeBlockModClient)**：Minecraft 客户端入口，负责注册按键、启动本地 HTTP 服务（用于 Blockly 编辑器）、以及渲染相关回调。
- **BlocklyScreen**：客户端 GUI，嵌入 Chromium 浏览器展示 Blockly 编辑器界面。
- **SecondWindowRenderer**：通过 GLFW 创建的第二原生窗口，共享主窗口 OpenGL 上下文，用于渲染额外的图形内容（如唇色、纹理等）。
- **渲染管线**：
  - 主窗口：Minecraft 原始渲染循环（serverTick）中，通过 `HudRenderCallback` 在 HUD 层级绘制 BlocklyScreen 等内容。
  - 次要窗口：独立 GLFW 窗口，每帧清除并自行绘制，通过共享上下文可以直接访问 Minecraft 加载的纹理资源。

## 渲染扩展（渐进式实现）

为了确保稳定性，建议采用渐进式方式实现高级渲染功能：

### 第一阶段：纯色验证
- 目标：确认第二原生窗口能够成功创建、上下文共享以及帧缓冲区正常工作。
- 实现：在 `SecondWindowRenderer` 中，仅填充窗口背景为纯色（例如亮红色），不依赖任何 Minecraft 资源。
- 验证方法：进入游戏后，应能看到一个独立窗口（位置可配置）持续显示纯红色，且不会影响主游戏渲染。

### 第二阶段：纹理渲染
- 目标：在第二窗口中渲染一个简单的 Minecraft 纹理（如方块纹理或 UI 图标），验证纹理访问与 UV 映射。
- 实现：利用共享的 OpenGL 上下文，绑定 Minecraft 已经加载的纹理（如方块 atlas），绘制一个四边形。
- 需要注意：纹理坐标的翻转（Minecraft 与 OpenGL 默认方向可能相反），需自行处理。

### 第三阶段：唇色与纹理叠加（Lip Color & Texture）
- 目标：实现类似“口红色彩”效果，即在方块表面叠加可配颜色的层，模拟涂色。
- 实现思路：
  1. 在方块的 `ACTIVE` 状态（红石信号）下，使用自定义颜色（RGBA）在第二窗口绘制半透明覆盖层。
  2. 颜色可通过 Blockly 积木 `setLipColor(r,g,b,a)` 或通过 NBT 数据存储。
  3. 纹理部分保持原始方块纹理不变，仅在特定区域（如方块正面）进行叠加。

### 第四阶段：浏览器内 JS 模拟（可选扩展）
- 目标：在 Blockly 编辑器内部执行 JavaScript 逻辑，实现更复杂的交互或特效。
- 实现思路：
  - 利用 Blockly 编辑器的自定义积木（如 `js_execute`），将用户编写的 JS 代码注入到嵌入的 Chromium 浏览器中。
  - 需要在 `editor.html` 中预留一个全局回调函数，由 Java 端通过 WebSocket 或 HTTP 长轮询触发。
  - 出于性能考虑，此阶段建议仅在调试或特殊场景下使用。

## 红石 API（cin/cout）说明

- **cin / readInput**：纯读取相邻方块的红石信号，不修改信号网络，避免自激。
- **cout / setOutput**：向指定方向设置输出强度（0-15），并在主线程更新相邻方块的信号。
- 重要实现细节：`getSignal`/`getDirectSignal` 必须返回 `be.getOutput(direction.getOpposite())`，因为传入的 `direction` 是“请求方指向本方块”。直接返回 `out[direction]` 会导致方块不导电。

## Blockly 编辑器集成

- 编辑器文件位于 `resources/editor.html`（实际为 `src/main/resources` 或 `web` 目录）。
- 通过本地 HTTP 服务（端口由 `CodeBlockModClient` 动态分配）提供编辑器界面。
- Blockly 自定义积木已包括：
  - 基本控制：循环（forever、while、do..while、for）、过程定义与调用、变量声明。
  - 红石交互：`cin`、`cout`、`setLipColor`、`playAudio` 等。
  - 数据结构：一维/二维数组操作（`arrayAdd`、`array2DSet` 等）。
  - 游戏交互：`whoUsed`、`nearestPlayer`、`executeCommand` 系列。
  - 记分板：`getScore`、`setScore`、`addScore`。
- 代码生成：Blockly 积木经 `JavaGenerator` 转换为 Java 源文件（`CB_<id>.java`），通过自定义 ClassLoader 加载。

## 热重载机制

- 方块实体监控其对应的 `.java` 文件修改时间（mtime）以及相邻方块的变化。
- 检测到变化时调用 `rerunProgram()`，在后台线程池中重新编译并加载新 class。
- 主线程仅负责将新行为应用于方块（`forceReload()`）以及清理之前的输出缓存。

## 性能注意事项

- 每帧最多允许 20 TPS（即 50ms/帧），因此“等待 1 刻”正是物理上最小可用延时（50ms）。
- 用户代码中的循环应显式包含 `sleepTicks` 或 `noteYield` 以让出 CPU 时间，否则会触发看门狗警告（但不会强制终止）。
- 后台 daemon 线程池 (`EXECUTOR`) 用于执行 `onTick`，世界操作需通过 `runOnMain()` 回到主线程。

## 工具链（焊死配置）

- **JDK**：25 (`E:/jdk-25/jdk-25.0.1+8`)，仅用于 26.2 版本；1.21.11 已废弃。
- **Gradle**：9.5.0 (`E:/gradle-9.5/gradle-9.5.0`），不使用 `gradlew`。
- **构建命令**：
  ```bash
  export JAVA_HOME=E:/jdk-25/jdk-25.0.1+8
  export PATH=$JAVA_HOME/bin:$PATH
  cd /d/CodeBlockMod-26.2
  E:/gradle-9.5/gradle-9.5.0/bin/gradle build
  ```
- **部署**：将生成的 `codeblock-mod-26.2.jar` 复制到 `D:/mc/.minecraft/mods/`（旧版备份为 `.bak-时间戳`）。
- **注意**：修改红石/方块行为后，**必须彻底退出 Minecraft 并重启**，否则属性仅注册一次。

## 命名与改名机制

- 代码方块的名称即其对应的 Java 文件名（`CB_<name>.java`）。
- 改名操作必须在游戏内进行（右 Shift + 右键），会同步更新：
  - Java 类名（`CB_<old>` → `CB_<new>`）并删除旧编译产物。
  - NBT 中存储的方块名。
  - 通过广播通知所有客户端更新显示。
- 约束：仅允许字母、数字、下划线、中文；禁止空格和重名。

## 成就系统示例：”你被骗了“

- 方块不可破坏（强度设为 -1.0f），用钻石镐挖掘约 30 秒后“消失”，视线离开则还原，并触发成就 `awardTrick`。
- 成就图标仅接受 `ItemStack`，因此需要注册一个占用物品（如 `codeblockmod:trick`）。

## 文档站（CodeBlock-mod.github.io）

- 已部署到 Cloudflare Pages，线上地址：`https://codeblock.cc.cd`。
- 文档源码位于 `CodeBlock-mod.github.io` 目录，部署命令：
  ```bash
  npx wrangler pages deploy . --project-name=codeblock-mod --branch=main
  ```
- 注意：Cloudflare 已开启 Pretty URLs，访问路径需省略 `.html` 后缀（如 `/docs` 对应 `docs.html`）。

## 版本控制与备份规则

- 备份仓库（Gitee/GitHub）仅用于存档，**严禁从备份仓库拉取旧版本代码到本地开发目录**，以免覆盖当前进度。
- 每次完成实质性开发后应执行 `git push` 推送到备份仓库。
- 分支策略：`master` 为主开发分支，功能分支完成后合并，禁止在 master 上长期开发。

## 常见问题排查

1. **窗口未显示或立即崩溃**
   - 确认 `GLFW.glfwCreateWindow` 使用了共享上下文（`Minecraft.getInstance().getWindow().handle()`）。
   - 检查是否在客户端线程（非服务器线程）中创建窗口。
   - 确保已在 `onInitializeClient()` 中注册 `HudRenderCallback`。

2. **红石不导电**
   - 检查 `getSignal`/`getDirectSignal` 是否使用了 `getOpposite()`。
   - 确认方块状态 `ACTIVE` 正确门控了导电性。

3. **Blockly 编辑器无法加载**
   - 检查本地 HTTP 服务是否已启动（端口输出至日志）。
   - 确认 `editor.html` 可通过 `http://127.0.0.1:<port>/editor.html` 访问。

4. **代码修改后未生效**
   - 确认文件修改时间已更新（某些编辑器可能需要保存两次）。
   - 检查后台日志是否有编译错误或类加载失败信息。

## 未来工作方向

- 实现更丰富的 Blockly 积木（如粒子效果、自定义模型渲染）。
- 探索利用第二原生窗口进行后期处理（如 bloom、景深）或 VR 显示。
- 优化热重载机制，减少卡顿时间。
- 支持多方块协同（通过事件总线或全局变量）。

--- 

*文档由 WorkBuddy 自动生成基于项目摘要，旨在提供逐步实施指南，确保从基础验证到高级功能的平稳过渡。*