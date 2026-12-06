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

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.lwjgl.glfw.GLFW;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * 编排播放器：读取运行时 JSON，按音频时钟执行时间轴动作，
 * 驱动 SecondWindowManager 的窗口创建/显隐/移动/缩放/换内容/动画。
 */
public final class TimelinePlayer {

    private static volatile TimelinePlayer active;

    private static final class Cue {
        long t;
        JsonArray ops;
    }

    private static final class Delayed {
        long dueNs;
        Runnable run;
    }

    private final JsonObject root;
    private final List<Cue> cues = new ArrayList<>();
    private final List<Delayed> delayed = new ArrayList<>();
    private final Map<String, WindowCanvas> canvases = new HashMap<>();
    private final List<String> createdIds = new ArrayList<>();
    private final Map<String, int[]> winSize = new HashMap<>(); // 实际屏幕尺寸
    private final Map<String, JsonArray> winPos = new HashMap<>();
    private final Map<String, String> idMap = new HashMap<>();  // JSON 里的 id → 本次运行的唯一窗口 id
    private static int generation = 0;
    private final String runPrefix;
    private long audioOffsetMs = 0L;
    private final int screenW, screenH, offX, offY;
    private final double scale;
    private ClientAudio audio;
    private long startNs;
    private volatile boolean running = true;
    private int nextCue = 0;
    private long lastMs = 0L;

    private long wallMs() { return (System.nanoTime() - startNs) / 1_000_000L; }

    private TimelinePlayer(JsonObject root) {
        this.root = root;
        this.runPrefix = "orch" + (++generation) + "_";
        int[] wx = new int[1], wy = new int[1], ww = new int[1], wh = new int[1];
        long mon = GLFW.glfwGetPrimaryMonitor();
        if (mon != 0L) {
            GLFW.glfwGetMonitorWorkarea(mon, wx, wy, ww, wh);
        }
        this.screenW = ww[0] > 0 ? ww[0] : 1920;
        this.screenH = wh[0] > 0 ? wh[0] : 1080;
        this.offX = wx[0];
        this.offY = wy[0];
        double designW = 1920, designH = 1080;
        if (root.has("canvas")) {
            JsonArray c = root.getAsJsonArray("canvas");
            if (c.size() >= 2) { designW = c.get(0).getAsDouble(); designH = c.get(1).getAsDouble(); }
        }
        this.scale = Math.min(screenW / designW, screenH / designH);
        buildCues();
    }

    // ================= 生命周期 =================

    public static boolean start(File jsonFile) {
        stop();
        try {
            String txt = new String(Files.readAllBytes(jsonFile.toPath()), StandardCharsets.UTF_8);
            JsonObject root = JsonParser.parseString(txt).getAsJsonObject();
            TimelinePlayer p = new TimelinePlayer(root);
            p.begin();
            active = p;
            System.out.println("[CodeBlockMod] 编排开始: " + jsonFile.getName()
                    + "（窗口 " + p.winSize.size() + "，cue " + p.cues.size() + "）");
            return true;
        } catch (Throwable t) {
            System.out.println("[CodeBlockMod] 编排加载失败: " + t);
            return false;
        }
    }

    public static void stop() {
        TimelinePlayer p = active;
        active = null;
        if (p != null) p.end();
    }

    public static boolean isRunning() { return active != null; }

    /** 每渲染帧调用（由 SecondWindowManager.tickFrame 驱动）。 */
    public static void tick() {
        TimelinePlayer p = active;
        if (p != null) p.onTick();
    }

    private void begin() {
        SecondWindowManager sm = SecondWindowManager.getInstance();
        JsonArray wins = root.has("windows") ? root.getAsJsonArray("windows") : new JsonArray();
        for (JsonElement el : wins) {
            JsonObject w = el.getAsJsonObject();
            String id = str(w, "id", "");
            if (id.isEmpty()) continue;
            int[] sz = sizeOf(w, 450, 300);
            int[] xy = resolvePos(w.has("pos") ? w.getAsJsonArray("pos") : null, sz[0], sz[1]);
            boolean closable = bool(w, "closable", true);
            String wid = sm.requestCreateHidden(runPrefix + id, sz[0], sz[1], xy[0], xy[1], closable, false, false, false);
            if (wid == null || wid.isEmpty()) continue;
            idMap.put(id, wid);
            createdIds.add(wid);
            winSize.put(wid, sz);
            sm.setWindowAutoSize(wid, false); // 编排窗口尺寸由时间轴决定，不跟随图片/视频
            if (w.has("pos")) winPos.put(wid, w.getAsJsonArray("pos"));
            sm.setWindowTitle(wid, str(w, "title", id));
            if (w.has("bg")) {
                int[] c = color(w.get("bg"), 255, 255, 255, 255);
                sm.setBackgroundColor(wid, c[0] / 255f, c[1] / 255f, c[2] / 255f, c[3] / 255f);
            }
            if (str(w, "layer", "").equals("top")) sm.raiseWindow(wid);
            JsonObject src = w.has("source") ? w.getAsJsonObject("source") : null;
            if (src != null) applyInitialSource(sm, wid, src);
        }
        startNs = System.nanoTime();
        String af = str(root, "audio", "");
        if (!af.isEmpty()) {
            File f = resolveMedia(af);
            if (f.isFile()) audio = ClientAudio.play("timeline", f, 1.0f);
        }
    }

    private void end() {
        running = false;
        ClientAudio.stopAll();
        SecondWindowManager sm = SecondWindowManager.getInstance();
        for (String id : createdIds) sm.closeWindow(id);
        createdIds.clear();
    }

    private void applyInitialSource(SecondWindowManager sm, String id, JsonObject src) {
        String type = str(src, "type", "");
        switch (type) {
            case "sequence":
                sm.setWindowSequence(id, str(src, "dir", ""), flt(src, "fps", 30), intv(src, "step", 1), bool(src, "loop", true));
                break;
            case "picture":
                sm.setWindowPicture(id, str(src, "file", ""));
                break;
            case "video":
                sm.setWindowVideo(id, str(src, "file", ""), bool(src, "loop", true));
                break;
            default:
                break;
        }
    }

    // ================= 时间轴 =================

    private void buildCues() {
        JsonArray arr = root.has("cues") ? root.getAsJsonArray("cues") : new JsonArray();
        for (JsonElement el : arr) {
            JsonObject c = el.getAsJsonObject();
            Cue cue = new Cue();
            cue.t = (long) num(c, "t", 0);
            cue.ops = c.has("do") ? c.getAsJsonArray("do") : new JsonArray();
            cues.add(cue);
        }
        cues.sort(Comparator.comparingLong(a -> a.t));
    }

    private void onTick() {
        if (!running) return;
        long ms = (audio != null && !audio.isFinished())
                ? audioOffsetMs + audio.positionMs()
                : wallMs();
        if (ms < lastMs) ms = lastMs; // 换曲/回落时不倒退
        lastMs = ms;
        while (nextCue < cues.size() && cues.get(nextCue).t <= ms) {
            Cue c = cues.get(nextCue++);
            for (JsonElement el : c.ops) {
                try {
                    exec(el.getAsJsonObject());
                } catch (Throwable t) {
                    System.out.println("[CodeBlockMod] 编排动作失败: " + t);
                }
            }
        }
        long now = System.nanoTime();
        List<Delayed> due = new ArrayList<>();
        for (Iterator<Delayed> it = delayed.iterator(); it.hasNext(); ) {
            Delayed d = it.next();
            if (d.dueNs <= now) {
                it.remove();
                due.add(d);
            }
        }
        // 先摘出到期项再执行：回调里可能继续 later()，不能在遍历中修改同一列表
        for (Delayed d : due) {
            try { d.run.run(); } catch (Throwable ignored) { }
        }
    }

    private void later(long ms, Runnable r) {
        Delayed d = new Delayed();
        d.dueNs = System.nanoTime() + Math.max(0, ms) * 1_000_000L;
        d.run = r;
        delayed.add(d);
    }

    // ================= 动作 =================

    private void exec(JsonObject o) {
        SecondWindowManager sm = SecondWindowManager.getInstance();
        String op = str(o, "op", "");
        String w = winOf(o);
        switch (op) {
            case "show": {
                int dur = 120;
                double from = 0.94;
                JsonObject tr = o.has("transition") && o.get("transition").isJsonObject() ? o.getAsJsonObject("transition") : null;
                if (tr != null) {
                    dur = intv(tr, "dur", dur);
                    from = num(tr, "from", from);
                }
                sm.setWindowVisible(w, true);
                if (dur > 0) {
                    if (from > 0 && from < 1) {
                        sm.animateWindowEnter(w, from, dur, 1);
                    } else {
                        sm.setWindowOpacity(w, 0);
                        sm.fadeWindow(w, 1, dur, 1);
                    }
                } else {
                    sm.setWindowOpacity(w, 1);
                }
                break;
            }
            case "hide": {
                int dur = 100;
                JsonObject tr = o.has("transition") && o.get("transition").isJsonObject() ? o.getAsJsonObject("transition") : null;
                if (tr != null) dur = intv(tr, "dur", dur);
                if (dur > 0) {
                    sm.fadeWindow(w, 0, dur, 2);
                    later(dur, () -> sm.setWindowVisible(w, false));
                } else {
                    sm.setWindowVisible(w, false);
                }
                break;
            }
            case "move": {
                int[] sz = winSize.getOrDefault(w, new int[]{450, 300});
                int[] xy = resolvePos(o.getAsJsonArray("pos"), sz[0], sz[1]);
                sm.animateWindowMove(w, xy[0], xy[1], intv(o, "dur", 200), easeOf(str(o, "ease", "outCubic")));
                break;
            }
            case "resize": {
                int[] sz = sizeOf(o, 450, 300);
                boolean center = !str(o, "anchor", "leftTop").equals("leftTop");
                int dur = intv(o, "dur", 200);
                int ease = easeOf(str(o, "ease", "outCubic"));
                sm.animateWindowSize(w, sz[0], sz[1], dur, ease, center);
                winSize.put(w, sz);
                break;
            }
            case "seq":
                sm.setWindowSequence(w, str(o, "dir", ""), flt(o, "fps", 30), intv(o, "step", 1), bool(o, "loop", true));
                sm.restartWindowSequence(w);
                break;
            case "keyframe":
                sm.setWindowSequence(w, str(o, "dir", ""), flt(o, "fps", 30), 1, bool(o, "loop", false));
                sm.restartWindowSequence(w);
                break;
            case "seqStop":
                sm.stopWindowSequence(w);
                break;
            case "picture":
                sm.setWindowPicture(w, str(o, "file", ""));
                break;
            case "video":
                sm.setWindowVideo(w, str(o, "file", ""), bool(o, "loop", true));
                break;
            case "text":
                applyText(sm, w, o);
                break;
            case "deco":
                applyDeco(sm, w, o);
                break;
            case "bg": {
                int[] c = color(o.get("color"), 255, 255, 255, 255);
                sm.setBackgroundColor(w, c[0] / 255f, c[1] / 255f, c[2] / 255f, c[3] / 255f);
                break;
            }
            case "preload":
                sm.prepareWindowSequence(w, str(o, "dir", ""), flt(o, "fps", 30), intv(o, "step", 1), bool(o, "loop", true));
                break;
            case "unload":
                sm.stopWindowSequence(w);
                break;
            case "shake":
                sm.setWindowShake(w, bool(o, "on", true), intv(o, "amp", 1), intv(o, "interval", 33));
                break;
            case "rotate":
                sm.setWindowContentRotation(w, flt(o, "degPerSec", 0));
                break;
            case "raise":
                sm.raiseWindow(w);
                break;
            case "close":
                sm.closeWindow(w);
                break;
            case "zoomImage": {
                String file = str(o, "file", "");
                sm.setWindowPicture(w, file);
                int[] sz = sizeOf(o, 450, 300);
                int zoomDur = intv(o, "zoomDur", 4000);
                int fadeIn = intv(o, "fadeIn", 1000);
                int out = intv(o, "out", 2000);
                sm.resizeWindow(w, sz[0], sz[1]);
                winSize.put(w, sz);
                sm.setWindowVisible(w, true);
                sm.animateWindowZoomIn(w, 0.25, zoomDur, fadeIn, 1);
                later(out, () -> {
                    sm.fadeWindow(w, 0, 600, 2);
                    later(600, () -> sm.setWindowVisible(w, false));
                });
                break;
            }
            case "audio": {
                File f = resolveMedia(str(o, "file", ""));
                if (f.isFile()) {
                    audioOffsetMs = wallMs();
                    audio = ClientAudio.play("timeline", f, flt(o, "volume", 1.0f));
                }
                break;
            }
            case "audioStop":
                ClientAudio.stop("timeline");
                audio = null;
                audioOffsetMs = wallMs();
                break;
            default:
                break;
        }
    }

    private String winOf(JsonObject o) {
        String raw = str(o, "w", "");
        if (raw.isEmpty()) return "";
        return idMap.getOrDefault(raw, runPrefix + raw);
    }

    private void applyText(SecondWindowManager sm, String w, JsonObject o) {
        WindowCanvas cv = canvases.computeIfAbsent(w, k -> new WindowCanvas());
        cv.texts.clear();
        String font = fontPath(str(o, "font", ""));
        int[] cc = color(o.get("color"), 71, 71, 71, 255);
        int color = (cc[3] << 24) | (cc[0] << 16) | (cc[1] << 8) | cc[2];
        int align = alignOf(str(o, "align", "left"));
        float spacing = flt(o, "spacing", 0) * (float) scale;
        float x = flt(o, "x", 0) * (float) scale;
        float y = flt(o, "y", 0) * (float) scale;
        int size = Math.max(8, (int) Math.round(intv(o, "size", 64) * scale));
        synchronized (cv) {
        cv.texts.clear();
        if (o.has("rich")) {
            JsonArray rich = o.getAsJsonArray("rich");
            int totalW = 0;
            for (JsonElement el : rich) {
                JsonArray seg = el.getAsJsonArray();
                int s = Math.max(8, (int) Math.round(seg.get(0).getAsInt() * scale));
                String t = seg.get(1).getAsString();
                totalW += WindowCanvas.measureWidth(t, s, font, spacing);
            }
            float cx = x;
            if (align == 1) cx = x - totalW / 2f;
            else if (align == 2) cx = x - totalW;
            for (JsonElement el : rich) {
                JsonArray seg = el.getAsJsonArray();
                int s = Math.max(8, (int) Math.round(seg.get(0).getAsInt() * scale));
                String t = seg.get(1).getAsString();
                int c = seg.size() > 2 ? parseHex(seg.get(2).getAsString(), color) : color;
                WindowCanvas.Text tx = new WindowCanvas.Text();
                tx.text = t; tx.size = s; tx.color = c; tx.align = 0;
                tx.x = cx; tx.y = y; tx.spacing = spacing; tx.fontPath = font;
                cv.texts.add(tx);
                cx += WindowCanvas.measureWidth(t, s, font, spacing);
            }
        } else {
            WindowCanvas.Text tx = new WindowCanvas.Text();
            tx.text = str(o, "text", "");
            tx.size = size;
            tx.color = color;
            tx.align = align;
            tx.x = align == 0 ? x : (align == 1 ? x : x);
            tx.y = y;
            tx.spacing = spacing;
            tx.fontPath = font;
            tx.alpha = 255;
            cv.texts.add(tx);
        }
        }
        sm.setWindowCanvas(w, cv);
    }

    private void applyDeco(SecondWindowManager sm, String w, JsonObject o) {
        WindowCanvas cv = canvases.computeIfAbsent(w, k -> new WindowCanvas());
        synchronized (cv) {
        cv.shapes.clear();
        JsonArray arr = o.has("decos") ? o.getAsJsonArray("decos") : new JsonArray();
        if (!o.has("decos")) arr.add(o);
        for (JsonElement el : arr) {
            JsonObject d = el.getAsJsonObject();
            WindowCanvas.Shape s = new WindowCanvas.Shape();
            String shape = str(d, "shape", "circle");
            s.type = "circle".equals(shape) ? 0 : ("triangle".equals(shape) ? 1 : ("line".equals(shape) ? 3 : 2));
            JsonArray at = d.has("at") ? d.getAsJsonArray("at") : null;
            if (at != null && at.size() >= 2) {
                s.x = (float) (at.get(0).getAsFloat() * scale);
                s.y = (float) (at.get(1).getAsFloat() * scale);
            }
            if (d.has("to")) {
                JsonArray to = d.getAsJsonArray("to");
                if (to.size() >= 2) {
                    s.x2 = (float) (to.get(0).getAsFloat() * scale);
                    s.y2 = (float) (to.get(1).getAsFloat() * scale);
                }
            }
            s.size = (float) (flt(d, "size", 100) * scale);
            s.rotDeg = flt(d, "rot", 0);
            int[] c = color(d.get("color"), 71, 71, 71, 255);
            s.color = (c[0] << 16) | (c[1] << 8) | c[2];
            s.alpha = c[3];
            s.jitter = intv(d, "jitter", 0);
            s.jitterMs = intv(d, "jitterMs", 1000);
            s.stroke = Math.round(intv(d, "stroke", 0) * (float) scale);
            cv.shapes.add(s);
        }
        }
        sm.setWindowCanvas(w, cv);
    }

    // ================= 工具 =================

    private int[] sizeOf(JsonObject o, int dw, int dh) {
        int w = dw, h = dh;
        if (o.has("size")) {
            JsonArray s = o.getAsJsonArray("size");
            if (s.size() >= 2) { w = s.get(0).getAsInt(); h = s.get(1).getAsInt(); }
        }
        if (o.has("w") && o.get("w").isJsonPrimitive() && o.get("w").getAsJsonPrimitive().isNumber()) {
            w = o.get("w").getAsInt();
        }
        if (o.has("h") && o.get("h").isJsonPrimitive() && o.get("h").getAsJsonPrimitive().isNumber()) {
            h = o.get("h").getAsInt();
        }
        return new int[]{Math.max(32, (int) Math.round(w * scale)), Math.max(32, (int) Math.round(h * scale))};
    }

    /** pos 语法：["mid"] / ["gapL",160] / ["gapR",32,"mid"] / [x,y]。 */
    private int[] resolvePos(JsonArray pos, int pw, int ph) {
        int x = (screenW - pw) / 2, y = (screenH - ph) / 2;
        if (pos == null || pos.size() == 0) return new int[]{offX + x, offY + y};
        if (pos.get(0).isJsonPrimitive() && pos.get(0).getAsJsonPrimitive().isNumber()) {
            int dx = pos.get(0).getAsInt();
            int dy = pos.size() > 1 ? pos.get(1).getAsInt() : 0;
            return new int[]{offX + (int) Math.round(dx * scale), offY + (int) Math.round(dy * scale)};
        }
        int i = 0;
        if (i < pos.size() && pos.get(i).isJsonPrimitive() && pos.get(i).getAsJsonPrimitive().isString()) {
            String mode = pos.get(i).getAsString();
            i++;
            double val = 0;
            if (i < pos.size() && pos.get(i).isJsonPrimitive() && pos.get(i).getAsJsonPrimitive().isNumber()) {
                val = pos.get(i).getAsDouble();
                i++;
            }
            switch (mode) {
                case "gapL": x = (int) Math.round(val * scale); break;
                case "gapR": x = screenW - pw - (int) Math.round(val * scale); break;
                case "abs": x = (int) Math.round(val * scale); break;
                case "mid": default: x = (screenW - pw) / 2; break;
            }
        }
        if (i < pos.size() && pos.get(i).isJsonPrimitive() && pos.get(i).getAsJsonPrimitive().isString()) {
            String mode = pos.get(i).getAsString();
            i++;
            double val = 0;
            if (i < pos.size() && pos.get(i).isJsonPrimitive() && pos.get(i).getAsJsonPrimitive().isNumber()) {
                val = pos.get(i).getAsDouble();
            }
            switch (mode) {
                case "gapT": y = (int) Math.round(val * scale); break;
                case "gapB": y = screenH - ph - (int) Math.round(val * scale); break;
                case "abs": y = (int) Math.round(val * scale); break;
                case "mid": default: y = (screenH - ph) / 2; break;
            }
        }
        return new int[]{offX + x, offY + y};
    }

    private static int easeOf(String s) {
        switch (s) {
            case "linear": return 0;
            case "outCubic": return 1;
            case "inCubic": return 2;
            case "outQuad": return 3;
            default: return 1;
        }
    }

    private static int alignOf(String s) {
        if ("center".equals(s) || "mid".equals(s)) return 1;
        if ("right".equals(s)) return 2;
        return 0;
    }

    private static File resolveMedia(String name) {
        String t = name == null ? "" : name.trim();
        if (t.isEmpty()) return new File("");
        if (t.matches("^[A-Za-z]:[\\\\/].*") || t.startsWith("/") || t.startsWith("\\\\")) return new File(t);
        return codeblockmod.util.CodeBlockPaths.mediaDir().resolve(t).toFile();
    }

    private static String fontPath(String name) {
        String t = name == null ? "" : name.trim();
        if (t.isEmpty()) return "";
        if (t.matches("^[A-Za-z]:[\\\\/].*") || t.startsWith("/") || t.startsWith("\\\\")) return t;
        return codeblockmod.util.CodeBlockPaths.fontsDir().resolve(t).toString();
    }

    private static int parseHex(String s, int fallback) {
        try {
            String t = s.trim();
            if (t.startsWith("#")) t = t.substring(1);
            if (t.length() == 6) return 0xFF000000 | Integer.parseInt(t, 16);
            if (t.length() == 8) return (int) Long.parseLong(t, 16);
        } catch (Throwable ignored) {
        }
        return fallback;
    }

    /** 颜色：数组 [r,g,b,a] / "#RRGGBB" / 默认。 */
    private static int[] color(JsonElement el, int dr, int dg, int db, int da) {
        if (el == null) return new int[]{dr, dg, db, da};
        try {
            if (el.isJsonArray()) {
                JsonArray a = el.getAsJsonArray();
                return new int[]{
                        a.size() > 0 ? a.get(0).getAsInt() : dr,
                        a.size() > 1 ? a.get(1).getAsInt() : dg,
                        a.size() > 2 ? a.get(2).getAsInt() : db,
                        a.size() > 3 ? a.get(3).getAsInt() : da};
            }
            int v = parseHex(el.getAsString(), (da << 24) | (dr << 16) | (dg << 8) | db);
            return new int[]{(v >> 16) & 0xFF, (v >> 8) & 0xFF, v & 0xFF, (v >>> 24) & 0xFF};
        } catch (Throwable ignored) {
            return new int[]{dr, dg, db, da};
        }
    }

    private static String str(JsonObject o, String k, String def) {
        try { return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : def; } catch (Throwable t) { return def; }
    }

    private static int intv(JsonObject o, String k, int def) {
        try { return o.has(k) ? o.get(k).getAsInt() : def; } catch (Throwable t) { return def; }
    }

    private static float flt(JsonObject o, String k, float def) {
        try { return o.has(k) ? o.get(k).getAsFloat() : def; } catch (Throwable t) { return def; }
    }

    private static double num(JsonObject o, String k, double def) {
        try { return o.has(k) ? o.get(k).getAsDouble() : def; } catch (Throwable t) { return def; }
    }

    private static boolean bool(JsonObject o, String k, boolean def) {
        try { return o.has(k) ? o.get(k).getAsBoolean() : def; } catch (Throwable t) { return def; }
    }
}
