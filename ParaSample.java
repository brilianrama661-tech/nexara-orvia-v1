package com.nightwatch.app;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Satu cuplikan data EMF / suara (EVP) / cahaya (ORB) dari HP kamera. Dikirim ke monitor 4x per detik. */
public final class ParaSample {
    public static final int F_EMF = 1, F_EVP = 2, F_ORB = 4, F_EMF_EVP = 8, F_EMF_ORB = 16, F_MOTION = 32, F_ALARM = 64;
    public static final int F_SENSOR = 31;   // kejadian sensor, tanpa gerakan

    public long t;          // waktu (ms, epoch)
    public float emf;       // kuat medan magnet total, mikroTesla
    public float dev;       // simpangan dari baseline, mikroTesla
    public float db;        // level suara, dBFS (-90 = hening)
    public int level;       // 0..5 (lampu K-II)
    public int orbs;        // jumlah orb kandidat di gambar
    public int flags;       // F_*
    public boolean emfOk;   // sensor magnet ada
    public boolean ir;      // gambar nyaris hitam-putih: kemungkinan mode malam / infrared

    public byte[] toBytes() {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream(32);
            DataOutputStream o = new DataOutputStream(bos);
            o.writeLong(t);
            o.writeFloat(emf);
            o.writeFloat(dev);
            o.writeFloat(db);
            o.writeByte(level);
            o.writeByte(orbs);
            o.writeByte(flags);
            o.writeByte((emfOk ? 1 : 0) | (ir ? 2 : 0));
            return bos.toByteArray();
        } catch (IOException e) {
            return new byte[0];
        }
    }

    public static ParaSample parse(byte[] d) {
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(d));
            ParaSample s = new ParaSample();
            s.t = in.readLong();
            s.emf = in.readFloat();
            s.dev = in.readFloat();
            s.db = in.readFloat();
            s.level = in.readUnsignedByte();
            s.orbs = in.readUnsignedByte();
            s.flags = in.readUnsignedByte();
            int ob = in.readUnsignedByte();
            s.emfOk = (ob & 1) != 0;
            s.ir = (ob & 2) != 0;
            return s;
        } catch (IOException e) {
            return null;
        }
    }

    public boolean isCombo() { return (flags & (F_EMF_EVP | F_EMF_ORB)) != 0; }

    /** Teks untuk banner di layar. Kosong kalau tidak ada kejadian. */
    public String eventLabel() {
        if ((flags & F_ALARM) != 0) return "ALARM: GERAKAN + SENSOR";
        if ((flags & F_SENSOR) == 0 && (flags & F_MOTION) != 0) return "OBJEK BERGERAK";
        boolean a = (flags & F_EMF_EVP) != 0, b = (flags & F_EMF_ORB) != 0;
        if (a && b) return "EMF + SUARA + CAHAYA";
        if (a) return "EMF + SUARA (EVP)";
        if (b) return "EMF + CAHAYA (ORB)";
        if ((flags & F_EMF) != 0) return "LONJAKAN EMF";
        if ((flags & F_EVP) != 0) return "ANOMALI SUARA (EVP)";
        if ((flags & F_ORB) != 0) return "ORB TERDETEKSI";
        return "";
    }

    /** Kode pendek untuk log / CSV. */
    public String eventCode() {
        if ((flags & F_ALARM) != 0) return "ALARM";
        if ((flags & F_SENSOR) == 0 && (flags & F_MOTION) != 0) return "GERAK";
        boolean a = (flags & F_EMF_EVP) != 0, b = (flags & F_EMF_ORB) != 0;
        if (a && b) return "EMF+EVP+ORB";
        if (a) return "EMF+EVP";
        if (b) return "EMF+ORB";
        if ((flags & F_EMF) != 0) return "EMF";
        if ((flags & F_EVP) != 0) return "EVP";
        if ((flags & F_ORB) != 0) return "ORB";
        return "";
    }

    public int eventColor() {
        if ((flags & F_ALARM) != 0) return 0xFFFF1F3D;
        if (isCombo()) return 0xFFFF4D6A;
        if ((flags & F_EMF) != 0) return 0xFFFFC66D;
        if ((flags & F_EVP) != 0) return 0xFF2DD4FF;
        if ((flags & F_ORB) != 0) return 0xFFD16BFF;
        return 0xFFF2F6FC;
    }

    public String timeText() {
        return new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date(t));
    }

    /** Satu baris log yang enak dibaca (font monospace). */
    public String line() {
        String e = eventCode();
        return String.format(Locale.US, "%s %5.1fµT L%d %4.0fdB O%d%s", timeText(), emf, level, db, orbs,
                e.length() > 0 ? "  " + e : "");
    }

    public String csv() {
        String ts = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date(t));
        return String.format(Locale.US, "%s,%.2f,%.2f,%d,%.1f,%d,%s", ts, emf, dev, level, db, orbs, eventCode());
    }
}
