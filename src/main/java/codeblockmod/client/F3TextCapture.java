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

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * F3 文本捕获：Mixin 从 DebugScreenOverlay.extractLines 捕获 F3 文本行，存到静态字段。
 * 小窗口的 tick 循环每帧读取，显示到指定窗口。
 *
 * 捕获策略：Mixin 每帧调用 captureLines（左列/右列各一次），我们合并存一份。
 * 读取时返回合并后的文本（左列 + 右列），\n 分隔。
 */
public final class F3TextCapture {

    private static volatile List<String> leftLines = new CopyOnWriteArrayList<>();
    private static volatile List<String> rightLines = new CopyOnWriteArrayList<>();
    /** 主窗口 F3 抑制标志：true=小窗口镜像 F3 时，主窗口不再绘制 F3 文字（Mixin extractLines HEAD+cancel）。 */
    private static volatile boolean mainF3Suppressed = false;

    private F3TextCapture() {}

    /** 开关：小窗口镜像 F3 时是否隐藏主窗口的 F3 文字。
     *  防抖：状态变化才打日志（while(true) 里每 tick 调用，无防抖会把日志刷爆）。 */
    public static void setMainF3Suppressed(boolean suppressed) {
        if (mainF3Suppressed == suppressed) return;
        mainF3Suppressed = suppressed;
        System.out.println("[CodeBlockMod] 主窗口F3抑制: " + suppressed);
    }

    /** 查询主窗口 F3 是否被抑制（供 Mixin 判断是否 cancel 主窗口 F3 绘制）。 */
    public static boolean isMainF3Suppressed() {
        return mainF3Suppressed;
    }

    /** Mixin 调用：捕获 F3 文本行（左列 left=true / 右列 left=false）。 */
    public static void captureLines(List<String> lines, boolean left) {
        if (left) {
            leftLines = new CopyOnWriteArrayList<>(lines);
        } else {
            rightLines = new CopyOnWriteArrayList<>(lines);
        }
    }

    /**
     * 获取当前 F3 全部文本（左列 + 右列合并，\n 分隔）。
     * 左列和右列在同一行用 " | " 分隔（左列在左，右列在右）。
     * F3 已关闭时自动清空残留数据并返回空字符串（修复：关 F3 后旧文本残留显示）。
     */
    public static String getF3Text() {
        // F3 未开：清空残留（extractLines 只在 F3 显示时被调，关掉后这里的数据是旧的）
        if (!isF3Visible()) {
            leftLines.clear();
            rightLines.clear();
            return "";
        }
        List<String> l = leftLines;
        List<String> r = rightLines;
        if (l.isEmpty() && r.isEmpty()) return "";
        int maxLines = Math.max(l.size(), r.size());
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < maxLines; i++) {
            String left = i < l.size() ? l.get(i) : "";
            String right = i < r.size() ? r.get(i) : "";
            if (left.isEmpty() && right.isEmpty()) {
                sb.append("");
            } else if (right.isEmpty()) {
                sb.append(left);
            } else if (left.isEmpty()) {
                sb.append("    | ").append(right);
            } else {
                sb.append(left).append(" | ").append(right);
            }
            if (i < maxLines - 1) sb.append("\n");
        }
        return sb.toString();
    }

    /** F3 是否已显示（有内容且 F3 当前开启）。 */
    public static boolean hasF3Content() {
        if (!isF3Visible()) {
            leftLines.clear();
            rightLines.clear();
            return false;
        }
        return !leftLines.isEmpty() || !rightLines.isEmpty();
    }

    /** 检测 F3 调试屏当前是否真正打开。
     *  ⚠️ 26.2 不能用 showDebugScreen()：minecraft:fps 是 ALWAYS_ON 条目（F3 关闭时也每帧提取、
     *  启用集永远非空），showDebugScreen() 在 F3 关闭时仍返回 true → 2 行 fps 版数据混进来
     *  → 小窗口行数 2↔25 每秒交替 → 字号自适应跟着跳（本次字号忽大忽小的根因）。
     *  权威状态源 = debugEntries.isOverlayVisible()（F3 键 toggle 的本体状态）。 */
    public static boolean isF3Visible() {
        try {
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            return mc != null && mc.debugEntries != null && mc.debugEntries.isOverlayVisible();
        } catch (Throwable t) {
            return false;
        }
    }

    /** 清空捕获的 F3 文本（F3 关闭时调用）。 */
    public static void clear() {
        leftLines.clear();
        rightLines.clear();
    }
}
