package com.saif.print;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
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
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.saif.print.core.Office;
import com.saif.print.core.Presets;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int PICK = 1;
    private static final String USB_PERMISSION = "com.saif.print.USB";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Job.Options options = new Job.Options();

    private FrameLayout root;
    private LinearLayout preview;
    private TextView printerText, status;
    private EditText copies, range;
    private Button printButton, systemButton;
    private Printer printer;
    private Pages pages;
    private boolean busy;
    private int generation;

    private final BroadcastReceiver usbAnswer = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (i.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) chooseUsb();
            else say("لم تُمنح صلاحية USB");
        }
    };

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        printer = Printer.load(this);
        root = new FrameLayout(this);
        root.setFitsSystemWindows(true);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.rgb(244, 245, 250));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        body.setPadding(dp(16), dp(16), dp(16), dp(32));
        scroll.addView(body);
        root.addView(scroll);
        setContentView(root);

        heading(body, "الطابعة");
        printerText = text(body, "");
        button(body, "بحث في شبكة Wi-Fi", v -> searchWifi());
        button(body, "إضافة بعنوان IP", v -> addByAddress());
        button(body, "طابعة USB (كابل OTG)", v -> chooseUsb());
        button(body, "طابعة بلوتوث", v -> chooseBluetooth());
        button(body, "إعدادات الطابعة ونوعها", v -> settings());

        heading(body, "ماذا تطبع؟");
        button(body, "ملف: PDF / صورة / Word / Excel / نص", v -> pickFile());
        button(body, "كتابة نص", v -> writeText());
        button(body, "صفحة ويب", v -> webPage());
        button(body, "إيصال", v -> receipt());
        button(body, "باركود أو QR", v -> barcode());

        heading(body, "خيارات الطباعة");
        copies = field(body, "عدد النسخ", "1", InputType.TYPE_CLASS_NUMBER);
        range = field(body, "الصفحات (فارغ = الكل)، مثال: 1-3,5", "", InputType.TYPE_CLASS_TEXT);
        check(body, "أبيض وأسود (طابعات Wi-Fi)", false, v -> options.gray = v);
        check(body, "على الوجهين (إن دعمتها الطابعة)", false, v -> options.duplex = v);
        check(body, "ملء الورقة (مع قص الأطراف)", false, v -> options.fill = v);
        check(body, "ورق Letter بدل A4", false, v -> options.letter = v);
        check(body, "تحسين تدرج الصور (حرارية وملصقات)", true, v -> options.dither = v);
        check(body, "قص الورق بعد الإيصال", true, v -> options.cut = v);
        button(body, "تدوير 90 درجة", v -> {
            options.rotate = (options.rotate + 90) % 360;
            showPreview();
        });

        heading(body, "المعاينة");
        preview = new LinearLayout(this);
        preview.setOrientation(LinearLayout.VERTICAL);
        body.addView(preview);
        status = text(body, "اختر محتوى للمعاينة");
        printButton = button(body, "طباعة مباشرة", v -> print(false));
        systemButton = button(body, "طباعة عبر أندرويد (لكل الطابعات التي لها خدمة طباعة)", v -> print(true));
        showPrinter();

        IntentFilter f = new IntentFilter(USB_PERMISSION);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(usbAnswer, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(usbAnswer, f);
        if (saved == null) received(getIntent());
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
        super.onDestroy();
    }

    /** Content shared to the app, or opened with it. */
    private void received(Intent i) {
        if (i == null || i.getAction() == null) return;
        if (Intent.ACTION_SEND.equals(i.getAction())) {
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

    private void pickFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        startActivityForResult(i, PICK);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == PICK && result == RESULT_OK && data != null && data.getData() != null) open(data.getData());
    }

    private void open(Uri uri) {
        // A file path handed in by another app could name this app's own files.
        if (!"content".equals(uri.getScheme())) {
            say("افتح الملف من زر «ملف» داخل التطبيق");
            return;
        }
        status.setText("جارٍ فتح الملف…");
        final int mine = ++generation;
        worker.execute(() -> {
            try {
                String name = "", type = getContentResolver().getType(uri);
                try (Cursor c = getContentResolver().query(uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                    if (c != null && c.moveToFirst() && c.getString(0) != null) name = c.getString(0).toLowerCase();
                }
                if (type == null) type = "";
                File f = File.createTempFile("in", ".bin", getCacheDir());
                Pages.copy(this, uri, f);
                if (type.equals("application/pdf") || name.endsWith(".pdf")) {
                    ready(Pages.pdf(f), mine);
                } else if (type.startsWith("image/")) {
                    ready(Pages.images(Collections.singletonList(f)), mine);
                } else if (name.endsWith(".docx") || name.endsWith(".xlsx")) {
                    String html;
                    try (InputStream in = new FileInputStream(f)) {
                        html = name.endsWith(".docx") ? Office.docx(in) : Office.xlsx(in);
                    }
                    main.post(() -> html(html, null));
                } else if (type.startsWith("text/") || name.endsWith(".txt") || name.endsWith(".csv")) {
                    if (f.length() > 1_000_000) throw new IOException("الملف النصي كبير جداً");
                    String s = new String(Pages.read(f), "UTF-8");
                    String html = type.equals("text/html") ? s : textHtml(s);
                    main.post(() -> html(html, null));
                } else {
                    throw new IOException("الصيغة غير مدعومة. احفظ الملف PDF ثم اطبعه");
                }
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                fail(e);
            }
        });
    }

    private static String textHtml(String s) {
        StringBuilder b = new StringBuilder("<!DOCTYPE html><meta charset=\"utf-8\"><body style=\"margin:16px;font:16px sans-serif\">"
                + "<div dir=\"auto\" style=\"white-space:pre-wrap;word-wrap:break-word\">");
        Office.escape(s, b);
        return b.append("</div>").toString();
    }

    private void html(String html, String address) {
        status.setText("جارٍ تجهيز المعاينة…");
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
                status.setText(why);
            }
        });
    }

    private void writeText() {
        EditText e = new EditText(this);
        e.setMinLines(5);
        dialog("اكتب النص", e, () -> html(textHtml(e.getText().toString()), null));
    }

    private void webPage() {
        EditText e = new EditText(this);
        e.setHint("example.com");
        e.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        dialog("عنوان الصفحة", e, () -> {
            String a = e.getText().toString().trim();
            if (a.isEmpty()) return;
            html(null, a.contains("://") ? a : "https://" + a);
        });
    }

    private void receipt() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        EditText shop = field(box, "اسم المحل", "", InputType.TYPE_CLASS_TEXT);
        EditText items = field(box, "المواد، كل سطر: الاسم ; العدد ; السعر", "",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        items.setSingleLine(false);
        items.setMinLines(4);
        EditText note = field(box, "ملاحظة أسفل الإيصال", "شكراً لزيارتكم", InputType.TYPE_CLASS_TEXT);
        dialog("إيصال", box, () -> {
            StringBuilder b = new StringBuilder("<!DOCTYPE html><meta charset=\"utf-8\"><body dir=\"rtl\" style=\"margin:6px;"
                    + "font:16px sans-serif\"><h2 style=\"text-align:center\">");
            Office.escape(shop.getText().toString(), b);
            b.append("</h2><p>").append(android.text.format.DateFormat.format("yyyy-MM-dd HH:mm", new java.util.Date()))
                    .append("</p><table style=\"width:100%;border-collapse:collapse\"><tr style=\"border-bottom:2px solid #000\">"
                            + "<th>المادة</th><th>العدد</th><th>المبلغ</th></tr>");
            java.math.BigDecimal total = java.math.BigDecimal.ZERO;
            for (String line : items.getText().toString().split("\n")) {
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
            Office.escape(note.getText().toString(), b);
            html(b.append("</p>").toString(), null);
        });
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

    private void barcode() {
        EditText e = new EditText(this);
        e.setHint("النص أو الرقم");
        new AlertDialog.Builder(this).setTitle("باركود أو QR").setView(e)
                .setPositiveButton("QR", (d, w) -> makeCode(e.getText().toString(), true))
                .setNeutralButton("باركود 128", (d, w) -> makeCode(e.getText().toString(), false))
                .setNegativeButton("إلغاء", null).show();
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
            showPreview();
        });
    }

    private void showPreview() {
        if (pages == null) return;
        preview.removeAllViews();
        status.setText("عدد الصفحات: " + pages.count());
        final Pages shown = pages;
        final int turn = options.rotate;
        worker.execute(() -> {
            for (int i = 0; i < Math.min(shown.count(), 10); i++) {
                try {
                    Bitmap b = shown.page(i, 700);
                    if (turn != 0) {
                        android.graphics.Matrix m = new android.graphics.Matrix();
                        m.postRotate(turn);
                        b = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
                    }
                    Bitmap picture = b;
                    main.post(() -> {
                        if (shown != pages || turn != options.rotate) return;
                        ImageView v = new ImageView(this);
                        v.setImageBitmap(picture);
                        v.setAdjustViewBounds(true);
                        v.setBackgroundColor(Color.WHITE);
                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                        lp.bottomMargin = dp(12);
                        preview.addView(v, lp);
                    });
                } catch (IOException | RuntimeException | OutOfMemoryError e) {
                    fail(e);
                    return;
                }
            }
        });
    }

    // ---- printing ----

    private void print(boolean system) {
        if (pages == null) {
            say("اختر محتوى أولاً");
            return;
        }
        if (!system && !printer.chosen()) {
            say("اختر طابعة أولاً");
            return;
        }
        if (busy) return;
        options.copies = Math.max(1, Math.min(99, number(copies, 1)));
        options.pages.clear();
        try {
            String r = rangeText(range.getText().toString().trim());
            if (r.isEmpty()) {
                for (int i = 0; i < pages.count(); i++) options.pages.add(i);
            } else {
                for (String part : r.split(",")) {
                    String[] ends = part.trim().split("-");
                    int from = Integer.parseInt(ends[0].trim()), to = Integer.parseInt(ends[ends.length - 1].trim());
                    for (int i = Math.max(1, from); i <= Math.min(to, pages.count()); i++) options.pages.add(i - 1);
                }
            }
        } catch (RuntimeException e) {
            options.pages.clear();
        }
        if (options.pages.isEmpty()) {
            say("أرقام الصفحات غير صحيحة");
            return;
        }
        final Job job = new Job(this, printer, pages, options);
        if (system) {
            SystemPrint.print(this, job, options.pages.size(), () -> { });
            return;
        }
        setBusy(true);
        status.setText("جارٍ الإرسال إلى الطابعة…");
        worker.execute(() -> {
            try {
                job.print();
                main.post(() -> {
                    status.setText("أُرسلت المهمة إلى الطابعة");
                    setBusy(false);
                });
            } catch (IOException | InterruptedException | RuntimeException | OutOfMemoryError e) {
                fail(e);
                main.post(() -> setBusy(false));
            }
        });
    }

    /** "١-٣، ٥" as "1-3,5". */
    private static String rangeText(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c >= '٠' && c <= '٩') b.append((char) ('0' + c - '٠'));
            else if (c == '،') b.append(',');
            else if (c != ' ') b.append(c);
        }
        return b.toString();
    }

    private void setBusy(boolean b) {
        busy = b;
        printButton.setEnabled(!b);
        systemButton.setEnabled(!b);
    }

    // ---- printers ----

    private void showPrinter() {
        printerText.setText(printer.chosen()
                ? printer.name + "\n" + printer.connection + " · " + printer.language
                : "لم تُختر طابعة");
    }

    private void use(Printer p) {
        printer = p;
        p.save(this);
        showPrinter();
    }

    private void choose(String title, List<String> names, java.util.function.IntConsumer picked) {
        new AlertDialog.Builder(this).setTitle(title)
                .setItems(names.toArray(new String[0]), (d, i) -> picked.accept(i)).show();
    }

    private void searchWifi() {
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
                        p.address = s.getHost().getHostAddress();
                        p.port = s.getPort();
                        boolean ipp = s.getServiceType().contains("_ipp");
                        p.language = ipp ? "IPP" : "PCL";
                        byte[] path = s.getAttributes().get("rp");
                        if (path != null) p.path = new String(path, java.nio.charset.StandardCharsets.UTF_8);
                        found.add(p);
                        resolving[0] = false;
                        next[0].run();
                    });
                }
            });
        };
        List<NsdManager.DiscoveryListener> listeners = new ArrayList<>();
        for (String type : new String[] {"_ipp._tcp", "_pdl-datastream._tcp"}) {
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
        status.setText("جارٍ البحث عن الطابعات…");
        say("جارٍ البحث لمدة 6 ثوانٍ");
        main.postDelayed(() -> {
            for (NsdManager.DiscoveryListener l : listeners) {
                try {
                    nsd.stopServiceDiscovery(l);
                } catch (IllegalArgumentException ignored) { }
            }
            if (isFinishing() || isDestroyed()) return;
            status.setText("");
            if (found.isEmpty()) {
                say("لم أجد طابعات. جرّب «إضافة بعنوان IP»");
                return;
            }
            List<String> names = new ArrayList<>();
            for (Printer p : found) names.add(p.name + " (" + p.language + ")");
            choose("الطابعات في الشبكة", names, i -> use(found.get(i)));
        }, 6000);
    }

    private void addByAddress() {
        EditText e = new EditText(this);
        e.setHint("192.168.1.50");
        dialog("عنوان IP للطابعة", e, () -> {
            String a = e.getText().toString().trim();
            if (a.isEmpty()) return;
            Printer p = new Printer();
            p.connection = Printer.WIFI;
            p.name = a;
            p.address = a;
            use(p);
            settings();
        });
    }

    private void chooseUsb() {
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
            use(p);
            settings();
        });
    }

    private void chooseBluetooth() {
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
        });
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        if (code == 2 && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) chooseBluetooth();
    }

    private void settings() {
        if (!printer.chosen()) {
            say("اختر طابعة أولاً");
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), 0, dp(16), 0);
        final Printer p = printer;
        button(box, "اختر من الطابعات المشهورة", null).setOnClickListener(v -> {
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
                }
                p.port = m.language.equals("IPP") ? 631 : 9100;
                use(p);
                say("طُبقت إعدادات " + m.name);
            });
        });
        String[] languages = {"IPP", "ESCPOS", "TSPL", "ZPL", "PCL"};
        String[] labels = {"Wi-Fi حديثة (IPP)", "حرارية للإيصالات (ESC/POS)", "ملصقات TSPL", "ملصقات Zebra (ZPL)", "ليزر (PCL)"};
        Button kind = button(box, "نوع الطابعة: " + p.language, null);
        kind.setOnClickListener(v -> choose("نوع الطابعة", java.util.Arrays.asList(labels), i -> {
            p.language = languages[i];
            p.port = i == 0 ? 631 : 9100;
            kind.setText("نوع الطابعة: " + p.language);
            use(p);
        }));
        Button width = button(box, "عرض الورق الحراري: " + (p.dots <= 384 ? "58mm" : "80mm"), null);
        width.setOnClickListener(v -> {
            p.dots = p.dots <= 384 ? 576 : 384;
            width.setText("عرض الورق الحراري: " + (p.dots <= 384 ? "58mm" : "80mm"));
            use(p);
        });
        EditText w = field(box, "عرض الملصق (mm)", String.valueOf(p.labelW), InputType.TYPE_CLASS_NUMBER);
        EditText h = field(box, "ارتفاع الملصق (mm)", String.valueOf(p.labelH), InputType.TYPE_CLASS_NUMBER);
        EditText gap = field(box, "الفراغ بين الملصقات (mm)", String.valueOf(p.gap), InputType.TYPE_CLASS_NUMBER);
        ScrollView s = new ScrollView(this);
        s.addView(box);
        new AlertDialog.Builder(this).setTitle("إعدادات الطابعة").setView(s).setPositiveButton("حفظ", (d, x) -> {
            printer.labelW = Math.max(10, Math.min(120, number(w, printer.labelW)));
            printer.labelH = Math.max(10, Math.min(300, number(h, printer.labelH)));
            printer.gap = Math.max(0, Math.min(20, number(gap, printer.gap)));
            use(printer);
        }).show();
    }

    // ---- the pieces ----

    private void fail(Throwable e) {
        String why = e instanceof OutOfMemoryError ? "المستند كبير على ذاكرة الهاتف" : String.valueOf(e.getMessage());
        main.post(() -> status.setText("خطأ: " + why));
    }

    private void say(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private static int number(EditText e, int fallback) {
        try {
            return Integer.parseInt(rangeText(e.getText().toString()));
        } catch (NumberFormatException x) {
            return fallback;
        }
    }

    private TextView text(LinearLayout parent, String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(15);
        t.setPadding(0, dp(4), 0, dp(8));
        parent.addView(t);
        return t;
    }

    private void heading(LinearLayout parent, String s) {
        TextView t = text(parent, s);
        t.setTextSize(20);
        t.setTextColor(Color.rgb(40, 53, 147));
        t.setPadding(0, dp(20), 0, dp(6));
    }

    private Button button(LinearLayout parent, String s, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setOnClickListener(click);
        parent.addView(b, new LinearLayout.LayoutParams(-1, -2));
        return b;
    }

    private EditText field(LinearLayout parent, String label, String value, int type) {
        text(parent, label);
        EditText e = new EditText(this);
        e.setInputType(type);
        e.setText(value);
        parent.addView(e, new LinearLayout.LayoutParams(-1, -2));
        return e;
    }

    private void check(LinearLayout parent, String s, boolean on, java.util.function.Consumer<Boolean> changed) {
        CheckBox c = new CheckBox(this);
        c.setText(s);
        c.setChecked(on);
        c.setOnCheckedChangeListener((v, value) -> changed.accept(value));
        parent.addView(c);
    }

    private void dialog(String title, View view, Runnable ok) {
        new AlertDialog.Builder(this).setTitle(title).setView(view)
                .setPositiveButton("موافق", (d, w) -> ok.run()).setNegativeButton("إلغاء", null).show();
    }
}
