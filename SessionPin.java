package com.nightwatch.app;

import java.security.SecureRandom;

/**
 * PIN sesi di HP kamera. Hanya di memori, tidak pernah disimpan ke penyimpanan.
 * - Baru setiap sesi (renew), berlaku VALID_MS, maksimal MAX_TRIES tebakan salah.
 * - Dipakai sekali: setelah monitor berhasil masuk, PIN hangus dan diganti token sesi acak
 *   (hanya di memori) untuk menyambung ulang saat jaringan putus, selama sesi belum dicabut.
 */
public class SessionPin {
    public static final long VALID_MS = 5 * 60 * 1000L;
    public static final long GRACE_MS = 2 * 60 * 1000L;   // masa menyambung ulang setelah koneksi putus
    public static final int MAX_TRIES = 5;

    private final SecureRandom rnd = new SecureRandom();
    private String pin;
    private long expires;
    private int tries;
    private boolean used;
    private String token;
    private boolean live;
    private long graceUntil;

    public SessionPin() { renew(); }

    /** PIN baru. Token sesi lama dicabut. */
    public synchronized String renew() {
        pin = String.valueOf(100000 + rnd.nextInt(900000));
        expires = System.currentTimeMillis() + VALID_MS;
        tries = 0;
        used = false;
        token = null;
        live = false;
        graceUntil = 0;
        return pin;
    }

    public synchronized String pin() { return pin; }

    public synchronized boolean pinUsable() {
        return pin != null && !used && tries < MAX_TRIES && System.currentTimeMillis() < expires;
    }

    public synchronized long remainingMs() {
        return pinUsable() ? Math.max(0, expires - System.currentTimeMillis()) : 0;
    }

    /** 0 = bisa dipakai, 1 = kedaluwarsa, 2 = terlalu banyak salah, 3 = sudah dipakai / dicabut. */
    public synchronized int pinState() {
        if (pin == null || used) return 3;
        if (tries >= MAX_TRIES) return 2;
        if (System.currentTimeMillis() >= expires) return 1;
        return 0;
    }

    public synchronized boolean tokenUsable() {
        return token != null && (live || System.currentTimeMillis() < graceUntil);
    }

    /** Kredensial yang boleh dicoba sekarang: [0] = PIN atau null, [1] = token atau null. */
    public synchronized String[] candidates() {
        return new String[]{pinUsable() ? pin : null, tokenUsable() ? token : null};
    }

    public synchronized void failed() { tries++; }

    /** Monitor masuk dengan PIN: PIN hangus, keluarkan token sesi. */
    public synchronized String pinAccepted() {
        used = true;
        byte[] b = new byte[16];
        rnd.nextBytes(b);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < b.length; i++) sb.append(String.format("%02x", b[i] & 255));
        token = sb.toString();
        live = true;
        return token;
    }

    public synchronized void tokenAccepted() { live = true; }

    public synchronized void clientGone() {
        live = false;
        graceUntil = System.currentTimeMillis() + GRACE_MS;
    }

    /** Putuskan monitor sekarang dan wajibkan PIN baru, tapi langsung buat PIN baru. */
    public synchronized void disconnectAndRenew() { renew(); }

    /** Cabut sesi: tidak ada yang bisa masuk sampai Generate New PIN ditekan. */
    public synchronized void revoke() {
        pin = null;
        used = true;
        token = null;
        live = false;
        graceUntil = 0;
    }
}
