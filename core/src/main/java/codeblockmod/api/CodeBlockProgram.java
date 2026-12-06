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

package codeblockmod.api;

/**
 * 所有"代码方块程序"的统一接口。
 * 无论来源是：运行时编译的 Java(.class)、外部 IDE 编译的 .class、还是内置 DSL 解释器，
 * 都实现这个接口，方块每 tick 调用 onTick。
 *
 * 外部 Java 作者示例：
 * <pre>
 * package myprog;
 * import codeblockmod.api.CodeBlockProgram;
 * import codeblockmod.api.CodeContext;
 * public class Adder implements CodeBlockProgram {
 *     public void onTick(CodeContext ctx, long tick) {
 *         int v = ctx.readInput(0);   // cin(0)
 *         ctx.writeOutput(0, v + 1);  // cout(0, v+1)
 *     }
 * }
 * </pre>
 */
public interface CodeBlockProgram {
    void onTick(CodeContext ctx, long tick);
}
