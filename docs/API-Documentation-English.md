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

# CodeBlock Mod API Documentation

> Minecraft 26.2 / Fabric / Java 25 · In-game Blockly visual programming + Multi-Window
> API reference for AI assistants and developers

---

## 1. Built-in Java Methods (ctx.* API)

代码方块的积木编译后生成的 Java 代码，通过 `ctx` 对象调用以下方法。

### 1.1 红石 I/O

| 方法签名 | 说明 |
|----------|------|
| `int readInput(int channel)` | 读取某面接收到的红石强度 (0-15)。channel: 0=下 1=上 2=北 3=南 4=西 5=东 |
| `void writeOutput(int channel, int value)` | 写入红石输出。value 钳制到 0-15 |
| `void writeOutput(int channel, int value, boolean updateNeighbors)` | 同上，updateNeighbors=true 时通知邻居重算 |

### 1.2 窗口管理

| 方法签名 | 说明 |
|----------|------|
| `String defineWindow(String id, int w, int h, int x, int y, boolean closable, boolean resizable, boolean focusable)` | 定义窗口。已存在则返回 id（不重建），不存在则登记创建 |
| `void closeWindow(String id)` | 关闭并销毁窗口 |
| `boolean hasWindow(String id)` | 查询窗口是否存在 |
| `void moveWindow(String id, int x, int y)` | 移动窗口到屏幕坐标 (x,y) |
| `void clearWindow(String id)` | 清屏（清文字+画面，恢复背景色），不关闭窗口 |
| `void resizeWindow(String id, int w, int h)` | 改变窗口尺寸 |

### 1.3 窗口文字

| 方法签名 | 说明 |
|----------|------|
| `void setWindowText(String id, String text)` | 设置窗口文字（支持 § 颜色码） |
| `void setWindowTextEx(String id, String text, int fontSize, int anchorX, int anchorY, int baseColor, int posX, int posY)` | 完整文字设置：字号/九宫格位置/基础色/数字坐标。anchorX/Y: 0=左/上 1=中 2=右/下。posX/Y: -1=跟随九宫格 |
| `void setWindowTextPos(String id, int posX, int posY)` | 只改文字位置（px/py 像素，-1=跟随九宫格） |
| `void setWindowTitle(String id, String title)` | 修改窗口标题（去 § 码） |

### 1.4 窗口外观

| 方法签名 | 说明 |
|----------|------|
| `void setBackgroundColor(String id, float r, float g, float b, float a)` | 设置窗口背景色 (0.0~1.0) |
| `void setWindowTaskbarGroup(String id, String group, String iconPath)` | 任务栏分组：同组名=同任务栏图标。iconPath 空=mod LOGO，相对路径=res/icons/，绝对路径直用 |
| `void setSuppressMainRender(boolean suppress)` | 主窗口黑屏开关 |
| `void setSuppressWindow(String id, boolean suppress)` | 小窗口黑屏开关 |
| `void setF3MainSuppressed(boolean suppressed)` | 主窗口 F3 抑制（小窗口镜像 F3 时隐藏主窗口 F3） |

### 1.5 显示源

| 方法签名 | 说明 |
|----------|------|
| `void setWindowSource(String id, String source, int interval)` | 设置显示源。source: screen/world/inventory/pause/custom/hud/snapshot/region/picture/video。interval=每 N 帧抓一次 |
| `void setWindowSource(String id, String source)` | 旧版兼容，默认 10 帧间隔 |
| `void setWindowRegion(String id, int x, int y, int w, int h, int interval)` | 框选区域显示源（屏幕像素坐标，左上原点） |
| `void setWindowRegionEffect(String id, int rotation, int mirror)` | 区域效果：rotation 0-3=0°/90°/180°/270°顺时针；mirror 0=无 1=左右 2=上下 |
| `void setWindowRegionEffectDeg(String id, float degrees, int mirror)` | 区域效果（任意角度，顶点旋转实现） |
| `void setWindowRegionWarp(String id, String csv)` | 8 点扭曲（CSV 16 数，顺时针 LT T RT R RB B LB L，屏幕像素）。旧 4 点 CSV 兼容 |
| `void setWindowRegionLasso(String id, String csv)` | 套索（CSV 2n 数，x,y 交替，≥3 点）。圈内画面、圈外=背景色 |
| `void setWindowPicture(String id, String name)` | 显示图片（res/pictures/ 相对路径或绝对路径），窗口尺寸跟随图片 |
| `void setWindowVideo(String id, String name, boolean loop)` | 播放视频（res/videos/ mp4/H.264），窗口尺寸跟随视频，loop=true 循环 |

### 1.6 黑屏 / F3

| 方法签名 | 说明 |
|----------|------|
| `void setSuppressMainRender(boolean suppress)` | 主窗口黑屏 |
| `void setSuppressWindow(String id, boolean suppress)` | 小窗口黑屏 |
| `String getF3Text()` | 获取 F3 调试文本（左列+右列合并，\n 分隔） |
| `void setF3MainSuppressed(boolean suppressed)` | 主窗口 F3 抑制 |
| `void windowShowF3(String id, boolean on)` | 小窗口显示 F3 文字（开启时主窗口 F3 自动隐藏） |

### 1.7 状态 / 计时

| 方法签名 | 说明 |
|----------|------|
| `int getStateInt(String key)` | 读取跨 tick 持久状态 |
| `void setState(String key, int value)` | 写入跨 tick 持久状态 |
| `void sleepTicks(long n)` | 协作式等待（跳过 N 刻，1 刻≈50ms，非 Thread.sleep） |
| `long getGameTick()` | 当前游戏刻 |
| `long getRunSeconds()` | 已运行秒数 |

### 1.8 聊天 / 消息

| 方法签名 | 说明 |
|----------|------|
| `void sendMessage(String text)` | 聊天框发文字（方圆 64 格，支持 § 颜色码） |
| `void sendClickable(String text, String url)` | 聊天框发可点击文字（3 秒冷却） |
| `void sendActionBar(String text)` | 行动栏显示（约 3 秒） |
| `void sendTitle(String text)` | 标题栏显示 |
| `void playSound(String sound)` | 播放音效（方圆 16 格） |
| `void stopAudio(String file)` | 停止播放音频 |

### 1.9 命令

| 方法签名 | 说明 |
|----------|------|
| `void executeCommand(String command)` | 执行原版命令（以方块执行者身份） |

### 1.10 玩家

| 方法签名 | 说明 |
|----------|------|
| `String whoUsed()` | 最近使用此方块的玩家名 |
| `BlockPos getPlayerPos()` | 使用方块的玩家位置 |
| `boolean isPlayerOnline(String name)` | 玩家是否在线 |

### 1.11 变量 / 过程

| 方法签名 | 说明 |
|----------|------|
| `int getVar(String name)` | 读取变量 |
| `void setVar(String name, int value)` | 写入变量 |
| `void callProcedure(String name, int arg)` | 调用自定义过程 |

### 1.12 数组

| 方法签名 | 说明 |
|----------|------|
| `void arrayAdd(String name, String value)` | 字符串数组添加 |
| `String arrayGet(String name, int index)` | 字符串数组读取 |
| `void array2dInit(String name, int rows, int cols)` | 二维数组初始化 |
| `void array2dSet(String name, int row, int col, String value)` | 二维数组写入 |
| `String array2dGet(String name, int row, int col)` | 二维数组读取 |

### 1.13 数学 / 逻辑

| 方法签名 | 说明 |
|----------|------|
| `int abs(int v)` / `double abs(double v)` | 绝对值 |
| `double sqrt(double v)` | 平方根 |
| `double sin(double v)` / `double cos(double v)` / `double tan(double v)` | 三角函数（弧度） |
| `double floor(double v)` / `double ceil(double v)` / `double round(double v)` | 取整 |
| `double log(double v)` / `double exp(double v)` | 对数/指数 |
| `double pow(double base, double exp)` | 幂 |
| `double toRadians(double deg)` / `double toDegrees(double rad)` | 角度转换 |
| `int min(int a, int b)` / `int max(int a, int b)` | 最小/最大 |
| `double random()` | 随机 [0,1) |
| `int negate(int v)` | 取反 |
| `int bitAnd(int a, int b)` / `int bitOr(int a, int b)` / `int bitXor(int a, int b)` | 位运算 |
| `int bitShiftLeft(int v, int n)` / `int bitShiftRight(int v, int n)` | 移位 |

### 1.14 导入

| 方法签名 | 说明 |
|----------|------|
| `void importPreset(String pkg)` | 导入预设库（java.util.* / java.io.* / java.nio.* 等 12 个） |
| `void importCustom(String pkg)` | 导入自定义包（须在 MC classpath 上） |

---

## 2. Blockly Operations

### 2.1 图形化 Java 方法类

积木编译后生成的 Java 代码，通过 `ctx` 对象调用上述全部 Java 方法。以下分类列出所有积木块及其作用：

#### [I/O] 输入/输出
| 积木 | 作用 |
|------|------|
| 读取输入 %1 (channel) | `ctx.readInput(channel)` → 红石强度 |
| 写入输出 %1 = %2 | `ctx.writeOutput(channel, value)` |
| 写入输出 %1 = %2 并更新邻居 | `ctx.writeOutput(channel, value, true)` |

#### [Exec] 执行/判断命令
| 积木 | 作用 |
|------|------|
| 如果 %1 那么 %2 否则 %3 | if-else |
| 执行命令 %1 | `ctx.executeCommand(cmd)` |
| 玩家 %1 使用方块 | 检测玩家使用方块 |

#### [Var] 变量
| 积木 | 作用 |
|------|------|
| 变量 %1 = %2 | 声明并赋值 |
| 变量 %1 | 读取变量 |
| 变量 %1 = %2 | 赋值 |

#### [Str] 字符串
| 积木 | 作用 |
|------|------|
| 文本 %1 + %2 | 字符串拼接 |
| 文本长度 %1 | 字符串长度 |
| 文本包含 %1 %2 | contains |

#### [Logic] 逻辑/位运算
| 积木 | 作用 |
|------|------|
| 取反 %1 | `ctx.negate(v)` 或 `!v` |
| %1 与 %2 | 位与 |
| %1 或 %2 | 位或 |
| %1 异或 %2 | 位异或 |
| %1 左移 %2 | 左移 |
| %1 右移 %2 | 右移 |
| %1 == %2 / != / < / > / <= / >= | 比较 |
| %1 && %2 / %1 \|\| %2 / ! %1 | 逻辑运算 |

#### [Loop] 循环/控制流
| 积木 | 作用 |
|------|------|
| 重复 %1 次 %2 | for 循环 |
| 当 %1 %2 | while 循环 |
| 重复执行 %1 后检查 %2 | do-while |
| 无限循环 %1 | while(true) — 体内须有「等待」积木 |

#### [Math] 数学
| 积木 | 作用 |
|------|------|
| 绝对值/平方根/三角函数/取整/对数/幂/角度转换/最小最大/随机 | 对应 `ctx.*` 方法 |
| %1 + %2 - %3 * %4 / %5 % %6 | 算术运算 |

#### [State] 状态/计时
| 积木 | 作用 |
|------|------|
| 状态 %1 | `ctx.getStateInt(key)` |
| 状态 %1 = %2 | `ctx.setState(key, value)` |
| 等待 %1 刻 | `ctx.sleepTicks(n)` — 协作式等待 |
| 当前游戏刻 | `ctx.getGameTick()` |
| 已运行秒数 | `ctx.getRunSeconds()` |
| 每 %1 刻执行 | 定时执行 |

#### [Array1] 字符串数组
| 积木 | 作用 |
|------|------|
| 数组添加 %1 %2 | `ctx.arrayAdd(name, value)` |
| 数组获取 %1 %2 | `ctx.arrayGet(name, index)` |
| 数组长度 %1 | 数组大小 |
| 数组删除 %1 %2 | 删除元素 |

#### [Array2] 二维数组
| 积木 | 作用 |
|------|------|
| 二维数组初始化 %1 行 %2 列 | `ctx.array2dInit(name, rows, cols)` |
| 二维数组写入 %1 %2 %3 %4 | `ctx.array2dSet(name, row, col, value)` |
| 二维数组读取 %1 %2 %3 | `ctx.array2dGet(name, row, col)` |

#### [Player] 玩家
| 积木 | 作用 |
|------|------|
| 谁使用了方块 | `ctx.whoUsed()` |
| 玩家位置 | `ctx.getPlayerPos()` |
| 玩家 %1 在线 | `ctx.isPlayerOnline(name)` |

#### [Func] 自定义过程
| 积木 | 作用 |
|------|------|
| 过程 %1 (%2) %3 | 定义过程（参数+体） |
| 调用过程 %1 (%2) | 调用过程 |

#### [Lib] 导入库
| 积木 | 作用 |
|------|------|
| 导入 %1 | 预设库下拉（java.util.* 等 12 个） |
| 导入自定义 %1 | 自定义包名输入 |

#### [Chat] 控制台/聊天
| 积木 | 作用 |
|------|------|
| 聊天框显示 %1 | `ctx.sendMessage(text)` |
| 可点击链接 %1 → %2 | `ctx.sendClickable(text, url)` |
| 行动栏显示 %1 | `ctx.sendActionBar(text)` |
| 标题栏显示 %1 | `ctx.sendTitle(text)` |
| 播放音效 %1 | `ctx.playSound(sound)` |
| 停止播放 %1 | `ctx.stopAudio(file)` |

### 2.2 命令编辑器模式

独立画布，与代码方块编辑器互不覆盖。命令程序以 `.cmdprog.json` 存储。全部积木走 `ctx.executeCommand` 路径。

| 分类 | 积木示例 |
|------|----------|
| 天气 | 设置天气 clear/rain/thunder |
| 效果 | 给予效果 speed/jump_boost 等 |
| 传送 | tp @p x y z |
| 封禁 | ban/kick/op |
| 物品 | give @p minecraft:diamond 64 |
| 经验 | xp add @p 10 levels |
| 计分板 | scoreboard objectives add |
| 粒子 | particle minecraft:flame x y z |
| 音效 | playsound entity.player.levelup |
| 时间 | time set day/night |
| 难度 | difficulty peaceful/normal |
|  gamerule | gamerule doDaylightCycle false |

### 2.3 多窗口编排

通过 `.timeline.json` 运行时格式驱动，按音频时钟执行时间轴动作。积木块作为编辑态，编译生成 JSON。

| 积木 | 作用 |
|------|------|
| 播放编排 %1 | 加载并播放时间轴 JSON |
| 停止编排 | 停止当前编排 |
| 保存编排 %1 | 保存当前积木为 timeline JSON |
| 窗口显示 %1 | 显示窗口（不销毁） |
| 窗口隐藏 %1 | 隐藏窗口（保留内容） |
| 窗口透明度 %1 = %2 | 整体透明度 0~1 |
| 窗口位置补间 %1 → %2 (ease) | 位置动画（ease: 0=linear 1=outCubic 2=inCubic 3=outQuad） |
| 窗口尺寸补间 %1 → %2 (center) | 尺寸动画 |
| 入场动画 %1 (ms) | 尺寸缩放+淡入 |
| 退场动画 %1 (ms) | 淡出+缩小 |
| 序列帧播放 %1 (dir) | 播放 res/sequences/ 下图片序列 |
| 序列帧停止 %1 | 停止序列帧 |
| 装饰层设置 %1 (canvas) | AWT 画布：自定义字体/混排/图形 |
| 装饰层清除 %1 | 清除装饰层 |
| 内容交叉淡化 %1 %2 (ms) | 内容切换淡入淡出 |
| 内容旋转 %1 (deg/s) | 内容旋转速度 |

### 2.4 游戏内界面

| 界面 | 语言支持 | 说明 |
|------|----------|------|
| 框选区域 (RegionSelectScreen) | 6 语 | 标题+4 提示+9 工具栏按钮全部 translatable |
| 改名界面 (RenameScreen) | 6 语 | 标题+输入框提示+5 按钮 translatable |
| 编辑器 (BlocklyScreen) | 6 语 | 标题 translatable |
| 聊天消息 | 6 语 | 21 条消息 translatable |
| 方块信息 | 6 语 | 右键方块状态消息 translatable |
| 成就提示 | 6 语 | 彩蛋消息 translatable |

### 2.5 小窗口配置（[Win] 分类积木）

| 积木 | 作用 |
|------|------|
| 定义窗口 编号 %1 宽 %2 高 %3 X %4 Y %5 | `ctx.defineWindow(id,w,h,x,y,closable,resizable,focusable)` |
| 关闭窗口 编号 %1 | `ctx.closeWindow(id)` |
| 窗口 编号 %1 存在? | `ctx.hasWindow(id)` → Boolean |
| 移动窗口 编号 %1 到 X %2 Y %3 | `ctx.moveWindow(id,x,y)` |
| 复刻主画面 编号 %1 %2 每 %3 帧 | `ctx.setWindowSource(id, source, interval)` — source: 实时跟随/仅3D世界/仅背包/仅暂停/HUD特写/快照/关 |
| 复刻屏幕区域 编号 %1 X %2 Y %3 宽 %4 高 %5 每 %6 帧 | `ctx.setWindowRegion(id,x,y,w,h,interval)` |
| 区域效果 编号 %1 旋转 %2 角度 %3 镜像 %4 | `ctx.setWindowRegionEffectDeg(id,degrees,mirror)` |
| 区域扭曲 编号 %1 四角坐标 %2 | `ctx.setWindowRegionWarp(id,csv)` — 8 点 CSV |
| 区域套索 编号 %1 顶点坐标 %2 | `ctx.setWindowRegionLasso(id,csv)` — 自由圈选 |
| 显示图片 编号 %1 文件 %2 | `ctx.setWindowPicture(id,name)` |
| 播放视频 编号 %1 文件 %2 循环 %3 | `ctx.setWindowVideo(id,name,loop)` |
| 任务栏分组 编号 %1 组名 %2 图标 %3 | `ctx.setWindowTaskbarGroup(id,group,iconPath)` |
| 黑屏 %1 %2 %3 | 主窗口/小窗口黑屏开关 |
| 窗口显示文字 编号 %1 文字 %2 | `ctx.setWindowText(id,text)` |
| 窗口显示文字（完整） | 字号+九宫格+颜色+坐标 |
| 窗口背景色 编号 %1 R %2 G %3 B %4 A %5 | `ctx.setBackgroundColor(id,r,g,b,a)` |
| 窗口标题 编号 %1 %2 | `ctx.setWindowTitle(id,title)` |
| 清屏 编号 %1 | `ctx.clearWindow(id)` |
| 窗口显示 F3 编号 %1 %2 | `ctx.windowShowF3(id,on)` |
| 获取 F3 文字 | `ctx.getF3Text()` → String |
| 检测全部界面 | 编辑器按钮：列出所有 Screen 子类（类名+模组） |

---

## 3. Multi-Window Orchestration

> 编排是 CodeBlock Mod 的核心特色：用积木块编排多窗口动画，编译为时间轴 JSON，按音频时钟驱动执行——帧级动画、序列帧、文字装饰层、交叉淡化、内容旋转全部支持。

### 3.1 工作原理

```
积木编辑器（Blockly）                    运行时（TimelinePlayer）
┌─────────────────┐                    ┌─────────────────────────┐
│ cb_orch_root    │──编译──→  .timeline.json  ──加载──→  TimelinePlayer
│ cb_orch_window  │   (buildTimeline)              │
│ cb_orch_at      │                                │ 按音频时钟逐帧执行
│ cb_orch_show    │                                │ 驱动 SecondWindowManager
│ cb_orch_move    │                                │ 窗口创建/显隐/移动/
│ cb_orch_seq     │                                │ 缩放/换内容/动画
│ ...             │                                └─────────────────────────┘
└─────────────────┘
```

**双层结构**：积木是编辑态（人类可读可改），编译生成的 `.timeline.json` 是运行时格式（人类可直接编辑，改完再保存会被积木覆盖）。

### 3.2 时间轴 JSON 格式

```json
{
  "audio": "music.mp3",           // 时间轴时钟源（res/media/ 下），空=用墙钟
  "canvas": [1920, 1080],          // 设计画布尺寸（运行时按屏幕等比缩放）
  "fps": 60,                       // 帧率（编排播放器每帧调用 tick）
  "windows": [                     // 窗口定义（创建即隐藏，等时间轴 show 指令显示）
    {
      "id": "main",                // 窗口逻辑 ID（运行时被替换为 orch<gen>_main）
      "title": "主画面",
      "size": [450, 300],          // 设计稿坐标（运行时缩放）
      "pos": ["gapL", 160, "gapT", 100],  // 位置：gapL=左边距 / gapR=右边距 / mid=居中 / abs=绝对 / [x,y]
      "closable": false,
      "bg": [255, 255, 255, 255],  // 背景色 [r,g,b,a]
      "layer": "top",              // "top"=同层最前
      "source": {                  // 初始显示源（可选）
        "type": "sequence",        // sequence / picture / video
        "dir": "intro",            // sequence: res/sequences/ 下目录名
        "fps": 30,                 // sequence 帧率
        "step": 1,                 // sequence 步进（每 N 帧跳一帧）
        "loop": true               // sequence 循环
      }
    }
  ],
  "cues": [                        // 时间轴节点（按 t 升序，到点执行 do 里的动作列表）
    {
      "t": 0,                     // 时间戳（毫秒），音频时钟或墙钟
      "do": [                      // 动作列表（按顺序执行）
        { "op": "show", "w": "main", "transition": { "dur": 120, "from": 0.94 } },
        { "op": "move", "w": "main", "pos": ["mid"], "dur": 400, "ease": "outCubic" },
        { "op": "text", "w": "main", "text": "Hello", "size": 64, "color": "#474747", "align": "left", "x": 100, "y": 50 }
      ]
    },
    {
      "t": 2000,
      "do": [
        { "op": "hide", "w": "main", "transition": { "dur": 100 } }
      ]
    }
  ]
}
```

### 3.3 积木块清单（[Orch] 多窗口编排 分类，22 个积木）

| 积木 | 作用 | 生成的 JSON |
|------|------|-------------|
| **编排 音频 %1 画布 %2 帧率 %3** | 编排入口：定义时钟源/设计画布/帧率 | `root` 对象 |
| **窗口 %1 标题 %2 宽 %3 高 %4 X %5 %6 Y %7 %8 可关闭 %9** | 定义编排窗口（创建即隐藏，等 show 指令） | `windows[]` 条目 |
| **在 %1 毫秒** | 时间轴节点：到点执行一串动作 | `cues[]` 节点 |
| **显示窗口 %1 过渡 %2** | 显示窗口（入场动画：缩放+淡入） | `{op:"show", transition:{dur,from}}` |
| **隐藏窗口 %1 过渡 %2** | 隐藏窗口（退场动画：淡出+缩放） | `{op:"hide", transition:{dur}}` |
| **移动窗口 %1 到 X %2 %3 Y %4 %5 时长 %6 ms 缓动 %7** | 位置补间动画 | `{op:"move", pos:[x,y], dur, ease}` |
| **缩放窗口 %1 到 %2 × %3 锚点 %4 时长 %5 ms** | 尺寸补间动画 | `{op:"resize", size:[w,h], anchor, dur}` |
| **窗口 %1 序列帧 %2 帧率 %3 步进 %4 循环 %5** | 播放图片序列帧（res/sequences/ 目录） | `{op:"seq", dir, fps, step, loop}` |
| **窗口 %1 关键帧 %2 循环 %3** | 关键帧序列（不循环，到末帧停） | `{op:"keyframe", dir, loop}` |
| **窗口 %1 停止序列帧** | 停止序列帧播放 | `{op:"seqStop"}` |
| **窗口 %1 显示图片 %2** | 设置图片显示源 | `{op:"picture", file}` |
| **窗口 %1 播放视频 %2 循环 %3** | 设置视频显示源 | `{op:"video", file, loop}` |
| **窗口 %1 文字 %2 字号 %3 颜色 %4 对齐 %5 字距 %6 X %7 Y %8** | 设置纯文本装饰层 | `{op:"text", text, size, color, align, spacing, x, y}` |
| **窗口 %1 混排 %2 对齐 %3 X %4 Y %5 字距 %6** | 混排文字（多段不同字号/颜色） | `{op:"text", rich:[[size,text,color],...]}` |
| **窗口 %1 装饰 %2 位置 %3 %4 大小 %5 旋转 %6 抖动 %7** | 装饰层图形（圆/三角/矩形/线） | `{op:"deco", shape, at:[x,y], size, rot, jitter}` |
| **窗口 %1 背景 %2** | 设置窗口背景色 | `{op:"bg", color:[r,g,b,a]}` |
| **窗口 %1 预载序列帧 %2 帧率 %3 步进 %4** | 预载序列帧（不切换显示源） | `{op:"preload", dir, fps, step}` |
| **窗口 %1 卸载序列帧 %2** | 卸载序列帧（释放解码器） | `{op:"unload", dir}` |
| **窗口 %1 抖动 %2 幅度 %3 间隔 %4 ms** | 窗口抖动效果 | `{op:"shake", on, amp, interval}` |
| **窗口 %1 旋转 %2 度/秒** | 内容旋转速度 | `{op:"rotate", degPerSec}` |
| **窗口 %1 置顶** | 窗口提到同层最前 | `{op:"raise"}` |
| **窗口 %1 图片 %2 目标 %3 × %4 放大 %5 ms 淡入 %6 ms 停留后淡出 %7 ms** | 图片放大特写动画 | `{op:"zoomImage", file, size, zoomDur, fadeIn, out}` |
| **关闭窗口 %1** | 关闭窗口 | `{op:"close"}` |
| **播放音频 %1 音量 %2** | 以该音频作为时间轴时钟 | `{op:"audio", file, volume}` |
| **停止音频** | 停止编排音频 | `{op:"audioStop"}` |

### 3.4 播放/停止入口积木

| 积木 | 生成的 Java 代码 |
|------|------------------|
| **播放编排文件 %1** | `ctx.playOrchestration("demo.timeline.json")` — 加载 res/program/ 下的 JSON 并开始编排 |
| **停止编排** | `ctx.stopOrchestration()` — 停止当前编排并关闭它创建的窗口 |

### 3.5 位置语法

`pos` 字段支持以下格式（设计稿坐标，运行时按屏幕等比缩放）：

| 格式 | 说明 |
|------|------|
| `["mid"]` | 水平居中 |
| `["gapL", 160]` | 左边距 160px |
| `["gapR", 32, "mid"]` | 右边距 32px + 垂直居中 |
| `["abs", 100, "abs", 200]` | 绝对坐标 (100, 200) |
| `[x, y]` | 直接数字坐标 |

### 3.6 缓动函数

| ease 值 | 效果 |
|---------|------|
| `linear` | 线性匀速 |
| `outCubic` | 缓出（默认，减速到目标） |
| `inCubic` | 缓入（加速到目标） |
| `outQuad` | 二次缓出 |

### 3.7 默认过渡动画参数

| 参数 | 默认值 | 说明 |
|------|--------|------|
| 入场 | 120ms 淡入 + 0.94→1.0 缩放 | `show` 指令的 transition |
| 退场 | 100ms 淡出 + 1.0→0.96 | `hide` 指令的 transition |
| 位移 | 200ms OutCubic | `move` 指令 |
| 缩放 | 200ms OutCubic | `resize` 指令 |
| 内容切换 | 120ms 交叉淡化 | 显示源切换 |

### 3.8 序列帧目录

`res/sequences/` 下按文件名数字排序的图片序列（png/jpg），支持：
- **步进**：每 N 帧跳一帧（step=1 逐帧，step=2 隔帧）
- **循环**：loop=true 无限循环，false 到末帧停
- **预载**：preload 指令只建解码器不切换显示源（编排 preload 用）
- **关键帧**：keyframe 指令不循环，到末帧定格

### 3.9 装饰层（WindowCanvas）

AWT 画布覆盖在窗口内容之上，支持：
- **纯文本**：字号/颜色/对齐(左/中/右)/字距/自定义字体(ttf/otf)
- **混排文字**：多段不同字号/颜色的文字混排
- **图形**：圆/三角/矩形/线，位置/大小/旋转/抖动(jitter)
- **抖动**：幅度(px) + 间隔(ms)，模拟手抖效果

### 3.10 执行模型

```
每渲染帧（60fps）
  └─ TimelinePlayer.tick()
      ├─ 读时钟（音频 positionMs 或墙钟 ms）
      ├─ 执行到期 cue 的动作列表
      │   ├─ show/hide → setWindowVisible + animateWindowEnter/fadeWindow
      │   ├─ move/resize → animateWindowMove/animateWindowSize（帧级补间）
      │   ├─ seq → setWindowSequence + restartWindowSequence
      │   ├─ text/deco → setWindowCanvas（装饰层重绘）
      │   ├─ audio → ClientAudio.play（切换时钟源）
      │   └─ zoomImage → resizeWindow + animateWindowZoomIn + later(淡出)
      └─ 执行 delayed 列表（later() 注册的延时回调）
```

**时钟策略**：有音频时用音频 positionMs（精确同步），无音频用墙钟（System.nanoTime）。换曲/回退时不倒退时间。

---

## Language System

- **编辑器**：6 语（中/英/俄/韩/阿/法），顶栏下拉切换，`?lang=xx` + localStorage 记忆，刷新生效
- **游戏内**：6 语全量（49 键/语），MC 语言设置切换生效
- **框选界面**：标题+提示+工具栏按钮全部 translatable
- **改名界面**：标题+输入框+5 按钮 translatable
- **多窗口编排**：时间轴 JSON 由积木生成，文案随 MC 语言切换

---

## 4. Remote Transfer Block

### 概述

远程传输方块是一个**零延迟、零衰减**的无线红石中继方块。任意一个远程传输方块收到红石信号后，会**同刻广播**到所有其他已放置的远程传输方块，信号强度**不衰减**（始终全 15），不受 15 格线缆距离限制——相当于**无线中继**，没有"压线"问题。

### 获取方式

创造模式 → 「功能方块」栏 → 远程传输方块（红色工业风方块，CAN 总线风格贴图）

### 使用方法

1. **放置两个远程传输方块**（A 和 B，任意距离）
2. **A 接红石信号**（红石粉/拉杆/压力板等任何红石源）
3. **B 立刻输出全强度 15 信号**（同刻，零延迟）
4. B 可以用红石粉接收信号，连接到门/灯/TNT 等

```
红石源 ──→ [RBT-A]  ......无线......  [RBT-B] ──→ 红石装置
              ↑ 同刻广播              ↑ 全15输出
```

### 特性

| 特性 | 说明 |
|------|------|
| **零延迟** | 信号在同一个游戏刻内到达所有远程传输方块 |
| **零衰减** | 输出信号始终为 15，不随距离衰减 |
| **无线中继** | 不受 15 格线缆限制，任意距离直接传输 |
| **不导电** | 方块本身不向邻居传导红石（isRedstoneConductor=false），只中继 |
| **挖掘特效** | 金属音效 + 粒子飞溅（SoundType.METAL） |

### 实现原理

- 静态注册表 `ConcurrentHashMap<BlockPos>` 记录所有已放置的 RBT 位置
- `neighborChanged` 检测到供电变化 → 遍历注册表 → `updateNeighborsAt` 通知所有其他 RBT 同刻重新评估
- `getSignal`/`getDirectSignal` 返回 `hasNeighborSignal ? 15 : 0`（全强度）

---

## 5. Build Script

项目根目录提供 `build.ps1` 构建脚本，一键完成构建+部署+推送：

```powershell
.\build.ps1              # 构建+部署+推送（默认 180s 超时）
.\build.ps1 -NoPush      # 只构建+部署
.\build.ps1 -Timeout 300 # 自定义超时 300 秒
```

- **超时自动杀进程**：构建超过设定秒数 → `Stop-Process` 杀进程（含子进程）→ 退出报错
- **自动备份部署**：旧 jar 备份为 `.bak-时间戳`，新 jar 部署到 `mods/codeblock-mod-26.2.jar`
- **自动推送**：有改动时 `git add -A` + commit + push 到 GitHub main 分支

## 6. GitHub Actions CI/CD

push 到 main/master 分支自动触发 GitHub Actions（Windows runner）：

1. **build**：Checkout → Setup JDK 25 → Gradle Build → Verify jar → Upload artifact
2. **release**：gh CLI 创建 tag v0.1.1 + GitHub Release + 上传 jar
3. **notify**：成功通知 / 失败 webhook

Release 发布后可通过 gh-proxy 拉回本地测试：

```powershell
Invoke-WebRequest -Uri 'https://gh-proxy.com/https://github.com/Zhangky123789/codeblock-mod/releases/download/v0.1.1/codeblock-mod-0.1.1.jar' -OutFile 'D:\mc\.minecraft\mods\codeblock-mod-26.2-ci.jar'
```
