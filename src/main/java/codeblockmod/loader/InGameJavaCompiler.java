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
            // 兜底：玩家用 JRE 启动（无系统 javac）时，尝试调用 ecj 可选附加模组内置的编译器
            Result viaEcj = tryEcj(source);
            if (viaEcj != null) return viaEcj;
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
        // 支持中文等 Unicode 类名（CB_循环 等）：Java 标识符允许 Unicode 字母
        java.util.regex.Pattern p = java.util.regex.Pattern.compile(
                "(?:public\\s+)?(?:final\\s+)?class\\s+([\\p{L}_][\\p{L}\\p{N}_]*)");
        var m = p.matcher(src);
        return m.find() ? m.group(1) : null;
    }

    private static String buildClasspath() {
        List<Path> paths = new ArrayList<>();
        try {
            for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
                // 逐个 mod 容错：NESTED 等无路径的 origin 会抛异常，跳过它继续收集其余 mod，
                // 避免一次异常中断整个 classpath 收集（否则排在其后的 mod jar 都进不了编译路径）。
                try {
                    for (Path p : mod.getOrigin().getPaths()) {
                        if (p.toString().endsWith(".jar")) paths.add(p);
                    }
                } catch (Exception ignored) {
                }
            }
            ModContainer mc = FabricLoader.getInstance().getModContainer("minecraft").orElse(null);
            if (mc != null) {
                try {
                    for (Path p : mc.getOrigin().getPaths()) paths.add(p);
                } catch (Exception ignored) {
                }
            }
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

    /**
     * ECJ 兜底：通过反射调用可选附加模组 codeblock_ecj 的内置编译器。
     * 该模组未安装或调用失败时返回 null，交由上层走原 JRE 报错分支。
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Result tryEcj(String source) {
        try {
            Class<?> ecj = Class.forName("codeblock_ecj.EcjCompiler");
            Object compiled = ecj.getMethod("compile", String.class, String.class)
                    .invoke(null, source, buildClasspath());
            Class<?> compiledClass = compiled.getClass();
            boolean ok = (boolean) compiledClass.getField("ok").get(compiled);
            if (!ok) {
                Result r = new Result();
                r.ok = false;
                r.error = (String) compiledClass.getField("error").get(compiled);
                return r;
            }
            Result r = new Result();
            r.ok = true;
            r.classes.putAll((Map<String, byte[]>) compiledClass.getField("classes").get(compiled));
            return r;
        } catch (Throwable t) {
            return null;
        }
    }
}
