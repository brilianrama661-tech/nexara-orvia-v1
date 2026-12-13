package com.nightwatch.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.widget.Toast;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class SettingsActivity extends Activity {
    public static final String[] QUALITY_NAMES = {"Hemat", "Seimbang", "Tajam"};
    private static final String[] QUALITY_INFO = {
            "480×360, kompresi tinggi. Paling lancar di Wi-Fi lemah dan hemat baterai.",
            "640×480. Pilihan terbaik untuk kebanyakan Wi-Fi rumah.",
            "960×720. Gambar paling detail, butuh Wi-Fi yang kuat."};

    private int dp(float n) { return Ui.dp(this, n); }
    private SharedPreferences prefs;
    private TextView info;
    private final TextView[] seg = new TextView[3];
    public static final String[] SENS_NAMES = {"Rendah", "Sedang", "Tinggi"};
    private static final String[] SENS_INFO = {
            "Hanya lonjakan besar (EMF ≥ 4 µT, suara jauh di atas sunyi). Paling sedikit alarm palsu.",
            "Seimbang (EMF ≥ 2,5 µT). Cocok untuk kebanyakan ruangan.",
            "Sangat peka (EMF ≥ 1,5 µT). Alarm palsu lebih sering, tapi tidak ada yang terlewat."};
    private final TextView[] sseg = new TextView[3];
    private TextView sinfo;

    private void paintChoice(TextView[] tv, int sel) {
        for (int i = 0; i < tv.length; i++) {
            boolean on = i == sel;
            tv[i].setTextColor(on ? 0xFF04101F : Ui.MUTED);
            tv[i].setBackground(on ? Ui.grad(this, Ui.CYAN, Ui.BLUE, 14, android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT) : null);
        }
    }

    /** Baris pilihan (segmen) yang menyimpan indeks pilihan ke prefs. */
    private LinearLayout choice(final String[] labels, final String key, int def) {
        LinearLayout row = new LinearLayout(this);
        row.setBackground(Ui.shape(this, 0xFF0A1322, Ui.STROKE, 18));
        row.setPadding(dp(4), dp(4), dp(4), dp(4));
        final TextView[] tv = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView t = Ui.text(this, labels[i], 12, Ui.MUTED, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(10), 0, dp(10));
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    prefs.edit().putInt(key, idx).apply();
                    paintChoice(tv, idx);
                }
            });
            tv[i] = t;
            row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        paintChoice(tv, Math.max(0, Math.min(labels.length - 1, prefs.getInt(key, def))));
        return row;
    }

    /** Sakelar ya/tidak berbentuk kapsul. */
    private LinearLayout switchRow(String title, String sub, final String key, final boolean def) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.addView(Ui.text(this, title, 14, Ui.TEXT, true));
        TextView sv = Ui.text(this, sub, 11.5f, Ui.MUTED, false);
        sv.setPadding(0, dp(2), 0, 0);
        t.addView(sv);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        final TextView pill = Ui.text(this, "", 12, Color.WHITE, true);
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(dp(16), dp(8), dp(16), dp(8));
        paintSwitch(pill, prefs.getBoolean(key, def));
        pill.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                boolean now = !prefs.getBoolean(key, def);
                prefs.edit().putBoolean(key, now).apply();
                paintSwitch(pill, now);
            }
        });
        r.addView(pill);
        return r;
    }

    private void paintSwitch(TextView pill, boolean on) {
        pill.setText(on ? "AKTIF" : "MATI");
        pill.setTextColor(on ? 0xFF04101F : Ui.MUTED);
        pill.setBackground(on ? Ui.grad(this, Ui.CYAN, Ui.BLUE, 16, android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT)
                              : Ui.shape(this, 0xFF0A1322, Ui.STROKE, 16));
    }

    private void saveText(EditText e, final String key) {
        e.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) {
                prefs.edit().putString(key, s.toString().trim()).apply();
            }
        });
    }

    private LinearLayout infoRow(int icon, int color, String title, String value) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(10), 0, dp(10));
        r.addView(new Ui.IconView(this, icon, color), new LinearLayout.LayoutParams(dp(20), dp(20)));
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(dp(14), 0, 0, 0);
        t.addView(Ui.text(this, title, 14, Ui.TEXT, true));
        TextView v = Ui.text(this, value, 12, Ui.MUTED, false);
        v.setPadding(0, dp(2), 0, 0);
        t.addView(v);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        return r;
    }

    private View guideRow(int icon, int c1, int c2, String title, String subtitle, final int kind) {
        LinearLayout r = Ui.menuRow(this, icon, c1, c2, title, subtitle, new View.OnClickListener() {
            public void onClick(View v) { InfoActivity.open(SettingsActivity.this, kind); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        r.setLayoutParams(lp);
        return r;
    }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(0x14FFFFFF);
        v.setLayoutParams(new LinearLayout.LayoutParams(-1, 1));
        return v;
    }

    private void select(int q) {
        prefs.edit().putInt("quality", q).apply();
        for (int i = 0; i < 3; i++) {
            boolean on = i == q;
            seg[i].setTextColor(on ? 0xFF04101F : Ui.MUTED);
            seg[i].setBackground(on ? Ui.grad(this, Ui.CYAN, Ui.BLUE, 14, android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT) : null);
        }
        info.setText(QUALITY_INFO[q]);
    }

    private void selectSens(int q) {
        prefs.edit().putInt("para_sens", q).apply();
        for (int i = 0; i < 3; i++) {
            boolean on = i == q;
            sseg[i].setTextColor(on ? 0xFF04101F : Ui.MUTED);
            sseg[i].setBackground(on ? Ui.grad(this, 0xFFD16BFF, Ui.BLUE, 14, android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT) : null);
        }
        sinfo.setText(SENS_INFO[q]);
    }

    public void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.style(this);
        prefs = getSharedPreferences("nw", MODE_PRIVATE);

        FrameLayout root = new FrameLayout(this);
        root.setBackground(Ui.pageBg());
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(18), dp(20), dp(112));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.addView(Ui.text(this, "Setelan", 26, Ui.TEXT, true));
        TextView hs = Ui.text(this, "Atur kualitas, baca panduan, dan lihat kebijakan", 12.5f, Ui.MUTED, false);
        hs.setPadding(0, dp(3), 0, 0);
        head.addView(hs);
        page.addView(head);

        // ---- kualitas video ----
        page.addView(Ui.space(this, 22));
        page.addView(Ui.label(this, "KUALITAS VIDEO", Ui.MUTED));
        page.addView(Ui.space(this, 10));
        LinearLayout qc = Ui.card(this, 14);
        LinearLayout segRow = new LinearLayout(this);
        segRow.setBackground(Ui.shape(this, 0xFF0A1322, Ui.STROKE, 18));
        segRow.setPadding(dp(4), dp(4), dp(4), dp(4));
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView s = Ui.text(this, QUALITY_NAMES[i], 13, Ui.MUTED, true);
            s.setGravity(Gravity.CENTER);
            s.setPadding(0, dp(11), 0, dp(11));
            s.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { select(idx); } });
            seg[i] = s;
            segRow.addView(s, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        qc.addView(segRow);
        info = Ui.text(this, "", 12, Ui.MUTED, false);
        info.setPadding(dp(4), dp(12), dp(4), 0);
        qc.addView(info);
        TextView note = Ui.text(this, "Berlaku saat Camera Mode dibuka berikutnya.", 11, Ui.DIM, false);
        note.setPadding(dp(4), dp(6), dp(4), 0);
        qc.addView(note);
        page.addView(qc);
        select(prefs.getInt("quality", 1));

        // ---- deteksi EMF / EVP / ORB ----
        page.addView(Ui.space(this, 22));
        page.addView(Ui.label(this, "DETEKSI EMF · EVP · ORB", Ui.MUTED));
        page.addView(Ui.space(this, 10));
        LinearLayout pc = Ui.card(this, 14);
        LinearLayout sRow = new LinearLayout(this);
        sRow.setBackground(Ui.shape(this, 0xFF0A1322, Ui.STROKE, 18));
        sRow.setPadding(dp(4), dp(4), dp(4), dp(4));
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView t = Ui.text(this, SENS_NAMES[i], 13, Ui.MUTED, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(11), 0, dp(11));
            t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { selectSens(idx); } });
            sseg[i] = t;
            sRow.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        pc.addView(sRow);
        sinfo = Ui.text(this, "", 12, Ui.MUTED, false);
        sinfo.setPadding(dp(4), dp(12), dp(4), 0);
        pc.addView(sinfo);
        TextView pn = Ui.text(this, "Sensitivitas dipakai HP kamera saat Camera Mode dibuka. EMF dibaca dari sensor magnet, "
                + "EVP dari anomali suara mikrofon, ORB dari bintik cahaya yang melayang. Dua sinyal dalam 2 detik "
                + "dicatat sebagai EMF + SUARA atau EMF + CAHAYA. Ini indikator sensor, bukan bukti hantu: "
                + "debu, serangga, kabel listrik, dan logam sering jadi penyebabnya.", 11, Ui.DIM, false);
        pn.setPadding(dp(4), dp(8), dp(4), 0);
        pn.setLineSpacing(0, 1.15f);
        pc.addView(pn);
        page.addView(pc);
        selectSens(prefs.getInt("para_sens", 1));

        // ---- deteksi gerakan ----
        page.addView(Ui.space(this, 22));
        page.addView(Ui.label(this, "DETEKSI GERAKAN", Ui.MUTED));
        page.addView(Ui.space(this, 10));
        LinearLayout dc = Ui.card(this, 16);
        dc.addView(choice(new String[]{"Hemat", "Seimbang", "Peka"}, "gerak_sens", 1));
        TextView dn = Ui.text(this, "Kotak muncul saat ada orang atau benda besar yang lewat di depan kamera, dalam sekitar 0,1 detik. "
                + "Peka: menangkap gerakan lebih kecil, tapi bayangan dan gorden lebih sering ikut terdeteksi. "
                + "Hemat: hanya gerakan besar. Ini deteksi gerakan, bukan pengenal wajah. Berlaku di HP kamera saat Camera Mode dibuka berikutnya.", 11, Ui.DIM, false);
        dn.setPadding(dp(4), dp(10), 0, 0);
        dn.setLineSpacing(0, 1.12f);
        dc.addView(dn);
        page.addView(dc);

        // ---- koneksi ----
        page.addView(Ui.space(this, 22));
        page.addView(Ui.label(this, "KONEKSI", Ui.MUTED));
        page.addView(Ui.space(this, 10));
        LinearLayout cc = Ui.card(this, 16);
        cc.addView(infoRow(Ui.IconView.WIFI, Ui.CYAN, "Alamat IP perangkat", StreamServer.localIp()));
        cc.addView(divider());
        cc.addView(infoRow(Ui.IconView.BOLT, Ui.AMBER, "Port & protokol", "TCP " + Protocol.PORT + " • video MJPEG + suara PCM"));
        page.addView(cc);

        // ---- keamanan ----
        page.addView(Ui.space(this, 22));
        page.addView(Ui.label(this, "KEAMANAN", Ui.MUTED));
        page.addView(Ui.space(this, 10));
        LinearLayout sc = Ui.card(this, 16);
        sc.addView(infoRow(Ui.IconView.LOCK, Ui.GREEN, "Login PIN", "PIN tidak dikirim langsung. 5× salah, dikunci 30 detik."));
        sc.addView(divider());
        sc.addView(infoRow(Ui.IconView.SHIELD, Ui.AMBER, "Enkripsi video", "Belum ada. Pakai hanya di Wi-Fi rumah, jangan buka port ke internet."));
        page.addView(sc);

        // ---- panduan & legal ----
        page.addView(Ui.space(this, 22));
        page.addView(Ui.label(this, "INFORMASI", Ui.MUTED));
        page.addView(guideRow(Ui.IconView.TOOL, 0xFF10B981, 0xFF34F5A0, "Alat & perangkat tambahan", "HP, PC, Raspberry Pi, ESP32, speaker, mikrofon", InfoContent.GEAR));
        page.addView(guideRow(Ui.IconView.SHIELD, 0xFF3B82F6, 0xFF2DD4FF, "Kebijakan privasi", "Data apa yang diproses dan di mana disimpan", InfoContent.PRIVACY));
        page.addView(guideRow(Ui.IconView.DOC, 0xFFF59E0B, 0xFFFFC66D, "Syarat & ketentuan", "Aturan pemakaian yang bertanggung jawab", InfoContent.TERMS));

        // ---- tentang ----
        page.addView(Ui.space(this, 22));
        page.addView(Ui.label(this, "TENTANG", Ui.MUTED));
        page.addView(Ui.space(this, 10));
        LinearLayout ac = Ui.card(this, 16);
        ac.addView(infoRow(Ui.IconView.TARGET, Ui.CYAN, "NIGHTWATCH 1.7", "Android 6.0+ (API 23) • tanpa library tambahan"));
        page.addView(ac);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(page);
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        root.addView(Ui.navBar(this, 3), Ui.navParams(this));
        setContentView(root);
        Ui.reveal(head, qc, pc, cc, sc, ac);
    }
}
