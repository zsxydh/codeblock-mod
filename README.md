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

# CodeBlock Mod 26.2 文档

> [English README](README-EN.md) | 中文默认

## 项目概述

CodeBlock Mod 是一个基于 Fabric 的 Minecraft 模组，允许玩家通过 Blockly 编辑器在游戏内编写 Java 代码，实时编译并加载为自定义方块行为。模组提供红石 API（cin/cout），支持热重载、自定义 ClassLoader、以及浏览器内的 Blockly 编辑器集成。

## 核心功能

- **游戏内 Blockly 编辑器**：右键代码方块 → 浏览器编辑器 → 编译为 Java → 后台线程执行
- **多窗口分屏**：独立 OS 窗口实时镜像游戏画面（3D 世界 / HUD / 任意界面 / 自定义图片视频）
- **交互式框选**：微信截图式拖框 + 8 点扭曲变形 + 自由套索镂空
- **任务栏分组**：小窗口独立成应用图标（Windows AppUserModelID），同组自动堆叠
- **AWA 模式**：主窗口黑屏只留输入，全部画面外置到小窗口
- **6 语言支持**：中/英/俄/韩/阿/法（编辑器+游戏内）
- **远程传输方块**：零延迟零衰减无线红石中继
- **多窗口编排**：时间轴 JSON 驱动积木，音频时钟同步
- **图片与视频显示源**：JCodec 纯 Java mp4/H.264 解码
- **GPL v3 许可证**

## 获取

创造模式 → 「功能方块」栏 → 代码方块 / 远程传输方块

## 快速开始

1. 安装 `codeblock-mod-0.1.1.jar` 到 `mods/`
2. 放置代码方块，右键 → 浏览器打开编辑器
3. 用积木编写逻辑 → 保存并应用 → 编译运行
4. 放置远程传输方块做无线红石中继

## API 参考

见 [API 文档](docs/API-文档.md) 获取完整 `ctx.*` API 参考。

## 链接

- GitHub: https://github.com/Zhangky123789/codeblock-mod
- Gitee: https://gitee.com/zsxydh/CodeBlock-mod
- 官网: https://codeblock.cc.cd
