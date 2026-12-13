package com.nightwatch.app;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Pertukaran kunci dan enkripsi untuk sambungan HP kamera - HP monitor.
 * 1. ECDH (secp256r1) membuat kunci sesi baru tiap sambungan. Penyadap pasif tidak bisa mengetahuinya.
 * 2. PIN / token sesi membuktikan identitas kedua sisi lewat HMAC-SHA256 yang mengikat nonce dan kedua kunci publik.
 * 3. Semua data setelah itu dienkripsi dan diautentikasi AES-128-GCM per rekaman, dengan penghitung berarah.
 * Catatan: ini bukan pengganti TLS bersertifikat. PIN berumur 5 menit dan hangus setelah dipakai, jadi
 * tebakan offline dari rekaman handshake tidak berguna setelah PIN kedaluwarsa.
 */
public final class SecureLink {
    private SecureLink() { }

    public static final int VERSION = 2;
    public static final int MAX_RECORD = 8 * 1024 * 1024;

    public static KeyPair newKeyPair() throws GeneralSecurityException {
        KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
        g.initialize(new ECGenParameterSpec("secp256r1"));
        return g.generateKeyPair();
    }

    public static byte[] agree(PrivateKey mine, byte[] theirsEncoded) throws GeneralSecurityException {
        PublicKey pub = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(theirsEncoded));
        KeyAgreement ka = KeyAgreement.getInstance("ECDH");
        ka.init(mine);
        ka.doPhase(pub, true);
        return ka.generateSecret();
    }

    public static byte[] hmac(byte[] key, byte[]... parts) throws GeneralSecurityException {
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(key, "HmacSHA256"));
        for (int i = 0; i < parts.length; i++) m.update(parts[i]);
        return m.doFinal();
    }

    private static byte[] ascii(String s) {
        try { return s.getBytes("UTF-8"); } catch (Exception e) { throw new RuntimeException(e); }
    }

    /** Bukti kepemilikan PIN/token. label: "C" dari monitor, "S" dari kamera. */
    public static byte[] proof(String credential, String label, byte[] nonce, byte[] pubS, byte[] pubC) throws GeneralSecurityException {
        return hmac(ascii(credential), ascii("NW-" + label), nonce, pubS, pubC);
    }

    public static byte[] sessionKey(byte[] shared, byte[] nonce, byte[] pubS, byte[] pubC) throws GeneralSecurityException {
        return Arrays.copyOf(hmac(shared, ascii("NW-KEY"), nonce, pubS, pubC), 16);
    }

    private static Cipher gcm(int mode, byte[] key, byte[] dirPrefix, long ctr) throws GeneralSecurityException {
        byte[] iv = new byte[12];
        System.arraycopy(dirPrefix, 0, iv, 0, 4);
        for (int i = 0; i < 8; i++) iv[4 + i] = (byte) (ctr >>> (56 - 8 * i));
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
        return c;
    }

    /** Arah: kamera -> monitor memakai {0,0,0,1}, monitor -> kamera memakai {0,0,0,2}. */
    public static final byte[] DIR_CAM = {0, 0, 0, 1}, DIR_MON = {0, 0, 0, 2};

    /** Mengumpulkan tulisan sampai flush(), lalu mengirimnya sebagai satu rekaman terenkripsi. */
    public static class SealOut extends OutputStream {
        private final OutputStream raw;
        private final byte[] key, dir;
        private long ctr = 0;
        private final ByteArrayOutputStream buf = new ByteArrayOutputStream(64 * 1024);

        public SealOut(OutputStream raw, byte[] key, byte[] dir) { this.raw = raw; this.key = key; this.dir = dir; }

        public synchronized void write(int b) { buf.write(b); }
        public synchronized void write(byte[] b, int off, int len) { buf.write(b, off, len); }

        public synchronized void flush() throws IOException {
            if (buf.size() > 0) {
                try {
                    byte[] ct = gcm(Cipher.ENCRYPT_MODE, key, dir, ctr++).doFinal(buf.toByteArray());
                    buf.reset();
                    raw.write(new byte[]{(byte) (ct.length >>> 24), (byte) (ct.length >>> 16), (byte) (ct.length >>> 8), (byte) ct.length});
                    raw.write(ct);
                } catch (GeneralSecurityException e) {
                    throw new IOException("Enkripsi gagal");
                }
            }
            raw.flush();
        }

        public void close() throws IOException { raw.close(); }
    }

    /** Membaca rekaman terenkripsi dan menyajikannya sebagai aliran byte biasa. Rekaman rusak / diubah = IOException. */
    public static class SealIn extends InputStream {
        private final DataInputStream raw;
        private final byte[] key, dir;
        private long ctr = 0;
        private byte[] cur = new byte[0];
        private int pos = 0;

        public SealIn(DataInputStream raw, byte[] key, byte[] dir) { this.raw = raw; this.key = key; this.dir = dir; }

        private void next() throws IOException {
            int n = raw.readInt();
            if (n < 16 || n > MAX_RECORD) throw new IOException("Rekaman tidak valid");
            byte[] ct = new byte[n];
            raw.readFully(ct);
            try {
                cur = gcm(Cipher.DECRYPT_MODE, key, dir, ctr++).doFinal(ct);
            } catch (GeneralSecurityException e) {
                throw new IOException("Data diubah atau kunci salah");
            }
            pos = 0;
        }

        public int read() throws IOException {
            while (pos >= cur.length) next();
            return cur[pos++] & 255;
        }

        public int read(byte[] b, int off, int len) throws IOException {
            if (len == 0) return 0;
            while (pos >= cur.length) next();
            int n = Math.min(len, cur.length - pos);
            System.arraycopy(cur, pos, b, off, n);
            pos += n;
            return n;
        }

        public int available() { return cur.length - pos; }

        public void close() throws IOException { raw.close(); }
    }
}
