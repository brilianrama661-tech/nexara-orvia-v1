package com.nightwatch.app;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/**
 * Memutar suara walkie-talkie di HP kamera. Volume mengikuti volume media HP kamera,
 * yang bisa diatur dari monitor (ikon volume di layar siaran). Penguatan perangkat lunak
 * tetap dipakai supaya suara jelas, tapi volume 0 benar-benar senyap.
 */
public class AudioPlayer {
    private static final float GAIN = 2.5f;
    private final AudioManager am;
    private AudioTrack track;

    public AudioPlayer(Context c) {
        am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
    }

    public synchronized boolean isActive() { return track != null; }

    public synchronized void start() {
        if (track != null) return;
        int min = AudioTrack.getMinBufferSize(Protocol.AUDIO_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        track = new AudioTrack(AudioManager.STREAM_MUSIC, Protocol.AUDIO_RATE, AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 4096) * 2, AudioTrack.MODE_STREAM);
        track.play();
    }

    public synchronized void write(byte[] d) {
        if (track == null) return;
        for (int i = 0; i + 1 < d.length; i += 2) {
            int s = (short) ((d[i] & 0xFF) | (d[i + 1] << 8));
            s = (int) (s * GAIN);
            if (s > 32767) s = 32767;
            if (s < -32768) s = -32768;
            d[i] = (byte) (s & 0xFF);
            d[i + 1] = (byte) ((s >> 8) & 0xFF);
        }
        track.write(d, 0, d.length);
    }

    public synchronized void stop() {
        if (track != null) {
            try { track.stop(); } catch (Exception ignored) { }
            try { track.release(); } catch (Exception ignored) { }
            track = null;
        }
    }
}
