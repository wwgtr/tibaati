package com.saif.print;

import android.Manifest;
import android.app.PendingIntent;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.net.Uri;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.activity.EdgeToEdge;
import androidx.compose.ui.platform.ComposeView;

import com.saif.print.core.DeviceId;
import com.saif.print.core.Escl;
import com.saif.print.core.Ipp;
import com.saif.print.core.Journal;
import com.saif.print.core.Report;
import com.saif.print.core.Office;
import com.saif.print.core.Plan;
import com.saif.print.core.Select;
import com.saif.print.core.Wifi;
import com.saif.print.core.Presets;
import com.saif.print.ui.Actions;
import com.saif.print.ui.AppUiKt;
import com.saif.print.ui.Bar;
import com.saif.print.ui.Choice;
import com.saif.print.ui.Field;
import com.saif.print.ui.UiModel;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends ComponentActivity implements Actions {
    private static final int PICK = 1, SAVE = 3;
    private static final String USB_PERMISSION = "com.saif.print.USB";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Job.Options options = new Job.Options();

    private static final int CONTENT = 0, PREVIEW = 1;

    private FrameLayout root;
    private UiModel ui;
    private Printer printer;
    private Pages pages;
    private int generation;
    private volatile int drawing;
    private final ExecutorService net = Executors.newCachedThreadPool();
    private final Runnable redraw = this::showPreview;

    private final BroadcastReceiver usbAnswer = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (i.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) chooseUsb();
            else say("لم تُمنح صلاحية USB");
        }
    };

    /** The glass is drawn for a dark screen, whatever the phone is set to. */
    @Override
    protected void attachBaseContext(Context base) {
        Configuration c = new Configuration(base.getResources().getConfiguration());
        c.uiMode = (c.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | Configuration.UI_MODE_NIGHT_YES;
        super.attachBaseContext(base.createConfigurationContext(c));
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        EdgeToEdge.enable(this);
        Journal.open(getFilesDir());
        record(getApplicationContext());
        printer = Printer.load(this);
        ui = new UiModel(this, options, this);
        showPrinter();
        learn();

        // Web pages are drawn by a view behind the screen; Compose covers it.
        root = new FrameLayout(this);
        ComposeView screen = new ComposeView(this);
        root.addView(screen, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        AppUiKt.showApp(this, screen, ui);

        IntentFilter f = new IntentFilter(USB_PERMISSION);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(usbAnswer, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(usbAnswer, f);
        if (saved == null) received(getIntent());
    }

    private static boolean recording;

    /** A crash is written down before the app closes. */
    private static void record(Context c) {
        if (recording) return;
        recording = true;
        Journal.note("فُتح التطبيق · أندرويد " + Build.VERSION.RELEASE + " · " + Build.MANUFACTURER + " " + Build.MODEL);
        final Thread.UncaughtExceptionHandler system = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, e) -> {
            Journal.failed("توقف التطبيق", e);
            if (system != null) system.uncaughtException(thread, e);
        });
    }

    @Override
    public void rotate() {
        options.rotate = (options.rotate + 90) % 360;
        showPreview();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        received(intent);
    }

    @Override
    protected void onDestroy() {
        unregisterReceiver(usbAnswer);
        worker.shutdown();
        net.shutdownNow();
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    /** Content shared to the app, or opened with it. */
    private void received(Intent i) {
        if (i == null || i.getAction() == null) return;
        if (Intent.ACTION_SEND_MULTIPLE.equals(i.getAction())) {
            List<Uri> many = i.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (many != null && !many.isEmpty()) openMany(many);
        } else if (Intent.ACTION_SEND.equals(i.getAction())) {
            Uri u = i.getParcelableExtra(Intent.EXTRA_STREAM);
            String t = i.getStringExtra(Intent.EXTRA_TEXT);
            if (u != null) open(u);
            else if (t != null && t.startsWith("http") && !t.contains(" ")) html(null, t);
            else if (t != null) html(textHtml(t), null);
        } else if (Intent.ACTION_VIEW.equals(i.getAction()) && i.getData() != null) {
            open(i.getData());
        }
    }

    // ---- content ----

    @Override
    public void pickFile() {
        // The picker also shows Drive, OneDrive, Dropbox and any other cloud app on the phone.
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(i, PICK);
    }

    private boolean gridNext;

    @Override
    public void pickImages() {
        gridNext = true;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(i, PICK);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null) {
            gridNext = false;
            return;
        }
        if (request == PICK && data.getClipData() != null && data.getClipData().getItemCount() > 1) {
            List<Uri> many = new ArrayList<>();
            for (int k = 0; k < data.getClipData().getItemCount(); k++) many.add(data.getClipData().getItemAt(k).getUri());
            openMany(many);
            return;
        }
        if (data.getData() == null) return;
        if (request == PICK) open(data.getData());
        if (request == SAVE) writePdfTo(data.getData());
    }

    private void open(Uri uri) {
        // A file path handed in by another app could name this app's own files.
        if (!"content".equals(uri.getScheme())) {
            say("افتح الملف من زر «ملف» داخل التطبيق");
            return;
        }
        ui.setTab(PREVIEW);
        ui.setStatus("جارٍ فتح الملف…");
        final int mine = ++generation;
        worker.execute(() -> {
            try {
                String[] about = describe(uri);
                Journal.note("فتح ملف: " + about[0] + " (" + about[1] + ")");
                File f = File.createTempFile("input", ".bin", getCacheDir());
                Pages.copy(this, uri, f);
                load(Recent.keep(this, f, about[0]), about[0], about[1], mine);
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                fail(e);
            }
        });
    }

    /** The shown name and type of shared or picked content. */
    private String[] describe(Uri uri) {
        String name = "", type = getContentResolver().getType(uri);
        try (Cursor c = getContentResolver().query(uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) name = c.getString(0);
        } catch (RuntimeException unnamed) {
            // Some apps share content without a name.
        }
        return new String[] {name, type == null ? "" : type};
    }

    /** Several files at once: pictures become one document, page by page. */
    private void openMany(List<Uri> uris) {
        ui.setTab(PREVIEW);
        ui.setStatus("جارٍ فتح " + uris.size() + " ملفات…");
        final int mine = ++generation;
        worker.execute(() -> {
            try {
                List<File> pictures = new ArrayList<>();
                for (Uri u : uris) {
                    if (!"content".equals(u.getScheme())) continue;
                    String[] about = describe(u);
                    File f = File.createTempFile("input", ".bin", getCacheDir());
                    Pages.copy(this, u, f);
                    File kept = Recent.keep(this, f, about[0]);
                    if (about[1].startsWith("image/") || isPicture(about[0])) pictures.add(kept);
                    else Journal.note("تُرك ملف ليس صورة من الملفات المتعددة: " + about[0]);
                }
                Journal.note("فتح " + uris.size() + " ملفات، منها " + pictures.size() + " صورة");
                if (pictures.isEmpty()) throw new IOException("اختر صوراً عند فتح عدة ملفات معاً، أو افتح المستندات واحداً واحداً");
                ready(Pages.images(pictures), mine);
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                fail(e);
            }
        });
    }

    private static boolean isPicture(String name) {
        return name.toLowerCase().matches(".*\\.(jpe?g|png|gif|webp|bmp|heic|heif)$");
    }

    private String contentName = "طباعتي";

    /** A file already in the app: read as what its name and type say it is. */
    private void load(File f, String shown, String type, int mine) throws IOException {
        String name = shown.toLowerCase();
        main.post(() -> contentName = shown.isEmpty() ? "طباعتي" : shown);
        if (type.equals("application/pdf") || name.endsWith(".pdf")) {
            ready(Pages.pdf(f), mine);
        } else if (type.startsWith("image/") || isPicture(name)) {
            ready(Pages.images(Collections.singletonList(f)), mine);
        } else if (name.endsWith(".docx") || name.endsWith(".xlsx") || name.endsWith(".pptx")) {
            String html;
            try (InputStream in = new FileInputStream(f)) {
                html = name.endsWith(".docx") ? Office.docx(in) : name.endsWith(".xlsx") ? Office.xlsx(in) : Office.pptx(in);
            }
            main.post(() -> html(html, null));
        } else if (name.endsWith(".doc") || name.endsWith(".xls") || name.endsWith(".ppt")) {
            throw new IOException("صيغة Office القديمة غير مدعومة. احفظ الملف بصيغة docx أو xlsx أو pptx أو PDF");
        } else if (type.startsWith("text/") || name.endsWith(".txt") || name.endsWith(".csv") || name.endsWith(".html")
                || name.endsWith(".htm")) {
            if (f.length() > 1_000_000) throw new IOException("الملف النصي كبير جداً");
            String s = new String(Pages.read(f), "UTF-8");
            String html = type.equals("text/html") || name.endsWith(".html") || name.endsWith(".htm") ? s : textHtml(s);
            main.post(() -> html(html, null));
        } else {
            throw new IOException("الصيغة غير مدعومة (" + type + "). احفظ الملف PDF ثم اطبعه");
        }
    }

    @Override
    public void recentFiles() {
        List<Choice> choices = new ArrayList<>();
        java.text.DateFormat when = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT);
        for (File f : Recent.all(this)) {
            String name = Recent.name(f);
            choices.add(new Choice(name + "\n" + when.format(new java.util.Date(f.lastModified())), false, false, () -> {
                ui.setTab(PREVIEW);
                final int mine = ++generation;
                worker.execute(() -> {
                    try {
                        Journal.note("فتح من ملفاتي: " + name);
                        load(f, name, "", mine);
                    } catch (IOException | RuntimeException | OutOfMemoryError e) {
                        fail(e);
                    }
                });
            }));
        }
        if (!choices.isEmpty()) {
            choices.add(new Choice("مسح القائمة", false, false, () -> {
                Recent.clear(this);
                say("مُسحت ملفاتي");
            }));
        }
        choices.add(close("إغلاق"));
        ui.show("ملفاتي", Collections.emptyList(), choices,
                Collections.singletonList(choices.size() == 1 ? "لا توجد ملفات بعد. كل ملف تفتحه يُحفظ هنا"
                        : "آخر الملفات التي فتحتها أو شاركتها مع التطبيق"),
                Collections.emptyList());
    }

    private static String textHtml(String s) {
        StringBuilder b = new StringBuilder("<!DOCTYPE html><meta charset=\"utf-8\"><body style=\"margin:16px;font:16px sans-serif\">"
                + "<div dir=\"auto\" style=\"white-space:pre-wrap;word-wrap:break-word\">");
        Office.escape(s, b);
        return b.append("</div>").toString();
    }

    private void html(String html, String address) {
        ui.setTab(PREVIEW);
        ui.setStatus("جارٍ تجهيز المعاينة…");
        final int mine = ++generation;
        int css = 794, out = 1654;
        float ratio = 297f / 210;
        if (printer.thermal()) {
            css = printer.dots <= 384 ? 280 : 400;
            out = printer.dots;
            ratio = 0;
        } else if (printer.label()) {
            css = 320;
            out = printer.labelW * 8;
            ratio = printer.labelH / (float) printer.labelW;
        }
        HtmlPages.render(this, root, html, address, css, out, ratio, new HtmlPages.Done() {
            @Override public void pages(List<File> files) {
                ready(Pages.images(files), mine);
            }

            @Override public void failed(String why) {
                Journal.failed(why, null);
                ui.setStatus(why);
            }
        });
    }

    @Override
    public void writeText() {
        Field e = new Field("النص", "", Field.LINES);
        ui.show("اكتب النص", Collections.singletonList(e),
                Collections.singletonList(new Choice("معاينة", true, false, () -> html(textHtml(e.getText()), null))));
    }

    @Override
    public void webPage() {
        ui.setBrowser(true);
    }

    @Override
    public void printWeb(String address) {
        Journal.note("طباعة صفحة من المتصفح: " + address);
        html(null, address);
    }

    private void webAddress() {
        Field e = new Field("عنوان الصفحة، مثل example.com", "", Field.ADDRESS);
        ui.show("صفحة ويب", Collections.singletonList(e), Collections.singletonList(new Choice("معاينة", true, false, () -> {
            String a = e.getText().trim();
            if (a.isEmpty()) return;
            html(null, a.contains("://") ? a : "https://" + a);
        })));
    }

    @Override
    public void receipt() {
        Field shop = new Field("اسم المحل", "", Field.LINE);
        Field items = new Field("المواد، كل سطر: الاسم ; العدد ; السعر", "", Field.LINES);
        Field note = new Field("ملاحظة أسفل الإيصال", "شكراً لزيارتكم", Field.LINE);
        ui.show("إيصال", java.util.Arrays.asList(shop, items, note), Collections.singletonList(new Choice("معاينة", true, false, () -> {
            StringBuilder b = new StringBuilder("<!DOCTYPE html><meta charset=\"utf-8\"><body dir=\"rtl\" style=\"margin:6px;"
                    + "font:16px sans-serif\"><h2 style=\"text-align:center\">");
            Office.escape(shop.getText(), b);
            b.append("</h2><p>").append(android.text.format.DateFormat.format("yyyy-MM-dd HH:mm", new java.util.Date()))
                    .append("</p><table style=\"width:100%;border-collapse:collapse\"><tr style=\"border-bottom:2px solid #000\">"
                            + "<th>المادة</th><th>العدد</th><th>المبلغ</th></tr>");
            java.math.BigDecimal total = java.math.BigDecimal.ZERO;
            for (String line : items.getText().split("\n")) {
                if (line.trim().isEmpty()) continue;
                String[] p = line.split("[;؛]");
                try {
                    java.math.BigDecimal n = new java.math.BigDecimal(digits(p[1])), price = new java.math.BigDecimal(digits(p[2]));
                    java.math.BigDecimal sum = n.multiply(price);
                    total = total.add(sum);
                    b.append("<tr><td>");
                    Office.escape(p[0].trim(), b);
                    b.append("</td><td>").append(n.toPlainString()).append("</td><td>").append(sum.toPlainString()).append("</td></tr>");
                } catch (RuntimeException bad) {
                    say("سطر غير مفهوم: " + line);
                    return;
                }
            }
            b.append("</table><h3>المجموع: ").append(total.toPlainString()).append("</h3><p style=\"text-align:center\">");
            Office.escape(note.getText(), b);
            html(b.append("</p>").toString(), null);
        })));
    }

    /** Arabic-Indic digits and separators as BigDecimal reads them. */
    private static String digits(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.trim().toCharArray()) {
            if (c >= '٠' && c <= '٩') b.append((char) ('0' + c - '٠'));
            else if (c == '٫') b.append('.');
            else if (c != ',' && c != '٬') b.append(c);
        }
        return b.toString();
    }

    @Override
    public void barcode() {
        Field e = new Field("النص أو الرقم", "", Field.LINE);
        ui.show("باركود أو QR", Collections.singletonList(e), java.util.Arrays.asList(
                new Choice("رمز QR", true, false, () -> makeCode(e.getText(), true)),
                new Choice("باركود 128", false, false, () -> makeCode(e.getText(), false))));
    }

    private void makeCode(String s, boolean qr) {
        if (s.isEmpty()) return;
        try {
            Bitmap b = qr ? Barcodes.qr(s) : Barcodes.code128(s);
            File f = File.createTempFile("code", ".png", getCacheDir());
            try (OutputStream out = new FileOutputStream(f)) {
                b.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
            ready(Pages.images(Collections.singletonList(f)), ++generation);
        } catch (IOException | IllegalArgumentException e) {
            say(qr ? "النص طويل جداً لرمز QR" : "الباركود يقبل الحروف الإنجليزية والأرقام فقط");
        }
    }

    /** New content; a slower earlier one that finishes after it is dropped. */
    private void ready(Pages p, int mine) {
        main.post(() -> {
            if (mine != generation || isDestroyed()) {
                p.close();
                return;
            }
            // The old pages close on the worker, after anything still reading them.
            Pages old = pages;
            pages = p;
            if (old != null) worker.execute(old::close);
            options.rotate = 0;
            // Another document: the old pictures are not shown while it is drawn.
            drawing++;
            ui.getPages().clear();
            Journal.done("جُهز المحتوى: " + p.count() + " صفحة");
            if (gridNext) {
                gridNext = false;
                int each = p.count() <= 2 ? 2 : p.count() <= 4 ? 4 : p.count() <= 6 ? 6 : 9;
                options.perSheet = each;
                options.booklet = false;
                options.poster = 1;
                say("وُضعت " + each + " صور في كل ورقة. غيّرها من «تخطيط الصفحات»");
            }
            ui.content(p.count());
            ui.setTab(PREVIEW);
            showPreview();
        });
    }

    /** The paper in millimetres, or null on a receipt roll. */
    private float[] paper(Job.Options o) {
        if (printer.thermal()) return null;
        if (printer.label()) return new float[] {printer.labelW, printer.labelH};
        float[] chosen = Select.size(o.media);
        if (chosen != null) return chosen;
        return o.letter ? new float[] {215.9f, 279.4f} : new float[] {210, 297};
    }

    /** The job's pages and settings as chosen now, or null if no page is chosen. */
    private Pages prepare(Job.Options job, boolean forScreen) {
        List<Integer> chosen = new ArrayList<>(ui.chosen());
        if (chosen.isEmpty()) return null;
        if (job.reverse) Collections.reverse(chosen);
        float[] paper = paper(job);
        job.pages.clear();
        boolean laid = !Layout.plain(job) || (paper != null && pages.pdf == null) || (paper != null && job.booklet);
        if (!laid) {
            job.pages.addAll(chosen);
            return pages;
        }
        Pages sheets = Layout.compose(pages, chosen, job, paper, forScreen);
        for (int i = 0; i < sheets.count(); i++) job.pages.add(i);
        // Drawn into the sheets already.
        job.rotate = 0;
        job.fill = false;
        return sheets;
    }

    @Override
    public void refresh() {
        main.removeCallbacks(redraw);
        main.postDelayed(redraw, 200);
    }

    private void showPreview() {
        if (pages == null) return;
        final Job.Options job = options.copy();
        final Pages shown = prepare(job, true);
        if (shown == null) {
            drawing++;
            ui.getPages().clear();
            ui.setStatus("لم تحدد أي صفحة للطباعة");
            return;
        }
        final List<Integer> sheets = Plan.faces(job.pages, job.faces);
        ui.setStatus("الصفحات المحددة: " + ui.chosen().size() + " · أوجه الورق: " + sheets.size());
        final int mine = ++drawing;
        worker.execute(() -> {
            final int count = Math.min(sheets.size(), 6);
            // A newer change stops this drawing: each new picture takes the old one's place.
            for (int i = 0; i < count && mine == drawing; i++) {
                try {
                    Bitmap picture = shown.page(sheets.get(i), 700);
                    final int at = i;
                    main.post(() -> {
                        if (mine != drawing) return;
                        if (at < ui.getPages().size()) ui.getPages().set(at, picture);
                        else ui.getPages().add(picture);
                        if (at == count - 1) {
                            while (ui.getPages().size() > count) ui.getPages().remove(ui.getPages().size() - 1);
                        }
                    });
                } catch (IOException | RuntimeException | OutOfMemoryError e) {
                    fail(e);
                    return;
                }
            }
        });
    }

    /** One source page for the thumbnails and the viewer; null if it cannot be drawn. Any thread. */
    @Override
    public Bitmap render(int index, int width) {
        Pages p = pages;
        if (p == null || index >= p.count()) return null;
        try {
            Bitmap b = p.page(index, width);
            return b;
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    // ---- printing ----

    @Override
    public void print(boolean system) {
        if (pages == null) {
            say("اختر محتوى أولاً");
            return;
        }
        if (!system && !printer.chosen()) {
            say("اختر طابعة أولاً");
            return;
        }
        if (ui.getBusy()) return;
        final Job.Options o = options.copy();
        // Pages in booklet order only make a booklet printed on both sides.
        if (o.booklet) {
            o.duplex = true;
            o.shortEdge = true;
        }
        final Pages ready = prepare(o, false);
        if (ready == null) {
            say("حدد صفحة واحدة على الأقل");
            return;
        }
        List<Integer> list = Plan.faces(o.pages, o.faces);
        // The app repeats the pages where the printer cannot, or cannot in the order asked.
        if (!system && o.copies > 1 && (!printer.language.equals("IPP") || (!o.collate && !o.duplex))) {
            list = Plan.copies(list, o.copies, o.collate);
            o.copies = 1;
        }
        o.pages.clear();
        o.pages.addAll(list);
        if (list.isEmpty()) {
            say("لا توجد أوجه للطباعة بهذا الاختيار");
            return;
        }
        if (system) {
            Job job = new Job(this, printer, ready, o);
            job.title = contentName;
            Journal.note("طباعة عبر أندرويد: " + o.pages.size() + " وجه");
            SystemPrint.print(this, job, o.pages.size(), () -> { });
            return;
        }
        // Receipt, label and PCL printers print one side: both sides are then done by hand.
        if (o.manualDuplex || (o.duplex && !printer.language.equals("IPP") && !printer.language.equals("PDF"))) {
            o.duplex = false;
            manualDuplex(ready, o);
            return;
        }
        send(ready, o, "", null);
    }

    /** Sends one job and follows it at the printer. after runs once the printer has finished it. */
    private void send(final Pages ready, final Job.Options o, String stage, final Runnable after) {
        setBusy(true);
        ui.setStatus("جارٍ الإرسال إلى الطابعة…" + stage);
        final String what = printer.name + " · " + printer.connection + " · " + printer.language
                + " · أوجه: " + o.pages.size() + " · نسخ: " + o.copies + stage;
        Journal.note("بدء الطباعة: " + what);
        final Printer target = printer;
        final String title = contentName;
        worker.execute(() -> {
            long start = System.currentTimeMillis();
            try {
                Printer reachable = withIpv4(target);
                Job job = new Job(this, reachable, ready, o);
                job.title = title;
                job.print();
                Journal.done("أُرسلت للطابعة خلال " + (System.currentTimeMillis() - start) / 1000 + " ث: " + what);
                main.post(() -> {
                    ui.setStatus("أُرسلت المهمة إلى الطابعة");
                    setBusy(false);
                });
                job.follow(state -> main.post(() -> ui.setStatus(state)));
                if (after != null) main.post(after);
            } catch (Job.NoDuplex e) {
                Journal.note("الطابعة لا تعلن الطباعة على الوجهين: سيُطبع الوجهان يدوياً");
                main.post(() -> {
                    setBusy(false);
                    Job.Options one = o.copy();
                    one.duplex = false;
                    manualDuplex(ready, one);
                });
            } catch (IOException | InterruptedException | RuntimeException | OutOfMemoryError e) {
                fail(e);
                main.post(() -> setBusy(false));
            }
        });
    }

    /**
     * Both sides on a printer that prints one: the front of every sheet, then, once the paper is
     * turned over and put back, the backs. An odd last page gets a white back.
     */
    private void manualDuplex(Pages source, Job.Options o) {
        Pages ready = Pages.padded(source);
        int blank = source.count();
        List<Integer> one = new ArrayList<>(o.pages);
        if (one.size() % 2 == 1) one.add(blank);
        List<Integer> fronts = new ArrayList<>(), backs = new ArrayList<>();
        int copies = Math.max(1, o.copies);
        for (int c = 0; c < copies; c++) {
            for (int i = 0; i < one.size(); i++) (i % 2 == 0 ? fronts : backs).add(one.get(i));
        }
        Job.Options first = o.copy();
        first.duplex = false;
        first.manualDuplex = false;
        first.copies = 1;
        first.pages.clear();
        first.pages.addAll(fronts);
        Journal.note("الوجهان يدوياً: " + fronts.size() + " ورقة");
        say("تُطبع الأوجه الأمامية أولاً");
        send(ready, first, " (الأمامية)", () -> askFlip(ready, first, backs));
    }

    private void askFlip(Pages ready, Job.Options first, List<Integer> backs) {
        Runnable[] back = new Runnable[2];
        for (int k = 0; k < 2; k++) {
            final boolean reversed = k == 1;
            back[k] = () -> {
                Job.Options second = first.copy();
                second.pages.clear();
                second.pages.addAll(backs);
                if (reversed) Collections.reverse(second.pages);
                Journal.note("الخلفية" + (reversed ? " بترتيب معكوس" : ""));
                send(ready, second, " (الخلفية)", null);
            };
        }
        ui.show("اقلب الورق", Collections.emptyList(), java.util.Arrays.asList(
                new Choice("اطبع الخلفية", true, false, back[0]),
                new Choice("اطبع الخلفية بترتيب معكوس", false, false, back[1]),
                new Choice("إلغاء", false, false, () -> Journal.note("أُلغيت الخلفية"))),
                java.util.Arrays.asList(
                        "انتهت الأوجه الأمامية: " + backs.size() + " ورقة.",
                        "خذ الأوراق كما خرجت، واقلبها على الوجه الفارغ، وأعدها إلى درج الورق.",
                        "إذا خرجت الصفحات بترتيب خاطئ فاختر «بترتيب معكوس» في المرة القادمة.",
                        "أول مرة: جرّب بورقتين حتى تعرف الاتجاه الصحيح لطابعتك."),
                Collections.emptyList());
    }

    @Override
    public void savePdf() {
        if (pages == null) {
            say("اختر محتوى أولاً");
            return;
        }
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/pdf").putExtra(Intent.EXTRA_TITLE, "طباعتي.pdf"), SAVE);
    }

    private void writePdfTo(Uri uri) {
        if (pages == null) return;
        final Job.Options o = options.copy();
        final Pages ready = prepare(o, false);
        if (ready == null) {
            say("حدد صفحة واحدة على الأقل");
            return;
        }
        final Job job = new Job(this, printer, ready, o);
        worker.execute(() -> {
            try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                if (out == null) throw new IOException("تعذر الحفظ");
                job.writePdf(out);
                Journal.done("حُفظ ملف PDF");
                main.post(() -> say("حُفظ ملف PDF"));
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                fail(e);
            }
        });
    }

    private void setBusy(boolean b) {
        ui.setBusy(b);
    }

    // ---- printers ----

    private void showPrinter() {
        String how = printer.connection.equals(Printer.WIFI) ? "Wi-Fi"
                : printer.connection.equals(Printer.USB) ? "USB" : "بلوتوث";
        ui.setPrinterName(printer.chosen() ? printer.name : "لم تُختر طابعة");
        ui.setPrinterDetail(printer.chosen() ? how + " · " + printer.language : "اختر طريقة التوصيل");
    }

    private void use(Printer p) {
        printer = p;
        Journal.note("الطابعة: " + p.name + " · " + p.connection + " · " + p.address + " · " + p.language);
        p.save(this);
        if (p.chosen()) p.keep(this, true);
        showPrinter();
        learn();
    }

    /** Asks a Wi-Fi printer, away from the screen, how fast it is and whether it turns paper over. */
    private void learn() {
        ui.setSpeeds(Collections.emptyList());
        ui.setPpm(0);
        ui.setPpmColor(0);
        ui.setAutoDuplex(printer.language.equals("IPP") ? -1 : 0);
        if (!printer.chosen() || !printer.connection.equals(Printer.WIFI) || !printer.language.equals("IPP")) return;
        final Printer p = printer;
        net.execute(() -> {
            try {
                Wifi.Printer a = connect(p);
                List<Integer> speeds = new ArrayList<>();
                for (String q : a.about.all("print-quality-supported")) {
                    try {
                        speeds.add(Integer.parseInt(q));
                    } catch (NumberFormatException ignored) { }
                }
                Collections.sort(speeds);
                int black = number(a.first("pages-per-minute")), color = number(a.first("pages-per-minute-color"));
                List<String> sides = a.about.all("sides-supported");
                boolean both = sides.contains("two-sided-long-edge") || sides.contains("two-sided-short-edge");
                Journal.detail("قدرات الطابعة: السرعات " + speeds + " · " + black + " ص/د · ملون " + color
                        + " · الوجهان " + sides);
                main.post(() -> {
                    if (printer != p && !printer.address.equals(p.address)) return;
                    ui.setSpeeds(speeds);
                    ui.setPpm(black);
                    ui.setPpmColor(color);
                    ui.setAutoDuplex(sides.isEmpty() ? -1 : both ? 1 : 0);
                });
            } catch (Exception e) {
                Journal.detail("تعذرت قراءة قدرات الطابعة: " + e);
            }
        });
    }

    private static int number(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void choose(String title, List<String> names, java.util.function.IntConsumer picked) {
        List<Choice> choices = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            final int index = i;
            choices.add(new Choice(names.get(i), false, false, () -> picked.accept(index)));
        }
        ui.show(title, Collections.emptyList(), choices);
    }

    @Override
    public void searchWifi() {
        final NsdManager nsd = (NsdManager) getSystemService(Context.NSD_SERVICE);
        final List<Printer> found = new ArrayList<>();
        final ArrayDeque<NsdServiceInfo> queue = new ArrayDeque<>();
        final boolean[] resolving = {false};
        final Runnable[] next = new Runnable[1];
        next[0] = () -> {
            if (resolving[0] || queue.isEmpty()) return;
            resolving[0] = true;
            nsd.resolveService(queue.poll(), new NsdManager.ResolveListener() {
                @Override public void onResolveFailed(NsdServiceInfo s, int code) {
                    main.post(() -> {
                        resolving[0] = false;
                        next[0].run();
                    });
                }

                @Override public void onServiceResolved(NsdServiceInfo s) {
                    main.post(() -> {
                        Printer p = new Printer();
                        p.connection = Printer.WIFI;
                        p.name = s.getServiceName();
                        p.address = address(s);
                        p.port = s.getPort();
                        String kind = s.getServiceType();
                        boolean ipp = kind.contains("_ipp");
                        byte[] pdl = s.getAttributes().get("pdl");
                        String formats = pdl == null ? "" : new String(pdl, java.nio.charset.StandardCharsets.UTF_8).toLowerCase();
                        p.language = ipp ? "IPP" : formats.contains("application/pdf") ? "PDF" : "PCL";
                        if (kind.contains("_ipps")) Ipp.preferTls(p.host(), p.port);
                        byte[] path = s.getAttributes().get("rp");
                        if (path != null) p.path = new String(path, java.nio.charset.StandardCharsets.UTF_8);
                        if (kind.contains("_printer") && (path == null || p.path.isEmpty())) p.path = "lp";
                        byte[] ty = s.getAttributes().get("ty");
                        Journal.detail("وُجدت: " + p.name + " · " + kind + " · " + p.address + ":" + p.port
                                + (ty == null ? "" : " · " + new String(ty, java.nio.charset.StandardCharsets.UTF_8))
                                + (formats.isEmpty() ? "" : " · " + formats));
                        if (!p.address.isEmpty()) found.add(p);
                        resolving[0] = false;
                        next[0].run();
                    });
                }
            });
        };
        List<NsdManager.DiscoveryListener> listeners = new ArrayList<>();
        for (String type : new String[] {"_ipp._tcp", "_ipps._tcp", "_pdl-datastream._tcp", "_printer._tcp"}) {
            NsdManager.DiscoveryListener l = new NsdManager.DiscoveryListener() {
                @Override public void onStartDiscoveryFailed(String t, int c) { }
                @Override public void onStopDiscoveryFailed(String t, int c) { }
                @Override public void onDiscoveryStarted(String t) { }
                @Override public void onDiscoveryStopped(String t) { }
                @Override public void onServiceLost(NsdServiceInfo s) { }
                @Override public void onServiceFound(NsdServiceInfo s) {
                    main.post(() -> {
                        queue.add(s);
                        next[0].run();
                    });
                }
            };
            nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, l);
            listeners.add(l);
        }
        ui.setPrinterDetail("جارٍ البحث عن الطابعات…");
        say("جارٍ البحث لمدة 6 ثوانٍ");
        main.postDelayed(() -> {
            for (NsdManager.DiscoveryListener l : listeners) {
                try {
                    nsd.stopServiceDiscovery(l);
                } catch (IllegalArgumentException ignored) { }
            }
            if (isFinishing() || isDestroyed()) return;
            showPrinter();
            if (found.isEmpty()) {
                say("لم أجد طابعات. جرّب «إضافة بعنوان IP»");
                return;
            }
            List<String> names = new ArrayList<>();
            // One entry for each printer: IPP where it has it, else PDF, else PCL.
            java.util.Map<String, Printer> best = new java.util.LinkedHashMap<>();
            for (Printer p : found) {
                Printer had = best.get(p.address);
                if (had == null || rank(p) < rank(had)) best.put(p.address, p);
            }
            final List<Printer> each = new ArrayList<>(best.values());
            for (Printer p : each) names.add(p.name + " (" + p.language + (p.port == 515 ? " · LPD" : "") + ")");
            Journal.note("البحث وجد " + each.size() + " طابعة");
            choose("الطابعات في الشبكة", names, i -> pick(each.get(i)));
        }, 6000);
    }

    private static int rank(Printer p) {
        return p.language.equals("IPP") ? 0 : p.language.equals("PDF") ? 1 : p.port == 515 ? 3 : 2;
    }

    /**
     * The printer's IPv4 address first. A link-local IPv6 one (fe80::…%wlan0) cannot be put in a
     * URL on Android, and the printer prints only where the app can reach it.
     */
    private static String address(NsdServiceInfo s) {
        List<InetAddress> all = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 34) all.addAll(s.getHostAddresses());
        if (s.getHost() != null) all.add(s.getHost());
        for (InetAddress a : all) if (a instanceof Inet4Address) return a.getHostAddress();
        for (InetAddress a : all) if (!a.isLinkLocalAddress()) return a.getHostAddress().split("%")[0];
        return all.isEmpty() ? "" : all.get(0).getHostAddress();
    }

    private static String plain(String s) {
        return s.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    /** A printer kept with an IPv6 address: its IPv4 address, looked for on the network and kept. */
    private Printer withIpv4(final Printer p) throws IOException, InterruptedException {
        if (!p.connection.equals(Printer.WIFI) || !p.address.contains(":")) return p;
        String own = Wifi.localAddress();
        if (own == null) throw new IOException("الهاتف غير متصل بشبكة Wi-Fi");
        Journal.note("عنوان IPv6 لا يصلح، جارٍ البحث عن عنوان IPv4 للطابعة " + p.name);
        Printer named = null, only = null;
        int printers = 0;
        for (Wifi.Found f : Wifi.probe(Wifi.neighbours(own), new int[] {631}, 500)) {
            try {
                Wifi.Printer a = Wifi.connect(f.host, f.port, p.path);
                printers++;
                only = p.at(f.host, f.port);
                String said = plain(a.first("printer-info") + a.first("printer-name") + a.first("printer-make-and-model"));
                String want = plain(p.name);
                if (!want.isEmpty() && (said.contains(want) || want.contains(plain(a.first("printer-make-and-model")))))
                    named = only;
            } catch (IOException notIpp) {
                // Another device with the port open.
            }
        }
        final Printer found = named != null ? named : printers == 1 ? only : null;
        if (found == null)
            throw new IOException("لم أجد عنوان IPv4 للطابعة. ابحث عنها من جديد أو أدخل عنوانها من «عنوان IP»");
        Journal.done("عنوان الطابعة الجديد: " + found.address);
        main.post(() -> {
            if (printer.address.equals(p.address)) use(found);
        });
        return found;
    }

    @Override
    public void addByAddress() {
        Field e = new Field("عنوان IP، مثل 192.168.1.50 أو 192.168.1.50:9100 أو lpd://192.168.1.50/queue", "", Field.ADDRESS);
        ui.show("إضافة بعنوان IP", Collections.singletonList(e), Collections.singletonList(new Choice("إضافة", true, false, () -> {
            String a = e.getText().trim();
            if (a.isEmpty()) return;
            Printer p = new Printer();
            p.connection = Printer.WIFI;
            p.name = a;
            if (a.startsWith("lpd://")) {
                // A printer shared from a computer or a router: lpd://address/queue
                String rest = a.substring(6);
                int slash = rest.indexOf('/');
                p.address = slash < 0 ? rest : rest.substring(0, slash);
                p.path = slash < 0 ? "lp" : rest.substring(slash + 1);
                p.port = 515;
                p.language = "PCL";
            } else if (a.matches("[0-9.]+:\\d+")) {
                p.address = a.substring(0, a.indexOf(':'));
                p.port = Integer.parseInt(a.substring(a.indexOf(':') + 1));
                if (p.port != 631) p.language = "PCL";
            } else {
                p.address = a.replaceFirst("^(ipp|ipps|http|https)://", "").replaceAll("/.*$", "");
            }
            use(p);
            settings();
            printerInfo();
        })));
    }

    @Override
    public void chooseUsb() {
        UsbManager m = (UsbManager) getSystemService(Context.USB_SERVICE);
        List<UsbDevice> list = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (UsbDevice d : m.getDeviceList().values()) {
            if (Transports.printerInterface(d) == null) continue;
            list.add(d);
            names.add(d.getProductName() != null ? d.getProductName() : "USB " + Transports.usbId(d));
        }
        if (list.isEmpty()) {
            say("وصّل الطابعة بكابل OTG وشغّلها");
            return;
        }
        choose("طابعات USB", names, i -> {
            UsbDevice d = list.get(i);
            if (!m.hasPermission(d)) {
                int flags = Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0;
                m.requestPermission(d, PendingIntent.getBroadcast(this, 0,
                        new Intent(USB_PERMISSION).setPackage(getPackageName()), flags));
                return;
            }
            Printer p = new Printer();
            p.connection = Printer.USB;
            p.address = Transports.usbId(d);
            p.name = names.get(i);
            p.language = "ESCPOS";
            // What the printer says it speaks is better than a guess.
            String known = DeviceId.language(commands(m, d));
            if (!known.isEmpty()) p.language = known;
            use(p);
            settings();
            printerInfo();
        });
    }

    @Override
    public void chooseBluetooth() {
        if (Build.VERSION.SDK_INT >= 31
                && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.BLUETOOTH_CONNECT}, 2);
            return;
        }
        BluetoothManager m = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter a = m == null ? null : m.getAdapter();
        if (a == null || !a.isEnabled()) {
            say("شغّل البلوتوث أولاً");
            return;
        }
        List<BluetoothDevice> list = new ArrayList<>(a.getBondedDevices());
        if (list.isEmpty()) {
            say("اقرن الطابعة أولاً من إعدادات البلوتوث في الهاتف");
            return;
        }
        List<String> names = new ArrayList<>();
        for (BluetoothDevice d : list) names.add(d.getName() + "\n" + d.getAddress());
        choose("الأجهزة المقترنة", names, i -> {
            Printer p = new Printer();
            p.connection = Printer.BT;
            p.address = list.get(i).getAddress();
            p.name = list.get(i).getName();
            p.language = "ESCPOS";
            p.dots = 384;
            use(p);
            settings();
            printerInfo();
        });
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        if (code == 2 && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) chooseBluetooth();
    }

    @Override
    public void settings() {
        final Printer p = printer;
        String[] languages = {"IPP", "PDF", "ESCPOS", "TSPL", "ZPL", "PCL"};
        String[] labels = {"Wi-Fi حديثة (IPP · AirPrint · Mopria)", "مكتبية تقبل PDF مباشرة (9100 أو LPD)",
                "حرارية للإيصالات (ESC/POS)", "ملصقات TSPL", "ملصقات Zebra (ZPL)", "ليزر (PCL)"};
        Choice[] kind = new Choice[1], width = new Choice[1];
        Field w = new Field("عرض الملصق (mm)", String.valueOf(p.labelW), Field.SLIDER, 10, 120);
        Field h = new Field("ارتفاع الملصق (mm)", String.valueOf(p.labelH), Field.SLIDER, 10, 300);
        Field gap = new Field("الفراغ بين الملصقات (mm)", String.valueOf(p.gap), Field.SLIDER, 0, 20);
        Choice presets = new Choice("اختر من الطابعات المشهورة", false, true, () -> {
            List<String> names = new ArrayList<>();
            for (Presets.Model m : Presets.ALL) names.add(m.name + " — " + m.note);
            choose("الطرازات", names, i -> {
                Presets.Model m = Presets.ALL[i];
                p.language = m.language;
                p.dpi = m.dpi;
                if (m.dots > 0) p.dots = m.dots;
                if (m.labelW > 0) {
                    p.labelW = m.labelW;
                    p.labelH = m.labelH;
                    w.setText(String.valueOf(m.labelW));
                    h.setText(String.valueOf(m.labelH));
                }
                p.port = m.port > 0 ? m.port : m.language.equals("IPP") ? 631 : 9100;
                if (p.port == 515 && (p.path.isEmpty() || p.path.contains("/"))) p.path = "lp";
                use(p);
                kind[0].setLabel("نوع الطابعة: " + p.language);
                width[0].setLabel("عرض الورق الحراري: " + (p.dots <= 384 ? "58mm" : "80mm"));
                say("طُبقت إعدادات " + m.name);
            });
        });
        kind[0] = new Choice("نوع الطابعة: " + p.language, false, true,
                () -> choose("نوع الطابعة", java.util.Arrays.asList(labels), i -> {
                    p.language = languages[i];
                    // A printer reached by LPD keeps its port.
                    if (p.port != 515) p.port = i == 0 ? 631 : 9100;
                    kind[0].setLabel("نوع الطابعة: " + p.language);
                    use(p);
                }));
        width[0] = new Choice("عرض الورق الحراري: " + (p.dots <= 384 ? "58mm" : "80mm"), false, true, () -> {
            p.dots = p.dots <= 384 ? 576 : 384;
            width[0].setLabel("عرض الورق الحراري: " + (p.dots <= 384 ? "58mm" : "80mm"));
            use(p);
        });
        Choice save = new Choice("حفظ", true, false, () -> {
            p.labelW = Math.max(10, Math.min(120, number(w, p.labelW)));
            p.labelH = Math.max(10, Math.min(300, number(h, p.labelH)));
            p.gap = Math.max(0, Math.min(20, number(gap, p.gap)));
            use(p);
        });
        ui.show("إعدادات الطابعة", java.util.Arrays.asList(w, h, gap), java.util.Arrays.asList(presets, kind[0], width[0], save));
    }

    // ---- Wi-Fi tools ----

    private interface Work<T> {
        T run() throws Exception;
    }

    /** Asks the network away from the screen, and brings the answer back to it. */
    private <T> void ask(String waiting, Work<T> work, java.util.function.Consumer<T> then) {
        say(waiting);
        net.execute(() -> {
            try {
                T answer = work.run();
                Journal.done(waiting);
                main.post(() -> {
                    if (!isDestroyed()) then.accept(answer);
                });
            } catch (Exception e) {
                Journal.failed(waiting, e);
                String why = e instanceof java.net.SocketTimeoutException || e instanceof java.net.ConnectException
                        ? "الطابعة لا تستجيب. تأكد أنها على نفس شبكة Wi-Fi" : String.valueOf(e.getMessage());
                main.post(() -> say(why));
            }
        });
    }

    private boolean onWifi() {
        if (printer.chosen() && printer.connection.equals(Printer.WIFI)) return true;
        say("اختر طابعة Wi-Fi أولاً");
        return false;
    }

    private Wifi.Printer connect(Printer p) throws IOException, InterruptedException {
        p = withIpv4(p);
        return Wifi.connect(p.host(), p.language.equals("IPP") ? p.port : 631, p.path);
    }

    private static Choice close(String label) {
        return new Choice(label, true, false, () -> { });
    }

    private void pick(Printer p) {
        use(p);
        printerInfo();
    }

    private static String commands(UsbManager m, UsbDevice d) {
        String c = DeviceId.parse(Details.deviceId(m, d)).get("CMD");
        return c == null ? "" : c;
    }

    /** Everything the chosen printer tells about itself. */
    @Override
    public void printerInfo() {
        if (!printer.chosen()) {
            say("اختر طابعة أولاً");
            return;
        }
        final Printer p = printer;
        if (p.connection.equals(Printer.USB)) {
            UsbManager m = (UsbManager) getSystemService(Context.USB_SERVICE);
            for (UsbDevice d : m.getDeviceList().values()) {
                if (!Transports.usbId(d).equals(p.address)) continue;
                if (!m.hasPermission(d)) {
                    say("اختر طابعة USB من جديد ووافق على الإذن");
                    return;
                }
                ask("جارٍ قراءة معلومات الطابعة…", () -> Details.usb(m, d, p.language), lines -> showInfo(lines, null));
                return;
            }
            say("طابعة USB غير موصولة");
        } else if (p.connection.equals(Printer.BT)) {
            BluetoothManager m = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
            BluetoothAdapter a = m == null ? null : m.getAdapter();
            if (a == null || !a.isEnabled()) {
                say("شغّل البلوتوث أولاً");
                return;
            }
            try {
                showInfo(Details.bluetooth(a.getRemoteDevice(p.address), p), null);
            } catch (SecurityException e) {
                say("اسمح للتطبيق باستخدام البلوتوث");
            }
        } else {
            ask("جارٍ قراءة معلومات الطابعة…", () -> {
                try {
                    Wifi.Printer found = connect(p);
                    return new android.util.Pair<>(Report.lines(found), Report.everything(found.about));
                } catch (IOException noIpp) {
                    return new android.util.Pair<>(ports(p, noIpp.getMessage()), (List<String>) null);
                }
            }, r -> showInfo(r.first, r.second));
        }
    }

    /** For a network printer that does not answer IPP: what can still be found out. */
    private List<String> ports(Printer p, String why) throws InterruptedException {
        List<String> lines = new ArrayList<>();
        lines.add("العنوان: " + p.address + ":" + p.port);
        lines.add("⚠ " + why);
        lines.add("— المنافذ المفتوحة —");
        int[] ports = {9100, 631, 515, 80};
        String[] names = {"9100 طباعة خام", "631 ‏IPP", "515 ‏LPD", "80 صفحة الإعدادات"};
        boolean any = false, raw = false;
        for (int i = 0; i < ports.length; i++) {
            if (Wifi.probe(Collections.singletonList(p.address), new int[] {ports[i]}, 1500).isEmpty()) continue;
            lines.add(names[i]);
            any = true;
            raw |= ports[i] == 9100;
        }
        if (!any) lines.add("لا شيء. تأكد من العنوان ومن أن الهاتف على نفس الشبكة");
        if (raw) lines.add("للطباعة عبر 9100: من «إعدادات الطابعة ونوعها» اختر النوع (إيصالات أو ملصقات أو PCL)");
        return lines;
    }

    private void showInfo(List<String> lines, List<String> everything) {
        List<Choice> choices = new ArrayList<>();
        List<String> all = new ArrayList<>(lines);
        if (everything != null) {
            all.addAll(everything);
            choices.add(new Choice("كل ما ترسله الطابعة", false, true, () -> ui.show("كل الخصائص",
                    Collections.emptyList(), Collections.singletonList(close("إغلاق")), everything,
                    Collections.emptyList())));
        }
        choices.add(new Choice("مشاركة المعلومات", false, true, () -> startActivity(Intent.createChooser(
                new Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, String.join("\n", all)), "مشاركة"))));
        choices.add(close("إغلاق"));
        ui.show("معلومات الطابعة", Collections.emptyList(), choices, lines, Collections.emptyList());
    }

    @Override
    public void printerStatus() {
        if (!onWifi()) return;
        final Printer p = printer;
        ask("جارٍ سؤال الطابعة…", () -> connect(p), a -> {
            List<String> lines = new ArrayList<>();
            String model = a.first("printer-make-and-model");
            if (!model.isEmpty()) lines.add(model);
            lines.add("الحالة: " + a.state());
            for (String problem : a.problems()) lines.add("⚠ " + problem);
            if (!a.first("printer-location").isEmpty()) lines.add("المكان: " + a.first("printer-location"));
            if (!a.first("pages-per-minute").isEmpty()) lines.add("السرعة: " + a.first("pages-per-minute") + " صفحة بالدقيقة");
            List<Bar> bars = new ArrayList<>();
            for (Wifi.Supply s : a.supplies()) bars.add(new Bar(s.name, s.level, s.color));
            if (bars.isEmpty()) lines.add("الطابعة لا ترسل مستوى الحبر");
            ui.show("حالة الطابعة والحبر", Collections.emptyList(),
                    java.util.Arrays.asList(new Choice("تحديث", false, false, this::printerStatus), close("إغلاق")),
                    lines, bars);
        });
    }

    @Override
    public void printQueue() {
        if (!onWifi()) return;
        final Printer p = printer;
        ask("جارٍ قراءة طابور المهام…", () -> {
            Wifi.Printer a = connect(p);
            return new android.util.Pair<>(a, a.jobs());
        }, found -> {
            List<Choice> choices = new ArrayList<>();
            for (Wifi.Job j : found.second) {
                choices.add(new Choice("إلغاء: " + (j.name.isEmpty() ? "مهمة " + j.id : j.name) + " (" + j.state + ")",
                        false, false, () -> ask("جارٍ الإلغاء…", () -> {
                            found.first.cancel(j.id);
                            return true;
                        }, done -> say("أُلغيت المهمة"))));
            }
            choices.add(close("إغلاق"));
            ui.show("طابور المهام", Collections.emptyList(), choices,
                    Collections.singletonList(found.second.isEmpty() ? "لا توجد مهام منتظرة" : "اضغط مهمة لإلغائها"),
                    Collections.emptyList());
        });
    }

    @Override
    public void identify() {
        if (!onWifi()) return;
        final Printer p = printer;
        ask("جارٍ إرسال التنبيه…", () -> {
            connect(p).identify();
            return true;
        }, done -> say("ستومض الطابعة أو تصدر صوتاً"));
    }

    @Override
    public void scan() {
        if (!onWifi()) return;
        final boolean[] feeder = {false};
        Choice[] from = new Choice[1];
        from[0] = new Choice("المصدر: الزجاج", false, true, () -> {
            feeder[0] = !feeder[0];
            from[0].setLabel("المصدر: " + (feeder[0] ? "ملقم المستندات" : "الزجاج"));
        });
        ui.show("مسح ضوئي ونسخ", Collections.emptyList(), java.util.Arrays.asList(from[0],
                new Choice("ملون 300", true, false, () -> scanNow(true, 300, feeder[0])),
                new Choice("رمادي 300", false, false, () -> scanNow(false, 300, feeder[0])),
                new Choice("سريع 150", false, false, () -> scanNow(true, 150, feeder[0]))),
                Collections.singletonList("بعد المسح تظهر الصورة في المعاينة: اطبعها لتنسخها، أو احفظها PDF"),
                Collections.emptyList());
    }

    private void scanNow(boolean color, int dpi, boolean feeder) {
        final Printer p = printer;
        final int mine = ++generation;
        ask("جارٍ المسح، لا تفتح غطاء الطابعة…", () -> {
            String base = Escl.find(p.host(), new int[] {80, 8080, p.port});
            List<File> files = new ArrayList<>();
            for (byte[] page : Escl.scan(base, color, dpi, feeder)) {
                File f = File.createTempFile("scan", ".jpg", getCacheDir());
                try (OutputStream out = new FileOutputStream(f)) {
                    out.write(page);
                }
                files.add(f);
            }
            return files;
        }, files -> ready(Pages.images(files), mine));
    }

    @Override
    public void findOnNetwork() {
        ask("جارٍ فحص كل أجهزة الشبكة…", () -> {
            String own = Wifi.localAddress();
            if (own == null) throw new IOException("الهاتف غير متصل بشبكة Wi-Fi");
            List<Printer> out = new ArrayList<>();
            for (Wifi.Found f : Wifi.probe(Wifi.neighbours(own), new int[] {631, 9100}, 500)) {
                Printer p = new Printer();
                p.connection = Printer.WIFI;
                p.address = f.host;
                p.name = f.host;
                p.port = f.port;
                p.language = f.port == 631 ? "IPP" : "PCL";
                if (f.port == 631) {
                    try {
                        Wifi.Printer a = connect(p);
                        if (!a.first("printer-make-and-model").isEmpty()) p.name = a.first("printer-make-and-model");
                    } catch (IOException unnamed) {
                        // Keeps its address as its name.
                    }
                }
                out.add(p);
            }
            return out;
        }, found -> {
            if (found.isEmpty()) {
                say("لم أجد طابعة على المنفذين 631 و9100");
                return;
            }
            List<String> names = new ArrayList<>();
            for (Printer p : found) names.add(p.name + "\n" + p.address + ":" + p.port);
            choose("وُجدت في الشبكة", names, i -> pick(found.get(i)));
        });
    }

    @Override
    public void savedPrinters() {
        List<Choice> choices = new ArrayList<>();
        for (Printer p : Printer.saved(this)) {
            choices.add(new Choice(p.name + " · " + p.language, false, false, () -> pick(p)));
        }
        if (printer.chosen()) {
            choices.add(new Choice("حذف الطابعة الحالية من القائمة", false, false, () -> {
                printer.keep(this, false);
                printer = new Printer();
                printer.save(this);
                showPrinter();
            }));
        }
        ui.show("طابعاتي المحفوظة", Collections.emptyList(), choices,
                Collections.singletonList(choices.isEmpty() ? "لا توجد طابعات بعد" : "اضغط طابعة لاختيارها"),
                Collections.emptyList());
    }

    @Override
    public void printerPage() {
        if (!onWifi()) return;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("http://" + printer.host() + "/")));
        } catch (android.content.ActivityNotFoundException e) {
            say("لا يوجد متصفح");
        }
    }

    @Override
    public void testPage() {
        StringBuilder b = new StringBuilder("<!DOCTYPE html><meta charset=\"utf-8\"><body dir=\"rtl\" style=\"margin:14px;"
                + "font:16px sans-serif;-webkit-print-color-adjust:exact\"><h2>صفحة اختبار · طباعتي</h2><p>");
        Office.escape(printer.chosen() ? printer.name + " · " + printer.language : "بدون طابعة", b);
        b.append("</p>");
        for (String color : new String[] {"#00ffff", "#ff00ff", "#ffff00", "#000", "#f00", "#0c0", "#00f"}) {
            b.append("<div style=\"height:22px;margin:4px 0;background:").append(color).append("\"></div>");
        }
        b.append("<div style=\"height:30px;background:linear-gradient(to left,#000,#fff)\"></div>");
        for (int size : new int[] {8, 11, 14, 20}) {
            b.append("<p style=\"font-size:").append(size).append("px;margin:4px 0\">أبجد هوز حطي كلمن · ABC abc 0123456789</p>");
        }
        html(b.toString(), null);
    }

    @Override
    public void paperOptions() {
        if (printer.chosen() && printer.connection.equals(Printer.WIFI) && printer.language.equals("IPP")) {
            final Printer p = printer;
            ask("جارٍ قراءة مقاسات الطابعة…", () -> connect(p).about.all("media-supported"), this::showPaper);
        } else {
            showPaper(Collections.emptyList());
        }
    }

    private void showPaper(List<String> supported) {
        List<String> media = new ArrayList<>();
        for (String m : supported) if (!m.startsWith("custom_") && Select.size(m) != null) media.add(m);
        if (media.isEmpty()) {
            Collections.addAll(media, "iso_a4_210x297mm", "iso_a3_297x420mm", "iso_a5_148x210mm", "iso_a6_105x148mm",
                    "iso_b5_176x250mm", "na_letter_8.5x11in", "na_legal_8.5x14in", "na_index-4x6_4x6in", "na_5x7_5x7in",
                    "iso_dl_110x220mm");
        }
        List<Choice> choices = new ArrayList<>();
        for (String m : media) {
            float[] mm = Select.size(m);
            String name = m.split("_").length > 2 ? m.split("_")[1].toUpperCase() : m;
            choices.add(new Choice((m.equals(options.media) ? "✓ " : "") + name + " · " + Math.round(mm[0]) + "×"
                    + Math.round(mm[1]) + " مم", false, false, () -> ui.edit(o -> {
                o.media = m;
                return kotlin.Unit.INSTANCE;
            })));
        }
        ui.show("مقاس الورق", Collections.emptyList(), choices);
    }

    /** What only the printer itself can offer: paper type, tray, output, stapling. */
    @Override
    public void printerOptions() {
        if (!onWifi()) return;
        final Printer p = printer;
        ask("جارٍ قراءة إمكانيات الطابعة…", () -> connect(p).about, about -> {
            List<Choice> choices = new ArrayList<>();
            offer(choices, "نوع الورق", about.all("media-type-supported"), v -> options.mediaType = v, () -> options.mediaType);
            offer(choices, "درج السحب", about.all("media-source-supported"), v -> options.tray = v, () -> options.tray);
            offer(choices, "درج الإخراج", about.all("output-bin-supported"), v -> options.bin = v, () -> options.bin);
            if (about.supports("finishings-supported", "4")) finishing(choices, "تدبيس", 4);
            if (about.supports("finishings-supported", "5")) finishing(choices, "تثقيب", 5);
            List<String> lines = new ArrayList<>();
            lines.add("الوجهان: " + (about.supports("sides-supported", "two-sided-long-edge") ? "تدعمه" : "لا تدعمه، استخدم الوجهين يدوياً"));
            lines.add("الألوان: " + (about.supports("print-color-mode-supported", "color") ? "ملونة" : "أحادية"));
            if (choices.isEmpty()) lines.add("لا تعلن الطابعة خيارات إضافية");
            choices.add(close("تم"));
            ui.show("خيارات الطابعة", Collections.emptyList(), choices, lines, Collections.emptyList());
        });
    }

    private void offer(List<Choice> to, String title, List<String> values,
                       java.util.function.Consumer<String> set, java.util.function.Supplier<String> get) {
        if (values.isEmpty()) return;
        Choice[] c = new Choice[1];
        c[0] = new Choice(title + ": " + (get.get().isEmpty() ? "تلقائي" : get.get()), false, true, () -> {
            List<String> names = new ArrayList<>();
            names.add("تلقائي");
            names.addAll(values);
            choose(title, names, i -> {
                set.accept(i == 0 ? "" : values.get(i - 1));
                c[0].setLabel(title + ": " + names.get(i));
            });
        });
        to.add(c[0]);
    }

    private void finishing(List<Choice> to, String name, int value) {
        to.add(new Choice((options.finishing == value ? "✓ " : "") + name, false, false, () ->
                options.finishing = options.finishing == value ? 0 : value));
    }

    // ---- kept settings ----

    @Override
    public void savePreset() {
        Field name = new Field("اسم الإعداد، مثل: صور ملونة", "", Field.LINE);
        ui.show("حفظ الإعدادات الحالية", Collections.singletonList(name), Collections.singletonList(
                new Choice("حفظ", true, false, () -> {
                    String n = name.getText().trim();
                    if (n.isEmpty()) return;
                    getSharedPreferences("presets", MODE_PRIVATE).edit().putString(n, options.save()).apply();
                    say("حُفظ «" + n + "»");
                })));
    }

    @Override
    public void loadPreset() {
        android.content.SharedPreferences kept = getSharedPreferences("presets", MODE_PRIVATE);
        List<Choice> choices = new ArrayList<>();
        for (String n : new java.util.TreeSet<>(kept.getAll().keySet())) {
            choices.add(new Choice(n, false, false, () -> ui.edit(o -> {
                o.load(kept.getString(n, ""));
                return kotlin.Unit.INSTANCE;
            })));
            choices.add(new Choice("حذف «" + n + "»", false, false, () -> kept.edit().remove(n).apply()));
        }
        ui.show("الإعدادات المحفوظة", Collections.emptyList(), choices,
                Collections.singletonList(choices.isEmpty() ? "لا توجد إعدادات محفوظة" : "اختر إعداداً لتطبيقه"),
                Collections.emptyList());
    }

    @Override
    public void openChannel() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/TechCsl")));
        } catch (android.content.ActivityNotFoundException e) {
            say("لا يوجد متصفح أو تطبيق تيليجرام");
        }
    }

    @Override
    public void shareApp() {
        Intent share = new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, "جرّب «طباعتي» للطباعة من الهاتف مباشرة:\nhttps://t.me/TechCsl");
        startActivity(Intent.createChooser(share, "مشاركة التطبيق"));
    }

    @Override
    public void quick() {
        ui.show("أوامر سريعة", Collections.emptyList(), java.util.Arrays.asList(
                new Choice("افتح ملفاً", true, false, this::pickFile),
                new Choice("مسح ضوئي ونسخ", false, false, this::scan),
                new Choice("الحبر والحالة", false, false, this::printerStatus),
                new Choice("ابحث عن طابعة Wi-Fi", false, false, this::searchWifi),
                new Choice("طابعاتي", false, false, this::savedPrinters)));
    }

    // ---- the pieces ----

    private void fail(Throwable e) {
        String why = e instanceof OutOfMemoryError ? "المستند كبير على ذاكرة الهاتف" : String.valueOf(e.getMessage());
        Journal.failed(why, e);
        main.post(() -> {
            ui.setStatus("خطأ: " + why);
            say("خطأ: " + why);
        });
    }

    @Override
    public void journal() {
        List<String> entries = Journal.last(150);
        List<Choice> choices = new ArrayList<>();
        choices.add(new Choice("إرسال السجل ملف txt إلى تيليجرام @" + DEVELOPER, true, true, () -> sendLog(true)));
        choices.add(new Choice("مشاركة ملف السجل بتطبيق آخر", false, true, () -> sendLog(false)));
        choices.add(new Choice("فتح محادثة @" + DEVELOPER, false, true, () -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/" + DEVELOPER)));
            } catch (android.content.ActivityNotFoundException e) {
                say("لا يوجد تيليجرام أو متصفح");
            }
        }));
        choices.add(new Choice("مسح السجل", false, false, () -> {
            Journal.clear();
            say("مُسح السجل");
        }));
        choices.add(close("إغلاق"));
        ui.show("سجل العمليات", Collections.emptyList(), choices,
                entries.isEmpty() ? Collections.singletonList("السجل فارغ") : entries, Collections.emptyList());
    }

    private static final String DEVELOPER = "wwgtr";

    /** Everything about the phone, the app and the printer that helps to find what went wrong. */
    private List<String> diagnostics() {
        List<String> d = new ArrayList<>();
        d.add("===== تقرير طباعتي =====");
        d.add("الوقت: " + new java.util.Date());
        d.add("التطبيق: " + ui.getAppVersion() + (ui.getOriginal() ? "" : " (نسخة معدّلة)"));
        d.add("أندرويد: " + Build.VERSION.RELEASE + " (SDK " + Build.VERSION.SDK_INT + ") · " + Build.MANUFACTURER + " "
                + Build.MODEL + " · " + Build.DEVICE + " · " + String.join(",", Build.SUPPORTED_ABIS));
        d.add("اللغة والمنطقة: " + java.util.Locale.getDefault() + " · " + java.util.TimeZone.getDefault().getID());
        Runtime r = Runtime.getRuntime();
        d.add("الذاكرة: " + (r.totalMemory() - r.freeMemory()) / 1_048_576 + " من " + r.maxMemory() / 1_048_576 + " MB");
        try {
            d.add("عنوان الهاتف: " + Wifi.localAddress());
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            android.net.Network n = cm.getActiveNetwork();
            android.net.NetworkCapabilities caps = n == null ? null : cm.getNetworkCapabilities(n);
            android.net.LinkProperties link = n == null ? null : cm.getLinkProperties(n);
            if (caps != null) d.add("الشبكة: " + (caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) ? "Wi-Fi"
                    : caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) ? "بيانات الهاتف" : "أخرى")
                    + (caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN) ? " · VPN مفعّل" : ""));
            if (link != null) {
                d.add("واجهة: " + link.getInterfaceName() + " · العناوين: " + link.getLinkAddresses());
                d.add("المسارات: " + link.getRoutes() + " · DNS: " + link.getDnsServers());
            }
        } catch (IOException | RuntimeException e) {
            d.add("الشبكة: تعذرت قراءتها (" + e + ")");
        }
        d.add("الطابعة المختارة: " + printer.name + " · " + printer.connection + " · " + printer.address + ":" + printer.port
                + " · " + printer.language + " · المسار " + printer.path + " · dpi " + printer.dpi + " · نقاط " + printer.dots
                + " · ملصق " + printer.labelW + "x" + printer.labelH + " فراغ " + printer.gap);
        d.add("الطابعات المحفوظة: " + Printer.saved(this).size());
        try {
            UsbManager m = (UsbManager) getSystemService(Context.USB_SERVICE);
            for (UsbDevice u : m.getDeviceList().values()) {
                d.add(String.format("USB موصول: %04X:%04X %s %s · واجهة طباعة: %s", u.getVendorId(), u.getProductId(),
                        u.getManufacturerName(), u.getProductName(), Transports.printerInterface(u) != null));
            }
        } catch (RuntimeException ignored) { }
        d.add("المحتوى: " + contentName + " · صفحات: " + (pages == null ? 0 : pages.count()) + " · محددة: " + ui.chosen().size());
        d.add("الإعدادات الحالية: " + options.save().trim().replace('\n', ' '));
        d.add("===== السجل (الأقدم أولاً) =====");
        return d;
    }

    /** Writes the report and the whole journal to a .txt file and shares it: to Telegram where it can. */
    private void sendLog(boolean telegram) {
        net.execute(() -> {
            try {
                File dir = LogProvider.folder(this);
                File[] old = dir.listFiles();
                if (old != null) for (File f : old) f.delete();
                String stamp = new java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", java.util.Locale.US).format(new java.util.Date());
                File f = new File(dir, "tibaati-log-" + stamp + ".txt");
                String text = String.join("\n", diagnostics()) + "\n" + Journal.text();
                try (OutputStream out = new FileOutputStream(f)) {
                    out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
                main.post(() -> share(f, telegram));
            } catch (IOException e) {
                main.post(() -> say("تعذر حفظ ملف السجل: " + e.getMessage()));
            }
        });
    }

    private void share(File f, boolean telegram) {
        Uri u = LogProvider.uri(f);
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_STREAM, u)
                .putExtra(Intent.EXTRA_TEXT, "سجل طباعتي · إلى @" + DEVELOPER)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(android.content.ClipData.newRawUri("", u));
        if (telegram) {
            // Telegram then asks which chat: choose @wwgtr. Android lets no app pick the chat for it.
            for (String app : new String[] {"org.telegram.messenger", "org.telegram.messenger.web",
                    "org.telegram.plus", "org.thunderdog.challegram", "nekox.messenger", "tw.nekomimi.nekogram"}) {
                try {
                    startActivity(new Intent(send).setPackage(app));
                    say("اختر محادثة @" + DEVELOPER + " في تيليجرام");
                    return;
                } catch (android.content.ActivityNotFoundException notInstalled) {
                    // The next Telegram.
                }
            }
            say("تيليجرام غير مثبت. اختر تطبيقاً آخر");
        }
        startActivity(Intent.createChooser(send, "إرسال ملف السجل"));
    }

    private void say(String s) {
        Journal.note("رسالة: " + s);
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    private static int number(Field e, int fallback) {
        try {
            return Integer.parseInt(digits(e.getText()));
        } catch (NumberFormatException x) {
            return fallback;
        }
    }
}
