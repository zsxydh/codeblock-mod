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

/**
 * AWA（All Window Away）模式：启动参数 --codeblock-AWA。
 * 开启后主窗口只保留输入控制，画面全部外置到小窗口；代码方块脚本不得再控制小窗口。
 */
public final class AwaMode {

    private static final String FLAG = "--codeblock-AWA";
    private static volatile Boolean enabled;

    private AwaMode() {}

    /** 是否带 --codeblock-AWA 启动。只算一次并缓存。 */
    public static boolean isEnabled() {
        Boolean cached = enabled;
        if (cached != null) return cached;
        boolean on = false;
        try {
            // 首选 sun.java.command：Windows 上 ProcessHandle.info().arguments() 常返回 empty，
            // 而 sun.java.command 一定包含「主类 + 全部程序参数」（含游戏参数）。
            String cmd = System.getProperty("sun.java.command");
            if (cmd != null) {
                for (String a : cmd.split("\\s+")) {
                    if (FLAG.equals(a)) {
                        on = true;
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        if (!on) {
            try {
                var args = ProcessHandle.current().info().arguments();
                if (args.isPresent()) {
                    for (String a : args.get()) {
                        if (FLAG.equals(a)) {
                            on = true;
                            break;
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        if (!on) {
            try {
                on = java.lang.management.ManagementFactory.getRuntimeMXBean()
                        .getInputArguments().contains(FLAG);
            } catch (Throwable ignored) {
            }
        }
        enabled = on;
        return on;
    }
}
