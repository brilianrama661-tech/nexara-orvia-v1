package com.nightwatch.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Build;
import android.os.Environment;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Pencatat error: kalau aplikasi tiba-tiba menutup sendiri, penyebabnya disimpan ke file,
 * lalu ditampilkan saat aplikasi dibuka lagi supaya bisa disalin dan dikirim untuk diperbaiki.
 */
public class NwApp extends Application {
    private static File crashFile(Context c) {
        File dir = c.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS);
        if (dir == null) dir = c.getFilesDir();
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, "NIGHTWATCH_ERROR.txt");
    }

    /** Teks error lengkap (versi, HP, penyebab) yang siap disalin. */
    public static String describe(Throwable e, String thread) {
        StringWriter sw = new StringWriter();
        e.printStackTrace(new PrintWriter(sw));
        return "NIGHTWATCH 1.7.1  " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date())
                + "\n" + Build.MANUFACTURER + " " + Build.MODEL + ", Android " + Build.VERSION.RELEASE
                + "\nThread: " + thread + "\n\n" + sw.toString();
    }

    /** Simpan teks error supaya muncul di layar Beranda saat aplikasi dibuka lagi. */
    public static void saveError(Context c, String text) {
        try {
            OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(crashFile(c)), "UTF-8");
            w.write(text);
            w.close();
        } catch (Throwable ignored) { }
    }

    public void onCreate() {
        super.onCreate();
        final Context app = getApplicationContext();
        final Thread.UncaughtExceptionHandler old = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            public void uncaughtException(Thread t, Throwable e) {
                try {
                    StringWriter sw = new StringWriter();
                    e.printStackTrace(new PrintWriter(sw));
                    String head = "NIGHTWATCH 1.7.1  " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date())
                            + "\n" + Build.MANUFACTURER + " " + Build.MODEL + ", Android " + Build.VERSION.RELEASE
                            + "\nThread: " + t.getName() + "\n\n";
                    OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(crashFile(app)), "UTF-8");
                    w.write(head + sw.toString());
                    w.close();
                } catch (Throwable ignored) { }
                if (old != null) old.uncaughtException(t, e);
                else { android.os.Process.killProcess(android.os.Process.myPid()); System.exit(10); }
            }
        });
    }

    /** Dipanggil saat layar Beranda dibuka: kalau ada catatan error dari sesi sebelumnya, tampilkan. */
    public static void showCrashIfAny(final Activity a) {
        try {
            final File f = crashFile(a);
            if (!f.exists()) return;
            StringBuilder sb = new StringBuilder();
            BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null && sb.length() < 6000) sb.append(line).append('\n');
            r.close();
            final String text = sb.toString();
            new AlertDialog.Builder(a)
                .setTitle("Aplikasi tadi berhenti sendiri")
                .setMessage("Ini penyebabnya. Tekan Salin atau Bagikan lalu kirim ke Claude supaya langsung diperbaiki.\n\n" + text)
                .setPositiveButton("Bagikan", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        f.delete();
                        Intent i = new Intent(Intent.ACTION_SEND);
                        i.setType("text/plain");
                        i.putExtra(Intent.EXTRA_SUBJECT, "Error NIGHTWATCH");
                        i.putExtra(Intent.EXTRA_TEXT, text);
                        a.startActivity(Intent.createChooser(i, "Bagikan error"));
                    }
                })
                .setNeutralButton("Salin", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        f.delete();
                        ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
                        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("error", text));
                    }
                })
                .setNegativeButton("Tutup", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { f.delete(); }
                })
                .show();
        } catch (Throwable ignored) { }
    }
}
