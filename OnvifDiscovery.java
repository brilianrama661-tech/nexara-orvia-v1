package com.nightwatch.app;

import android.content.Context;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;
import java.net.DatagramPacket;
import java.net.InetAddress;
import java.net.MulticastSocket;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Pencarian kamera ONVIF lewat WS-Discovery (UDP multicast 239.255.255.250:3702) di jaringan Wi-Fi/LAN yang sedang dipakai.
 * Tidak memindai rentang IP. Kamera yang tidak mendukung ONVIF atau memblokir multicast tidak akan muncul:
 * pakai Tambah Manual untuk kamera seperti itu.
 */
public final class OnvifDiscovery {
    private OnvifDiscovery() { }

    public static class Found {
        public String ip = "", name = "", xaddr = "", scopes = "";
    }

    public interface Listener {
        void onFound(Found f);                 // thread utama
        void onDone(int count, String error);  // thread utama
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static String probe() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
            + "<e:Envelope xmlns:e=\"http://www.w3.org/2003/05/soap-envelope\" xmlns:w=\"http://schemas.xmlsoap.org/ws/2004/08/addressing\""
            + " xmlns:d=\"http://schemas.xmlsoap.org/ws/2005/04/discovery\" xmlns:dn=\"http://www.onvif.org/ver10/network/wsdl\">"
            + "<e:Header><w:MessageID>uuid:" + UUID.randomUUID() + "</w:MessageID>"
            + "<w:To>urn:schemas-xmlsoap-org:ws:2005:04:discovery</w:To>"
            + "<w:Action>http://schemas.xmlsoap.org/ws/2005/04/discovery/Probe</w:Action></e:Header>"
            + "<e:Body><d:Probe><d:Types>dn:NetworkVideoTransmitter</d:Types></d:Probe></e:Body></e:Envelope>";
    }

    public static void start(final Context c, final long durationMs, final Listener l) {
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                WifiManager.MulticastLock lock = null;
                MulticastSocket sock = null;
                final List<String> seen = new ArrayList<String>();
                String err = null;
                try {
                    WifiManager wm = (WifiManager) app.getSystemService(Context.WIFI_SERVICE);
                    if (wm != null) { lock = wm.createMulticastLock("nw-onvif"); lock.setReferenceCounted(false); lock.acquire(); }
                    sock = new MulticastSocket(null);
                    sock.setReuseAddress(true);
                    sock.bind(new java.net.InetSocketAddress(0));
                    sock.setSoTimeout(700);
                    byte[] msg = probe().getBytes("UTF-8");
                    InetAddress group = InetAddress.getByName("239.255.255.250");
                    long end = System.currentTimeMillis() + durationMs;
                    long nextProbe = 0;
                    byte[] buf = new byte[16384];
                    while (System.currentTimeMillis() < end) {
                        if (System.currentTimeMillis() >= nextProbe) {   // kirim ulang tiap 1,5 dtk: UDP bisa hilang
                            sock.send(new DatagramPacket(msg, msg.length, group, 3702));
                            nextProbe = System.currentTimeMillis() + 1500;
                        }
                        try {
                            DatagramPacket p = new DatagramPacket(buf, buf.length);
                            sock.receive(p);
                            String xml = new String(p.getData(), 0, p.getLength(), "UTF-8");
                            final Found f = parse(xml, p.getAddress().getHostAddress());
                            if (f == null) continue;
                            synchronized (seen) { if (seen.contains(f.xaddr)) continue; seen.add(f.xaddr); }
                            MAIN.post(new Runnable() { public void run() { l.onFound(f); } });
                        } catch (java.net.SocketTimeoutException ignored) { }
                    }
                } catch (SecurityException e) {
                    err = "Izin jaringan ditolak.";
                } catch (Exception e) {
                    err = "Pencarian gagal: " + e.getMessage();
                } finally {
                    if (sock != null) try { sock.close(); } catch (Exception ignored) { }
                    if (lock != null && lock.isHeld()) lock.release();
                }
                final String fe = err;
                final int n = seen.size();
                MAIN.post(new Runnable() { public void run() { l.onDone(n, fe); } });
            }
        }, "nw-onvif-discovery").start();
    }

    static Found parse(String xml, String fromIp) {
        if (xml.indexOf("ProbeMatch") < 0) return null;
        Found f = new Found();
        f.ip = fromIp;
        String x = Xml.text(xml, "XAddrs");
        if (x == null) return null;
        for (String u : x.trim().split("\\s+")) {
            if (u.startsWith("http://") && !u.contains("[")) { f.xaddr = u; break; }   // pilih alamat IPv4
        }
        if (f.xaddr.length() == 0) return null;
        try { f.ip = new java.net.URL(f.xaddr).getHost(); } catch (Exception ignored) { }
        f.scopes = Xml.text(xml, "Scopes") == null ? "" : Xml.text(xml, "Scopes");
        String nm = null, hw = null;
        for (String s : f.scopes.trim().split("\\s+")) {
            if (s.contains("/name/")) nm = decode(s.substring(s.indexOf("/name/") + 6));
            else if (s.contains("/hardware/")) hw = decode(s.substring(s.indexOf("/hardware/") + 10));
        }
        f.name = nm != null ? nm : (hw != null ? hw : "Kamera ONVIF");
        return f;
    }

    private static String decode(String s) {
        try { return java.net.URLDecoder.decode(s, "UTF-8"); } catch (Exception e) { return s; }
    }
}
