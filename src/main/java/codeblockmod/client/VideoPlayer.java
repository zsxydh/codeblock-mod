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

import org.jcodec.api.FrameGrab;
import org.jcodec.api.PictureWithMetadata;
import org.jcodec.common.io.NIOUtils;
import org.jcodec.common.io.SeekableByteChannel;
import org.jcodec.common.model.Picture;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * V3.41：视频播放器（JCodec 0.2.5 纯 Java 解码，mp4/H.264）。
 * 「播放视频」显示源的解帧引擎：每个播放中的窗口一个实例。
 * 线程模型：单独 daemon 线程逐帧解码（FrameGrab.getNativeFrame()，1080p ~10-30ms/帧），
 * 主线程每 tick pollFrame() 取最新帧上传纹理。
 * 播完（非循环）：解码线程退出，保留最后一帧（定格）。
 * 音频：JCodec 解视频帧；音频解码→PCM 走 playAudio 留后续。
 * 解码失败（格式不支持/文件损坏）：打日志一条、窗口黑屏。
 *
 * jcodec 0.2.5 可用 API 实测（javap）：
 * - FrameGrab.createFrameGrab(SeekableByteChannel)；NIOUtils.readableFileChannel(path) 开通道
 * - grab.getNativeFrame() → Picture（逐帧向前）；getNativeFrameWithMetadata() 带 pts/duration
 * - grab.seekToFramePrecise(0) 回第一帧（循环用）
 * - ColorSpace 转换 org.jcodec.scale.ColorTransformer
 */
public final class VideoPlayer {

    /** RGBA 帧（行 0=画面底部，与窗口纹理约定一致——Picture 行序顶部起始，转换时翻行）。 */
    public static final class Frame {
        public final byte[] rgba; // w*h*4
        public final int w, h;
        Frame(byte[] rgba, int w, int h) {
            this.rgba = rgba;
            this.w = w;
            this.h = h;
        }
    }

    private final FrameGrab grab;
    private final SeekableByteChannel channel;
    private final AtomicBoolean running = new AtomicBoolean(true);
    /** 最新一帧（生产=解码线程写引用，消费=主线程读引用换走；单槽替换无锁）。 */
    private final AtomicReference<Frame> latest = new AtomicReference<>(null);
    private final AtomicReference<String> error = new AtomicReference<>(null);
    private final AtomicInteger droppedFrames = new AtomicInteger(0);
    private volatile boolean loop;
    private volatile Thread worker;

    private VideoPlayer(FrameGrab grab, SeekableByteChannel channel, boolean loop) {
        this.grab = grab;
        this.channel = channel;
        this.loop = loop;
    }

    /** 打开视频文件并启动解码线程。失败返回 null（调用方打日志）。
     *  视频本身帧率即解码节奏（解码线程全速解追不上渲染节流就丢帧），主线程按需取最新。 */
    public static VideoPlayer open(File file, boolean loop) {
        SeekableByteChannel ch = null;
        FrameGrab g;
        try {
            ch = NIOUtils.readableFileChannel(file.getAbsolutePath());
            g = FrameGrab.createFrameGrab(ch);
        } catch (Throwable t) {
            if (ch != null) {
                try { ch.close(); } catch (IOException ignored) {}
            }
            System.out.println("[CodeBlockMod] 视频打开失败(" + file.getName() + "): " + t
                    + "（支持 mp4/H.264；mkv/webm 等容器暂不支持）");
            return null;
        }
        VideoPlayer vp = new VideoPlayer(g, ch, loop);
        Thread th = new Thread(vp::decodeLoop, "CodeBlockMod-Video-" + file.getName());
        th.setDaemon(true);
        vp.worker = th;
        th.start();
        return vp;
    }

    /** 解码线程主体：逐帧解码→RGBA 转换→单槽替换（渲染线程取帧慢就自然丢中间帧）。 */
    private void decodeLoop() {
        try {
            while (running.get() && !Thread.currentThread().isInterrupted()) {
                Picture pic;
                try {
                    pic = grab.getNativeFrame();
                } catch (java.io.IOException eofOrErr) {
                    // 播完（EOF）或读取错误：试图循环回第一帧；失败则停
                    if (loop) {
                        try {
                            grab.seekToFramePrecise(0);
                            continue;
                        } catch (Exception retryFail) {
                            break;
                        }
                    }
                    running.set(false); // 播完（非循环）：保留最后一帧
                    break;
                }
                byte[] rgba = pictureToRgbaBottomUp(pic);
                if (latest.getAndSet(new Frame(rgba, pic.getWidth(), pic.getHeight())) != null) {
                    droppedFrames.incrementAndGet(); // 上一帧没被取走（正常现象，渲染慢时）
                }
            }
        } catch (Throwable t) {
            error.compareAndSet(null, String.valueOf(t));
            running.set(false);
        }
    }

    /** jcodec Picture（y 从上到下，YUV/RGB 色彩空间多样）→ RGBA byte[]（行 0=底部，纹理直传）。
     *  ColorTransformer 转到 RGB 平面 → 交织+翻行。 */
    private static byte[] pictureToRgbaBottomUp(Picture pic) {
        int w = pic.getWidth(), h = pic.getHeight();
        Picture rgb = Picture.create(w, h, org.jcodec.common.model.ColorSpace.RGB);
        org.jcodec.scale.Transform ct = org.jcodec.scale.ColorUtil.getTransform(pic.getColor(), org.jcodec.common.model.ColorSpace.RGB);
        if (ct != null) {
            ct.transform(pic, rgb);
        }
        byte[][] data = rgb.getData();
        byte[] rCh = data.length > 0 ? data[0] : new byte[0];
        byte[] gCh = data.length > 1 ? data[1] : new byte[0];
        byte[] bCh = data.length > 2 ? data[2] : new byte[0];
        byte[] out = new byte[w * h * 4];
        for (int y = 0; y < h; y++) {
            int srcRow = y * w;               // 源行（顶部起始）
            int dstRow = (h - 1 - y) * w;      // 目标行（翻转：底部起始）
            int so = srcRow;
            int do4 = dstRow * 4;
            for (int x = 0; x < w; x++) {
                out[do4] = rCh[so];
                out[do4 + 1] = gCh[so];
                out[do4 + 2] = bCh[so];
                out[do4 + 3] = (byte) 0xFF;
                so++;
                do4 += 4;
            }
        }
        return out;
    }

    /** 主线程每 tick 调：取最新解好的帧（无新帧返回 null 保持旧画面）。
     *  单槽 getAndSet(null)：取走后解码线程下一次 set 不算丢帧。 */
    public Frame pollFrame() {
        return latest.getAndSet(null);
    }

    public boolean isRunning() {
        return running.get();
    }

    public String getError() {
        return error.get();
    }

    public int getDroppedFrames() {
        return droppedFrames.get();
    }

    /** 停止并释放（可重复调）。 */
    public void stop() {
        running.set(false);
        if (worker != null) {
            worker.interrupt();
        }
        latest.set(null);
        try {
            channel.close();
        } catch (IOException ignored) {
        }
    }
}
