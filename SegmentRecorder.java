package com.nightwatch.app;

import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import java.io.File;
import java.nio.ByteBuffer;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Merekam frame preview kamera (NV21) menjadi berkas MP4 H.264 yang dipotong per N menit.
 * Memakai frame yang sama dengan siaran live, jadi siaran ke Monitor tidak terhenti saat merekam.
 * Video saja (belum ada suara): mikrofon sudah dipakai untuk siaran suara ke Monitor.
 *
 * Berkas ditulis dengan akhiran .part, lalu diganti nama jadi .mp4 setelah selesai (siap diupload).
 * Semua kerja encoder berjalan di satu thread sendiri; feed() hanya menyalin frame lalu pulang.
 */
public class SegmentRecorder {
    public interface Listener {
        void onSegment(File mp4);
        void onError(String message);
        int rotation();
    }

    private static final int TARGET_FPS = 15;

    private final int w, h, bitrate;
    private final long segMs;
    private final File dir;
    private final Listener listener;
    private final ExecutorService exec = Executors.newSingleThreadExecutor();
    private final AtomicBoolean busy = new AtomicBoolean(false);
    private final byte[] copy;
    private volatile boolean failed = false, closed = false;
    private long lastFeedMs = 0;

    // hanya disentuh dari thread exec
    private MediaCodec codec;
    private MediaMuxer muxer;
    private int track = -1;
    private boolean muxOn = false;
    private File part;
    private long segStartMs, segStartNs;

    public SegmentRecorder(int w, int h, int bitrate, long segMs, File dir, Listener l) {
        this.w = w; this.h = h; this.bitrate = bitrate; this.segMs = segMs; this.dir = dir; this.listener = l;
        this.copy = new byte[w * h * 3 / 2];
    }

    /** Dipanggil dari callback preview. Murah: salin frame, kerja berat di thread lain. Frame berlebih dibuang. */
    public void feed(byte[] nv21, int fw, int fh) {
        if (failed || closed || fw != w || fh != h || nv21.length < copy.length) return;
        long now = System.currentTimeMillis();
        if (now - lastFeedMs < 1000 / TARGET_FPS) return;
        if (!busy.compareAndSet(false, true)) return;
        lastFeedMs = now;
        System.arraycopy(nv21, 0, copy, 0, copy.length);
        try {
            exec.execute(new Runnable() {
                public void run() {
                    try {
                        encode();
                    } catch (Throwable e) {
                        fail(e);
                    } finally {
                        busy.set(false);
                    }
                }
            });
        } catch (Exception e) {
            busy.set(false);
        }
    }

    /** Selesaikan potongan yang sedang berjalan dan lepaskan encoder. Boleh dipanggil dari thread UI. */
    public void stop() {
        if (closed) return;
        closed = true;
        try {
            exec.execute(new Runnable() { public void run() { finishSegment(true); } });
        } catch (Exception ignored) { }
        exec.shutdown();
        try { exec.awaitTermination(3, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
    }

    // ---------- thread encoder ----------
    private void fail(Throwable e) {
        if (failed) return;
        failed = true;
        try { finishSegment(false); } catch (Throwable ignored) { }
        listener.onError("Rekam berhenti: " + e.getClass().getSimpleName() + " " + e.getMessage());
    }

    private void open() throws Exception {
        part = new File(dir, new java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", java.util.Locale.US).format(new java.util.Date()) + ".part");
        MediaFormat f = MediaFormat.createVideoFormat("video/avc", w, h);
        f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        f.setInteger(MediaFormat.KEY_BIT_RATE, bitrate);
        f.setInteger(MediaFormat.KEY_FRAME_RATE, TARGET_FPS);
        f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2);
        codec = MediaCodec.createEncoderByType("video/avc");
        codec.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        codec.start();
        muxer = new MediaMuxer(part.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        muxer.setOrientationHint(((listener.rotation() % 360) + 360) % 360);
        track = -1;
        muxOn = false;
        segStartMs = System.currentTimeMillis();
        segStartNs = System.nanoTime();
    }

    private void encode() throws Exception {
        if (closed || failed) return;
        if (codec == null) open();
        else if (System.currentTimeMillis() - segStartMs >= segMs) {
            finishSegment(true);
            open();
        }
        int idx = codec.dequeueInputBuffer(20000);
        if (idx >= 0) {
            Image img = codec.getInputImage(idx);
            if (img == null) throw new IllegalStateException("encoder tanpa Image");
            fill(img);
            codec.queueInputBuffer(idx, 0, copy.length, (System.nanoTime() - segStartNs) / 1000L, 0);
        }
        drain(false);
    }

    /** NV21 (Y lalu VU selang-seling) ke bidang Y/U/V milik encoder, apa pun stride dan format aslinya. */
    private void fill(Image img) {
        Image.Plane[] pl = img.getPlanes();
        ByteBuffer yb = pl[0].getBuffer();
        int ys = pl[0].getRowStride();
        if (ys == w) {
            yb.position(0);
            yb.put(copy, 0, w * h);
        } else {
            for (int r = 0; r < h; r++) {
                yb.position(r * ys);
                yb.put(copy, r * w, w);
            }
        }
        ByteBuffer ub = pl[1].getBuffer(), vb = pl[2].getBuffer();
        int us = pl[1].getRowStride(), up = pl[1].getPixelStride();
        int vs = pl[2].getRowStride(), vp = pl[2].getPixelStride();
        int base = w * h;
        for (int r = 0; r < h / 2; r++) {
            int src = base + r * w;
            for (int c = 0; c < w / 2; c++) {
                vb.put(r * vs + c * vp, copy[src + 2 * c]);
                ub.put(r * us + c * up, copy[src + 2 * c + 1]);
            }
        }
    }

    private void drain(boolean eos) {
        MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo();
        int idle = 0;
        while (true) {
            int o = codec.dequeueOutputBuffer(bi, eos ? 10000 : 0);
            if (o == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!eos || ++idle > 50) break;
            } else if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                track = muxer.addTrack(codec.getOutputFormat());
                muxer.start();
                muxOn = true;
            } else if (o >= 0) {
                ByteBuffer ob = codec.getOutputBuffer(o);
                if ((bi.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) bi.size = 0;
                if (bi.size > 0 && muxOn && ob != null) {
                    ob.position(bi.offset);
                    ob.limit(bi.offset + bi.size);
                    muxer.writeSampleData(track, ob, bi);
                }
                codec.releaseOutputBuffer(o, false);
                if ((bi.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
            }
        }
    }

    /** Tutup potongan: kirim tanda akhir, kosongkan encoder, tutup MP4, ganti nama .part jadi .mp4. */
    private void finishSegment(boolean keep) {
        boolean ok = keep;
        try {
            if (codec != null && keep) {
                int idx = codec.dequeueInputBuffer(20000);
                if (idx >= 0) codec.queueInputBuffer(idx, 0, 0, (System.nanoTime() - segStartNs) / 1000L, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                drain(true);
            }
        } catch (Throwable e) {
            ok = false;
        }
        if (!muxOn) ok = false;   // belum ada gambar yang tertulis: buang potongan kosong
        try { if (muxer != null && muxOn) muxer.stop(); } catch (Throwable e) { ok = false; }
        try { if (muxer != null) muxer.release(); } catch (Throwable ignored) { }
        try { if (codec != null) { codec.stop(); } } catch (Throwable ignored) { }
        try { if (codec != null) codec.release(); } catch (Throwable ignored) { }
        codec = null; muxer = null; muxOn = false; track = -1;
        File p = part;
        part = null;
        if (p == null) return;
        if (ok && p.length() > 0) {
            File mp4 = new File(p.getParentFile(), p.getName().replace(".part", ".mp4"));
            if (p.renameTo(mp4)) { listener.onSegment(mp4); return; }
        }
        p.delete();
    }
}
