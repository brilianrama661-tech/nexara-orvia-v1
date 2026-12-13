package com.nightwatch.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Sistem desain NIGHTWATCH: warna, komponen, ikon, tab bawah. Semua digambar lewat kode (tanpa file gambar). */
public final class Ui {
    private Ui() { }

    public static final int BG_TOP = 0xFF0B1A33, BG_BOTTOM = 0xFF050912;
    public static final int CYAN = 0xFF2DD4FF, BLUE = 0xFF3B82F6, GREEN = 0xFF34F5A0, RED = 0xFFFF4D6A, AMBER = 0xFFFFC66D;
    public static final int TEXT = 0xFFF2F6FC, MUTED = 0xFF8A9BB5, DIM = 0xFF5B6B85;
    public static final int STROKE = 0x26FFFFFF;

    public static int dp(Context c, float n) { return (int) (n * c.getResources().getDisplayMetrics().density + 0.5f); }

    public static GradientDrawable shape(Context c, int fill, int stroke, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(c, radiusDp));
        if (stroke != 0) d.setStroke(dp(c, 1), stroke);
        return d;
    }

    public static GradientDrawable grad(Context c, int a, int b, float radiusDp, GradientDrawable.Orientation o) {
        GradientDrawable d = new GradientDrawable(o, new int[]{a, b});
        d.setCornerRadius(dp(c, radiusDp));
        return d;
    }

    public static GradientDrawable pageBg() {
        return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{BG_TOP, BG_BOTTOM});
    }

    public static void style(Activity a) {
        a.getWindow().setStatusBarColor(BG_TOP);
        a.getWindow().setNavigationBarColor(BG_BOTTOM);
    }

    public static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    /** Label kecil huruf besar berjarak, untuk judul seksi. */
    public static TextView label(Context c, String s, int color) {
        TextView t = text(c, s, 10.5f, color, true);
        t.setLetterSpacing(0.16f);
        return t;
    }

    public static View space(Context c, int hDp) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(c, hDp)));
        return v;
    }

    /** Kapsul kecil bertinta: isi transparan warna aksen. */
    public static TextView chip(Context c, String s, int color) {
        TextView t = text(c, s, 10.5f, color, true);
        t.setGravity(Gravity.CENTER);
        t.setLetterSpacing(0.06f);
        t.setPadding(dp(c, 11), dp(c, 6), dp(c, 11), dp(c, 6));
        t.setBackground(shape(c, (color & 0x00FFFFFF) | 0x26000000, (color & 0x00FFFFFF) | 0x55000000, 16));
        return t;
    }

    /** Kartu kaca gelap dengan border tipis. */
    public static LinearLayout card(Context c, float padDp) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        int p = dp(c, padDp);
        l.setPadding(p, p, p, p);
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF14233C, 0xFF0E192C});
        d.setCornerRadius(dp(c, 22));
        d.setStroke(dp(c, 1), STROKE);
        l.setBackground(d);
        return l;
    }

    /** Tombol gradasi berbentuk kapsul dengan ikon + teks. */
    public static LinearLayout button(Context c, String label, int icon, int c1, int c2, int textColor) {
        LinearLayout b = new LinearLayout(c);
        b.setGravity(Gravity.CENTER);
        b.setBackground(grad(c, c1, c2, 28, GradientDrawable.Orientation.LEFT_RIGHT));
        b.setClickable(true);
        if (icon >= 0) {
            IconView ic = new IconView(c, icon, textColor);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(c, 20), dp(c, 20));
            lp.rightMargin = dp(c, 8);
            b.addView(ic, lp);
        }
        TextView t = text(c, label, 15, textColor, true);
        t.setTag("label");
        b.addView(t);
        press(b);
        return b;
    }

    public static void setButtonLabel(View button, String s) {
        View t = button.findViewWithTag("label");
        if (t instanceof TextView) ((TextView) t).setText(s);
    }

    /** Efek tekan: mengecil sedikit lalu kembali. */
    public static void press(View v) {
        v.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View x, MotionEvent e) {
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) x.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90).start();
                else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) x.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
                return false;
            }
        });
    }

    /** Muncul berurutan: geser naik sambil memudar masuk. */
    public static void reveal(View... views) {
        for (int i = 0; i < views.length; i++) {
            View v = views[i];
            v.setAlpha(0f);
            v.setTranslationY(dp(v.getContext(), 18));
            v.animate().alpha(1f).translationY(0f).setStartDelay(70L * i).setDuration(450)
                    .setInterpolator(new DecelerateInterpolator()).start();
        }
    }

    /** Baris menu: tile ikon gradasi, judul, subjudul, panah. */
    public static LinearLayout menuRow(Context c, int icon, int c1, int c2, String title, String sub, View.OnClickListener l) {
        LinearLayout row = card(c, 14);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout tile = new FrameLayout(c);
        tile.setBackground(grad(c, c1, c2, 16, GradientDrawable.Orientation.TL_BR));
        tile.addView(new IconView(c, icon, Color.WHITE), new FrameLayout.LayoutParams(dp(c, 24), dp(c, 24), Gravity.CENTER));
        row.addView(tile, new LinearLayout.LayoutParams(dp(c, 50), dp(c, 50)));
        LinearLayout tx = new LinearLayout(c);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(dp(c, 14), 0, dp(c, 8), 0);
        tx.addView(text(c, title, 15.5f, TEXT, true));
        TextView s = text(c, sub, 12, MUTED, false);
        s.setPadding(0, dp(c, 2), 0, 0);
        tx.addView(s);
        row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(new IconView(c, IconView.CHEV, DIM), new LinearLayout.LayoutParams(dp(c, 18), dp(c, 18)));
        row.setClickable(true);
        row.setOnClickListener(l);
        press(row);
        return row;
    }

    /** Tombol bulat kaca berisi ikon. */
    public static FrameLayout roundButton(Context c, int icon, int sizeDp, int iconDp) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(shape(c, 0x99101B30, 0x40FFFFFF, sizeDp / 2f));
        f.addView(new IconView(c, icon, Color.WHITE), new FrameLayout.LayoutParams(dp(c, iconDp), dp(c, iconDp), Gravity.CENTER));
        f.setClickable(true);
        f.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        press(f);
        return f;
    }

    public static void styleToggle(Context c, FrameLayout btn, boolean on, int accent, boolean slashed) {
        btn.setBackground(on ? shape(c, (accent & 0x00FFFFFF) | 0x33000000, (accent & 0x00FFFFFF) | 0xAA000000, 26)
                             : shape(c, 0x99101B30, 0x40FFFFFF, 26));
        ((IconView) btn.getChildAt(0)).set(on ? accent : Color.WHITE, slashed);
    }

    /** Kolom isian dengan ikon di kiri dan highlight saat fokus. */
    public static class Field {
        public final LinearLayout view;
        public final EditText edit;
        Field(LinearLayout v, EditText e) { view = v; edit = e; }
    }

    public static Field field(final Context c, int icon, String hint, String value, int inputType) {
        final LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(shape(c, 0xFF0A1322, STROKE, 16));
        row.setPadding(dp(c, 16), 0, dp(c, 12), 0);
        final IconView ic = new IconView(c, icon, MUTED);
        row.addView(ic, new LinearLayout.LayoutParams(dp(c, 20), dp(c, 20)));
        EditText e = new EditText(c);
        e.setBackground(null);
        e.setHint(hint);
        e.setHintTextColor(DIM);
        e.setTextColor(TEXT);
        e.setTextSize(15);
        e.setSingleLine(true);
        e.setInputType(inputType);
        e.setText(value);
        e.setPadding(dp(c, 12), 0, 0, 0);
        e.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            public void onFocusChange(View v, boolean f) {
                row.setBackground(shape(c, 0xFF0A1322, f ? 0xAA2DD4FF : STROKE, 16));
                ic.set(f ? CYAN : MUTED, false);
            }
        });
        row.addView(e, new LinearLayout.LayoutParams(0, -1, 1f));
        return new Field(row, e);
    }

    /** Kunci Wi-Fi performa tinggi: mencegah Wi-Fi masuk mode hemat daya yang bikin video patah-patah. */
    public static android.net.wifi.WifiManager.WifiLock wifiLock(Context c, String tag) {
        try {
            android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            android.net.wifi.WifiManager.WifiLock l = wm.createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF, tag);
            l.setReferenceCounted(false);
            l.acquire();
            return l;
        } catch (Exception e) {
            return null;
        }
    }

    public static void unlock(android.net.wifi.WifiManager.WifiLock l) {
        try { if (l != null && l.isHeld()) l.release(); } catch (Exception ignored) { }
    }

    public static final int NUMBER_DECIMAL = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL;

    // ---------- tab bawah melayang ----------
    public static View navBar(final Activity a, int active) {
        LinearLayout nav = new LinearLayout(a);
        nav.setGravity(Gravity.CENTER);
        nav.setPadding(dp(a, 8), dp(a, 8), dp(a, 8), dp(a, 8));
        nav.setBackground(shape(a, 0xF2101B30, 0x33FFFFFF, 32));
        nav.setElevation(dp(a, 12));
        int[] icons = {IconView.HOME, IconView.CAM, IconView.MON, IconView.SET, IconView.FOLDER};
        String[] names = {"Beranda", "Kamera", "Monitor", "Setelan", "Folder"};
        for (final int i : new int[]{0, 1, 2, 4, 3}) {
            final int idx = i;
            LinearLayout it = new LinearLayout(a);
            it.setGravity(Gravity.CENTER);
            it.setClickable(true);
            boolean on = i == active;
            if (on) it.setBackground(grad(a, CYAN, BLUE, 24, GradientDrawable.Orientation.LEFT_RIGHT));
            int col = on ? 0xFF04101F : MUTED;
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(a, 22), dp(a, 22));
            it.addView(new IconView(a, icons[i], col), ip);
            if (on) {
                TextView t = text(a, names[i], 13, col, true);
                t.setPadding(dp(a, 8), 0, 0, 0);
                it.addView(t);
            }
            it.setPadding(dp(a, 6), dp(a, 11), dp(a, 6), dp(a, 11));
            nav.addView(it, new LinearLayout.LayoutParams(0, -2, on ? 2.3f : 1f));
            it.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { go(a, idx); } });
            press(it);
        }
        return nav;
    }

    public static FrameLayout.LayoutParams navParams(Context c) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        lp.setMargins(dp(c, 16), 0, dp(c, 16), dp(c, 14));
        return lp;
    }

    public static void go(Activity a, int idx) {
        Class<?> t = idx == 0 ? MainActivity.class : idx == 1 ? CameraActivity.class
                : idx == 2 ? HubActivity.class : idx == 4 ? FolderActivity.class : SettingsActivity.class;
        if (a.getClass() == t) return;
        Intent i = new Intent(a, t);
        if (t == MainActivity.class) i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        try {
            a.startActivity(i);
        } catch (Throwable e) {
            NwApp.saveError(a, NwApp.describe(e, "Ui.go -> " + t.getSimpleName()));
            android.widget.Toast.makeText(a, "Gagal membuka layar: " + e.getMessage(), android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        if (!(a instanceof MainActivity)) a.finish();
        a.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    // ---------- ikon garis ----------
    public static class IconView extends View {
        public static final int HOME = 0, CAM = 1, MON = 2, SET = 3, FULL = 4, EXIT = 5, SOUND = 6, MIC = 7,
                TARGET = 8, WIFI = 9, SHIELD = 10, LOCK = 11, CHEV = 12, PLUS = 13, CLOSE = 14, BOLT = 15, EYE = 16,
                ASPECT = 17, WAVE = 18, SPEAKER = 19, BOOK = 20, DOC = 21, TOOL = 22, FOLDER = 23;
        private int kind, color;
        private boolean slashed = false;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        public IconView(Context c, int kind, int color) {
            super(c);
            this.kind = kind; this.color = color;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(1.9f);
        }

        public void set(int color, boolean slashed) { this.color = color; this.slashed = slashed; invalidate(); }

        protected void onDraw(Canvas c) {
            c.scale(getWidth() / 24f, getHeight() / 24f);
            p.setColor(color);
            path.reset();
            switch (kind) {
                case HOME:
                    path.moveTo(3, 11); path.lineTo(12, 3); path.lineTo(21, 11);
                    path.moveTo(5, 10); path.lineTo(5, 20); path.lineTo(10, 20); path.lineTo(10, 14);
                    path.lineTo(14, 14); path.lineTo(14, 20); path.lineTo(19, 20); path.lineTo(19, 10);
                    break;
                case CAM:
                    c.drawRoundRect(new RectF(3, 7, 15, 17), 2.5f, 2.5f, p);
                    path.moveTo(15, 11); path.lineTo(21, 8); path.lineTo(21, 16); path.lineTo(15, 13);
                    break;
                case MON:
                    c.drawRoundRect(new RectF(3, 4, 21, 16), 2.5f, 2.5f, p);
                    path.moveTo(12, 16); path.lineTo(12, 20); path.moveTo(8, 20); path.lineTo(16, 20);
                    break;
                case SET:
                    path.moveTo(3, 6); path.lineTo(21, 6);
                    path.moveTo(3, 12); path.lineTo(21, 12);
                    path.moveTo(3, 18); path.lineTo(21, 18);
                    c.drawCircle(15, 6, 2.2f, p); c.drawCircle(8, 12, 2.2f, p); c.drawCircle(16, 18, 2.2f, p);
                    break;
                case FULL:
                    path.moveTo(4, 9); path.lineTo(4, 4); path.lineTo(9, 4);
                    path.moveTo(15, 4); path.lineTo(20, 4); path.lineTo(20, 9);
                    path.moveTo(20, 15); path.lineTo(20, 20); path.lineTo(15, 20);
                    path.moveTo(9, 20); path.lineTo(4, 20); path.lineTo(4, 15);
                    break;
                case EXIT:
                    path.moveTo(4, 9); path.lineTo(9, 9); path.lineTo(9, 4);
                    path.moveTo(15, 4); path.lineTo(15, 9); path.lineTo(20, 9);
                    path.moveTo(20, 15); path.lineTo(15, 15); path.lineTo(15, 20);
                    path.moveTo(9, 20); path.lineTo(9, 15); path.lineTo(4, 15);
                    break;
                case SOUND:
                    path.moveTo(4, 9); path.lineTo(8, 9); path.lineTo(13, 5); path.lineTo(13, 19);
                    path.lineTo(8, 15); path.lineTo(4, 15); path.close();
                    if (!slashed) {
                        c.drawArc(new RectF(9, 8, 17, 16), -50, 100, false, p);
                        c.drawArc(new RectF(7, 5, 21, 19), -50, 100, false, p);
                    } else {
                        path.moveTo(17, 9); path.lineTo(22, 15); path.moveTo(22, 9); path.lineTo(17, 15);
                    }
                    break;
                case MIC:
                    c.drawRoundRect(new RectF(9, 3, 15, 13), 3f, 3f, p);
                    c.drawArc(new RectF(6, 7, 18, 18), 0, 180, false, p);
                    path.moveTo(12, 18); path.lineTo(12, 21); path.moveTo(9, 21); path.lineTo(15, 21);
                    break;
                case TARGET:
                    c.drawCircle(12, 12, 6.5f, p);
                    path.moveTo(12, 2); path.lineTo(12, 5); path.moveTo(12, 19); path.lineTo(12, 22);
                    path.moveTo(2, 12); path.lineTo(5, 12); path.moveTo(19, 12); path.lineTo(22, 12);
                    p.setStyle(Paint.Style.FILL);
                    c.drawCircle(12, 12, 1.8f, p);
                    p.setStyle(Paint.Style.STROKE);
                    break;
                case WIFI:
                    c.drawArc(new RectF(7, 14, 17, 24), -135, 90, false, p);
                    c.drawArc(new RectF(3, 10, 21, 28), -135, 90, false, p);
                    c.drawArc(new RectF(-1, 6, 25, 32), -135, 90, false, p);
                    p.setStyle(Paint.Style.FILL);
                    c.drawCircle(12, 19, 1.3f, p);
                    p.setStyle(Paint.Style.STROKE);
                    break;
                case SHIELD:
                    path.moveTo(12, 3); path.lineTo(20, 6); path.lineTo(20, 12);
                    path.cubicTo(20, 17, 16, 20, 12, 21); path.cubicTo(8, 20, 4, 17, 4, 12);
                    path.lineTo(4, 6); path.close();
                    path.moveTo(9, 12); path.lineTo(11, 14); path.lineTo(15, 10);
                    break;
                case LOCK:
                    c.drawRoundRect(new RectF(5, 11, 19, 21), 2.5f, 2.5f, p);
                    c.drawArc(new RectF(8, 4, 16, 12), 180, 180, false, p);
                    path.moveTo(8, 8); path.lineTo(8, 11); path.moveTo(16, 8); path.lineTo(16, 11);
                    break;
                case CHEV:
                    path.moveTo(9, 5); path.lineTo(16, 12); path.lineTo(9, 19);
                    break;
                case FOLDER:
                    path.moveTo(3, 6); path.lineTo(9, 6); path.lineTo(11, 8); path.lineTo(21, 8);
                    path.lineTo(21, 19); path.lineTo(3, 19); path.close();
                    break;
                case PLUS:
                    path.moveTo(12, 5); path.lineTo(12, 19); path.moveTo(5, 12); path.lineTo(19, 12);
                    break;
                case CLOSE:
                    path.moveTo(6, 6); path.lineTo(18, 18); path.moveTo(18, 6); path.lineTo(6, 18);
                    break;
                case BOLT:
                    path.moveTo(13, 3); path.lineTo(5, 13); path.lineTo(11, 13); path.lineTo(10, 21);
                    path.lineTo(19, 10); path.lineTo(13, 10); path.close();
                    break;
                case EYE:
                    c.drawOval(new RectF(2, 6, 22, 18), p);
                    c.drawCircle(12, 12, 3f, p);
                    break;
                case ASPECT:
                    c.drawRoundRect(new RectF(2.5f, 5, 21.5f, 19), 2.5f, 2.5f, p);
                    path.moveTo(8, 10); path.lineTo(8, 8); path.lineTo(10, 8);
                    path.moveTo(14, 8); path.lineTo(16, 8); path.lineTo(16, 10);
                    path.moveTo(16, 14); path.lineTo(16, 16); path.lineTo(14, 16);
                    path.moveTo(10, 16); path.lineTo(8, 16); path.lineTo(8, 14);
                    break;
                case WAVE:
                    path.moveTo(2, 12); path.lineTo(6, 12); path.lineTo(8.5f, 4); path.lineTo(12, 20);
                    path.lineTo(15, 8); path.lineTo(17, 12); path.lineTo(22, 12);
                    break;
                case SPEAKER:
                    c.drawRoundRect(new RectF(5, 2.5f, 19, 21.5f), 3f, 3f, p);
                    c.drawCircle(12, 14.5f, 3.8f, p);
                    p.setStyle(Paint.Style.FILL);
                    c.drawCircle(12, 7f, 1.3f, p);
                    c.drawCircle(12, 14.5f, 1.2f, p);
                    p.setStyle(Paint.Style.STROKE);
                    if (slashed) { path.moveTo(3, 3); path.lineTo(21, 21); }
                    break;
                case BOOK:
                    path.moveTo(3.5f, 5); path.lineTo(11, 6.5f); path.lineTo(11, 19.5f); path.lineTo(3.5f, 18); path.close();
                    path.moveTo(20.5f, 5); path.lineTo(13, 6.5f); path.lineTo(13, 19.5f); path.lineTo(20.5f, 18); path.close();
                    break;
                case DOC:
                    path.moveTo(6, 3); path.lineTo(14, 3); path.lineTo(19, 8); path.lineTo(19, 21); path.lineTo(6, 21); path.close();
                    path.moveTo(14, 3); path.lineTo(14, 8); path.lineTo(19, 8);
                    path.moveTo(9, 13); path.lineTo(16, 13); path.moveTo(9, 17); path.lineTo(16, 17);
                    break;
                case TOOL:
                    c.drawRoundRect(new RectF(3, 8, 21, 20), 2.5f, 2.5f, p);
                    path.moveTo(9, 8); path.lineTo(9, 5); path.lineTo(15, 5); path.lineTo(15, 8);
                    path.moveTo(3, 14); path.lineTo(21, 14);
                    path.moveTo(10.5f, 12); path.lineTo(13.5f, 12); path.lineTo(13.5f, 16); path.lineTo(10.5f, 16); path.close();
                    break;
            }
            c.drawPath(path, p);
        }
    }
}
