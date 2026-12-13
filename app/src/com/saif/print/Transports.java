package com.saif.print;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbEndpoint;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.UUID;

/** Sends a printer's bytes over TCP, USB or Bluetooth. */
final class Transports {
    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    private Transports() { }

    static void send(Context c, Printer p, byte[] data) throws IOException, InterruptedException {
        long start = System.nanoTime();
        String where = p.connection + " " + p.address + (p.connection.equals(Printer.WIFI) ? ":" + p.port : "");
        try {
            sendNow(c, p, data);
            com.saif.print.core.Journal.detail("أُرسل " + data.length + " بايت (" + p.language + ") إلى " + where
                    + " خلال " + (System.nanoTime() - start) / 1_000_000 + " ms");
        } catch (IOException | InterruptedException | RuntimeException e) {
            com.saif.print.core.Journal.detail("فشل الإرسال إلى " + where + " بعد "
                    + (System.nanoTime() - start) / 1_000_000 + " ms: " + e);
            throw e;
        }
    }

    /** The LPD queue: the one the printer announced, else the usual name. */
    static String queue(Printer p) {
        return p.path.isEmpty() || p.path.contains("/") ? "lp" : p.path;
    }

    private static void sendNow(Context c, Printer p, byte[] data) throws IOException, InterruptedException {
        switch (p.connection) {
            case Printer.USB:
                usb(c, p, data);
                break;
            case Printer.BT:
                bluetooth(c, p, data);
                break;
            default:
                if (p.port == 515) {
                    com.saif.print.core.Lpd.print(p.address, 515, queue(p), "طباعتي", data);
                    return;
                }
                try (Socket s = new Socket()) {
                    s.connect(new InetSocketAddress(p.address, p.port), 8000);
                    s.getOutputStream().write(data);
                    s.getOutputStream().flush();
                }
        }
    }

    /** Many cheap printers refuse the secure channel and take the plain one. */
    private static BluetoothSocket open(BluetoothDevice d) throws IOException {
        BluetoothSocket s = d.createRfcommSocketToServiceRecord(SPP);
        try {
            s.connect();
            return s;
        } catch (IOException refused) {
            s.close();
        }
        s = d.createInsecureRfcommSocketToServiceRecord(SPP);
        try {
            s.connect();
            return s;
        } catch (IOException e) {
            s.close();
            throw new IOException("تعذر الاتصال بالطابعة. تأكد أنها مشغّلة وغير متصلة بهاتف آخر");
        }
    }

    static String usbId(UsbDevice d) {
        return d.getVendorId() + ":" + d.getProductId();
    }

    /** The interface to write to: a printer-class one first, else a vendor one (many thermals). */
    static UsbInterface printerInterface(UsbDevice d) {
        for (int wanted : new int[] {UsbConstants.USB_CLASS_PRINTER, UsbConstants.USB_CLASS_VENDOR_SPEC})
            for (int i = 0; i < d.getInterfaceCount(); i++) {
                UsbInterface f = d.getInterface(i);
                if (f.getInterfaceClass() == wanted && bulkOut(f) != null) return f;
            }
        return null;
    }

    private static UsbEndpoint bulkOut(UsbInterface f) {
        for (int i = 0; i < f.getEndpointCount(); i++) {
            UsbEndpoint e = f.getEndpoint(i);
            if (e.getType() == UsbConstants.USB_ENDPOINT_XFER_BULK && e.getDirection() == UsbConstants.USB_DIR_OUT)
                return e;
        }
        return null;
    }

    private static void usb(Context c, Printer p, byte[] data) throws IOException {
        UsbManager m = (UsbManager) c.getSystemService(Context.USB_SERVICE);
        for (UsbDevice d : m.getDeviceList().values()) {
            if (!usbId(d).equals(p.address)) continue;
            if (!m.hasPermission(d)) throw new IOException("اختر طابعة USB من جديد ووافق على الإذن");
            UsbInterface f = printerInterface(d);
            UsbDeviceConnection link = f == null ? null : m.openDevice(d);
            if (link == null) throw new IOException("تعذر فتح طابعة USB");
            try {
                if (!link.claimInterface(f, true)) throw new IOException("طابعة USB مشغولة");
                com.saif.print.core.Journal.detail(String.format("USB %04X:%04X واجهة %d صنف %d", d.getVendorId(),
                        d.getProductId(), f.getId(), f.getInterfaceClass()));
                UsbEndpoint out = bulkOut(f);
                for (int at = 0; at < data.length; ) {
                    int n = link.bulkTransfer(out, data, at, Math.min(16384, data.length - at), 30000);
                    if (n <= 0) throw new IOException("انقطع الإرسال إلى الطابعة");
                    at += n;
                }
                link.releaseInterface(f);
            } finally {
                link.close();
            }
            return;
        }
        throw new IOException("طابعة USB غير موصولة");
    }

    private static void bluetooth(Context c, Printer p, byte[] data) throws IOException, InterruptedException {
        BluetoothManager m = (BluetoothManager) c.getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter a = m == null ? null : m.getAdapter();
        if (a == null || !a.isEnabled()) throw new IOException("شغّل البلوتوث");
        try {
            BluetoothDevice d = a.getRemoteDevice(p.address);
            try (BluetoothSocket s = open(d)) {
                OutputStream out = s.getOutputStream();
                for (int at = 0; at < data.length; at += 1024) {
                    out.write(data, at, Math.min(1024, data.length - at));
                    out.flush();
                }
                // Closing at once cuts off what the printer has not taken yet.
                Thread.sleep(Math.min(8000, 800 + data.length / 20));
            }
        } catch (SecurityException e) {
            throw new IOException("اسمح للتطبيق باستخدام البلوتوث");
        }
    }
}
