package codeblockmod.loader;

import codeblockmod.api.CodeBlockProgram;
import codeblockmod.dsl.Dsl;
import codeblockmod.util.CodeBlockPaths;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * 把一个代码方块（按 blockId）解析成可执行的 CodeBlockProgram。
 * 文件优先级：CB_<id>.java（编译） > CB_<id>.class（加载） > CB_<id>.codescript（DSL） > 内置示例。
 * 约定：外部 .class 必须是顶层 public class，类名正好等于 CB_<id>（与文件、随机编号三者一致）。
 */
public final class ProgramLoader {
    private static final String DEFAULT_SRC = "cout(0, cin(0) + 1);";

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
        if (f == null) return Dsl.compile(DEFAULT_SRC);
        String name = f.getFileName().toString();
        if (name.endsWith(".java")) {
            String src = Files.readString(f);
            InGameJavaCompiler.Result r = InGameJavaCompiler.compile(src);
            if (!r.ok) throw new RuntimeException(r.error);
            CodeClassLoader cl = new CodeClassLoader(r.classes);
            for (Map.Entry<String, byte[]> e : r.classes.entrySet()) {
                Class<?> c = cl.loadDefined(e.getKey());
                if (CodeBlockProgram.class.isAssignableFrom(c)) {
                    return (CodeBlockProgram) c.getDeclaredConstructor().newInstance();
                }
            }
            throw new RuntimeException("编译产物中未找到实现 CodeBlockProgram 的类。");
        } else if (name.endsWith(".class")) {
            byte[] bytes = Files.readAllBytes(f);
            String className = "CB_" + blockId;
            CodeClassLoader cl = new CodeClassLoader(Map.of(className, bytes));
            Class<?> c = cl.loadDefined(className);
            if (!CodeBlockProgram.class.isAssignableFrom(c))
                throw new RuntimeException("类 " + className + " 未实现 CodeBlockProgram。");
            return (CodeBlockProgram) c.getDeclaredConstructor().newInstance();
        } else {
            String src = Files.readString(f);
            return Dsl.compile(src);
        }
    }
}
