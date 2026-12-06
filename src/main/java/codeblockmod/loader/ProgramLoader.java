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
import codeblockmod.api.CodeBlockProgram;
import codeblockmod.dsl.Dsl;
import codeblockmod.util.CodeBlockPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;

/**
 * 把一个代码方块（按 blockId）解析成可执行的 CodeBlockProgram。
 * 文件优先级：CB_<id>.java（编译） > CB_<id>.class（加载） > CB_<id>.codescript（DSL） > 内置示例。
 * 约定：外部 .class 必须是顶层 public class，类名正好等于 CB_<id>（与文件、随机编号三者一致）。
 *
 * 编译缓存：.java 对应的 .class 已存在且「不旧于」.java 源文件时，直接加载磁盘上的 .class，
 * 跳过 javac——这样「按 O 手动运行 / 检测到更改运行」不会每次都重新编译，只有真正改了 .java 才重编。
 */
public final class ProgramLoader {
    private ProgramLoader() {
    }

    public static Path bestFile(String blockId) {
        Path dir = CodeBlockPaths.programsDir();
        Path java = dir.resolve("CB_" + blockId + ".java");
        if (Files.exists(java)) return java;
        Path cls = dir.resolve("CB_" + blockId + ".class");
        if (Files.exists(cls)) return cls;
        Path script = dir.resolve("CB_" + blockId + ".codescript");
        if (Files.exists(script)) return script;
        return null;
    }

    public static CodeBlockProgram resolve(String blockId) throws Exception {
        Path f = bestFile(blockId);
        // 没有已保存的程序时返回 null：方块不运行任何代码，六面输出均为 0，
        // 不会"被动导电"。只有用户真正保存了程序且程序里写出输出，方块才会驱动红石。
        if (f == null) return null;
        String name = f.getFileName().toString();
        if (name.endsWith(".java")) {
            Path dir = f.getParent();
            Path cls = dir.resolve("CB_" + blockId + ".class");
            // 编译缓存：已有「不旧于源文件」的编译产物（含内部类 *.class），直接加载，跳过 javac。
            if (Files.exists(cls)
                    && Files.getLastModifiedTime(cls).toMillis() >= Files.getLastModifiedTime(f).toMillis()) {
                try {
                    return loadClassFiles(dir, blockId);
                } catch (Exception cacheErr) {
                    // 缓存不可用（内部类缺失/损坏）：回退到重新编译
                    CodeBlockMod.LOGGER.warn("[代码方块] 加载已缓存 .class 失败，回退重新编译：{}", cacheErr.getMessage());
                }
            }
            String src = Files.readString(f);
            InGameJavaCompiler.Result r = InGameJavaCompiler.compile(src);
            if (!r.ok) throw new RuntimeException(r.error);
            // 把编译产物落盘，供后续「检测到更改/手动运行」直接加载，避免每次都重编译
            try {
                for (Map.Entry<String, byte[]> e : r.classes.entrySet()) {
                    String fname = e.getKey().replace('.', '/') + ".class";
                    Path out = dir.resolve(fname);
                    Files.createDirectories(out.getParent());
                    Files.write(out, e.getValue());
                }
            } catch (IOException writeErr) {
                CodeBlockMod.LOGGER.warn("[代码方块] 编译成功但 .class 落盘失败（下次仍会重编译）：{}", writeErr.getMessage());
            }
            CodeClassLoader cl = new CodeClassLoader(r.classes);
            for (Map.Entry<String, byte[]> e : r.classes.entrySet()) {
                Class<?> c = cl.loadDefined(e.getKey());
                if (CodeBlockProgram.class.isAssignableFrom(c)) {
                    return (CodeBlockProgram) c.getDeclaredConstructor().newInstance();
                }
            }
            throw new RuntimeException("编译产物中未找到实现 CodeBlockProgram 的类。");
        } else if (name.endsWith(".class")) {
            return loadClassFiles(f.getParent(), blockId);
        } else {
            String src = Files.readString(f);
            return Dsl.compile(src);
        }
    }

    /** 加载某方块所有 CB_<id>*.class（含内部类 $1/$2...）为可执行的 CodeBlockProgram。 */
    private static CodeBlockProgram loadClassFiles(Path dir, String blockId) throws Exception {
        Map<String, byte[]> all = new LinkedHashMap<>();
        try (Stream<Path> stream = Files.list(dir)) {
            stream.filter(p -> {
                String fn = p.getFileName().toString();
                return fn.startsWith("CB_" + blockId) && fn.endsWith(".class");
            }).forEach(p -> {
                try {
                    String cn = p.getFileName().toString();
                    cn = cn.substring(0, cn.length() - 6); // 去掉 ".class"
                    all.put(cn, Files.readAllBytes(p));
                } catch (IOException ignored) {
                }
            });
        }
        if (all.isEmpty()) throw new RuntimeException("未找到 CB_" + blockId + " 的编译产物 .class");
        CodeClassLoader cl = new CodeClassLoader(all);
        for (String key : all.keySet()) {
            Class<?> c = cl.loadDefined(key);
            if (CodeBlockProgram.class.isAssignableFrom(c)) {
                return (CodeBlockProgram) c.getDeclaredConstructor().newInstance();
            }
        }
        throw new RuntimeException("编译产物中未找到实现 CodeBlockProgram 的类。");
    }
}
