package com.nightwatch.app;

import android.content.Context;
import android.os.Environment;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

/**
 * Mode Investigasi: fase BASELINE (kondisi normal) lalu fase INVESTIGASI.
 * Kejadian hanya ditandai "melebihi baseline" bila nilainya jauh di atas kondisi normal yang terukur.
 * Hasil akhirnya laporan teks yang bisa dibagikan ke orang lain untuk dinilai.
 */
public class Investigator {
    public static final int IDLE = 0, BASELINE = 1, INVESTIGATE = 2;
    public static final String[] CHECKLIST = {
            "Listrik ruangan dimatikan / sumber EMF dijauhkan",
            "Logam dan speaker dijauhkan dari HP kamera",
            "Jendela ditutup, hewan peliharaan di luar",
            "HP kamera diam di tripod (tidak dipegang)",
            "Ruangan kosong selama baseline"};

    private static class Stat {
        long n; double mean, m2, max = -1e9;
        void add(double x) { n++; double d = x - mean; mean += d / n; m2 += d * (x - mean); if (x > max) max = x; }
        double sd() { return n > 1 ? Math.sqrt(m2 / (n - 1)) : 0; }
    }

    private int phase = IDLE;
    private long baseStart, baseEnd, invStart, invEnd;
    private final Stat emf = new Stat(), db = new Stat();
    private int baseEvents = 0, baseOrbEvents = 0;
    private final ArrayList<ParaSample> events = new ArrayList<ParaSample>();
    private boolean[] checks = new boolean[CHECKLIST.length];
    private long samples = 0, irSamples = 0;
    private int orbAll = 0, orbIr = 0;

    public int phase() { return phase; }

    public void startBaseline(boolean[] c) {
        checks = c.clone();
        phase = BASELINE;
        baseStart = System.currentTimeMillis();
    }

    public void startInvestigation() {
        baseEnd = System.currentTimeMillis();
        invStart = baseEnd;
        phase = INVESTIGATE;
    }

    public void finish() {
        invEnd = System.currentTimeMillis();
        phase = IDLE;
    }

    public long elapsedMs() {
        long now = System.currentTimeMillis();
        return phase == BASELINE ? now - baseStart : phase == INVESTIGATE ? now - invStart : 0;
    }

    public int eventCount() { return phase == BASELINE ? baseEvents : events.size(); }

    public void add(ParaSample s) {
        if (phase != IDLE) {
            samples++;
            if (s.ir) irSamples++;
            if ((s.flags & (ParaSample.F_ORB | ParaSample.F_EMF_ORB)) != 0) { orbAll++; if (s.ir) orbIr++; }
        }
        if (phase == BASELINE) {
            if (s.emfOk) emf.add(s.dev);
            if (s.db > -89f) db.add(s.db);
            if ((s.flags & ParaSample.F_SENSOR) != 0) {
                baseEvents++;
                if ((s.flags & (ParaSample.F_ORB | ParaSample.F_EMF_ORB)) != 0) baseOrbEvents++;
            }
        } else if (phase == INVESTIGATE && (s.flags & ParaSample.F_SENSOR) != 0) {
            events.add(s);
        }
    }

    private double emfThr() { return Math.max(emf.mean + 4 * emf.sd(), emf.max * 1.2); }
    private double dbThr() { return Math.max(db.mean + 4 * db.sd(), db.max + 3); }

    private boolean orbAbove() {
        double bh = Math.max(1e-9, (baseEnd - baseStart) / 3600000.0), ih = Math.max(1e-9, (invEnd - invStart) / 3600000.0);
        int io = 0;
        for (int i = 0; i < events.size(); i++) if ((events.get(i).flags & (ParaSample.F_ORB | ParaSample.F_EMF_ORB)) != 0) io++;
        return io / ih >= 2.0 * (baseOrbEvents / bh) && io >= 3;
    }

    private boolean above(ParaSample s, boolean orbUp) {
        boolean hasEmf = (s.flags & (ParaSample.F_EMF | ParaSample.F_EMF_EVP | ParaSample.F_EMF_ORB)) != 0;
        boolean hasEvp = (s.flags & (ParaSample.F_EVP | ParaSample.F_EMF_EVP)) != 0;
        boolean hasOrb = (s.flags & (ParaSample.F_ORB | ParaSample.F_EMF_ORB)) != 0;
        if (emf.n < 20) return false;   // baseline terlalu pendek untuk menilai
        boolean e = !hasEmf || s.dev > emfThr();
        boolean v = !hasEvp || s.db > dbThr();
        boolean o = !hasOrb || orbUp;
        return e && v && o;
    }

    private static String dur(long ms) {
        long m = ms / 60000, s = (ms / 1000) % 60;
        return m + " mnt " + s + " dtk";
    }

    private static String ts(long t) { return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date(t)); }

    public String report() {
        StringBuilder b = new StringBuilder();
        boolean orbUp = orbAbove();
        long bd = baseEnd - baseStart, id = invEnd - invStart;
        b.append("LAPORAN INVESTIGASI NIGHTWATCH\n==============================\n\n");
        b.append("PERSIAPAN (dicentang pengguna)\n");
        for (int i = 0; i < CHECKLIST.length; i++) b.append(checks[i] ? " [x] " : " [ ] ").append(CHECKLIST[i]).append('\n');
        b.append("\nBASELINE (kondisi normal)\n");
        b.append(" Mulai   : ").append(ts(baseStart)).append("\n Durasi  : ").append(dur(bd)).append('\n');
        if (bd < 3600000L) b.append(" PERINGATAN: baseline kurang dari 60 menit, penilaian kurang kuat.\n");
        b.append(String.format(Locale.US, " EMF simpangan: rata-rata %.2f uT, maks %.2f uT, ambang anomali %.2f uT\n", emf.mean, emf.max, emfThr()));
        b.append(String.format(Locale.US, " Suara: rata-rata %.1f dB, maks %.1f dB, ambang anomali %.1f dB\n", db.mean, db.max, dbThr()));
        b.append(" Kejadian saat baseline (rutin): ").append(baseEvents).append(" (orb: ").append(baseOrbEvents).append(")\n");

        b.append("\nINVESTIGASI\n Mulai   : ").append(ts(invStart)).append("\n Durasi  : ").append(dur(id)).append('\n');
        int nAbove = 0, cE = 0, cV = 0, cO = 0, cEV = 0, cEO = 0, aE = 0, aV = 0, aO = 0, aEV = 0, aEO = 0;
        for (int i = 0; i < events.size(); i++) {
            ParaSample s = events.get(i);
            boolean up = above(s, orbUp);
            if (up) nAbove++;
            int f = s.flags;
            if ((f & ParaSample.F_EMF) != 0) { cE++; if (up) aE++; }
            if ((f & ParaSample.F_EVP) != 0) { cV++; if (up) aV++; }
            if ((f & ParaSample.F_ORB) != 0) { cO++; if (up) aO++; }
            if ((f & ParaSample.F_EMF_EVP) != 0) { cEV++; if (up) aEV++; }
            if ((f & ParaSample.F_EMF_ORB) != 0) { cEO++; if (up) aEO++; }
        }
        b.append(" Total kejadian: ").append(events.size()).append(", melebihi baseline: ").append(nAbove).append('\n');
        b.append(" EMF ").append(cE).append(" (").append(aE).append(" di atas)   EVP ").append(cV).append(" (").append(aV)
         .append(")   ORB ").append(cO).append(" (").append(aO).append(")\n");
        b.append(" EMF+SUARA ").append(cEV).append(" (").append(aEV).append(" di atas)   EMF+CAHAYA ").append(cEO)
         .append(" (").append(aEO).append(" di atas)\n");
        b.append(" Laju orb: ").append(orbUp ? "jauh di atas laju baseline\n" : "tidak jauh di atas laju baseline\n");

        b.append("\nMODE MALAM / INFRARED (perkiraan dari warna gambar)\n");
        int irPct = samples > 0 ? (int) (irSamples * 100 / samples) : 0;
        b.append(" Gambar nyaris hitam-putih: ").append(irPct).append("% dari waktu pengamatan\n");
        b.append(" Kejadian ORB saat mode IR: ").append(orbIr).append(" dari ").append(orbAll).append('\n');
        if (orbIr > 0) b.append(" Orb di gambar IR paling sering pantulan cahaya IR pada debu, serangga, atau tetesan dekat lensa.\n Bersihkan lensa dan ruangan, lalu ulangi sebelum menganggapnya anomali.\n");

        b.append("\nDAFTAR KEJADIAN\n");
        if (events.isEmpty()) b.append(" (tidak ada)\n");
        for (int i = 0; i < events.size(); i++) {
            ParaSample s = events.get(i);
            b.append(String.format(Locale.US, " %s  %-12s EMF %.1fuT dev %.1f  %.0fdB  orb %d  %s\n", s.timeText(), s.eventCode(),
                    s.emf, s.dev, s.db, s.orbs, above(s, orbUp) ? "[DI ATAS BASELINE]" : "[normal]"));
        }

        b.append("\nKESIMPULAN OTOMATIS (konservatif)\n");
        if (emf.n < 20) b.append(" Baseline terlalu pendek: kejadian tidak bisa dinilai.\n");
        else if (nAbove == 0) b.append(" Tidak ada kejadian yang melebihi kondisi normal. Tidak ada yang perlu dijelaskan.\n");
        else {
            b.append(" ").append(nAbove).append(" kejadian melebihi baseline. Ini BUKAN bukti hantu; artinya ada sesuatu yang berubah\n");
            b.append(" dan belum dijelaskan oleh kondisi normal.\n");
            if (aE >= 3 || aV >= 3 || aO >= 3 || aEV >= 2 || aEO >= 2) b.append(" Kejadian berulang. Langkah berikut: ulangi di kondisi sama.\n");
            else b.append(" Belum berulang. Ulangi pengamatan di kondisi yang sama sebelum menyimpulkan apa pun.\n");
        }
        b.append("\n").append(InfoContent.reportFactors());
        b.append("\nLANGKAH PEMBUKTIAN YANG MASIH HARUS DILAKUKAN\n");
        b.append(" - Bandingkan dengan alat kedua (HP lain / EMF meter) pada waktu yang sama (cocokkan CSV).\n");
        b.append(" - Simpan video utuh, bukan potongan. Rekam dari HP kamera (tombol Mulai rekam).\n");
        b.append(" - Berikan laporan + CSV + video ke orang yang skeptis dan minta mereka mencari penjelasan biasa.\n");
        b.append("\nCatatan: EMF, EVP, dan ORB di sini hanya pembacaan sensor HP. Penyebab biasa: kabel listrik, logam,\n");
        b.append("speaker, debu, serangga, pantulan lensa/IR, dan noise mikrofon.\n");
        return b.toString();
    }

    public String save(Context ctx) {
        try {
            File dir = ctx.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS);
            if (dir == null) dir = ctx.getFilesDir();
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, "NIGHTWATCH_LAPORAN_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".txt");
            OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(f), "UTF-8");
            w.write(report());
            w.close();
            return f.getAbsolutePath();
        } catch (Exception e) {
            return "";
        }
    }
}
