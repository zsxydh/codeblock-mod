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

import javazoom.spi.mpeg.sampled.convert.MpegFormatConversionProvider;
import javazoom.spi.mpeg.sampled.file.MpegAudioFileReader;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.SourceDataLine;
import java.io.File;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 客户端音频播放（编排时间轴的时钟源）：本机 SourceDataLine 流式播放，
 * 用 getMicrosecondPosition 作为音乐时钟，驱动窗口动画。
 */
public final class ClientAudio {

    private static final Map<String, ClientAudio> PLAYING = new ConcurrentHashMap<>();

    private volatile SourceDataLine line;
    private volatile boolean stopped = false;
    private volatile boolean finished = false;
    private Thread thread;
    private final String key;
    private final long startNs = System.nanoTime();

    private ClientAudio(String key) { this.key = key; }

    /** 播放音频文件；key 用于停止/替换。volume 0~1。 */
    public static ClientAudio play(String key, File f, float volume) {
        stop(key);
        ClientAudio a = new ClientAudio(key);
        PLAYING.put(key, a);
        a.thread = new Thread(() -> a.run(f, volume), "CodeBlock-Audio-" + key);
        a.thread.setDaemon(true);
        a.thread.start();
        return a;
    }

    public static void stop(String key) {
        ClientAudio a = PLAYING.remove(key);
        if (a != null) a.halt();
    }

    public static void stopAll() {
        for (String k : PLAYING.keySet()) stop(k);
    }

    /** 已播放毫秒（用于驱动时间轴）；线路未开时退回墙钟。 */
    public long positionMs() {
        SourceDataLine l = line;
        if (l != null) {
            long us = l.getMicrosecondPosition();
            if (us > 0) return us / 1000L;
        }
        return (System.nanoTime() - startNs) / 1_000_000L;
    }

    public boolean isFinished() { return finished; }

    private void halt() {
        stopped = true;
        SourceDataLine l = line;
        if (l != null) {
            try { l.stop(); } catch (Throwable ignored) { }
            try { l.flush(); } catch (Throwable ignored) { }
            try { l.close(); } catch (Throwable ignored) { }
        }
        Thread t = thread;
        if (t != null) t.interrupt();
    }

    private void run(File f, float volume) {
        SourceDataLine l = null;
        AudioInputStream ais = null;
        try {
            ais = decode(f);
            AudioFormat fmt = ais.getFormat();
            if (!AudioSystem.isLineSupported(new DataLine.Info(SourceDataLine.class, fmt))) {
                float rate = fmt.getSampleRate() > 0 ? fmt.getSampleRate() : 44100f;
                int ch = fmt.getChannels() > 0 ? fmt.getChannels() : 2;
                AudioFormat pcm = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, rate, 16, ch, ch * 2, rate, false);
                ais = AudioSystem.getAudioInputStream(pcm, ais);
                fmt = pcm;
            }
            l = AudioSystem.getSourceDataLine(fmt);
            l.open(fmt);
            if (l.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
                FloatControl gain = (FloatControl) l.getControl(FloatControl.Type.MASTER_GAIN);
                float db = (float) (20 * Math.log10(Math.max(volume, 1e-4)));
                db = Math.max(gain.getMinimum(), Math.min(gain.getMaximum(), db));
                gain.setValue(db);
            }
            line = l;
            l.start();
            byte[] buf = new byte[8192];
            int n;
            while (!stopped && (n = ais.read(buf, 0, buf.length)) != -1) {
                l.write(buf, 0, n);
            }
            if (!stopped) {
                l.drain();
                l.stop();
            }
        } catch (Throwable e) {
            System.out.println("[CodeBlockMod] 客户端音频播放失败(" + f + "): " + e);
        } finally {
            finished = true;
            if (l != null) {
                try { l.close(); } catch (Throwable ignored) { }
            }
            if (ais != null) {
                try { ais.close(); } catch (Throwable ignored) { }
            }
            line = null;
            PLAYING.remove(key, this);
        }
    }

    /** MP3 走 mp3spi 显式解码（Fabric 嵌套 jar 下 ServiceLoader 扫不到 SPI）。 */
    private static AudioInputStream decode(File f) throws Exception {
        String name = f.getName().toLowerCase();
        if (name.endsWith(".mp3")) {
            MpegAudioFileReader reader = new MpegAudioFileReader();
            AudioInputStream mpeg = reader.getAudioInputStream(f);
            AudioFormat base = mpeg.getFormat();
            float rate = base.getSampleRate() > 0 ? base.getSampleRate() : 44100f;
            int ch = base.getChannels() > 0 ? base.getChannels() : 2;
            AudioFormat pcm = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, rate, 16, ch, ch * 2, rate, false);
            return new MpegFormatConversionProvider().getAudioInputStream(pcm, mpeg);
        }
        return AudioSystem.getAudioInputStream(f);
    }
}
