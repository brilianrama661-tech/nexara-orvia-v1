package com.nightwatch.app;

import android.graphics.Bitmap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Deteksi orang / objek bergerak yang melintas di depan kamera (NV21 plane Y atau Bitmap).
 * Murni Java, ringan (grid 8x8 piksel). Hasil: kotak ternormalisasi [l,t,r,b] (0..1), maksimal 4 objek.
 *
 * Ini deteksi GERAKAN, bukan pengenal manusia: orang lewat, hewan besar, atau bayangan besar bisa
 * sama-sama terdeteksi. Debu, serangga kecil, dan bintik cahaya sengaja diabaikan (area minimal).
 * Kotak muncul setelah gerakan terlihat di 2 frame berturut-turut (sekitar 0,1 detik), jadi orang
 * yang lewat cepat tetap tertangkap.
 */
public class MotionDetector {
    public static final float[] NONE = new float[0];
    private static final int CELL = 8;
    private static final int MAX_BOXES = 4;
    private static final int CONFIRM_HITS = 2;   // frame berturut-turut sebelum kotak tampil
    private static final int HOLD_MISS = 4;      // frame kotak tetap tampil setelah gerakan hilang sebentar
    private static final int DROP_MISS = 8;      // frame sebelum jejak dibuang
    private static final int WARMUP = 5;         // frame awal hanya untuk belajar latar

    // sensitivitas 0 = hemat, 1 = seimbang, 2 = peka
    private static final int[] THRESH = {30, 22, 16};
    private static final float[] MIN_FRAC = {0.007f, 0.003f, 0.0015f};   // luas minimal, pecahan dari seluruh grid
    private volatile int sens = 1;

    private float[] bg, cur, prev;
    private boolean[] mask, seen;
    private int[] stack;
    private int gw, gh, warm;
    private final List<Track> tracks = new ArrayList<Track>();

    private static class Track {
        float l, t, r, b;
        int hits, miss;
        boolean shown;
    }

    public void setSensitivity(int s) { sens = Math.max(0, Math.min(2, s)); }

    public void reset() { bg = null; warm = 0; tracks.clear(); }

    /** Untuk sumber video yang bukan NV21 (misalnya CCTV): kecilkan ke lebar 480 lalu proses lumanya. */
    public float[] processBitmap(Bitmap bmp) {
        if (bmp == null || bmp.getWidth() < 16 || bmp.getHeight() < 16) return NONE;
        int w = Math.min(480, bmp.getWidth());
        int h = Math.max(64, Math.round(w * (float) bmp.getHeight() / bmp.getWidth()));
        Bitmap s = (w == bmp.getWidth() && h == bmp.getHeight()) ? bmp : Bitmap.createScaledBitmap(bmp, w, h, false);
        int[] px = new int[w * h];
        s.getPixels(px, 0, w, 0, 0, w, h);
        if (s != bmp) s.recycle();
        byte[] y = new byte[w * h];
        for (int i = 0; i < px.length; i++) {
            int c = px[i];
            y[i] = (byte) ((((c >> 16) & 255) * 77 + ((c >> 8) & 255) * 150 + (c & 255) * 29) >> 8);
        }
        return process(y, w, h);
    }

    public float[] process(byte[] y, int w, int h) {
        int nw = w / CELL, nh = h / CELL;
        if (nw < 6 || nh < 6 || y == null || y.length < w * h) return NONE;
        if (bg == null || nw != gw || nh != gh) {
            gw = nw; gh = nh;
            int n = gw * gh;
            bg = new float[n]; cur = new float[n]; prev = new float[n];
            mask = new boolean[n]; seen = new boolean[n]; stack = new int[n];
            tracks.clear();
            sample(y, w);
            System.arraycopy(cur, 0, bg, 0, n);
            System.arraycopy(cur, 0, prev, 0, n);
            warm = 0;
            return NONE;
        }
        sample(y, w);
        int n = gw * gh;
        int s = sens;
        float thr = THRESH[s];

        if (warm < WARMUP) {   // belajar latar dulu supaya tidak ada kotak palsu saat mulai
            warm++;
            for (int i = 0; i < n; i++) bg[i] += (cur[i] - bg[i]) * 0.4f;
            System.arraycopy(cur, 0, prev, 0, n);
            return NONE;
        }

        // Kompensasi cahaya: rata-rata selisih dari sel yang hampir tidak berubah (orang tidak ikut terhitung).
        float light = 0; int lc = 0;
        for (int i = 0; i < n; i++) {
            float d = cur[i] - bg[i];
            if (Math.abs(d) < thr * 1.5f) { light += d; lc++; }
        }
        if (lc > 0) light /= lc;

        int changed = 0;
        for (int i = 0; i < n; i++) {
            boolean m = Math.abs(cur[i] - bg[i] - light) > thr;
            mask[i] = m;
            if (m) changed++;
        }

        // Seluruh gambar berubah (lampu menyala, HP diguncang): ulang dari awal, jangan dianggap orang.
        if (changed > n * 0.60f || (changed > n * 0.25f && shaken())) {
            System.arraycopy(cur, 0, bg, 0, n);
            System.arraycopy(cur, 0, prev, 0, n);
            tracks.clear();
            return NONE;
        }
        // Latar belajar pelan di area bergerak, cepat di area diam.
        for (int i = 0; i < n; i++) bg[i] += (cur[i] - bg[i]) * (mask[i] ? 0.004f : 0.06f);
        System.arraycopy(cur, 0, prev, 0, n);

        // Kelompokkan sel yang berubah (celah 1 sel dianggap satu tubuh).
        int minCells = Math.max(4, Math.round(n * MIN_FRAC[s]));
        List<int[]> found = new ArrayList<int[]>();
        Arrays.fill(seen, false);
        for (int st = 0; st < n; st++) {
            if (!mask[st] || seen[st]) continue;
            int sp = 0, area = 0;
            int x0 = gw, y0 = gh, x1 = 0, y1 = 0;
            stack[sp++] = st; seen[st] = true;
            while (sp > 0) {
                int c = stack[--sp];
                int cx = c % gw, cy = c / gw;
                area++;
                if (cx < x0) x0 = cx;
                if (cx > x1) x1 = cx;
                if (cy < y0) y0 = cy;
                if (cy > y1) y1 = cy;
                for (int dy = -2; dy <= 2; dy++) {
                    for (int dx = -2; dx <= 2; dx++) {
                        int nx = cx + dx, ny = cy + dy;
                        if (nx < 0 || ny < 0 || nx >= gw || ny >= gh) continue;
                        int ni = ny * gw + nx;
                        if (mask[ni] && !seen[ni]) { seen[ni] = true; stack[sp++] = ni; }
                    }
                }
            }
            int bw = x1 - x0 + 1, bh = y1 - y0 + 1;
            if (area >= minCells && bw >= 3 && bh >= 3 && area >= bw * bh * 0.18f)
                found.add(new int[]{area, x0, y0, x1, y1});
        }
        Collections.sort(found, new Comparator<int[]>() {
            public int compare(int[] a, int[] b) { return b[0] - a[0]; }
        });
        int count = Math.min(MAX_BOXES, found.size());
        float[][] box = new float[count][4];
        for (int i = 0; i < count; i++) {
            int[] f = found.get(i);
            box[i][0] = Math.max(0, f[1] - 1) * CELL / (float) w;
            box[i][1] = Math.max(0, f[2] - 1) * CELL / (float) h;
            box[i][2] = Math.min(gw, f[3] + 2) * CELL / (float) w;
            box[i][3] = Math.min(gh, f[4] + 2) * CELL / (float) h;
        }
        return track(box);
    }

    /** Cocokkan kotak baru dengan jejak sebelumnya. Hanya jejak yang sudah terlihat >= 2 frame yang ditampilkan. */
    private float[] track(float[][] box) {
        boolean[] used = new boolean[tracks.size()];
        for (int i = 0; i < box.length; i++) {
            float[] b = box[i];
            float cx = (b[0] + b[2]) / 2, cy = (b[1] + b[3]) / 2, bw = b[2] - b[0], bh = b[3] - b[1];
            int hit = -1; float bd = 9f;
            for (int j = 0; j < tracks.size(); j++) {
                if (used[j]) continue;
                Track t = tracks.get(j);
                float dx = Math.abs((t.l + t.r) / 2 - cx), dy = Math.abs((t.t + t.b) / 2 - cy);
                float aw = (bw + (t.r - t.l)) / 2, ah = (bh + (t.b - t.t)) / 2;
                if (dx < 0.10f + 0.7f * aw && dy < 0.10f + 0.7f * ah && dx + dy < bd) { bd = dx + dy; hit = j; }
            }
            if (hit < 0) {
                Track t = new Track();
                t.l = b[0]; t.t = b[1]; t.r = b[2]; t.b = b[3];
                t.hits = 1;
                tracks.add(t);
            } else {
                used[hit] = true;
                Track t = tracks.get(hit);
                t.l = t.l * 0.35f + b[0] * 0.65f; t.t = t.t * 0.35f + b[1] * 0.65f;
                t.r = t.r * 0.35f + b[2] * 0.65f; t.b = t.b * 0.35f + b[3] * 0.65f;
                t.hits++; t.miss = 0;
                if (t.hits >= CONFIRM_HITS) t.shown = true;
            }
        }
        for (int j = used.length - 1; j >= 0; j--) {
            if (used[j]) continue;
            Track t = tracks.get(j);
            t.miss++;
            if (t.miss > DROP_MISS || (!t.shown && t.miss >= 2)) tracks.remove(j);
        }
        float[] out = new float[MAX_BOXES * 4];
        int k = 0;
        for (int j = 0; j < tracks.size() && k < out.length; j++) {
            Track t = tracks.get(j);
            if (!t.shown || t.miss > HOLD_MISS) continue;
            out[k++] = t.l; out[k++] = t.t; out[k++] = t.r; out[k++] = t.b;
        }
        return k == 0 ? NONE : Arrays.copyOf(out, k);
    }

    /** true bila menggeser frame lama 1-2 sel membuatnya jauh lebih cocok (kamera bergerak). */
    private boolean shaken() {
        float diam = selisih(0, 0), best = diam;
        for (int dy = -2; dy <= 2; dy++)
            for (int dx = -2; dx <= 2; dx++)
                if (dx != 0 || dy != 0) best = Math.min(best, selisih(dx, dy));
        return diam > 6f && best < diam * 0.65f;
    }

    private float selisih(int dx, int dy) {
        float s = 0; int c = 0;
        for (int y = 2; y < gh - 2; y++)
            for (int x = 2; x < gw - 2; x++) {
                s += Math.abs(cur[y * gw + x] - prev[(y + dy) * gw + x + dx]);
                c++;
            }
        return c == 0 ? 0 : s / c;
    }

    private void sample(byte[] y, int w) {
        for (int gy = 0; gy < gh; gy++) {
            for (int gx = 0; gx < gw; gx++) {
                int px = gx * CELL + CELL / 2, py = gy * CELL + CELL / 2;
                int idx = py * w + px;
                int v = ((y[idx] & 0xFF) + (y[idx - 1] & 0xFF) + (y[idx - w] & 0xFF) + (y[idx - w - 1] & 0xFF)) >> 2;
                cur[gy * gw + gx] = v;
            }
        }
    }
}
