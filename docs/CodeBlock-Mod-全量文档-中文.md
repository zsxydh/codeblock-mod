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

# CodeBlock Mod — 代码方块模组 全量文档（中文）

> Minecraft 26.2 / Fabric / Java 25 · 游戏内 Blockly 积木编程 + 多窗口分屏
> 版本：v0.1.1（内部迭代 V3.41c）· 开源仓库：Gitee `zsxydh/CodeBlock-mod` · 官网：codeblock.cc.cd

---

## 目录

1. [项目概述](#1-项目概述)
2. [核心功能](#2-核心功能)
3. [多窗口分屏体系](#3-多窗口分屏体系)
4. [显示源全清单](#4-显示源全清单)
5. [交互式框选](#5-交互式框选)
6. [任务栏分组](#6-任务栏分组)
7. [AWA 模式](#7-awa-模式)
8. [多语言系统](#8-多语言系统)
9. [图片与视频显示源](#9-图片与视频显示源)
10. [积木系统](#10-积木系统)
11. [API 参考](#11-api-参考)
12. [构建/部署/推送](#12-构建部署推送)
13. [工程结构](#13-工程结构)
14. [已知坑点](#14-已知坑点)
15. [开发规矩](#15-开发规矩)

---

## 1. 项目概述

CodeBlock Mod 是 Minecraft 26.2（Fabric, Java 25）的游戏内积木编程模组。玩家在游戏中放置"代码方块"，右键打开图形化编辑器（Blockly），用积木块编写逻辑，编译生成 Java 代码，由模组后台线程执行。核心特色：

- **游戏内编程**：无需离开游戏，右键方块即弹出 Blockly 编辑器（外部浏览器打开）
- **多窗口分屏**：任意多个独立 OS 窗口实时复刻游戏画面（3D 世界 / HUD / 任意界面 / 自定义图片视频）
- **交互式框选**：微信截图式拖框选区域，支持 8 点扭曲变形 + 自由套索镂空
- **任务栏分组**：小窗口可独立成应用图标（Windows AppUserModelID），同组自动堆叠
- **多语言**：编辑器 + 游戏内 6 语全量（中/英/俄/韩/阿/法）
- **AWA 模式**：主窗口黑屏只留输入，全部画面外置到小窗口的"全屏镜像"模式

---

## 2. 核心功能

### 2.1 代码方块

- 方块放置后右键 → 自动创建 `CB_<id>.java` 文件 + 打开浏览器编辑器
- 支持 Java 主路径（系统 JDK 或 ECJ 附加模组兜底）+ DSL 备选
- 后台守护线程执行，死循环/超长 sleep 不卡服务端主线程
- 看门狗：连续 10s 不让出 CPU 打 WARN（不自动终止）
- 邻居红石变化 200ms 去抖后自动重跑程序
- 彩蛋：挖掉方块时"你被骗了"成就 + "吗？" + AWA 彩蛋

### 2.2 红石模型

- 是否红石源靠方块状态 `ACTIVE` 门控（无程序=普通方块不导电）
- `getSignal`/`getDirectSignal` 必须返 `be.getOutput(direction.getOpposite())`
- `cout`：`setOutput(dirOf(ch),v)` + `updateNeighborsAt` + `updateNeighbourForOutputSignal`

### 2.3 命令编辑器

- 与代码方块编辑器共用同一套命令执行逻辑（`ctx.executeCommand`）
- 独立画布，各自保留内容，命令程序用 `.cmdprog.json` 后缀存储
- 全部命令积木映射（天气/效果/传送/封禁等 14 分类）

---

## 3. 多窗口分屏体系

### 3.1 窗口管理

- **原生 OS 窗口**：GLFW 创建，带标题栏/可拖动/可缩放/可关闭
- **跨线程安全**：脚本后台线程只设标志（pendingDestroy/pendingMove/pendingTaskbarGroup），主线程 tickAll 代做 GLFW 调用
- **独立 GL 上下文**：默认 `share=NULL`，避免 GL 对象 ID 命名空间污染
- **destroy 必须切本窗口 context 删自己的资源**（在主 context 删会误删 MC 纹理）
- **viewport 每帧同步**：`makeContextCurrent` 后必须 `glViewport(0,0,w,h)`

### 3.2 渲染管线

- 四边形用 `GL_TRIANGLE_STRIP`（非 FAN）
- 着色器声明 `#version 330 core`（MC 26.2 用 OpenGL 3.3 Core Profile）
- PBO 异步读回（screen/world 镜像）：双 PBO 交替 DMA，与 26.2 官方 `GlCommandEncoder.copyTextureToBuffer` 同构
- `GL_PIXEL_PACK_BUFFER` 常量在 GL21 类
- `glReadPixels` 行 0=画面底部（GL 原序），不翻转直接上传与 drawQuad UV(0,0)=窗口底部匹配正立

---

## 4. 显示源全清单

| 显示源 | 说明 | 机制 |
|--------|------|------|
| `screen` | 实时镜像主画面（3D+HUD+任意界面） | PBO 异步读回完整画面 |
| `world` | 仅纯 3D 世界（无 HUD/界面） | `GameRenderer.renderLevel RETURN` 时机发起 PBO 读 |
| `inventory` | 背包/容器界面层 | `ScreenLayerRenderer` 离屏渲染+PIP 五件套 |
| `pause` | 暂停菜单界面层 | 同 inventory |
| `custom` | 任意界面（类名匹配） | 类简单名 equalsIgnoreCase + Screen 后缀自动补全 |
| `hud` | HUD 特写（快捷栏/血条/饥饿/护甲/经验） | `FilteredHudExtractor` 白名单纯层渲染 |
| `snapshot` | 抓一帧后定格 | 同步截图 |
| `region` | 框选区域（UV 子矩形裁剪） | 复用 screen PBO + 绘制时 UV 裁剪 |
| `picture` | 自定义图片（res/pictures/） | ImageIO 解码+窗口尺寸跟随 |
| `video` | 自定义视频（res/videos/） | JCodec 0.2.5 纯 Java 解码 mp4/H.264 |

### 区域效果

- **旋转**：任意角度（顶点旋转实现，0/90/180/270 预设+手动角度输入）
- **镜像**：左右翻转 / 上下翻转（UV 轴翻转，零渲染开销）
- **扭曲**：8 控制点 Coons patch 网格变形（四角+四边中点，贝塞尔曲线平滑）
- **套索**：自由圈选（ear-clipping 三角化，圈内画面圈外=窗口背景色）

---

## 5. 交互式框选

### 流程

1. 编辑器顶栏「🔲 框选区域」→ LocalServer `/regionSelect/start` → MC 窗口置前
2. 微信式拖框 → 松手出 8 控制点 + 底部工具栏
3. 工具栏：确认/取消/旋转90°/左右镜像/上下镜像/扭曲(8点)/自由圈选
4. 确认后参数自动回填积木（区域积木 X/Y/W/H + 效果积木 rot/mirror + 扭曲积木 CSV + 套索积木 CSV）

### 技术

- `RegionSelectScreen` 继承 Screen，`isPauseScreen=false`（世界继续渲染）
- 26.2 事件签名：`mouseClicked(MouseButtonEvent,boolean)`/`mouseDragged(MouseButtonEvent,double,double)`/`keyPressed(KeyEvent)`
- 渲染：`extractRenderState(GuiGraphicsExtractor,int,int,float)`（录制制）
- `ForegroundHelper`：FFM 调 user32 `AttachThreadInput`+`SetForegroundWindow` 置前

---

## 6. 任务栏分组

- **AppUserModelID 分组**：同组名=同 AUMID=任务栏自动堆叠为一个图标
- `TaskbarGroupHelper`：FFM COM 调 `SHGetPropertyStoreForWindow`+`IPropertyStore::SetValue(PKEY_AppUserModel_ID)`
- AUMID 格式：`CodeBlockMod.<sanitized>.<hashCode>`（中文转 `_`+hashCode 防碰撞）
- **图标**：默认 mod LOGO（classloader 读 icon.png 缓存）；可填 png/jpg 文件（res/icons/ 相对路径或绝对路径）；找不到回退 LOGO
- **值级去重**：改组名或改图标都立即重新应用（循环设同值才跳过）

---

## 7. AWA 模式

- **启动参数**：`--codeblock-AWA`（加在"游戏/程序参数"非 JVM 参数）
- **效果**：主窗口黑屏只留输入，全部画面外置到小窗口
- **窗口配置**（代码内建虚拟脚本）：
  - `codeblock_awa_world`(源 world) / `codeblock_awa_hud`(源 hud) / `codeblock_awa_inv`(源 inventory) / `codeblock_awa_gui`(源 custom+通配 `*`) / `codeblock_awa_f3`(纯文字窗)
  - 2x2 网格布局，全部置顶/不可关闭/不抢焦点
- **彩蛋**：编辑器选「小窗口配置」→ `AwaPrank` 置前/全屏/解除黑屏/红字+皮肤图+闪烁→授予成就
- **守卫**：无 GL 上下文（Vulkan 后端）/资源未加载完/彩蛋期间 → 关闭所有窗口恢复主窗口

---

## 8. 远程传输方块（Remote Transfer Block）

零延迟零衰减无线红石中继方块。任意 RBT 收到红石信号 → 同刻广播到所有其他 RBT，信号强度不衰减（全 15），不受 15 格线缆限制。

| 特性 | 说明 |
|------|------|
| 零延迟 | 同一游戏刻内到达所有 RBT |
| 零衰减 | 输出始终 15 |
| 无线中继 | 任意距离直接传输，无"压线" |
| 不导电 | isRedstoneConductor=false，只中继 |
| 挖掘特效 | SoundType.METAL 金属音效+粒子 |
| 贴图 | CAN 总线工业风（米白+橄榄绿+天蓝） |
| 获取 | 创造模式 → 功能方块栏 |

**用法**：放两个 RBT → A 接红石 → B 立刻输出全 15 信号。

---

## 9. 多语言系统

### 编辑器（6 语）

- **框架**：`I18N` 模块，字典+三级回落（当前语→en→zh→键名）
- **切换**：顶栏下拉选择器，`?lang=xx` URL 参数 + localStorage 记忆 + 刷新页面生效
- **RTL**：阿拉伯语自动 `dir=rtl` + Tahoma 字体
- **覆盖范围**：标题/17 个工具箱分类名/右键菜单 14 项/28 处状态提示/保存编译输出/rename 区/新积木文案
- **积木文案**：`Blockly.Msg["I18N_*"]` 注入（defineBlocks 前写词条，JSON 用 `%{I18N_*}` 引用）

### 游戏内（6 语）

- **21 条聊天消息** + **3 界面标题** + **框选界面 4 提示 + 9 工具栏按钮** 走 `Component.translatable` / `I18n.get`
- **6 个 lang 文件**：zh_cn / en_us / ru_ru / ko_kr / ar_sa / fr_fr（各 46 键全量）
- MC translatable 无回落，缺键显示键名，故六语全填

---

## 10. 图片与视频显示源

### 图片（picture）

- 存档 `res/pictures/`（与 program/media/icons 同级，进世界自动建目录）
- ImageIO 解码 png/jpg → 缩放到 32x32 → 上传纹理 → 铺满
- 窗口尺寸自动跟随图片原始分辨率（限 1600x900）
- 找不到=窗口置空+打日志

### 视频（video）

- 存档 `res/videos/`，mp4/H.264
- **JCodec 0.2.5**（纯 Java 无原生依赖，BSD，嵌套 jar 2MB）
- `VideoPlayer`：daemon 线程 `FrameGrab.getNativeFrame()` 逐帧解码 → `ColorUtil.getTransform` 转 RGB → RGBA 翻行 → 单槽 `AtomicReference<Frame>` 最新帧
- 循环=EOF 后 `seekToFramePrecise(0)`；播完非循环=定格末帧
- 窗口尺寸自动跟随视频首帧分辨率
- 无音频（后续可接 playAudio）

---

## 11. 积木系统

### 积木分类（17 类）

| 分类 | 颜色 | 内容 |
|------|------|------|
| [I/O] 输入/输出 | 230 | cin/cout/读取输入 |
| [Exec] 执行/判断命令 | 45 | 命令/条件判断 |
| [Var] 变量 | 330 | 变量声明/赋值 |
| [Str] 字符串 | 160 | 文本操作 |
| [Logic] 逻辑/位运算 | 210 | 取反/与/或/移位 |
| [Loop] 循环/控制流 | 120 | for/while/do-while/无限循环 |
| [Math] 数学 | 230 | abs/sqrt/sin/cos/随机等 |
| [State] 状态/计时 | 290 | 状态读写/计时器/sleep |
| [Array1] 字符串数组 | 330 | 数组增删改查 |
| [Array2] 二维数组 | 330 | 表格操作 |
| [Player] 玩家 | 20 | 玩家信息/位置 |
| [Func] 自定义过程 | 350 | 过程定义/调用 |
| [Lib] 导入库 | 60 | 预设 12 个 JDK 类+自定义 |
| [Chat] 控制台/聊天 | 45 | 聊天框/可点击链接/音效/行动栏/标题 |
| [CMD] 命令积木 | 45 | 天气/效果/传送/封禁等 14 分类 |
| [Audio] 音频 | — | 播放音效/停止 |
| [Win] 小窗口配置 | 330 | 定义窗口/复刻画面/区域/效果/扭曲/套索/图片/视频/任务栏分组/黑屏 |

### Blockly 坑点

- `defineBlocksWithJsonArray` 是纯 JSON API，**init 函数被静默忽略**——JS 逻辑必须走 `Blockly.Extensions.register`
- `Blockly.Msg` 汉化必须是**字符串模板**（如 `DELETE_X_BLOCKS="删除 %1 个积木"`）——写成函数则内置右键菜单 `.replace` 崩
- 仅 message/tooltip 支持 `%{}` 消息引用，`field_dropdown` options 不支持
- 着色器必须声明 `#version 330 core`

---

## 12. API 参考

### 窗口管理（ctx.*）

| 方法 | 说明 |
|------|------|
| `defineWindow(id,w,h,x,y,closable,resizable,focusable)` | 定义窗口 |
| `closeWindow(id)` | 关闭窗口 |
| `hasWindow(id)` | 查询窗口存在 |
| `moveWindow(id,x,y)` | 移动窗口 |
| `clearWindow(id)` | 清屏 |
| `setWindowText(id,text)` | 设置文字 |
| `setWindowTextEx(id,text,fontSize,anchorX,anchorY,color,posX,posY)` | 完整文字设置 |
| `setBackgroundColor(id,r,g,b,a)` | 背景色 |
| `setWindowSource(id,source,interval)` | 设置显示源 |
| `setWindowRegion(id,x,y,w,h,interval)` | 框选区域 |
| `setWindowRegionEffect(id,rotation,mirror)` | 区域效果（步进） |
| `setWindowRegionEffectDeg(id,degrees,mirror)` | 区域效果（任意角度） |
| `setWindowRegionWarp(id,csv)` | 8 点扭曲（CSV 16 数） |
| `setWindowRegionLasso(id,csv)` | 套索（CSV 2n 数） |
| `setWindowPicture(id,name)` | 显示图片 |
| `setWindowVideo(id,name,loop)` | 播放视频 |
| `setWindowTaskbarGroup(id,group,iconPath)` | 任务栏分组 |
| `setSuppressMainRender(suppress)` | 主窗口黑屏 |
| `setSuppressWindow(id,suppress)` | 小窗口黑屏 |
| `setF3MainSuppressed(suppressed)` | 主窗口 F3 抑制 |
| `windowShowF3(id,on)` | 小窗口显示 F3 文字 |

### 红石/状态（ctx.*）

| 方法 | 说明 |
|------|------|
| `cin(channel)` | 读取输入 |
| `cout(channel,value)` | 写入输出 |
| `getStateInt(key)` / `setState(key,value)` | 跨 tick 状态 |
| `sleepTicks(n)` | 协作式等待（跳过 N 刻） |
| `getF3Text()` | F3 调试文本 |
| `sendMessage(text)` | 聊天框消息 |
| `sendClickable(text,url)` | 可点击链接 |
| `playSound(sound)` | 播放音效 |

---

## 13. 构建/部署/推送

### 构建脚本（推荐）

```powershell
.\build.ps1              # 构建+部署+推送（默认 180s 超时）
.\build.ps1 -NoPush      # 只构建+部署
.\build.ps1 -Timeout 300 # 自定义超时
```

- 超时自动杀进程（含子进程），不会卡死
- 自动备份旧 jar + 部署新 jar + git push

### 手动构建

```powershell
Set-Location 'D:\CodeBlockMod-26.2'
.\gradlew.bat build --no-daemon --console=plain -x test
```

- **必须 `--no-daemon`**：daemon 常驻会继承输出管道句柄致命令挂死（默认 3h）
- JDK25 `E:/jdk-25/jdk-25.0.1+8` + Gradle 9.5 `E:/gradle-9.5/gradle-9.5.0`

### GitHub Actions CI/CD

push 到 main/master 自动触发（Windows runner）：build → release（tag v0.1.1 + GitHub Release）→ notify（webhook）

Release 发布后 gh-proxy 拉回：

```powershell
Invoke-WebRequest -Uri 'https://gh-proxy.com/https://github.com/Zhangky123789/codeblock-mod/releases/download/v0.1.1/codeblock-mod-0.1.1.jar' -OutFile 'mods\codeblock-mod-26.2-ci.jar'
```

### 部署

```powershell
Copy-Item 'D:\CodeBlockMod-26.2\build\libs\codeblock-mod-0.1.1.jar' 'D:\mc\.minecraft\mods\codeblock-mod-26.2.jar' -Force
```

- 旧版备份：`codeblock-mod-26.2.jar.bak-<时间戳>`

### 推送

- `git push gitee master`（须用户明说"推代码备份"才推）
- 远端：Gitee `zsxydh/CodeBlock-mod`（开源仓库）
- 官网：GitHub `Zhangky123789/codeblock.github.io` → CF Pages `codeblock.cc.cd`

### 依赖

- fabric-loader / fabric-api / mcef-modern（游戏内编辑器）
- mp3spi + jlayer + tritonus-share（音频解码）
- lwjgl-vulkan（Vulkan 后端）
- jcodec 0.2.5（视频解码，嵌套 jar 2MB）

---

## 14. 工程结构

```
D:\CodeBlockMod-26.2\
├── build.gradle              # 依赖配置（jcodec/mp3spi/lwjgl-vulkan 等）
├── settings.gradle
├── gradle.properties         # mod_version=0.1.1, minecraft=26.2
├── RULES.md                  # 项目规则
├── docs/
│   └── MultiWindowRedirectPlan.md  # 多窗口重定向方案
├── src/main/java/codeblockmod/
│   ├── CodeBlockMod.java      # 主入口
│   ├── block/                # 方块/实体/上下文
│   │   ├── CodeBlock.java
│   │   ├── CodeBlockEntity.java
│   │   ├── EntityContext.java  # ctx API 实现
│   │   └── CodeBlockProgram.java
│   ├── api/
│   │   └── CodeContext.java   # ctx 接口定义
│   ├── client/
│   │   ├── CodeBlockModClient.java  # 客户端入口+API 转发
│   │   ├── SecondWindowManager.java  # 多窗口核心（~2500 行）
│   │   ├── BlocklyScreen.java       # 游戏内编辑器 Screen
│   │   ├── ScreenLayerRenderer.java  # 界面层离屏渲染
│   │   ├── HudLayerRenderer.java    # HUD 特写
│   │   ├── FilteredHudExtractor.java # HUD 元素白名单
│   │   ├── F3TextCapture.java       # F3 文字提取
│   │   ├── RenderRedirect.java       # 渲染重定向+黑屏
│   │   ├── LocalServer.java         # 内嵌 HTTP 服务
│   │   ├── VideoPlayer.java          # JCodec 视频解码
│   │   ├── RegionSelectScreen.java   # 交互式框选界面
│   │   ├── RegionSelectSession.java  # 框选会话状态
│   │   ├── ForegroundHelper.java     # Windows 窗口置前
│   │   ├── TaskbarGroupHelper.java   # 任务栏分组+图标
│   │   ├── ScreenInfoDetector.java   # 界面类检测
│   │   ├── AwaMode.java / AwaPrank.java / AwaWindowManager.java  # AWA 体系
│   │   └── mixin/                   # Mixin 配置
│   └── util/
│       └── CodeBlockPaths.java      # 目录约定（program/media/icons/pictures/videos）
├── src/main/resources/
│   ├── fabric.mod.json
│   ├── assets/codeblockmod/
│   │   ├── icon.png               # mod LOGO
│   │   ├── lang/                  # 6 语翻译文件
│   │   └── textures/              # 物品/成就贴图
│   └── web/
│       ├── editor.html            # Blockly 编辑器（~4000 行）
│       └── blockly/blockly.min.js # Blockly 库
└── build/libs/codeblock-mod-0.1.1.jar  # 构建产物
```

---

## 15. 已知坑点

### 14.1 GL/窗口

- 小窗口置顶：GLFW 3.5 `GLFW_FLOATING` 是 hint-only，不能用 `glfwSetWindowAttrib`，必须 `glfwWindowHint` 创建前设置
- `WS_EX_NOACTIVATE`：FFM 调 user32 `SetWindowLongPtrW(GWL_EXSTYLE=-20)`
- Vulkan 后端无 GL 上下文 → 小窗口无法创建，需切回 OpenGL
- 资源加载完成前禁止抓帧/建窗（标题界面全景图纹理未就绪 → `Texture view does not exist`）
- GLFW 回调必须 free（native thunk 内存泄漏）

### 14.2 Blockly

- `defineBlocksWithJsonArray` 忽略 init 函数 → 必须走 `Extensions.register`
- `Blockly.Msg` 汉化必须是字符串（函数会崩右键菜单）
- 仅 message/tooltip 支持 `%{}`，dropdown options 不支持
- `field_colour` 不存在 → 用 `field_image` + 原生取色器

### 14.3 渲染

- `GuiGraphicsExtractor.blit` 语义：`(id, x0,y0,x1,y1, u0,u1,v0,v1)`——int 是绝对右下角像素
- `Window.getWidth()/getHeight()` 是 framebuffer 像素，`getScreenWidth()/getScreenHeight()` 才是 GLFW 坐标
- AWT 纹理行序第 0 行=顶部，GL 纹理原点 UV(0,0)=左下 → 直接上传会上下颠倒，需翻行
- MC 26.2 `setScreen` 已改名 `setScreenAndShow(Screen)`
- `Window.handle()` 取 GLFW 句柄（无 getHandle）

### 14.4 视频（JCodec）

- mavenCentral 无 `jcodec-decoder` 分包，主包 `org.jcodec:jcodec:0.2.5` 即含解码
- 0.2.5 色彩转换=`ColorUtil.getTransform(from,to)`（非 ColorTransformer）
- `FrameGrab` 实例方法只抛 IOException（JCodecException 只在静态方法）

### 14.5 构建

- **必须 `--no-daemon`**：daemon 继承输出管道句柄致命令挂死（实锄挂 37 分钟）
- PowerShell 禁止写文件内容（GBK 乱码），只用 Edit/Write 工具
- commit 消息不要用嵌套引号（PS 转义被 git 当 pathspec）

---

## 16. 开发规矩

1. **写文件只用 Edit/Write 工具**，PowerShell 只跑命令（构建/git/部署/只读查询）
2. **构建用 `--no-daemon`** 前台直跑
3. **git push 须用户明说**才推，没说只 commit
4. **拉活前先 `git status`+`git log`** 查别人改动，绝不盲目 `add -A`
5. **构建后只看 jar 时间戳**验证，不做 javap 字节码校验
6. **multiedit 后必须 grep 复查**落盘（原子性不可信）
7. **大块代码写完通读一遍**再落盘（防半成品入库）
8. **排查 UI 问题直接让用户开 F12** 看控制台报错最快
9. **多目标 multiedit 严禁混装**不同文件内容到同一 filePath
10. **MC 端 translatable 无回落**，缺键显示键名，故六语全填
