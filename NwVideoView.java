package com.nightwatch.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

/**
 * Menampilkan frame dengan rotasi, pinch-zoom ke titik jari, geser, double-tap, kotak gerak (hijau) dan lingkaran ORB.
 * Frame boleh dikirim dari thread mana pun: tampilan digambar sinkron dengan vsync, jadi tidak menumpuk dan tidak patah-patah.
 * Mode FIT = gambar utuh (seperti YouTube), FILL = isi seluruh layar (tepi terpotong).
 */
public class NwVideoView extends View {
    public static final int FIT = 0, FILL = 1;

    private volatile Bitmap bmp;
    private volatile int rot = 0;
    private volatile float[] boxes = new float[0];
    private volatile float[] orbs = new float[0];
    private boolean showBoxes = true, showOrbs = true;
    private int mode = FIT;
    private float zoom = 1f, zoomTarget = 1f, panX = 0f, panY = 0f;
    private final Matrix m = new Matrix();
    private final RectF rf = new RectF();
    private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint boxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orbText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ScaleGestureDetector scaler;
    private final GestureDetector gestures;
    private final float density;
    private Runnable tapListener;
    public void setOnTapListener(Runnable r) { tapListener = r; }

    public NwVideoView(Context c) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        setBackgroundColor(0xFF000000);
        bmpPaint.setFilterBitmap(true);
        boxPaint.setStyle(Paint.Style.STROKE);
        boxPaint.setColor(0xFF2BFF6A);
        boxPaint.setStrokeWidth(2f * density);
        labelBg.setColor(0xFF2BFF6A);
        labelText.setColor(Color.BLACK);
        labelText.setTextSize(10f * density);
        labelText.setFakeBoldText(true);
        orbPaint.setStyle(Paint.Style.STROKE);
        orbPaint.setColor(0xFFD16BFF);
        orbPaint.setStrokeWidth(2f * density);
        orbText.setColor(0xFFD16BFF);
        orbText.setTextSize(10f * density);
        orbText.setFakeBoldText(true);
        orbText.setTextAlign(Paint.Align.CENTER);

        scaler = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            public boolean onScale(ScaleGestureDetector d) {
                float nz = clamp(zoom * d.getScaleFactor(), 1f, 6f);
                float real = nz / zoom;
                // titik di bawah jari tetap diam saat dicubit
                float fx = d.getFocusX() - getWidth() / 2f, fy = d.getFocusY() - getHeight() / 2f;
                panX = fx - (fx - panX) * real;
                panY = fy - (fy - panY) * real;
                zoom = nz;
                zoomTarget = nz;
                invalidate();
                return true;
            }
        });
        gestures = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            public boolean onDown(MotionEvent e) { return true; }
            public boolean onSingleTapConfirmed(MotionEvent e) { if (tapListener != null) tapListener.run(); return true; }
            public boolean onDoubleTap(MotionEvent e) {
                if (zoomTarget > 1.05f) {
                    zoomTarget = 1f;
                    panX = 0f; panY = 0f;
                } else {
                    zoomTarget = mode == FIT ? fillZoom() : 2f;
                    if (zoomTarget <= 1.05f) zoomTarget = 2f;
                }
                invalidate();
                return true;
            }
            public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                if (zoom > 1.01f) { panX -= dx; panY -= dy; invalidate(); }
                return true;
            }
        });
    }

    private static float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }

    public void setShowBoxes(boolean on) { showBoxes = on; invalidate(); }
    public void setShowOrbs(boolean on) { showOrbs = on; invalidate(); }
    public int getScaleMode() { return mode; }

    private long alarmSampai = 0;
    public void alarm() {
        alarmSampai = System.currentTimeMillis() + 3000;
        invalidate();
        postInvalidateDelayed(3100);
    }

    public void draw(Canvas c) {
        super.draw(c);
        if (System.currentTimeMillis() < alarmSampai) {
            Paint p = new Paint();
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(12, getWidth() * 0.04f));
            p.setColor(0xFFFF1F3D);
            c.drawRect(0, 0, getWidth(), getHeight(), p);
        }
    }

    public void setScaleMode(int md) {
        mode = md;
        zoom = 1f; zoomTarget = 1f; panX = 0f; panY = 0f;
        invalidate();
    }

    /** Aman dipanggil dari thread decoder. */
    public void setFrame(Bitmap b, int rotation, float[] bx, float[] ob) {
        bmp = b; rot = rotation; boxes = bx; orbs = ob;
        postInvalidateOnAnimation();
    }

    public void clearFrame() {
        bmp = null; boxes = new float[0]; orbs = new float[0];
        postInvalidateOnAnimation();
    }

    public boolean onTouchEvent(MotionEvent e) {
        scaler.onTouchEvent(e);
        if (!scaler.isInProgress()) gestures.onTouchEvent(e);
        return true;
    }

    private float fillZoom() {
        Bitmap b = bmp;
        if (b == null || getWidth() == 0) return 2f;
        int r = rot;
        boolean swap = r == 90 || r == 270;
        float rw = swap ? b.getHeight() : b.getWidth();
        float rh = swap ? b.getWidth() : b.getHeight();
        float fit = Math.min(getWidth() / rw, getHeight() / rh);
        float fill = Math.max(getWidth() / rw, getHeight() / rh);
        return fill / fit;
    }

    protected void onDraw(Canvas canvas) {
        int vw = getWidth(), vh = getHeight();
        Bitmap b = bmp;
        if (b == null || vw == 0 || vh == 0) return;
        int r = rot;
        float[] bxs = boxes, obs = orbs;
        float bw = b.getWidth(), bh = b.getHeight();
        boolean swap = r == 90 || r == 270;
        float rw = swap ? bh : bw, rh = swap ? bw : bh;
        float base = mode == FILL ? Math.max(vw / rw, vh / rh) : Math.min(vw / rw, vh / rh);

        // zoom halus menuju target (double-tap)
        float diff = zoomTarget - zoom;
        if (Math.abs(diff) > 0.002f) { zoom += diff * 0.25f; postInvalidateOnAnimation(); }
        else zoom = zoomTarget;

        float s = base * zoom;
        float maxX = Math.max(0f, (rw * s - vw) / 2f), maxY = Math.max(0f, (rh * s - vh) / 2f);
        panX = clamp(panX, -maxX, maxX);
        panY = clamp(panY, -maxY, maxY);

        m.reset();
        m.postTranslate(-bw / 2f, -bh / 2f);
        m.postRotate(r);
        m.postScale(s, s);
        m.postTranslate(vw / 2f + panX, vh / 2f + panY);
        canvas.save();
        canvas.concat(m);
        canvas.drawBitmap(b, 0, 0, bmpPaint);
        canvas.restore();

        if (showBoxes) {
            for (int i = 0; i + 3 < bxs.length; i += 4) {
                rf.set(bxs[i] * bw, bxs[i + 1] * bh, bxs[i + 2] * bw, bxs[i + 3] * bh);
                m.mapRect(rf); // kotak ikut rotasi, zoom, dan geser yang sama dengan video
                canvas.drawRect(rf, boxPaint);
                String label = rf.height() >= rf.width() * 1.25f ? "KEMUNGKINAN ORANG" : "OBJEK BERGERAK";
                float tw = labelText.measureText(label) + 8f * density;
                float th = 14f * density;
                float ly = rf.top - th < 0 ? rf.top : rf.top - th;
                canvas.drawRect(rf.left, ly, rf.left + tw, ly + th, labelBg);
                canvas.drawText(label, rf.left + 4f * density, ly + th - 4f * density, labelText);
            }
        }
        if (showOrbs) {
            for (int i = 0; i + 3 < obs.length; i += 4) {
                rf.set(obs[i] * bw, obs[i + 1] * bh, obs[i + 2] * bw, obs[i + 3] * bh);
                m.mapRect(rf);
                float rad = Math.max(rf.width(), rf.height()) / 2f + 6f * density;
                canvas.drawCircle(rf.centerX(), rf.centerY(), rad, orbPaint);
                canvas.drawText("ORB", rf.centerX(), rf.centerY() - rad - 4f * density, orbText);
            }
        }
    }
}
