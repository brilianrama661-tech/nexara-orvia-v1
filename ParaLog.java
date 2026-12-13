package com.nightwatch.app;

import android.content.Context;
import android.os.Environment;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Menulis EMF LOG ke file CSV di folder Documents milik aplikasi. */
public class ParaLog {
    public static final String HEADER = "waktu,emf_uT,emf_simpangan_uT,emf_level,suara_dB,orb,kejadian";
    private final Context ctx;
    private final String prefix;
    private BufferedWriter w;
    private File file;

    public ParaLog(Context c, String prefix) {
        this.ctx = c.getApplicationContext();
        this.prefix = prefix;
    }

    private boolean open() {
        if (w != null) return true;
        try {
            File dir = ctx.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS);
            if (dir == null) dir = ctx.getFilesDir();
            if (!dir.exists()) dir.mkdirs();
            String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
            file = new File(dir, prefix + stamp + ".csv");
            w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(file), "UTF-8"));
            w.write(HEADER);
            w.newLine();
            return true;
        } catch (Exception e) {
            w = null;
            return false;
        }
    }

    public synchronized void add(ParaSample s) {
        if (!open()) return;
        try { w.write(s.csv()); w.newLine(); } catch (IOException ignored) { }
    }

    public synchronized void flush() {
        if (w != null) try { w.flush(); } catch (IOException ignored) { }
    }

    public synchronized void close() {
        if (w != null) {
            try { w.flush(); w.close(); } catch (IOException ignored) { }
            w = null;
        }
    }

    public synchronized String path() { return file == null ? "" : file.getAbsolutePath(); }
}
