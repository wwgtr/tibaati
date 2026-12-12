package com.saif.print.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Command languages for printers reached by USB, Bluetooth or raw TCP. Every page is sent
 * as a picture, so Arabic prints correctly whatever fonts the printer has.
 */
public final class Encoders {
    private Encoders() { }

    private static void ascii(OutputStream out, String s) throws IOException {
        out.write(s.getBytes(StandardCharsets.US_ASCII));
    }

    /** ESC/POS receipt printers: GS v 0 in bands, then feed and cut. */
    public static byte[] escPos(Raster r, boolean dither, boolean cut) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.write(new byte[] {0x1B, '@'});
            int stride = (r.width + 7) / 8;
            byte[] bits = r.mono(dither);
            for (int y = 0; y < r.height; y += 255) {
                int h = Math.min(255, r.height - y);
                out.write(new byte[] {0x1D, 'v', '0', 0, (byte) stride, (byte) (stride >> 8), (byte) h, 0});
                out.write(bits, y * stride, h * stride);
            }
            out.write(new byte[] {0x1B, 'd', 4});
            if (cut) out.write(new byte[] {0x1D, 'V', 66, 0});
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** TSPL label printers (TSC, Xprinter). In BITMAP data a 0 bit is black. */
    public static byte[] tspl(Raster r, boolean dither, int widthMm, int heightMm, int gapMm, int copies) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ascii(out, "SIZE " + widthMm + " mm," + heightMm + " mm\r\nGAP " + gapMm + " mm,0 mm\r\nDIRECTION 1\r\nCLS\r\n");
            int stride = (r.width + 7) / 8;
            byte[] bits = r.mono(dither);
            for (int i = 0; i < bits.length; i++) bits[i] = (byte) ~bits[i];
            ascii(out, "BITMAP 0,0," + stride + "," + r.height + ",0,");
            out.write(bits);
            ascii(out, "\r\nPRINT " + copies + ",1\r\n");
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** ZPL (Zebra): ^GFA with hexadecimal data, 1 bit black. */
    public static byte[] zpl(Raster r, boolean dither, int copies) {
        int stride = (r.width + 7) / 8;
        byte[] bits = r.mono(dither);
        StringBuilder s = new StringBuilder(bits.length * 2 + 128);
        s.append("^XA^PW").append(r.width).append("^LL").append(r.height).append("^FO0,0^GFA,")
                .append(bits.length).append(',').append(bits.length).append(',').append(stride).append(',');
        for (byte b : bits) {
            s.append(Character.toUpperCase(Character.forDigit((b >> 4) & 15, 16)));
            s.append(Character.toUpperCase(Character.forDigit(b & 15, 16)));
        }
        s.append("^FS^PQ").append(copies).append("^XZ\n");
        return s.toString().getBytes(StandardCharsets.US_ASCII);
    }

    /** PCL 5 monochrome raster, for laser printers that speak PCL. One call is one page. */
    public static byte[] pcl(Raster r, boolean dither, int dpi, int copies, boolean a4) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ascii(out, "\u001bE\u001b&l" + copies + "X\u001b&l" + (a4 ? 26 : 2) + "A\u001b&l0E\u001b*t" + dpi
                    + "R\u001b*r" + r.width + "S\u001b*p0x0Y\u001b*r1A\u001b*b0M");
            int stride = (r.width + 7) / 8;
            byte[] bits = r.mono(dither);
            for (int y = 0; y < r.height; y++) {
                ascii(out, "\u001b*b" + stride + "W");
                out.write(bits, y * stride, stride);
            }
            ascii(out, "\u001b*rC\f\u001bE");
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
