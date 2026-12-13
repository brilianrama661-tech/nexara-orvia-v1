package com.nightwatch.app;

import java.io.DataOutputStream;
import java.io.IOException;
import java.security.MessageDigest;

/** Protokol TCP sederhana: [type:1][length:4][payload]. */
public final class Protocol {
    private Protocol() { }

    public static final int PORT = 8554;
    public static final int MAX_PAYLOAD = 4 * 1024 * 1024;
    public static final int AUDIO_RATE = 16000;

    // Kamera -> Monitor
    public static final int HELLO = 1;
    public static final int AUTH_OK = 2;
    public static final int AUTH_FAIL = 3;
    public static final int FRAME = 4;
    public static final int PING = 5;
    public static final int AUDIO_DOWN = 6;   // suara mikrofon kamera -> monitor
    public static final int TELEMETRY = 7;    // data EMF / EVP / ORB kamera -> monitor (4x per detik)
    public static final int TOKEN = 9;        // kamera -> monitor: token sesi untuk menyambung ulang (sudah terenkripsi)
    public static final int STATUS = 8;       // baterai + volume HP kamera -> monitor (tiap berubah, minimal 5 detik sekali)

    // Alasan AUTH_FAIL (1 byte): salah PIN, PIN kedaluwarsa/terkunci, ditolak pemilik HP kamera
    public static final int FAIL_PIN = 1, FAIL_EXPIRED = 2, FAIL_DENIED = 3;

    // Monitor -> Kamera
    public static final int AUTH = 16;
    public static final int TALK_START = 17;
    public static final int AUDIO = 18;
    public static final int TALK_STOP = 19;
    public static final int DETECT = 20;
    public static final int LISTEN = 21;      // monitor minta dengar suara kamera on/off
    public static final int PARA = 22;        // monitor: analisis EMF / EVP / ORB on/off
    public static final int QUALITY = 24;     // monitor: kualitas video 0 hemat, 1 seimbang, 2 tajam (1 byte)
    public static final int VOLUME = 23;      // monitor: atur volume HP kamera (1 byte, 0..max)

    public static void write(DataOutputStream out, int type, byte[] data, int off, int len) throws IOException {
        synchronized (out) {
            out.writeByte(type);
            out.writeInt(len);
            if (len > 0) out.write(data, off, len);
            out.flush();
        }
    }

    /** Respons tantangan: SHA-256(nonce + pin). PIN tidak pernah dikirim langsung. */
    public static byte[] hash(byte[] nonce, String pin) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(nonce);
            md.update(pin.getBytes("UTF-8"));
            return md.digest();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
