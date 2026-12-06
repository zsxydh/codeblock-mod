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

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * 窗口装饰层：用 AWT 画文字与图形（自定义字体、混排字号、字距、三角/圆/方/线、旋转、抖动），
 * 生成一张透明 ARGB 画布，再由 SecondWindowManager 上传成纹理贴到窗口上。
 */
public final class WindowCanvas {

    public static final class Text {
        public String text = "";
        public int size = 64;
        public int color = 0xFF474747;
        public int align = 0;          // 0=左 1=中 2=右
        public float x = 0, y = 0;     // 像素坐标（窗口内）
        public float spacing = 0;      // 字距（px，可为负）
        public String fontPath = "";   // ttf/otf 路径；空=Serif
        public float rotDeg = 0;
        public int jitter = 0;         // >0 时随机抖动幅度
        public int jitterMs = 1000;    // 抖动间隔
        public int alpha = 255;
    }

    public static final class Shape {
        public int type = 1;           // 0=圆 1=三角 2=方 3=线
        public float x = 0, y = 0;     // 中心（线=起点）
        public float size = 100;       // 半径/边长/线宽基准
        public float x2 = 0, y2 = 0;   // 线终点
        public float rotDeg = 0;
        public int color = 0xFF474747;
        public int jitter = 0;
        public int jitterMs = 1000;
        public int stroke = 0;         // >0=描边宽度
        public int alpha = 255;
    }

    private static final Map<String, Font> FONT_CACHE = new HashMap<>();

    public final List<Text> texts = new ArrayList<>();
    public final List<Shape> shapes = new ArrayList<>();

    public boolean hasJitter() {
        synchronized (this) {
            for (Text t : texts) if (t.jitter > 0) return true;
            for (Shape s : shapes) if (s.jitter > 0) return true;
        }
        return false;
    }

    public boolean isEmpty() {
        synchronized (this) { return texts.isEmpty() && shapes.isEmpty(); }
    }

    private static Font font(String path, int size, int style) {
        if (path == null || path.isEmpty()) return new Font(Font.SERIF, style, size);
        String key = path + "#" + style;
        synchronized (FONT_CACHE) {
            Font base = FONT_CACHE.get(key);
            if (base == null) {
                try {
                    File f = new File(path);
                    if (f.isFile()) base = Font.createFont(Font.TRUETYPE_FONT, f);
                } catch (Throwable ignored) {
                }
                if (base == null) base = new Font(Font.SERIF, style, size);
                FONT_CACHE.put(key, base);
            }
            return base.deriveFont((float) size);
        }
    }

    /** 渲染为透明画布（行 0=顶部）。 */
    public BufferedImage render(int w, int h, long nowNs) {
        List<Text> ts;
        List<Shape> ss;
        synchronized (this) {
            ts = new ArrayList<>(texts);
            ss = new ArrayList<>(shapes);
        }
        BufferedImage bi = new BufferedImage(Math.max(1, w), Math.max(1, h), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = bi.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            for (int i = 0; i < ss.size(); i++) drawShape(g, ss.get(i), i, nowNs);
            for (int i = 0; i < ts.size(); i++) drawText(g, ts.get(i), i, nowNs, w);
        } finally {
            g.dispose();
        }
        return bi;
    }

    private static int jitterOf(int amp, int intervalMs, int index, long nowNs) {
        if (amp <= 0) return 0;
        long bucket = nowNs / (Math.max(16, intervalMs) * 1_000_000L);
        return new Random(bucket * 131L + index * 17L).nextInt(amp * 2 + 1) - amp;
    }

    private static void drawShape(Graphics2D g, Shape s, int idx, long nowNs) {
        int a = Math.max(0, Math.min(255, s.alpha));
        Color col = new Color((s.color >> 16) & 0xFF, (s.color >> 8) & 0xFF, s.color & 0xFF, a);
        int dx = jitterOf(s.jitter, s.jitterMs, idx, nowNs);
        int dy = jitterOf(s.jitter, s.jitterMs, idx * 7 + 1, nowNs);
        AffineTransform old = g.getTransform();
        g.translate(s.x + dx, s.y + dy);
        g.rotate(Math.toRadians(s.rotDeg));
        g.setColor(col);
        if (s.stroke > 0) {
            g.setStroke(new BasicStroke(s.stroke));
            g.setColor(col);
        }
        float r = Math.max(1, s.size);
        switch (s.type) {
            case 0: // 圆
                if (s.stroke > 0) g.drawOval((int) -r, (int) -r, (int) (r * 2), (int) (r * 2));
                else g.fillOval((int) -r, (int) -r, (int) (r * 2), (int) (r * 2));
                break;
            case 1: { // 三角（等腰，尖端朝上）
                int[] xs = {0, (int) r, (int) -r};
                int[] ys = {(int) -r, (int) r, (int) r};
                if (s.stroke > 0) g.drawPolygon(xs, ys, 3);
                else g.fillPolygon(xs, ys, 3);
                break;
            }
            case 3: // 线
                g.setStroke(new BasicStroke(Math.max(1, s.stroke > 0 ? s.stroke : s.size)));
                g.drawLine(0, 0, (int) (s.x2 - s.x), (int) (s.y2 - s.y));
                break;
            default: // 方
                if (s.stroke > 0) g.drawRect((int) -r / 2, (int) -r / 2, (int) r, (int) r);
                else g.fillRect((int) -r / 2, (int) -r / 2, (int) r, (int) r);
                break;
        }
        g.setTransform(old);
    }

    private static void drawText(Graphics2D g, Text t, int idx, long nowNs, int winW) {
        if (t.text == null || t.text.isEmpty()) return;
        int a = Math.max(0, Math.min(255, t.alpha));
        Color col = new Color((t.color >> 16) & 0xFF, (t.color >> 8) & 0xFF, t.color & 0xFF, a);
        int dx = jitterOf(t.jitter, t.jitterMs, idx * 3 + 2, nowNs);
        int dy = jitterOf(t.jitter, t.jitterMs, idx * 11 + 5, nowNs);
        Font f = font(t.fontPath, Math.max(8, t.size), Font.PLAIN);
        g.setFont(f);
        g.setColor(col);
        FontMetrics fm = g.getFontMetrics();
        String[] lines = t.text.split("\n", -1);
        int lineH = fm.getHeight();
        AffineTransform old = g.getTransform();
        for (int li = 0; li < lines.length; li++) {
            String ln = lines[li];
            String plain = ln.replaceAll("§.", "");
            int textW = measure(plain, fm, t.spacing);
            int startX;
            if (t.align == 1) startX = (winW - textW) / 2;
            else if (t.align == 2) startX = (int) t.x - textW;
            else startX = (int) t.x;
            int baseY = (int) t.y + li * lineH + fm.getAscent();
            g.translate(startX + dx, baseY + dy);
            g.rotate(Math.toRadians(t.rotDeg));
            float cx = 0;
            for (int ci = 0; ci < ln.length(); ci++) {
                char ch = ln.charAt(ci);
                if (ch == '§' && ci + 1 < ln.length()) { ci++; continue; }
                String s = String.valueOf(ch);
                g.drawString(s, cx, 0);
                cx += fm.charWidth(ch) + t.spacing;
            }
            g.setTransform(old);
        }
        g.setTransform(old);
    }

    /** 量一段文字的像素宽（混排定位用，不依赖窗口）。 */
    public static int measureWidth(String s, int size, String fontPath, float spacing) {
        if (s == null || s.isEmpty()) return 0;
        BufferedImage tmp = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = tmp.createGraphics();
        try {
            g.setFont(font(fontPath, Math.max(8, size), 0));
            FontMetrics fm = g.getFontMetrics();
            return measure(s, fm, spacing);
        } finally {
            g.dispose();
        }
    }

    private static int measure(String s, FontMetrics fm, float spacing) {
        if (s.isEmpty()) return 0;
        return fm.stringWidth(s) + (int) (spacing * (s.length() - 1));
    }
}
