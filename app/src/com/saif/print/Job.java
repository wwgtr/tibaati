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
import com.saif.print.core.Plan;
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
        public int copies = 1, rotate, quality, finishing, faces;
        /** 0 colour, 1 grey, 2 black and white. */
        public int color;
        /** 0 follows the page, 1 upright, 2 sideways. */
        public int orientation;
        public int perSheet = 1, poster = 1, scale = 100, margin, brightness, contrast, saturation;
        public boolean duplex, shortEdge, fill, dither = true, letter, cut = true, collate = true;
        public boolean reverse, numbers, stamp, mirror, negative, border, booklet, rtl = true;
        /** Both sides by hand: the fronts first, then the paper turned over and the backs. */
        public boolean manualDuplex;
        /** Photos to the edge of the paper, where the printer can. */
        public boolean borderless;
        public String watermark = "", header = "", media = "", mediaType = "", tray = "", bin = "";
        /** IPP print-content-optimize ("photo", "text", ...) and printer-resolution ("600x600"); empty: the printer's. */
        public String optimize = "", resolution = "";
        public final List<Integer> pages = new ArrayList<>();

        /** The settings without the page list, one "name=value" a line, for keeping. */
        public String save() {
            StringBuilder b = new StringBuilder();
            for (java.lang.reflect.Field f : Options.class.getFields()) {
                if (f.getName().equals("pages")) continue;
                try {
                    b.append(f.getName()).append('=').append(String.valueOf(f.get(this)).replace('\n', ' ')).append('\n');
                } catch (IllegalAccessException impossible) {
                    throw new AssertionError(impossible);
                }
            }
            return b.toString();
        }

        public void load(String saved) {
            for (String line : saved.split("\n")) {
                int at = line.indexOf('=');
                if (at < 1) continue;
                try {
                    java.lang.reflect.Field f = Options.class.getField(line.substring(0, at));
                    String v = line.substring(at + 1);
                    if (f.getType() == int.class) f.setInt(this, Integer.parseInt(v));
                    else if (f.getType() == boolean.class) f.setBoolean(this, Boolean.parseBoolean(v));
                    else if (f.getType() == String.class) f.set(this, v);
                } catch (ReflectiveOperationException | NumberFormatException old) {
                    // A setting from another version.
                }
            }
        }

        public Options copy() {
            Options o = new Options();
            o.load(save());
            o.pages.addAll(pages);
            return o;
        }
    }

    /** The printer can only print one side: the app prints both sides by hand instead. */
    static final class NoDuplex extends IOException {
        NoDuplex() {
            super("الطابعة لا تطبع الوجهين تلقائياً");
        }
    }

    interface Progress {
        void update(String state);
    }

    /** The document's name, shown in the printer's queue. */
    String title = "طباعتي";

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
        com.saif.print.core.Journal.detail("الطابعة: " + printer.name + " · " + printer.connection + " · " + printer.address
                + ":" + printer.port + " · " + printer.language + " · المسار " + printer.path);
        com.saif.print.core.Journal.detail("الأوجه " + o.pages + " · الإعدادات: " + o.save().trim().replace('\n', ' '));
        if (printer.language.equals("IPP")) {
            if (!printer.connection.equals(Printer.WIFI))
                throw new IOException("IPP يعمل عبر Wi-Fi فقط. غيّر لغة الطابعة من الإعدادات");
            ipp();
        } else {
            direct();
        }
    }

    private void direct() throws IOException, InterruptedException {
        if (printer.language.equals("PDF")) {
            // Office printers that read PDF themselves: one file for all the pages.
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            writePdf(b);
            for (int i = 0; i < o.copies; i++) Transports.send(context, printer, b.toByteArray());
            return;
        }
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
        if (o.color > 0) {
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
                // Drawn finer the slower and better the chosen quality is.
                int fine = o.quality == 3 ? 2 : o.quality == 5 ? 4 : 3;
                Bitmap b = sheet(index, points[0] * fine, points[1] * fine, 0);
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
        com.saif.print.core.Journal.detail("الطابعة تقول: " + String.join(" / ", cap.all("printer-make-and-model"))
                + " · الحالة " + cap.all("printer-state") + " " + cap.all("printer-state-reasons")
                + "\n    الصيغ: " + cap.all("document-format-supported")
                + "\n    الوجهان: " + cap.all("sides-supported") + " · الألوان: " + cap.all("print-color-mode-supported")
                + "\n    الورق الموضوع: " + cap.all("media-ready") + " · الدقة: " + cap.all("printer-resolution-supported"));
        if (o.duplex && !cap.supports("sides-supported", sides())) throw new NoDuplex();
        String formats = "document-format-supported";
        boolean simple = pages.pdf != null && o.rotate == 0 && !o.fill && o.color == 0 && o.media.isEmpty() && !o.borderless;
        boolean plainPdf = simple && Plan.natural(o.pages, pages.count());
        // Some pages of the PDF in their own order: the printer picks them out, the text stays sharp.
        ranges = null;
        if (!plainPdf && simple && cap.supports("page-ranges-supported", "true") && ascending(o.pages)) {
            plainPdf = true;
            ranges = o.pages;
        }
        if (cap.supports(formats, "application/pdf")) {
            byte[] data;
            if (plainPdf) {
                com.saif.print.core.Journal.detail("يُرسل ملف PDF الأصلي" + (ranges == null ? "" : " مع الصفحات " + ranges));
                data = Pages.read(pages.pdf);
            } else {
                com.saif.print.core.Journal.detail("يُرسم PDF جديد بالإعدادات المختارة");
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                writePdf(b);
                data = b.toByteArray();
            }
            submit(cap, "application/pdf", data, o.copies);
        } else if (cap.supports(formats, "image/pwg-raster")) {
            com.saif.print.core.Journal.detail("الصيغة: PWG Raster (Mopria / IPP Everywhere)");
            driverless(cap, false);
        } else if (cap.supports(formats, "image/urf")) {
            com.saif.print.core.Journal.detail("الصيغة: URF (AirPrint)");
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

    private List<Integer> ranges;

    private static boolean ascending(List<Integer> list) {
        for (int i = 1; i < list.size(); i++) if (list.get(i) <= list.get(i - 1)) return false;
        return !list.isEmpty();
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
            color = srgb && o.color == 0;
        } else {
            for (String v : cap.all("pwg-raster-document-resolution-supported")) {
                int d = Integer.parseInt(v.split("x")[0]);
                if (dpi == 0 || d == 300) dpi = d;
            }
            List<String> types = cap.all("pwg-raster-document-type-supported");
            color = types.contains("srgb_8") && (o.color == 0 || !types.contains("sgray_8"));
        }
        // Speed: a draft uses the printer's lowest resolution, best quality its highest.
        if (o.quality == 3 || o.quality == 5) {
            List<Integer> all = new ArrayList<>();
            for (String v : cap.all(urf ? "urf-supported" : "pwg-raster-document-resolution-supported")) {
                String d = urf ? (v.startsWith("RS") ? v.substring(2) : "") : v.split("x")[0];
                for (String one : d.split("-")) {
                    try {
                        if (!one.isEmpty()) all.add(Integer.parseInt(one));
                    } catch (NumberFormatException ignored) { }
                }
            }
            all.removeIf(d -> d > 600);
            if (!all.isEmpty()) dpi = o.quality == 3 ? java.util.Collections.min(all) : java.util.Collections.max(all);
        }
        if (!o.resolution.isEmpty()) {
            int wanted = Integer.parseInt(o.resolution.split("x")[0]);
            if (cap.all(urf ? "urf-supported" : "pwg-raster-document-resolution-supported").toString().contains(String.valueOf(wanted)))
                dpi = wanted;
        }
        if (dpi == 0) dpi = 300;
        if (dpi > 600) dpi = 600;
        boolean duplex = o.duplex && cap.supports("sides-supported", sides());
        com.saif.print.core.Journal.detail("الرسم: " + dpi + " dpi · " + (color ? "ملون" : "رمادي") + " · وجهان: " + duplex);
        String back = cap.all("pwg-raster-document-sheet-back").toString();
        // How this printer wants the back of a sheet drawn (PWG 5102.4 sheet-back).
        int turn = 0;
        if (duplex && !urf) {
            if (back.contains("manual-tumble") && o.shortEdge) turn = 1;
            else if (back.contains("rotated") && !o.shortEdge) turn = 1;
            else if (back.contains("flipped")) turn = o.shortEdge ? 3 : 2;
        }
        com.saif.print.core.Journal.detail("الوجه الخلفي: " + back + " → " + new String[] {"كما هو", "مقلوب 180", "معكوس عمودياً", "معكوس أفقياً"}[turn]);
        int[] s = paper(dpi);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DriverlessRaster writer = new DriverlessRaster(bytes, urf, color, duplex, o.shortEdge, dpi, o.pages.size());
        for (int i = 0; i < o.pages.size(); i++) {
            Bitmap b = sheet(o.pages.get(i), s[0], s[1], o.borderless ? 0 : dpi / 6);
            if (turn > 0 && i % 2 == 1) {
                Matrix m = new Matrix();
                if (turn == 1) m.postRotate(180);
                else if (turn == 2) m.postScale(1, -1);
                else m.postScale(-1, 1);
                b = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, false);
            }
            writer.page(raster(b), media());
            if (bytes.size() > 60_000_000) throw new IOException("المستند كبير. اطبع صفحات أقل في كل مرة");
        }
        submit(cap, urf ? "image/urf" : "image/pwg-raster", bytes.toByteArray(), o.copies);
    }

    private String sides() {
        return o.shortEdge ? "two-sided-short-edge" : "two-sided-long-edge";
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
            r.string(0x42, "job-name", title);
            r.string(0x49, "document-format", format);
            r.group(0x02);
            if (jobs == 1 && copies > 1) r.integer(0x21, "copies", copies);
            if (ranges != null) {
                List<int[]> spans = new ArrayList<>();
                for (int page : ranges) {
                    if (!spans.isEmpty() && spans.get(spans.size() - 1)[1] == page) spans.get(spans.size() - 1)[1] = page + 1;
                    else spans.add(new int[] {page + 1, page + 1});
                }
                for (int k = 0; k < spans.size(); k++) r.range(k == 0 ? "page-ranges" : "", spans.get(k)[0], spans.get(k)[1]);
            }
            if (o.duplex && cap.supports("sides-supported", sides())) r.string(0x44, "sides", sides());
            String mode = o.color > 0 ? "monochrome" : "color";
            if (cap.supports("print-color-mode-supported", mode)) r.string(0x44, "print-color-mode", mode);
            boolean type = !o.mediaType.isEmpty() && cap.supports("media-type-supported", o.mediaType);
            if (type && o.duplex && o.mediaType.startsWith("photographic")) {
                // Printers turn only plain paper over.
                com.saif.print.core.Journal.detail("ورق الصور لا يُطبع على وجهين: أُرسل بلا نوع ورق");
                type = false;
            }
            boolean tray = !o.tray.isEmpty() && cap.supports("media-source-supported", o.tray);
            boolean edge = o.borderless && cap.supports("media-bottom-margin-supported", "0")
                    && cap.supports("media-left-margin-supported", "0");
            if (o.borderless && !edge) com.saif.print.core.Journal.detail("الطابعة لا تعلن طباعة بلا حواف");
            if (type || tray || edge) {
                // A paper type, tray or margin can only be asked for inside a media-col, with the size.
                float[] mm = Select.size(media());
                r.mediaCol(Math.round(mm[0] * 100), Math.round(mm[1] * 100), type ? o.mediaType : null, tray ? o.tray : null, edge);
            } else if (cap.supports("media-supported", media())) {
                r.string(0x44, "media", media());
            }
            if (o.quality > 0 && cap.supports("print-quality-supported", String.valueOf(o.quality)))
                r.integer(0x23, "print-quality", o.quality);
            if (!o.bin.isEmpty() && cap.supports("output-bin-supported", o.bin)) r.string(0x44, "output-bin", o.bin);
            if (o.finishing > 0 && cap.supports("finishings-supported", String.valueOf(o.finishing)))
                r.integer(0x23, "finishings", o.finishing);
            if (!o.optimize.isEmpty() && cap.supports("print-content-optimize-supported", o.optimize))
                r.string(0x44, "print-content-optimize", o.optimize);
            if (!o.resolution.isEmpty() && cap.supports("printer-resolution-supported", o.resolution)) {
                String[] xy = o.resolution.split("x");
                r.resolution("printer-resolution", Integer.parseInt(xy[0]), Integer.parseInt(xy[1]));
            }
            if (copies > 1 && cap.supports("multiple-document-handling-supported", "separate-documents-collated-copies"))
                r.string(0x44, "multiple-document-handling",
                        o.collate ? "separate-documents-collated-copies" : "separate-documents-uncollated-copies");
            Ipp.Response answer = Ipp.send(url, r.finish(), data);
            if (!answer.ok())
                throw new IOException("رفضت الطابعة المهمة (" + Ipp.statusName(answer.status) + ") "
                        + answer.all("status-message"));
            for (String id : answer.all("job-id")) jobIds.add(Integer.parseInt(id));
        }
    }

    private final List<Integer> jobIds = new ArrayList<>();

    /** Asks the printer how the last job goes until it ends, for at most three minutes. */
    void follow(Progress progress) throws InterruptedException {
        if (jobIds.isEmpty() || url == null) return;
        int id = jobIds.get(jobIds.size() - 1);
        String[] words = {"في الانتظار", "محجوزة", "تطبع الآن", "متوقفة", "أُلغيت", "فشلت", "اكتملت ✓"};
        String last = "";
        long end = System.currentTimeMillis() + 180_000;
        while (System.currentTimeMillis() < end) {
            Ipp.Response r;
            try {
                Ipp.Request q = new Ipp.Request(Ipp.GET_JOB_ATTRIBUTES, uri);
                q.integer(0x21, "job-id", id);
                q.string(0x42, "requesting-user-name", "android");
                r = Ipp.send(url, q.finish(), null);
            } catch (IOException e) {
                return;
            }
            if (!r.ok()) return;
            int state;
            try {
                state = Integer.parseInt(r.all("job-state").isEmpty() ? "0" : r.all("job-state").get(0));
            } catch (NumberFormatException e) {
                return;
            }
            StringBuilder text = new StringBuilder(state >= 3 && state <= 9 ? words[state - 3] : "حالة " + state);
            for (String reason : r.all("job-state-reasons")) {
                if (reason.equals("none") || reason.startsWith("job-") || reason.startsWith("processing-to")) continue;
                text.append(" · ").append(com.saif.print.core.Wifi.reason(reason));
            }
            if (!text.toString().equals(last)) {
                last = text.toString();
                String line = "المهمة " + id + ": " + last + " · " + r.all("job-state-reasons")
                        + (r.all("job-impressions-completed").isEmpty() ? "" : " · أوجه مطبوعة " + r.all("job-impressions-completed"));
                if (state == 8) com.saif.print.core.Journal.failed(line, null);
                else com.saif.print.core.Journal.detail(line);
                progress.update("المهمة: " + last);
            }
            if (state >= 7) return;
            Thread.sleep(2000);
        }
    }
}
