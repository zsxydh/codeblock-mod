package codeblockmod.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

import java.net.URL;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

/**
 * V3.35：检测当前打开的界面（Screen）——类名 + 所属模组（原版附中文用途标注）。
 * 编辑器「检测当前界面」按钮 → LocalServer /api/screenInfo → 本类（主线程调用）。
 * 用途：配合「复刻界面」积木——玩家不知道目标界面的类名，打开界面点一下即可查到。
 */
public final class ScreenInfoDetector {

    private ScreenInfoDetector() {}

    /** 原版常见界面中文用途映射——只放明确知道用途的；匹配不中=不显示中文（无损降级）。 */
    private static final Map<String, String> VANILLA_ZH = new HashMap<>();
    static {
        VANILLA_ZH.put("SignEditScreen", "告示牌编辑");
        VANILLA_ZH.put("ChatScreen", "聊天栏");
        VANILLA_ZH.put("PauseScreen", "暂停菜单");
        VANILLA_ZH.put("InventoryScreen", "背包");
        VANILLA_ZH.put("CreativeModeInventoryScreen", "创造模式物品栏");
        VANILLA_ZH.put("CraftingScreen", "工作台");
        VANILLA_ZH.put("FurnaceScreen", "熔炉");
        VANILLA_ZH.put("BlastFurnaceScreen", "高炉");
        VANILLA_ZH.put("SmokerScreen", "烟熏炉");
        VANILLA_ZH.put("AnvilScreen", "铁砧");
        VANILLA_ZH.put("EnchantmentScreen", "附魔台");
        VANILLA_ZH.put("BrewingStandScreen", "酿造台");
        VANILLA_ZH.put("BeaconScreen", "信标");
        VANILLA_ZH.put("HopperScreen", "漏斗");
        VANILLA_ZH.put("DispenserScreen", "发射器");
        VANILLA_ZH.put("ShulkerBoxScreen", "潜影盒");
        VANILLA_ZH.put("LoomScreen", "织布机");
        VANILLA_ZH.put("StonecutterScreen", "切石机");
        VANILLA_ZH.put("CartographyTableScreen", "制图台");
        VANILLA_ZH.put("GrindstoneScreen", "砂轮");
        VANILLA_ZH.put("SmithingScreen", "锻造台");
        VANILLA_ZH.put("MerchantScreen", "村民交易");
        VANILLA_ZH.put("HorseInventoryScreen", "马匹背包");
        VANILLA_ZH.put("BookEditScreen", "成书编辑");
        VANILLA_ZH.put("LecternScreen", "讲台");
        VANILLA_ZH.put("CommandBlockEditScreen", "命令方块编辑");
        VANILLA_ZH.put("StructureBlockScreen", "结构方块");
        VANILLA_ZH.put("JigsawBlockEditScreen", "拼图方块编辑");
        VANILLA_ZH.put("TitleScreen", "主菜单");
        VANILLA_ZH.put("SelectWorldScreen", "世界选择");
        VANILLA_ZH.put("CreateWorldScreen", "创建世界");
        VANILLA_ZH.put("JoinMultiplayerScreen", "服务器列表");
        VANILLA_ZH.put("DirectConnectScreen", "直接连接");
        VANILLA_ZH.put("DisconnectedScreen", "断开连接");
        VANILLA_ZH.put("DeathScreen", "死亡界面");
        VANILLA_ZH.put("WinScreen", "终末之诗");
        VANILLA_ZH.put("AdvancementsScreen", "进度界面");
        VANILLA_ZH.put("StatsScreen", "统计界面");
        VANILLA_ZH.put("OptionsScreen", "游戏设置");
        VANILLA_ZH.put("VideoSettingsScreen", "视频设置");
        VANILLA_ZH.put("SoundOptionsScreen", "音量设置");
        VANILLA_ZH.put("LanguageScreen", "语言设置");
        VANILLA_ZH.put("ResourcePacksScreen", "资源包选择");
        VANILLA_ZH.put("EditGamerulesScreen", "游戏规则编辑");
        VANILLA_ZH.put("ConfirmScreen", "确认对话框");
        VANILLA_ZH.put("AlertScreen", "提示对话框");
        VANILLA_ZH.put("ProgressScreen", "进度读条");
        VANILLA_ZH.put("LoadingWorldScreen", "世界加载");
        VANILLA_ZH.put("LevelLoadingScreen", "关卡读条");
        VANILLA_ZH.put("SleepInMultiplayerBedScreen", "睡眠等待（多人床）");
    }

    /** 检测当前界面，返回多行文本（主线程调用；LocalServer 转发）。 */
    public static String detect() {
        Screen s = Minecraft.getInstance().gui.screen();
        StringBuilder sb = new StringBuilder();
        sb.append("==== 当前界面检测 ====\n");
        if (s == null) {
            sb.append("当前没有打开任何界面（游戏主画面，无 Screen）。\n");
            sb.append("提示：「复刻界面」需目标界面处于打开状态；主画面请用「复刻主画面 / 复刻屏幕区域」。\n");
            return sb.toString();
        }
        Class<?> c = s.getClass();
        String simple = c.getSimpleName();
        String modName = modOf(c);
        // 两列显示：类名 | 所属模组
        sb.append(String.format("%-42s | %s%n", simple, modName));
        sb.append("完整类名: ").append(c.getName()).append("\n");
        sb.append("(类名可直接填入「复刻界面」积木，Screen 后缀可省略)\n");
        return sb.toString();
    }

    /** 判断类所属模组：类的 CodeSource 路径匹配 Fabric ModContainer 的 origin 路径；
     *  minecraft 容器=原版（附中文用途）；匹配不到时按包名兜底。 */
    private static String modOf(Class<?> c) {
        // CodeSource → Fabric mod 匹配（最准：直接定位 jar/目录归属）
        try {
            java.security.ProtectionDomain pd = c.getProtectionDomain();
            java.security.CodeSource cs = pd != null ? pd.getCodeSource() : null;
            URL loc = cs != null ? cs.getLocation() : null;
            if (loc != null) {
                Path classPath = Paths.get(loc.toURI()).toAbsolutePath().normalize();
                String norm = classPath.toString().toLowerCase();
                for (ModContainer m : FabricLoader.getInstance().getAllMods()) {
                    for (Path root : m.getOrigin().getPaths()) {
                        String rp = root.toAbsolutePath().normalize().toString().toLowerCase();
                        if (norm.startsWith(rp)) {
                            String id = m.getMetadata().getId();
                            if ("minecraft".equals(id)) {
                                return vanillaLabel(c.getSimpleName());
                            }
                            String name = m.getMetadata().getName();
                            return name + " [" + id + "]";
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        // 兜底：包名启发（CodeSource 不可用时）
        String cn = c.getName();
        if (cn.startsWith("net.minecraft.")) {
            return vanillaLabel(c.getSimpleName());
        }
        return "未知来源";
    }

    /** 原版标签：知道用途的附中文，不知道的只写 Minecraft（原版）。 */
    private static String vanillaLabel(String simpleName) {
        String zh = VANILLA_ZH.get(simpleName);
        return zh != null ? "Minecraft（原版：" + zh + "）" : "Minecraft（原版）";
    }
}
