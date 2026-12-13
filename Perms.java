package com.nightwatch.app;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Build;
import java.util.ArrayList;
import java.util.List;

/** Izin runtime yang dibutuhkan fitur Bluetooth LE dan jaringan lokal, disesuaikan dengan versi Android. */
public final class Perms {
    private Perms() { }

    public static final int REQ_BLE = 301;

    /** Daftar izin Bluetooth yang masih perlu diminta. Android 12+ memakai izin Nearby devices, di bawahnya butuh lokasi untuk memindai BLE. */
    public static String[] missingBle(Activity a, boolean needScan, boolean needAdvertise) {
        List<String> need = new ArrayList<String>();
        if (Build.VERSION.SDK_INT >= 31) {
            if (needScan) need.add("android.permission.BLUETOOTH_SCAN");
            if (needAdvertise) need.add("android.permission.BLUETOOTH_ADVERTISE");
            need.add("android.permission.BLUETOOTH_CONNECT");
        } else if (needScan && Build.VERSION.SDK_INT >= 23) {
            need.add("android.permission.ACCESS_FINE_LOCATION");
        }
        List<String> out = new ArrayList<String>();
        for (int i = 0; i < need.size(); i++)
            if (Build.VERSION.SDK_INT >= 23 && a.checkSelfPermission(need.get(i)) != PackageManager.PERMISSION_GRANTED) out.add(need.get(i));
        return out.toArray(new String[out.size()]);
    }

    /** true bila semua izin sudah ada. Kalau belum, dialog izin Android ditampilkan dan hasilnya datang di onRequestPermissionsResult. */
    public static boolean ensureBle(Activity a, boolean needScan, boolean needAdvertise) {
        String[] m = missingBle(a, needScan, needAdvertise);
        if (m.length == 0) return true;
        if (Build.VERSION.SDK_INT >= 23) a.requestPermissions(m, REQ_BLE);
        return false;
    }

    public static boolean allGranted(int[] results) {
        if (results == null || results.length == 0) return false;
        for (int i = 0; i < results.length; i++) if (results[i] != PackageManager.PERMISSION_GRANTED) return false;
        return true;
    }
}
