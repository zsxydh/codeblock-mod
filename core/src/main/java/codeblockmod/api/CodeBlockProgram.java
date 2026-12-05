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
