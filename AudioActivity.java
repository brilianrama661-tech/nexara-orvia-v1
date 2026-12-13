package com.nightwatch.app;

import android.app.Activity;
import android.graphics.*;
import android.media.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.*;

/** Level audio, spektrum 0-8 kHz, dan rekam WAV hanya saat tombol ditekan. */
public class AudioActivity extends Activity {
    static volatile boolean listening;
    private double avg = -100;
    private long lastSpike;
    private final float[] bars = new float[64];
    private volatile boolean on, saving;
    private Thread worker;
    private TextView info;
    private View plot;
    private Button btn;

    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setBackground(Ui.pageBg());
        p.setPadding(Ui.dp(this, 16), Ui.dp(this, 24), Ui.dp(this, 16), Ui.dp(this, 16));
        p.addView(Ui.text(this, "Spektrum audio", 24, Ui.TEXT, true));
        info = Ui.text(this, "", 14, Ui.MUTED, false);
        p.addView(info);
        final Paint pt = new Paint();
        pt.setColor(Ui.CYAN);
        plot = new View(this) {
            protected void onDraw(Canvas c) {
                float w = getWidth() / 64f;
                for (int i = 0; i < 64; i++) c.drawRect(i * w, getHeight() * (1 - bars[i]), (i + 1) * w - 2, getHeight(), pt);
            }
        };
        p.addView(plot, new LinearLayout.LayoutParams(-1, 0, 1f));
        btn = new Button(this);
        btn.setText("Rekam WAV");
        btn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            saving = !saving;
            btn.setText(saving ? "Stop dan simpan" : "Rekam WAV");
        } });
        p.addView(btn);
        setContentView(p);
        if (checkSelfPermission("android.permission.RECORD_AUDIO") != 0)
            requestPermissions(new String[]{"android.permission.RECORD_AUDIO", "android.permission.WRITE_EXTERNAL_STORAGE"}, 79);
    }

    protected void onResume() {
        super.onResume();
        if (checkSelfPermission("android.permission.RECORD_AUDIO") != 0) {
            info.setText("Izin mikrofon belum diberikan.");
            return;
        }
        on = true;
        worker = new Thread(new Runnable() { public void run() { listen(); } });
        worker.start();
    }

    protected void onPause() {
        super.onPause();
        on = false;
        saving = false;
        btn.setText("Rekam WAV");
        try { if (worker != null) worker.join(1000); } catch (InterruptedException ignored) { }
    }

    private void listen() {
        AudioRecord r = null;
        RandomAccessFile wav = null;
        try {
            int min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            r = new AudioRecord(MediaRecorder.AudioSource.MIC, 16000, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 8192));
            r.startRecording();
            listening = true;
            short[] s = new short[1024];
            while (on) {
                int n = r.read(s, 0, 1024);
                if (n <= 0) break;
                if (saving) {
                    if (wav == null) {
                        wav = new RandomAccessFile(new File(NwRec.dir(this), "audio_" + System.currentTimeMillis() + ".wav"), "rw");
                        wav.write(new byte[44]);
                    }
                    ByteBuffer bb = ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN);
                    bb.asShortBuffer().put(s, 0, n);
                    wav.write(bb.array());
                } else if (wav != null) {
                    close(wav);
                    wav = null;
                }
                double[] re = new double[1024], im = new double[1024];
                double sum = 0;
                for (int i = 0; i < n; i++) {
                    re[i] = s[i] / 32768.0 * (0.5 - 0.5 * Math.cos(2 * Math.PI * i / 1023));
                    sum += (s[i] / 32768.0) * (s[i] / 32768.0);
                }
                fft(re, im);
                int peak = 1;
                for (int i = 1; i < 512; i++) if (Math.hypot(re[i], im[i]) > Math.hypot(re[peak], im[peak])) peak = i;
                for (int k = 0; k < 64; k++) {
                    double m = 0;
                    for (int i = k * 8; i < k * 8 + 8; i++) m = Math.max(m, Math.hypot(re[i], im[i]));
                    bars[k] = (float) Math.max(0, Math.min(1, (20 * Math.log10(m + 1e-9) + 30) / 70));
                }
                double db = 20 * Math.log10(Math.sqrt(sum / n) + 1e-9);
                if (avg > -100 && db > avg + 20 && System.currentTimeMillis() - lastSpike > 3000) {
                    lastSpike = System.currentTimeMillis();
                    Tools.note(this, "Lonjakan audio " + Math.round(db) + " dBFS");
                }
                avg = avg <= -100 ? db : avg * 0.95 + db * 0.05;
                final String t = "Level " + Math.round(20 * Math.log10(Math.sqrt(sum / n) + 1e-9)) + " dBFS, puncak " + (peak * 16000 / 1024) + " Hz";
                runOnUiThread(new Runnable() { public void run() { info.setText(t); plot.invalidate(); } });
            }
        } catch (Exception e) {
            final String m = "Mikrofon gagal: " + e.getMessage();
            runOnUiThread(new Runnable() { public void run() { info.setText(m); } });
        } finally {
            if (wav != null) try { close(wav); } catch (IOException ignored) { }
            listening = false;
            if (r != null) r.release();
        }
    }

    private void close(RandomAccessFile f) throws IOException {
        int len = (int) f.length() - 44;
        ByteBuffer h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        h.put("RIFF".getBytes()).putInt(36 + len).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1)
         .putShort((short) 1).putInt(16000).putInt(32000).putShort((short) 2).putShort((short) 16)
         .put("data".getBytes()).putInt(len);
        f.seek(0);
        f.write(h.array());
        f.close();
    }

    private static void fft(double[] re, double[] im) {
        int n = re.length;
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) { double t = re[i]; re[i] = re[j]; re[j] = t; }
        }
        for (int len = 2; len <= n; len <<= 1)
            for (int i = 0; i < n; i += len)
                for (int k = 0; k < len / 2; k++) {
                    double a = -2 * Math.PI * k / len, c = Math.cos(a), s = Math.sin(a);
                    int u = i + k, v = u + len / 2;
                    double x = re[v] * c - im[v] * s, y = re[v] * s + im[v] * c;
                    re[v] = re[u] - x; im[v] = im[u] - y;
                    re[u] += x; im[u] += y;
                }
    }
}
