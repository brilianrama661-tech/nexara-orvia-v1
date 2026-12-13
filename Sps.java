package com.nightwatch.app;

/** Membaca lebar dan tinggi gambar dari SPS H.264 (tanpa library). */
final class Sps {
    private Sps() { }

    private static class Bits {
        final byte[] d; int pos;
        Bits(byte[] d) { this.d = d; }
        int bit() { int v = pos >> 3 < d.length ? (d[pos >> 3] >> (7 - (pos & 7))) & 1 : 0; pos++; return v; }
        int bits(int n) { int v = 0; for (int i = 0; i < n; i++) v = (v << 1) | bit(); return v; }
        int ue() { int z = 0; while (bit() == 0 && z < 32) z++; return z == 0 ? 0 : ((1 << z) - 1) + bits(z); }
        int se() { int k = ue(); return (k & 1) != 0 ? (k + 1) / 2 : -(k / 2); }
    }

    /** @param nal SPS lengkap termasuk byte header NAL. @return {lebar, tinggi} atau null bila tidak terbaca. */
    static int[] size(byte[] nal) {
        try {
            // buang emulation prevention (00 00 03)
            byte[] r = new byte[nal.length];
            int n = 0;
            for (int i = 1; i < nal.length; i++) {
                if (i >= 3 && nal[i] == 3 && nal[i - 1] == 0 && nal[i - 2] == 0) continue;
                r[n++] = nal[i];
            }
            Bits b = new Bits(java.util.Arrays.copyOf(r, n));
            int profile = b.bits(8);
            b.bits(16);
            b.ue();
            int chroma = 1;
            if (profile == 100 || profile == 110 || profile == 122 || profile == 244 || profile == 44 || profile == 83 || profile == 86
                    || profile == 118 || profile == 128 || profile == 138 || profile == 139 || profile == 134 || profile == 135) {
                chroma = b.ue();
                if (chroma == 3) b.bit();
                b.ue(); b.ue(); b.bit();
                if (b.bit() == 1) {
                    int lists = chroma != 3 ? 8 : 12;
                    for (int i = 0; i < lists; i++) {
                        if (b.bit() == 1) {
                            int size = i < 6 ? 16 : 64, last = 8, next = 8;
                            for (int j = 0; j < size; j++) {
                                if (next != 0) next = (last + b.se() + 256) % 256;
                                last = next == 0 ? last : next;
                            }
                        }
                    }
                }
            }
            b.ue();
            int poc = b.ue();
            if (poc == 0) b.ue();
            else if (poc == 1) { b.bit(); b.se(); b.se(); int c = b.ue(); for (int i = 0; i < c; i++) b.se(); }
            b.ue(); b.bit();
            int wMbs = b.ue() + 1, hMap = b.ue() + 1;
            int frameOnly = b.bit();
            if (frameOnly == 0) b.bit();
            b.bit();
            int w = wMbs * 16, h = (2 - frameOnly) * hMap * 16;
            if (b.bit() == 1) {
                int l = b.ue(), rr = b.ue(), t = b.ue(), bt = b.ue();
                int cx = chroma == 0 ? 1 : (chroma == 3 ? 1 : 2);
                int cy = (chroma == 0 ? 1 : (chroma == 1 ? 2 : 1)) * (2 - frameOnly);
                w -= cx * (l + rr);
                h -= cy * (t + bt);
            }
            return w > 0 && h > 0 && w < 8192 && h < 8192 ? new int[]{w, h} : null;
        } catch (Exception e) {
            return null;
        }
    }
}
