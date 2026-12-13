package com.nightwatch.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Vibrator;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.method.DigitsKeyListener;
import android.view.ViewTreeObserver;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public class MonitorActivity extends Activity implements StreamClient.Listener {
    private static final int REQ_AUDIO = 200;
    private final Handler ui = new Handler();
    private StreamClient client;

    private FrameLayout outer, frame, topRow;
    private LinearLayout page, bottomRow, emptyState, talkBtn, connectBtn;
    private ScrollView scroll;
    private View navView, statusDot;
    private CornerMask border;
    private NwVideoView video;
    private ParaHud hud;
    private TextView liveChip, statusText, emptyTitle, emptySub, logText, logInfo;
    private FrameLayout soundBtn, fullBtn, detectBtn, paraBtn, aspectBtn;
    private android.content.SharedPreferences sp;
    private WifiManager.WifiLock wifiLock;
    private Vibrator vibrator;
    private final ArrayList<ParaSample> rows = new ArrayList<ParaSample>();
    private long lastLogSec = -1;
    private final Investigator inv = new Investigator();
    private LinearLayout invBtn;
    private TextView invInfo;
    private int aspect = NwVideoView.FIT;
    private Ui.Field ipField, pinField;
    private BleKit.Finder finder;
    private FrameLayout qualBtn;
    private int quality = 1;
    private LinearLayout.LayoutParams frameLp;
    private int frameIndex = 2;

    // status HP kamera: baterai, volume, rute suara, mode IR
    private LinearLayout statusCol, battPill, spkPill, volPanel;
    private BatteryView battView;
    private Ui.IconView spkIcon;
    private TextView battText, spkText, irChip, routeText, volPct;
    private VolumeSlider volSlider;
    private FrameLayout volMuteBtn;
    private int camBatt = -1, camVol = 0, camVolMax = 15, camRoute = 0, volBeforeMute = -1;
    private float camTemp = 0f;
    private boolean camCharging = false, lowWarned = false;
    private long userVolUntil = 0;
    private static final String[] ROUTE_SHORT = {"HP", "KABEL", "BT", "USB"};
    private static final String[] ROUTE_LONG = {"speaker HP kamera", "speaker/headset kabel (AUX)", "speaker Bluetooth", "speaker USB"};

    private boolean keyboardOpen = false;
    private boolean fullscreen = false, controlsShown = true;
    private boolean detectOn = true, paraOn = true, soundOn = true, live = false, userStopped = true;
    private volatile boolean hasFrame = false;
    private volatile long lastFrameAt = 0;
    private final AtomicInteger frames = new AtomicInteger();
    private int retry = 0;
    private static final int LOG_SHOW = 14, LOG_MAX = 7200;

    private int dp(float n) { return Ui.dp(this, n); }

    // ---------- bangun layar ----------
    private boolean built = false;

    public void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            build();
            built = true;
        } catch (Throwable e) {
            showFatal(e);   // tampilkan penyebab di layar, jangan sampai aplikasi menutup sendiri
        }
    }

    /** Layar cadangan kalau Monitor gagal dibangun: menampilkan error lengkap supaya bisa disalin dan dikirim. */
    private void showFatal(Throwable e) {
        final String text = NwApp.describe(e, "MonitorActivity.onCreate");
        NwApp.saveError(this, text);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(20), dp(28), dp(20), dp(20));
        l.setBackground(Ui.pageBg());
        l.addView(Ui.text(this, "Monitor gagal dibuka", 22, Ui.TEXT, true));
        TextView sub = Ui.text(this, "Aplikasi tidak ditutup. Salin teks di bawah dan kirim ke Claude supaya langsung diperbaiki.", 12.5f, Ui.MUTED, false);
        sub.setPadding(0, dp(6), 0, dp(12));
        l.addView(sub);
        TextView t = Ui.text(this, text, 10.5f, Ui.TEXT, false);
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextIsSelectable(true);
        ScrollView sv = new ScrollView(this);
        sv.addView(t);
        l.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout copy = Ui.button(this, "Salin error", -1, Ui.CYAN, Ui.BLUE, 0xFF04101F);
        copy.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("error", text));
                Toast.makeText(MonitorActivity.this, "Error disalin.", Toast.LENGTH_SHORT).show();
            }
        });
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, dp(50));
        cp.topMargin = dp(12);
        l.addView(copy, cp);
        LinearLayout back = Ui.button(this, "Kembali ke Beranda", -1, 0xFF1B2540, 0xFF1B2540, Ui.TEXT);
        back.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { Ui.go(MonitorActivity.this, 0); } });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, dp(50));
        bp.topMargin = dp(10);
        l.addView(back, bp);
        setContentView(l);
    }

    private void build() {
        Ui.style(this);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC); // tombol volume HP = volume suara kamera
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        sp = getSharedPreferences("nw", MODE_PRIVATE);
        wifiLock = Ui.wifiLock(this, "nw-monitor");
        vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        aspect = sp.getInt("aspect", NwVideoView.FIT);

        outer = new FrameLayout(this);
        outer.setBackground(Ui.pageBg());
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(18), dp(20), dp(112));

        // judul
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.addView(Ui.text(this, "Monitor", 26, Ui.TEXT, true));
        TextView hs = Ui.text(this, "Pantau kamera rumah secara langsung", 12.5f, Ui.MUTED, false);
        hs.setPadding(0, dp(3), 0, 0);
        head.addView(hs);
        page.addView(head);
        page.addView(Ui.space(this, 16));

        // kartu video
        frame = new FrameLayout(this);
        frame.setBackgroundColor(0xFF050912);
        frame.setClipToOutline(true);
        final int radius = dp(26);
        frame.setOutlineProvider(new ViewOutlineProvider() {
            public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius); }
        });
        video = new NwVideoView(this);
        video.setBackgroundColor(0x00000000);
        frame.addView(video, new FrameLayout.LayoutParams(-1, -1));

        emptyState = new LinearLayout(this);
        emptyState.setOrientation(LinearLayout.VERTICAL);
        emptyState.setGravity(Gravity.CENTER);
        FrameLayout badge = new FrameLayout(this);
        badge.setBackground(Ui.shape(this, 0x1F2DD4FF, 0x552DD4FF, 34));
        badge.addView(new Ui.IconView(this, Ui.IconView.MON, Ui.CYAN), new FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER));
        emptyState.addView(badge, new LinearLayout.LayoutParams(dp(68), dp(68)));
        emptyTitle = Ui.text(this, "Belum ada siaran", 16.5f, Ui.TEXT, true);
        emptyTitle.setPadding(0, dp(14), 0, 0);
        emptyState.addView(emptyTitle);
        emptySub = Ui.text(this, "Masukkan IP dan PIN dari HP kamera,\nlalu tekan Hubungkan.", 12, Ui.MUTED, false);
        emptySub.setGravity(Gravity.CENTER);
        emptySub.setPadding(dp(24), dp(6), dp(24), 0);
        emptyState.addView(emptySub);
        frame.addView(emptyState, new FrameLayout.LayoutParams(-1, -1));

        border = new CornerMask(this, 0, 26, Ui.STROKE);
        frame.addView(border, new FrameLayout.LayoutParams(-1, -1));

        hud = new ParaHud(this);
        FrameLayout.LayoutParams hl = new FrameLayout.LayoutParams(dp(176), dp(128), Gravity.TOP | Gravity.START);
        hl.setMargins(dp(14), dp(98), 0, 0);
        frame.addView(hud, hl);

        liveChip = Ui.chip(this, "OFFLINE", Ui.MUTED);
        irChip = Ui.chip(this, "IR", 0xFFD16BFF);
        irChip.setBackground(Ui.shape(this, 0xB30A1322, 0x88D16BFF, 16));
        irChip.setVisibility(View.GONE);
        statusCol = new LinearLayout(this);
        statusCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout chipRow = new LinearLayout(this);
        chipRow.setGravity(Gravity.CENTER_VERTICAL);
        chipRow.addView(liveChip);
        LinearLayout.LayoutParams irLp = new LinearLayout.LayoutParams(-2, -2);
        irLp.leftMargin = dp(6);
        chipRow.addView(irChip, irLp);
        statusCol.addView(chipRow);

        // baris kecil di bawah LIVE: baterai HP kamera + volume speaker HP kamera
        LinearLayout pillRow = new LinearLayout(this);
        pillRow.setGravity(Gravity.CENTER_VERTICAL);
        battPill = makePill();
        battView = new BatteryView(this);
        battPill.addView(battView, new LinearLayout.LayoutParams(dp(24), dp(12)));
        battText = Ui.text(this, "--", 11.5f, Ui.MUTED, true);
        battText.setPadding(dp(7), 0, 0, 0);
        battPill.addView(battText);
        pillRow.addView(battPill);
        spkPill = makePill();
        spkIcon = new Ui.IconView(this, Ui.IconView.SPEAKER, Color.WHITE);
        spkPill.addView(spkIcon, new LinearLayout.LayoutParams(dp(15), dp(15)));
        spkText = Ui.text(this, "--", 11.5f, Ui.MUTED, true);
        spkText.setPadding(dp(6), 0, 0, 0);
        spkPill.addView(spkText);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(-2, -2);
        spLp.leftMargin = dp(8);
        pillRow.addView(spkPill, spLp);
        LinearLayout.LayoutParams prLp = new LinearLayout.LayoutParams(-2, -2);
        prLp.topMargin = dp(8);
        statusCol.addView(pillRow, prLp);
        FrameLayout.LayoutParams scLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        scLp.setMargins(dp(14), dp(14), 0, 0);
        frame.addView(statusCol, scLp);
        styleChip(liveChip, "OFFLINE", Ui.MUTED);

        topRow = new FrameLayout(this);
        LinearLayout tr = new LinearLayout(this);
        aspectBtn = Ui.roundButton(this, Ui.IconView.ASPECT, 40, 20);
        soundBtn = Ui.roundButton(this, Ui.IconView.SOUND, 40, 20);
        fullBtn = Ui.roundButton(this, Ui.IconView.FULL, 40, 20);
        Ui.styleToggle(this, soundBtn, true, Ui.CYAN, false);
        Ui.styleToggle(this, aspectBtn, aspect == NwVideoView.FILL, Ui.CYAN, false);
        video.setScaleMode(aspect);
        tr.addView(aspectBtn);
        LinearLayout.LayoutParams sg = (LinearLayout.LayoutParams) soundBtn.getLayoutParams();
        sg.leftMargin = dp(8);
        tr.addView(soundBtn, sg);
        LinearLayout.LayoutParams gp = (LinearLayout.LayoutParams) fullBtn.getLayoutParams();
        gp.leftMargin = dp(8);
        tr.addView(fullBtn, gp);
        topRow.addView(tr, new FrameLayout.LayoutParams(-2, -2));
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        tlp.setMargins(0, dp(10), dp(10), 0);
        frame.addView(topRow, tlp);
        recBadge = Ui.text(this, "", 13, Color.WHITE, true);
        recBadge.setPadding(dp(12), dp(7), dp(12), dp(7));
        recBadge.setBackground(Ui.shape(this, 0xE6C81E3A, 0x66FFFFFF, 30));
        recBadge.setVisibility(View.GONE);
        FrameLayout.LayoutParams rb = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        rb.topMargin = dp(62);
        frame.addView(recBadge, rb);

        // panel volume remote: muncul saat ikon speaker ditekan, mengatur volume HP kamera secara real-time
        volPanel = new LinearLayout(this);
        volPanel.setOrientation(LinearLayout.VERTICAL);
        volPanel.setGravity(Gravity.CENTER_HORIZONTAL);
        volPanel.setPadding(dp(5), dp(10), dp(5), dp(8));
        volPanel.setBackground(Ui.shape(this, 0xD90A1322, 0x55FFFFFF, 26));
        volPanel.setClickable(true);
        volPanel.setVisibility(View.GONE);
        volPct = Ui.text(this, "--", 11.5f, Color.WHITE, true);
        volPct.setGravity(Gravity.CENTER);
        volPanel.addView(volPct);
        volSlider = new VolumeSlider(this);
        LinearLayout.LayoutParams vsLp = new LinearLayout.LayoutParams(dp(46), dp(130));
        vsLp.topMargin = dp(6);
        volPanel.addView(volSlider, vsLp);
        volMuteBtn = Ui.roundButton(this, Ui.IconView.SPEAKER, 38, 19);
        LinearLayout.LayoutParams vmLp = (LinearLayout.LayoutParams) volMuteBtn.getLayoutParams();
        vmLp.topMargin = dp(6);
        volPanel.addView(volMuteBtn, vmLp);
        routeText = Ui.text(this, "HP", 8.5f, Ui.MUTED, true);
        routeText.setGravity(Gravity.CENTER);
        routeText.setPadding(0, dp(5), 0, 0);
        volPanel.addView(routeText);
        FrameLayout.LayoutParams vpLp = new FrameLayout.LayoutParams(dp(58), -2, Gravity.END | Gravity.CENTER_VERTICAL);
        vpLp.setMargins(0, 0, dp(12), 0);
        frame.addView(volPanel, vpLp);

        bottomRow = new LinearLayout(this);
        bottomRow.setGravity(Gravity.CENTER_VERTICAL);
        detectBtn = Ui.roundButton(this, Ui.IconView.TARGET, 52, 24);
        Ui.styleToggle(this, detectBtn, true, Ui.GREEN, false);
        bottomRow.addView(detectBtn);
        paraBtn = Ui.roundButton(this, Ui.IconView.WAVE, 52, 24);
        Ui.styleToggle(this, paraBtn, true, 0xFFD16BFF, false);
        LinearLayout.LayoutParams pbp = (LinearLayout.LayoutParams) paraBtn.getLayoutParams();
        pbp.leftMargin = dp(10);
        bottomRow.addView(paraBtn, pbp);
        qualBtn = Ui.roundButton(this, Ui.IconView.TOOL, 52, 24);
        Ui.styleToggle(this, qualBtn, true, Ui.AMBER, false);
        LinearLayout.LayoutParams qbp = (LinearLayout.LayoutParams) qualBtn.getLayoutParams();
        qbp.leftMargin = dp(10);
        bottomRow.addView(qualBtn, qbp);
        qualBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                quality = (quality + 1) % 3;
                if (client != null) client.sendQuality(quality);
                Toast.makeText(MonitorActivity.this, "Kualitas video: " + new String[]{"Hemat", "Seimbang", "Tajam"}[quality], Toast.LENGTH_SHORT).show();
            }
        });
        talkBtn = Ui.button(this, "Tahan untuk bicara", Ui.IconView.MIC, Ui.CYAN, Ui.BLUE, 0xFF04101F);
        LinearLayout.LayoutParams tkp = new LinearLayout.LayoutParams(0, dp(52), 1f);
        tkp.leftMargin = dp(10);
        bottomRow.addView(talkBtn, tkp);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        blp.setMargins(dp(12), 0, dp(12), dp(12));
        frame.addView(bottomRow, blp);

        int w = getResources().getDisplayMetrics().widthPixels - dp(40);
        frameLp = new LinearLayout.LayoutParams(-1, (int) (w * 1.1f));
        page.addView(frame, frameLp);
        frameIndex = page.indexOfChild(frame);

        // kartu EMF LOG
        page.addView(Ui.space(this, 22));
        page.addView(Ui.label(this, "EMF LOG", Ui.MUTED));
        page.addView(Ui.space(this, 10));
        LinearLayout logCard = Ui.card(this, 16);
        logInfo = Ui.text(this, "EMF + SUARA (EVP)  •  EMF + CAHAYA (ORB)  •  per detik", 11, Ui.MUTED, false);
        logCard.addView(logInfo);
        logText = Ui.text(this, "Belum ada data. Hubungkan ke kamera.", 11, Ui.TEXT, false);
        logText.setTypeface(Typeface.MONOSPACE);
        logText.setPadding(0, dp(10), 0, 0);
        logCard.addView(logText);
        invInfo = Ui.text(this, "Investigasi: belum dimulai. Ukur kondisi normal (baseline) dulu, lalu investigasi.", 11.5f, Ui.MUTED, false);
        invInfo.setPadding(0, dp(14), 0, 0);
        logCard.addView(invInfo);
        invBtn = Ui.button(this, "Mulai baseline", -1, 0xFFD16BFF, Ui.BLUE, Color.WHITE);
        LinearLayout.LayoutParams ibp = new LinearLayout.LayoutParams(-1, dp(46));
        ibp.topMargin = dp(10);
        logCard.addView(invBtn, ibp);
        invBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { onInvClick(); } });
        LinearLayout lrow = new LinearLayout(this);
        LinearLayout saveBtn = Ui.button(this, "Simpan CSV", -1, Ui.CYAN, Ui.BLUE, 0xFF04101F);
        LinearLayout clearBtn = Ui.button(this, "Hapus", -1, 0xFF1B2540, 0xFF1B2540, Ui.TEXT);
        lrow.addView(saveBtn, new LinearLayout.LayoutParams(0, dp(44), 1f));
        LinearLayout.LayoutParams cbp = new LinearLayout.LayoutParams(0, dp(44), 0.6f);
        cbp.leftMargin = dp(10);
        lrow.addView(clearBtn, cbp);
        LinearLayout.LayoutParams lrp = new LinearLayout.LayoutParams(-1, -2);
        lrp.topMargin = dp(14);
        logCard.addView(lrow, lrp);
        page.addView(logCard);
        saveBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { saveLog(); } });
        clearBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { rows.clear(); lastLogSec = -1; renderLog(); }
        });

        // kartu koneksi
        page.addView(Ui.space(this, 22));
        page.addView(Ui.label(this, "KONEKSI", Ui.MUTED));
        page.addView(Ui.space(this, 10));
        LinearLayout cc = Ui.card(this, 16);
        LinearLayout sr = new LinearLayout(this);
        sr.setGravity(Gravity.CENTER_VERTICAL);
        statusDot = new View(this);
        sr.addView(statusDot, new LinearLayout.LayoutParams(dp(10), dp(10)));
        statusText = Ui.text(this, "Belum terhubung", 13.5f, Ui.MUTED, true);
        statusText.setPadding(dp(10), 0, 0, 0);
        sr.addView(statusText);
        cc.addView(sr);

        ipField = Ui.field(this, Ui.IconView.WIFI, "IP kamera, contoh 192.168.1.5", sp.getString("ip", ""), Ui.NUMBER_DECIMAL);
        pinField = Ui.field(this, Ui.IconView.LOCK, "PIN dari HP kamera", sp.getString("pin", ""), InputType.TYPE_CLASS_NUMBER);
        // Alamat IP butuh 3 titik: NUMBER_DECIMAL hanya mengizinkan satu. Pakai keypad angka + filter "0-9" dan ".".
        ipField.edit.setKeyListener(DigitsKeyListener.getInstance("0123456789."));
        ipField.edit.setRawInputType(InputType.TYPE_CLASS_PHONE);
        ipField.edit.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        pinField.edit.setImeOptions(EditorInfo.IME_ACTION_DONE);
        pinField.edit.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent e) {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                    imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
                    v.clearFocus();
                    return true;
                }
                return false;
            }
        });
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-1, dp(54));
        fp.topMargin = dp(12);
        cc.addView(ipField.view, fp);
        LinearLayout.LayoutParams fp2 = new LinearLayout.LayoutParams(-1, dp(54));
        fp2.topMargin = dp(10);
        cc.addView(pinField.view, fp2);

        LinearLayout bleSearch = Ui.button(this, "Cari HP kamera lewat Bluetooth", Ui.IconView.WIFI, 0xFF132038, 0xFF132038, Ui.TEXT);
        bleSearch.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { searchBle(); } });
        LinearLayout.LayoutParams bsp = new LinearLayout.LayoutParams(-1, dp(48));
        bsp.topMargin = dp(10);
        cc.addView(bleSearch, bsp);

        connectBtn = Ui.button(this, "Hubungkan", Ui.IconView.BOLT, Ui.CYAN, Ui.BLUE, 0xFF04101F);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, dp(54));
        cp.topMargin = dp(14);
        cc.addView(connectBtn, cp);
        page.addView(cc);
        setStatus("Belum terhubung", Ui.MUTED);

        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(page);
        outer.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        navView = Ui.navBar(this, 2);
        outer.addView(navView, Ui.navParams(this));
        setContentView(outer);
        Ui.reveal(head, frame, cc);
        outer.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            public void onGlobalLayout() {
                if (fullscreen) return;
                int full = getResources().getDisplayMetrics().heightPixels;
                boolean keyboard = outer.getHeight() < full * 0.8f;
                if (keyboard != keyboardOpen) {
                    keyboardOpen = keyboard;
                    navView.setVisibility(keyboard ? View.GONE : View.VISIBLE);
                    if (keyboard) scroll.post(new Runnable() { public void run() { scroll.fullScroll(View.FOCUS_DOWN); } });
                }
            }
        });

        connectBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { if (client != null) disconnect(); else connect(); }
        });
        fullBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { setFullscreen(!fullscreen); }
        });
        aspectBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                aspect = aspect == NwVideoView.FIT ? NwVideoView.FILL : NwVideoView.FIT;
                sp.edit().putInt("aspect", aspect).apply();
                video.setScaleMode(aspect);
                Ui.styleToggle(MonitorActivity.this, aspectBtn, aspect == NwVideoView.FILL, Ui.CYAN, false);
                Toast.makeText(MonitorActivity.this, aspect == NwVideoView.FILL ? "Isi layar penuh (tepi terpotong)" : "Pas layar (gambar utuh)", Toast.LENGTH_SHORT).show();
                kickHide();
            }
        });
        paraBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                paraOn = !paraOn;
                Ui.styleToggle(MonitorActivity.this, paraBtn, paraOn, 0xFFD16BFF, false);
                hud.setVisibility(paraOn ? View.VISIBLE : View.GONE);
                video.setShowOrbs(paraOn);
                if (client != null) client.sendPara(paraOn);
                Toast.makeText(MonitorActivity.this, paraOn ? "EMF · EVP · ORB aktif" : "EMF · EVP · ORB mati", Toast.LENGTH_SHORT).show();
                kickHide();
            }
        });
        soundBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                soundOn = !soundOn;
                Ui.styleToggle(MonitorActivity.this, soundBtn, soundOn, Ui.CYAN, !soundOn);
                if (client != null) client.setListen(soundOn);
                kickHide();
            }
        });
        detectBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                detectOn = !detectOn;
                Ui.styleToggle(MonitorActivity.this, detectBtn, detectOn, Ui.GREEN, false);
                video.setShowBoxes(detectOn);
                if (client != null) client.sendDetect(detectOn);
                Toast.makeText(MonitorActivity.this, detectOn ? "Deteksi gerakan aktif" : "Deteksi gerakan mati", Toast.LENGTH_SHORT).show();
                kickHide();
            }
        });
        spkPill.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (volPanel.getVisibility() == View.VISIBLE) { volPanel.setVisibility(View.GONE); ui.removeCallbacks(volHide); return; }
                if (client == null || !live) { Toast.makeText(MonitorActivity.this, "Hubungkan ke kamera dulu.", Toast.LENGTH_SHORT).show(); return; }
                volPanel.setVisibility(View.VISIBLE);
                kickVolHide();
            }
        });
        battPill.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (camBatt < 0) { Toast.makeText(MonitorActivity.this, "Baterai HP kamera belum terbaca.", Toast.LENGTH_SHORT).show(); return; }
                String t = "Baterai HP kamera " + camBatt + "%" + (camCharging ? ", sedang mengisi" : ", memakai baterai");
                if (camTemp > 0) t += String.format(java.util.Locale.US, ", suhu %.1f°C", camTemp);
                Toast.makeText(MonitorActivity.this, t, Toast.LENGTH_LONG).show();
                kickHide();
            }
        });
        volSlider.setListener(new VolumeSlider.Listener() {
            public void onLevel(int level) { onUserVolume(level); }
        });
        volMuteBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                int cur = volSlider.getLevel();
                if (cur > 0) { volBeforeMute = cur; volSlider.setLevel(0); onUserVolume(0); }
                else {
                    int back = volBeforeMute > 0 ? volBeforeMute : Math.max(1, camVolMax / 2);
                    volSlider.setLevel(back);
                    onUserVolume(back);
                }
            }
        });
        talkBtn.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent e) {
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90).start();
                    beginTalk();
                } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
                    endTalk();
                }
                return true;
            }
        });
        video.setOnTapListener(new Runnable() {
            public void run() { if (fullscreen) showControls(!controlsShown); }
        });
        updateBattUi();
        updateVolUi();
        ui.post(ticker);
    }

    // ---------- status HP kamera: baterai + volume ----------
    private LinearLayout makePill() {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setPadding(dp(10), dp(6), dp(12), dp(6));
        l.setBackground(Ui.shape(this, 0xB30A1322, 0x40FFFFFF, 16));
        l.setClickable(true);
        Ui.press(l);
        return l;
    }

    private final Runnable volHide = new Runnable() {
        public void run() { if (volPanel != null) volPanel.setVisibility(View.GONE); }
    };

    private void kickVolHide() {
        ui.removeCallbacks(volHide);
        ui.postDelayed(volHide, 5000);
        kickHide();
    }

    /** Pengguna menggeser volume: kirim ke HP kamera saat itu juga. Tiap tingkat = satu paket kecil, jadi terasa langsung. */
    private void onUserVolume(int level) {
        if (client == null || !live) return;
        userVolUntil = System.currentTimeMillis() + 1500;   // abaikan laporan lama dari kamera saat sedang digeser
        camVol = level;
        client.sendVolume(level);
        updateVolUi();
        kickVolHide();
    }

    private void updateVolUi() {
        int pct = camVolMax > 0 ? camVol * 100 / camVolMax : 0;
        boolean on = live && client != null;
        boolean mute = on && camVol == 0;
        spkText.setText(on ? pct + "%" : "--");
        spkText.setTextColor(!on ? Ui.MUTED : mute ? Ui.RED : Color.WHITE);
        spkIcon.set(!on ? Ui.MUTED : mute ? Ui.RED : Color.WHITE, mute);
        volPct.setText(on ? pct + "%" : "--");
        volSlider.setActive(on);
        Ui.styleToggle(this, volMuteBtn, on && camVol > 0, Ui.CYAN, mute);
        routeText.setText(ROUTE_SHORT[Math.max(0, Math.min(3, camRoute))]);
    }

    private void updateBattUi() {
        battView.set(camBatt, camCharging);
        battText.setText(camBatt < 0 ? "--" : camBatt + "%");
        battText.setTextColor(camBatt < 0 ? Ui.MUTED : BatteryView.colorFor(camBatt, camCharging));
    }

    private void resetCamStatus() {
        camBatt = -1; camCharging = false; camVol = 0; camTemp = 0f; camRoute = 0; lowWarned = false;
        if (volPanel == null) return;
        volPanel.setVisibility(View.GONE);
        irChip.setVisibility(View.GONE);
        updateBattUi();
        updateVolUi();
    }

    /** Data baterai dan volume dari HP kamera (thread jaringan). */
    private TextView recBadge;
    private final Runnable hideRec = new Runnable() { public void run() { recBadge.setVisibility(View.GONE); } };

    public void onRec(final int sec) {
        ui.post(new Runnable() { public void run() {
            ui.removeCallbacks(hideRec);
            if (sec == 0) { hideRec.run(); return; }
            recBadge.setText("\u25CF KAMERA MEREKAM " + NwRec.time(sec - 1));
            recBadge.setVisibility(View.VISIBLE);
            ui.postDelayed(hideRec, 7000);
        } });
    }

    public void onStatus(final int batt, final boolean charging, final int vol, final int volMax, final float tempC, final int route) {
        ui.post(new Runnable() {
            public void run() {
                camBatt = batt; camCharging = charging; camTemp = tempC; camRoute = route;
                camVolMax = Math.max(1, volMax);
                volSlider.setMax(camVolMax);
                if (!volSlider.isDragging() && System.currentTimeMillis() > userVolUntil) {
                    camVol = vol;
                    volSlider.setLevel(vol);
                }
                updateBattUi();
                updateVolUi();
                if (camBatt >= 0 && camBatt <= 15 && !camCharging) {
                    if (!lowWarned) {
                        lowWarned = true;
                        buzz(true);
                        Toast.makeText(MonitorActivity.this, "Baterai HP kamera tinggal " + camBatt + "%. Colokkan charger.", Toast.LENGTH_LONG).show();
                    }
                } else if (camBatt > 20 || camCharging) {
                    lowWarned = false;
                }
            }
        });
    }

    // ---------- gaya kecil ----------
    private void styleChip(TextView t, String s, int color) {
        t.setText(s);
        t.setTextColor(color);
        t.setBackground(Ui.shape(this, 0xB30A1322, (color & 0x00FFFFFF) | 0x88000000, 16));
    }

    private void setStatus(String s, int color) {
        statusText.setText(s);
        statusText.setTextColor(color);
        statusDot.setBackground(Ui.shape(this, color, 0, 5));
    }

    private void showEmpty(String title, String sub) {
        emptyTitle.setText(title);
        emptySub.setText(sub);
        emptyState.setVisibility(View.VISIBLE);
    }

    private void styleConnect(boolean connected) {
        Ui.setButtonLabel(connectBtn, connected ? "Putuskan" : "Hubungkan");
        connectBtn.setBackground(connected ? Ui.grad(this, Ui.RED, 0xFFFF7A59, 28, GradientDrawable.Orientation.LEFT_RIGHT)
                                           : Ui.grad(this, Ui.CYAN, Ui.BLUE, 28, GradientDrawable.Orientation.LEFT_RIGHT));
        View t = connectBtn.findViewWithTag("label");
        if (t instanceof TextView) ((TextView) t).setTextColor(connected ? Color.WHITE : 0xFF04101F);
    }

    private void styleTalk(boolean on) {
        Ui.setButtonLabel(talkBtn, on ? "Berbicara…" : "Tahan untuk bicara");
        talkBtn.setBackground(on ? Ui.grad(this, Ui.RED, 0xFFFF7A59, 28, GradientDrawable.Orientation.LEFT_RIGHT)
                                 : Ui.grad(this, Ui.CYAN, Ui.BLUE, 28, GradientDrawable.Orientation.LEFT_RIGHT));
        View t = talkBtn.findViewWithTag("label");
        if (t instanceof TextView) ((TextView) t).setTextColor(on ? Color.WHITE : 0xFF04101F);
    }

    // ---------- cari HP kamera lewat Bluetooth LE (hanya menemukan alamat; video tetap lewat Wi-Fi) ----------
    private void searchBle() {
        if (!Perms.ensureBle(this, true, false)) return;   // lanjut di onRequestPermissionsResult
        doSearchBle();
    }

    private void doSearchBle() {
        final List<String> labels = new ArrayList<String>();
        final List<android.bluetooth.BluetoothDevice> devs = new ArrayList<android.bluetooth.BluetoothDevice>();
        final android.widget.ArrayAdapter<String> ad = new android.widget.ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, labels);
        final android.widget.ListView lv = new android.widget.ListView(this);
        lv.setAdapter(ad);
        final AlertDialog dlg = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Mencari HP kamera…")
                .setMessage("Di HP kamera: buka Camera Mode lalu nyalakan Bluetooth pairing.")
                .setView(lv)
                .setNegativeButton("Tutup", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { if (finder != null) finder.stop(); }
                }).create();
        dlg.show();
        if (finder != null) finder.stop();
        finder = new BleKit.Finder(this, BleKit.PHONE_SERVICE, 15000);
        finder.start(new BleKit.FindListener() {
            public void onFound(String name, String address, int rssi, android.bluetooth.BluetoothDevice device) {
                labels.add(name + "  (" + rssi + " dBm)");
                devs.add(device);
                ad.notifyDataSetChanged();
                dlg.setTitle("Ditemukan " + devs.size() + " perangkat");
            }
            public void onFinished(String message) {
                if (message != null) { Toast.makeText(MonitorActivity.this, message, Toast.LENGTH_LONG).show(); dlg.dismiss(); }
                else if (devs.isEmpty()) dlg.setTitle("Tidak ada HP kamera ditemukan");
            }
        });
        lv.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            public void onItemClick(android.widget.AdapterView<?> p, View v, int pos, long id) {
                if (finder != null) finder.stop();
                dlg.dismiss();
                Toast.makeText(MonitorActivity.this, "Membaca alamat HP kamera…", Toast.LENGTH_SHORT).show();
                BleKit.readText(MonitorActivity.this, devs.get(pos), BleKit.PHONE_SERVICE, BleKit.PHONE_INFO, new BleKit.ReadListener() {
                    public void onResult(String value, String error) {
                        if (error != null) { Toast.makeText(MonitorActivity.this, error, Toast.LENGTH_LONG).show(); return; }
                        String[] f = value.split("\\|");
                        if (f.length < 3 || !f[0].equals("NW1") || !f[1].matches("[0-9.]{7,15}")) {
                            Toast.makeText(MonitorActivity.this, "Data perangkat tidak dikenali.", Toast.LENGTH_LONG).show();
                            return;
                        }
                        ipField.edit.setText(f[1]);
                        Toast.makeText(MonitorActivity.this, "IP terisi. Masukkan PIN yang tampil di HP kamera.", Toast.LENGTH_LONG).show();
                        pinField.edit.requestFocus();
                    }
                });
            }
        });
    }

    // ---------- koneksi ----------
    private void connect() {
        String ip = ipField.edit.getText().toString().trim();
        String pin = pinField.edit.getText().toString().trim();
        if (ip.length() == 0 || pin.length() == 0) { Toast.makeText(this, "Isi IP dan PIN kamera dulu.", Toast.LENGTH_SHORT).show(); return; }
        getSharedPreferences("nw", MODE_PRIVATE).edit().putString("ip", ip).putString("pin", pin).apply();
        userStopped = false;
        retry = 0;
        startClient(ip, pin);
    }

    private void startClient(String ip, String pin) {
        if (client != null) client.close();
        client = new StreamClient(ip, pin, this);
        client.setListen(soundOn);
        client.sendPara(paraOn);
        styleConnect(true);
        client.connect();
    }

    private void disconnect() {
        userStopped = true;
        if (client != null) { client.close(); client = null; }
        live = false; hasFrame = false;
        resetCamStatus();
        video.clearFrame();
        styleConnect(false);
        setStatus("Belum terhubung", Ui.MUTED);
        showEmpty("Belum ada siaran", "Masukkan IP dan PIN dari HP kamera,\nlalu tekan Hubungkan.");
    }

    public void onState(final int st, final String msg) {
        ui.post(new Runnable() {
            public void run() {
                if (st == StreamClient.LIVE) {
                    live = true; retry = 0; lastFrameAt = System.currentTimeMillis();
                    setStatus(msg, Ui.GREEN);
                    showEmpty("Menunggu gambar…", "Terhubung. Siaran segera tampil.");
                    if (!detectOn && client != null) client.sendDetect(false);
                    if (quality != 1 && client != null) client.sendQuality(quality);
                } else if (st == StreamClient.CONNECTING) {
                    setStatus(msg, Ui.AMBER);
                    showEmpty("Menghubungkan…", "Mencari HP kamera di jaringan Wi-Fi.");
                } else if (st == StreamClient.FAILED) {
                    live = false; hasFrame = false;
                    resetCamStatus();
                    setStatus(msg, Ui.RED);
                    boolean wrongPin = msg.indexOf("PIN") >= 0;
                    showEmpty(wrongPin ? "PIN salah" : "Siaran terputus",
                            wrongPin ? "Periksa PIN di layar HP kamera." : "Mencoba menyambung ulang…");
                    if (!userStopped && !wrongPin && retry < 20) {
                        retry++;
                        ui.postDelayed(new Runnable() {
                            public void run() {
                                if (!userStopped) startClient(ipField.edit.getText().toString().trim(), pinField.edit.getText().toString().trim());
                            }
                        }, 2000);
                    } else {
                        client = null;
                        styleConnect(false);
                    }
                }
            }
        });
    }

    /** Dipanggil dari thread decoder. Langsung ke NwVideoView tanpa antre di thread UI, jadi tidak ada lag menumpuk. */
    public void onFrame(Bitmap bmp, int rot, float[] boxes, float[] orbs) {
        video.setFrame(bmp, rot, boxes, orbs);
        frames.incrementAndGet();
        lastFrameAt = System.currentTimeMillis();
        if (!hasFrame) {
            hasFrame = true;
            ui.post(new Runnable() { public void run() { emptyState.setVisibility(View.GONE); } });
        }
    }

    public void onPara(final ParaSample s) {
        ui.post(new Runnable() { public void run() { handlePara(s); } });
    }

    private void handlePara(ParaSample s) {
        hud.update(s);
        irChip.setVisibility(s.ir ? View.VISIBLE : View.GONE);
        inv.add(s);
        boolean event = s.flags != 0;
        if ((s.flags & ParaSample.F_ALARM) != 0) alarmMerah();
        long sec = s.t / 1000;
        if (event || sec != lastLogSec) {      // satu baris per detik, plus baris khusus tiap kejadian
            lastLogSec = sec;
            rows.add(s);
            if (rows.size() > LOG_MAX) rows.remove(0);
            renderLog();
        }
        if ((s.flags & (ParaSample.F_EMF | ParaSample.F_EVP | ParaSample.F_EMF_EVP)) != 0) buzz(s.isCombo());
    }

    /** Alarm merah: layar video berbingkai merah + bunyi keras 1,5 detik. */
    private void alarmMerah() {
        video.alarm();
        buzz(true);
        try {
            final android.media.ToneGenerator tg = new android.media.ToneGenerator(android.media.AudioManager.STREAM_ALARM, 100);
            tg.startTone(android.media.ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 1500);
            ui.postDelayed(new Runnable() { public void run() { tg.release(); } }, 1700);
        } catch (RuntimeException ignored) { }
    }

    private void renderLog() {
        int n = rows.size();
        if (n == 0) {
            logText.setText("Belum ada data. Hubungkan ke kamera.");
            return;
        }
        SpannableStringBuilder sb = new SpannableStringBuilder();
        for (int i = n - 1; i >= 0 && i >= n - LOG_SHOW; i--) {
            ParaSample r = rows.get(i);
            if (sb.length() > 0) sb.append('\n');
            int start = sb.length();
            sb.append(r.line());
            if (r.flags != 0) sb.setSpan(new ForegroundColorSpan(r.eventColor()), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        logText.setText(sb);
        logInfo.setText(n + " baris  •  EMF + SUARA (EVP)  •  EMF + CAHAYA (ORB)");
    }

    private void onInvClick() {
        int ph = inv.phase();
        if (ph == Investigator.IDLE) {
            if (client == null || !live) { Toast.makeText(this, "Hubungkan ke kamera dulu.", Toast.LENGTH_SHORT).show(); return; }
            final boolean[] ck = new boolean[Investigator.CHECKLIST.length];
            new AlertDialog.Builder(this)
                .setTitle("Persiapan sebelum baseline")
                .setMultiChoiceItems(Investigator.CHECKLIST, ck, new DialogInterface.OnMultiChoiceClickListener() {
                    public void onClick(DialogInterface d, int which, boolean checked) { ck[which] = checked; }
                })
                .setPositiveButton("Mulai baseline", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { inv.startBaseline(ck); updateInv(); }
                })
                .setNegativeButton("Batal", null)
                .show();
        } else if (ph == Investigator.BASELINE) {
            long m = inv.elapsedMs() / 60000;
            if (m < 60) Toast.makeText(this, "Baseline baru " + m + " menit. Disarankan 60 menit atau lebih.", Toast.LENGTH_LONG).show();
            inv.startInvestigation();
            updateInv();
        } else {
            inv.finish();
            String p = inv.save(this);
            Toast.makeText(this, p.length() > 0 ? "Laporan tersimpan: " + p : "Gagal menyimpan laporan.", Toast.LENGTH_LONG).show();
            updateInv();
        }
    }

    private void updateInv() {
        int ph = inv.phase();
        if (ph == Investigator.IDLE) {
            invInfo.setText("Investigasi: belum dimulai. Ukur kondisi normal (baseline) dulu, lalu investigasi.");
            Ui.setButtonLabel(invBtn, "Mulai baseline");
        } else {
            long s = inv.elapsedMs() / 1000;
            String t = String.format(java.util.Locale.US, "%02d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60);
            invInfo.setText((ph == Investigator.BASELINE ? "BASELINE berjalan " : "INVESTIGASI berjalan ") + t + "  •  " + inv.eventCount() + " kejadian");
            Ui.setButtonLabel(invBtn, ph == Investigator.BASELINE ? "Selesai baseline, mulai investigasi" : "Selesai & simpan laporan");
        }
    }

    private void saveLog() {
        if (rows.isEmpty()) { Toast.makeText(this, "Belum ada data untuk disimpan.", Toast.LENGTH_SHORT).show(); return; }
        ParaLog log = new ParaLog(this, "NIGHTWATCH_EMFLOG_MONITOR_");
        for (int i = 0; i < rows.size(); i++) log.add(rows.get(i));
        log.close();
        String p = log.path();
        Toast.makeText(this, p.length() > 0 ? "Tersimpan: " + p : "Gagal menyimpan log.", Toast.LENGTH_LONG).show();
    }

    private void buzz(boolean strong) {
        try {
            if (vibrator == null) return;
            if (strong) vibrator.vibrate(new long[]{0, 140, 90, 140}, -1);
            else vibrator.vibrate(60);
        } catch (Exception ignored) { }
    }

    private final Runnable ticker = new Runnable() {
        public void run() {
            long now = System.currentTimeMillis();
            if (live && now - lastFrameAt > 3000) styleChip(liveChip, "● SINYAL PUTUS", Ui.RED);
            else if (live) styleChip(liveChip, "● LIVE  " + frames.get() + " FPS", Ui.GREEN);
            else styleChip(liveChip, "OFFLINE", Ui.MUTED);
            frames.set(0);
            updateInv();
            ui.postDelayed(this, 1000);
        }
    };

    // ---------- walkie-talkie ----------
    private void beginTalk() {
        if (client == null || !live) { Toast.makeText(this, "Hubungkan ke kamera dulu.", Toast.LENGTH_SHORT).show(); return; }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO);
            return;
        }
        if (client.startTalk()) {
            styleTalk(true);
            talkBtn.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            ui.removeCallbacks(hideRunnable);
        }
    }

    private void endTalk() {
        if (client != null) client.stopTalk();
        styleTalk(false);
        kickHide();
    }

    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == Perms.REQ_BLE) {
            if (Perms.allGranted(res)) doSearchBle();
            else Toast.makeText(this, "Izin Bluetooth diperlukan untuk mencari HP kamera.", Toast.LENGTH_LONG).show();
            return;
        }
        if (code == REQ_AUDIO) {
            boolean ok = res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED;
            Toast.makeText(this, ok ? "Izin mikrofon aktif. Tahan tombol untuk bicara." : "Izin mikrofon diperlukan untuk bicara.", Toast.LENGTH_LONG).show();
        }
    }

    // ---------- layar penuh (miring seperti YouTube) ----------
    private final Runnable hideRunnable = new Runnable() {
        public void run() { if (fullscreen) showControls(false); }
    };

    private void kickHide() {
        ui.removeCallbacks(hideRunnable);
        if (fullscreen) { showControls(true); ui.postDelayed(hideRunnable, 4000); }
    }

    private void showControls(boolean show) {
        controlsShown = show;
        final View[] vs = {statusCol, topRow, bottomRow};
        if (!show) volPanel.setVisibility(View.GONE);
        for (int i = 0; i < vs.length; i++) {
            final View v = vs[i];
            if (show) {
                v.setVisibility(View.VISIBLE);
                v.animate().alpha(1f).setDuration(200).start();
            } else {
                v.animate().alpha(0f).setDuration(220).withEndAction(new Runnable() {
                    public void run() { if (!controlsShown) v.setVisibility(View.GONE); }
                }).start();
            }
        }
        if (show && fullscreen) { ui.removeCallbacks(hideRunnable); ui.postDelayed(hideRunnable, 4000); }
    }

    private void setFullscreen(final boolean on) {
        if (on == fullscreen) return;
        fullscreen = on;
        frame.animate().cancel();
        frame.animate().alpha(0f).setDuration(90).withEndAction(new Runnable() {
            public void run() {
                applyFullscreen(on);
                frame.animate().alpha(1f).setDuration(240).start();
            }
        }).start();
    }

    /**
     * Mode imersif sejati: sembunyikan status bar + tombol navigasi dan gambar sampai ke tepi layar,
     * termasuk area poni/notch (inilah yang dulu bikin tampilan terpotong di sisi layar).
     */
    private void applyImmersive(boolean on) {
        View dv = getWindow().getDecorView();
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        if (on) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            dv.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT;
            dv.setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        }
        getWindow().setAttributes(lp);
    }

    private void applyFullscreen(boolean on) {
        applyImmersive(on);
        if (on) {
            page.removeView(frame);
            scroll.setVisibility(View.GONE);
            navView.setVisibility(View.GONE);
            outer.addView(frame, new FrameLayout.LayoutParams(-1, -1));
            frame.setClipToOutline(false);
            border.setVisibility(View.GONE);
            FrameLayout.LayoutParams b = (FrameLayout.LayoutParams) bottomRow.getLayoutParams();
            b.width = dp(380); b.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL; b.bottomMargin = dp(18);
            bottomRow.setLayoutParams(b);
        } else {
            ui.removeCallbacks(hideRunnable);
            showControls(true);
            outer.removeView(frame);
            scroll.setVisibility(View.VISIBLE);
            navView.setVisibility(keyboardOpen ? View.GONE : View.VISIBLE);
            page.addView(frame, frameIndex, frameLp);
            frame.setClipToOutline(true);
            border.setVisibility(View.VISIBLE);
            FrameLayout.LayoutParams b = (FrameLayout.LayoutParams) bottomRow.getLayoutParams();
            b.width = -1; b.gravity = Gravity.BOTTOM; b.bottomMargin = dp(12);
            bottomRow.setLayoutParams(b);
        }
        video.setScaleMode(aspect);   // reset zoom/geser setiap pindah mode
        fullBtn.removeAllViews();
        fullBtn.addView(new Ui.IconView(this, on ? Ui.IconView.EXIT : Ui.IconView.FULL, Color.WHITE),
                new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
        setRequestedOrientation(on ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                   : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        if (on) ui.postDelayed(hideRunnable, 4000);
    }

    /** Sistem bisa mengembalikan bar saat fokus hilang (notifikasi, keyboard). Sembunyikan lagi. */
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && fullscreen) applyImmersive(true);
    }

    /** Setelah layar berputar, pastikan tetap imersif dan ukuran video dihitung ulang. */
    public void onConfigurationChanged(Configuration cfg) {
        super.onConfigurationChanged(cfg);
        if (fullscreen) {
            applyImmersive(true);
            outer.requestLayout();
            video.postInvalidateOnAnimation();
        }
    }

    public void onBackPressed() {
        if (fullscreen) setFullscreen(false); else super.onBackPressed();
    }

    protected void onPause() {
        super.onPause();
        if (built) endTalk();
    }

    protected void onDestroy() {
        if (finder != null) finder.stop();
        ui.removeCallbacksAndMessages(null);
        userStopped = true;
        if (client != null) client.close();
        Ui.unlock(wifiLock);
        super.onDestroy();
    }
}
