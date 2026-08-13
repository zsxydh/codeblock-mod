package codeblockmod.loader;

import java.util.Map;

/**
 * 自定义类加载器：只加载我们提供的字节码 map（来自 .class 文件或运行时编译产物）。
 * 父加载器设为模组类加载器；不提供任意系统类的查找入口，避免加载错类/系统类。
 */
public class CodeClassLoader extends ClassLoader {
    private final Map<String, byte[]> classes;

    public CodeClassLoader(Map<String, byte[]> classes) {
        super(CodeClassLoader.class.getClassLoader());
        this.classes = classes;
    }

    @Override
    protected Class<?> findClass(String name) throws ClassNotFoundException {
        byte[] bytes = classes.get(name);
        if (bytes == null) throw new ClassNotFoundException(name);
        return defineClass(name, bytes, 0, bytes.length);
    }

    public Class<?> loadDefined(String name) throws ClassNotFoundException {
        return findClass(name);
    }
}
