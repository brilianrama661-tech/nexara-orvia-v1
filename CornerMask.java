package com.nightwatch.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Lapisan di atas SurfaceView/video: membulatkan sudut (fillColor) dan menggambar border tipis. */
public class CornerMask extends View {
    private final Paint fillP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path corners = new Path();
    private final RectF rect = new RectF();
    private final float radius;
    private final boolean fillCorners;

    public CornerMask(Context c, int fillColor, float radiusDp, int borderColor) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        radius = radiusDp * d;
        fillCorners = (fillColor >>> 24) != 0;
        fillP.setColor(fillColor);
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(1f * d);
        border.setColor(borderColor);
        setClickable(false);
    }

    protected void onSizeChanged(int w, int h, int ow, int oh) {
        corners.reset();
        Path all = new Path();
        all.addRect(0, 0, w, h, Path.Direction.CW);
        Path rr = new Path();
        rr.addRoundRect(new RectF(0, 0, w, h), radius, radius, Path.Direction.CW);
        all.op(rr, Path.Op.DIFFERENCE);
        corners.set(all);
        rect.set(0.5f, 0.5f, w - 0.5f, h - 0.5f);
    }

    protected void onDraw(Canvas c) {
        if (fillCorners) c.drawPath(corners, fillP);
        c.drawRoundRect(rect, radius, radius, border);
    }
}
