package com.nightwatch.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Camera Connections: pusat pemantauan. Semua tombol membuka fitur nyata; status uji ditulis apa adanya. */
public class HubActivity extends Activity {
    private int dp(float n) { return Ui.dp(this, n); }

    private LinearLayout row(int icon, int c1, int c2, String title, String sub, final Class<?> target) {
        LinearLayout r = Ui.menuRow(this, icon, c1, c2, title, sub, new View.OnClickListener() {
            public void onClick(View v) { startActivity(new Intent(HubActivity.this, target)); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        r.setLayoutParams(lp);
        return r;
    }

    public void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.style(this);
        FrameLayout root = new FrameLayout(this);
        root.setBackground(Ui.pageBg());
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(18), dp(20), dp(112));

        page.addView(Ui.text(this, "Monitor", 26, Ui.TEXT, true));
        TextView hs = Ui.text(this, "Pilih sumber kamera yang ingin dipantau", 12.5f, Ui.MUTED, false);
        hs.setPadding(0, dp(3), 0, 0);
        page.addView(hs);

        page.addView(Ui.space(this, 22));
        page.addView(Ui.label(this, "PHONE CAMERA (DUA HP)", Ui.MUTED));
        View a = row(Ui.IconView.MON, 0xFF10B981, 0xFF34F5A0, "Monitor (HP pertama)", "Cari HP kamera lewat Bluetooth, lalu lihat video lewat Wi-Fi", MonitorActivity.class);
        View c = row(Ui.IconView.CAM, 0xFF3B82F6, 0xFF2DD4FF, "Remote Camera (HP kedua)", "Jadikan HP ini kamera. PIN sesi + persetujuan pemilik HP", CameraActivity.class);
        page.addView(a);
        page.addView(c);

        page.addView(Ui.space(this, 22));
        page.addView(Ui.label(this, "KAMERA EKSTERNAL", Ui.MUTED));
        View d = row(Ui.IconView.EYE, 0xFFF59E0B, 0xFFFFC66D, "External CCTV", "CCTV Wi-Fi / LAN. ONVIF, RTSP, atau IP manual", CctvActivity.class);
        View e = row(Ui.IconView.TARGET, 0xFF8B5CF6, 0xFFC084FC, "NIGHTWATCH CAM V-1", "Perangkat khusus. Perangkatnya belum tersedia: BELUM DIUJI", CamV1Activity.class);
        page.addView(d);
        page.addView(e);

        page.addView(Ui.space(this, 22));
        LinearLayout note = Ui.card(this, 14);
        note.addView(Ui.label(this, "STATUS PENGUJIAN", Ui.AMBER));
        TextView nt = Ui.text(this, "Video antar-HP memakai Wi-Fi (Bluetooth hanya untuk menemukan HP). Tidak semua CCTV pasti kompatibel: "
                + "butuh stream RTSP H.264. Fitur dua HP, CCTV, dan NIGHTWATCH CAM V-1 belum diuji pada perangkat sungguhan.", 11.5f, Ui.MUTED, false);
        nt.setPadding(0, dp(6), 0, 0);
        nt.setLineSpacing(0, 1.15f);
        note.addView(nt);
        page.addView(note);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(page);
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        root.addView(Ui.navBar(this, 2), Ui.navParams(this));
        setContentView(root);
        Ui.reveal(a, c, d, e, note);
    }
}
