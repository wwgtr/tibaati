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
