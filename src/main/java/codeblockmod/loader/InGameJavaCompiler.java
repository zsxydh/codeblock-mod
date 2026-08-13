package codeblockmod.loader;

import codeblockmod.CodeBlockMod;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 运行时 Java 编译器：直接调用 MC 当前 JVM 里用户安装的 JDK 的 javac（ToolProvider）。
 * 不打包任何编译器；若用户以 JRE 启动导致拿不到编译器，则返回明确错误提示。
 */
public final class InGameJavaCompiler {
    private InGameJavaCompiler() {
    }

    public static final class Result {
        public boolean ok;
        public String error;
        public Map<String, byte[]> classes = new LinkedHashMap<>();
    }

    public static Result compile(String source) {
        Result r = new Result();
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            r.ok = false;
            r.error = "未检测到系统 JDK 的 javac（当前为 JRE）。请用 JDK 启动 MC，或安装 ecj 可选附加模组。";
            return r;
        }
        String className = extractClassName(source);
        if (className == null) {
            r.ok = false;
            r.error = "源码中找不到顶层 class 名称。";
            return r;
        }
        try {
            Path tmp = Files.createTempDirectory("codeblock-compile");
            Path srcFile = tmp.resolve(className.replace('.', '/') + ".java");
            Files.createDirectories(srcFile.getParent());
            Files.writeString(srcFile, source);
            Path outDir = tmp.resolve("out");
            Files.createDirectories(outDir);

            List<String> args = new ArrayList<>();
            args.add("-d");
            args.add(outDir.toString());
            args.add("-encoding");
            args.add("UTF-8");
            String cp = buildClasspath();
            if (!cp.isEmpty()) {
                args.add("-cp");
                args.add(cp);
            }
            args.add(srcFile.toString());

            ByteArrayOutputStream err = new ByteArrayOutputStream();
            int rc = compiler.run(null, null, err, args.toArray(new String[0]));
            if (rc != 0) {
                r.ok = false;
                r.error = "编译失败:\n" + err.toString(StandardCharsets.UTF_8);
                return r;
            }
            List<Path> files = new ArrayList<>();
            try (var stream = Files.walk(outDir)) {
                stream.filter(x -> x.toString().endsWith(".class")).forEach(files::add);
            }
            for (Path p : files) {
                String rel = outDir.relativize(p).toString().replace('\\', '/');
                rel = rel.substring(0, rel.length() - 6);
                rel = rel.replace('/', '.');
                r.classes.put(rel, Files.readAllBytes(p));
            }
            r.ok = true;
        } catch (IOException e) {
            r.ok = false;
            r.error = "IO 错误: " + e;
        }
        return r;
    }

    private static String extractClassName(String src) {
        java.util.regex.Pattern p = java.util.regex.Pattern.compile(
                "(?:public\\s+)?(?:final\\s+)?class\\s+([A-Za-z_][A-Za-z0-9_]*)");
        var m = p.matcher(src);
        return m.find() ? m.group(1) : null;
    }

    private static String buildClasspath() {
        List<Path> paths = new ArrayList<>();
        try {
            for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
                for (Path p : mod.getOrigin().getPaths()) {
                    if (p.toString().endsWith(".jar")) paths.add(p);
                }
            }
            ModContainer mc = FabricLoader.getInstance().getModContainer("minecraft").orElse(null);
            if (mc != null) for (Path p : mc.getOrigin().getPaths()) paths.add(p);
        } catch (Exception e) {
            CodeBlockMod.LOGGER.warn("构建编译 classpath 失败: {}", e.getMessage());
        }
        StringBuilder sb = new StringBuilder();
        for (Path p : paths) {
            if (sb.length() > 0) sb.append(java.io.File.pathSeparatorChar);
            sb.append(p);
        }
        return sb.toString();
    }
}
