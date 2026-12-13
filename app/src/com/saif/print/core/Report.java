package com.saif.print.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** What an IPP printer said about itself, as lines to read. */
public final class Report {
    private Report() { }

    public static List<String> lines(Wifi.Printer p) {
        List<String> out = new ArrayList<>();
        Ipp.Response a = p.about;

        out.add("— الجهاز —");
        add(out, "الطراز", a, "printer-make-and-model");
        add(out, "الاسم", a, "printer-name");
        add(out, "الوصف", a, "printer-info");
        add(out, "المكان", a, "printer-location");
        add(out, "إصدار البرنامج الثابت", a, "printer-firmware-string-version");
        add(out, "المعرّف", a, "printer-uuid");
        add(out, "هوية الجهاز", a, "printer-device-id");
        out.add("العنوان: " + p.uri);
        add(out, "إصدارات IPP", a, "ipp-versions-supported");

        out.add("— الحالة —");
        out.add("الحالة: " + p.state());
        for (String problem : p.problems()) out.add("⚠ " + problem);
        add(out, "رسالة الطابعة", a, "printer-state-message");
        add(out, "مهام منتظرة", a, "queued-job-count");
        for (Wifi.Supply s : p.supplies())
            out.add(s.name + ": " + (s.level < 0 ? "غير معروف" : s.level + "%"));
        if (p.supplies().isEmpty()) out.add("مستوى الحبر: لا ترسله الطابعة");

        out.add("— ماذا تدعم —");
        List<String> formats = a.all("document-format-supported");
        add(out, "صيغ الطباعة", a, "document-format-supported");
        String direct = formats.contains("application/pdf") ? "PDF"
                : formats.contains("image/pwg-raster") ? "PWG Raster"
                : formats.contains("image/urf") ? "URF (AirPrint)"
                : formats.contains("image/jpeg") ? "JPEG"
                : formats.contains("application/vnd.hp-PCL") ? "PCL" : "";
        out.add("الطباعة المباشرة من التطبيق: "
                + (direct.isEmpty() ? "غير ممكنة، استخدم «أندرويد»" : "ممكنة عبر " + direct));
        if (a.all("print-color-mode-supported").isEmpty() && a.all("color-supported").isEmpty()) {
            out.add("الألوان: لم تعلن");
        } else {
            boolean color = a.supports("color-supported", "true") || a.supports("print-color-mode-supported", "color");
            out.add("الألوان: " + (color ? "ملونة" : "أبيض وأسود فقط"));
        }
        List<String> sides = a.all("sides-supported");
        out.add("الطباعة على الوجهين: " + (sides.isEmpty() ? "لم تعلن"
                : sides.contains("two-sided-long-edge") || sides.contains("two-sided-short-edge")
                ? "تلقائية" : "غير مدعومة (اطبع الوجهين يدوياً)"));
        add(out, "السرعة (صفحة/دقيقة)", a, "pages-per-minute");
        add(out, "السرعة بالألوان", a, "pages-per-minute-color");
        add(out, "الدقة (dpi)", a, "printer-resolution-supported");
        add(out, "دقة PWG", a, "pwg-raster-document-resolution-supported");
        add(out, "قدرات AirPrint", a, "urf-supported");
        add(out, "عدد النسخ", a, "copies-supported");
        List<String> media = new ArrayList<>();
        for (String m : a.all("media-supported")) {
            float[] mm = m.startsWith("custom_") ? null : Select.size(m);
            if (mm != null) media.add(m.split("_")[1].toUpperCase() + " (" + Math.round(mm[0]) + "×" + Math.round(mm[1]) + ")");
        }
        if (!media.isEmpty()) out.add("مقاسات الورق: " + String.join("، ", media));
        add(out, "الورق الافتراضي", a, "media-default");
        add(out, "الورق الموضوع الآن", a, "media-ready");
        add(out, "أنواع الورق", a, "media-type-supported");
        add(out, "أدراج السحب", a, "media-source-supported");
        add(out, "أدراج الإخراج", a, "output-bin-supported");
        List<String> finishing = new ArrayList<>();
        if (a.supports("finishings-supported", "4")) finishing.add("تدبيس");
        if (a.supports("finishings-supported", "5")) finishing.add("تثقيب");
        out.add("التشطيب: " + (finishing.isEmpty() ? "لا يوجد" : String.join("، ", finishing)));
        out.add("إلغاء المهام: " + (a.supports("operations-supported", "8") ? "مدعوم" : "غير معلن"));
        out.add("تنبيه «أين طابعتي»: " + (a.supports("operations-supported", "60") ? "مدعوم" : "غير مدعوم"));
        return out;
    }

    /** Every attribute as the printer named it. */
    public static List<String> everything(Ipp.Response a) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, List<String>> e : a.attributes.entrySet())
            out.add(e.getKey() + " = " + String.join(", ", e.getValue()));
        return out;
    }

    private static void add(List<String> out, String label, Ipp.Response a, String name) {
        String value = String.join("، ", a.all(name)).trim();
        if (!value.isEmpty()) out.add(label + ": " + value);
    }
}
