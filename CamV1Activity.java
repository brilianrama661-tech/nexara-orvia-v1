package com.nightwatch.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothDevice;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;

/** NIGHTWATCH CAM V-1: fondasi software. Perangkat fisik belum ada, jadi seluruh alur ditandai BELUM DIUJI. */
public class CamV1Activity extends Activity {
    private BleKit.Finder finder;
    private TextView result;
    private LinearLayout connectBtn;
    private CamV1.Info found;

    private int dp(float n) { return Ui.dp(this, n); }

    private TextView feature(String title, String state, int color) {
        TextView t = Ui.text(this, title + "\n" + state, 13, Ui.TEXT, false);
        t.setLineSpacing(0, 1.1f);
        t.setPadding(0, dp(8), 0, dp(8));
        return t;
    }

    public void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.style(this);
        FrameLayout root = new FrameLayout(this);
        root.setBackground(Ui.pageBg());
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(18), dp(20), dp(112));

        page.addView(Ui.text(this, "NIGHTWATCH CAM V-1", 24, Ui.TEXT, true));
        TextView hs = Ui.text(this, "Kamera eksternal khusus NIGHTWATCH", 12.5f, Ui.MUTED, false);
        hs.setPadding(0, dp(3), 0, 0);
        page.addView(hs);

        page.addView(Ui.space(this, 18));
        LinearLayout warn = Ui.card(this, 14);
        warn.addView(Ui.label(this, "BELUM DIUJI", Ui.AMBER));
        TextView wt = Ui.text(this, "Perangkat NIGHTWATCH CAM V-1 belum tersedia. Bagian aplikasi di bawah sudah ditulis sebagai fondasi, "
                + "tetapi belum pernah dicoba dengan perangkat sungguhan.", 12, Ui.MUTED, false);
        wt.setPadding(0, dp(6), 0, 0);
        wt.setLineSpacing(0, 1.15f);
        warn.addView(wt);
        page.addView(warn);

        page.addView(Ui.space(this, 18));
        page.addView(Ui.label(this, "CARI PERANGKAT", Ui.MUTED));
        page.addView(Ui.space(this, 10));
        LinearLayout sc = Ui.card(this, 16);
        LinearLayout scan = Ui.button(this, "Cari lewat Bluetooth", Ui.IconView.WIFI, Ui.CYAN, Ui.BLUE, 0xFF04101F);
        scan.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { search(); } });
        sc.addView(scan, new LinearLayout.LayoutParams(-1, dp(50)));
        result = Ui.text(this, "Belum ada perangkat dipilih.", 12.5f, Ui.MUTED, false);
        result.setPadding(dp(4), dp(12), 0, 0);
        sc.addView(result);
        connectBtn = Ui.button(this, "Buka Monitor dengan IP ini", Ui.IconView.BOLT, 0xFF132038, 0xFF132038, Ui.TEXT);
        connectBtn.setVisibility(View.GONE);
        connectBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { openMonitor(); } });
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, dp(48));
        cp.topMargin = dp(12);
        sc.addView(connectBtn, cp);
        page.addView(sc);

        page.addView(Ui.space(this, 18));
        page.addView(Ui.label(this, "RENCANA FITUR", Ui.MUTED));
        page.addView(Ui.space(this, 10));
        LinearLayout fc = Ui.card(this, 16);
        fc.addView(feature("Bluetooth LE: temukan dan pairing", "Kode ada. BELUM DIUJI.", Ui.AMBER));
        fc.addView(feature("Wi-Fi: video dan suara", "Memakai protokol NIGHTWATCH yang sama dengan HP kamera. BELUM DIUJI.", Ui.AMBER));
        fc.addView(feature("PIN sesi, autentikasi, enkripsi", "Memakai PIN sesi berumur 5 menit + AES-GCM. Firmware harus ikut protokol ini. BELUM DIUJI.", Ui.AMBER));
        fc.addView(feature("Audio dan status baterai", "Hanya tampil bila perangkat mengirim datanya. BELUM DIUJI.", Ui.AMBER));
        fc.addView(feature("Putus dan sambung ulang", "Memakai token sesi 2 menit. BELUM DIUJI.", Ui.AMBER));
        page.addView(fc);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(page);
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        root.addView(Ui.navBar(this, 2), Ui.navParams(this));
        setContentView(root);
    }

    private void search() {
        if (!Perms.ensureBle(this, true, false)) return;
        doSearch();
    }

    private void doSearch() {
        final List<String> labels = new ArrayList<String>();
        final List<BluetoothDevice> devs = new ArrayList<BluetoothDevice>();
        final ArrayAdapter<String> ad = new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, labels);
        ListView lv = new ListView(this);
        lv.setAdapter(ad);
        final AlertDialog dlg = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Mencari NIGHTWATCH CAM V-1…").setView(lv)
                .setNegativeButton("Tutup", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { if (finder != null) finder.stop(); }
                }).create();
        dlg.show();
        if (finder != null) finder.stop();
        finder = new BleKit.Finder(this, CamV1.SERVICE, 15000);
        finder.start(new BleKit.FindListener() {
            public void onFound(String name, String address, int rssi, BluetoothDevice device) {
                labels.add(name + "  (" + rssi + " dBm)");
                devs.add(device);
                ad.notifyDataSetChanged();
            }
            public void onFinished(String message) {
                if (message != null) { Toast.makeText(CamV1Activity.this, message, Toast.LENGTH_LONG).show(); dlg.dismiss(); }
                else if (devs.isEmpty()) dlg.setTitle("Tidak ada NIGHTWATCH CAM V-1 ditemukan");
            }
        });
        lv.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            public void onItemClick(android.widget.AdapterView<?> p, View v, int pos, long id) {
                if (finder != null) finder.stop();
                dlg.dismiss();
                BleKit.readText(CamV1Activity.this, devs.get(pos), CamV1.SERVICE, CamV1.INFO, new BleKit.ReadListener() {
                    public void onResult(String value, String error) {
                        if (error != null) { Toast.makeText(CamV1Activity.this, error, Toast.LENGTH_LONG).show(); return; }
                        CamV1.Info i = CamV1.parse(value);
                        if (i == null) { Toast.makeText(CamV1Activity.this, "Data perangkat tidak dikenali.", Toast.LENGTH_LONG).show(); return; }
                        found = i;
                        result.setText(i.name + "\nIP " + i.ip + ":" + i.port + "\nBaterai: " + (i.battery >= 0 ? i.battery + "%" : "tidak dilaporkan")
                                + (i.firmware.length() > 0 ? "\nFirmware " + i.firmware : ""));
                        result.setTextColor(Ui.TEXT);
                        connectBtn.setVisibility(View.VISIBLE);
                    }
                });
            }
        });
    }

    private void openMonitor() {
        if (found == null) return;
        getSharedPreferences("nw", MODE_PRIVATE).edit().putString("ip", found.ip).apply();
        Toast.makeText(this, "Masukkan PIN sesi dari perangkat lalu tekan Hubungkan.", Toast.LENGTH_LONG).show();
        startActivity(new Intent(this, MonitorActivity.class));
    }

    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == Perms.REQ_BLE) {
            if (Perms.allGranted(res)) doSearch();
            else Toast.makeText(this, "Izin Bluetooth diperlukan untuk mencari perangkat.", Toast.LENGTH_LONG).show();
        }
    }

    protected void onDestroy() {
        if (finder != null) finder.stop();
        super.onDestroy();
    }
}
