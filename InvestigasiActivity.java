package com.nightwatch.app;

import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.hardware.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.*;

/** Dashboard sensor: baseline, lonjakan, timeline, bookmark, log CSV + SHA-256. Jalan selama layar ini terbuka. */
public class InvestigasiActivity extends Activity implements SensorEventListener {
    private static final int[] TYPES = {Sensor.TYPE_MAGNETIC_FIELD, Sensor.TYPE_ACCELEROMETER,
            Sensor.TYPE_GYROSCOPE, Sensor.TYPE_LIGHT, Sensor.TYPE_PRESSURE};
    private static final String[] NAMES = {"Magnet X/Y/Z (uT)", "Akselerometer (m/s2)", "Giroskop (rad/s)", "Cahaya (lux)", "Tekanan (hPa)"};
    private final float[][] val = new float[5][3];
    private final boolean[] has = new boolean[5];
    private final boolean[] got = new boolean[5];   // true setelah sensor benar-benar mengirim data
    private boolean warned;
    private final float[] graph = new float[120];
    private final Handler h = new Handler();
    private SensorManager sm;
    private TextView live, timeline;
    private EditText note;
    private LinearLayout startBtn;
    private View plot;
    private float base = -1;
    private boolean spiking, shaking;
    private Writer log;
    private File file;

    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Ui.style(this);
        sm = (SensorManager) getSystemService(SENSOR_SERVICE);
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(Ui.dp(this, 16), Ui.dp(this, 24), Ui.dp(this, 16), Ui.dp(this, 32));
        p.addView(Ui.text(this, "Investigasi Sensor", 26, Ui.TEXT, true));
        TextView sub = Ui.text(this, "Pembacaan langsung dari sensor HP. Hasilnya bukan bukti aktivitas paranormal.", 12, Ui.MUTED, false);
        sub.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 12));
        p.addView(sub);
        live = Ui.text(this, "", 13, Ui.TEXT, false);
        live.setLineSpacing(0, 1.1f);
        live.setPadding(0, 0, 0, Ui.dp(this, 12));
        p.addView(live);
        final Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
        pt.setStrokeWidth(Ui.dp(this, 2));
        plot = new View(this) {
            protected void onDraw(Canvas c) {
                float max = 100;
                for (float v : graph) max = Math.max(max, v);
                pt.setColor(Ui.CYAN);
                for (int i = 1; i < graph.length; i++)
                    c.drawLine((i - 1) * getWidth() / 119f, getHeight() * (1 - graph[i - 1] / max),
                            i * getWidth() / 119f, getHeight() * (1 - graph[i] / max), pt);
            }
        };
        plot.setBackground(Ui.shape(this, 0xF2101B30, 0x33FFFFFF, 14));
        p.addView(plot, new LinearLayout.LayoutParams(-1, Ui.dp(this, 120)));
        startBtn = makePrimary(button(p, "Mulai sesi", new Runnable() { public void run() { if (log == null) start(); else stop(); } }));
        makePrimary(button(p, "Kalibrasi baseline", new Runnable() { public void run() {
            if (!has[0] || !got[0]) { Toast.makeText(InvestigasiActivity.this, "SENSOR MAGNET TIDAK TERSEDIA atau belum memberi data", Toast.LENGTH_SHORT).show(); return; }
            base = magnitude(0);
            event("Baseline " + Math.round(base) + " uT");
        } }));
        note = new EditText(this);
        note.setHint("Catatan (ruangan, posisi HP, kondisi)");
        note.setTextColor(Ui.TEXT);
        note.setHintTextColor(Ui.DIM);
        note.setTextSize(14);
        note.setBackground(Ui.shape(this, 0xFF0A1322, Ui.STROKE, 14));
        note.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        { LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-1, -2); nlp.topMargin = Ui.dp(this, 10); p.addView(note, nlp); }
        button(p, "Tandai kejadian + catatan", new Runnable() { public void run() {
            event("Bookmark: " + note.getText());
            note.setText("");
        } });
        final LinearLayout[] bg = new LinearLayout[1];
        bg[0] = button(p, LogService.running ? "Stop latar belakang" : "Mulai di latar belakang", new Runnable() { public void run() {
            Intent i = new Intent(InvestigasiActivity.this, LogService.class);
            boolean stopping = LogService.running;
            if (stopping) startService(i.setAction("STOP"));
            else if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
            else startService(i);
            Ui.setButtonLabel(bg[0], stopping ? "Mulai di latar belakang" : "Stop latar belakang");
        } });
        button(p, "Buat laporan PDF", new Runnable() { public void run() {
            try { event("Laporan: " + Report.make(InvestigasiActivity.this)); }
            catch (Exception e) { Toast.makeText(InvestigasiActivity.this, "Gagal: " + e.getMessage(), Toast.LENGTH_LONG).show(); }
        } });
        button(p, "Spektrum audio", new Runnable() { public void run() {
            startActivity(new Intent(InvestigasiActivity.this, AudioActivity.class));
        } });
        button(p, "Jam sinkron kamera luar", new Runnable() { public void run() {
            TextClock t = new TextClock(InvestigasiActivity.this);
            t.setFormat24Hour("yyyy-MM-dd\nHH:mm:ss");
            t.setFormat12Hour("yyyy-MM-dd\nHH:mm:ss");
            t.setTextSize(36);
            t.setGravity(Gravity.CENTER);
            new android.app.AlertDialog.Builder(InvestigasiActivity.this)
                    .setTitle("Rekam layar ini dengan kamera lain, zona " + TimeZone.getDefault().getID())
                    .setView(t).setPositiveButton("Tutup", null)
                    .setNeutralButton("Bunyikan penanda", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            new android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC, 100)
                                    .startTone(android.media.ToneGenerator.TONE_PROP_BEEP2, 400);
                            Tools.note(InvestigasiActivity.this, "Penanda sinkron kamera luar, zona " + TimeZone.getDefault().getID());
                            event("Penanda sinkron");
                        }
                    }).show();
        } });
        button(p, "Atur panel", new Runnable() { public void run() {
            final SharedPreferences pr = getSharedPreferences("nw", MODE_PRIVATE);
            boolean[] sel = {pr.getBoolean("panel0", true), pr.getBoolean("panel1", true), pr.getBoolean("panel2", true)};
            new android.app.AlertDialog.Builder(InvestigasiActivity.this)
                    .setMultiChoiceItems(new String[]{"Data sensor", "Grafik magnet", "Timeline"}, sel,
                            new DialogInterface.OnMultiChoiceClickListener() {
                        public void onClick(DialogInterface d, int i, boolean c) {
                            pr.edit().putBoolean("panel" + i, c).apply();
                            panels();
                        }
                    }).setPositiveButton("Tutup", null).show();
        } });
        button(p, "Status layanan", new Runnable() { public void run() { show("Status", Tools.status(InvestigasiActivity.this)); } });
        button(p, "Timeline bukti", new Runnable() { public void run() { show("Timeline bukti", Tools.timeline(InvestigasiActivity.this)); } });
        button(p, "Bandingkan dengan sesi kontrol", new Runnable() { public void run() { show("Perbandingan", Tools.compare(InvestigasiActivity.this)); } });
        button(p, "Verifikasi SHA-256", new Runnable() { public void run() { show("Verifikasi", Tools.verify(InvestigasiActivity.this)); } });
        button(p, "Ekspor JSON", new Runnable() { public void run() {
            try { show("Ekspor", Tools.json(InvestigasiActivity.this)); }
            catch (Exception e) { show("Gagal", String.valueOf(e.getMessage())); }
        } });
        if (!LogService.running && getSharedPreferences("nw", MODE_PRIVATE).contains("svc_file"))
            new android.app.AlertDialog.Builder(this).setMessage("Sesi latar belakang terhenti. Lanjutkan?")
                    .setPositiveButton("Lanjutkan", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            Intent i = new Intent(InvestigasiActivity.this, LogService.class);
                            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
                            else startService(i);
                            Ui.setButtonLabel(bg[0], "Stop latar belakang");
                        }
                    }).setNegativeButton("Nanti", null).show();
        button(p, "Riwayat sesi", new Runnable() { public void run() { history(); } });
        timeline = Ui.text(this, "", 12, Ui.MUTED, false);
        p.addView(timeline);
        ScrollView sv = new ScrollView(this);
        sv.setBackground(Ui.pageBg());
        sv.addView(p);
        setContentView(sv);
        panels();
    }

    private void show(String title, String s) {
        new android.app.AlertDialog.Builder(this).setTitle(title).setMessage(s).setPositiveButton("Tutup", null).show();
    }

    private void panels() {
        View[] v = {live, plot, timeline};
        for (int i = 0; i < 3; i++)
            v[i].setVisibility(getSharedPreferences("nw", MODE_PRIVATE).getBoolean("panel" + i, true) ? View.VISIBLE : View.GONE);
    }

    private LinearLayout button(LinearLayout p, String s, final Runnable r) {
        LinearLayout b = Ui.button(this, s, -1, 0xFF132038, 0xFF132038, Ui.TEXT);
        b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { r.run(); } });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 48));
        lp.topMargin = Ui.dp(this, 10);
        p.addView(b, lp);
        return b;
    }

    private LinearLayout makePrimary(LinearLayout b) {
        b.setBackground(Ui.grad(this, Ui.CYAN, Ui.BLUE, 28, android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT));
        View t = b.findViewWithTag("label");
        if (t instanceof TextView) ((TextView) t).setTextColor(0xFF04101F);
        return b;
    }

    protected void onResume() {
        super.onResume();
        for (int i = 0; i < TYPES.length; i++) {
            Sensor s = sm.getDefaultSensor(TYPES[i]);
            has[i] = s != null;
            got[i] = false;
            if (s != null) sm.registerListener(this, s, SensorManager.SENSOR_DELAY_UI);
        }
        if (!warned) {
            warned = true;
            for (int i = 0; i < TYPES.length; i++) if (!has[i]) event(NAMES[i] + ": SENSOR TIDAK TERSEDIA di HP ini");
        }
        h.post(tick);
    }

    protected void onPause() {
        super.onPause();
        stop();
        sm.unregisterListener(this);
        h.removeCallbacks(tick);
    }

    public void onAccuracyChanged(Sensor s, int a) { }

    public void onSensorChanged(SensorEvent e) {
        for (int i = 0; i < TYPES.length; i++)
            if (e.sensor.getType() == TYPES[i]) { System.arraycopy(e.values, 0, val[i], 0, Math.min(3, e.values.length)); got[i] = true; }
        if (e.sensor.getType() == Sensor.TYPE_ACCELEROMETER && got[1]) {
            boolean now = Math.abs(magnitude(1) - 9.81f) > 1.5f;
            if (now && !shaking) event("Getaran terdeteksi");
            shaking = now;
        }
    }

    private float magnitude(int i) {
        float[] v = val[i];
        return (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
    }

    private final Runnable tick = new Runnable() {
        public void run() {
            StringBuilder s = new StringBuilder("DATA SENSOR (langsung dari HP)\n");
            for (int i = 0; i < 5; i++) {
                s.append(NAMES[i]).append(": ");
                if (!has[i]) s.append("SENSOR TIDAK TERSEDIA");
                else if (!got[i]) s.append("menunggu data");
                else if (i < 3) s.append(String.format(Locale.US, "%.1f / %.1f / %.1f", val[i][0], val[i][1], val[i][2]));
                else s.append(String.format(Locale.US, "%.1f", val[i][0]));
                s.append('\n');
            }
            float mag = magnitude(0), az = magnitude(1);
            double tilt = got[1] && az > 0 ? Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, val[1][2] / az)))) : -1;
            Intent bat = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            int pct = bat == null ? -1 : bat.getIntExtra("level", -1) * 100 / Math.max(1, bat.getIntExtra("scale", 100));
            float temp = bat == null ? 0 : bat.getIntExtra("temperature", 0) / 10f;
            s.append("\nSTATUS PERANGKAT, AUDIO, KAMERA\n");
            s.append("Baterai: ").append(pct).append("%")
             .append(bat != null && bat.getIntExtra("plugged", 0) != 0 ? " (mengisi)" : "").append(", ").append(temp).append(" C\n")
             .append("Sisa penyimpanan: ").append(getFilesDir().getUsableSpace() >> 20).append(" MB\n");
            s.append("Latar belakang: ").append(LogService.running ? "aktif" : "mati")
             .append(", kamera: ").append(NwRec.startMs != 0 ? "merekam" : "tidak merekam").append('\n');
            s.append("Audio: ").append(AudioActivity.listening ? "aktif" : "mati").append('\n');
            s.append("\nANALISIS PERANGKAT LUNAK (turunan dari data sensor)\n")
             .append("Kemiringan: ").append(tilt < 0 ? "menunggu data" : Math.round(tilt) + " derajat").append('\n')
             .append("Selisih dari baseline: ").append(base < 0 ? "belum dikalibrasi" : Math.round(mag - base) + " uT");
            live.setText(s);
            boolean now = base >= 0 && Math.abs(mag - base) > 10;
            if (now && !spiking) {
                event("Lonjakan medan magnet " + Math.round(mag - base) + " uT");
                ((Vibrator) getSystemService(VIBRATOR_SERVICE)).vibrate(200);
            }
            spiking = now;
            System.arraycopy(graph, 1, graph, 0, graph.length - 1);
            graph[graph.length - 1] = mag;
            plot.invalidate();
            row("data," + c(0, 0) + "," + c(0, 1) + "," + c(0, 2) + "," + c(1, 0) + "," + c(1, 1) + "," + c(1, 2)
                    + "," + c(2, 0) + "," + c(2, 1) + "," + c(2, 2) + "," + c(3, 0) + "," + c(4, 0) + "," + pct
                    + "," + String.format(Locale.US, "%.1f", temp));
            h.postDelayed(this, 1000);
        }
    };

    /** Nilai CSV: NA bila sensor tidak ada atau belum pernah mengirim data (tidak pernah memalsukan 0). */
    private String c(int i, int j) {
        return got[i] ? String.format(Locale.US, "%.2f", val[i][j]) : "NA";
    }

    private static String clock() { return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()); }

    private void row(String s) {
        if (log == null) return;
        try {
            log.write(clock() + "," + s + "\n");
            log.flush();
        } catch (IOException e) {
            Toast.makeText(this, "Gagal menyimpan: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void event(String s) {
        String old = timeline.getText().toString();
        timeline.setText(clock().substring(11) + "  " + s + "\n" + old.substring(0, Math.min(old.length(), 3000)));
        row("kejadian,\"" + s.replace('"', '\'') + "\"");
    }

    private void start() {
        if (checkSelfPermission("android.permission.WRITE_EXTERNAL_STORAGE") != 0)
            requestPermissions(new String[]{"android.permission.WRITE_EXTERNAL_STORAGE"}, 78);
        try {
            file = new File(NwRec.dir(this), "sesi_" + System.currentTimeMillis() + ".csv");
            log = new OutputStreamWriter(new FileOutputStream(file), "UTF-8");
            log.write("waktu,jenis,mx,my,mz,ax,ay,az,gx,gy,gz,lux,hpa,baterai,suhu\n");
            Ui.setButtonLabel(startBtn, "Selesaikan sesi");
            event("Sesi mulai, zona " + TimeZone.getDefault().getID());
        } catch (IOException e) {
            log = null;
            Toast.makeText(this, "Sesi gagal: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void stop() {
        if (log == null) return;
        event("Sesi selesai");
        try {
            log.close();
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            InputStream in = new FileInputStream(file);
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) md.update(buf, 0, n);
            in.close();
            StringBuilder hex = new StringBuilder();
            for (byte x : md.digest()) hex.append(String.format("%02x", x & 255));
            Writer w = new FileWriter(file.getPath() + ".sha256");
            w.write(hex.toString());
            w.close();
            android.media.MediaScannerConnection.scanFile(this, new String[]{file.getPath(), file.getPath() + ".sha256"}, null, null);
            event("Tersimpan: " + file.getPath() + "\nSHA-256 " + hex);
        } catch (Exception e) {
            event("Gagal menutup sesi: " + e.getMessage());
        }
        log = null;
        Ui.setButtonLabel(startBtn, "Mulai sesi");
    }

    private void history() {
        File[] fs = NwRec.dir(this).listFiles();
        StringBuilder s = new StringBuilder();
        if (fs != null) {
            Arrays.sort(fs, Collections.reverseOrder());
            for (File f : fs)
                if (f.getName().endsWith(".csv"))
                    s.append(new SimpleDateFormat("dd MMM HH:mm", Locale.US).format(new Date(f.lastModified())))
                     .append("  ").append(f.getName()).append("  ").append(f.length() / 1024).append(" KB\n");
        }
        new android.app.AlertDialog.Builder(this).setTitle("Riwayat sesi")
                .setMessage(s.length() == 0 ? "Belum ada sesi." : s.toString()).setPositiveButton("Tutup", null).show();
    }
}
