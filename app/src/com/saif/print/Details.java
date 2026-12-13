package com.saif.print;

import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.os.ParcelUuid;

import com.saif.print.core.DeviceId;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** What a USB or Bluetooth printer tells about itself. */
final class Details {
    private Details() { }

    /** The printer's IEEE 1284 identity, or "" where it has none. Needs the USB permission. */
    static String deviceId(UsbManager m, UsbDevice d) {
        UsbInterface f = Transports.printerInterface(d);
        if (f == null || f.getInterfaceClass() != UsbConstants.USB_CLASS_PRINTER || !m.hasPermission(d)) return "";
        UsbDeviceConnection link = m.openDevice(d);
        if (link == null) return "";
        try {
            if (!link.claimInterface(f, true)) return "";
            byte[] answer = new byte[1024];
            // GET_DEVICE_ID of the USB printer class.
            int got = link.controlTransfer(0xA1, 0, 0, (f.getId() << 8) | f.getAlternateSetting(),
                    answer, answer.length, 2000);
            link.releaseInterface(f);
            return DeviceId.text(answer, got);
        } finally {
            link.close();
        }
    }

    private static String portStatus(UsbManager m, UsbDevice d) {
        UsbInterface f = Transports.printerInterface(d);
        if (f == null || f.getInterfaceClass() != UsbConstants.USB_CLASS_PRINTER) return "";
        UsbDeviceConnection link = m.openDevice(d);
        if (link == null) return "";
        try {
            if (!link.claimInterface(f, true)) return "";
            byte[] s = new byte[1];
            int got = link.controlTransfer(0xA1, 1, 0, f.getId(), s, 1, 2000);
            link.releaseInterface(f);
            if (got != 1) return "";
            if ((s[0] & 0x20) != 0) return "الورق نفد";
            return (s[0] & 0x08) != 0 ? "جاهزة" : "تبلغ عن خطأ";
        } finally {
            link.close();
        }
    }

    static List<String> usb(UsbManager m, UsbDevice d, String language) {
        List<String> out = new ArrayList<>();
        out.add("— الجهاز —");
        if (d.getManufacturerName() != null) out.add("الشركة: " + d.getManufacturerName());
        if (d.getProductName() != null) out.add("المنتج: " + d.getProductName());
        out.add(String.format("معرّف USB ‏(VID:PID): %04X:%04X", d.getVendorId(), d.getProductId()));
        try {
            if (d.getSerialNumber() != null) out.add("الرقم التسلسلي: " + d.getSerialNumber());
        } catch (SecurityException ignored) { }
        UsbInterface f = Transports.printerInterface(d);
        if (f != null) {
            out.add("الواجهة: " + (f.getInterfaceClass() == UsbConstants.USB_CLASS_PRINTER
                    ? "طابعة قياسية (بروتوكول " + f.getInterfaceProtocol() + ")" : "خاصة بالشركة"));
        }
        String status = portStatus(m, d);
        if (!status.isEmpty()) out.add("الحالة: " + status);

        String id = deviceId(m, d);
        Map<String, String> parts = DeviceId.parse(id);
        out.add("— ماذا تدعم —");
        String commands = parts.containsKey("CMD") ? parts.get("CMD") : "";
        if (commands.isEmpty()) {
            out.add("لغات الطابعة: لا تعلنها. اختر النوع من الإعدادات وجرّب صفحة الاختبار");
        } else {
            out.add("لغات الطابعة: " + commands);
            if (DeviceId.language(commands).isEmpty()) {
                out.add("⚠ لا توجد بينها لغة يطبع بها التطبيق عبر USB (ESC/POS، TSPL، ZPL، PCL 5). "
                        + "استخدم Wi-Fi إن كانت تدعمه، أو زر «أندرويد» مع إضافة الشركة");
            }
        }
        out.add("اللغة المختارة في التطبيق: " + language);
        if (!id.isEmpty()) {
            out.add("— هوية الجهاز كاملة —");
            for (Map.Entry<String, String> e : parts.entrySet()) out.add(e.getKey() + ": " + e.getValue());
        }
        return out;
    }

    static List<String> bluetooth(BluetoothDevice d, Printer p) {
        List<String> out = new ArrayList<>();
        out.add("— الجهاز —");
        out.add("الاسم: " + p.name);
        out.add("العنوان: " + p.address);
        int type = d.getType();
        out.add("النوع: " + (type == BluetoothDevice.DEVICE_TYPE_CLASSIC ? "بلوتوث كلاسيكي"
                : type == BluetoothDevice.DEVICE_TYPE_LE ? "BLE فقط"
                : type == BluetoothDevice.DEVICE_TYPE_DUAL ? "كلاسيكي و BLE" : "غير معروف"));
        if (type == BluetoothDevice.DEVICE_TYPE_LE) out.add("⚠ طابعات BLE فقط غير مدعومة حالياً");
        BluetoothClass c = d.getBluetoothClass();
        if (c != null) {
            out.add("يعرّف نفسه كجهاز تصوير أو طباعة: "
                    + (c.getMajorDeviceClass() == BluetoothClass.Device.Major.IMAGING ? "نعم" : "لا"));
        }
        ParcelUuid[] uuids = d.getUuids();
        if (uuids != null && uuids.length > 0) {
            out.add("— الخدمات المعلنة —");
            for (ParcelUuid u : uuids) {
                String s = u.toString();
                out.add(s.startsWith("00001101") ? "منفذ تسلسلي SPP (يطبع به التطبيق)" : s);
            }
        }
        out.add("— ماذا تدعم —");
        out.add("البلوتوث لا يعلن لغة الطابعة. اللغة المختارة: " + p.language
                + (p.thermal() ? "، عرض الورق " + (p.dots <= 384 ? "58mm" : "80mm") : ""));
        return out;
    }
}
