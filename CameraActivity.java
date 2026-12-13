package com.nightwatch.app;

import android.content.SharedPreferences;
import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.graphics.YuvImage;
import android.hardware.Camera;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.os.Environment;
import android.view.OrientationEventListener;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.Gravity;
import android.graphics.Color;
import android.graphics.Outline;
import android.os.Handler;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

@SuppressWarnings("deprecation")
public class CameraActivity extends Activity implements SurfaceHolder.Callback {
    private static final int REQUEST_CAMERA = 100;
    private Camera camera;
    private MediaRecorder recorder;
    private NwRec autoRec;
    private static final int[] BITRATES = {300000, 500000, 1000000};   // Kualitas Hemat / Seimbang / Tajam
    private FrameLayout camCard, fullBtn;
    private LinearLayout camPage;
    private LinearLayout.LayoutParams cardLp;
    private CornerMask camMask;
    private boolean fullscreen = false;
    private int lastRot = -1;
    private SurfaceView surfaceView;
    private SurfaceHolder holder;
    private TextView status, ipValue, pinValue, clock, monitorChip;
    private LinearLayout recordButton;
    private final Handler ui = new Handler();
    private int jpegQuality = 60;
    private boolean recording = false;
    private boolean surfaceReady = false;

    // streaming
    private StreamServer server;
    private final SessionPin pins = new SessionPin();
    private BleKit.Advertiser ble;
    private TextView pinHint, indicator, bleChip;
    private boolean monitorOn = false;
    private final MotionDetector detector = new MotionDetector();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final AtomicBoolean processing = new AtomicBoolean(false);
    private int previewW = 640, previewH = 480, sensorRotation = 90;

    // EMF / EVP / ORB
    private GhostEngine engine;
    private TextView paraInfo;
    private OrientationEventListener orient;
    private volatile int deviceOri = 0;   // posisi fisik HP: 0 / 90 / 180 / 270
    private android.net.wifi.WifiManager.WifiLock wifiLock;

    public void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.style(this);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        ble = new BleKit.Advertiser(this);
        engine = new GhostEngine(this);
        server = new StreamServer(this, pins, new StreamServer.Listener() {
            public void onClient(boolean connected, String address) {
                if (connected) { detector.reset(); engine.reset(); if (ble.isOn()) { ble.stop(); updateBleChip(); } }
                updateConnInfo(connected);
            }
            public boolean approve(final String address) { return askApproval(address); }
        });
        server.setEngine(engine);
        // Arah HP yang sebenarnya: kalau kamera dipasang miring (landscape), siaran otomatis ikut landscape.
        orient = new OrientationEventListener(this) {
            public void onOrientationChanged(int o) {
                if (o == ORIENTATION_UNKNOWN) return;
                deviceOri = ((o + 45) / 90 * 90) % 360;
                int rot = getWindowManager().getDefaultDisplay().getRotation();
                if (rot != lastRot) {   // layar berputar 180° tidak memicu onConfigurationChanged: pratinjau harus diputar ulang
                    boolean first = lastRot < 0;
                    lastRot = rot;
                    if (!first) ui.post(new Runnable() { public void run() { refreshPreviewForRotation(); } });
                }
            }
        };

        FrameLayout root = new FrameLayout(this);
        root.setBackground(Ui.pageBg());
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(18), dp(20), dp(18));

        // judul + status
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(Ui.text(this, "Camera Mode", 26, Ui.TEXT, true));
        TextView sub = Ui.text(this, "HP ini sedang menjadi kamera pengawas", 12.5f, Ui.MUTED, false);
        sub.setPadding(0, dp(3), 0, 0);
        titles.addView(sub);
        head.addView(titles, new LinearLayout.LayoutParams(0, -2, 1f));
        status = Ui.chip(this, "MEMULAI", Ui.AMBER);
        head.addView(status);
        page.addView(head);

        // kartu preview
        FrameLayout card = new FrameLayout(this);
        card.setBackgroundColor(0xFF050912);
        card.setClipToOutline(true);
        final int radius = dp(26);
        card.setOutlineProvider(new ViewOutlineProvider() {
            public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius); }
        });
        surfaceView = new SurfaceView(this);
        holder = surfaceView.getHolder();
        holder.addCallback(this);
        card.addView(surfaceView, new FrameLayout.LayoutParams(-1, -1));
        camMask = new CornerMask(this, 0xFF081224, 26, Ui.STROKE);
        card.addView(camMask, new FrameLayout.LayoutParams(-1, -1)); // SurfaceView tidak ikut terpotong, jadi sudut ditutup warna latar

        monitorChip = Ui.chip(this, "● MONITOR TERHUBUNG", Ui.CYAN);
        monitorChip.setBackground(Ui.shape(this, 0xB30A1322, 0x882DD4FF, 16));
        monitorChip.setVisibility(View.GONE);
        FrameLayout.LayoutParams mc = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        mc.setMargins(dp(14), dp(14), 0, 0);
        card.addView(monitorChip, mc);

        clock = Ui.text(this, "", 11.5f, Color.WHITE, true);
        clock.setShadowLayer(6f, 0f, 1f, 0xFF000000);
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        cl.setMargins(dp(16), 0, 0, dp(14));
        card.addView(clock, cl);

        LinearLayout.LayoutParams pv = new LinearLayout.LayoutParams(-1, 0, 1f);
        pv.topMargin = dp(16);
        page.addView(card, pv);
        camCard = card; camPage = page; cardLp = pv;
        // tombol layar penuh di pojok kanan atas pratinjau
        fullBtn = Ui.roundButton(this, Ui.IconView.FULL, 40, 20);
        FrameLayout.LayoutParams fbp = new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.TOP | Gravity.END);
        fbp.setMargins(0, dp(10), dp(10), 0);
        card.addView(fullBtn, fbp);
        autoRec = new NwRec(this, card) {
            protected int rotationNow() { return (sensorRotation + deviceOri) % 360; }
            protected SegmentRecorder create(java.io.File dir, SegmentRecorder.Listener l) {
                int q = Math.max(0, Math.min(2, getSharedPreferences("nw", MODE_PRIVATE).getInt("quality", 1)));
                return new SegmentRecorder(previewW, previewH, BITRATES[q], 600000L, dir, l);
            }
        };
        final TextView dots = Ui.text(this, "\u22EE", 22, Color.WHITE, true);
        dots.setGravity(Gravity.CENTER);
        dots.setBackground(Ui.shape(this, 0xB30A1322, 0x55FFFFFF, 20));
        FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.TOP | Gravity.END);
        dlp.setMargins(0, dp(10), dp(58), 0);
        card.addView(dots, dlp);
        dots.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                android.widget.PopupMenu m = new android.widget.PopupMenu(CameraActivity.this, dots);
                m.getMenu().add(0, 1, 0, autoRec.busy() ? "Stop rekam" : "Rekam video otomatis");
                m.getMenu().add(0, 2, 0, "Buka folder");
                final SharedPreferences sp = getSharedPreferences("nw", MODE_PRIVATE);
                m.getMenu().add(0, 3, 0, "Sensitivitas: " + new String[]{"rendah", "sedang", "tinggi"}[sp.getInt("sens", 1)]);
                m.setOnMenuItemClickListener(new android.widget.PopupMenu.OnMenuItemClickListener() {
                    public boolean onMenuItemClick(android.view.MenuItem it) {
                        if (it.getItemId() == 3) sp.edit().putInt("sens", (sp.getInt("sens", 1) + 1) % 3).apply();
                        else if (it.getItemId() == 2) Ui.go(CameraActivity.this, 4);
                        else if (autoRec.busy()) autoRec.stop();
                        else if (camera == null || recording) Toast.makeText(CameraActivity.this, "Kamera belum siap / rekam manual berjalan.", Toast.LENGTH_SHORT).show();
                        else autoRec.start();
                        return true;
                    }
                });
                m.show();
            }
        });
        fullBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { setFullscreen(!fullscreen); }
        });
        card.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) { fitSurface(); }
        });

        // kartu IP + PIN
        LinearLayout info = Ui.card(this, 16);
        info.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout c1 = new LinearLayout(this);
        c1.setOrientation(LinearLayout.VERTICAL);
        c1.addView(Ui.label(this, "ALAMAT IP", Ui.MUTED));
        ipValue = Ui.text(this, "-", 18, Ui.TEXT, true);
        ipValue.setPadding(0, dp(5), 0, 0);
        c1.addView(ipValue);
        info.addView(c1, new LinearLayout.LayoutParams(0, -2, 1f));
        View div = new View(this);
        div.setBackgroundColor(0x1FFFFFFF);
        info.addView(div, new LinearLayout.LayoutParams(1, -1));
        LinearLayout c2 = new LinearLayout(this);
        c2.setOrientation(LinearLayout.VERTICAL);
        c2.setPadding(dp(18), 0, 0, 0);
        c2.addView(Ui.label(this, "PIN", Ui.MUTED));
        pinValue = Ui.text(this, "------", 22, Ui.CYAN, true);
        pinValue.setLetterSpacing(0.12f);
        pinValue.setPadding(0, dp(2), 0, 0);
        c2.addView(pinValue);
        info.addView(c2, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(-1, -2);
        ip.topMargin = dp(14);
        page.addView(info, ip);
        pinHint = Ui.text(this, "Masukkan IP dan PIN ini di HP monitor.", 11.5f, Ui.DIM, false);
        pinHint.setPadding(dp(4), dp(8), 0, 0);
        page.addView(pinHint);
        indicator = Ui.text(this, "", 11.5f, Ui.MUTED, true);
        indicator.setPadding(dp(4), dp(6), 0, 0);
        page.addView(indicator);
        LinearLayout chips = new LinearLayout(this);
        TextView cNew = chip("PIN baru", new Runnable() { public void run() {
            pins.renew(); server.disconnectClient(); updateConnInfo(monitorOn);
            Toast.makeText(CameraActivity.this, "PIN baru dibuat. Sambungan lama diputus.", Toast.LENGTH_SHORT).show();
        } });
        TextView cOff = chip("Putuskan", new Runnable() { public void run() {
            server.disconnectClient(); pins.disconnectAndRenew(); updateConnInfo(false);
        } });
        TextView cRev = chip("Cabut sesi", new Runnable() { public void run() {
            pins.revoke(); server.disconnectClient(); updateConnInfo(false);
            Toast.makeText(CameraActivity.this, "Sesi dicabut. Tidak ada yang bisa masuk sampai PIN baru dibuat.", Toast.LENGTH_LONG).show();
        } });
        LinearLayout.LayoutParams c0 = new LinearLayout.LayoutParams(0, -2, 1f);
        LinearLayout.LayoutParams chipLp1 = new LinearLayout.LayoutParams(0, -2, 1f);
        chipLp1.leftMargin = dp(8);
        LinearLayout.LayoutParams chipLp2 = new LinearLayout.LayoutParams(0, -2, 1f);
        chipLp2.leftMargin = dp(8);
        chips.addView(cNew, c0);
        chips.addView(cOff, chipLp1);
        chips.addView(cRev, chipLp2);
        LinearLayout.LayoutParams chp = new LinearLayout.LayoutParams(-1, -2);
        chp.topMargin = dp(10);
        page.addView(chips, chp);
        bleChip = chip("Bluetooth pairing: mati", new Runnable() { public void run() { toggleBle(); } });
        LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(-1, -2);
        blp2.topMargin = dp(8);
        page.addView(bleChip, blp2);
        paraInfo = Ui.text(this, "EMF: -", 11.5f, Ui.DIM, false);
        paraInfo.setPadding(dp(4), dp(4), 0, 0);
        page.addView(paraInfo);

        // tombol
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        recordButton = Ui.button(this, "Mulai rekam", Ui.IconView.TARGET, Ui.RED, 0xFFFF7A59, Color.WHITE);
        row.addView(recordButton, new LinearLayout.LayoutParams(0, dp(56), 1f));
        FrameLayout closeBtn = Ui.roundButton(this, Ui.IconView.CLOSE, 56, 22);
        LinearLayout.LayoutParams clp = (LinearLayout.LayoutParams) closeBtn.getLayoutParams();
        clp.leftMargin = dp(12);
        row.addView(closeBtn, clp);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.topMargin = dp(14);
        page.addView(row, rp);
        recordButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (recording) stopRecording();
                else startRecording();
            }
        });
        closeBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        root.addView(page, new FrameLayout.LayoutParams(-1, -1));
        Ui.reveal(head, card, info, row);

        setContentView(root);
        updateConnInfo(false);
        ui.post(clockTick);
        server.start();
        if (android.os.Build.VERSION.SDK_INT >= 23 &&
            (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED
             || checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)) {
            requestPermissions(new String[]{Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO}, REQUEST_CAMERA);
        }
    }

    private int dp(int n) {
        return (int)(n * getResources().getDisplayMetrics().density + 0.5f);
    }

    public void surfaceCreated(SurfaceHolder h) {
        surfaceReady = true;
        openCamera();
    }

    public void surfaceChanged(SurfaceHolder h, int format, int width, int height) {
        if (camera != null && !recording) restartPreview();
    }

    private void setStatus(String s, int color) {
        status.setText(s);
        status.setTextColor(color);
        status.setBackground(Ui.shape(this, (color & 0x00FFFFFF) | 0x26000000, (color & 0x00FFFFFF) | 0x55000000, 16));
    }

    private void showPreviewStatus() {
        if (monitorOn) setStatus("LIVE • MONITOR", Ui.CYAN);
        else setStatus("LIVE", Ui.GREEN);
    }

    private void setRecordingUi(boolean on) {
        Ui.setButtonLabel(recordButton, on ? "Berhenti merekam" : "Mulai rekam");
        recordButton.setBackground(on ? Ui.shape(this, 0xFF1B2540, Ui.RED, 28)
                : Ui.grad(this, Ui.RED, 0xFFFF7A59, 28, android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT));
    }

    private void updateConnInfo(boolean connected) {
        ipValue.setText(StreamServer.localIp());
        int st = pins.pinState();
        String p = pins.pin();
        if (p != null && st == 0) {
            pinValue.setTextSize(22);
            pinValue.setTextColor(Ui.CYAN);
            pinValue.setText(p.substring(0, 3) + " " + p.substring(3));
            long sec = pins.remainingMs() / 1000;
            pinHint.setText("PIN berlaku " + (sec / 60) + ":" + (sec % 60 < 10 ? "0" : "") + (sec % 60) + ", sekali pakai. Masukkan IP dan PIN ini di HP monitor.");
        } else {
            pinValue.setTextSize(15);
            pinValue.setTextColor(Ui.AMBER);
            pinValue.setText(p == null ? "DICABUT" : st == 2 ? "TERKUNCI" : st == 1 ? "HABIS" : "TERPAKAI");
            pinHint.setText(connected ? "Monitor tersambung. Tekan PIN baru untuk menyambungkan HP lain."
                    : "Tekan PIN baru untuk membuat PIN yang baru.");
        }
        monitorOn = connected;
        monitorChip.setVisibility(connected ? View.VISIBLE : View.GONE);
        if (camera != null && !recording) showPreviewStatus();
    }

    private TextView chip(String label, final Runnable r) {
        TextView t = Ui.text(this, label, 12.5f, Ui.TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(8), dp(12), dp(8), dp(12));
        t.setBackground(Ui.shape(this, 0xFF132038, Ui.STROKE, 16));
        t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { r.run(); } });
        return t;
    }

    /** Dipanggil dari thread sesi: tunggu pemilik HP kamera memilih Izinkan / Tolak (maks 30 detik). */
    private boolean askApproval(final String address) {
        final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
        final boolean[] ok = {false};
        final android.app.AlertDialog[] dlg = new android.app.AlertDialog[1];
        ui.post(new Runnable() {
            public void run() {
                if (isFinishing()) { latch.countDown(); return; }
                dlg[0] = new android.app.AlertDialog.Builder(CameraActivity.this)
                    .setTitle("Izinkan monitor?")
                    .setMessage("HP dengan alamat " + address.replace("/", "") + " memasukkan PIN yang benar dan ingin melihat kamera dan mendengar mikrofon HP ini.")
                    .setCancelable(false)
                    .setPositiveButton("Izinkan", new android.content.DialogInterface.OnClickListener() {
                        public void onClick(android.content.DialogInterface d, int w) { ok[0] = true; latch.countDown(); }
                    })
                    .setNegativeButton("Tolak", new android.content.DialogInterface.OnClickListener() {
                        public void onClick(android.content.DialogInterface d, int w) { latch.countDown(); }
                    }).show();
            }
        });
        try {
            if (!latch.await(30, java.util.concurrent.TimeUnit.SECONDS)) {
                ui.post(new Runnable() { public void run() { if (dlg[0] != null) try { dlg[0].dismiss(); } catch (Exception ignored) { } } });
                return false;
            }
        } catch (InterruptedException e) { return false; }
        return ok[0];
    }

    private void toggleBle() {
        if (ble.isOn()) { ble.stop(); updateBleChip(); return; }
        if (!Perms.ensureBle(this, false, true)) return;   // lanjut di onRequestPermissionsResult
        startBle();
    }

    private void startBle() {
        String err = ble.start(android.os.Build.MODEL, Protocol.PORT);
        if (err != null) Toast.makeText(this, err, Toast.LENGTH_LONG).show();
        updateBleChip();
    }

    private void updateBleChip() {
        if (bleChip == null) return;
        bleChip.setText(ble.isOn() ? "Bluetooth pairing: AKTIF (ketuk untuk matikan)" : "Bluetooth pairing: mati (ketuk untuk nyalakan)");
        bleChip.setTextColor(ble.isOn() ? Ui.GREEN : Ui.TEXT);
    }

    private final Runnable clockTick = new Runnable() {
        public void run() {
            clock.setText(new SimpleDateFormat("dd/MM/yyyy  HH:mm:ss", Locale.getDefault()).format(new Date()));
            float e = engine.peekEmf();
            paraInfo.setText("EMF: " + (!engine.hasMagnet() ? "HP ini tidak punya sensor magnet"
                    : e < 0 ? "membaca…" : String.format(Locale.US, "%.1f µT", e))
                    + "  •  EVP & ORB aktif saat monitor terhubung");
            updateConnInfo(monitorOn);
            boolean mic = server.micActive();
            indicator.setText("● KAMERA " + (camera != null ? "AKTIF" : "mati") + "     ● MIKROFON " + (mic ? (server.micStreaming() ? "MENYIARKAN" : "DIANALISIS") : "mati"));
            indicator.setTextColor(camera != null || mic ? Ui.AMBER : Ui.MUTED);
            ui.postDelayed(this, 1000);
        }
    };

    /** Pilih ukuran preview sesuai Setelan > Kualitas video (default 640x480). */
    private static final int[][] TARGET = {{480, 360}, {640, 480}, {960, 720}};
    private static final int[] JPEG_Q = {50, 60, 70};

    private Camera.Size pickSize(Camera.Parameters p) {
        int quality = Math.max(0, Math.min(2, getSharedPreferences("nw", MODE_PRIVATE).getInt("quality", 1)));
        jpegQuality = JPEG_Q[quality];
        List<Camera.Size> sizes = p.getSupportedPreviewSizes();
        Camera.Size best = sizes.get(0);
        int bestScore = Integer.MAX_VALUE;
        for (int i = 0; i < sizes.size(); i++) {
            Camera.Size z = sizes.get(i);
            int score = Math.abs(z.width - TARGET[quality][0]) + Math.abs(z.height - TARGET[quality][1]);
            if (z.width * 3 != z.height * 4) score += 400; // utamakan rasio 4:3
            if (score < bestScore) { bestScore = score; best = z; }
        }
        return best;
    }

    private void restartPreview() {
        try {
            camera.stopPreview();
            camera.setPreviewCallbackWithBuffer(null);
            camera.setPreviewDisplay(holder);
            camera.setDisplayOrientation(displayOrientation());
            Camera.Parameters p = camera.getParameters();
            Camera.Size z = pickSize(p);
            p.setPreviewSize(z.width, z.height);
            p.setPreviewFormat(ImageFormat.NV21);
            previewW = z.width; previewH = z.height;
            fitSurface();
            // fps: rentang dengan batas atas tertinggi <= 30; batas bawah rendah agar malam tetap terang
            List<int[]> ranges = p.getSupportedPreviewFpsRange();
            int[] pick = null;
            if (ranges != null) {
                for (int i = 0; i < ranges.size(); i++) {
                    int[] r = ranges.get(i);
                    if (r[1] < 15000 || r[1] > 30000) continue;
                    if (pick == null || r[1] > pick[1] || (r[1] == pick[1] && r[0] < pick[0])) pick = r;
                }
            }
            if (pick != null) p.setPreviewFpsRange(pick[0], pick[1]);
            List<String> fm = p.getSupportedFocusModes();
            if (fm != null && fm.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO))
                p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO);
            camera.setParameters(p);
            int bytes = previewW * previewH * ImageFormat.getBitsPerPixel(ImageFormat.NV21) / 8;
            for (int i = 0; i < 3; i++) camera.addCallbackBuffer(new byte[bytes]);
            camera.setPreviewCallbackWithBuffer(previewCb);
            camera.startPreview();
        } catch (Exception e) {
            setStatus("PREVIEW GAGAL", Ui.RED);
        }
    }

    private final Camera.PreviewCallback previewCb = new Camera.PreviewCallback() {
        public void onPreviewFrame(final byte[] data, final Camera cam) {
            SegmentRecorder ar = autoRec.rec;
            if (ar != null) {
                ar.feed(data, previewW, previewH);
                autoRec.analyze(data, previewW, previewH);
            }
            if (server == null || !server.hasClient() || !processing.compareAndSet(false, true)) {
                giveBack(cam, data); // tidak ada penonton / masih sibuk: buang frame ini
                return;
            }
            worker.execute(new Runnable() {
                public void run() {
                    try {
                        detector.setSensitivity(getSharedPreferences("nw", MODE_PRIVATE).getInt("gerak_sens", 1));
                        float[] boxes = server.detectEnabled() ? detector.process(data, previewW, previewH) : MotionDetector.NONE;
                        if (boxes.length > 0) engine.onMotion();
                        float[] orbs = server.paraEnabled() ? engine.onFrame(data, previewW, previewH) : OrbDetector.NONE;
                        YuvImage yuv = new YuvImage(data, ImageFormat.NV21, previewW, previewH, null);
                        ByteArrayOutputStream bos = new ByteArrayOutputStream(32 * 1024);
                        int rq = server.requestedQuality();
                        yuv.compressToJpeg(new Rect(0, 0, previewW, previewH), rq >= 0 && rq < 3 ? JPEG_Q[rq] : jpegQuality, bos);
                        server.publish(bos.toByteArray(), previewW, previewH, (sensorRotation + deviceOri) % 360, boxes, orbs);
                    } catch (Exception ignored) {
                    } finally {
                        processing.set(false);
                        giveBack(cam, data);
                    }
                }
            });
        }
    };

    private void giveBack(Camera cam, byte[] buf) {
        try { cam.addCallbackBuffer(buf); } catch (Exception ignored) { }
    }

    private void openCamera() {
        if (!surfaceReady) return;
        if (android.os.Build.VERSION.SDK_INT >= 23 &&
            checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return;
        try {
            if (camera != null) return;
            int id = 0;
            Camera.CameraInfo info = new Camera.CameraInfo();
            for (int i = 0; i < Camera.getNumberOfCameras(); i++) {
                Camera.getCameraInfo(i, info);
                if (info.facing == Camera.CameraInfo.CAMERA_FACING_BACK) { id = i; break; }
            }
            Camera.getCameraInfo(id, info);
            sensorRotation = info.orientation;
            camera = Camera.open(id);
            camera.setDisplayOrientation(info.orientation);
            restartPreview();
            showPreviewStatus();
        } catch (Exception e) {
            setStatus("KAMERA ERROR", Ui.RED);
            Toast.makeText(this, "Kamera tidak tersedia: " + e.getMessage(), Toast.LENGTH_LONG).show();
            releaseCamera();
        }
    }

    // ---------- layar penuh (miring seperti YouTube) ----------
    /** Arah putar pratinjau supaya gambar tegak mengikuti putaran layar (kamera belakang). */
    private int displayOrientation() {
        int rot = getWindowManager().getDefaultDisplay().getRotation();
        int deg = rot == android.view.Surface.ROTATION_90 ? 90 : rot == android.view.Surface.ROTATION_180 ? 180
                : rot == android.view.Surface.ROTATION_270 ? 270 : 0;
        return (sensorRotation - deg + 360) % 360;
    }

    /** Pas-kan SurfaceView ke rasio gambar kamera di tengah kartu: tidak terpotong dan tidak melar. */
    private void fitSurface() {
        if (camCard == null || surfaceView == null || previewW <= 0 || previewH <= 0) return;
        int cw = camCard.getWidth(), ch = camCard.getHeight();
        if (cw <= 0 || ch <= 0) return;
        boolean portraitImg = displayOrientation() % 180 == 90;
        float ar = portraitImg ? (float) previewH / previewW : (float) previewW / previewH;
        int w = cw, h = (int) (cw / ar);
        if (h > ch) { h = ch; w = (int) (ch * ar); }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) surfaceView.getLayoutParams();
        if (lp.width != w || lp.height != h || lp.gravity != Gravity.CENTER) {
            lp.width = w; lp.height = h; lp.gravity = Gravity.CENTER;
            surfaceView.setLayoutParams(lp);
        }
    }

    private void refreshPreviewForRotation() {
        if (camera != null && !recording) restartPreview(); else fitSurface();
    }

    private void applyImmersive(boolean on) {
        View dv = getWindow().getDecorView();
        android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
        if (on) {
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
            if (android.os.Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            dv.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        } else {
            getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
            if (android.os.Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT;
            dv.setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        }
        getWindow().setAttributes(lp);
    }

    private void setFullscreen(boolean on) {
        if (on == fullscreen) return;
        fullscreen = on;
        applyImmersive(on);
        for (int i = 0; i < camPage.getChildCount(); i++) {
            View v = camPage.getChildAt(i);
            if (v != camCard) v.setVisibility(on ? View.GONE : View.VISIBLE);
        }
        camPage.setPadding(on ? 0 : dp(20), on ? 0 : dp(18), on ? 0 : dp(20), on ? 0 : dp(18));
        cardLp.topMargin = on ? 0 : dp(16);
        camCard.setLayoutParams(cardLp);
        camCard.setClipToOutline(!on);
        camMask.setVisibility(on ? View.GONE : View.VISIBLE);
        fullBtn.removeAllViews();
        fullBtn.addView(new Ui.IconView(this, on ? Ui.IconView.EXIT : Ui.IconView.FULL, Color.WHITE),
                new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
        setRequestedOrientation(on ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                   : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
    }

    public void onConfigurationChanged(Configuration cfg) {
        super.onConfigurationChanged(cfg);
        if (fullscreen) applyImmersive(true);
        ui.postDelayed(new Runnable() { public void run() { refreshPreviewForRotation(); } }, 250);
    }

    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && fullscreen) applyImmersive(true);
    }

    public void onBackPressed() {
        if (fullscreen) setFullscreen(false); else super.onBackPressed();
    }

    private void startRecording() {
        if (camera == null) {
            Toast.makeText(this, "Camera belum siap.", Toast.LENGTH_SHORT).show();
            return;
        }
        autoRec.stop();
        try {
            camera.stopPreview();
            camera.setPreviewCallbackWithBuffer(null);
            camera.unlock();
            recorder = new MediaRecorder();
            recorder.setCamera(camera);
            recorder.setVideoSource(MediaRecorder.VideoSource.CAMERA);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
            recorder.setVideoFrameRate(20);
            recorder.setVideoSize(640, 480);
            File dir = getExternalFilesDir(Environment.DIRECTORY_MOVIES);
            if (dir == null) dir = getFilesDir();
            if (!dir.exists()) dir.mkdirs();
            String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
            File out = new File(dir, "NIGHTWATCH_" + stamp + ".mp4");
            recorder.setOutputFile(out.getAbsolutePath());
            recorder.setPreviewDisplay(holder.getSurface());
            recorder.prepare();
            recorder.start();
            recording = true;
            setRecordingUi(true);
            setStatus("● REC", Ui.RED);
            Toast.makeText(this, "Menyimpan ke " + out.getName(), Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Gagal mulai rekam: " + e.getMessage(), Toast.LENGTH_LONG).show();
            releaseRecorder();
            try {
                if (camera != null) {
                    camera.reconnect();
                    restartPreview();
                }
            } catch (Exception ignored) { }
        }
    }

    private void stopRecording() {
        try {
            if (recorder != null) recorder.stop();
        } catch (RuntimeException e) {
            Toast.makeText(this, "Rekaman terlalu singkat atau gagal disimpan.", Toast.LENGTH_LONG).show();
        }
        releaseRecorder();
        try {
            if (camera != null) {
                camera.lock();
                restartPreview();
            }
        } catch (Exception ignored) { }
        recording = false;
        setRecordingUi(false);
        showPreviewStatus();
    }

    private void releaseRecorder() {
        if (recorder != null) {
            try { recorder.reset(); } catch (Exception ignored) { }
            try { recorder.release(); } catch (Exception ignored) { }
            recorder = null;
        }
    }

    private void releaseCamera() {
        if (camera != null) {
            try { camera.stopPreview(); } catch (Exception ignored) { }
            try { camera.release(); } catch (Exception ignored) { }
            camera = null;
        }
    }

    public void surfaceDestroyed(SurfaceHolder h) {
        surfaceReady = false;
        if (recording) stopRecording();
        releaseRecorder();
        releaseCamera();
    }

    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == Perms.REQ_BLE) {
            if (Perms.allGranted(results)) startBle();
            else Toast.makeText(this, "Izin Bluetooth diperlukan untuk mode pairing.", Toast.LENGTH_LONG).show();
            return;
        }
        if (requestCode == REQUEST_CAMERA) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) openCamera();
            else {
                Toast.makeText(this, "Izin kamera diperlukan untuk Camera Mode.", Toast.LENGTH_LONG).show();
                finish();
            }
        }
    }

    protected void onPause() {
        super.onPause();
        autoRec.stop();
        if (recording) stopRecording();
        releaseCamera();
        engine.stop();
        orient.disable();
        Ui.unlock(wifiLock);
        wifiLock = null;
    }

    protected void onResume() {
        super.onResume();
        engine.setSensitivity(getSharedPreferences("nw", MODE_PRIVATE).getInt("para_sens", 1));
        engine.start();
        if (orient.canDetectOrientation()) orient.enable();
        if (wifiLock == null) wifiLock = Ui.wifiLock(this, "nw-camera");
        if (surfaceReady) openCamera();
    }

    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        if (recording) stopRecording();
        releaseRecorder();
        releaseCamera();
        ble.stop();
        server.stop();
        engine.stop();
        Ui.unlock(wifiLock);
        worker.shutdownNow();
        super.onDestroy();
    }
}
