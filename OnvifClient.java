package com.nightwatch.app;

import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Klien ONVIF minimal (SOAP/HTTP): info perangkat, profil media, dan URL RTSP.
 * Autentikasi WS-UsernameToken (PasswordDigest). Kata sandi tidak pernah dicatat ke log.
 * Belum diuji pada kamera sungguhan; kompatibilitas berbeda-beda tiap merek.
 */
public final class OnvifClient {
    private OnvifClient() { }

    public static class Profile {
        public String token = "", name = "", encoding = "", uri = "";
        public int w, h;
        public String label() {
            return (name.length() > 0 ? name : token) + (w > 0 ? "  " + w + "x" + h : "") + (encoding.length() > 0 ? "  " + encoding : "");
        }
    }

    public static class Result {
        public String error, manufacturer = "", model = "";
        public final List<Profile> profiles = new ArrayList<Profile>();
    }

    private static final String NS_ENV = "http://www.w3.org/2003/05/soap-envelope";

    public static Result query(String xaddr, String user, String pass) {
        Result r = new Result();
        try {
            long offset = timeOffset(xaddr);
            String info = call(xaddr, user, pass, offset, "<tds:GetDeviceInformation xmlns:tds=\"http://www.onvif.org/ver10/device/wsdl\"/>");
            r.manufacturer = nz(Xml.text(info, "Manufacturer"));
            r.model = nz(Xml.text(info, "Model"));

            String media = xaddr.replace("device_service", "media_service");
            try {
                String caps = call(xaddr, user, pass, offset, "<tds:GetCapabilities xmlns:tds=\"http://www.onvif.org/ver10/device/wsdl\"><tds:Category>Media</tds:Category></tds:GetCapabilities>");
                List<String[]> mb = Xml.blocks(caps, "Media");
                if (!mb.isEmpty()) { String x = Xml.text(mb.get(0)[1], "XAddr"); if (x != null && x.startsWith("http")) media = x; }
            } catch (AuthError e) { throw e; } catch (Exception ignored) { }

            String prof = call(media, user, pass, offset, "<trt:GetProfiles xmlns:trt=\"http://www.onvif.org/ver10/media/wsdl\"/>");
            for (String[] b : Xml.blocks(prof, "Profiles")) {
                Profile p = new Profile();
                p.token = nz(Xml.attr(b[0], "token"));
                if (p.token.length() == 0) continue;
                p.name = nz(Xml.text(b[1], "Name"));
                p.encoding = nz(Xml.text(b[1], "Encoding"));
                try { p.w = Integer.parseInt(nz(Xml.text(b[1], "Width"))); p.h = Integer.parseInt(nz(Xml.text(b[1], "Height"))); } catch (Exception ignored) { }
                try {
                    String su = call(media, user, pass, offset, "<trt:GetStreamUri xmlns:trt=\"http://www.onvif.org/ver10/media/wsdl\" xmlns:tt=\"http://www.onvif.org/ver10/schema\">"
                        + "<trt:StreamSetup><tt:Stream>RTP-Unicast</tt:Stream><tt:Transport><tt:Protocol>RTSP</tt:Protocol></tt:Transport></trt:StreamSetup>"
                        + "<trt:ProfileToken>" + Xml.escape(p.token) + "</trt:ProfileToken></trt:GetStreamUri>");
                    p.uri = nz(Xml.text(su, "Uri"));
                } catch (AuthError e) { throw e; } catch (Exception ignored) { }
                if (p.uri.length() > 0) r.profiles.add(p);
            }
            if (r.profiles.isEmpty()) r.error = "Kamera ONVIF ini tidak memberi URL stream RTSP. Isi URL RTSP secara manual.";
        } catch (AuthError e) {
            r.error = "Username atau password ditolak kamera.";
        } catch (java.net.SocketTimeoutException e) {
            r.error = "Kamera tidak merespons (waktu habis). Periksa IP dan jaringan.";
        } catch (Exception e) {
            r.error = "ONVIF gagal: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        }
        return r;
    }

    /** Ganti host di URI dari kamera bila kamera menyebut alamat yang salah (0.0.0.0 / localhost). */
    public static String fixHost(String uri, String host) {
        try {
            URL u = new URL(uri.replaceFirst("^rtsp://", "http://"));
            String h = u.getHost();
            if (h.equals("0.0.0.0") || h.equals("127.0.0.1") || h.equals("localhost"))
                return uri.replace(h, host);
        } catch (Exception ignored) { }
        return uri;
    }

    private static class AuthError extends Exception { }

    private static String nz(String s) { return s == null ? "" : s; }

    private static long timeOffset(String xaddr) {
        try {
            String r = post(xaddr, envelope("", "<tds:GetSystemDateAndTime xmlns:tds=\"http://www.onvif.org/ver10/device/wsdl\"/>"));
            List<String[]> u = Xml.blocks(r, "UTCDateTime");
            if (u.isEmpty()) return 0;
            String b = u.get(0)[1];
            java.util.Calendar c = java.util.Calendar.getInstance(TimeZone.getTimeZone("UTC"));
            c.set(Integer.parseInt(Xml.text(b, "Year")), Integer.parseInt(Xml.text(b, "Month")) - 1, Integer.parseInt(Xml.text(b, "Day")),
                  Integer.parseInt(Xml.text(b, "Hour")), Integer.parseInt(Xml.text(b, "Minute")), Integer.parseInt(Xml.text(b, "Second")));
            return c.getTimeInMillis() - System.currentTimeMillis();   // jam kamera sering meleset: dipakai agar digest diterima
        } catch (Exception e) {
            return 0;
        }
    }

    private static String call(String url, String user, String pass, long offset, String body) throws Exception {
        return post(url, envelope(user.length() == 0 ? "" : security(user, pass, offset), body));
    }

    private static String security(String user, String pass, long offset) throws Exception {
        byte[] nonce = new byte[16];
        new SecureRandom().nextBytes(nonce);
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        String created = f.format(new Date(System.currentTimeMillis() + offset));
        MessageDigest md = MessageDigest.getInstance("SHA-1");
        md.update(nonce);
        md.update(created.getBytes("UTF-8"));
        md.update(pass.getBytes("UTF-8"));
        String digest = Base64.encodeToString(md.digest(), Base64.NO_WRAP);
        return "<s:Header><Security xmlns=\"http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd\" s:mustUnderstand=\"1\">"
            + "<UsernameToken><Username>" + Xml.escape(user) + "</Username>"
            + "<Password Type=\"http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-username-token-profile-1.0#PasswordDigest\">" + digest + "</Password>"
            + "<Nonce EncodingType=\"http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-soap-message-security-1.0#Base64Binary\">"
            + Base64.encodeToString(nonce, Base64.NO_WRAP) + "</Nonce>"
            + "<Created xmlns=\"http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd\">" + created + "</Created>"
            + "</UsernameToken></Security></s:Header>";
    }

    private static String envelope(String header, String body) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?><s:Envelope xmlns:s=\"" + NS_ENV + "\">" + header + "<s:Body>" + body + "</s:Body></s:Envelope>";
    }

    private static String post(String url, String xml) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(5000);
            c.setReadTimeout(7000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/soap+xml; charset=utf-8");
            byte[] data = xml.getBytes("UTF-8");
            OutputStream o = c.getOutputStream();
            o.write(data);
            o.close();
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String body = in == null ? "" : read(in);
            if (code == 401 || body.contains("NotAuthorized") || body.contains("Sender not Authorized")) throw new AuthError();
            if (code >= 400) throw new Exception("HTTP " + code);
            return body;
        } finally {
            c.disconnect();
        }
    }

    private static String read(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n, total = 0;
        while ((n = in.read(buf)) > 0 && total < 1024 * 1024) { b.write(buf, 0, n); total += n; }
        in.close();
        return b.toString("UTF-8");
    }
}
