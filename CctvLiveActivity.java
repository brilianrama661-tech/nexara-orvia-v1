package com.nightwatch.app;

import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** Live CCTV (RTSP/H.264): putar/jeda, layar penuh, suara, sambung ulang otomatis, dan deteksi orang/objek bergerak. */
public class CctvLiveActivity extends Activity implements TextureView.SurfaceTextureListener {
    private CctvStore.Cam cam;
    private FrameLayout root, stage;
    private TextureView tv;
    private BoxOverlay overlay;
    private TextView title, statusChip, infoText, bPlay, bAudio, bDetect, bFull;
    private final Handler ui = new Handler();
    private RtspClient client;
    private final H264Decoder decoder = new H264Decoder();
    private Surface surface;
    private boolean surfaceReady, userPaused, decoderOn, decoderRequested, detectOn = true, full, hasAudio, started;
    private int videoW, videoH, attempts;
    private byte[] pendingKey;
    private int frames;
    private long fpsMark;
    private float fps;
    // audio
    private final float[] GAINS = {0f, 0.4f, 0.7f, 1f};
    private int gainIdx = 0;
    private AudioTrack track;
    private Thread audioThread;
    private final BlockingQueue<byte[]> aq = new ArrayBlockingQueue<byte[]>(40);
    // deteksi
    private final MotionDetector detector = new MotionDetector();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final AtomicBoolean busy = new AtomicBoolean(false);
    private Bitmap detBmp;
    private long lastEvent;
    private int eventCount;

    private int dp(float n) { return Ui.dp(this, n); }

    public void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.style(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        cam = CctvStore.find(this, getIntent().getStringExtra("id"));
        if (cam == null) { finish(); return; }

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        stage = new FrameLayout(this);
        tv = new TextureView(this);
        tv.setSurfaceTextureListener(this);
        stage.addView(tv, new FrameLayout.LayoutParams(-1, -1));
        overlay = new BoxOverlay(this);
        stage.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        root.addView(stage, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(12), dp(10), dp(12), dp(10));
        top.setBackgroundColor(0x99000000);
        TextView back = chip("‹ Kembali");
        back.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { finish(); } });
        top.addView(back);
        title = Ui.text(this, cam.name, 15, Color.WHITE, true);
        title.setSingleLine(true);
        title.setPadding(dp(12), 0, dp(8), 0);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        statusChip = chip("Menghubungkan…");
        top.addView(statusChip);
        root.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setPadding(dp(12), dp(8), dp(12), dp(12));
        bottom.setBackgroundColor(0x99000000);
        infoText = Ui.text(this, "", 11.5f, 0xFFD0DAEA, false);
        infoText.setPadding(dp(4), 0, 0, dp(8));
        bottom.addView(infoText);
        LinearLayout row = new LinearLayout(this);
        bPlay = chip("Jeda");
        bAudio = chip("Suara: mati");
        bDetect = chip("Deteksi: hidup");
        bFull = chip("Layar penuh");
        View[] bs = {bPlay, bAudio, bDetect, bFull};
        for (int i = 0; i < bs.length; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i > 0) lp.leftMargin = dp(6);
            row.addView(bs[i], lp);
        }
        bottom.addView(row);
        root.addView(bottom, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        setContentView(root);

        bPlay.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { togglePlay(); } });
        bAudio.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { cycleAudio(); } });
        bDetect.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                detectOn = !detectOn;
                bDetect.setText(detectOn ? "Deteksi: hidup" : "Deteksi: mati");
                if (!detectOn) overlay.set(MotionDetector.NONE); else detector.reset();
            }
        });
        bFull.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { toggleFull(); } });
        root.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) { fit(); }
        });
        infoText.setText("Menunggu video…");
        ui.post(tick);
    }

    private TextView chip(String s) {
        TextView t = Ui.text(this, s, 12, Color.WHITE, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(10), dp(10), dp(10), dp(10));
        t.setSingleLine(true);
        t.setBackground(Ui.shape(this, 0x66223355, 0x55FFFFFF, 14));
        return t;
    }

    private void setStatus(String s, int color) {
        statusChip.setText(s);
        statusChip.setTextColor(color);
    }

    // ---------- TextureView ----------
    public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) {
        surface = new Surface(st);
        surfaceReady = true;
        if (started && !userPaused) startPlayback();
    }
    public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) { }
    public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
        stopPlayback();
        surfaceReady = false;
        if (surface != null) { surface.release(); surface = null; }
        return true;
    }
    public void onSurfaceTextureUpdated(SurfaceTexture st) { }

    /** Bingkai video mengikuti rasio asli, tanpa gepeng. */
    private void fit() {
        int rw = root.getWidth(), rh = root.getHeight();
        if (rw == 0 || rh == 0) return;
        float ar = videoW > 0 && videoH > 0 ? videoW / (float) videoH : 16f / 9f;
        int w = rw, h = Math.round(rw / ar);
        if (h > rh) { h = rh; w = Math.round(rh * ar); }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) stage.getLayoutParams();
        if (lp.width != w || lp.height != h) { lp.width = w; lp.height = h; lp.gravity = Gravity.CENTER; stage.setLayoutParams(lp); }
    }

    // ---------- pemutaran ----------
    private void startPlayback() {
        if (client != null || !surfaceReady) return;
        started = true;
        setStatus("Menghubungkan…", Ui.AMBER);
        detector.reset();
        decoderOn = false; decoderRequested = false; pendingKey = null; hasAudio = false;
        frames = 0; fpsMark = System.currentTimeMillis();
        client = new RtspClient(cam.url(), cam.user, cam.password(), listener);
        client.start();
    }

    private void stopPlayback() {
        RtspClient c = client;
        client = null;
        if (c != null) c.stop();
        decoder.stop();
        decoderOn = false; decoderRequested = false;
        stopAudio();
        ui.removeCallbacks(retry);
        if (overlay != null) overlay.set(MotionDetector.NONE);
    }

    private void togglePlay() {
        if (client != null || (!userPaused && started)) {
            userPaused = true;
            stopPlayback();
            bPlay.setText("Putar");
            setStatus("Dijeda", Ui.MUTED);
        } else {
            userPaused = false;
            attempts = 0;
            bPlay.setText("Jeda");
            startPlayback();
        }
    }

    private final Runnable retry = new Runnable() {
        public void run() { if (!userPaused && !isFinishing()) startPlayback(); }
    };

    private final RtspClient.Listener listener = new RtspClient.Listener() {
        public void onState(final int state, final String message) {
            ui.post(new Runnable() {
                public void run() {
                    if (client == null) return;
                    if (state == RtspClient.PLAYING) { attempts = 0; setStatus("LIVE", Ui.GREEN); }
                    else if (state == RtspClient.CONNECTING) setStatus("Menghubungkan…", Ui.AMBER);
                    else if (state == RtspClient.AUTH_FAIL) {
                        stopPlayback();
                        userPaused = true;
                        bPlay.setText("Putar");
                        setStatus("Login ditolak", Ui.RED);
                        infoText.setText(message + " Ubah username/password di daftar kamera.");
                    } else {
                        stopPlayback();
                        if (!userPaused && attempts < 10) {
                            attempts++;
                            setStatus("Terputus, ulang " + attempts + "/10", Ui.AMBER);
                            infoText.setText(message);
                            ui.postDelayed(retry, Math.min(8000, 1500L * attempts));
                        } else {
                            userPaused = true;
                            bPlay.setText("Putar");
                            setStatus("Gagal", Ui.RED);
                            infoText.setText(message + " Tekan Putar untuk mencoba lagi.");
                        }
                    }
                }
            });
        }

        public void onVideoInfo(final int w, final int h, String codec) {
            ui.post(new Runnable() {
                public void run() {
                    if (client == null) return;
                    videoW = w; videoH = h;
                    fit();
                    requestDecoder(w, h);
                }
            });
        }

        public void onVideo(byte[] data, int len, long ptsUs) {
            frames++;
            if (!decoderOn) {
                if (len > 5 && (data[4] & 0x1F) == 7) pendingKey = java.util.Arrays.copyOf(data, len);   // simpan frame kunci terakhir
                if (!decoderRequested && !isInfoKnown()) ui.post(new Runnable() { public void run() { requestDecoder(1280, 720); } });
                return;
            }
            decoder.feed(data, len, ptsUs);
        }

        public void onAudio(byte[] pcm, int len) {
            hasAudio = true;
            if (GAINS[gainIdx] > 0f) aq.offer(pcm);
        }
    };

    private boolean isInfoKnown() { return videoW > 0; }

    private void requestDecoder(int w, int h) {
        if (decoderRequested || surface == null) return;
        decoderRequested = true;
        if (decoder.start(surface, w, h)) {
            decoderOn = true;
            byte[] k = pendingKey;
            pendingKey = null;
            if (k != null) decoder.feed(k, k.length, 0);
        } else {
            setStatus("Dekoder gagal", Ui.RED);
            infoText.setText("HP ini tidak bisa memutar video H.264 dari kamera.");
        }
    }

    // ---------- suara ----------
    private void cycleAudio() {
        gainIdx = (gainIdx + 1) % GAINS.length;
        bAudio.setText(gainIdx == 0 ? "Suara: mati" : "Suara: " + Math.round(GAINS[gainIdx] * 100) + "%");
        if (gainIdx == 0) { stopAudio(); return; }
        if (!hasAudio) Toast.makeText(this, "Belum ada suara dari kamera. Kamera mungkin tanpa mikrofon atau bukan G.711.", Toast.LENGTH_LONG).show();
        startAudio();
        if (track != null) try { track.setVolume(GAINS[gainIdx]); } catch (Exception ignored) { }
    }

    private void startAudio() {
        if (audioThread != null) return;
        audioThread = new Thread(new Runnable() {
            public void run() {
                try {
                    int min = AudioTrack.getMinBufferSize(8000, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
                    AudioTrack t = new AudioTrack(AudioManager.STREAM_MUSIC, 8000, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                            Math.max(min * 4, 16000), AudioTrack.MODE_STREAM);
                    t.setVolume(GAINS[gainIdx]);
                    t.play();
                    track = t;
                    while (!Thread.currentThread().isInterrupted()) {
                        byte[] p = aq.take();
                        t.setVolume(GAINS[gainIdx]);
                        t.write(p, 0, p.length);
                    }
                } catch (InterruptedException ignored) {
                } catch (Exception ignored) {
                } finally {
                    AudioTrack t = track;
                    track = null;
                    if (t != null) { try { t.stop(); } catch (Exception ignored) { } try { t.release(); } catch (Exception ignored) { } }
                }
            }
        }, "nw-cctv-audio");
        audioThread.start();
    }

    private void stopAudio() {
        Thread t = audioThread;
        audioThread = null;
        if (t != null) t.interrupt();
        aq.clear();
    }

    // ---------- deteksi + info tiap 150 ms / 1 detik ----------
    private long lastInfo;
    private final Runnable tick = new Runnable() {
        public void run() {
            long now = System.currentTimeMillis();
            if (decoderOn && detectOn && videoW > 0 && tv.isAvailable() && busy.compareAndSet(false, true)) {
                try {
                    int w = 320, h = Math.max(48, Math.round(320f * videoH / videoW));
                    if (detBmp == null || detBmp.getWidth() != w || detBmp.getHeight() != h) detBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                    tv.getBitmap(detBmp);
                    final Bitmap bmp = detBmp;
                    worker.execute(new Runnable() {
                        public void run() {
                            try {
                                float[] boxes = detector.processBitmap(bmp);
                                overlay.set(boxes);
                                if (boxes.length > 0) {
                                    long t = System.currentTimeMillis();
                                    if (t - lastEvent > 4000) { eventCount++; }
                                    lastEvent = t;
                                }
                            } catch (Exception ignored) {
                            } finally {
                                busy.set(false);
                            }
                        }
                    });
                } catch (Exception e) {
                    busy.set(false);
                }
            }
            if (now - lastInfo > 1000) {
                float dt = (now - fpsMark) / 1000f;
                if (dt > 0.5f) { fps = frames / dt; frames = 0; fpsMark = now; }
                lastInfo = now;
                if (decoderOn) {
                    infoText.setText((videoW > 0 ? videoW + "x" + videoH + "  " : "") + "H.264  " + String.format(java.util.Locale.US, "%.0f", fps) + " fps"
                            + "  •  audio: " + (hasAudio ? "ada (G.711)" : "tidak ada")
                            + (detectOn ? "  •  gerakan: " + (now - lastEvent < 1500 ? "TERDETEKSI" : "—") + " (" + eventCount + ")" : ""));
                    if (client != null && !userPaused) setStatus(now - lastEvent < 1500 && detectOn ? "GERAKAN" : "LIVE", now - lastEvent < 1500 && detectOn ? Ui.RED : Ui.GREEN);
                }
            }
            ui.postDelayed(this, 150);
        }
    };

    // ---------- layar penuh ----------
    private void toggleFull() {
        full = !full;
        setRequestedOrientation(full ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        getWindow().getDecorView().setSystemUiVisibility(full
                ? View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                : View.SYSTEM_UI_FLAG_VISIBLE);
        bFull.setText(full ? "Keluar penuh" : "Layar penuh");
    }

    public void onBackPressed() {
        if (full) toggleFull(); else super.onBackPressed();
    }

    // ---------- lifecycle: streaming berhenti saat layar ditinggalkan ----------
    protected void onResume() {
        super.onResume();
        if (cam == null) return;
        started = true;
        if (!userPaused) startPlayback();
    }

    protected void onPause() {
        super.onPause();
        stopPlayback();
        if (!userPaused) setStatus("Menghubungkan…", Ui.AMBER);
    }

    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        stopPlayback();
        worker.shutdownNow();
        super.onDestroy();
    }

    /** Kotak deteksi di atas video. Koordinat 0..1 mengikuti bingkai video. */
    private static class BoxOverlay extends View {
        private volatile float[] boxes = new float[0];
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(), text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();

        BoxOverlay(android.content.Context c) {
            super(c);
            float d = c.getResources().getDisplayMetrics().density;
            stroke.setStyle(Paint.Style.STROKE); stroke.setStrokeWidth(2.5f * d); stroke.setColor(Ui.GREEN);
            fill.setColor(0xCC0A1322);
            text.setColor(Color.WHITE); text.setTextSize(10.5f * d); text.setFakeBoldText(true);
        }

        void set(float[] b) { boxes = b; postInvalidate(); }

        protected void onDraw(Canvas c) {
            float[] b = boxes;
            float w = getWidth(), h = getHeight(), d = getResources().getDisplayMetrics().density;
            for (int i = 0; i + 3 < b.length; i += 4) {
                rf.set(b[i] * w, b[i + 1] * h, b[i + 2] * w, b[i + 3] * h);
                c.drawRect(rf, stroke);
                String label = rf.height() >= rf.width() * 1.25f ? "KEMUNGKINAN ORANG" : "OBJEK BERGERAK";
                float tw = text.measureText(label) + 8 * d, th = 15 * d;
                float ly = rf.top - th < 0 ? rf.top : rf.top - th;
                c.drawRect(rf.left, ly, rf.left + tw, ly + th, fill);
                c.drawText(label, rf.left + 4 * d, ly + th - 4 * d, text);
            }
        }
    }
}
