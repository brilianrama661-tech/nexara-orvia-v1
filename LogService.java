package com.nightwatch.app;

import android.app.*;
import android.content.*;
import android.hardware.*;
import android.os.*;
import java.io.*;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.*;

/** Catat sensor di latar belakang (foreground service). Kalau dimatikan sistem, sesi dilanjutkan. */
public class LogService extends Service implements SensorEventListener {
    public static volatile boolean running = false;
    private static final int[] TYPES = {Sensor.TYPE_MAGNETIC_FIELD, Sensor.TYPE_ACCELEROMETER,
            Sensor.TYPE_GYROSCOPE, Sensor.TYPE_LIGHT, Sensor.TYPE_PRESSURE};
    private final float[][] val = new float[5][3];
    private final Handler h = new Handler();
    private SensorManager sm;
    private PowerManager.WakeLock lock;
    private Writer log;
    private File file;

    private final LinkedList<String> recent = new LinkedList<String>();   // 10 data terakhir untuk bukti
    private float base, lightBase, shake, m2;
    private int ticks = 0, warm = 0, over = 0, group = 0;
    private long lastEvent = 0, lastEvidence = 0;

    /** Deteksi tiap detik. Skor = aturan sederhana untuk mengurutkan kejadian, bukan peluang. */
    private void detect() {
        float[] m = val[0];
        float mag = (float) Math.sqrt(m[0] * m[0] + m[1] * m[1] + m[2] * m[2]);
        boolean moving = shake > 1.5f;
        float sh = shake;
        shake = 0;
        if (warm < 10) {   // 10 detik pertama = baseline
            warm++;
            float old = base;
            base += (mag - base) / warm;
            m2 += (mag - old) * (mag - base);
            lightBase += (val[3][0] - lightBase) / warm;
            return;
        }
        float delta = Math.abs(mag - base);
        over = delta > Math.max(10, 3 * (float) Math.sqrt(m2 / 9)) ?   // ambang ikut noise baseline
                 over + 1 : 0;   // saring noise: harus bertahan 2 detik
        boolean magnet = over == 2;
        boolean light = Math.abs(val[3][0] - lightBase) > Math.max(20, lightBase * 0.5f);
        if (light) lightBase = val[3][0];
        if (!magnet && !moving && !light) return;
        String kind = magnet && moving ? "Magnet + gerakan (kemungkinan HP digerakkan)"
                : magnet ? "Medan magnet" : moving ? "Gerakan HP" : "Perubahan cahaya";
        int score = magnet ? (int) Math.min(100, 30 + delta * 2) : 30;
        if (moving) score = Math.max(10, score - 40);
        long now = System.currentTimeMillis();
        if (now - lastEvent > 5000) group++;   // kejadian berdekatan masuk grup yang sama
        lastEvent = now;
        String info = "Grup " + group + ": " + kind + ", skor " + score + ", selisih magnet " + Math.round(delta) + " uT, getar " + Math.round(sh * 10) / 10f + ", cahaya " + Math.round(val[3][0]) + " lux";
        row("kejadian,\"" + info + "\"");
        if (score >= 50) alert(info);
        if (score >= 50 && now - lastEvidence > 30000) {
            lastEvidence = now;
            evidence(info, now);
        }
    }

    private void alert(String s) {
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, "log") : new Notification.Builder(this);
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(8, b.setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("NIGHTWATCH").setContentText(s).setAutoCancel(true).build());
    }

    private void evidence(String info, long now) {
        try {
            File e = new File(file.getParentFile(), "bukti_" + now + ".txt");
            Writer w = new OutputStreamWriter(new FileOutputStream(e), "UTF-8");
            w.write(info + "\nSesi: " + file.getName() + "\n10 data terakhir:\n");
            for (String s : recent) w.write(s + "\n");
            w.close();
            Writer h2 = new FileWriter(e.getPath() + ".sha256");
            h2.write(sha256(e));
            h2.close();
            android.media.MediaScannerConnection.scanFile(this, new String[]{e.getPath(), e.getPath() + ".sha256"}, null, null);
            row("kejadian,\"Bukti disimpan: " + e.getName() + "\"");
        } catch (Exception ex) {
            row("kejadian,\"Gagal menyimpan bukti\"");
        }
    }

    public IBinder onBind(Intent i) { return null; }

    public int onStartCommand(Intent i, int flags, int id) {
        if (i != null && "STOP".equals(i.getAction())) { finishSession(); stopSelf(); return START_NOT_STICKY; }
        if (log != null) return START_STICKY;
        notice();
        SharedPreferences pr = getSharedPreferences("nw", MODE_PRIVATE);
        String saved = pr.getString("svc_file", null);
        try {
            file = saved != null ? new File(saved) : new File(NwRec.dir(this), "sesi_" + System.currentTimeMillis() + ".csv");
            boolean fresh = !file.exists();
            log = new OutputStreamWriter(new FileOutputStream(file, true), "UTF-8");
            if (fresh) log.write("waktu,jenis,mx,my,mz,ax,ay,az,gx,gy,gz,lux,hpa,baterai,suhu\n");
            row("kejadian,\"" + (saved != null ? "Layanan dipulihkan" : "Sesi latar belakang mulai, zona " + TimeZone.getDefault().getID()) + "\"");
        } catch (IOException e) {
            stopSelf();
            return START_NOT_STICKY;
        }
        pr.edit().putString("svc_file", file.getPath()).apply();
        running = true;
        sm = (SensorManager) getSystemService(SENSOR_SERVICE);
        for (int t : TYPES) {
            Sensor s = sm.getDefaultSensor(t);
            if (s != null) sm.registerListener(this, s, SensorManager.SENSOR_DELAY_NORMAL);
            else {
                row("kejadian,\"Sensor tipe " + t + " tidak tersedia\"");
                alert("Ada sensor yang tidak tersedia");
            }
        }
        lock = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nw:log");
        lock.acquire();
        h.postDelayed(tick, 1000);
        return START_STICKY;
    }

    private void notice() {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE))
                    .createNotificationChannel(new NotificationChannel("log", "Pemantauan", NotificationManager.IMPORTANCE_LOW));
            b = new Notification.Builder(this, "log");
        } else b = new Notification.Builder(this);
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, LogService.class).setAction("STOP"), 0);
        PendingIntent open = PendingIntent.getActivity(this, 2, new Intent(this, InvestigasiActivity.class), 0);
        startForeground(7, b.setSmallIcon(android.R.drawable.ic_menu_view).setContentTitle("NIGHTWATCH memantau")
                .setContentText("Sensor sedang dicatat").setContentIntent(open)
                .addAction(android.R.drawable.ic_media_pause, "Berhenti", stop).build());
    }

    public void onAccuracyChanged(Sensor s, int a) { }

    public void onSensorChanged(SensorEvent e) {
        for (int i = 0; i < TYPES.length; i++)
            if (e.sensor.getType() == TYPES[i]) System.arraycopy(e.values, 0, val[i], 0, Math.min(3, e.values.length));
        if (e.sensor.getType() == Sensor.TYPE_ACCELEROMETER) {
            float[] a = val[1];
            shake = Math.max(shake, Math.abs((float) Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]) - 9.81f));
        }
    }

    private final Runnable tick = new Runnable() {
        public void run() {
            Intent bat = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            int pct = bat == null ? -1 : bat.getIntExtra("level", -1) * 100 / Math.max(1, bat.getIntExtra("scale", 100));
            float temp = bat == null ? 0 : bat.getIntExtra("temperature", 0) / 10f;
            String line = String.format(Locale.US, "data,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.1f,%.1f,%d,%.1f",
                    val[0][0], val[0][1], val[0][2], val[1][0], val[1][1], val[1][2],
                    val[2][0], val[2][1], val[2][2], val[3][0], val[4][0], pct, temp);
            row(line);
            recent.add(line);
            if (recent.size() > 10) recent.removeFirst();
            detect();
            if (++ticks % 60 == 1 && file.getParentFile().getUsableSpace() < 200L << 20) alert("Penyimpanan hampir penuh");
            h.postDelayed(this, 1000);
        }
    };

    private void row(String s) {
        try {
            log.write(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()) + "," + s + "\n");
            log.flush();
        } catch (IOException ignored) { }
    }

    public static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        InputStream in = new FileInputStream(f);
        byte[] buf = new byte[8192];
        for (int n; (n = in.read(buf)) > 0; ) md.update(buf, 0, n);
        in.close();
        StringBuilder hex = new StringBuilder();
        for (byte x : md.digest()) hex.append(String.format("%02x", x & 255));
        return hex.toString();
    }

    private void finishSession() {
        getSharedPreferences("nw", MODE_PRIVATE).edit().remove("svc_file").apply();
        if (log == null) return;
        row("kejadian,\"Sesi selesai\"");
        try {
            log.close();
            Writer w = new FileWriter(file.getPath() + ".sha256");
            w.write(sha256(file));
            w.close();
            android.media.MediaScannerConnection.scanFile(this, new String[]{file.getPath(), file.getPath() + ".sha256"}, null, null);
        } catch (Exception ignored) { }
        log = null;
    }

    public void onDestroy() {
        running = false;
        if (log != null) alert("Layanan pemantauan berhenti");
        h.removeCallbacks(tick);
        if (sm != null) sm.unregisterListener(this);
        if (lock != null && lock.isHeld()) lock.release();
        try { if (log != null) log.close(); } catch (IOException ignored) { }
        super.onDestroy();
    }
}
