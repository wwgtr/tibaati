package com.saif.print;

import android.content.Context;
import android.content.SharedPreferences;

/** The chosen printer, kept between launches. */
final class Printer {
    static final String WIFI = "wifi", USB = "usb", BT = "bt";

    String name = "", connection = "", address = "", language = "IPP", path = "ipp/print";
    int port = 631, dpi = 300, dots = 576, labelW = 50, labelH = 30, gap = 2;

    static Printer load(Context c) {
        SharedPreferences s = c.getSharedPreferences("printer", Context.MODE_PRIVATE);
        Printer p = new Printer();
        p.name = s.getString("name", "");
        p.connection = s.getString("connection", "");
        p.address = s.getString("address", "");
        p.language = s.getString("language", "IPP");
        p.path = s.getString("path", "ipp/print");
        p.port = s.getInt("port", 631);
        p.dpi = s.getInt("dpi", 300);
        p.dots = s.getInt("dots", 576);
        p.labelW = s.getInt("labelW", 50);
        p.labelH = s.getInt("labelH", 30);
        p.gap = s.getInt("gap", 2);
        return p;
    }

    void save(Context c) {
        c.getSharedPreferences("printer", Context.MODE_PRIVATE).edit()
                .putString("name", name).putString("connection", connection).putString("address", address)
                .putString("language", language).putString("path", path).putInt("port", port).putInt("dpi", dpi)
                .putInt("dots", dots).putInt("labelW", labelW).putInt("labelH", labelH).putInt("gap", gap).apply();
    }

    private static final String BREAK = "\u001f";

    private String line() {
        return String.join(BREAK, name, connection, address, language, path, String.valueOf(port), String.valueOf(dpi),
                String.valueOf(dots), String.valueOf(labelW), String.valueOf(labelH), String.valueOf(gap));
    }

    /** The printers used before, so that changing between them is one press. */
    static java.util.List<Printer> saved(Context c) {
        java.util.List<Printer> out = new java.util.ArrayList<>();
        String all = c.getSharedPreferences("printers", Context.MODE_PRIVATE).getString("all", "");
        for (String line : all.split("\n")) {
            String[] f = line.split(BREAK, -1);
            if (f.length != 11) continue;
            Printer p = new Printer();
            p.name = f[0];
            p.connection = f[1];
            p.address = f[2];
            p.language = f[3];
            p.path = f[4];
            p.port = Integer.parseInt(f[5]);
            p.dpi = Integer.parseInt(f[6]);
            p.dots = Integer.parseInt(f[7]);
            p.labelW = Integer.parseInt(f[8]);
            p.labelH = Integer.parseInt(f[9]);
            p.gap = Integer.parseInt(f[10]);
            out.add(p);
        }
        return out;
    }

    /** Keeps this printer in the list, or takes it out. */
    void keep(Context c, boolean wanted) {
        StringBuilder b = new StringBuilder();
        if (wanted) b.append(line().replace('\n', ' ')).append('\n');
        for (Printer p : saved(c)) {
            if (!(p.connection.equals(connection) && p.address.equals(address))) b.append(p.line()).append('\n');
        }
        c.getSharedPreferences("printers", Context.MODE_PRIVATE).edit().putString("all", b.toString()).apply();
    }

    /** The same printer at another address. */
    Printer at(String other, int otherPort) {
        Printer p = new Printer();
        p.name = name; p.connection = connection; p.address = other; p.language = language; p.path = path;
        p.port = otherPort; p.dpi = dpi; p.dots = dots; p.labelW = labelW; p.labelH = labelH; p.gap = gap;
        return p;
    }

    boolean chosen() {
        return !address.isEmpty();
    }

    boolean thermal() {
        return language.equals("ESCPOS");
    }

    boolean label() {
        return language.equals("TSPL") || language.equals("ZPL");
    }

    String host() {
        return address.contains(":") && !address.startsWith("[") ? "[" + address + "]" : address;
    }
}
