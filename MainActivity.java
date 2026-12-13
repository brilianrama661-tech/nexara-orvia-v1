package com.nightwatch.app;

import android.widget.Button;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class MainActivity extends Activity {
    private int dp(float n) { return Ui.dp(this, n); }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    /** Kartu fitur kecil: ikon berwarna, judul, keterangan. */
    private LinearLayout feature(int icon, int color, String title, String sub) {
        LinearLayout c = Ui.card(this, 12);
        c.addView(new Ui.IconView(this, icon, color), new LinearLayout.LayoutParams(dp(22), dp(22)));
        TextView t = Ui.text(this, title, 12.5f, Ui.TEXT, true);
        t.setPadding(0, dp(10), 0, 0);
        c.addView(t);
        c.addView(Ui.text(this, sub, 10.5f, Ui.MUTED, false));
        return c;
    }

    public void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.style(this);

        FrameLayout root = new FrameLayout(this);
        root.setBackground(Ui.pageBg());

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(18), dp(20), dp(112));

        // ---- bar atas: logo, nama, chip IP ----
        LinearLayout top = row();
        FrameLayout logo = new FrameLayout(this);
        logo.setBackground(Ui.grad(this, Ui.BLUE, Ui.CYAN, 14, GradientDrawable.Orientation.TL_BR));
        logo.addView(new Ui.IconView(this, Ui.IconView.TARGET, Color.WHITE), new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        top.addView(logo, new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(dp(12), 0, 0, 0);
        TextView app = Ui.text(this, "NIGHTWATCH", 18, Ui.TEXT, true);
        app.setLetterSpacing(0.12f);
        names.addView(app);
        names.addView(Ui.text(this, "Smart surveillance system", 11, Ui.MUTED, false));
        top.addView(names, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout ipChip = row();
        ipChip.setBackground(Ui.shape(this, 0x1F2DD4FF, 0x552DD4FF, 16));
        ipChip.setPadding(dp(10), dp(6), dp(12), dp(6));
        ipChip.addView(new Ui.IconView(this, Ui.IconView.WIFI, Ui.CYAN), new LinearLayout.LayoutParams(dp(14), dp(14)));
        TextView ipText = Ui.text(this, StreamServer.localIp(), 11, Ui.CYAN, true);
        ipText.setPadding(dp(6), 0, 0, 0);
        ipChip.addView(ipText);
        top.addView(ipChip);
        page.addView(top);

        // ---- kartu utama: radar ----
        page.addView(Ui.space(this, 22));
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setPadding(dp(22), dp(24), dp(22), dp(22));
        GradientDrawable hg = Ui.grad(this, 0xFF14376A, 0xFF0A1530, 30, GradientDrawable.Orientation.TL_BR);
        hg.setStroke(dp(1), 0x442DD4FF);
        hero.setBackground(hg);
        hero.addView(new RadarView(this), new LinearLayout.LayoutParams(dp(196), dp(196)));
        TextView h1 = Ui.text(this, "Siap berjaga", 26, Ui.TEXT, true);
        h1.setGravity(Gravity.CENTER);
        h1.setPadding(0, dp(18), 0, 0);
        hero.addView(h1);
        TextView h2 = Ui.text(this, "Jadikan HP ini kamera pengawas rumahmu.", 13, 0xFFA9BAD3, false);
        h2.setGravity(Gravity.CENTER);
        h2.setPadding(0, dp(6), 0, dp(20));
        hero.addView(h2);
        LinearLayout open = Ui.button(this, "Buka kamera", Ui.IconView.CAM, Ui.CYAN, Ui.BLUE, 0xFF04101F);
        open.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { Ui.go(MainActivity.this, 1); } });
        hero.addView(open, new LinearLayout.LayoutParams(-1, dp(54)));
        page.addView(hero);

        // ---- menu ----
        page.addView(Ui.space(this, 26));
        TextView menuLbl = Ui.label(this, "MENU", Ui.MUTED);
        page.addView(menuLbl);
        page.addView(Ui.space(this, 10));
        LinearLayout r1 = Ui.menuRow(this, Ui.IconView.CAM, 0xFF3B82F6, 0xFF2DD4FF, "Camera Mode",
                "Pratinjau dan rekam video lokal", new View.OnClickListener() {
                    public void onClick(View v) { Ui.go(MainActivity.this, 1); }
                });
        LinearLayout r2 = Ui.menuRow(this, Ui.IconView.MON, 0xFF10B981, 0xFF34F5A0, "Monitor Mode",
                "Lihat kamera lewat Wi-Fi rumah", new View.OnClickListener() {
                    public void onClick(View v) { Ui.go(MainActivity.this, 2); }
                });
        LinearLayout r3 = Ui.menuRow(this, Ui.IconView.SET, 0xFF8B5CF6, 0xFFC084FC, "Setelan",
                "Kualitas video dan keamanan", new View.OnClickListener() {
                    public void onClick(View v) { Ui.go(MainActivity.this, 3); }
                });
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-1, -2);
        gap.topMargin = dp(10);
        page.addView(r1);
        page.addView(r2, gap);
        page.addView(r3, gap);

        // ---- fitur ----
        page.addView(Ui.space(this, 22));
        LinearLayout feats = new LinearLayout(this);
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(0, -2, 1f);
        LinearLayout.LayoutParams fm = new LinearLayout.LayoutParams(0, -2, 1f);
        fm.leftMargin = dp(10);
        LinearLayout.LayoutParams fr = new LinearLayout.LayoutParams(0, -2, 1f);
        fr.leftMargin = dp(10);
        LinearLayout f1 = feature(Ui.IconView.BOLT, Ui.AMBER, "Real-time", "Video langsung");
        LinearLayout f2 = feature(Ui.IconView.LOCK, Ui.CYAN, "PIN aman", "Login terkunci");
        LinearLayout f3 = feature(Ui.IconView.WAVE, 0xFFD16BFF, "Log sensor", "EMF · EVP · ORB");
        feats.addView(f1, fl);
        feats.addView(f2, fm);
        feats.addView(f3, fr);
        page.addView(feats);

        LinearLayout inv = Ui.button(this, "INVESTIGASI SENSOR", Ui.IconView.WAVE, Ui.CYAN, Ui.BLUE, 0xFF04101F);
        inv.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { startActivity(new android.content.Intent(MainActivity.this, InvestigasiActivity.class)); }
        });
        LinearLayout.LayoutParams invLp = new LinearLayout.LayoutParams(-1, dp(52));
        invLp.topMargin = dp(12);
        page.addView(inv, invLp);

        // ---- catatan privasi ----
        page.addView(Ui.space(this, 18));
        LinearLayout note = Ui.card(this, 14);
        note.addView(Ui.label(this, "CATATAN PRIVASI", Ui.AMBER));
        TextView nt = Ui.text(this, "Kamera hanya aktif setelah izin diberikan dan kamu memulai Camera Mode. "
                + "Deteksi gerakan menandai orang atau benda yang lewat, bukan pengenal wajah. EMF, EVP, dan ORB hanyalah pembacaan sensor, bukan bukti aktivitas paranormal.", 11.5f, Ui.MUTED, false);
        nt.setPadding(0, dp(6), 0, 0);
        nt.setLineSpacing(0, 1.15f);
        note.addView(nt);
        page.addView(note);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(page);
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        root.addView(Ui.navBar(this, 0), Ui.navParams(this));
        setContentView(root);

        Ui.reveal(top, hero, menuLbl, r1, r2, r3, feats, note);
        NwApp.showCrashIfAny(this);
    }
}
