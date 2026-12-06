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

package codeblockmod.util;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.stream.Stream;

/**
 * 程序/媒体文件的目录约定。
 * - 单人模式：<存档>/res/program/（随存档走）
 * - 多人模式：<config>/codeblock/res/program/（固定位置，客户端传文件到此）
 * - res/media  ：存放媒体文件（mp3/wav/ogg 等），playAudio 从这里取
 * - res/icons  ：存放小窗口/任务栏分组图标（png/jpg 等），任务栏分组积木的相对路径从这里解析
 * - res/pictures：存放自定义图片（png/jpg 等，「显示图片」从这里取，窗口尺寸自动跟随图片分辨率）
 * - res/videos ：存放自定义视频（mp4/H.264，「播放视频」从这里取，JCodec 解码，窗口尺寸自动跟随视频分辨率）
 *
 * V3.42：解耦 FabricLoader——fallbackPath 由 mod 入口注入（各平台各自调 setFallbackPath），
 * 本类不再直接依赖 FabricLoader，可随核心模块跨平台/跨版本共享。
 */
public final class CodeBlockPaths {
    // 世界存档根目录（<saves>/<level>），由 CodeBlockMod 在世界加载时设置。
    private static volatile Path worldRoot = null;
    // 兜底路径：由 mod 入口注入（Fabric = config/codeblock，NeoForge = config/codeblock）。
    // 未注入时用工作目录 .codeblock（纯 Java 兜底，不依赖任何加载器 API）。
    private static volatile Path fallbackPath = null;
    /** 是否运行在多人服务端（无世界存档时启用 config 目录） */
    private static volatile boolean multiplayerMode = false;

    private CodeBlockPaths() {
    }

    /** V3.42：由 mod 入口调用，注入兜底路径（替代直接调 FabricLoader.getConfigDir()）。 */
    public static void setFallbackPath(Path path) {
        fallbackPath = (path == null) ? Path.of(".codeblock") : path;
    }

    /** 世界加载时由服务端生命周期事件调用：设置存档根目录并建好 res/program、res/media（顺带迁移旧程序）。 */
    public static void setWorldRoot(Path root) {
        worldRoot = root;
        multiplayerMode = false;
        try {
            Files.createDirectories(programsDir());
        } catch (Exception ignored) {
        }
        try {
            Files.createDirectories(mediaDir());
        } catch (Exception ignored) {
        }
        try {
            Files.createDirectories(iconsDir());
        } catch (Exception ignored) {
        }
        try {
            Files.createDirectories(picturesDir());
        } catch (Exception ignored) {
        }
        try {
            Files.createDirectories(videosDir());
        } catch (Exception ignored) {
        }
        try {
            Files.createDirectories(sequencesDir());
        } catch (Exception ignored) {
        }
        try {
            Files.createDirectories(fontsDir());
        } catch (Exception ignored) {
        }
        migrateOldPrograms();
    }

    /** 多人服启动时调用：切换到 config 目录作为固定路径。 */
    public static void setMultiplayerMode() {
        worldRoot = null;
        multiplayerMode = true;
        try {
            Files.createDirectories(programsDir());
        } catch (Exception ignored) {
        }
        try {
            Files.createDirectories(mediaDir());
        } catch (Exception ignored) {
        }
        try {
            Files.createDirectories(iconsDir());
        } catch (Exception ignored) {
        }
        try {
            Files.createDirectories(picturesDir());
        } catch (Exception ignored) {
        }
        try {
            Files.createDirectories(videosDir());
        } catch (Exception ignored) {
        }
        try {
            Files.createDirectories(sequencesDir());
        } catch (Exception ignored) {
        }
        try {
            Files.createDirectories(fontsDir());
        } catch (Exception ignored) {
        }
        migrateOldPrograms();
    }

    private static Path fallback() {
        return fallbackPath != null ? fallbackPath : Path.of(".codeblock");
    }

    private static Path root() {
        if (multiplayerMode) return fallback();
        return worldRoot != null ? worldRoot : fallback();
    }

    /** 程序目录：<存档>/res/program（CB_<id>.java / .class / .codescript / .blocks） */
    public static Path programsDir() {
        return root().resolve("res").resolve("program");
    }

    /** 媒体目录：<存档>/res/media（mp3/wav/ogg 等，playAudio 从这里取） */
    public static Path mediaDir() {
        return root().resolve("res").resolve("media");
    }

    /** V3.37 图标目录：<存档>/res/icons（png/jpg 等，任务栏分组相对路径从这里解析；与 program/media 同级） */
    public static Path iconsDir() {
        return root().resolve("res").resolve("icons");
    }

    /** V3.41 图片目录：<存档>/res/pictures（png/jpg/gif/bmp，「显示图片」相对路径从这里解析） */
    public static Path picturesDir() {
        return root().resolve("res").resolve("pictures");
    }

    /** V3.41 视频目录：<存档>/res/videos（mp4/H.264，「播放视频」相对路径从这里解析） */
    public static Path videosDir() {
        return root().resolve("res").resolve("videos");
    }

    /** 序列帧目录：<存档>/res/sequences（每组一个子目录，可带 metadata.json 关键帧表） */
    public static Path sequencesDir() {
        return root().resolve("res").resolve("sequences");
    }

    /** 字体目录：<存档>/res/fonts（编排装饰层自定义字体 ttf/otf） */
    public static Path fontsDir() {
        return root().resolve("res").resolve("fonts");
    }

    /** 仅放 .class（路径 B，外部 IDE 编译产物） */
    public static Path classesDir() {
        return root().resolve("res").resolve("classes");
    }

    /** 仅放 DSL 源 */
    public static Path scriptsDir() {
        return root().resolve("res").resolve("scripts");
    }

    /**
     * 首次把旧 config/codeblock/programs 下的程序挪到新世界 res/program。
     * 同名的以新位置为准（不覆盖），不删除旧文件，安全幂等。
     */
    private static void migrateOldPrograms() {
        Path old = fallback().resolve("programs");
        if (!Files.isDirectory(old)) return;
        Path target = programsDir();
        try (Stream<Path> s = Files.list(old)) {
            s.forEach(p -> {
                String name = p.getFileName().toString();
                if (!name.startsWith("CB_")) return;
                Path dest = target.resolve(name);
                if (Files.exists(dest)) return; // 新位置已有，保留新的
                try {
                    Files.move(p, dest, StandardCopyOption.REPLACE_EXISTING);
                } catch (Exception ignore) {
                }
            });
        } catch (Exception ignored) {
        }
    }
}
