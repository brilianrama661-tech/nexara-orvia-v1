package com.nightwatch.app;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

/**
 * Mesin deteksi di HP kamera: EMF (sensor magnet), EVP (anomali suara), ORB (bintik cahaya melayang).
 * Tiga sinyal ini dicocokkan waktunya: jika dua jenis muncul dalam jendela 2 detik, jadi kejadian gabungan
 * EMF + SUARA (EVP) atau EMF + CAHAYA (ORB).
 *
 * Jujur soal batasnya: ini membaca perubahan sensor, bukan hantu. Lonjakan EMF di HP biasanya berasal
 * dari kabel listrik, logam, speaker, atau HP itu sendiri bergerak.
 */
public class GhostEngine implements SensorEventListener {
    private static final long WINDOW = 2000, COOLDOWN = 2000;

    private final SensorManager sm;
    private final Sensor mag;
    private final OrbDetector orbs = new OrbDetector();
    private volatile boolean enabled = true;
    private volatile int sens = 1;   // 0 rendah, 1 sedang, 2 tinggi
    private boolean started = false;

    // EMF
    private boolean gotMag = false, baseInit = false;
    private double base = 0;
    private float lastMag = 0, noise = 0.15f, emfNow = 0, devPeak = 0;
    // suara
    private float floorDb = -60f, dbNow = -90f, dbPeak = -90f;
    private int run = 0;
    private long lastAudioAt = 0;
    // orb
    private int orbCount = 0;
    // mode malam / infrared (perkiraan dari warna gambar)
    private float irScore = 0f;
    private boolean irMode = false;
    private int irTick = 0;
    // korelasi
    private long lastEmf = 0, lastEvp = 0, lastOrb = 0;
    private int pending = 0;

    public GhostEngine(Context c) {
        sm = (SensorManager) c.getApplicationContext().getSystemService(Context.SENSOR_SERVICE);
        mag = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD);
    }

    public void start() {
        if (started || mag == null) return;
        started = sm.registerListener(this, mag, SensorManager.SENSOR_DELAY_GAME);
    }

    public void stop() {
        if (!started) return;
        sm.unregisterListener(this);
        started = false;
    }

    public void setSensitivity(int s) { sens = Math.max(0, Math.min(2, s)); }
    public void setEnabled(boolean on) { enabled = on; }
    public boolean hasMagnet() { return mag != null; }

    /** Pembacaan EMF terakhir (µT), atau -1 jika sensor tidak ada / belum membaca. */
    public synchronized float peekEmf() { return gotMag ? emfNow : -1f; }

    private long motionAt = 0, spikeAt = 0, loudAt = 0, alarmAt = 0, motionLogAt = 0, orbAt = 0;

    /** Dipanggil tiap frame yang punya gerakan: catat ke log, alarm hanya bila ada sensor lain. */
    public synchronized void onMotion() {
        long now = System.currentTimeMillis();
        motionAt = now;
        if (now - motionLogAt > 3000) { motionLogAt = now; pending |= ParaSample.F_MOTION; }
        cekAlarm(now);
    }

    private void cekAlarm(long now) {
        boolean gerak = now - motionAt < 1500;
        boolean sensor = now - spikeAt < 1500 || now - loudAt < 1500;
        boolean orbEmf = now - orbAt < 1500 && now - spikeAt < 1500;
        if (((gerak && sensor) || orbEmf) && now - alarmAt > 5000) { alarmAt = now; pending |= ParaSample.F_ALARM; }
    }

    public synchronized void reset() {
        motionAt = 0; spikeAt = 0; loudAt = 0; alarmAt = 0; motionLogAt = 0; orbAt = 0;
        baseInit = false; noise = 0.15f; devPeak = 0;
        floorDb = -60f; run = 0; dbPeak = -90f;
        lastEmf = 0; lastEvp = 0; lastOrb = 0; pending = 0; orbCount = 0;
        irScore = 0f; irMode = false; irTick = 0;
        orbs.reset();
    }

    private float threshold() {
        float fl = sens == 0 ? 4f : sens == 1 ? 2.5f : 1.5f;
        return Math.max(fl, noise * 8f);
    }

    // ---------- EMF ----------
    public void onSensorChanged(SensorEvent e) {
        float x = e.values[0], y = e.values[1], z = e.values[2];
        float m = (float) Math.sqrt(x * x + y * y + z * z);
        long now = System.currentTimeMillis();
        synchronized (this) {
            gotMag = true;
            if (!baseInit) { base = m; lastMag = m; baseInit = true; }
            float dev = Math.abs(m - (float) base);
            noise += (Math.abs(m - lastMag) - noise) * 0.02f;
            lastMag = m;
            float thr = threshold();
            base += (m - base) * (dev < thr * 0.5f ? 0.02 : 0.0015);
            emfNow = m;
            if (m - base > 5f) { spikeAt = now; cekAlarm(now); }   // EMF naik > 5 uT
            if (dev > devPeak) devPeak = dev;
            if (enabled && dev >= thr && now - lastEmf > COOLDOWN) {
                lastEmf = now;
                pending |= ParaSample.F_EMF;
                if (near(lastEvp, now)) pending |= ParaSample.F_EMF_EVP;
                if (near(lastOrb, now)) pending |= ParaSample.F_EMF_ORB;
            }
        }
    }

    public void onAccuracyChanged(Sensor s, int a) { }

    private static boolean near(long t, long now) { return t != 0 && now - t <= WINDOW; }

    // ---------- EVP ----------
    /** Masukkan potongan suara PCM 16-bit mono (little endian) dari mikrofon kamera. */
    public void onAudio(byte[] pcm, int n) {
        int cnt = n / 2;
        if (cnt <= 0) return;
        long sum = 0;
        for (int i = 0; i < cnt; i++) {
            int s = (short) ((pcm[2 * i] & 0xFF) | (pcm[2 * i + 1] << 8));
            sum += s * s;
        }
        double rms = Math.sqrt(sum / (double) cnt);
        float db = rms < 1.0 ? -90f : (float) (20.0 * Math.log10(rms / 32768.0));
        long now = System.currentTimeMillis();
        synchronized (this) {
            dbNow = db;
            if (db > -20f) { loudAt = now; cekAlarm(now); }        // suara keras > -20 dBFS
            lastAudioAt = now;
            if (db > dbPeak) dbPeak = db;
            float margin = sens == 0 ? 16f : sens == 1 ? 11f : 8f;
            boolean anom = db > floorDb + margin && db > -48f;
            if (anom) {
                run++;
                if (run == 2 && enabled && now - lastEvp > COOLDOWN) {
                    lastEvp = now;
                    pending |= ParaSample.F_EVP;
                    if (near(lastEmf, now)) pending |= ParaSample.F_EMF_EVP;
                }
            } else {
                run = 0;
            }
            floorDb += (db - floorDb) * (anom ? 0.0005f : 0.02f);
            if (floorDb < -80f) floorDb = -80f;
        }
    }

    // ---------- ORB ----------
    /** Dipanggil dari thread pengolah frame. Mengembalikan kotak orb untuk digambar di monitor. */
    public float[] onFrame(byte[] y, int w, int h) {
        checkIr(y, w, h);
        float[] ob = orbs.process(y, w, h);
        long now = System.currentTimeMillis();
        boolean fresh = orbs.takeNewOrb();
        synchronized (this) {
            orbCount = ob.length / 4;
            if (fresh && enabled) { orbAt = now; cekAlarm(now); }
            if (fresh && enabled && now - lastOrb > COOLDOWN) {
                lastOrb = now;
                pending |= ParaSample.F_ORB;
                if (near(lastEmf, now)) pending |= ParaSample.F_EMF_ORB;
            }
        }
        return enabled ? ob : OrbDetector.NONE;
    }

    /**
     * Perkiraan mode malam / infrared: kamera IR menghasilkan gambar nyaris hitam-putih, jadi warna (chroma)
     * pada NV21 mendekati netral. Hanya perkiraan; dipakai untuk menandai bahwa "orb" di gambar seperti ini
     * sangat mungkin pantulan IR pada debu atau serangga dekat lensa.
     */
    private void checkIr(byte[] d, int w, int h) {
        if (++irTick % 5 != 0) return;
        int base = w * h;
        if (d == null || d.length < base + 128) return;
        int n = 0;
        long sum = 0;
        int limit = Math.min(d.length - 2, base + base / 2 - 2);
        for (int i = base; i < limit; i += 64) {
            int idx = i & ~1;
            sum += Math.abs((d[idx] & 0xFF) - 128) + Math.abs((d[idx + 1] & 0xFF) - 128);
            n++;
        }
        if (n == 0) return;
        boolean gray = (sum / (float) n) < 4f;
        irScore += ((gray ? 1f : 0f) - irScore) * 0.15f;
        synchronized (this) {
            if (!irMode && irScore > 0.7f) irMode = true;
            else if (irMode && irScore < 0.35f) irMode = false;
        }
    }

    // ---------- cuplikan untuk dikirim ----------
    public synchronized ParaSample snapshot(long now) {
        ParaSample s = new ParaSample();
        s.t = now;
        s.emfOk = gotMag;
        s.ir = irMode;
        s.emf = gotMag ? emfNow : 0f;
        float thr = threshold();
        s.dev = devPeak;
        float r = devPeak / thr;
        s.level = r < 0.2f ? 0 : r < 0.45f ? 1 : r < 0.75f ? 2 : r < 1f ? 3 : r < 2f ? 4 : 5;
        s.db = now - lastAudioAt > 1500 ? -90f : dbPeak;
        s.orbs = orbCount;
        s.flags = enabled ? pending : 0;
        pending = 0;
        devPeak = 0;
        dbPeak = -90f;
        return s;
    }
}
