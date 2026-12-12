package com.saif.print.core;

/** A page as ARGB pixels, and its conversion to what printers take. */
public final class Raster {
    public final int width, height;
    public final int[] argb;

    public Raster(int width, int height, int[] argb) {
        if (width <= 0 || height <= 0 || argb.length != width * height)
            throw new IllegalArgumentException("bad raster size");
        this.width = width;
        this.height = height;
        this.argb = argb;
    }

    /** Luminance 0..255 over white paper. */
    public int gray(int x, int y) {
        int p = argb[y * width + x];
        int a = p >>> 24;
        int l = (((p >> 16) & 255) * 299 + ((p >> 8) & 255) * 587 + (p & 255) * 114) / 1000;
        return (l * a + 255 * (255 - a)) / 255;
    }

    /** One bit a dot, 1 = black, MSB first, rows padded to bytes. Floyd-Steinberg or threshold. */
    public byte[] mono(boolean dither) {
        int stride = (width + 7) / 8;
        byte[] out = new byte[stride * height];
        int[] cur = new int[width + 2], next = new int[width + 2];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int v = gray(x, y) + (dither ? cur[x + 1] / 16 : 0);
                boolean black = v < 128;
                if (black) out[y * stride + x / 8] |= (byte) (0x80 >> (x % 8));
                if (dither) {
                    int e = v - (black ? 0 : 255);
                    cur[x + 2] += e * 7;
                    next[x] += e * 3;
                    next[x + 1] += e * 5;
                    next[x + 2] += e;
                }
            }
            int[] t = cur;
            cur = next;
            next = t;
            java.util.Arrays.fill(next, 0);
        }
        return out;
    }
}
