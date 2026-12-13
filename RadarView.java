package com.nightwatch.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.SweepGradient;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** Radar beranimasi: cincin, sapuan cahaya berputar, dan titik yang menyala saat tersapu. */
public class RadarView extends View {
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sweepPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[][] blips = {{35f, 0.58f}, {140f, 0.78f}, {235f, 0.42f}, {305f, 0.68f}};
    private SweepGradient sweep;
    private ValueAnimator anim;
    private float angle = 0f;
    private final float d;

    public RadarView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(1f * d);
        ring.setColor(0x402DD4FF);
        fill.setColor(0x142DD4FF);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(2f * d);
        edge.setColor(0xFF2DD4FF);
        edge.setStrokeCap(Paint.Cap.ROUND);
    }

    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float cx = w / 2f, cy = h / 2f;
        sweep = new SweepGradient(cx, cy, new int[]{0x002DD4FF, 0x002DD4FF, 0xAA2DD4FF}, new float[]{0f, 0.72f, 1f});
        sweepPaint.setShader(sweep);
    }

    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        anim = ValueAnimator.ofFloat(0f, 360f);
        anim.setDuration(4200);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator a) { angle = (Float) a.getAnimatedValue(); invalidate(); }
        });
        anim.start();
    }

    protected void onDetachedFromWindow() {
        if (anim != null) anim.cancel();
        super.onDetachedFromWindow();
    }

    protected void onDraw(Canvas c) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float r = Math.min(cx, cy) - 2f * d;
        c.drawCircle(cx, cy, r, fill);
        c.drawCircle(cx, cy, r, ring);
        c.drawCircle(cx, cy, r * 0.66f, ring);
        c.drawCircle(cx, cy, r * 0.33f, ring);
        c.drawLine(cx - r, cy, cx + r, cy, ring);
        c.drawLine(cx, cy - r, cx, cy + r, ring);

        c.save();
        c.rotate(angle, cx, cy);
        c.drawCircle(cx, cy, r, sweepPaint);
        c.drawLine(cx, cy, cx + r, cy, edge);
        c.restore();

        for (int i = 0; i < blips.length; i++) {
            float delta = (angle - blips[i][0] + 360f) % 360f;
            if (delta > 170f) continue;
            float a = 1f - delta / 170f;
            double rad = Math.toRadians(blips[i][0]);
            float bx = cx + (float) Math.cos(rad) * r * blips[i][1];
            float by = cy + (float) Math.sin(rad) * r * blips[i][1];
            dot.setColor(((int) (70 * a) << 24) | 0x0034F5A0);
            c.drawCircle(bx, by, 9f * d, dot);
            dot.setColor(((int) (255 * a) << 24) | 0x0034F5A0);
            c.drawCircle(bx, by, 3.5f * d, dot);
        }
        dot.setColor(0xFFFFFFFF);
        c.drawCircle(cx, cy, 3.5f * d, dot);
    }
}
