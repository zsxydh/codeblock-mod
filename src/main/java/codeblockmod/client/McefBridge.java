package codeblockmod.client;

import net.dimaskama.mcef.api.MCEFApi;
import net.minecraft.client.Minecraft;

/**
 * MCEF 隔离层。
 * 全模组只有本类与 {@link BlocklyScreen} 直接引用 net.dimaskama.mcef.*，
 * 且仅在确认 mcef-modern 已安装后才会被 JVM 加载，
 * 因此玩家未安装 MCEF Modern 时不会抛 NoClassDefFoundError。
 */
final class McefBridge {
    /** MCEF 初始化句柄，用于在等待界面显示 Chromium 内核的下载/解压进度。 */
    static volatile MCEFApi.Initialization initialization;

    private McefBridge() {
    }

    static void init() {
        initialization = MCEFApi.initialize();
    }

    static void openEditor(String blockId, String program) {
        Minecraft.getInstance().setScreenAndShow(new BlocklyScreen(blockId, program));
    }
}
