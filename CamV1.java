package com.nightwatch.app;

import java.util.UUID;

/**
 * Fondasi NIGHTWATCH CAM V-1 (perangkat belum ada, jadi semuanya BELUM DIUJI).
 * Rancangan yang dipakai firmware nanti:
 *  1. BLE: kamera menyiarkan CAM_SERVICE. Karakteristik CAM_INFO (baca saja) berisi teks
 *     "NWCAM1|ip|port|nama|baterai%|firmware" (baterai -1 bila tidak ada). Tidak ada rahasia yang lewat BLE.
 *  2. Wi-Fi: aplikasi menyambung ke ip:port memakai protokol NIGHTWATCH yang sama dengan HP kamera
 *     (HELLO, ECDH, bukti PIN sesi lewat HMAC, lalu AES-GCM). Jadi enkripsi, PIN sesi, dan persetujuan
 *     sudah ditangani SecureLink/SessionPin; firmware harus mengimplementasikan protokol itu.
 *  3. Audio dan baterai: dikirim lewat pesan AUDIO_DOWN dan STATUS yang sama; ditampilkan hanya bila kamera mengirimnya.
 */
public final class CamV1 {
    private CamV1() { }

    public static final UUID SERVICE = UUID.fromString("4e570010-0000-4e57-8000-4e4947485401");
    public static final UUID INFO = UUID.fromString("4e570011-0000-4e57-8000-4e4947485401");

    public static class Info {
        public String ip = "", name = "";
        public int port = Protocol.PORT, battery = -1;
        public String firmware = "";
    }

    /** @return null bila format tidak dikenali atau IP tidak valid. */
    public static Info parse(String v) {
        if (v == null) return null;
        String[] f = v.split("\\|");
        if (f.length < 4 || !f[0].equals("NWCAM1") || !f[1].matches("[0-9.]{7,15}")) return null;
        Info i = new Info();
        i.ip = f[1];
        try { i.port = Integer.parseInt(f[2]); } catch (Exception e) { return null; }
        i.name = f[3];
        if (f.length > 4) try { i.battery = Integer.parseInt(f[4]); } catch (Exception ignored) { }
        if (f.length > 5) i.firmware = f[5];
        return i;
    }
}
