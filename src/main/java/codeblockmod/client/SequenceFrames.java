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

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 序列帧解码器：后台线程解码 PNG，按需缓存有限帧，避免一次性解压整段序列。
 * 支持两种时间轴：
 *  - 普通序列：目录内所有 png 按文件名排序，播放节奏 fps/step；
 *  - 关键帧序列：目录内 metadata.json（步号 → 文件名），按 fps 逐步推进。
 */
public final class SequenceFrames {

    /** 解码结果：ARGB 像素（行 0=图像顶部）。 */
    public static final class Frame {
        public final int[] argb;
        public final int width, height;
        public final int index;
        Frame(int[] argb, int w, int h, int index) {
            this.argb = argb; this.width = w; this.height = h; this.index = index;
        }
    }

    private static final int MAX_CACHE = 8;
    private static final int MAX_DECODE_W = 960;

    public final File dir;
    public final float fps;
    public final int step;
    public final boolean loop;
    public final boolean keyframe;
    private final List<String> timeline = new ArrayList<>();
    private final Map<Integer, Frame> cache = new LinkedHashMap<>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Integer, Frame> e) {
            return size() > MAX_CACHE;
        }
    };
    private final ExecutorService worker;
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private volatile long startNs = System.nanoTime();
    private volatile int lastIndex = -1;
    private volatile Frame lastFrame = null;

    public SequenceFrames(File dir, float fps, int step, boolean loop) {
        this.dir = dir;
        this.fps = fps <= 0 ? 30f : fps;
        this.step = Math.max(1, step);
        this.loop = loop;
        this.keyframe = buildTimeline();
        this.worker = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "CodeBlock-Seq-" + dir.getName());
            t.setDaemon(true);
            return t;
        });
    }

    private boolean buildTimeline() {
        File meta = new File(dir, "metadata.json");
        if (meta.isFile()) {
            try {
                String json = new String(Files.readAllBytes(meta.toPath()), StandardCharsets.UTF_8);
                // 轻量解析：{"0":"a.png","1":"b.png"}，避免引入额外依赖
                int i = 0;
                while (i < json.length()) {
                    int q1 = json.indexOf('"', i);
                    if (q1 < 0) break;
                    int q2 = json.indexOf('"', q1 + 1);
                    if (q2 < 0) break;
                    String key = json.substring(q1 + 1, q2);
                    int colon = json.indexOf(':', q2);
                    int q3 = json.indexOf('"', colon + 1);
                    if (colon < 0 || q3 < 0) break;
                    int q4 = json.indexOf('"', q3 + 1);
                    if (q4 < 0) break;
                    String val = json.substring(q3 + 1, q4);
                    if (key.matches("\\d+")) timeline.add(val);
                    i = q4 + 1;
                }
            } catch (Throwable ignored) {
                timeline.clear();
            }
            if (!timeline.isEmpty()) return true;
        }
        File[] files = dir.listFiles(f -> f.isFile() && f.getName().toLowerCase().endsWith(".png"));
        if (files != null) {
            Arrays.sort(files, Comparator.comparing(File::getName));
            for (File f : files) timeline.add(f.getName());
        }
        return false;
    }

    public int size() { return timeline.size(); }

    public void restart() {
        startNs = System.nanoTime();
        lastIndex = -1;
    }

    /** 当前步号（按已播放时间计算）。 */
    public int indexAt(long elapsedMs) {
        if (timeline.isEmpty()) return -1;
        long expected = (long) (elapsedMs / 1000.0 * fps);
        int idx = keyframe ? (int) expected : (int) (expected / step);
        if (idx >= timeline.size()) {
            if (loop) idx %= timeline.size();
            else idx = timeline.size() - 1;
        }
        return Math.max(0, idx);
    }

    public long elapsedMs() { return (System.nanoTime() - startNs) / 1_000_000L; }

    /** 当前帧（不阻塞：未解码则返回上一帧并排队解码）。 */
    public Frame current() {
        int idx = indexAt(elapsedMs());
        if (idx < 0) return null;
        lastIndex = idx;
        Frame f;
        synchronized (cache) { f = cache.get(idx); }
        if (f != null) {
            lastFrame = f;
            prefetch(idx);
            return f;
        }
        queue(idx);
        prefetch(idx);
        return lastFrame;
    }

    private void prefetch(int idx) {
        for (int k = 1; k <= 2; k++) {
            int n = idx + k;
            if (n >= timeline.size()) {
                if (!loop) break;
                n %= timeline.size();
            }
            synchronized (cache) { if (cache.containsKey(n)) continue; }
            queue(n);
        }
    }

    /** 预解码前 count 帧（显示前调用可避免首帧空白）。 */
    public void preload(int count) {
        for (int i = 0; i < Math.min(count, timeline.size()); i++) queue(i);
    }

    private void queue(int idx) {
        if (closed.get() || idx < 0 || idx >= timeline.size()) return;
        synchronized (pending) {
            if (!pending.add(idx)) return;
        }
        try {
            worker.submit(() -> {
                try {
                    decode(idx);
                } finally {
                    synchronized (pending) { pending.remove(idx); }
                }
            });
        } catch (Throwable ignored) {
            synchronized (pending) { pending.remove(idx); }
        }
    }

    private final java.util.Set<Integer> pending = new java.util.HashSet<>();

    private void decode(int idx) {
        if (closed.get()) return;
        synchronized (cache) { if (cache.containsKey(idx)) return; }
        File f = new File(dir, timeline.get(idx));
        if (!f.isFile()) return;
        try {
            BufferedImage src = ImageIO.read(f);
            if (src == null) return;
            int w = src.getWidth(), h = src.getHeight();
            if (w > MAX_DECODE_W) {
                h = Math.max(1, (int) Math.round(h * (MAX_DECODE_W / (double) w)));
                w = MAX_DECODE_W;
            }
            BufferedImage dst = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = dst.createGraphics();
            try {
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(src, 0, 0, w, h, null);
            } finally {
                g.dispose();
            }
            int[] argb = dst.getRGB(0, 0, w, h, null, 0, w);
            Frame frame = new Frame(argb, w, h, idx);
            synchronized (cache) { cache.put(idx, frame); }
            if (idx == lastIndex) lastFrame = frame;
        } catch (Throwable ignored) {
            // 单帧解码失败：跳过，下次访问重试
        }
    }

    public void close() {
        if (!closed.compareAndSet(false, true)) return;
        worker.shutdownNow();
        synchronized (cache) { cache.clear(); }
    }
}
