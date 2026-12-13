package com.nightwatch.app;

import android.content.Context;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.*;

/** Verifikasi hash, ekspor JSON, timeline bukti gabungan, status layanan. */
public class Tools {
    private static File[] files(Context c) {
        File[] fs = NwRec.dir(c).listFiles();
        if (fs == null) return new File[0];
        Arrays.sort(fs, new Comparator<File>() {
            public int compare(File a, File b) { return Long.valueOf(b.lastModified()).compareTo(a.lastModified()); }
        });
        return fs;
    }

    private static final String NOTES = "catatan_kejadian.txt";

    public static void note(Context c, String s) {
        try {
            Writer w = new FileWriter(new File(NwRec.dir(c), NOTES), true);
            w.write(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()) + "  " + s + "\n");
            w.close();
        } catch (IOException ignored) { }
    }

    /** Bandingkan rata-rata magnet dua sesi terbaru (terbaru vs kontrol). */
    public static String compare(Context c) {
        StringBuilder s = new StringBuilder();
        int n = 0;
        for (File f : files(c)) {
            if (!f.getName().endsWith(".csv") || n == 2) continue;
            double sum = 0, max = 0;
            int k = 0;
            try {
                BufferedReader r = new BufferedReader(new FileReader(f));
                for (String line; (line = r.readLine()) != null; ) {
                    String[] p = line.split(",");
                    if (p.length < 5 || !p[1].equals("data")) continue;
                    double m = Math.sqrt(Math.pow(Double.parseDouble(p[2]), 2) + Math.pow(Double.parseDouble(p[3]), 2) + Math.pow(Double.parseDouble(p[4]), 2));
                    sum += m;
                    max = Math.max(max, m);
                    k++;
                }
                r.close();
            } catch (Exception ignored) { }
            s.append(n++ == 0 ? "Terbaru: " : "Kontrol: ").append(f.getName())
             .append(String.format(Locale.US, "\nrata-rata %.1f uT, puncak %.1f uT\n\n", k == 0 ? 0 : sum / k, max));
        }
        return n < 2 ? "Butuh minimal dua sesi." : s.toString();
    }

    public static String verify(Context c) {
        StringBuilder s = new StringBuilder();
        for (File h : files(c)) {
            if (!h.getName().endsWith(".sha256")) continue;
            File f = new File(h.getPath().substring(0, h.getPath().length() - 7));
            String res;
            try {
                BufferedReader r = new BufferedReader(new FileReader(h));
                String saved = r.readLine();
                r.close();
                res = !f.exists() ? "FILE HILANG" : LogService.sha256(f).equals(saved) ? "cocok" : "BERUBAH";
            } catch (Exception e) {
                res = "gagal dibaca";
            }
            s.append(f.getName()).append(": ").append(res).append('\n');
        }
        return s.length() == 0 ? "Belum ada file ber-hash." : s.toString();
    }

    /** Gabungan kejadian sensor, audio, penanda video, dan file bukti, urut waktu. */
    public static String timeline(Context c) {
        List<String> all = new ArrayList<String>();
        SimpleDateFormat d = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
        for (File f : files(c)) {
            String n = f.getName();
            if (n.endsWith(".sha256")) continue;
            if (!n.equals(NOTES) && !n.startsWith("timeline_")) all.add(d.format(new Date(f.lastModified())) + "  File: " + n);
            if (!n.endsWith(".csv") && !n.equals(NOTES) && !n.startsWith("timeline_")) continue;
            try {
                long start = n.startsWith("timeline_") ? Long.parseLong(n.substring(9, n.length() - 4)) : 0;
                BufferedReader r = new BufferedReader(new FileReader(f));
                for (String line; (line = r.readLine()) != null; ) {
                    if (n.equals(NOTES)) all.add(line);
                    else if (start > 0) {
                        String[] t = line.substring(0, 8).split(":");
                        long off = Integer.parseInt(t[0]) * 3600 + Integer.parseInt(t[1]) * 60 + Integer.parseInt(t[2]);
                        all.add(d.format(new Date(start + off * 1000)) + "  Video: " + line.substring(10));
                    } else if (line.contains(",kejadian,")) all.add(line.replace(",kejadian,", "  ").replace("\"", ""));
                }
                r.close();
            } catch (Exception ignored) { }
        }
        Collections.sort(all, Collections.reverseOrder());
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < Math.min(all.size(), 200); i++) s.append(all.get(i)).append('\n');
        return s.length() == 0 ? "Belum ada bukti." : s.toString();
    }

    public static String json(Context c) throws Exception {
        File csv = null;
        for (File f : files(c)) if (f.getName().endsWith(".csv")) { csv = f; break; }
        if (csv == null) throw new IOException("belum ada sesi");
        BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(csv), "UTF-8"));
        String[] head = r.readLine().split(",");
        File out = new File(csv.getPath().replace(".csv", ".json"));
        Writer w = new OutputStreamWriter(new FileOutputStream(out), "UTF-8");
        w.write("[");
        boolean first = true;
        for (String line; (line = r.readLine()) != null; ) {
            String[] p = line.split(",");
            if (p.length < 3) continue;
            JSONObject o = new JSONObject();
            if (p[1].equals("kejadian")) {
                o.put("waktu", p[0]);
                o.put("kejadian", line.substring(p[0].length() + p[1].length() + 2).replace("\"", ""));
            } else for (int i = 0; i < Math.min(p.length, head.length); i++) o.put(head[i], p[i]);
            w.write((first ? "\n" : ",\n") + o.toString());
            first = false;
        }
        w.write("\n]");
        w.close();
        r.close();
        android.media.MediaScannerConnection.scanFile(c, new String[]{out.getPath()}, null, null);
        return out.getPath();
    }

    public static String status(Context c) {
        return "Pemantauan latar belakang: " + (LogService.running ? "aktif" : "mati")
                + "\nRekam kamera: " + (NwRec.startMs != 0 ? "aktif" : "mati")
                + "\nIzin kamera: " + allowed(c, "CAMERA") + "\nIzin mikrofon: " + allowed(c, "RECORD_AUDIO")
                + "\nIzin penyimpanan: " + allowed(c, "WRITE_EXTERNAL_STORAGE")
                + "\nSisa ruang: " + (NwRec.dir(c).getUsableSpace() >> 20) + " MB";
    }

    private static String allowed(Context c, String p) {
        return c.checkSelfPermission("android.permission." + p) == 0 ? "diberikan" : "belum";
    }
}
