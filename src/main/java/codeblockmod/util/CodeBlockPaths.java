package codeblockmod.util;

import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

/** 程序文件的目录约定（只在文件系统侧；数据包侧见 loader.DataPackSync）。 */
public final class CodeBlockPaths {
    private static final Path ROOT = FabricLoader.getInstance().getConfigDir().resolve("codeblock");

    private CodeBlockPaths() {}

    private static Path dir(String name) {
        Path p = ROOT.resolve(name);
        try {
            Files.createDirectories(p);
        } catch (Exception ignored) {
        }
        return p;
    }

    /** DSL 源 / .java / .class 统一放这里，文件名形如 CB_<随机id>.<ext> */
    public static Path programsDir() {
        return dir("programs");
    }

    /** 仅放 .class（路径 B，外部 IDE 编译产物） */
    public static Path classesDir() {
        return dir("classes");
    }

    /** 仅放 DSL 源 */
    public static Path scriptsDir() {
        return dir("scripts");
    }
}
