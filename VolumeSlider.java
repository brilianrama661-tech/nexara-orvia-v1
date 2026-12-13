package com.nightwatch.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/** Penggeser volume vertikal. Atas = keras, bawah = pelan. Setiap pindah tingkat langsung memanggil listener (real-time). */
public class VolumeSlider extends View {
    public interface Listener { void onLevel(int level); }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private int max = 15, level = 0;
    private boolean dragging = false, enabledLook = true;
    private Listener listener;

    public VolumeSlider(Context c) {
        super(c);
        setClickable(true);
    }

    public void setListener(Listener l) { listener = l; }
    public boolean isDragging() { return dragging; }
    public int getLevel() { return level; }
    public int getMax() { return max; }

    public void setMax(int m) {
        max = Math.max(1, m);
        if (level > max) level = max;
        invalidate();
    }

    public void setLevel(int v) {
        level = Math.max(0, Math.min(max, v));
        invalidate();
    }

    public void setActive(boolean on) {
        enabledLook = on;
        setAlpha(on ? 1f : 0.4f);
    }

    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float tw = w * 0.34f, pad = w * 0.5f;
        float left = (w - tw) / 2f, right = left + tw;
        float top = pad, bottom = h - pad;
        float frac = level / (float) max;
        float fy = bottom - (bottom - top) * frac;
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        p.setColor(0x33FFFFFF);
        r.set(left, top, right, bottom);
        c.drawRoundRect(r, tw / 2f, tw / 2f, p);
        if (level > 0) {
            p.setShader(new LinearGradient(0, bottom, 0, top, Ui.BLUE, Ui.CYAN, Shader.TileMode.CLAMP));
            r.set(left, fy, right, bottom);
            c.drawRoundRect(r, tw / 2f, tw / 2f, p);
            p.setShader(null);
        }
        p.setColor(0x55000000);
        c.drawCircle(w / 2f, fy + 1.5f, pad * 0.82f, p);
        p.setColor(enabledLook ? 0xFFFFFFFF : 0xFFB8C4D8);
        c.drawCircle(w / 2f, fy, pad * 0.78f, p);
    }

    public boolean onTouchEvent(MotionEvent e) {
        if (!enabledLook) return true;
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            dragging = true;
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        }
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE) {
            float pad = getWidth() * 0.5f;
            float top = pad, bottom = getHeight() - pad;
            float f = 1f - (e.getY() - top) / Math.max(1f, bottom - top);
            int v = Math.round(Math.max(0f, Math.min(1f, f)) * max);
            if (v != level) {
                level = v;
                invalidate();
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                if (listener != null) listener.onLevel(v);
            }
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            dragging = false;
        }
        return true;
    }
}
