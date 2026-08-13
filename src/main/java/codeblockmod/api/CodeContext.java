package codeblockmod.api;

/**
 * 代码方块运行时的上下文。cin/cout 最终映射到红石信号：
 * 红石强度 0-15 即十六进制 0-F，十进制值就是强度整数本身。
 * channel 约定为 Direction 的 id：0=下 1=上 2=北 3=南 4=西 5=东。
 */
public interface CodeContext {
    /** 读取某通道（方块某个面）接收到的红石强度，返回 0-15。 */
    int readInput(int channel);

    /** 向某通道（方块某个面）输出红石强度，自动 clamp 到 0-15。 */
    void writeOutput(int channel, int value);
}
