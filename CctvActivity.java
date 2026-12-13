package com.nightwatch.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;

/** External CCTV: pencarian ONVIF, tambah manual (IP / RTSP), dan daftar kamera tersimpan. */
public class CctvActivity extends Activity {
    private LinearLayout listBox;
    private TextView status;
    private boolean scanning;

    private int dp(float n) { return Ui.dp(this, n); }

    public void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.style(this);
        FrameLayout root = new FrameLayout(this);
        root.setBackground(Ui.pageBg());
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(18), dp(20), dp(112));

        page.addView(Ui.text(this, "External CCTV", 26, Ui.TEXT, true));
        TextView hs = Ui.text(this, "CCTV Wi-Fi / LAN • ONVIF • RTSP • IP manual", 12.5f, Ui.MUTED, false);
        hs.setPadding(0, dp(3), 0, 0);
        page.addView(hs);

        page.addView(Ui.space(this, 18));
        LinearLayout row = new LinearLayout(this);
        LinearLayout auto = Ui.button(this, "Cari otomatis", Ui.IconView.WIFI, Ui.CYAN, Ui.BLUE, 0xFF04101F);
        auto.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { discover(); } });
        LinearLayout man = Ui.button(this, "Tambah manual", Ui.IconView.PLUS, 0xFF132038, 0xFF132038, Ui.TEXT);
        man.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { editDialog(null, null); } });
        row.addView(auto, new LinearLayout.LayoutParams(0, dp(52), 1f));
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(0, dp(52), 1f);
        mp.leftMargin = dp(10);
        row.addView(man, mp);
        page.addView(row);

        status = Ui.text(this, "Pencarian memakai ONVIF di jaringan Wi-Fi/LAN yang sedang dipakai HP ini.", 11.5f, Ui.DIM, false);
        status.setPadding(dp(4), dp(10), 0, 0);
        page.addView(status);

        page.addView(Ui.space(this, 22));
        page.addView(Ui.label(this, "KAMERA TERSIMPAN", Ui.MUTED));
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        page.addView(listBox);

        page.addView(Ui.space(this, 22));
        LinearLayout note = Ui.card(this, 14);
        note.addView(Ui.label(this, "CATATAN", Ui.AMBER));
        TextView nt = Ui.text(this, "Tidak semua CCTV kompatibel. Dibutuhkan stream RTSP dengan video H.264 (audio G.711 bila ada). "
                + "Kamera yang tidak muncul di pencarian belum tentu rusak: banyak yang mematikan ONVIF, pakai Tambah manual. "
                + "Kata sandi kamera disimpan terenkripsi di HP ini. Belum diuji pada CCTV sungguhan.", 11.5f, Ui.MUTED, false);
        nt.setPadding(0, dp(6), 0, 0);
        nt.setLineSpacing(0, 1.15f);
        note.addView(nt);
        page.addView(note);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(page);
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        root.addView(Ui.navBar(this, 2), Ui.navParams(this));
        setContentView(root);
    }

    protected void onResume() {
        super.onResume();
        refreshList();
    }

    private void refreshList() {
        listBox.removeAllViews();
        List<CctvStore.Cam> cams = CctvStore.all(this);
        if (cams.isEmpty()) {
            TextView t = Ui.text(this, "Belum ada kamera. Tekan Cari otomatis atau Tambah manual.", 12.5f, Ui.MUTED, false);
            t.setPadding(dp(4), dp(12), 0, 0);
            listBox.addView(t);
            return;
        }
        for (final CctvStore.Cam c : cams) {
            LinearLayout r = Ui.menuRow(this, Ui.IconView.EYE, 0xFFF59E0B, 0xFFFFC66D, c.name,
                    c.host + ":" + c.port + (c.onvif ? "  •  ONVIF" : "  •  RTSP manual"), new View.OnClickListener() {
                public void onClick(View v) { openLive(c); }
            });
            r.setOnLongClickListener(new View.OnLongClickListener() {
                public boolean onLongClick(View v) { optionsDialog(c); return true; }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(10);
            r.setLayoutParams(lp);
            listBox.addView(r);
        }
        TextView hint = Ui.text(this, "Tekan lama untuk ubah atau hapus.", 11, Ui.DIM, false);
        hint.setPadding(dp(4), dp(10), 0, 0);
        listBox.addView(hint);
    }

    private void openLive(CctvStore.Cam c) {
        Intent i = new Intent(this, CctvLiveActivity.class);
        i.putExtra("id", c.id);
        startActivity(i);
    }

    private void optionsDialog(final CctvStore.Cam c) {
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(c.name)
            .setItems(new String[]{"Ubah pengaturan kamera", "Hapus"}, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    if (w == 0) editDialog(c, null);
                    else {
                        CctvStore.delete(CctvActivity.this, c.id);
                        refreshList();
                    }
                }
            }).show();
    }

    // ---------- pencarian ONVIF ----------
    private void discover() {
        if (scanning) return;
        scanning = true;
        final List<OnvifDiscovery.Found> found = new ArrayList<OnvifDiscovery.Found>();
        status.setText("Mencari kamera ONVIF… (sekitar 6 detik)");
        status.setTextColor(Ui.AMBER);
        OnvifDiscovery.start(this, 6000, new OnvifDiscovery.Listener() {
            public void onFound(OnvifDiscovery.Found f) {
                found.add(f);
                status.setText("Ditemukan " + found.size() + " kamera…");
            }
            public void onDone(int count, String error) {
                scanning = false;
                status.setTextColor(Ui.DIM);
                if (error != null) { status.setText(error); return; }
                if (found.isEmpty()) {
                    status.setText("Tidak ada kamera ONVIF ditemukan.");
                    new AlertDialog.Builder(CctvActivity.this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Tidak ada kamera ditemukan")
                        .setMessage("Itu tidak berarti kamera rusak. Banyak kamera mematikan ONVIF, atau jaringan memblokir pencarian. "
                            + "Pastikan HP dan kamera di Wi-Fi/LAN yang sama, atau tambahkan kamera secara manual.")
                        .setPositiveButton("Tambah manual", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) { editDialog(null, null); }
                        }).setNegativeButton("Tutup", null).show();
                    return;
                }
                status.setText("Pencarian selesai: " + found.size() + " kamera.");
                pickFound(found);
            }
        });
    }

    private void pickFound(final List<OnvifDiscovery.Found> found) {
        String[] items = new String[found.size()];
        for (int i = 0; i < items.length; i++) items[i] = found.get(i).name + "\n" + found.get(i).ip;
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Pilih kamera")
            .setItems(items, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { credentialsDialog(found.get(w)); }
            }).setNegativeButton("Tutup", null).show();
    }

    private void credentialsDialog(final OnvifDiscovery.Found f) {
        LinearLayout box = form();
        final Ui.Field user = Ui.field(this, Ui.IconView.LOCK, "Username kamera", "", InputType.TYPE_CLASS_TEXT);
        final Ui.Field pass = Ui.field(this, Ui.IconView.LOCK, "Password kamera", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        addField(box, user);
        addField(box, pass);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(f.name + "  " + f.ip).setView(box)
            .setPositiveButton("Hubungkan", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    onvifConnect(f, user.edit.getText().toString().trim(), pass.edit.getText().toString());
                }
            }).setNegativeButton("Batal", null).show();
    }

    private void onvifConnect(final OnvifDiscovery.Found f, final String user, final String pass) {
        status.setText("Menghubungi " + f.ip + "…");
        status.setTextColor(Ui.AMBER);
        new Thread(new Runnable() {
            public void run() {
                final OnvifClient.Result r = OnvifClient.query(f.xaddr, user, pass);
                runOnUiThread(new Runnable() {
                    public void run() {
                        status.setTextColor(Ui.DIM);
                        if (r.error != null) {
                            status.setText(r.error);
                            CctvStore.Cam pre = new CctvStore.Cam();
                            pre.name = f.name; pre.host = f.ip; pre.user = user;
                            editDialog(pre, r.error);
                            return;
                        }
                        status.setText("Terhubung: " + r.manufacturer + " " + r.model);
                        chooseProfile(f, user, pass, r);
                    }
                });
            }
        }, "nw-onvif").start();
    }

    private void chooseProfile(final OnvifDiscovery.Found f, final String user, final String pass, final OnvifClient.Result r) {
        if (r.profiles.size() == 1) { saveOnvif(f, user, pass, r.profiles.get(0)); return; }
        String[] items = new String[r.profiles.size()];
        for (int i = 0; i < items.length; i++) items[i] = r.profiles.get(i).label();
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Pilih stream (stream kecil lebih ringan)")
            .setItems(items, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { saveOnvif(f, user, pass, r.profiles.get(w)); }
            }).setNegativeButton("Batal", null).show();
    }

    private void saveOnvif(OnvifDiscovery.Found f, String user, String pass, OnvifClient.Profile p) {
        CctvStore.Cam c = new CctvStore.Cam();
        c.name = f.name; c.host = f.ip; c.user = user; c.sealedPass = Secret.seal(pass); c.onvif = true;
        String uri = OnvifClient.fixHost(p.uri, f.ip).replaceFirst("^rtsp://[^/@]*@", "rtsp://");   // kredensial tidak ikut tersimpan di URL
        c.path = uri;
        try {
            java.net.URL u = new java.net.URL(uri.replaceFirst("^rtsp://", "http://"));
            c.host = u.getHost();
            c.port = u.getPort() > 0 ? u.getPort() : 554;
        } catch (Exception ignored) { }
        CctvStore.save(this, c);
        refreshList();
        openLive(c);
    }

    // ---------- tambah / ubah manual ----------
    private LinearLayout form() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), 0);
        return box;
    }

    private void addField(LinearLayout box, Ui.Field f) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(54));
        lp.topMargin = dp(8);
        box.addView(f.view, lp);
    }

    /** @param edit kamera yang diubah (null = baru). Bisa juga berisi nilai awal tanpa id. */
    private void editDialog(final CctvStore.Cam edit, String error) {
        final boolean existing = edit != null && edit.id.length() > 0;
        LinearLayout box = form();
        if (error != null) {
            TextView e = Ui.text(this, error + "\nIsi data kamera secara manual.", 12, Ui.AMBER, false);
            box.addView(e);
        }
        final Ui.Field name = Ui.field(this, Ui.IconView.EYE, "Nama kamera", edit == null ? "" : edit.name, InputType.TYPE_CLASS_TEXT);
        final Ui.Field host = Ui.field(this, Ui.IconView.WIFI, "IP kamera, contoh 192.168.1.64", edit == null ? "" : edit.host, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        final Ui.Field port = Ui.field(this, Ui.IconView.BOLT, "Port RTSP (umumnya 554)", edit == null ? "554" : String.valueOf(edit.port), InputType.TYPE_CLASS_NUMBER);
        final Ui.Field path = Ui.field(this, Ui.IconView.TOOL, "Jalur atau URL RTSP, contoh /stream1", edit == null ? "" : edit.path, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        final Ui.Field user = Ui.field(this, Ui.IconView.LOCK, "Username", edit == null ? "" : edit.user, InputType.TYPE_CLASS_TEXT);
        final Ui.Field pass = Ui.field(this, Ui.IconView.LOCK, existing && edit.sealedPass.length() > 0 ? "Password (kosongkan = tetap yang tersimpan)" : "Password",
                "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        addField(box, name); addField(box, host); addField(box, port); addField(box, path); addField(box, user); addField(box, pass);
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        final AlertDialog dlg = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(existing ? "Ubah kamera" : "Tambah kamera").setView(sv)
            .setPositiveButton("Tes & simpan", null).setNegativeButton("Batal", null).create();
        dlg.show();
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String h = host.edit.getText().toString().trim();
                String p = path.edit.getText().toString().trim();
                int po;
                try { po = Integer.parseInt(port.edit.getText().toString().trim()); } catch (Exception e) { po = -1; }
                if (p.startsWith("rtsp://")) {   // host dan port diambil dari URL lengkap
                    try {
                        java.net.URL u = new java.net.URL(p.replaceFirst("^rtsp://", "http://"));
                        if (h.length() == 0) h = u.getHost();
                        if (u.getPort() > 0) po = u.getPort();
                    } catch (Exception e) { toast("URL RTSP tidak valid."); return; }
                }
                if (!h.matches("[A-Za-z0-9._-]{1,253}")) { toast("Alamat IP / host tidak valid."); return; }
                if (po < 1 || po > 65535) { toast("Port harus 1 sampai 65535."); return; }
                if (p.length() > 0 && !p.startsWith("/") && !p.startsWith("rtsp://")) { toast("Jalur harus diawali / atau rtsp://"); return; }
                final CctvStore.Cam c = new CctvStore.Cam();
                if (existing) c.id = edit.id;
                String nm = name.edit.getText().toString().trim();
                c.name = nm.length() == 0 ? "Kamera " + (CctvStore.all(CctvActivity.this).size() + 1) : nm;
                c.host = h; c.port = po;
                c.path = p.replaceFirst("^rtsp://[^/@]*@", "rtsp://");
                c.user = user.edit.getText().toString().trim();
                String pw = pass.edit.getText().toString();
                c.sealedPass = pw.length() == 0 && existing ? edit.sealedPass : Secret.seal(pw);
                c.onvif = existing && edit.onvif;
                dlg.dismiss();
                testAndSave(c);
            }
        });
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    private void testAndSave(final CctvStore.Cam c) {
        status.setText("Menguji koneksi ke " + c.host + "…");
        status.setTextColor(Ui.AMBER);
        new Thread(new Runnable() {
            public void run() {
                final String err = RtspClient.probe(c.url(), c.user, c.password());
                runOnUiThread(new Runnable() {
                    public void run() {
                        status.setTextColor(Ui.DIM);
                        if (err == null) {
                            status.setText("Koneksi berhasil.");
                            CctvStore.save(CctvActivity.this, c);
                            refreshList();
                            openLive(c);
                        } else {
                            status.setText(err);
                            new AlertDialog.Builder(CctvActivity.this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                                .setTitle("Tes koneksi gagal").setMessage(err + "\n\nSimpan kamera ini tetap?")
                                .setPositiveButton("Simpan", new DialogInterface.OnClickListener() {
                                    public void onClick(DialogInterface d, int w) { CctvStore.save(CctvActivity.this, c); refreshList(); }
                                }).setNegativeButton("Ubah lagi", new DialogInterface.OnClickListener() {
                                    public void onClick(DialogInterface d, int w) { editDialog(c, null); }
                                }).show();
                        }
                    }
                });
            }
        }, "nw-rtsp-probe").start();
    }
}
