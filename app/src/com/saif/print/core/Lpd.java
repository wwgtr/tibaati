package com.saif.print.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * LPD (RFC 1179), port 515: how printers shared from a computer or a router's USB port are
 * often reached. The bytes are passed to the printer as they are.
 */
public final class Lpd {
    private Lpd() { }

    public static void print(String host, int port, String queue, String jobName, byte[] data) throws IOException {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(host, port), 8000);
            s.setSoTimeout(60000);
            OutputStream out = s.getOutputStream();
            InputStream in = s.getInputStream();
            ascii(out, "\u0002" + queue + "\n");
            ack(in, "اسم الطابور «" + queue + "»");
            String name = String.format(java.util.Locale.ROOT, "%03d", (int) (System.currentTimeMillis() % 1000)) + "phone";
            String title = jobName.replaceAll("[\\r\\n]", " ");
            byte[] control = ("Hphone\nPandroid\nJ" + title + "\nN" + title + "\nldfA" + name + "\nUdfA" + name + "\n")
                    .getBytes(StandardCharsets.UTF_8);
            ascii(out, "\u0002" + control.length + " cfA" + name + "\n");
            ack(in, "ملف التحكم");
            out.write(control);
            out.write(0);
            ack(in, "ملف التحكم");
            ascii(out, "\u0003" + data.length + " dfA" + name + "\n");
            ack(in, "حجم المستند");
            out.write(data);
            out.write(0);
            out.flush();
            ack(in, "المستند");
        }
    }

    private static void ascii(OutputStream out, String s) throws IOException {
        out.write(s.getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private static void ack(InputStream in, String step) throws IOException {
        int b = in.read();
        if (b != 0) throw new IOException("رفض خادم LPD " + step + (b < 0 ? " (أغلق الاتصال)" : " (الرمز " + b + ")"));
    }
}
