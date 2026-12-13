package com.nightwatch.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Layar informasi satu-pintu: panduan anomali visual, alat tambahan, kebijakan privasi, syarat penggunaan. */
public class InfoActivity extends Activity {
    public static final String EXTRA_KIND = "kind";

    public static void open(Activity a, int kind) {
        Intent i = new Intent(a, InfoActivity.class);
        i.putExtra(EXTRA_KIND, kind);
        a.startActivity(i);
        a.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    private int dp(float n) { return Ui.dp(this, n); }

    public void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.style(this);
        final int kind = getIntent().getIntExtra(EXTRA_KIND, InfoContent.PRIVACY);

        FrameLayout root = new FrameLayout(this);
        root.setBackground(Ui.pageBg());
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(18), dp(20), dp(40));

        // judul + tombol kembali
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout back = Ui.roundButton(this, Ui.IconView.CHEV, 40, 20);
        back.getChildAt(0).setRotation(180f);
        back.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { finish(); } });
        head.addView(back);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(14), 0, 0, 0);
        titles.addView(Ui.text(this, InfoContent.title(kind), 24, Ui.TEXT, true));
        TextView sub = Ui.text(this, InfoContent.subtitle(kind), 12, Ui.MUTED, false);
        sub.setPadding(0, dp(2), 0, 0);
        titles.addView(sub);
        head.addView(titles, new LinearLayout.LayoutParams(0, -2, 1f));
        page.addView(head);
        page.addView(Ui.space(this, 18));

        InfoContent.Sec[] secs = InfoContent.sections(kind);
        for (int i = 0; i < secs.length; i++) {
            InfoContent.Sec s = secs[i];
            LinearLayout card = Ui.card(this, 16);
            card.addView(Ui.label(this, s.tag, s.color));
            TextView t = Ui.text(this, s.title, 16.5f, Ui.TEXT, true);
            t.setPadding(0, dp(4), 0, 0);
            card.addView(t);
            TextView body = Ui.text(this, InfoContent.fill(s.body), 13, 0xFFB9C6DB, false);
            body.setLineSpacing(0, 1.22f);
            body.setPadding(0, dp(10), 0, 0);
            body.setTextIsSelectable(true);
            card.addView(body);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = dp(12);
            page.addView(card, lp);
        }

        LinearLayout share = Ui.button(this, "Bagikan sebagai teks", Ui.IconView.DOC, Ui.CYAN, Ui.BLUE, 0xFF04101F);
        share.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("text/plain");
                i.putExtra(Intent.EXTRA_SUBJECT, "NIGHTWATCH - " + InfoContent.title(kind));
                i.putExtra(Intent.EXTRA_TEXT, InfoContent.asText(kind));
                startActivity(Intent.createChooser(i, "Bagikan"));
            }
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, dp(52));
        sp.topMargin = dp(6);
        page.addView(share, sp);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(page);
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
    }

    public void finish() {
        super.finish();
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }
}
