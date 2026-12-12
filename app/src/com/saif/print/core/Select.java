package com.saif.print.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Which pages print and in what order, and how large a paper keyword is. */
public final class Select {
    private Select() { }

    /** Zero-based pages of a range such as "١-٣، ٥"; parity 1 keeps odd pages, 2 even ones. Empty if unreadable. */
    public static List<Integer> pages(String range, int count, int parity, boolean reverse) {
        StringBuilder b = new StringBuilder();
        for (char c : range.toCharArray()) {
            if (c >= '٠' && c <= '٩') b.append((char) ('0' + c - '٠'));
            else if (c == '،') b.append(',');
            else if (c != ' ') b.append(c);
        }
        String r = b.length() == 0 ? "1-" + count : b.toString();
        List<Integer> out = new ArrayList<>();
        try {
            for (String part : r.split(",")) {
                String[] ends = part.split("-");
                int from = Integer.parseInt(ends[0]), to = Integer.parseInt(ends[ends.length - 1]);
                for (int i = Math.max(1, from); i <= Math.min(to, count); i++) {
                    if (parity == 0 || (i % 2 == 1) == (parity == 1)) out.add(i - 1);
                }
            }
        } catch (RuntimeException unreadable) {
            out.clear();
        }
        if (reverse) Collections.reverse(out);
        return out;
    }

    /** Width and height in millimetres from a name such as iso_a5_148x210mm, or null. */
    public static float[] size(String media) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("_([0-9.]+)x([0-9.]+)(mm|in)$").matcher(media);
        if (!m.find()) return null;
        float unit = m.group(3).equals("in") ? 25.4f : 1;
        return new float[] {Float.parseFloat(m.group(1)) * unit, Float.parseFloat(m.group(2)) * unit};
    }
}
