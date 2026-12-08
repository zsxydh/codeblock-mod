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

# CodeBlock Mod

Minecraft 26.2 / Fabric / Java 25 — in-game Blockly visual programming + multi-window split-screen.

[English Documentation](docs/CodeBlock-Mod-Full-Documentation-English.md) | [中文文档](docs/CodeBlock-Mod-全量文档-中文.md) | [API Docs](docs/API-文档.md)

---

## Features

- **In-game Blockly editor** — right-click code block → browser editor → compile to Java → daemon thread execution
- **Multi-window split-screen** — independent OS windows real-time mirroring game (3D world / HUD / any screen / custom images & videos)
- **Interactive region select** — WeChat-screenshot-style drag with 8-point warp deformation + free lasso cutout
- **Taskbar grouping** — mini-windows become independent app icons (Windows AppUserModelID), same-group auto-stack
- **AWA mode** — main window blacked out (input only), all visuals externalized to mini-windows
- **6-language support** — zh / en / ru / ko / ar / fr (editor + in-game)
- **Remote Transfer Block** — zero-latency zero-attenuation wireless redstone relay
- **Multi-window orchestration** — timeline JSON driven by blocks, audio-clock synchronized
- **Picture & video display sources** — JCodec pure-Java mp4/H.264 decode
- **GPL v3 license**

## Quick Start

1. Install `codeblock-mod-0.1.1.jar` in `mods/`
2. Place a Code Block, right-click → editor opens in browser
3. Compose logic with blocks → Save & Apply → compiles and runs
4. Place Remote Transfer Blocks for wireless redstone relay

## API Reference

See [API Docs](docs/API-文档.md) for full `ctx.*` API reference:

- **Window management** — defineWindow / closeWindow / moveWindow / setWindowSource / setWindowRegion / setWindowRegionEffect / setWindowRegionWarp / setWindowRegionLasso / setWindowPicture / setWindowVideo / setWindowTaskbarGroup
- **Redstone I/O** — readInput / writeOutput
- **State & timer** — getStateInt / setState / sleepTicks
- **Chat & commands** — sendMessage / sendClickable / executeCommand
- **Math & logic** — abs / sqrt / sin / cos / random / negate / bitAnd / bitOr / shift
- **Arrays** — arrayAdd / arrayGet / array2dInit / array2dSet / array2dGet

## Remote Transfer Block

Zero-latency zero-attenuation wireless redstone relay. Place two → A connects redstone → B immediately outputs full 15 signal.

See [API Docs — Remote Transfer Block](docs/API-文档.md#四远程传输方块remote-transfer-block)

## Build

```powershell
.\build.ps1    # build + deploy + push (auto-kill on timeout)
```

See [Full Documentation](docs/CodeBlock-Mod-全量文档-中文.md) for details.

## Links

- GitHub: https://github.com/Zhangky123789/codeblock-mod
- Gitee: https://gitee.com/zsxydh/CodeBlock-mod
- Website: https://codeblock.cc.cd
