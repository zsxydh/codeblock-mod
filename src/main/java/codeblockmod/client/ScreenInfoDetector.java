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
 * V3.35b：检测全部界面类（Screen 及子类全量枚举，含原版+所有模组）——类名 + 所属模组（原版附中文用途标注）。
 * 编辑器「检测当前界面」按钮 → LocalServer /api/screenInfo → 本类（主线程调用）。
 * 用途：配合「复刻界面」积木——玩家不知道目标界面的类名，点一下即可查全部可用类名。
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

    /** 检测所有界面类（V3.35b：全量枚举，非仅当前打开），返回多行文本（主线程调用；LocalServer 转发）。
     *  扫描方式：Fabric ModContainer 的 origin jar/目录 → zip/dir 遍历 .class → 名字含 Screen/或继承 Screen →
     *  Class.forName 加载 + isAssignableFrom 校验（模组类名不规范的也能抓到，如 SomeDialog）。
     *  两列：类名 | 模组（原版附中文用途）。 */
    public static String detect() {
        StringBuilder sb = new StringBuilder();
        sb.append("==== 全部界面类检测（Screen 及子类）====\n");
        Minecraft mc = Minecraft.getInstance();
        java.util.List<String[]> rows = new java.util.ArrayList<>();
        int vanillaCount = 0, modCount = 0;
        try {
            for (ModContainer m : FabricLoader.getInstance().getAllMods()) {
                String id = m.getMetadata().getId();
                if ("java".equals(id) || "fabricloader".equals(id)) continue;
                boolean isMc = "minecraft".equals(id);
                // 跳过纯库类模组（fabric-api 各子包等）减少噪音？——不跳，模组界面可能藏在任何包
                // ⚠️ ModOrigin 按 kind 分发：PATH（jar/目录）才有 getPaths()；
                // NESTED（jar 内嵌 jar，fabric 旧版嵌套）会抛 UnsupportedOperationException——跳过；
                // NESTSED_ENTRY 由宿主 PATH 容器自身覆盖。
                java.util.List<Path> roots;
                try {
                    roots = m.getOrigin().getPaths();
                } catch (UnsupportedOperationException nested) {
                    continue;
                }
                for (Path root : roots) {
                    java.util.List<String> classNames = listClassNames(root);
                    for (String cn : classNames) {
                        try {
                            if (cn.equals("net.minecraft.client.gui.screens.Screen")) continue; // 基类自身
                            Class<?> c = Class.forName(cn, false, ScreenInfoDetector.class.getClassLoader());
                            if (!net.minecraft.client.gui.screens.Screen.class.isAssignableFrom(c)) continue;
                            if (java.lang.reflect.Modifier.isAbstract(c.getModifiers()) || c.isInterface()) continue;
                            if (c.getSimpleName().isEmpty()) continue; // 匿名/合成类防御
                            String simple = c.getSimpleName();
                            String label = isMc ? vanillaLabel(simple) : (m.getMetadata().getName() + " [" + id + "]");
                            rows.add(new String[]{simple, label});
                            if (isMc) vanillaCount++; else modCount++;
                        } catch (Throwable ignored) {
                            // 类加载失败（缺依赖/静态初始化敏感）跳过
                        }
                    }
                }
            }
        } catch (Throwable t) {
            sb.append("扫描异常: ").append(t).append("\n");
        }
        // 排序：类名字典序
        rows.sort((a, b) -> a[0].compareTo(b[0]));
        for (String[] r : rows) {
            sb.append(String.format("%-44s | %s%n", r[0], r[1]));
        }
        sb.append("\n共 ").append(vanillaCount).append(" 个原版界面 / ").append(modCount).append(" 个模组界面");
        // 当前打开的界面高亮提示（顺带）
        if (mc != null && mc.gui != null && mc.gui.screen() != null) {
            sb.append("（当前打开: ").append(mc.gui.screen().getClass().getSimpleName()).append("）");
        } else {
            sb.append("（当前未打开界面）");
        }
        sb.append("\n(类名可直接填入「复刻界面」积木，Screen 后缀可省略)\n");
        return sb.toString();
    }

    /** 遍历 mod 根路径收集类全名：jar=zip 遍历 entries；目录=递归。限制在包路径合理范围。 */
    private static java.util.List<String> listClassNames(Path root) {
        java.util.List<String> out = new java.util.ArrayList<>();
        try {
            java.io.File f = root.toFile();
            if (f != null && f.isFile() && f.getName().endsWith(".jar")) {
                try (java.util.zip.ZipFile zf = new java.util.zip.ZipFile(f)) {
                    java.util.Enumeration<? extends java.util.zip.ZipEntry> en = zf.entries();
                    while (en.hasMoreElements()) {
                        java.util.zip.ZipEntry e = en.nextElement();
                        String n = e.getName();
                        if (n.endsWith(".class") && !n.contains("$") && n.contains("/")) {
                            out.add(n.substring(0, n.length() - 6).replace('/', '.'));
                        }
                    }
                }
            } else if (f != null && f.isDirectory()) {
                java.nio.file.Files.walk(root).filter(p -> p.toString().endsWith(".class") && !p.getFileName().toString().contains("$")).forEach(p -> {
                    String rel = root.toAbsolutePath().relativize(p.toAbsolutePath()).toString().replace('\\', '/');
                    out.add(rel.substring(0, rel.length() - 6).replace('/', '.'));
                });
            }
        } catch (Throwable ignored) {
        }
        return out;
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
