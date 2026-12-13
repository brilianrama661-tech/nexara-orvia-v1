package com.nightwatch.app;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.File;
import android.media.ThumbnailUtils;
import android.provider.MediaStore;
import java.util.Arrays;
import java.util.Collections;

/** Daftar rekaman: ketuk untuk putar, tahan untuk hapus. */
public class FolderActivity extends Activity {
    private LinearLayout list;

    protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout root = new FrameLayout(this);
        root.setBackground(Ui.pageBg());
        ScrollView sv = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(Ui.dp(this, 16), Ui.dp(this, 24), Ui.dp(this, 16), Ui.dp(this, 100));
        sv.addView(list);
        root.addView(sv);
        root.addView(Ui.navBar(this, 4), Ui.navParams(this));
        setContentView(root);
    }

    protected void onResume() { super.onResume(); load(); }

    private void load() {
        list.removeAllViews();
        list.addView(Ui.text(this, "Folder", 26, Ui.TEXT, true));
        list.addView(Ui.text(this, "Tersimpan di " + NwRec.dir(this).getPath(), 11.5f, Ui.DIM, false));
        Button tl = new Button(this);
        tl.setText("Timeline kamera terbaru");
        tl.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { timeline(); } });
        list.addView(tl);
        File[] fs = NwRec.dir(this).listFiles();
        if (fs != null) Arrays.sort(fs, Collections.reverseOrder());
        int total = 0;
        if (fs != null) for (final File f : fs) {
            if (!f.getName().endsWith(".mp4")) continue;
            total++;
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
            row.setBackground(Ui.shape(this, 0xF2101B30, 0x33FFFFFF, 18));
            final ImageView img = new ImageView(this);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            img.setBackgroundColor(Color.BLACK);
            row.addView(img, new LinearLayout.LayoutParams(Ui.dp(this, 96), Ui.dp(this, 64)));
            TextView t = Ui.text(this, f.getName() + "\n" + String.format("%.1f MB", f.length() / 1048576f), 13, Ui.TEXT, false);
            t.setPadding(Ui.dp(this, 12), 0, 0, 0);
            row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = Ui.dp(this, 10);
            list.addView(row, lp);
            new Thread(new Runnable() { public void run() {
                final Bitmap bm = ThumbnailUtils.createVideoThumbnail(f.getPath(), MediaStore.Video.Thumbnails.MINI_KIND);
                img.post(new Runnable() { public void run() { img.setImageBitmap(bm); } });
            } }).start();
            row.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { play(f); } });
            row.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) {
                new AlertDialog.Builder(FolderActivity.this).setMessage("Hapus " + f.getName() + "?")
                    .setNegativeButton("Batal", null)
                    .setPositiveButton("Hapus", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) { f.delete(); load(); }
                    }).show();
                return true;
            } });
        }
        if (total == 0) list.addView(Ui.text(this, "\nBelum ada video. Buka Kamera, tekan titik tiga, pilih Rekam video otomatis.", 14, Ui.DIM, false));
    }

    private void timeline() {
        File best = null;
        File[] fs = NwRec.dir(this).listFiles();
        if (fs != null) for (File f : fs)
            if (f.getName().startsWith("timeline_") && (best == null || f.getName().compareTo(best.getName()) > 0)) best = f;
        String s = "Belum ada penanda.";
        if (best != null) try {
            s = new java.util.Scanner(best, "UTF-8").useDelimiter("\\A").next();
        } catch (Exception ignored) { }
        new AlertDialog.Builder(this).setTitle("Timeline").setMessage(s).setPositiveButton("Tutup", null).show();
    }

    private void play(File f) {
        Dialog d = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        FrameLayout box = new FrameLayout(this);
        VideoView v = new VideoView(this);
        box.addView(v, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        MediaController mc = new MediaController(this);
        mc.setAnchorView(v);
        v.setMediaController(mc);
        v.setVideoPath(f.getPath());
        d.setContentView(box);
        d.show();
        v.start();
    }
}
