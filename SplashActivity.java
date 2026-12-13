package com.nightwatch.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

public class SplashActivity extends Activity {
    public void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.style(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackground(Ui.pageBg());

        RadarView radar = new RadarView(this);
        box.addView(radar, new LinearLayout.LayoutParams(Ui.dp(this, 170), Ui.dp(this, 170)));
        TextView name = Ui.text(this, "NIGHTWATCH", 28, Ui.TEXT, true);
        name.setLetterSpacing(0.2f);
        name.setPadding(0, Ui.dp(this, 26), 0, 0);
        box.addView(name);
        TextView tag = Ui.text(this, "SEE WHAT HAPPENS", 11, Ui.CYAN, true);
        tag.setLetterSpacing(0.3f);
        tag.setPadding(0, Ui.dp(this, 8), 0, 0);
        box.addView(tag);
        setContentView(box);
        Ui.reveal(radar, name, tag);

        new Handler().postDelayed(new Runnable() {
            public void run() {
                startActivity(new Intent(SplashActivity.this, MainActivity.class));
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
                finish();
            }
        }, 1700);
    }
}
