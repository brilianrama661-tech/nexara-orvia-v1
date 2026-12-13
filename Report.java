package com.nightwatch.app;

import android.content.Context;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import java.io.*;
import java.util.*;

/** Laporan PDF dari sesi CSV terbaru. */
public class Report {
    public static String make(Context c) throws Exception {
        File csv = null;
        File[] fs = NwRec.dir(c).listFiles();
        if (fs != null) for (File f : fs)
            if (f.getName().endsWith(".csv") && (csv == null || f.lastModified() > csv.lastModified())) csv = f;
        if (csv == null) throw new IOException("belum ada sesi");
        List<String> events = new ArrayList<String>();
        String first = "-", last = "-";
        int samples = 0;
        List<Float> mags = new ArrayList<Float>();
        double min = Double.MAX_VALUE, max = 0;
        BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(csv), "UTF-8"));
        r.readLine();
        for (String line; (line = r.readLine()) != null; ) {
            String[] p = line.split(",");
            if (p.length < 3) continue;
            if (first.equals("-")) first = p[0];
            last = p[0];
            if (p[1].equals("kejadian")) events.add(p[0] + "  " + line.substring(p[0].length() + p[1].length() + 2).replace("\"", ""));
            else if (p.length >= 5) try {
                double x = Double.parseDouble(p[2]), y = Double.parseDouble(p[3]), z = Double.parseDouble(p[4]);
                double m = Math.sqrt(x * x + y * y + z * z);
                min = Math.min(min, m); max = Math.max(max, m); samples++;
                mags.add((float) m);
            } catch (NumberFormatException ignored) { }
        }
        r.close();
        List<String> out = new ArrayList<String>(Arrays.asList("Laporan Investigasi NIGHTWATCH",
                "File: " + csv.getName(), "Perangkat: " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL,
                "Zona waktu: " + TimeZone.getDefault().getID(), "Mulai: " + first, "Selesai: " + last, "Jumlah sampel: " + samples,
                samples == 0 ? "Magnet: tidak ada data" : String.format(Locale.US, "Magnet: %.1f - %.1f uT", min, max),
                "SHA-256 CSV:", LogService.sha256(csv),
                "Anomali berarti perubahan yang perlu diperiksa, bukan bukti paranormal.", "", "Timeline kejadian:"));
        out.addAll(events);
        out.add("");
        out.add("Konfigurasi: sampel 1 per detik, ambang magnet minimal 10 uT");
        out.add("Daftar file bukti:");
        File[] all = NwRec.dir(c).listFiles();
        if (all != null) for (File f : all) if (!f.getName().endsWith(".sha256")) out.add(f.getName() + "  (" + f.length() / 1024 + " KB)");
        PdfDocument doc = new PdfDocument();
        Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
        pt.setTextSize(10);
        for (int i = 0, page = 1; i < out.size(); page++) {
            PdfDocument.Page pg = doc.startPage(new PdfDocument.PageInfo.Builder(595, 842, page).create());
            for (int y = 50; y < 800 && i < out.size(); ) {
                String s = out.get(i++);
                do {
                    int n = pt.breakText(s, true, 515, null);
                    pg.getCanvas().drawText(s, 0, n, 40, y, pt);
                    s = s.substring(n);
                    y += 16;
                } while (s.length() > 0);
            }
            doc.finishPage(pg);
        }
        if (mags.size() > 1) {
            PdfDocument.Page g = doc.startPage(new PdfDocument.PageInfo.Builder(595, 842, 999).create());
            g.getCanvas().drawText(String.format(Locale.US, "Grafik medan magnet (0 - %.0f uT)", max), 40, 40, pt);
            for (int i = 1; i < mags.size(); i++)
                g.getCanvas().drawLine(40 + 515f * (i - 1) / (mags.size() - 1), 350 - (float) (mags.get(i - 1) / max) * 280,
                        40 + 515f * i / (mags.size() - 1), 350 - (float) (mags.get(i) / max) * 280, pt);
            doc.finishPage(g);
        }
        File pdf = new File(csv.getPath().replace(".csv", ".pdf"));
        OutputStream os = new FileOutputStream(pdf);
        doc.writeTo(os);
        os.close();
        doc.close();
        android.media.MediaScannerConnection.scanFile(c, new String[]{pdf.getPath()}, null, null);
        return pdf.getPath();
    }
}
