package com.saif.print.core;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** What the app did and how it went, written down as it happens. Kept in two files that take turns. */
public final class Journal {
    private static final long MOST = 1_000_000;
    private static File file, older;

    private Journal() { }

    public static synchronized void open(File dir) {
        file = new File(dir, "journal.txt");
        older = new File(dir, "journal-old.txt");
    }

    public static void done(String what) {
        write("✅ " + what);
    }

    public static void note(String what) {
        write("• " + what);
    }

    /** A step inside the work above it: a request, an answer, a choice the app made. */
    public static void detail(String what) {
        write("   ↳ " + what);
    }

    public static void failed(String what, Throwable why) {
        String text = "❌ " + what;
        if (why != null) {
            StringWriter trace = new StringWriter();
            why.printStackTrace(new PrintWriter(trace));
            String all = trace.toString();
            text += " — " + (all.length() > 1500 ? all.substring(0, 1500) : all).trim();
        }
        write(text);
    }

    private static synchronized void write(String entry) {
        if (file == null) return;
        if (file.length() > MOST) {
            older.delete();
            file.renameTo(older);
        }
        String when = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
        try (Writer out = new OutputStreamWriter(new FileOutputStream(file, true), StandardCharsets.UTF_8)) {
            // One entry a line; the lines of a trace are indented under it.
            out.write(when + " " + entry.replace("\r", "").replace("\n", "\n    ") + "\n");
        } catch (IOException full) {
            // The journal must never stop the work it records.
        }
    }

    /** The last entries, newest first. */
    public static synchronized List<String> last(int most) {
        List<String> out = new ArrayList<>();
        for (File f : new File[] {older, file}) {
            if (f == null || !f.exists()) continue;
            try {
                for (String line : new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).split("\n")) {
                    if (line.startsWith("    ") && !out.isEmpty()) out.set(out.size() - 1, out.get(out.size() - 1) + "\n" + line);
                    else if (!line.isEmpty()) out.add(line);
                }
            } catch (IOException unreadable) {
                // Shows what could be read.
            }
        }
        if (out.size() > most) out = new ArrayList<>(out.subList(out.size() - most, out.size()));
        Collections.reverse(out);
        return out;
    }

    /** The whole journal, oldest first, as it is kept. */
    public static synchronized String text() {
        StringBuilder b = new StringBuilder();
        for (File f : new File[] {older, file}) {
            if (f == null || !f.exists()) continue;
            try {
                b.append(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
            } catch (IOException unreadable) {
                b.append("(تعذرت قراءة جزء من السجل)\n");
            }
        }
        return b.toString();
    }

    public static synchronized void clear() {
        if (file != null) file.delete();
        if (older != null) older.delete();
    }
}
