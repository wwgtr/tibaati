package com.saif.print.core;

import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * The raster formats of driverless printing, which IPP printers that take no PDF do take:
 * PWG Raster (PWG 5102.4, IPP Everywhere and Mopria) and Apple's URF (AirPrint).
 */
public final class DriverlessRaster {
    private final DataOutputStream out;
    private final boolean urf, color, duplex, tumble;
    private final int dpi;

    public DriverlessRaster(OutputStream sink, boolean urf, boolean color, boolean duplex, int dpi,
                            int pages) throws IOException {
        this(sink, urf, color, duplex, false, dpi, pages);
    }

    /** tumble: both sides turn on the short edge. */
    public DriverlessRaster(OutputStream sink, boolean urf, boolean color, boolean duplex, boolean tumble, int dpi,
                            int pages) throws IOException {
        this.tumble = duplex && tumble;
        this.out = new DataOutputStream(sink);
        this.urf = urf;
        this.color = color;
        this.duplex = duplex;
        this.dpi = dpi;
        if (urf) {
            out.write("UNIRAST\0".getBytes(StandardCharsets.US_ASCII));
            out.writeInt(pages);
        } else {
            out.write("RaS2".getBytes(StandardCharsets.US_ASCII));
        }
    }

    public void page(Raster r, String mediaName) throws IOException {
        if (urf) urfHeader(r);
        else pwgHeader(r, mediaName);
        int bpp = color ? 3 : 1;
        byte[] line = new byte[r.width * bpp];
        byte[] nextLine = new byte[r.width * bpp];
        int y = 0;
        while (y < r.height) {
            fill(r, y, line);
            int repeat = 1;
            while (repeat < 256 && y + repeat < r.height) {
                fill(r, y + repeat, nextLine);
                if (!java.util.Arrays.equals(line, nextLine)) break;
                repeat++;
            }
            out.write(repeat - 1);
            encodeLine(line, bpp);
            y += repeat;
        }
        out.flush();
    }

    private void fill(Raster r, int y, byte[] line) {
        for (int x = 0; x < r.width; x++) {
            if (color) {
                int p = r.argb[y * r.width + x];
                int a = p >>> 24;
                for (int c = 0; c < 3; c++)
                    line[x * 3 + c] = (byte) ((((p >> (16 - 8 * c)) & 255) * a + 255 * (255 - a)) / 255);
            } else {
                line[x] = (byte) r.gray(x, y);
            }
        }
    }

    /** Runs: 0..127 = that pixel count+1 times; 129..255 = 257-n pixels as they are. */
    private void encodeLine(byte[] line, int bpp) throws IOException {
        int pixels = line.length / bpp, i = 0;
        while (i < pixels) {
            int run = 1;
            while (run < 128 && i + run < pixels && same(line, i, i + run, bpp)) run++;
            if (run > 1 || i == pixels - 1) {
                out.write(run - 1);
                out.write(line, i * bpp, bpp);
                i += run;
            } else {
                int n = 1;
                while (n < 128 && i + n < pixels && !(i + n + 1 < pixels && same(line, i + n, i + n + 1, bpp))) n++;
                if (n == 1) {
                    out.write(0);
                } else {
                    out.write(257 - n);
                }
                out.write(line, i * bpp, n * bpp);
                i += n;
            }
        }
    }

    private static boolean same(byte[] l, int a, int b, int bpp) {
        for (int k = 0; k < bpp; k++) if (l[a * bpp + k] != l[b * bpp + k]) return false;
        return true;
    }

    private void urfHeader(Raster r) throws IOException {
        out.write(color ? 24 : 8);
        out.write(color ? 1 : 0);        // sRGB or sGray
        out.write(!duplex ? 1 : tumble ? 2 : 3);
        out.write(4);                    // normal quality
        out.writeLong(0);
        out.writeInt(r.width);
        out.writeInt(r.height);
        out.writeInt(dpi);
        out.writeLong(0);
    }

    /** The 1796-byte CUPS v2 page header, with the fields PWG 5102.4 sets. */
    private void pwgHeader(Raster r, String mediaName) throws IOException {
        byte[] h = new byte[1796];
        text(h, 0, "PwgRaster");
        num(h, 272, duplex ? 1 : 0);
        num(h, 276, dpi);
        num(h, 280, dpi);
        num(h, 368, tumble ? 1 : 0);
        num(h, 352, Math.round(r.width * 72f / dpi));
        num(h, 356, Math.round(r.height * 72f / dpi));
        num(h, 372, r.width);
        num(h, 376, r.height);
        num(h, 384, 8);
        num(h, 388, color ? 24 : 8);
        num(h, 392, color ? r.width * 3 : r.width);
        num(h, 400, color ? 19 : 18);    // sRGB or sGray
        num(h, 420, color ? 3 : 1);
        num(h, 456, 1);                  // cross-feed transform
        num(h, 460, 1);                  // feed transform
        text(h, 1732, mediaName);
        out.write(h);
    }

    private static void text(byte[] h, int at, String s) {
        byte[] b = s.getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(b, 0, h, at, Math.min(b.length, 63));
    }

    private static void num(byte[] h, int at, int v) {
        for (int i = 0; i < 4; i++) h[at + i] = (byte) (v >>> (24 - 8 * i));
    }
}
