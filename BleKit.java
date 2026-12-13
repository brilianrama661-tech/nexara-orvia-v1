package com.nightwatch.app;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattServer;
import android.bluetooth.BluetoothGattServerCallback;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.AdvertiseCallback;
import android.bluetooth.le.AdvertiseData;
import android.bluetooth.le.AdvertiseSettings;
import android.bluetooth.le.BluetoothLeAdvertiser;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Bluetooth Low Energy hanya untuk menemukan perangkat dan membaca alamat sambungannya.
 * Video TIDAK pernah lewat Bluetooth: setelah ketemu, monitor menyambung lewat Wi-Fi / LAN (TCP) ke IP yang dibaca di sini.
 * Membaca info lewat BLE tidak memberi akses apa pun: tetap perlu PIN sesi dan persetujuan pemilik HP kamera.
 */
public final class BleKit {
    private BleKit() { }

    /** Layanan HP kamera NIGHTWATCH. */
    public static final UUID PHONE_SERVICE = UUID.fromString("4e570001-0000-4e57-8000-4e4947485401");
    public static final UUID PHONE_INFO = UUID.fromString("4e570002-0000-4e57-8000-4e4947485401");

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public static BluetoothAdapter adapter(Context c) {
        try {
            BluetoothManager m = (BluetoothManager) c.getSystemService(Context.BLUETOOTH_SERVICE);
            return m == null ? null : m.getAdapter();
        } catch (Exception e) {
            return null;
        }
    }

    /** null bila siap, selain itu alasan yang bisa ditampilkan ke pengguna. */
    public static String unavailable(Context c, boolean advertise) {
        if (!c.getPackageManager().hasSystemFeature("android.hardware.bluetooth_le")) return "HP ini tidak mendukung Bluetooth Low Energy.";
        BluetoothAdapter a = adapter(c);
        if (a == null) return "Bluetooth tidak tersedia di HP ini.";
        if (!a.isEnabled()) return "Bluetooth mati. Nyalakan Bluetooth dulu.";
        if (advertise && !a.isMultipleAdvertisementSupported()) return "HP ini tidak bisa menyiarkan Bluetooth LE sebagai kamera. Pakai IP manual di HP monitor.";
        return null;
    }

    // ================= HP KAMERA: siarkan keberadaan + info sambungan =================
    public static class Advertiser {
        private final Context ctx;
        private BluetoothLeAdvertiser adv;
        private BluetoothGattServer server;
        private AdvertiseCallback cb;
        private volatile boolean on;

        public Advertiser(Context c) { ctx = c.getApplicationContext(); }

        public boolean isOn() { return on; }

        /** @return null bila berhasil, atau pesan kesalahan. */
        public synchronized String start(final String deviceLabel, final int port) {
            if (on) return null;
            String why = unavailable(ctx, true);
            if (why != null) return why;
            try {
                BluetoothManager m = (BluetoothManager) ctx.getSystemService(Context.BLUETOOTH_SERVICE);
                BluetoothAdapter a = m.getAdapter();
                server = m.openGattServer(ctx, new BluetoothGattServerCallback() {
                    public void onCharacteristicReadRequest(BluetoothDevice dev, int requestId, int offset, BluetoothGattCharacteristic ch) {
                        try {
                            byte[] v = ("NW1|" + StreamServer.localIp() + "|" + port + "|" + deviceLabel).getBytes("UTF-8");
                            int off = Math.max(0, Math.min(offset, v.length));
                            byte[] part = new byte[v.length - off];
                            System.arraycopy(v, off, part, 0, part.length);
                            if (server != null) server.sendResponse(dev, requestId, BluetoothGatt.GATT_SUCCESS, offset, part);
                        } catch (Exception ignored) { }
                    }
                });
                if (server == null) return "Gagal membuka layanan Bluetooth.";
                BluetoothGattService svc = new BluetoothGattService(PHONE_SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY);
                svc.addCharacteristic(new BluetoothGattCharacteristic(PHONE_INFO,
                        BluetoothGattCharacteristic.PROPERTY_READ, BluetoothGattCharacteristic.PERMISSION_READ));
                server.addService(svc);
                adv = a.getBluetoothLeAdvertiser();
                if (adv == null) { stop(); return "Bluetooth LE advertising tidak tersedia."; }
                AdvertiseSettings st = new AdvertiseSettings.Builder()
                        .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                        .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
                        .setConnectable(true).setTimeout(0).build();
                AdvertiseData data = new AdvertiseData.Builder().setIncludeDeviceName(false)
                        .addServiceUuid(new ParcelUuid(PHONE_SERVICE)).build();
                AdvertiseData scanResp = new AdvertiseData.Builder().setIncludeDeviceName(true).build();
                cb = new AdvertiseCallback() {
                    public void onStartFailure(int errorCode) { on = false; }
                    public void onStartSuccess(AdvertiseSettings s) { on = true; }
                };
                adv.startAdvertising(st, data, scanResp, cb);
                on = true;
                return null;
            } catch (SecurityException e) {
                stop();
                return "Izin Bluetooth belum diberikan.";
            } catch (Exception e) {
                stop();
                return "Bluetooth gagal dimulai: " + e.getMessage();
            }
        }

        public synchronized void stop() {
            on = false;
            try { if (adv != null && cb != null) adv.stopAdvertising(cb); } catch (Exception ignored) { }
            try { if (server != null) { server.clearServices(); server.close(); } } catch (Exception ignored) { }
            adv = null; server = null; cb = null;
        }
    }

    // ================= HP MONITOR: cari perangkat =================
    public interface FindListener {
        void onFound(String name, String address, int rssi, BluetoothDevice device);   // thread utama
        void onFinished(String message);                                                // thread utama; message null = normal
    }

    public static class Finder {
        private final Context ctx;
        private final UUID service;
        private final long durationMs;
        private BluetoothLeScanner scanner;
        private ScanCallback cb;
        private final List<String> seen = new ArrayList<String>();
        private FindListener listener;
        private boolean running;

        public Finder(Context c, UUID service, long durationMs) { ctx = c.getApplicationContext(); this.service = service; this.durationMs = durationMs; }

        public synchronized void start(final FindListener l) {
            stop();
            listener = l;
            seen.clear();
            String why = unavailable(ctx, false);
            if (why != null) { l.onFinished(why); return; }
            try {
                scanner = adapter(ctx).getBluetoothLeScanner();
                if (scanner == null) { l.onFinished("Pemindai Bluetooth LE tidak tersedia."); return; }
                List<ScanFilter> filters = new ArrayList<ScanFilter>();
                filters.add(new ScanFilter.Builder().setServiceUuid(new ParcelUuid(service)).build());
                ScanSettings st = new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build();
                cb = new ScanCallback() {
                    public void onScanResult(int type, final ScanResult r) {
                        final BluetoothDevice d = r.getDevice();
                        if (d == null) return;
                        final String addr = d.getAddress();
                        synchronized (Finder.this) { if (seen.contains(addr)) return; seen.add(addr); }
                        String n = null;
                        try { n = r.getScanRecord() != null ? r.getScanRecord().getDeviceName() : null; } catch (Exception ignored) { }
                        if (n == null) { try { n = d.getName(); } catch (Exception ignored) { } }
                        final String name = n == null ? "Perangkat NIGHTWATCH" : n;
                        final int rssi = r.getRssi();
                        MAIN.post(new Runnable() { public void run() { if (listener != null) listener.onFound(name, addr, rssi, d); } });
                    }
                    public void onScanFailed(final int errorCode) {
                        MAIN.post(new Runnable() { public void run() { finish("Pemindaian gagal (kode " + errorCode + "). Nyalakan Lokasi bila diminta."); } });
                    }
                };
                scanner.startScan(filters, st, cb);
                running = true;
                MAIN.postDelayed(new Runnable() { public void run() { finish(null); } }, durationMs);
            } catch (SecurityException e) {
                finish("Izin Bluetooth belum diberikan.");
            } catch (Exception e) {
                finish("Pemindaian gagal: " + e.getMessage());
            }
        }

        private synchronized void finish(String msg) {
            if (!running && msg == null) return;
            stop();
            if (listener != null) listener.onFinished(msg);
        }

        public synchronized void stop() {
            running = false;
            try { if (scanner != null && cb != null) scanner.stopScan(cb); } catch (Exception ignored) { }
            scanner = null; cb = null;
        }
    }

    // ================= baca satu karakteristik teks =================
    public interface ReadListener { void onResult(String value, String error); }   // thread utama

    /** Sambung GATT, baca satu karakteristik teks, lalu putus. Dipakai untuk mengambil IP:port dari HP kamera atau info perangkat. */
    public static void readText(final Context c, final BluetoothDevice dev, final UUID service, final UUID ch, final ReadListener l) {
        final Context app = c.getApplicationContext();
        final boolean[] done = {false};
        final BluetoothGatt[] holder = new BluetoothGatt[1];
        final Runnable timeout = new Runnable() {
            public void run() {
                synchronized (done) { if (done[0]) return; done[0] = true; }
                try { if (holder[0] != null) { holder[0].disconnect(); holder[0].close(); } } catch (Exception ignored) { }
                l.onResult(null, "Waktu habis saat membaca perangkat. Dekatkan HP lalu coba lagi.");
            }
        };
        MAIN.postDelayed(timeout, 12000);
        final BluetoothGattCallback cb = new BluetoothGattCallback() {
            private void end(final String v, final String err, BluetoothGatt g) {
                synchronized (done) { if (done[0]) return; done[0] = true; }
                MAIN.removeCallbacks(timeout);
                try { g.disconnect(); g.close(); } catch (Exception ignored) { }
                MAIN.post(new Runnable() { public void run() { l.onResult(v, err); } });
            }
            public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {
                if (newState == 2 /* STATE_CONNECTED */) {
                    try { g.discoverServices(); } catch (Exception e) { end(null, "Gagal membaca layanan.", g); }
                } else if (newState == 0 /* STATE_DISCONNECTED */) {
                    end(null, "Terputus dari perangkat.", g);
                }
            }
            public void onServicesDiscovered(BluetoothGatt g, int status) {
                BluetoothGattService s = g.getService(service);
                BluetoothGattCharacteristic x = s == null ? null : s.getCharacteristic(ch);
                if (x == null || !g.readCharacteristic(x)) end(null, "Perangkat tidak memiliki layanan NIGHTWATCH yang diharapkan.", g);
            }
            public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic x, int status) {
                if (status != BluetoothGatt.GATT_SUCCESS) { end(null, "Gagal membaca data perangkat.", g); return; }
                try { end(new String(x.getValue(), "UTF-8"), null, g); } catch (Exception e) { end(null, "Data perangkat tidak valid.", g); }
            }
        };
        try {
            holder[0] = dev.connectGatt(app, false, cb);
        } catch (SecurityException e) {
            MAIN.removeCallbacks(timeout);
            l.onResult(null, "Izin Bluetooth belum diberikan.");
        }
    }
}
