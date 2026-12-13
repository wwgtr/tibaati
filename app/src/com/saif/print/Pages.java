package com.saif.print;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.pdf.PdfRenderer;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

/** What is to be printed, as pages that can be drawn at any width. */
abstract class Pages implements AutoCloseable {
    /** The original PDF, where the content is one: IPP printers can take it as it is. */
    File pdf;

    abstract int count();

    /** The page on white, about `width` pixels wide. */
    abstract Bitmap page(int index, int width) throws IOException;

    @Override public void close() { }

    static void copy(Context c, Uri uri, File to) throws IOException {
        try (InputStream in = c.getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(to)) {
            if (in == null) throw new IOException("تعذر فتح الملف");
            byte[] buf = new byte[65536];
            long total = 0;
            for (int n; (n = in.read(buf)) > 0; ) {
                if ((total += n) > 100_000_000) throw new IOException("الملف أكبر من 100 ميغابايت");
                out.write(buf, 0, n);
            }
        }
    }

    static byte[] read(File f) throws IOException {
        byte[] b = new byte[(int) f.length()];
        try (java.io.DataInputStream in = new java.io.DataInputStream(new FileInputStream(f))) {
            in.readFully(b);
        }
        return b;
    }

    static Pages pdf(File file) throws IOException {
        ParcelFileDescriptor fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
        final PdfRenderer renderer;
        try {
            renderer = new PdfRenderer(fd);
        } catch (IOException | SecurityException e) {
            fd.close();
            throw new IOException("ملف PDF تالف أو محمي بكلمة سر");
        }
        Pages p = new Pages() {
            @Override int count() {
                return renderer.getPageCount();
            }

            @Override Bitmap page(int index, int width) {
                synchronized (renderer) {
                    try (PdfRenderer.Page page = renderer.openPage(index)) {
                        int height = Math.max(1, Math.round(width * (float) page.getHeight() / page.getWidth()));
                        Bitmap b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                        b.eraseColor(Color.WHITE);
                        page.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT);
                        return b;
                    }
                }
            }

            @Override public void close() {
                synchronized (renderer) {
                    renderer.close();
                }
            }
        };
        p.pdf = file;
        return p;
    }

    /** The same pages and, after the last, one white page: the back of an odd sheet. */
    static Pages padded(final Pages source) {
        return new Pages() {
            @Override int count() {
                return source.count() + 1;
            }

            @Override Bitmap page(int index, int width) throws IOException {
                if (index < source.count()) return source.page(index, width);
                Bitmap b = Bitmap.createBitmap(width, Math.round(width * 297f / 210), Bitmap.Config.ARGB_8888);
                b.eraseColor(Color.WHITE);
                return b;
            }
        };
    }

    /** Pictures, one a page, read from files when drawn so that long documents fit in memory. */
    static Pages images(final List<File> files) {
        return new Pages() {
            @Override int count() {
                return files.size();
            }

            @Override Bitmap page(int index, int width) throws IOException {
                String path = files.get(index).getPath();
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(path, o);
                if (o.outWidth <= 0) throw new IOException("صيغة الصورة غير مدعومة");
                o.inSampleSize = 1;
                while (Math.max(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= Math.max(width, 1200))
                    o.inSampleSize *= 2;
                o.inJustDecodeBounds = false;
                Bitmap source = BitmapFactory.decodeFile(path, o);
                if (source == null) throw new IOException("تعذر قراءة الصورة");
                Matrix m = new Matrix();
                int turn = new ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
                if (turn == ExifInterface.ORIENTATION_ROTATE_90) m.postRotate(90);
                if (turn == ExifInterface.ORIENTATION_ROTATE_180) m.postRotate(180);
                if (turn == ExifInterface.ORIENTATION_ROTATE_270) m.postRotate(270);
                Bitmap upright = Bitmap.createBitmap(source, 0, 0, source.getWidth(), source.getHeight(), m, true);
                int height = Math.max(1, Math.round(width * (float) upright.getHeight() / upright.getWidth()));
                Bitmap out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                out.eraseColor(Color.WHITE);
                Canvas canvas = new Canvas(out);
                canvas.drawBitmap(upright, null, new android.graphics.Rect(0, 0, width, height),
                        new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG));
                return out;
            }
        };
    }
}
