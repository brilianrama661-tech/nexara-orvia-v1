package com.nightwatch.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Ikon baterai yang digambar lewat kode: isinya mengikuti persen, berubah warna saat rendah, ada petir saat mengisi. */
public class BatteryView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path bolt = new Path();
    private int level = -1;
    private boolean charging = false;

    public BatteryView(Context c) {
        super(c);
    }

    /** level 0..100, -1 = tidak diketahui. */
    public void set(int level, boolean charging) {
        this.level = level;
        this.charging = charging;
        invalidate();
    }

    public static int colorFor(int level, boolean charging) {
        if (level < 0) return Ui.MUTED;
        if (charging) return Ui.CYAN;
        if (level <= 20) return Ui.RED;
        if (level <= 50) return Ui.AMBER;
        return Ui.GREEN;
    }

    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        int col = colorFor(level, charging);
        float nub = w * 0.08f;
        float bw = w - nub - 1.5f;
        float r = h * 0.28f;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1.5f, h * 0.11f));
        p.setColor(0xCCFFFFFF);
        RectF body = new RectF(1.5f, 1.5f, bw, h - 1.5f);
        c.drawRoundRect(body, r, r, p);
        p.setStyle(Paint.Style.FILL);
        c.drawRoundRect(new RectF(bw + 1.5f, h * 0.32f, w - 0.5f, h * 0.68f), 2f, 2f, p);
        if (level >= 0) {
            float pad = h * 0.2f;
            float fw = (bw - 1.5f - pad * 2) * Math.max(0.06f, level / 100f);
            p.setColor(col);
            c.drawRoundRect(new RectF(1.5f + pad, 1.5f + pad, 1.5f + pad + fw, h - 1.5f - pad), r * 0.5f, r * 0.5f, p);
        }
        if (charging) {
            float cx = bw / 2f + 1f, cy = h / 2f, s = h * 0.34f;
            bolt.reset();
            bolt.moveTo(cx + s * 0.25f, cy - s);
            bolt.lineTo(cx - s * 0.55f, cy + s * 0.1f);
            bolt.lineTo(cx - s * 0.05f, cy + s * 0.1f);
            bolt.lineTo(cx - s * 0.25f, cy + s);
            bolt.lineTo(cx + s * 0.55f, cy - s * 0.1f);
            bolt.lineTo(cx + s * 0.05f, cy - s * 0.1f);
            bolt.close();
            p.setColor(0xFF04101F);
            c.drawPath(bolt, p);
        }
    }
}
