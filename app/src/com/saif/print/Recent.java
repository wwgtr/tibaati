package com.saif.print;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The files opened lately, kept in the app so they can be printed again from one place. */
final class Recent {
    private static final int MOST = 25;

    private Recent() { }

    private static File folder(Context c) {
        File f = new File(c.getFilesDir(), "recent");
        f.mkdirs();
        return f;
    }

    /** Moves the file in among the recent ones, under its own name, and returns where it is now. */
    static File keep(Context c, File from, String name) throws IOException {
        String safe = name.replaceAll("[\\\\/:*?\"<>|\\n\\r]", "_");
        if (safe.isEmpty()) safe = "ملف";
        File to = new File(folder(c), System.currentTimeMillis() + "_" + safe);
        if (!from.renameTo(to)) {
            try (InputStream in = new FileInputStream(from); OutputStream out = new FileOutputStream(to)) {
                byte[] b = new byte[65536];
                for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
            }
            from.delete();
        }
        List<File> all = all(c);
        for (int i = MOST; i < all.size(); i++) all.get(i).delete();
        return to;
    }

    /** Newest first. */
    static List<File> all(Context c) {
        File[] files = folder(c).listFiles();
        List<File> out = new ArrayList<>(files == null ? new ArrayList<>() : Arrays.asList(files));
        out.sort((a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return out;
    }

    static String name(File f) {
        String n = f.getName();
        int at = n.indexOf('_');
        return at < 0 ? n : n.substring(at + 1);
    }

    static void clear(Context c) {
        for (File f : all(c)) f.delete();
    }
}
