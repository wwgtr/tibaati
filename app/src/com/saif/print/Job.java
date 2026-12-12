package com.saif.print;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.pdf.PdfDocument;

import com.saif.print.core.DriverlessRaster;
import com.saif.print.core.Encoders;
import com.saif.print.core.Ipp;
import com.saif.print.core.Raster;
import com.saif.print.core.Select;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/** Turns pages and the chosen options into what the printer takes, and sends it. */
public final class Job {
    public static final class Options {
        public int copies = 1, rotate = 0;
        public boolean gray, duplex, fill, dither = true, letter, cut = true;
        public int perSheet = 1, parity, quality;
        public boolean reverse, numbers;
        public String watermark = "", media = "";
        public final List<Integer> pages = new ArrayList<>();
    }

    private final Context context;
    private final Printer printer;
    private final Pages pages;
    private final Options o;

    Job(Context context, Printer printer, Pages pages, Options options) {
        this.context = context;
        this.printer = printer;
        this.pages = pages;
        this.o = options;
    }

    void print() throws IOException, InterruptedException {
        if (printer.language.equals("IPP")) {
            if (!printer.connection.equals(Printer.WIFI))
                throw new IOException("IPP يعمل عبر Wi-Fi فقط. غيّر لغة الطابعة من الإعدادات");
            ipp();
        } else {
            direct();
        }
    }

    private void direct() throws IOException, InterruptedException {
        for (int index : o.pages) {
            byte[] data;
            switch (printer.language) {
                case "ESCPOS": {
                    Bitmap b = trim(rotated(pages.page(index, printer.dots)), printer.dots);
                    data = Encoders.escPos(raster(b), o.dither, o.cut);
                    break;
                }
                case "TSPL":
                case "ZPL": {
                    int w = printer.labelW * printer.dpi * 10 / 254, h = printer.labelH * printer.dpi * 10 / 254;
                    Raster r = raster(sheet(index, w, h, 0));
                    data = printer.language.equals("ZPL") ? Encoders.zpl(r, o.dither, o.copies)
                            : Encoders.tspl(r, o.dither, printer.labelW, printer.labelH, printer.gap, o.copies);
                    break;
                }
                default: {
                    int[] s = paper(300);
                    data = Encoders.pcl(raster(sheet(index, s[0] - 150, s[1] - 150, 0)), o.dither, 300, o.copies, !o.letter);
                }
            }
            // Label languages and PCL count the copies themselves.
            int times = printer.thermal() ? o.copies : 1;
            for (int i = 0; i < times; i++) Transports.send(context, printer, data);
        }
    }

    private int[] paper(int dpi) {
        float[] chosen = Select.size(o.media);
        float w = chosen != null ? chosen[0] : o.letter ? 215.9f : 210;
        float h = chosen != null ? chosen[1] : o.letter ? 279.4f : 297;
        return new int[] {Math.round(w / 25.4f * dpi), Math.round(h / 25.4f * dpi)};
    }

    private Bitmap rotated(Bitmap b) {
        if (o.rotate == 0) return b;
        Matrix m = new Matrix();
        m.postRotate(o.rotate);
        return Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
    }

    /** The page placed on paper of w by h: fitted inside, or filling it and cut at the edges. */
    Bitmap sheet(int index, int w, int h, int margin) throws IOException {
        Bitmap page = rotated(pages.page(index, w));
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.eraseColor(Color.WHITE);
        float sx = (w - 2f * margin) / page.getWidth(), sy = (h - 2f * margin) / page.getHeight();
        float scale = o.fill ? Math.max(sx, sy) : Math.min(sx, sy);
        float dw = page.getWidth() * scale, dh = page.getHeight() * scale;
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        if (o.gray) {
            ColorMatrix m = new ColorMatrix();
            m.setSaturation(0);
            paint.setColorFilter(new ColorMatrixColorFilter(m));
        }
        new Canvas(out).drawBitmap(page, null, new RectF((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2), paint);
        return out;
    }

    /** A receipt printer's page: exactly its width, without the white below the last line. */
    private Bitmap trim(Bitmap b, int width) {
        if (b.getWidth() != width)
            b = Bitmap.createScaledBitmap(b, width, Math.max(1, b.getHeight() * width / b.getWidth()), true);
        int[] row = new int[width];
        int last = b.getHeight() - 1;
        for (; last > 0; last--) {
            b.getPixels(row, 0, width, 0, last, width, 1);
            boolean blank = true;
            for (int p : row) if ((p & 0xFFFFFF) != 0xFFFFFF) { blank = false; break; }
            if (!blank) break;
        }
        return Bitmap.createBitmap(b, 0, 0, width, Math.min(b.getHeight(), last + 17));
    }

    private static Raster raster(Bitmap b) {
        int[] px = new int[b.getWidth() * b.getHeight()];
        b.getPixels(px, 0, b.getWidth(), 0, 0, b.getWidth(), b.getHeight());
        return new Raster(b.getWidth(), b.getHeight(), px);
    }

    /** The chosen pages as a PDF, for IPP printers that take it and for Android's print service. */
    void writePdf(OutputStream out) throws IOException {
        PdfDocument doc = new PdfDocument();
        try {
            int[] points = paper(72);
            int n = 1;
            for (int index : o.pages) {
                PdfDocument.Page page = doc.startPage(new PdfDocument.PageInfo.Builder(points[0], points[1], n++).create());
                Bitmap b = sheet(index, points[0] * 3, points[1] * 3, 0);
                page.getCanvas().drawBitmap(b, null, new RectF(0, 0, points[0], points[1]), new Paint(Paint.FILTER_BITMAP_FLAG));
                doc.finishPage(page);
            }
            doc.writeTo(out);
        } finally {
            doc.close();
        }
    }

    // ---- IPP ----

    private String url, uri;

    private Ipp.Response capabilities() throws IOException {
        IOException last = null;
        for (String path : new String[] {printer.path, "ipp/print", "ipp/printer", "ipp", ""}) {
            url = "http://" + printer.host() + ":" + printer.port + "/" + path;
            uri = "ipp://" + printer.host() + ":" + printer.port + "/" + path;
            try {
                Ipp.Response r = Ipp.send(url, new Ipp.Request(Ipp.GET_PRINTER_ATTRIBUTES, uri).finish(), null);
                if (r.ok()) return r;
                last = new IOException("IPP " + Integer.toHexString(r.status));
            } catch (java.net.ConnectException | java.net.SocketTimeoutException e) {
                throw new IOException("الطابعة لا تستجيب. تأكد أنها على نفس شبكة Wi-Fi");
            } catch (IOException e) {
                last = e;
            }
        }
        throw new IOException("الطابعة لا تدعم IPP: " + (last == null ? "" : last.getMessage()));
    }

    private void ipp() throws IOException {
        Ipp.Response cap = capabilities();
        String formats = "document-format-supported";
        boolean plainPdf = pages.pdf != null && o.pages.size() == pages.count() && o.rotate == 0 && !o.fill && !o.gray
                && !o.reverse && o.media.isEmpty();
        if (cap.supports(formats, "application/pdf")) {
            byte[] data;
            if (plainPdf) {
                data = Pages.read(pages.pdf);
            } else {
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                writePdf(b);
                data = b.toByteArray();
            }
            submit(cap, "application/pdf", data, o.copies);
        } else if (cap.supports(formats, "image/pwg-raster")) {
            driverless(cap, false);
        } else if (cap.supports(formats, "image/urf")) {
            driverless(cap, true);
        } else if (cap.supports(formats, "image/jpeg")) {
            for (int index : o.pages) {
                int[] s = paper(200);
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                sheet(index, s[0], s[1], 0).compress(Bitmap.CompressFormat.JPEG, 92, b);
                submit(cap, "image/jpeg", b.toByteArray(), o.copies);
            }
        } else if (cap.supports(formats, "application/vnd.hp-PCL")) {
            for (int index : o.pages) {
                int[] s = paper(300);
                submit(cap, "application/vnd.hp-PCL",
                        Encoders.pcl(raster(sheet(index, s[0] - 150, s[1] - 150, 0)), o.dither, 300, o.copies, !o.letter), 1);
            }
        } else {
            throw new IOException("صيغ هذه الطابعة غير مدعومة مباشرة. استخدم زر «طباعة عبر أندرويد»");
        }
    }

    private void driverless(Ipp.Response cap, boolean urf) throws IOException {
        int dpi = 0;
        boolean color;
        if (urf) {
            boolean srgb = false;
            for (String v : cap.all("urf-supported")) {
                if (v.startsWith("SRGB24")) srgb = true;
                if (v.startsWith("RS"))
                    for (String d : v.substring(2).split("-"))
                        if (dpi == 0 || Integer.parseInt(d) == 300) dpi = Integer.parseInt(d);
            }
            color = srgb && !o.gray;
        } else {
            for (String v : cap.all("pwg-raster-document-resolution-supported")) {
                int d = Integer.parseInt(v.split("x")[0]);
                if (dpi == 0 || d == 300) dpi = d;
            }
            List<String> types = cap.all("pwg-raster-document-type-supported");
            color = types.contains("srgb_8") && (!o.gray || !types.contains("sgray_8"));
        }
        if (dpi == 0) dpi = 300;
        if (dpi > 600) throw new IOException("دقة هذه الطابعة أعلى مما يدعمه التطبيق");
        boolean duplex = o.duplex && cap.supports("sides-supported", "two-sided-long-edge");
        String back = cap.all("pwg-raster-document-sheet-back").toString();
        boolean turnBack = duplex && !urf && back.contains("rotated");
        int[] s = paper(dpi);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DriverlessRaster writer = new DriverlessRaster(bytes, urf, color, duplex, dpi, o.pages.size());
        for (int i = 0; i < o.pages.size(); i++) {
            Bitmap b = sheet(o.pages.get(i), s[0], s[1], dpi / 6);
            if (turnBack && i % 2 == 1) {
                Matrix m = new Matrix();
                m.postRotate(180);
                b = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, false);
            }
            writer.page(raster(b), media());
            if (bytes.size() > 60_000_000) throw new IOException("المستند كبير. اطبع صفحات أقل في كل مرة");
        }
        submit(cap, urf ? "image/urf" : "image/pwg-raster", bytes.toByteArray(), o.copies);
    }

    private String media() {
        if (!o.media.isEmpty()) return o.media;
        return o.letter ? "na_letter_8.5x11in" : "iso_a4_210x297mm";
    }

    private void submit(Ipp.Response cap, String format, byte[] data, int copies) throws IOException {
        int most = 1;
        for (String v : cap.all("copies-supported")) {
            String[] range = v.split("-");
            most = Integer.parseInt(range[range.length - 1]);
        }
        int jobs = copies <= most ? 1 : copies;
        for (int i = 0; i < jobs; i++) {
            Ipp.Request r = new Ipp.Request(Ipp.PRINT_JOB, uri);
            r.string(0x42, "requesting-user-name", "android");
            r.string(0x42, "job-name", "طباعتي");
            r.string(0x49, "document-format", format);
            r.group(0x02);
            if (jobs == 1 && copies > 1) r.integer(0x21, "copies", copies);
            if (o.duplex && cap.supports("sides-supported", "two-sided-long-edge"))
                r.string(0x44, "sides", "two-sided-long-edge");
            if (o.gray && cap.supports("print-color-mode-supported", "monochrome"))
                r.string(0x44, "print-color-mode", "monochrome");
            if (cap.supports("media-supported", media())) r.string(0x44, "media", media());
            if (o.quality > 0 && cap.supports("print-quality-supported", String.valueOf(o.quality)))
                r.integer(0x23, "print-quality", o.quality);
            Ipp.Response answer = Ipp.send(url, r.finish(), data);
            if (!answer.ok())
                throw new IOException("رفضت الطابعة المهمة (IPP " + Integer.toHexString(answer.status) + ") "
                        + answer.all("status-message"));
        }
    }
}
