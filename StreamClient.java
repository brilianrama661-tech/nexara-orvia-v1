package com.nightwatch.app;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.security.KeyPair;
import java.security.MessageDigest;
import java.util.Arrays;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Sisi monitor: sambung ke HP kamera, terima frame, kirim suara (tahan untuk bicara).
 * Tiga thread terpisah supaya halus: pembaca jaringan, pendecode gambar, pemutar suara.
 * Pembaca selalu menyimpan HANYA frame terbaru, jadi tidak pernah menumpuk dan tidak ada lag yang bertambah.
 */
public class StreamClient {
    public static final int CONNECTING = 0, LIVE = 1, FAILED = 2, CLOSED = 3;

    public interface Listener {
        void onState(int state, String message);                          // thread jaringan
        void onFrame(Bitmap bmp, int rot, float[] boxes, float[] orbs);   // thread decoder
        void onPara(ParaSample s);                                        // thread jaringan
        void onRec(int sec);
        void onStatus(int batt, boolean charging, int vol, int volMax, float tempC, int route);   // thread jaringan (batt -1 = tidak diketahui; route 0 HP, 1 kabel, 2 bluetooth, 3 usb)
    }

    /** Token sesi dari HP kamera, hanya di memori, untuk menyambung ulang tanpa PIN baru selama sesi belum dicabut. */
    private static volatile String token, tokenHost;
    public static void forgetToken() { token = null; tokenHost = null; }

    private final Listener listener;
    private final String host, pin;
    private final Bitmap[] ring = new Bitmap[3];
    private int ringIdx = 0;
    private volatile Socket socket;
    private volatile DataOutputStream out;
    private volatile boolean closed = false;
    private volatile boolean alive = false;
    private volatile boolean talking = false;
    private volatile boolean listen = true;
    private volatile boolean para = true;
    private volatile float gain = 1f;
    private AudioTrack track;   // hanya disentuh thread suara
    private Thread talkThread;
    private final ExecutorService control = Executors.newSingleThreadExecutor();
    private final Object frameLock = new Object();
    private byte[] pending;
    private final BlockingQueue<byte[]> audioQ = new ArrayBlockingQueue<byte[]>(12);

    public StreamClient(String host, String pin, Listener l) {
        this.host = host; this.pin = pin; this.listener = l;
    }

    public void connect() {
        new Thread(new Runnable() { public void run() { run0(); } }, "nw-client").start();
    }

    public void close() {
        closed = true;
        stopTalk();
        Socket s = socket;
        if (s != null) try { s.close(); } catch (Exception ignored) { }
        synchronized (frameLock) { frameLock.notifyAll(); }
        control.shutdown();
    }

    private void ctl(Runnable r) {
        try { control.execute(r); } catch (Exception ignored) { }
    }

    private void run0() {
        listener.onState(CONNECTING, "Menghubungkan...");
        Socket s = new Socket();
        try {
            s.setReceiveBufferSize(256 * 1024);
            s.connect(new InetSocketAddress(host, Protocol.PORT), 5000);
            s.setTcpNoDelay(true);
            s.setSoTimeout(8000);
            socket = s;
            DataInputStream rawIn = new DataInputStream(new BufferedInputStream(s.getInputStream(), 128 * 1024));
            DataOutputStream rawOut = new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));

            int type = rawIn.readUnsignedByte();
            int len = rawIn.readInt();
            if (type != Protocol.HELLO || len < 20 || len > 400) throw new Exception("Bukan HP kamera NIGHTWATCH");
            byte[] hello = new byte[len];
            rawIn.readFully(hello);
            if ((hello[0] & 0xFF) != SecureLink.VERSION) throw new Exception("Versi NIGHTWATCH di HP kamera berbeda. Perbarui aplikasi di kedua HP.");
            byte[] nonce = Arrays.copyOfRange(hello, 1, 17);
            int pl = ((hello[17] & 0xFF) << 8) | (hello[18] & 0xFF);
            if (19 + pl != len) throw new Exception("Data HP kamera tidak valid");
            byte[] pubS = Arrays.copyOfRange(hello, 19, 19 + pl);

            KeyPair kp = SecureLink.newKeyPair();
            byte[] pubC = kp.getPublic().getEncoded();
            boolean useToken = token != null && host.equals(tokenHost);
            String cred = useToken ? token : pin;
            byte[] mac = SecureLink.proof(cred, "C", nonce, pubS, pubC);
            ByteArrayOutputStream ab = new ByteArrayOutputStream();
            DataOutputStream ad = new DataOutputStream(ab);
            ad.writeShort(pubC.length);
            ad.write(pubC);
            ad.write(mac);
            Protocol.write(rawOut, Protocol.AUTH, ab.toByteArray(), 0, ab.size());

            type = rawIn.readUnsignedByte();
            len = rawIn.readInt();
            if (len < 0 || len > 64) throw new Exception("Jawaban HP kamera tidak valid");
            byte[] reply = new byte[len];
            rawIn.readFully(reply);
            if (type != Protocol.AUTH_OK) {
                int reason = reply.length > 0 ? reply[0] : Protocol.FAIL_PIN;
                if (useToken) {
                    forgetToken();
                    listener.onState(FAILED, "PIN baru diperlukan: sesi sebelumnya sudah berakhir");
                } else if (reason == Protocol.FAIL_EXPIRED) {
                    listener.onState(FAILED, "PIN kedaluwarsa atau terkunci. Buat PIN baru di HP kamera");
                } else if (reason == Protocol.FAIL_DENIED) {
                    listener.onState(FAILED, "Ditolak oleh pemilik HP kamera");
                } else {
                    listener.onState(FAILED, "PIN salah");
                }
                s.close();
                return;
            }
            if (!MessageDigest.isEqual(reply, SecureLink.proof(cred, "S", nonce, pubS, pubC))) {
                listener.onState(FAILED, "PIN tidak cocok: HP kamera tidak dapat dibuktikan");
                s.close();
                return;
            }
            byte[] key = SecureLink.sessionKey(SecureLink.agree(kp.getPrivate(), pubS), nonce, pubS, pubC);
            DataInputStream in = new DataInputStream(new BufferedInputStream(new SecureLink.SealIn(rawIn, key, SecureLink.DIR_CAM), 128 * 1024));
            DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new SecureLink.SealOut(rawOut, key, SecureLink.DIR_MON)));
            out = o;
            Protocol.write(o, Protocol.LISTEN, new byte[]{(byte) (listen ? 1 : 0)}, 0, 1);
            Protocol.write(o, Protocol.PARA, new byte[]{(byte) (para ? 1 : 0)}, 0, 1);
            s.setSoTimeout(10000); // frame/keepalive harus masuk; kalau tidak, anggap putus
            alive = true;
            startThread("nw-decode", new Runnable() { public void run() { decodeLoop(); } });
            startThread("nw-audio", new Runnable() { public void run() { audioLoop(); } });
            listener.onState(LIVE, "Terhubung, siaran langsung");

            while (!closed) {
                type = in.readUnsignedByte();
                len = in.readInt();
                if (len < 0 || len > Protocol.MAX_PAYLOAD) throw new Exception("Data rusak");
                byte[] d = new byte[len];
                in.readFully(d);
                if (type == Protocol.TOKEN) {
                    token = new String(d, "UTF-8");
                    tokenHost = host;
                } else if (type == Protocol.FRAME) {
                    synchronized (frameLock) { pending = d; frameLock.notifyAll(); }   // frame lama otomatis dibuang
                } else if (type == Protocol.AUDIO_DOWN) {
                    if (!audioQ.offer(d)) { audioQ.poll(); audioQ.offer(d); }
                } else if (type == Protocol.STATUS && len >= 6) {
                    int bt = d[0] & 0xFF;
                    float tc = ((short) (((d[4] & 0xFF) << 8) | (d[5] & 0xFF))) / 10f;
                    if (len >= 10) listener.onRec(((d[7] & 0xFF) << 16) | ((d[8] & 0xFF) << 8) | (d[9] & 0xFF));
                    listener.onStatus(bt == 255 ? -1 : bt, (d[1] & 1) != 0, d[2] & 0xFF, d[3] & 0xFF, tc, len >= 7 ? (d[6] & 0xFF) : 0);
                } else if (type == Protocol.TELEMETRY) {
                    ParaSample p = ParaSample.parse(d);
                    if (p != null) listener.onPara(p);
                }
            }
        } catch (Exception e) {
            if (!closed) listener.onState(FAILED, "Terputus: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
        } finally {
            alive = false;
            out = null;
            synchronized (frameLock) { frameLock.notifyAll(); }
            try { s.close(); } catch (Exception ignored) { }
            if (closed) listener.onState(CLOSED, "Diputuskan");
        }
    }

    private void startThread(String name, Runnable r) {
        Thread t = new Thread(r, name);
        t.start();
    }

    // ---------- gambar ----------
    private void decodeLoop() {
        while (alive && !closed) {
            byte[] d;
            synchronized (frameLock) {
                while (pending == null && alive && !closed) {
                    try { frameLock.wait(500); } catch (InterruptedException e) { return; }
                }
                d = pending;
                pending = null;
            }
            if (d != null) {
                try { handleFrame(d); } catch (Exception ignored) { }
            }
        }
    }

    private static float readFloat(byte[] d, int off) {
        int bits = ((d[off] & 0xFF) << 24) | ((d[off + 1] & 0xFF) << 16) | ((d[off + 2] & 0xFF) << 8) | (d[off + 3] & 0xFF);
        return Float.intBitsToFloat(bits);
    }

    private void handleFrame(byte[] d) {
        if (d.length < 9) return;
        int rot = ((d[0] & 0xFF) << 8) | (d[1] & 0xFF);
        int w = ((d[2] & 0xFF) << 8) | (d[3] & 0xFF);
        int h = ((d[4] & 0xFF) << 8) | (d[5] & 0xFF);
        int nb = d[6] & 0xFF;
        int off = 7;
        if (off + nb * 16 + 1 > d.length) return;
        float[] boxes = new float[nb * 4];
        for (int i = 0; i < boxes.length; i++) { boxes[i] = readFloat(d, off); off += 4; }
        int no = d[off++] & 0xFF;
        if (off + no * 16 > d.length) return;
        float[] orbs = new float[no * 4];
        for (int i = 0; i < orbs.length; i++) { orbs[i] = readFloat(d, off); off += 4; }

        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        o.inDither = true;
        o.inMutable = true;
        int idx = ringIdx;
        Bitmap reuse = ring[idx];
        if (reuse != null && reuse.getWidth() == w && reuse.getHeight() == h) o.inBitmap = reuse;
        Bitmap b;
        try {
            b = BitmapFactory.decodeByteArray(d, off, d.length - off, o);
        } catch (IllegalArgumentException e) {
            o.inBitmap = null;
            b = BitmapFactory.decodeByteArray(d, off, d.length - off, o);
        }
        if (b == null) return;
        ring[idx] = b;
        ringIdx = (idx + 1) % ring.length;
        listener.onFrame(b, rot, boxes, orbs);
    }

    // ---------- suara dari kamera ----------
    /** Volume perangkat lunak 0.0 - 2.0 (tombol volume HP tetap berlaku). */
    public void setGain(float g) { gain = Math.max(0f, Math.min(2f, g)); }

    public void setListen(final boolean on) {
        listen = on;
        ctl(new Runnable() {
            public void run() {
                DataOutputStream o = out;
                if (o == null) return;
                try { Protocol.write(o, Protocol.LISTEN, new byte[]{(byte) (on ? 1 : 0)}, 0, 1); } catch (Exception ignored) { }
            }
        });
    }

    /** Atur volume HP kamera (0..volume maks yang dilaporkan kamera). */
    public void sendVolume(final int level) {
        ctl(new Runnable() {
            public void run() {
                DataOutputStream o = out;
                if (o == null) return;
                try { Protocol.write(o, Protocol.VOLUME, new byte[]{(byte) level}, 0, 1); } catch (Exception ignored) { }
            }
        });
    }

    public void sendPara(final boolean on) {
        para = on;
        ctl(new Runnable() {
            public void run() {
                DataOutputStream o = out;
                if (o == null) return;
                try { Protocol.write(o, Protocol.PARA, new byte[]{(byte) (on ? 1 : 0)}, 0, 1); } catch (Exception ignored) { }
            }
        });
    }

    private void audioLoop() {
        try {
            while (alive && !closed) {
                byte[] d = audioQ.poll(300, TimeUnit.MILLISECONDS);
                if (d != null) playAudio(d);
            }
        } catch (InterruptedException ignored) {
        } finally {
            releaseTrack();
            audioQ.clear();
        }
    }

    private void playAudio(byte[] d) {
        float g = gain;
        if (!listen || talking || g < 0.01f) return;   // saat bicara, suara kamera dibisukan (anti dengung)
        if (track == null) {
            int min = AudioTrack.getMinBufferSize(Protocol.AUDIO_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
            AudioTrack t = new AudioTrack(AudioManager.STREAM_MUSIC, Protocol.AUDIO_RATE, AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 4096), AudioTrack.MODE_STREAM);
            if (t.getState() != AudioTrack.STATE_INITIALIZED) { t.release(); return; }
            t.play();
            track = t;
        }
        if (g != 1f) {
            for (int i = 0; i + 1 < d.length; i += 2) {
                int v = (int) (((short) ((d[i] & 0xFF) | (d[i + 1] << 8))) * g);
                if (v > 32767) v = 32767;
                if (v < -32768) v = -32768;
                d[i] = (byte) (v & 0xFF);
                d[i + 1] = (byte) ((v >> 8) & 0xFF);
            }
        }
        track.write(d, 0, d.length);
    }

    private void releaseTrack() {
        AudioTrack t = track;
        track = null;
        if (t != null) {
            try { t.stop(); } catch (Exception ignored) { }
            try { t.release(); } catch (Exception ignored) { }
        }
    }

    public void sendQuality(final int level) {
        ctl(new Runnable() {
            public void run() {
                DataOutputStream o = out;
                if (o == null) return;
                try { Protocol.write(o, Protocol.QUALITY, new byte[]{(byte) level}, 0, 1); } catch (Exception ignored) { }
            }
        });
    }

    public void sendDetect(final boolean on) {
        ctl(new Runnable() {
            public void run() {
                DataOutputStream o = out;
                if (o == null) return;
                try { Protocol.write(o, Protocol.DETECT, new byte[]{(byte) (on ? 1 : 0)}, 0, 1); } catch (Exception ignored) { }
            }
        });
    }

    // ---------- walkie-talkie ----------
    /** Mulai bicara: mikrofon HP ini -> speaker HP kamera. Wajib izin RECORD_AUDIO. */
    public synchronized boolean startTalk() {
        if (talking || out == null) return false;
        talking = true;
        talkThread = new Thread(new Runnable() { public void run() { talkLoop(); } }, "nw-talk");
        talkThread.start();
        return true;
    }

    public synchronized void stopTalk() {
        talking = false;
    }

    private void talkLoop() {
        DataOutputStream o = out;
        AudioRecord rec = null;
        try {
            int min = AudioRecord.getMinBufferSize(Protocol.AUDIO_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            rec = new AudioRecord(MediaRecorder.AudioSource.MIC, Protocol.AUDIO_RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 4096) * 2);
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) return;
            Protocol.write(o, Protocol.TALK_START, null, 0, 0);
            rec.startRecording();
            byte[] buf = new byte[1280]; // 40 ms
            while (talking && !closed) {
                int n = rec.read(buf, 0, buf.length);
                if (n > 0) Protocol.write(o, Protocol.AUDIO, buf, 0, n);
                else if (n < 0) break;
            }
        } catch (Exception ignored) {
        } finally {
            talking = false;
            if (rec != null) {
                try { rec.stop(); } catch (Exception ignored) { }
                try { rec.release(); } catch (Exception ignored) { }
            }
            try { Protocol.write(o, Protocol.TALK_STOP, null, 0, 0); } catch (Exception ignored) { }
        }
    }
}
