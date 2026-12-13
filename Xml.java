package com.nightwatch.app;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pembaca XML sangat sederhana untuk balasan SOAP ONVIF: abaikan namespace, ambil teks tag. */
final class Xml {
    private Xml() { }

    static String text(String xml, String tag) {
        Matcher m = Pattern.compile("<(?:[\\w.-]+:)?" + tag + "(?:\\s[^>]*)?>([\\s\\S]*?)</(?:[\\w.-]+:)?" + tag + ">").matcher(xml);
        return m.find() ? unescape(m.group(1).trim()) : null;
    }

    /** Semua blok <tag ...>isi</tag>; hasil: [atributTag, isi]. */
    static List<String[]> blocks(String xml, String tag) {
        List<String[]> out = new ArrayList<String[]>();
        Matcher m = Pattern.compile("<(?:[\\w.-]+:)?" + tag + "((?:\\s[^>]*)?)>([\\s\\S]*?)</(?:[\\w.-]+:)?" + tag + ">").matcher(xml);
        while (m.find()) out.add(new String[]{m.group(1), m.group(2)});
        return out;
    }

    static String attr(String attrs, String name) {
        Matcher m = Pattern.compile(name + "=\"([^\"]*)\"").matcher(attrs);
        return m.find() ? unescape(m.group(1)) : null;
    }

    static String unescape(String s) {
        return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&");
    }

    static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
