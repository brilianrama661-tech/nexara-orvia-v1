package com.nightwatch.app;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Daftar CCTV tersimpan. Kata sandi disimpan terenkripsi (Secret) dan tidak pernah ditulis ke log. */
public final class CctvStore {
    private CctvStore() { }

    public static class Cam {
        public String id = "", name = "", host = "", path = "", user = "", sealedPass = "";
        public int port = 554;
        public boolean onvif;

        public String password() { return Secret.open(sealedPass); }

        /** URL RTSP tanpa kredensial. path boleh berupa rtsp://... lengkap atau "/stream1". */
        public String url() {
            if (path.startsWith("rtsp://")) return path;
            String p = path.length() == 0 ? "/" : (path.startsWith("/") ? path : "/" + path);
            return "rtsp://" + host + ":" + port + p;
        }
    }

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("nw_cctv", Context.MODE_PRIVATE); }

    public static List<Cam> all(Context c) {
        List<Cam> out = new ArrayList<Cam>();
        try {
            JSONArray a = new JSONArray(sp(c).getString("list", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Cam m = new Cam();
                m.id = o.optString("id"); m.name = o.optString("name"); m.host = o.optString("host");
                m.path = o.optString("path"); m.user = o.optString("user"); m.sealedPass = o.optString("pass");
                m.port = o.optInt("port", 554); m.onvif = o.optBoolean("onvif");
                out.add(m);
            }
        } catch (Exception ignored) { }
        return out;
    }

    public static Cam find(Context c, String id) {
        for (Cam m : all(c)) if (m.id.equals(id)) return m;
        return null;
    }

    /** Simpan baru, atau perbarui bila id sudah ada. */
    public static void save(Context c, Cam m) {
        if (m.id.length() == 0) m.id = String.valueOf(System.currentTimeMillis());
        List<Cam> l = all(c);
        boolean found = false;
        for (int i = 0; i < l.size(); i++) if (l.get(i).id.equals(m.id)) { l.set(i, m); found = true; }
        if (!found) l.add(m);
        write(c, l);
    }

    public static void delete(Context c, String id) {
        List<Cam> l = all(c);
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).id.equals(id)) l.remove(i);
        write(c, l);
    }

    private static void write(Context c, List<Cam> l) {
        try {
            JSONArray a = new JSONArray();
            for (Cam m : l) {
                JSONObject o = new JSONObject();
                o.put("id", m.id); o.put("name", m.name); o.put("host", m.host); o.put("path", m.path);
                o.put("user", m.user); o.put("pass", m.sealedPass); o.put("port", m.port); o.put("onvif", m.onvif);
                a.put(o);
            }
            sp(c).edit().putString("list", a.toString()).apply();
        } catch (Exception ignored) { }
    }
}
