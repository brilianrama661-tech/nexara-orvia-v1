package com.nightwatch.app;

import android.util.Base64;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Klien RTSP sendiri (tanpa library): DESCRIBE / SETUP / PLAY lewat TCP (RTP diselipkan di koneksi RTSP).
 * Mendukung autentikasi Basic dan Digest, video H.264 (paket tunggal, STAP-A, FU-A), dan audio G.711 (PCMU/PCMA).
 * Tidak mendukung: H.265, MJPEG-RTP, AAC, RTSP over UDP, RTSPS. Kamera dengan codec itu: pakai stream H.264 di pengaturan kamera.
 * Username dan password hanya dipakai untuk header autentikasi dan tidak pernah dicatat ke log.
 * BELUM DIUJI pada kamera sungguhan.
 */
public class RtspClient {
    public static final int CONNECTING = 0, PLAYING = 1, ERROR = 2, AUTH_FAIL = 3;

    public interface Listener {
        void onState(int state, String message);                 // thread klien
        void onVideoInfo(int w, int h, String codec);            // thread klien
        void onVideo(byte[] annexB, int len, long ptsUs);        // thread klien, satu frame utuh (Annex-B)
        void onAudio(byte[] pcm16le, int len);                   // thread klien, 8 kHz mono
    }

    private static class AuthError extends IOException { AuthError() { super("auth"); } }

    private static class Resp {
        int code;
        final Map<String, String> h = new HashMap<String, String>();
        final List<String> authenticate = new ArrayList<String>();
        byte[] body = new byte[0];
    }

    private static class Track {
        String type = "", codec = "", control = "", fmtp = "";
        int pt = -1;
    }

    private final String host, path, user, pass;
    private final int port;
    private final String baseUrl;
    private final Listener l;
    private volatile boolean running;
    private Socket sock;
    private InputStream in;
    private OutputStream out;
    private int cseq = 1;
    private String session;
    private int sessionTimeout = 60;
    // autentikasi
    private String authMode = "";   // "", "basic", "digest"
    private String realm = "", nonce = "", opaque = "", qop = "";
    private int nc = 0;
    private final SecureRandom rnd = new SecureRandom();
    // video
    private int vch = 0, ach = 2, audioPt = -1;
    private boolean audioAlaw;
    private byte[] sps, pps;
    private boolean infoSent, fuActive, corrupt, needKey = true, auKey, auParams, haveSeq;
    private int lastSeq;
    private long auTs;
    private final ByteArrayOutputStream au = new ByteArrayOutputStream(128 * 1024);

    public RtspClient(String url, String user, String pass, Listener l) {
        String u = url.trim();
        String rest = u.startsWith("rtsp://") ? u.substring(7) : u;
        int slash = rest.indexOf('/');
        String auth = slash < 0 ? rest : rest.substring(0, slash);
        String p = slash < 0 ? "/" : rest.substring(slash);
        int at = auth.lastIndexOf('@');
        if (at >= 0) auth = auth.substring(at + 1);   // kredensial di dalam URL diabaikan, pakai kolom username/password
        int colon = auth.lastIndexOf(':');
        String h = auth; int po = 554;
        if (colon > 0 && auth.indexOf(']') < colon) {
            h = auth.substring(0, colon);
            try { po = Integer.parseInt(auth.substring(colon + 1)); } catch (Exception ignored) { }
        }
        this.host = h; this.port = po; this.path = p;
        this.baseUrl = "rtsp://" + h + ":" + po + p;
        this.user = user == null ? "" : user;
        this.pass = pass == null ? "" : pass;
        this.l = l;
    }

    public void start() {
        running = true;
        new Thread(new Runnable() { public void run() { run0(); } }, "nw-rtsp").start();
    }

    public void stop() {
        running = false;
        Socket s = sock;
        if (s != null) {
            try {
                if (session != null && out != null) {   // pamit ke kamera, supaya sesi tidak menggantung
                    String td = "TEARDOWN " + baseUrl + " RTSP/1.0\r\nCSeq: " + (cseq++) + "\r\nSession: " + session + "\r\n" + authHeader("TEARDOWN", baseUrl) + "\r\n";
                    synchronized (out) { out.write(td.getBytes("UTF-8")); out.flush(); }
                }
            } catch (Exception ignored) { }
            try { s.close(); } catch (Exception ignored) { }
        }
    }

    /** Uji cepat: hanya DESCRIBE. null = kamera menjawab dan stream tersedia, selain itu pesan kesalahan. */
    public static String probe(String url, String user, String pass) {
        final String[] err = {null};
        RtspClient c = new RtspClient(url, user, pass, null);
        try {
            c.running = true;
            c.open();
            Resp r = c.request("DESCRIBE", c.baseUrl, "Accept: application/sdp\r\n");
            if (r.code != 200) throw new IOException("Kamera menjawab RTSP " + r.code);
            String sdp = new String(r.body, "UTF-8");
            if (sdp.indexOf("m=video") < 0) throw new IOException("Kamera tidak menyediakan video.");
        } catch (AuthError e) {
            err[0] = "Username atau password ditolak kamera.";
        } catch (java.net.SocketTimeoutException e) {
            err[0] = "Kamera tidak merespons (waktu habis).";
        } catch (Exception e) {
            err[0] = e.getMessage() == null ? "Gagal terhubung." : e.getMessage();
        } finally {
            c.running = false;
            try { if (c.sock != null) c.sock.close(); } catch (Exception ignored) { }
        }
        return err[0];
    }

    private void state(int s, String m) { if (l != null) l.onState(s, m); }

    private void open() throws IOException {
        Socket s = new Socket();
        s.connect(new InetSocketAddress(host, port), 5000);
        s.setTcpNoDelay(true);
        s.setSoTimeout(5000);
        s.setReceiveBufferSize(512 * 1024);
        sock = s;
        in = new BufferedInputStream(s.getInputStream(), 128 * 1024);
        out = s.getOutputStream();
    }

    private void run0() {
        try {
            state(CONNECTING, "Menghubungkan ke kamera…");
            open();
            Resp d = request("DESCRIBE", baseUrl, "Accept: application/sdp\r\n");
            if (d.code != 200) throw new IOException("Kamera menjawab RTSP " + d.code + " pada DESCRIBE.");
            String sdp = new String(d.body, "UTF-8");
            String base = d.h.containsKey("content-base") ? d.h.get("content-base") : baseUrl;
            List<Track> tracks = parseSdp(sdp);
            Track video = null, audio = null;
            for (Track t : tracks) {
                if (t.type.equals("video") && video == null) video = t;
                if (t.type.equals("audio") && audio == null && (t.pt == 0 || t.pt == 8 || t.codec.equalsIgnoreCase("PCMU") || t.codec.equalsIgnoreCase("PCMA"))) audio = t;
            }
            if (video == null) throw new IOException("Kamera tidak menyediakan stream video.");
            if (!video.codec.equalsIgnoreCase("H264")) throw new IOException("Codec video " + (video.codec.length() == 0 ? "tidak dikenal" : video.codec)
                    + " belum didukung. Ubah stream kamera ke H.264.");
            loadSprop(video.fmtp);

            vch = 0;
            setup(video, base, 0);
            if (audio != null) {
                ach = 2;
                audioPt = audio.pt;
                audioAlaw = audio.pt == 8 || audio.codec.equalsIgnoreCase("PCMA");
                try { setup(audio, base, 2); } catch (AuthError e) { throw e; } catch (IOException e) { audioPt = -1; }
            }
            Resp p = request("PLAY", base, "Range: npt=0.000-\r\n");
            if (p.code != 200) throw new IOException("Kamera menolak PLAY (RTSP " + p.code + ").");
            state(PLAYING, "Live");
            readLoop();
        } catch (AuthError e) {
            if (running) state(AUTH_FAIL, "Username atau password ditolak kamera.");
        } catch (java.net.SocketTimeoutException e) {
            if (running) state(ERROR, "Kamera tidak merespons (waktu habis).");
        } catch (Exception e) {
            if (running) state(ERROR, e.getMessage() == null ? "Koneksi terputus." : e.getMessage());
        } finally {
            running = false;
            try { if (sock != null) sock.close(); } catch (Exception ignored) { }
        }
    }

    // ---------- permintaan / jawaban ----------
    private Resp request(String method, String uri, String extra) throws IOException {
        Resp r = send(method, uri, extra);
        if (r.code == 401) {
            if (user.length() == 0) throw new AuthError();
            if (!chooseAuth(r)) throw new AuthError();
            r = send(method, uri, extra);
            if (r.code == 401) throw new AuthError();
        }
        return r;
    }

    private Resp send(String method, String uri, String extra) throws IOException {
        StringBuilder b = new StringBuilder();
        b.append(method).append(' ').append(uri).append(" RTSP/1.0\r\nCSeq: ").append(cseq++).append("\r\nUser-Agent: NIGHTWATCH\r\n");
        if (session != null) b.append("Session: ").append(session).append("\r\n");
        b.append(authHeader(method, uri)).append(extra).append("\r\n");
        synchronized (out) { out.write(b.toString().getBytes("UTF-8")); out.flush(); }
        return readResponse();
    }

    private Resp readResponse() throws IOException {
        String line = readLine();
        while (line.length() == 0) line = readLine();
        if (!line.startsWith("RTSP/")) throw new IOException("Bukan server RTSP.");
        Resp r = new Resp();
        String[] sl = line.split(" ", 3);
        try { r.code = Integer.parseInt(sl[1]); } catch (Exception e) { throw new IOException("Jawaban RTSP tidak valid."); }
        for (;;) {
            String h = readLine();
            if (h.length() == 0) break;
            int c = h.indexOf(':');
            if (c < 0) continue;
            String k = h.substring(0, c).trim().toLowerCase(Locale.US), v = h.substring(c + 1).trim();
            if (k.equals("www-authenticate")) r.authenticate.add(v);
            r.h.put(k, v);
        }
        int cl = 0;
        try { cl = r.h.containsKey("content-length") ? Integer.parseInt(r.h.get("content-length")) : 0; } catch (Exception ignored) { }
        if (cl > 0 && cl < 256 * 1024) {
            r.body = new byte[cl];
            int off = 0;
            while (off < cl) { int n = in.read(r.body, off, cl - off); if (n < 0) throw new IOException("Koneksi terputus."); off += n; }
        }
        return r;
    }

    private String readLine() throws IOException {
        StringBuilder sb = new StringBuilder();
        for (;;) {
            int c = in.read();
            if (c < 0) throw new IOException("Koneksi terputus.");
            if (c == '\n') break;
            if (c != '\r' && sb.length() < 4096) sb.append((char) c);
        }
        return sb.toString();
    }

    // ---------- autentikasi ----------
    private boolean chooseAuth(Resp r) {
        String digest = null, basic = null;
        for (String a : r.authenticate) {
            if (a.regionMatches(true, 0, "Digest", 0, 6)) digest = a;
            else if (a.regionMatches(true, 0, "Basic", 0, 5)) basic = a;
        }
        if (digest != null) {
            authMode = "digest";
            realm = param(digest, "realm"); nonce = param(digest, "nonce"); opaque = param(digest, "opaque");
            String q = param(digest, "qop");
            qop = q.contains("auth") ? "auth" : "";
            nc = 0;
            return true;
        }
        if (basic != null) { authMode = "basic"; return true; }
        return false;
    }

    private static String param(String h, String name) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)" + name + "=\"?([^\",]*)\"?").matcher(h);
        return m.find() ? m.group(1) : "";
    }

    private String authHeader(String method, String uri) {
        try {
            if (authMode.equals("basic"))
                return "Authorization: Basic " + Base64.encodeToString((user + ":" + pass).getBytes("UTF-8"), Base64.NO_WRAP) + "\r\n";
            if (authMode.equals("digest")) {
                String ha1 = md5(user + ":" + realm + ":" + pass), ha2 = md5(method + ":" + uri);
                String resp, extra = "";
                if (qop.equals("auth")) {
                    byte[] cn = new byte[8]; rnd.nextBytes(cn);
                    String cnonce = hex(cn), ncs = String.format(Locale.US, "%08x", ++nc);
                    resp = md5(ha1 + ":" + nonce + ":" + ncs + ":" + cnonce + ":auth:" + ha2);
                    extra = ", qop=auth, nc=" + ncs + ", cnonce=\"" + cnonce + "\"";
                } else {
                    resp = md5(ha1 + ":" + nonce + ":" + ha2);
                }
                return "Authorization: Digest username=\"" + user + "\", realm=\"" + realm + "\", nonce=\"" + nonce + "\", uri=\"" + uri
                        + "\", response=\"" + resp + "\"" + extra + (opaque.length() > 0 ? ", opaque=\"" + opaque + "\"" : "") + "\r\n";
            }
        } catch (Exception ignored) { }
        return "";
    }

    private static String md5(String s) throws Exception {
        return hex(MessageDigest.getInstance("MD5").digest(s.getBytes("UTF-8")));
    }

    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < b.length; i++) sb.append(String.format(Locale.US, "%02x", b[i] & 255));
        return sb.toString();
    }

    // ---------- SDP / SETUP ----------
    private static List<Track> parseSdp(String sdp) {
        List<Track> out = new ArrayList<Track>();
        Track cur = null;
        for (String line : sdp.split("\r?\n")) {
            line = line.trim();
            if (line.startsWith("m=")) {
                cur = new Track();
                String[] f = line.substring(2).split(" ");
                cur.type = f[0];
                if (f.length >= 4) try { cur.pt = Integer.parseInt(f[3]); } catch (Exception ignored) { }
                if (cur.pt == 0) cur.codec = "PCMU"; else if (cur.pt == 8) cur.codec = "PCMA";
                out.add(cur);
            } else if (cur != null && line.startsWith("a=rtpmap:")) {
                String[] f = line.substring(9).split("[ /]");
                if (f.length >= 2 && f[0].equals(String.valueOf(cur.pt))) cur.codec = f[1];
            } else if (cur != null && line.startsWith("a=fmtp:")) {
                cur.fmtp = line.substring(7);
            } else if (cur != null && line.startsWith("a=control:")) {
                cur.control = line.substring(10).trim();
            }
        }
        return out;
    }

    private void loadSprop(String fmtp) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("sprop-parameter-sets=([^;\\s]+)").matcher(fmtp);
        if (!m.find()) return;
        String[] parts = m.group(1).split(",");
        try {
            if (parts.length >= 1) sps = Base64.decode(parts[0], Base64.DEFAULT);
            if (parts.length >= 2) pps = Base64.decode(parts[1], Base64.DEFAULT);
            if (sps != null && sps.length > 4) sendInfo(sps);
        } catch (Exception ignored) { }
    }

    private void setup(Track t, String base, int ch) throws IOException {
        String ctl = t.control;
        String url = ctl.length() == 0 || ctl.equals("*") ? base
                : ctl.startsWith("rtsp://") ? ctl : (base.endsWith("/") ? base : base + "/") + ctl;
        Resp r = request("SETUP", url, "Transport: RTP/AVP/TCP;unicast;interleaved=" + ch + "-" + (ch + 1) + "\r\n");
        if (r.code != 200) throw new IOException("Kamera menolak SETUP (RTSP " + r.code + "). Kamera mungkin tidak mendukung RTP lewat TCP.");
        String s = r.h.get("session");
        if (s != null) {
            int sc = s.indexOf(';');
            session = sc < 0 ? s.trim() : s.substring(0, sc).trim();
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("timeout=(\\d+)").matcher(s);
            if (m.find()) sessionTimeout = Math.max(10, Integer.parseInt(m.group(1)));
        }
        String tr = r.h.get("transport");
        if (tr != null) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("interleaved=(\\d+)").matcher(tr);
            if (m.find()) { int c = Integer.parseInt(m.group(1)); if (t.type.equals("video")) vch = c; else ach = c; }
        }
    }

    // ---------- baca aliran ----------
    private void readLoop() throws IOException {
        long lastData = System.currentTimeMillis(), lastKeep = lastData;
        byte[] buf = new byte[65536];
        while (running) {
            int b;
            try {
                b = in.read();
            } catch (java.net.SocketTimeoutException e) {
                long now = System.currentTimeMillis();
                if (now - lastData > 12000) throw new java.net.SocketTimeoutException("Tidak ada data dari kamera.");
                if (now - lastKeep > sessionTimeout * 500L) { keepAlive(); lastKeep = now; }
                continue;
            }
            if (b < 0) throw new IOException("Koneksi terputus oleh kamera.");
            lastData = System.currentTimeMillis();
            if (b == '$') {
                int ch = in.read();
                int len = (in.read() << 8) | in.read();
                if (ch < 0 || len < 0) throw new IOException("Koneksi terputus oleh kamera.");
                if (len > buf.length) buf = new byte[len];
                int off = 0;
                while (off < len) { int n = in.read(buf, off, len - off); if (n < 0) throw new IOException("Koneksi terputus oleh kamera."); off += n; }
                if (ch == vch) rtpVideo(buf, len);
                else if (ch == ach && audioPt >= 0) rtpAudio(buf, len);
            } else if (b == 'R') {   // jawaban RTSP untuk keepalive: buang
                String first = "R" + readLine();
                if (first.startsWith("RTSP/")) {
                    int cl = 0;
                    for (;;) {
                        String h = readLine();
                        if (h.length() == 0) break;
                        if (h.toLowerCase(Locale.US).startsWith("content-length:")) try { cl = Integer.parseInt(h.substring(15).trim()); } catch (Exception ignored) { }
                    }
                    while (cl-- > 0) in.read();
                }
            }
        }
    }

    private void keepAlive() {
        try {
            StringBuilder b = new StringBuilder();
            b.append("OPTIONS ").append(baseUrl).append(" RTSP/1.0\r\nCSeq: ").append(cseq++).append("\r\n");
            if (session != null) b.append("Session: ").append(session).append("\r\n");
            b.append(authHeader("OPTIONS", baseUrl)).append("\r\n");
            synchronized (out) { out.write(b.toString().getBytes("UTF-8")); out.flush(); }
        } catch (Exception ignored) { }
    }

    // ---------- RTP video H.264 ----------
    private static final byte[] SC = {0, 0, 0, 1};

    private void rtpVideo(byte[] d, int len) {
        if (len < 13) return;
        int cc = d[0] & 0x0F;
        boolean ext = (d[0] & 0x10) != 0, marker = (d[1] & 0x80) != 0;
        int seq = ((d[2] & 0xFF) << 8) | (d[3] & 0xFF);
        long ts = ((long) (d[4] & 0xFF) << 24) | ((d[5] & 0xFF) << 16) | ((d[6] & 0xFF) << 8) | (d[7] & 0xFF);
        int off = 12 + cc * 4;
        if (ext) {
            if (len < off + 4) return;
            off += 4 + 4 * (((d[off + 2] & 0xFF) << 8) | (d[off + 3] & 0xFF));
        }
        int end = len - ((d[0] & 0x20) != 0 ? (d[len - 1] & 0xFF) : 0);
        if (off >= end) return;
        if (haveSeq && seq != ((lastSeq + 1) & 0xFFFF)) { corrupt = true; fuActive = false; }   // paket hilang: buang frame ini
        lastSeq = seq; haveSeq = true;
        if (au.size() > 0 && ts != auTs) flush();
        auTs = ts;
        int type = d[off] & 0x1F;
        if (type >= 1 && type <= 23) {
            addNal(d, off, end - off);
        } else if (type == 24) {
            int p = off + 1;
            while (p + 2 <= end) {
                int sz = ((d[p] & 0xFF) << 8) | (d[p + 1] & 0xFF);
                p += 2;
                if (sz <= 0 || p + sz > end) break;
                addNal(d, p, sz);
                p += sz;
            }
        } else if (type == 28 && end - off >= 2) {
            int fu = d[off + 1] & 0xFF, t = fu & 0x1F;
            if ((fu & 0x80) != 0) {
                fuActive = true;
                au.write(SC, 0, 4);
                au.write((d[off] & 0xE0) | t);
                au.write(d, off + 2, end - off - 2);
                if (t == 5) auKey = true;
            } else if (fuActive) {
                au.write(d, off + 2, end - off - 2);
            }
            if ((fu & 0x40) != 0) fuActive = false;
        }
        if (marker) flush();
    }

    private void addNal(byte[] d, int off, int len) {
        int t = d[off] & 0x1F;
        if (t == 9 || t == 12) return;   // pembatas / filler
        if (t == 7) { sps = java.util.Arrays.copyOfRange(d, off, off + len); auParams = true; if (!infoSent) sendInfo(sps); }
        else if (t == 8) { pps = java.util.Arrays.copyOfRange(d, off, off + len); auParams = true; }
        else if (t == 5) auKey = true;
        au.write(SC, 0, 4);
        au.write(d, off, len);
    }

    private void flush() {
        if (au.size() == 0) return;
        byte[] data = au.toByteArray();
        boolean key = auKey, params = auParams, bad = corrupt;
        au.reset(); auKey = false; auParams = false; corrupt = false; fuActive = false;
        if (bad) { needKey = true; return; }   // tunggu frame kunci berikutnya supaya gambar tidak rusak
        if (needKey) {
            if (!key) return;
            needKey = false;
        }
        if (key && !params && sps != null && pps != null) {
            byte[] all = new byte[8 + sps.length + pps.length + data.length];
            int o = 0;
            System.arraycopy(SC, 0, all, o, 4); o += 4; System.arraycopy(sps, 0, all, o, sps.length); o += sps.length;
            System.arraycopy(SC, 0, all, o, 4); o += 4; System.arraycopy(pps, 0, all, o, pps.length); o += pps.length;
            System.arraycopy(data, 0, all, o, data.length);
            data = all;
        }
        if (l != null) l.onVideo(data, data.length, auTs * 1000000L / 90000L);
    }

    private void sendInfo(byte[] spsNal) {
        int[] wh = Sps.size(spsNal);
        if (wh != null && l != null) { infoSent = true; l.onVideoInfo(wh[0], wh[1], "H.264"); }
    }

    // ---------- RTP audio G.711 ----------
    private void rtpAudio(byte[] d, int len) {
        if (len < 13 || l == null) return;
        int off = 12 + (d[0] & 0x0F) * 4;
        if ((d[0] & 0x10) != 0) { if (len < off + 4) return; off += 4 + 4 * (((d[off + 2] & 0xFF) << 8) | (d[off + 3] & 0xFF)); }
        int n = len - off;
        if (n <= 0 || n > 4000) return;
        byte[] pcm = new byte[n * 2];
        for (int i = 0; i < n; i++) {
            int s = audioAlaw ? alaw(d[off + i]) : ulaw(d[off + i]);
            pcm[2 * i] = (byte) s;
            pcm[2 * i + 1] = (byte) (s >> 8);
        }
        l.onAudio(pcm, pcm.length);
    }

    private static int ulaw(int b) {
        int u = ~b & 0xFF;
        int t = (((u & 0x0F) << 3) + 0x84) << ((u & 0x70) >> 4);
        return (u & 0x80) != 0 ? 0x84 - t : t - 0x84;
    }

    private static int alaw(int b) {
        int a = (b & 0xFF) ^ 0x55;
        int t = (a & 0x0F) << 4;
        int seg = (a & 0x70) >> 4;
        if (seg == 0) t += 8; else if (seg == 1) t += 0x108; else { t += 0x108; t <<= seg - 1; }
        return (a & 0x80) != 0 ? t : -t;
    }
}
