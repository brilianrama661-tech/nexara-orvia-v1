package com.nightwatch.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Pencari ORB kandidat dari plane Y (NV21): bintik terang, kecil, bulat, yang menonjol dari sekitarnya
 * dan BERGERAK melayang. Lampu/LED yang diam tidak dihitung.
 * Catatan jujur: di dunia nyata hampir semua "orb" adalah debu, serangga, atau pantulan lensa/IR.
 * Hasil: kotak ternormalisasi [l,t,r,b] (0..1) pada frame sensor, maksimal 4.
 */
public class OrbDetector {
    public static final float[] NONE = new float[0];
    private static final int CELL = 4, MAX_TRACKS = 16, MAX_CAND = 24, MAX_OUT = 4;

    private int gw, gh;
    private int[] g;
    private boolean[] mask, seen;
    private int[] stack;

    private final float[] tx = new float[MAX_TRACKS], ty = new float[MAX_TRACKS];
    private final float[] sx = new float[MAX_TRACKS], sy = new float[MAX_TRACKS];
    private final int[] age = new int[MAX_TRACKS], miss = new int[MAX_TRACKS];
    private final int[] bx0 = new int[MAX_TRACKS], by0 = new int[MAX_TRACKS];
    private final int[] bx1 = new int[MAX_TRACKS], by1 = new int[MAX_TRACKS];
    private final boolean[] hit = new boolean[MAX_TRACKS], moved = new boolean[MAX_TRACKS], reported = new boolean[MAX_TRACKS];
    private int nt = 0;
    private boolean newOrb = false;

    private static final long DIAM_MS = 2000;   // diam di tempat selama ini = pantulan
    private static final long LUPA_MS = 8000;   // titik pantulan diingat selama ini setelah hilang
    private static final float R_DIAM = 4f;     // radius "tempat yang sama" (sel)
    private int[] prev;                          // frame sebelumnya, untuk melihat benda yang bergerak
    private final float[] ax = new float[MAX_TRACKS], ay = new float[MAX_TRACKS];  // jangkar posisi
    private final long[] sejak = new long[MAX_TRACKS];
    private final List<float[]> pantulan = new ArrayList<float[]>();
    private final List<Long> pantulanSampai = new ArrayList<Long>();

    public void reset() { nt = 0; newOrb = false; g = null; prev = null; pantulan.clear(); pantulanSampai.clear(); }

    /** True sekali setiap ada orb baru yang mulai melayang sejak panggilan terakhir. */
    public boolean takeNewOrb() { boolean r = newOrb; newOrb = false; return r; }

    private void move(int from, int to) {
        tx[to] = tx[from]; ty[to] = ty[from]; sx[to] = sx[from]; sy[to] = sy[from];
        age[to] = age[from]; miss[to] = miss[from];
        bx0[to] = bx0[from]; by0[to] = by0[from]; bx1[to] = bx1[from]; by1[to] = by1[from];
        ax[to] = ax[from]; ay[to] = ay[from]; sejak[to] = sejak[from];
        hit[to] = hit[from]; moved[to] = moved[from]; reported[to] = reported[from];
    }

    /** Terang rata-rata pada bingkai berjarak d sel di luar kotak titik. */
    private float cincin(int x0, int y0, int x1, int y1, int d) {
        int s = 0, c = 0;
        for (int yy = y0 - d; yy <= y1 + d; yy++)
            for (int xx = x0 - d; xx <= x1 + d; xx++) {
                if (yy != y0 - d && yy != y1 + d && xx != x0 - d && xx != x1 + d) continue;
                if (xx < 0 || yy < 0 || xx >= gw || yy >= gh) continue;
                s += g[yy * gw + xx]; c++;
            }
        return c == 0 ? 0 : s / (float) c;
    }

    /** True bila area di sekitar titik (di luar titik itu sendiri) banyak berubah. */
    private boolean ikutBenda(int x0, int y0, int x1, int y1) {
        if (prev == null) return false;
        int ubah = 0, total = 0;
        for (int yy = Math.max(0, y0 - 9); yy <= Math.min(gh - 1, y1 + 9); yy++)
            for (int xx = Math.max(0, x0 - 9); xx <= Math.min(gw - 1, x1 + 9); xx++) {
                if (xx >= x0 - 4 && xx <= x1 + 4 && yy >= y0 - 4 && yy <= y1 + 4) continue;
                total++;
                if (Math.abs(g[yy * gw + xx] - prev[yy * gw + xx]) > 18) ubah++;
            }
        return total > 0 && ubah > total * 0.2f;
    }

    public float[] process(byte[] y, int w, int h) {
        int nw = w / CELL, nh = h / CELL;
        if (g == null || nw != gw || nh != gh) {
            gw = nw; gh = nh;
            int n0 = gw * gh;
            g = new int[n0]; mask = new boolean[n0]; seen = new boolean[n0]; stack = new int[n0];
            nt = 0; prev = null; pantulan.clear(); pantulanSampai.clear();
        }
        int n = gw * gh;
        long sum = 0;
        for (int gy = 0; gy < gh; gy++) {
            int row = (gy * CELL + 1) * w + 1;
            for (int gx = 0; gx < gw; gx++) {
                int idx = row + gx * CELL;
                int v = ((y[idx] & 0xFF) + (y[idx + 1] & 0xFF) + (y[idx + w] & 0xFF) + (y[idx + w + 1] & 0xFF)) >> 2;
                g[gy * gw + gx] = v;
                sum += v;
            }
        }
        float mean = sum / (float) n;
        int thr = (int) Math.max(170f, mean + 70f);

        List<float[]> cands = new ArrayList<float[]>();
        boolean overload = false;
        if (thr <= 250) {
            for (int i = 0; i < n; i++) mask[i] = g[i] >= thr;
            Arrays.fill(seen, false);
            for (int s = 0; s < n && !overload; s++) {
                if (!mask[s] || seen[s]) continue;
                int sp = 0, area = 0, x0 = gw, y0 = gh, x1 = 0, y1 = 0;
                long sv = 0;
                stack[sp++] = s; seen[s] = true;
                while (sp > 0) {
                    int c = stack[--sp];
                    int cx = c % gw, cy = c / gw;
                    area++; sv += g[c];
                    if (cx < x0) x0 = cx; if (cx > x1) x1 = cx;
                    if (cy < y0) y0 = cy; if (cy > y1) y1 = cy;
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dx = -1; dx <= 1; dx++) {
                            int nx = cx + dx, ny = cy + dy;
                            if (nx < 0 || ny < 0 || nx >= gw || ny >= gh) continue;
                            int ni = ny * gw + nx;
                            if (mask[ni] && !seen[ni]) { seen[ni] = true; stack[sp++] = ni; }
                        }
                    }
                }
                int bw = x1 - x0 + 1, bh = y1 - y0 + 1;
                if (area < 2 || area > 36 || bw > 8 || bh > 8) continue;   // hanya titik kecil
                float ar = bw / (float) bh;
                if (ar < 0.5f || ar > 2f) continue;
                if (area < bw * bh * 0.5f) continue;
                // Titik agak besar harus bulat (bukan garis / kotak memanjang).
                if (area > 4 && (ar < 0.65f || ar > 1.55f || area < bw * bh * 0.6f)) continue;
                int rs = 0, rc = 0;
                for (int yy = y0 - 1; yy <= y1 + 1; yy++) {
                    for (int xx = x0 - 1; xx <= x1 + 1; xx++) {
                        if (xx >= x0 && xx <= x1 && yy >= y0 && yy <= y1) continue;
                        if (xx < 0 || yy < 0 || xx >= gw || yy >= gh) continue;
                        rs += g[yy * gw + xx];
                        rc++;
                    }
                }
                if (rc == 0) continue;
                float blob = sv / (float) area, ring = rs / (float) rc;
                if (ring > blob - 50f) continue;   // harus menonjol dari sekitarnya
                float dekat = cincin(x0, y0, x1, y1, 1), luar = cincin(x0, y0, x1, y1, 4);
                // Pinggir tajam (lampu, kertas, tepi benda): tidak ada gradasi di sekeliling titik.
                if (area >= 9 && dekat - luar < (blob - luar) * 0.12f) continue;
                // Pantulan kaca / jendela: latar sangat terang dan bentuknya tidak bulat sempurna.
                if (luar > 160f && area > 4 && (ar < 0.8f || ar > 1.25f || area < bw * bh * 0.7f)) continue;
                // Sekitarnya ikut bergerak: bagian baju / bantal / orang, bukan orb.
                if (ikutBenda(x0, y0, x1, y1)) continue;
                if (cands.size() >= MAX_CAND) { overload = true; break; }
                cands.add(new float[]{(x0 + x1) / 2f, (y0 + y1) / 2f, x0, y0, x1, y1});
            }
        }
        if (prev == null) prev = new int[n];
        System.arraycopy(g, 0, prev, 0, n);
        long now = System.currentTimeMillis();
        for (int p = pantulan.size() - 1; p >= 0; p--)
            if (now > pantulanSampai.get(p)) { pantulan.remove(p); pantulanSampai.remove(p); }
        // Buang kandidat di tempat yang sudah dikenal sebagai pantulan.
        for (int k = cands.size() - 1; k >= 0; k--) {
            float[] c = cands.get(k);
            for (int p = 0; p < pantulan.size(); p++) {
                float dx = pantulan.get(p)[0] - c[0], dy = pantulan.get(p)[1] - c[1];
                if (dx * dx + dy * dy <= R_DIAM * R_DIAM) {
                    pantulanSampai.set(p, now + LUPA_MS);
                    cands.remove(k);
                    break;
                }
            }
        }
        if (overload) { nt = 0; return NONE; }   // terlalu banyak bintik = noise, bukan orb

        for (int i = 0; i < nt; i++) hit[i] = false;
        for (int k = 0; k < cands.size(); k++) {
            float[] c = cands.get(k);
            int best = -1;
            float bd = 36f;   // radius cari 6 sel
            for (int i = 0; i < nt; i++) {
                if (hit[i]) continue;
                float dx = tx[i] - c[0], dy = ty[i] - c[1];
                float dd = dx * dx + dy * dy;
                if (dd < bd) { bd = dd; best = i; }
            }
            if (best < 0) {
                if (nt >= MAX_TRACKS) continue;
                best = nt++;
                sx[best] = c[0]; sy[best] = c[1];
                ax[best] = c[0]; ay[best] = c[1]; sejak[best] = now;
                age[best] = 0; miss[best] = 0;
                moved[best] = false; reported[best] = false;
            }
            tx[best] = c[0]; ty[best] = c[1];
            bx0[best] = (int) c[2]; by0[best] = (int) c[3]; bx1[best] = (int) c[4]; by1[best] = (int) c[5];
            age[best]++; miss[best] = 0; hit[best] = true;
            float ddx = tx[best] - sx[best], ddy = ty[best] - sy[best];
            if (ddx * ddx + ddy * ddy >= 4f) moved[best] = true;
            float jx = tx[best] - ax[best], jy = ty[best] - ay[best];
            if (jx * jx + jy * jy > R_DIAM * R_DIAM) {          // pindah tempat: hitung ulang
                ax[best] = tx[best]; ay[best] = ty[best]; sejak[best] = now;
            } else if (now - sejak[best] > DIAM_MS) {            // diam nempel: pantulan
                pantulan.add(new float[]{ax[best], ay[best]});
                pantulanSampai.add(now + LUPA_MS);
                moved[best] = false;
                hit[best] = false; miss[best] = 99;              // hapus jejaknya
            }
        }
        int kept = 0;
        for (int i = 0; i < nt; i++) {
            if (!hit[i]) miss[i]++;
            if (miss[i] > 3) continue;
            if (kept != i) move(i, kept);
            kept++;
        }
        nt = kept;

        float[] out = new float[MAX_OUT * 4];
        int no = 0;
        for (int i = 0; i < nt && no < MAX_OUT; i++) {
            if (!hit[i] || age[i] < 3 || !moved[i]) continue;
            if (!reported[i]) { reported[i] = true; newOrb = true; }
            out[no * 4] = Math.max(0, bx0[i] - 1) * CELL / (float) w;
            out[no * 4 + 1] = Math.max(0, by0[i] - 1) * CELL / (float) h;
            out[no * 4 + 2] = Math.min(gw, bx1[i] + 2) * CELL / (float) w;
            out[no * 4 + 3] = Math.min(gh, by1[i] + 2) * CELL / (float) h;
            no++;
        }
        return no == 0 ? NONE : Arrays.copyOf(out, no * 4);
    }
}
