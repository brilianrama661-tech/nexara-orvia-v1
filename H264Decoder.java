package com.nightwatch.app;

import android.media.MediaCodec;
import android.media.MediaFormat;
import android.view.Surface;
import java.nio.ByteBuffer;

/** Dekoder H.264 perangkat keras (MediaCodec) yang langsung menggambar ke Surface. */
public class H264Decoder {
    private MediaCodec codec;
    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();

    public synchronized boolean start(Surface surface, int w, int h) {
        stop();
        try {
            MediaFormat f = MediaFormat.createVideoFormat("video/avc", Math.max(16, w), Math.max(16, h));
            f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 1024 * 1024);
            codec = MediaCodec.createDecoderByType("video/avc");
            codec.configure(f, surface, null, 0);
            codec.start();
            return true;
        } catch (Exception e) {
            codec = null;
            return false;
        }
    }

    public synchronized void feed(byte[] data, int len, long ptsUs) {
        if (codec == null) return;
        try {
            int i = codec.dequeueInputBuffer(8000);
            if (i >= 0) {
                ByteBuffer b = codec.getInputBuffer(i);
                if (b == null || b.capacity() < len) { codec.queueInputBuffer(i, 0, 0, ptsUs, 0); return; }
                b.clear();
                b.put(data, 0, len);
                codec.queueInputBuffer(i, 0, len, ptsUs, 0);
            }
            int o = codec.dequeueOutputBuffer(info, 5000);
            while (o >= 0) {
                codec.releaseOutputBuffer(o, true);
                o = codec.dequeueOutputBuffer(info, 0);
            }
        } catch (Exception e) {
            // dekoder rusak: dibiarkan, klien akan memulai ulang saat sambung ulang
        }
    }

    public synchronized void stop() {
        if (codec == null) return;
        try { codec.stop(); } catch (Exception ignored) { }
        try { codec.release(); } catch (Exception ignored) { }
        codec = null;
    }
}
