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
import codeblockmod.util.CodeBlockPaths;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * 世界加载时，把"已启用的数据包"中 data/<ns>/codeblocks/ 下的 CB_* 程序文件
 * 复制到 config/codeblock/programs/，让代码方块能按 id 绑定（最佳努力，失败不崩）。
 * 注意：数据包只携带"程序"，执行引擎仍是本模组 jar（原版数据包不能跑 Java）。
 */
public final class DataPackSync {
    private DataPackSync() {
    }

    public static void sync(MinecraftServer server) {
        Path programs = CodeBlockPaths.programsDir();
        Path global = FabricLoader.getInstance().getGameDir().resolve("datapacks");
        Path world = FabricLoader.getInstance().getGameDir().resolve("saves")
                .resolve(server.getWorldData().getLevelName()).resolve("datapacks");
        int copied = 0;
        copied += scanDir(global, programs);
        copied += scanDir(world, programs);
        if (copied > 0) CodeBlockMod.LOGGER.info("[CodeBlock] 已从数据包复制 {} 个程序文件到 {}", copied, programs);
    }

    private static int scanDir(Path datapacksDir, Path programs) {
        if (!Files.isDirectory(datapacksDir)) return 0;
        int n = 0;
        List<Path> dirs = new ArrayList<>();
        List<Path> zips = new ArrayList<>();
        try (Stream<Path> packs = Files.list(datapacksDir)) {
            packs.forEach(p -> {
                if (Files.isDirectory(p)) dirs.add(p);
                else if (p.toString().endsWith(".zip")) zips.add(p);
            });
            for (Path d : dirs) n += collect(d, programs);
            for (Path z : zips) n += collectZip(z, programs);
        } catch (IOException e) {
            CodeBlockMod.LOGGER.warn("[CodeBlock] 扫描数据包失败: {}", e.getMessage());
        }
        return n;
    }

    private static boolean wanted(Path p) {
        String s = p.toString().replace('\\', '/');
        return s.contains("/codeblocks/")
                && (s.endsWith(".class") || s.endsWith(".java") || s.endsWith(".codescript"));
    }

    private static int collect(Path packDir, Path programs) {
        int n = 0;
        Path data = packDir.resolve("data");
        if (!Files.isDirectory(data)) return 0;
        try (Stream<Path> ns = Files.walk(data)) {
            List<Path> hits = new ArrayList<>();
            ns.filter(DataPackSync::wanted).forEach(hits::add);
            for (Path p : hits) {
                try {
                    Files.copy(p, programs.resolve(p.getFileName().toString()), StandardCopyOption.REPLACE_EXISTING);
                    n++;
                } catch (IOException ignored) {
                }
            }
        } catch (IOException ignored) {
        }
        return n;
    }

    private static int collectZip(Path zip, Path programs) {
        int n = 0;
        try (var fs = FileSystems.newFileSystem(zip, (ClassLoader) null)) {
            Path data = fs.getPath("data");
            try (Stream<Path> ns = Files.walk(data)) {
                List<Path> hits = new ArrayList<>();
                ns.filter(DataPackSync::wanted).forEach(hits::add);
                for (Path p : hits) {
                    try (InputStream in = Files.newInputStream(p)) {
                        Files.copy(in, programs.resolve(p.getFileName().toString()), StandardCopyOption.REPLACE_EXISTING);
                        n++;
                    } catch (IOException ignored) {
                    }
                }
            }
        } catch (IOException ignored) {
        }
        return n;
    }
}
