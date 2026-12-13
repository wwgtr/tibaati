package com.saif.print.core;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** The IEEE 1284 identity a USB printer gives of itself: "MFG:x;MDL:y;CMD:a,b;". */
public final class DeviceId {
    private DeviceId() { }

    /** The answer to GET_DEVICE_ID: two bytes of length, counting themselves, then the text. */
    public static String text(byte[] answer, int got) {
        if (got <= 2) return "";
        int length = ((answer[0] & 255) << 8) | (answer[1] & 255);
        // Some printers give the length the wrong way round, or leave themselves out of it.
        if (length < 2 || length > got) length = got;
        return new String(answer, 2, length - 2, StandardCharsets.UTF_8).replace("\0", "").trim();
    }

    public static Map<String, String> parse(String id) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String part : id.split(";")) {
            int at = part.indexOf(':');
            if (at < 1) continue;
            String key = part.substring(0, at).trim().toUpperCase(Locale.ROOT);
            if (key.equals("MANUFACTURER")) key = "MFG";
            if (key.equals("MODEL")) key = "MDL";
            if (key.equals("COMMAND SET") || key.equals("COMMANDSET")) key = "CMD";
            out.put(key, part.substring(at + 1).trim());
        }
        return out;
    }

    /** The app's language for a printer that lists these commands, or "" if the app speaks none of them. */
    public static String language(String commands) {
        String found = "";
        for (String one : commands.toUpperCase(Locale.ROOT).split(",")) {
            String c = one.trim().replace(" ", "");
            if (c.startsWith("TSPL")) return "TSPL";
            if (c.startsWith("ZPL")) return "ZPL";
            if (c.contains("ESC/POS") || c.contains("ESCPOS")) return "ESCPOS";
            // PCL 6 (PCLXL) and HP's PCL3GUI are other languages.
            if (c.equals("PCL") || c.startsWith("PCL5")) found = "PCL";
        }
        return found;
    }
}
