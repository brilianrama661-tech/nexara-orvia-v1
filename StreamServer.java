package com.nightwatch.app;

import android.content.Context;
import android.Manifest;
import android.content.pm.PackageManager;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.os.BatteryManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.security.KeyPair;
import java.util.Arrays;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Enumeration;

/** Server di HP kamera: kirim video + kotak deteksi, terima suara walkie-talkie. Satu monitor dalam satu waktu. */
public class StreamServer {
    public interface Listener {
        void onClient(boolean connected, String address);
        /** Dipanggil dari thread sesi. Harus memblokir sampai pemilik HP kamera memilih Izinkan atau Tolak. */
        boolean approve(String address);
    }

    private static class Frame {
        byte[] jpeg; int w, h, rot; float[] boxes, orbs; long seq;
    }

    private final Context ctx;
    private volatile boolean listen = true;
    private final SessionPin pins;
    private final Listener listener;
    private final AudioPlayer player;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Object frameLock = new Object();
    private Frame latest;
    private long seq = 0;
    private ServerSocket server;
    private volatile boolean running;
    private volatile Socket client;
    private volatile boolean detect = true;
    private volatile int quality = -1;   // diminta monitor; -1 = ikut Setelan HP kamera
    private volatile boolean para = true;
    private GhostEngine engine;

    public StreamServer(Context c, SessionPin pins, Listener l) {
        this.ctx = c.getApplicationContext();
        this.pins = pins;
        this.listener = l;
        this.player = new AudioPlayer(c.getApplicationContext());
    }

    public boolean hasClient() { return client != null; }
    /** Putuskan monitor yang sedang tersambung (streaming berhenti seketika). */
    public void disconnectClient() { closeClient(); }
    /** true bila mikrofon HP ini sedang dibaca untuk monitor (siaran suara atau analisis EVP). */
    public boolean micActive() {
        return client != null && (listen || (para && engine != null))
                && ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }
    public boolean micStreaming() { return client != null && listen; }
    public boolean detectEnabled() { return detect; }
    public int requestedQuality() { return quality; }
    public boolean paraEnabled() { return para && engine != null; }
    public void setEngine(GhostEngine e) { engine = e; }

    public void start() {
        running = true;
        new Thread(new Runnable() { public void run() { acceptLoop(); } }, "nw-accept").start();
    }

    public void stop() {
        running = false;
        try { if (server != null) server.close(); } catch (Exception ignored) { }
        closeClient();
        player.stop();
    }

    private void closeClient() {
        Socket s = client;
        client = null;
        if (s != null) try { s.close(); } catch (Exception ignored) { }
        synchronized (frameLock) { frameLock.notifyAll(); }
    }

    /** Dipanggil dari thread pengolah frame. Hanya frame terbaru yang disimpan, frame lama dibuang. */
    public void publish(byte[] jpeg, int w, int h, int rot, float[] boxes, float[] orbs) {
        Frame f = new Frame();
        f.jpeg = jpeg; f.w = w; f.h = h; f.rot = rot; f.boxes = boxes; f.orbs = orbs;
        synchronized (frameLock) {
            f.seq = ++seq;
            latest = f;
            frameLock.notifyAll();
        }
    }

    private void acceptLoop() {
        try {
            server = new ServerSocket(Protocol.PORT);
            while (running) {
                final Socket s = server.accept();
                new Thread(new Runnable() { public void run() { session(s); } }, "nw-session").start();
            }
        } catch (Exception e) {
            // server ditutup
        }
    }

    private void notifyClient(final boolean on, final String addr) {
        main.post(new Runnable() { public void run() { listener.onClient(on, addr); } });
    }

    private void session(final Socket s) {
        boolean authed = false;
        String addr = String.valueOf(s.getInetAddress());
        try {
            s.setTcpNoDelay(true);
            s.setSoTimeout(8000);
            DataInputStream rawIn = new DataInputStream(new BufferedInputStream(s.getInputStream()));
            DataOutputStream rawOut = new DataOutputStream(new BufferedOutputStream(s.getOutputStream(), 64 * 1024));

            KeyPair kp = SecureLink.newKeyPair();
            byte[] pubS = kp.getPublic().getEncoded();
            byte[] nonce = new byte[16];
            new SecureRandom().nextBytes(nonce);
            ByteArrayOutputStream hb = new ByteArrayOutputStream();
            DataOutputStream hd = new DataOutputStream(hb);
            hd.writeByte(SecureLink.VERSION);
            hd.write(nonce);
            hd.writeShort(pubS.length);
            hd.write(pubS);
            Protocol.write(rawOut, Protocol.HELLO, hb.toByteArray(), 0, hb.size());

            int type = rawIn.readUnsignedByte();
            int len = rawIn.readInt();
            if (type != Protocol.AUTH || len < 70 || len > 600) { s.close(); return; }
            byte[] a = new byte[len];
            rawIn.readFully(a);
            int pl = ((a[0] & 0xFF) << 8) | (a[1] & 0xFF);
            if (pl < 60 || 2 + pl + 32 != len) { s.close(); return; }
            byte[] pubC = Arrays.copyOfRange(a, 2, 2 + pl);
            byte[] mac = Arrays.copyOfRange(a, 2 + pl, len);

            String[] cand = pins.candidates();   // [0] PIN, [1] token sesi
            String cred = null;
            boolean viaPin = false;
            if (cand[1] != null && MessageDigest.isEqual(mac, SecureLink.proof(cand[1], "C", nonce, pubS, pubC))) cred = cand[1];
            else if (cand[0] != null && MessageDigest.isEqual(mac, SecureLink.proof(cand[0], "C", nonce, pubS, pubC))) { cred = cand[0]; viaPin = true; }
            if (cred == null) {
                if (cand[0] != null) pins.failed();
                int reason = (pins.pinUsable() || pins.tokenUsable()) ? Protocol.FAIL_PIN : Protocol.FAIL_EXPIRED;
                try { Thread.sleep(1000); } catch (InterruptedException ignored) { }
                Protocol.write(rawOut, Protocol.AUTH_FAIL, new byte[]{(byte) reason}, 0, 1);
                s.close();
                return;
            }
            if (viaPin && !listener.approve(addr)) {   // pemilik HP kamera harus menyetujui monitor baru
                Protocol.write(rawOut, Protocol.AUTH_FAIL, new byte[]{(byte) Protocol.FAIL_DENIED}, 0, 1);
                s.close();
                return;
            }
            byte[] key = SecureLink.sessionKey(SecureLink.agree(kp.getPrivate(), pubC), nonce, pubS, pubC);
            byte[] proof = SecureLink.proof(cred, "S", nonce, pubS, pubC);
            Protocol.write(rawOut, Protocol.AUTH_OK, proof, 0, proof.length);
            String tok = viaPin ? pins.pinAccepted() : null;
            if (!viaPin) pins.tokenAccepted();
            DataInputStream in = new DataInputStream(new BufferedInputStream(new SecureLink.SealIn(rawIn, key, SecureLink.DIR_MON), 128 * 1024));
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new SecureLink.SealOut(rawOut, key, SecureLink.DIR_CAM), 64 * 1024));
            s.setSoTimeout(0);
            Socket old = client;
            client = s;
            quality = -1;
            if (old != null) try { old.close(); } catch (Exception ignored) { }
            authed = true;
            if (tok != null) { byte[] tb = tok.getBytes("UTF-8"); Protocol.write(out, Protocol.TOKEN, tb, 0, tb.length); }
            notifyClient(true, addr);
            listen = true;
            para = true;
            if (engine != null) { engine.setEnabled(true); engine.reset(); }
            startWriter(s, out);
            startMic(s, out);
            startPara(s, out);
            startStatus(s, out);

            while (running && client == s) {
                type = in.readUnsignedByte();
                len = in.readInt();
                if (len < 0 || len > Protocol.MAX_PAYLOAD) break;
                byte[] d = new byte[len];
                in.readFully(d);
                if (type == Protocol.TALK_START) player.start();
                else if (type == Protocol.AUDIO) player.write(d);
                else if (type == Protocol.TALK_STOP) player.stop();
                else if (type == Protocol.DETECT && len > 0) detect = d[0] == 1;
                else if (type == Protocol.LISTEN && len > 0) listen = d[0] == 1;
                else if (type == Protocol.QUALITY && len > 0) quality = Math.max(0, Math.min(2, d[0] & 0xFF));
                else if (type == Protocol.VOLUME && len > 0) setVolume(d[0] & 0xFF);
                else if (type == Protocol.PARA && len > 0) {
                    para = d[0] == 1;
                    if (engine != null) engine.setEnabled(para);
                }
            }
        } catch (Exception e) {
            // monitor putus
        } finally {
            try { s.close(); } catch (Exception ignored) { }
            if (client == s) client = null;
            if (client == null) player.stop();
            synchronized (frameLock) { frameLock.notifyAll(); }
            if (authed && client == null) { pins.clientGone(); notifyClient(false, addr); }
        }
    }

    private void startWriter(final Socket s, final DataOutputStream out) {
        new Thread(new Runnable() {
            public void run() {
                long last = 0;
                long lastSend = System.currentTimeMillis();
                try {
                    while (running && client == s) {
                        Frame f;
                        synchronized (frameLock) {
                            if (latest == null || latest.seq == last) frameLock.wait(1000);
                            f = latest;
                        }
                        if (client != s) break;
                        if (f == null || f.seq == last) {
                            if (System.currentTimeMillis() - lastSend > 3000) {
                                Protocol.write(out, Protocol.PING, null, 0, 0);
                                lastSend = System.currentTimeMillis();
                            }
                            continue;
                        }
                        lastSend = System.currentTimeMillis();
                        last = f.seq;
                        int nb = f.boxes.length / 4;
                        int no = f.orbs == null ? 0 : f.orbs.length / 4;
                        int total = 7 + nb * 16 + 1 + no * 16 + f.jpeg.length;
                        synchronized (out) {
                            out.writeByte(Protocol.FRAME);
                            out.writeInt(total);
                            out.writeShort(f.rot);
                            out.writeShort(f.w);
                            out.writeShort(f.h);
                            out.writeByte(nb);
                            for (int i = 0; i < nb * 4; i++) out.writeFloat(f.boxes[i]);
                            out.writeByte(no);
                            for (int i = 0; i < no * 4; i++) out.writeFloat(f.orbs[i]);
                            out.write(f.jpeg);
                            out.flush();
                        }
                    }
                } catch (Exception e) {
                    try { s.close(); } catch (Exception ignored) { }
                }
            }
        }, "nw-writer").start();
    }

    /** Kirim data EMF / EVP / ORB ke monitor 4x per detik dan tulis EMF LOG per detik ke file CSV di HP kamera. */
    private void startPara(final Socket s, final DataOutputStream out) {
        new Thread(new Runnable() {
            public void run() {
                ParaLog log = new ParaLog(ctx, "NIGHTWATCH_EMFLOG_");
                long lastSec = -1;
                try {
                    while (running && client == s) {
                        Thread.sleep(250);
                        GhostEngine e = engine;
                        if (e == null || !para) continue;
                        ParaSample p = e.snapshot(System.currentTimeMillis());
                        byte[] b = p.toBytes();
                        Protocol.write(out, Protocol.TELEMETRY, b, 0, b.length);
                        long sec = p.t / 1000;
                        if (p.flags != 0 || sec != lastSec) {
                            lastSec = sec;
                            log.add(p);
                            log.flush();
                        }
                    }
                } catch (Exception ex) {
                    try { s.close(); } catch (Exception ignored) { }
                } finally {
                    log.close();
                }
            }
        }, "nw-para").start();
    }

    /** Volume media HP kamera diatur dari monitor. Berlaku juga untuk suara walkie-talkie dan speaker eksternal. */
    private void setVolume(int level) {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.max(0, Math.min(max, level)), 0);
        } catch (Exception ignored) { }
    }

    /** Rute keluaran suara HP kamera: 0 speaker HP, 1 headset/kabel, 2 Bluetooth, 3 USB. */
    private int audioRoute(AudioManager am) {
        try {
            if (android.os.Build.VERSION.SDK_INT < 23) return 0;
            android.media.AudioDeviceInfo[] ds = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
            int route = 0;
            for (int i = 0; i < ds.length; i++) {
                int t = ds[i].getType();
                if (t == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || t == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO) return 2;
                if (t == android.media.AudioDeviceInfo.TYPE_USB_DEVICE || t == android.media.AudioDeviceInfo.TYPE_USB_HEADSET || t == android.media.AudioDeviceInfo.TYPE_USB_ACCESSORY) route = 3;
                else if ((t == android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES || t == android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET || t == android.media.AudioDeviceInfo.TYPE_LINE_ANALOG) && route == 0) route = 1;
            }
            return route;
        } catch (Exception e) {
            return 0;
        }
    }

    /** Paket status 7 byte: [baterai%][bit0=mengisi][volume][volume maks][suhu x10 (short)][rute suara]. Baterai 255 = tidak diketahui. */
    private static int recSec() {
        long s = NwRec.startMs;
        return s == 0 ? 0 : 1 + (int) ((System.currentTimeMillis() - s) / 1000);
    }

    private byte[] statusBytes(AudioManager am) {
        int pct = 255, flags = 0, temp = 0;
        try {
            Intent i = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (i != null) {
                int lv = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int sc = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                if (lv >= 0 && sc > 0) pct = Math.min(100, lv * 100 / sc);
                int st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                int pl = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
                if (pl != 0 || st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL) flags |= 1;
                temp = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
            }
        } catch (Exception ignored) { }
        int vol = 0, max = 15;
        try {
            vol = am.getStreamVolume(AudioManager.STREAM_MUSIC);
            max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        } catch (Exception ignored) { }
        return new byte[]{(byte) pct, (byte) flags, (byte) vol, (byte) max, (byte) ((temp >> 8) & 0xFF), (byte) (temp & 0xFF), (byte) audioRoute(am),
                (byte) (recSec() >> 16), (byte) (recSec() >> 8), (byte) recSec()};
    }

    /** Kirim baterai + volume HP kamera ke monitor. Volume dicek tiap 0,4 detik, jadi tombol volume di HP kamera juga ikut terbaca monitor. */
    private void startStatus(final Socket s, final DataOutputStream out) {
        new Thread(new Runnable() {
            public void run() {
                AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
                byte[] last = null;
                long lastSent = 0;
                try {
                    while (running && client == s) {
                        byte[] b = statusBytes(am);
                        long now = System.currentTimeMillis();
                        if (last == null || !java.util.Arrays.equals(b, last) || now - lastSent > 5000) {
                            Protocol.write(out, Protocol.STATUS, b, 0, b.length);
                            last = b;
                            lastSent = now;
                        }
                        Thread.sleep(400);
                    }
                } catch (Exception ex) {
                    try { s.close(); } catch (Exception ignored) { }
                }
            }
        }, "nw-status").start();
    }

    /** Kirim suara mikrofon kamera ke monitor (hanya jika monitor mau dengar dan izin mikrofon ada). */
    private void startMic(final Socket s, final DataOutputStream out) {
        new Thread(new Runnable() {
            public void run() {
                AudioRecord rec = null;
                byte[] buf = new byte[1280]; // 40 ms
                try {
                    while (running && client == s) {
                        boolean want = (listen || (para && engine != null)) && ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
                        if (!want) {
                            if (rec != null) { try { rec.stop(); } catch (Exception ignored) { } rec.release(); rec = null; }
                            Thread.sleep(300);
                            continue;
                        }
                        if (rec == null) {
                            int min = AudioRecord.getMinBufferSize(Protocol.AUDIO_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
                            rec = new AudioRecord(MediaRecorder.AudioSource.MIC, Protocol.AUDIO_RATE,
                                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 4096) * 2);
                            if (rec.getState() != AudioRecord.STATE_INITIALIZED) { rec.release(); rec = null; Thread.sleep(1000); continue; }
                            rec.startRecording();
                        }
                        int n = rec.read(buf, 0, buf.length);
                        if (n <= 0) { try { rec.stop(); } catch (Exception ignored) { } rec.release(); rec = null; Thread.sleep(300); continue; }
                        if (player.isActive()) continue; // monitor sedang bicara: jangan kirim balik (hindari dengung)
                        if (para && engine != null) engine.onAudio(buf, n);   // EVP: analisis anomali suara
                        if (listen) Protocol.write(out, Protocol.AUDIO_DOWN, buf, 0, n);
                    }
                } catch (Exception e) {
                    try { s.close(); } catch (Exception ignored) { }
                } finally {
                    if (rec != null) { try { rec.stop(); } catch (Exception ignored) { } try { rec.release(); } catch (Exception ignored) { } }
                }
            }
        }, "nw-mic").start();
    }

    public static String localIp() {
        try {
            String fallback = "-";
            Enumeration<NetworkInterface> ifs = NetworkInterface.getNetworkInterfaces();
            while (ifs.hasMoreElements()) {
                NetworkInterface ni = ifs.nextElement();
                if (!ni.isUp() || ni.isLoopback()) continue;
                Enumeration<InetAddress> as = ni.getInetAddresses();
                while (as.hasMoreElements()) {
                    InetAddress a = as.nextElement();
                    if (a instanceof Inet4Address && !a.isLoopbackAddress()) {
                        if (ni.getName().startsWith("wlan") || ni.getName().startsWith("ap")) return a.getHostAddress();
                        fallback = a.getHostAddress();
                    }
                }
            }
            return fallback;
        } catch (Exception e) {
            return "-";
        }
    }
}
