package com.nightwatch.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;
import java.util.Locale;

/** Panel kecil di atas video: lampu EMF, meter suara (EVP), jumlah orb, dan banner saat ada kejadian. */
public class ParaHud extends View {
    private static final int[] LED = {Ui.GREEN, Ui.GREEN, Ui.AMBER, 0xFFFF8A3D, Ui.RED};
    private static final long BANNER_MS = 3500;

    private final float d;
    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lab = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint val = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ban = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private ParaSample s;
    private long lastAt = 0, eventAt = 0, evpAt = 0, orbAt = 0;
    private String eventText = "", lastEvent = "";
    private int eventColor = 0;

    public ParaHud(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        bg.setColor(0xB30A1322);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(1f * d);
        edge.setColor(0x55FFFFFF);
        lab.setColor(Ui.MUTED);
        lab.setTextSize(9.5f * d);
        lab.setFakeBoldText(true);
        val.setColor(Ui.TEXT);
        val.setTextSize(11.5f * d);
        val.setTypeface(Typeface.MONOSPACE);
        val.setFakeBoldText(true);
        val.setTextAlign(Paint.Align.RIGHT);
        ban.setTextSize(10.5f * d);
        ban.setFakeBoldText(true);
        ban.setTextAlign(Paint.Align.CENTER);
        setClickable(false);
    }

    public void update(ParaSample p) {
        s = p;
        long now = System.currentTimeMillis();
        lastAt = now;
        if ((p.flags & ParaSample.F_EVP) != 0) evpAt = now;
        if ((p.flags & ParaSample.F_ORB) != 0) orbAt = now;
        if ((p.flags & ~ParaSample.F_ORB) != 0) {   // orb sendirian cukup masuk log
            eventAt = now;
            eventText = p.eventLabel();
            eventColor = p.eventColor();
            lastEvent = p.timeText() + "  " + p.eventCode();
        }
        postInvalidateOnAnimation();
    }

    private static float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }

    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        r.set(0.5f, 0.5f, w - 0.5f, h - 0.5f);
        c.drawRoundRect(r, 14f * d, 14f * d, bg);
        c.drawRoundRect(r, 14f * d, 14f * d, edge);
        long now = System.currentTimeMillis();
        boolean stale = s == null || now - lastAt > 2500;
        float pad = 11f * d, right = w - pad;
        float y = 22f * d;

        // --- EMF ---
        c.drawText("EMF", pad, y, lab);
        String ev = stale ? "--" : (s.emfOk ? String.format(Locale.US, "%.1f µT", s.emf) : "tanpa sensor");
        c.drawText(ev, right, y, val);
        y += 9f * d;
        int lvl = stale || !s.emfOk ? 0 : s.level;
        float cw = (w - pad * 2 - 4 * 4f * d) / 5f;
        for (int i = 0; i < 5; i++) {
            float x0 = pad + i * (cw + 4f * d);
            r.set(x0, y, x0 + cw, y + 8f * d);
            fill.setColor(i < lvl ? LED[i] : 0x26FFFFFF);
            c.drawRoundRect(r, 3f * d, 3f * d, fill);
        }
        y += 8f * d + 18f * d;

        // --- EVP / suara ---
        boolean evpOn = now - evpAt < 1200;
        lab.setColor(evpOn ? Ui.CYAN : Ui.MUTED);
        c.drawText("EVP", pad, y, lab);
        lab.setColor(Ui.MUTED);
        String dbs = stale ? "--" : String.format(Locale.US, "%.0f dB", s.db);
        c.drawText(dbs, right, y, val);
        y += 9f * d;
        float ratio = stale ? 0f : clamp((s.db + 80f) / 80f, 0f, 1f);
        r.set(pad, y, w - pad, y + 6f * d);
        fill.setColor(0x26FFFFFF);
        c.drawRoundRect(r, 3f * d, 3f * d, fill);
        r.set(pad, y, pad + (w - pad * 2) * ratio, y + 6f * d);
        fill.setColor(evpOn ? Ui.CYAN : 0xFF5FA8D3);
        c.drawRoundRect(r, 3f * d, 3f * d, fill);
        y += 6f * d + 18f * d;

        // --- ORB ---
        boolean orbOn = now - orbAt < 1200;
        lab.setColor(orbOn ? 0xFFD16BFF : Ui.MUTED);
        c.drawText("ORB", pad, y, lab);
        lab.setColor(Ui.MUTED);
        c.drawText(stale ? "--" : String.valueOf(s.orbs), right, y, val);
        y += 10f * d;

        // --- banner kejadian / kejadian terakhir ---
        long age = now - eventAt;
        if (eventAt != 0 && age < BANNER_MS) {
            float a = 0.55f + 0.45f * (float) Math.abs(Math.sin(age / 140.0));
            r.set(pad - 3f * d, y, w - pad + 3f * d, y + 20f * d);
            fill.setColor((eventColor & 0x00FFFFFF) | ((int) (150 * a) << 24));
            c.drawRoundRect(r, 8f * d, 8f * d, fill);
            ban.setColor(0xFFFFFFFF);
            c.drawText(eventText, w / 2f, y + 14f * d, ban);
            postInvalidateOnAnimation();
        } else if (lastEvent.length() > 0) {
            ban.setColor(Ui.MUTED);
            ban.setFakeBoldText(false);
            ban.setTextSize(9.5f * d);
            c.drawText("Terakhir " + lastEvent, w / 2f, y + 12f * d, ban);
            ban.setFakeBoldText(true);
            ban.setTextSize(10.5f * d);
        }
    }
}
