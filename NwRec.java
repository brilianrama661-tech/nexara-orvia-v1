package com.nightwatch.app;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.File;
import android.media.MediaScannerConnection;

/** Rekam otomatis: hitung mundur 3-2-1-0, gelembung timer, simpan ke Movies/NIGHTWATCH. */
public abstract class NwRec {
    public static volatile long startMs = 0;   // dibaca StreamServer untuk HP monitor
    public volatile SegmentRecorder rec;
    private final Activity a;
    private final FrameLayout host;
    private final Handler h = new Handler(Looper.getMainLooper());
    private TextView count, bubble;
    private int n;

    public NwRec(Activity a, FrameLayout host) { this.a = a; this.host = host; }
    protected abstract SegmentRecorder create(File dir, SegmentRecorder.Listener l);
    protected abstract int rotationNow();

    private TextView info;
    private View track;
    private float[] box;
    private final byte[] prev = new byte[768];
    private long lastLook = 0, lastShot = 0;
    private String lastState = "";

    /** Banding frame 32x24: gelap, HP bergerak, atau gerakan (posisi kasar). Dipanggil saat merekam. */
    public void analyze(byte[] d, int w, int ht) {
        long now = System.currentTimeMillis();
        if (now - lastLook < 300) return;
        boolean first = lastLook == 0;
        lastLook = now;
        int changed = 0, sum = 0;
        float sx = 0, sy = 0;
        int sens = a.getSharedPreferences("nw", 0).getInt("sens", 1), th = sens == 0 ? 45 : sens == 1 ? 28 : 16;
        int diff = 0, x0 = 31, x1 = 0, y0 = 23, y1 = 0;
        for (int i = 0; i < 768; i++) diff += (d[(i / 32 * ht / 24) * w + i % 32 * w / 32] & 255) - (prev[i] & 255);
        int shift = first ? 0 : diff / 768;   // perubahan terang seluruh gambar tidak dihitung gerakan
        for (int i = 0; i < 768; i++) {
            int v = d[(i / 32 * ht / 24) * w + i % 32 * w / 32] & 255;
            sum += v;
            if (!first && Math.abs(v - (prev[i] & 255) - shift) > th) {
                changed++;
                sx += (i % 32) / 31f;
                sy += (i / 32) / 23f;
                x0 = Math.min(x0, i % 32); x1 = Math.max(x1, i % 32);
                y0 = Math.min(y0, i / 32); y1 = Math.max(y1, i / 32);
            }
            prev[i] = (byte) v;
        }
        String state = sum / 768 < 40 ? "Cahaya rendah" : "";
        boolean motion = false;
        if (changed > 460) state = "HP bergerak / cahaya berubah";
        else if (changed > 15) {
            float x = sx / changed, y = sy / changed, t = x;
            int r = rotationNow() % 360;
            if (r == 90) { x = 1 - y; y = t; }
            else if (r == 180) { x = 1 - x; y = 1 - y; }
            else if (r == 270) { x = y; y = 1 - t; }
            state = "Gerakan: " + (y < 0.5f ? "atas " : "bawah ") + (x < 0.5f ? "kiri" : "kanan");
            motion = true;
        }
        if (info == null) {
            info = Ui.text(a, "", 13, Color.WHITE, true);
            info.setShadowLayer(6f, 0, 1, Color.BLACK);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
            lp.setMargins(0, 0, Ui.dp(a, 14), Ui.dp(a, 14));
            host.addView(info, lp);
        }
        info.setText(state);
        if (track == null) {
            track = new View(a) {
                protected void onDraw(Canvas c) {
                    Paint p = new Paint();
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(3);
                    p.setColor(Ui.CYAN);
                    c.drawRect(0, 0, getWidth() - 1, getHeight() - 1, p);
                    if (box == null) return;
                    c.rotate(rotationNow(), getWidth() / 2f, getHeight() / 2f);
                    p.setColor(Ui.RED);
                    c.drawRect(box[0] * getWidth(), box[1] * getHeight(), box[2] * getWidth(), box[3] * getHeight(), p);
                }
            };
            FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(Ui.dp(a, 72), Ui.dp(a, 72), Gravity.BOTTOM | Gravity.END);
            tp.setMargins(0, 0, Ui.dp(a, 14), Ui.dp(a, 40));
            host.addView(track, tp);
        }
        box = motion ? new float[]{x0 / 32f, y0 / 24f, (x1 + 1) / 32f, (y1 + 1) / 24f} : null;
        track.invalidate();
        if (motion && now - lastShot > 10000) {
            lastShot = now;
            snapshot(d, w, ht);
            mark("Gerakan, foto disimpan");
        } else if (!motion && !state.equals(lastState) && state.length() > 0) mark(state);
        lastState = state;
    }

    private void snapshot(byte[] d, int w, int ht) {
        try {
            File f = new File(dir(a), "foto_" + System.currentTimeMillis() + ".jpg");
            java.io.FileOutputStream o = new java.io.FileOutputStream(f);
            new YuvImage(d, ImageFormat.NV21, w, ht, null).compressToJpeg(new Rect(0, 0, w, ht), 85, o);
            o.close();
            int r = rotationNow() % 360;
            android.media.ExifInterface x = new android.media.ExifInterface(f.getPath());
            x.setAttribute("Orientation", r == 90 ? "6" : r == 180 ? "3" : r == 270 ? "8" : "1");
            x.saveAttributes();
            MediaScannerConnection.scanFile(a.getApplicationContext(), new String[]{f.getPath()}, null, null);
        } catch (Exception ignored) { }
    }

    /** Penanda waktu relatif terhadap awal rekaman. */
    private void mark(String s) {
        try {
            java.io.FileWriter o = new java.io.FileWriter(new File(dir(a), "timeline_" + startMs + ".txt"), true);
            o.write(time((System.currentTimeMillis() - startMs) / 1000) + "  " + s + "\n");
            o.close();
        } catch (java.io.IOException ignored) { }
    }

    public static File dir(Context c) {
        File d = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "NIGHTWATCH");
        if ((d.isDirectory() || d.mkdirs()) && d.canWrite()) return d;
        d = new File(c.getExternalFilesDir(null), "rekaman");
        d.mkdirs();
        return d;
    }

    public boolean busy() { return rec != null || count != null; }

    public void start() {
        if (busy()) return;
        if (a.checkSelfPermission("android.permission.WRITE_EXTERNAL_STORAGE") != 0) {
            a.requestPermissions(new String[]{"android.permission.WRITE_EXTERNAL_STORAGE"}, 77);
            Toast.makeText(a, "Izinkan penyimpanan, lalu tekan rekam lagi.", Toast.LENGTH_LONG).show();
            return;
        }
        count = Ui.text(a, "", 110, Color.WHITE, true);
        count.setGravity(Gravity.CENTER);
        count.setShadowLayer(24f, 0, 0, Ui.RED);
        host.addView(count, new FrameLayout.LayoutParams(-1, -1));
        n = 3;
        tick.run();
    }

    private final Runnable tick = new Runnable() {
        public void run() {
            if (n < 0) { host.removeView(count); count = null; begin(); return; }
            count.setText(String.valueOf(n--));
            count.setScaleX(1.8f); count.setScaleY(1.8f); count.setAlpha(0f);
            count.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(450).start();
            h.postDelayed(this, 1000);
        }
    };

    private void begin() {
        rec = create(dir(a), new SegmentRecorder.Listener() {
            public void onSegment(File f) {
                MediaScannerConnection.scanFile(a.getApplicationContext(), new String[]{f.getAbsolutePath()}, null, null);
            }
            public void onError(final String m) {
                h.post(new Runnable() { public void run() {
                    stop();
                    Toast.makeText(a, m, Toast.LENGTH_LONG).show();
                } });
            }
            public int rotation() { return rotationNow(); }
        });
        startMs = System.currentTimeMillis();
        bubble = Ui.text(a, "", 14, Color.WHITE, true);
        bubble.setPadding(Ui.dp(a, 14), Ui.dp(a, 9), Ui.dp(a, 14), Ui.dp(a, 9));
        bubble.setBackground(Ui.shape(a, 0xE6C81E3A, 0x66FFFFFF, 30));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        lp.setMargins(Ui.dp(a, 12), Ui.dp(a, 60), 0, 0);
        host.addView(bubble, lp);
        bubble.setOnTouchListener(new View.OnTouchListener() {   // geser = pindah, ketuk = stop
            float x, y, tx, ty;
            public boolean onTouch(View v, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    x = e.getRawX(); y = e.getRawY(); tx = v.getTranslationX(); ty = v.getTranslationY();
                } else if (e.getAction() == MotionEvent.ACTION_MOVE) {
                    v.setTranslationX(tx + e.getRawX() - x); v.setTranslationY(ty + e.getRawY() - y);
                } else if (e.getAction() == MotionEvent.ACTION_UP
                        && Math.abs(e.getRawX() - x) + Math.abs(e.getRawY() - y) < Ui.dp(a, 10)) stop();
                return true;
            }
        });
        clock.run();
    }

    private final Runnable clock = new Runnable() {
        public void run() {
            if (bubble == null) return;
            bubble.setText("\u25CF REC " + time((System.currentTimeMillis() - startMs) / 1000) + "  \u25A0");
            h.postDelayed(this, 500);
        }
    };

    public static String time(long s) {
        return String.format(java.util.Locale.US, "%02d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
    }

    public void stop() {
        h.removeCallbacks(tick); h.removeCallbacks(clock);
        if (count != null) { host.removeView(count); count = null; }
        if (bubble != null) { host.removeView(bubble); bubble = null; }
        startMs = 0;
        if (info != null) { host.removeView(info); info = null; }
        if (track != null) { host.removeView(track); track = null; }
        lastLook = 0;
        SegmentRecorder r = rec;
        rec = null;
        if (r != null) { r.stop(); Toast.makeText(a, "Video tersimpan di Folder", Toast.LENGTH_SHORT).show(); }
    }
}
