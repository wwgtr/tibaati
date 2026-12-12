package com.saif.print.core;

import java.nio.charset.StandardCharsets;

/** QR code, byte mode, error correction level M, versions 1 to 10 (up to 213 bytes). */
public final class Qr {
    private static final int[] EC_PER_BLOCK = {10, 16, 26, 18, 24, 16, 18, 22, 22, 26};
    private static final int[] BLOCKS = {1, 1, 1, 2, 2, 4, 4, 4, 5, 5};
    private static final int[] TOTAL = {26, 44, 70, 100, 134, 172, 196, 242, 292, 346};

    private Qr() { }

    public static boolean[][] encode(String text) {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        int version = 0, capacity = 0, countBits = 8;
        for (int v = 1; v <= 10; v++) {
            capacity = TOTAL[v - 1] - EC_PER_BLOCK[v - 1] * BLOCKS[v - 1];
            countBits = v < 10 ? 8 : 16;
            if (4 + countBits + data.length * 8 <= capacity * 8) {
                version = v;
                break;
            }
        }
        if (version == 0) throw new IllegalArgumentException("text too long for QR");
        byte[] words = new byte[capacity];
        int[] bit = {0};
        put(words, bit, 4, 4);
        put(words, bit, data.length, countBits);
        for (byte b : data) put(words, bit, b & 255, 8);
        put(words, bit, 0, Math.min(4, capacity * 8 - bit[0]));
        bit[0] = (bit[0] + 7) / 8 * 8;
        for (int pad = 0xEC; bit[0] < capacity * 8; pad ^= 0xEC ^ 0x11) put(words, bit, pad, 8);

        byte[] all = interleave(words, version);
        int size = 17 + 4 * version;
        boolean[][] m = new boolean[size][size], fixed = new boolean[size][size];
        patterns(m, fixed, version);
        int i = 0;
        for (int right = size - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            for (int n = 0; n < size; n++) {
                for (int k = 0; k < 2; k++) {
                    int x = right - k;
                    int y = ((right + 1) & 2) == 0 ? size - 1 - n : n;
                    if (fixed[y][x]) continue;
                    boolean dark = i < all.length * 8 && ((all[i / 8] >> (7 - i % 8)) & 1) != 0;
                    i++;
                    m[y][x] = dark ^ ((x + y) % 2 == 0);  // mask 0
                }
            }
        }
        format(m, fixed, 0);
        return m;
    }

    private static void put(byte[] out, int[] bit, int value, int count) {
        for (int i = count - 1; i >= 0; i--, bit[0]++)
            if (((value >>> i) & 1) != 0) out[bit[0] / 8] |= (byte) (0x80 >> (bit[0] % 8));
    }

    private static byte[] interleave(byte[] data, int version) {
        int blocks = BLOCKS[version - 1], ec = EC_PER_BLOCK[version - 1];
        int shortLen = data.length / blocks, longBlocks = data.length % blocks;
        byte[][] d = new byte[blocks][], e = new byte[blocks][];
        byte[] divisor = divisor(ec);
        int at = 0;
        for (int b = 0; b < blocks; b++) {
            int len = shortLen + (b >= blocks - longBlocks ? 1 : 0);
            d[b] = java.util.Arrays.copyOfRange(data, at, at + len);
            at += len;
            e[b] = remainder(d[b], divisor);
        }
        byte[] out = new byte[TOTAL[version - 1]];
        int o = 0;
        for (int i = 0; i <= shortLen; i++)
            for (int b = 0; b < blocks; b++)
                if (i < d[b].length) out[o++] = d[b][i];
        for (int i = 0; i < ec; i++)
            for (int b = 0; b < blocks; b++) out[o++] = e[b][i];
        return out;
    }

    private static int multiply(int x, int y) {
        int z = 0;
        for (int i = 7; i >= 0; i--) {
            z = (z << 1) ^ ((z >>> 7) * 0x11D);
            z ^= ((y >>> i) & 1) * x;
        }
        return z;
    }

    private static byte[] divisor(int degree) {
        byte[] r = new byte[degree];
        r[degree - 1] = 1;
        int root = 1;
        for (int i = 0; i < degree; i++) {
            for (int j = 0; j < degree; j++) {
                r[j] = (byte) multiply(r[j] & 255, root);
                if (j + 1 < degree) r[j] ^= r[j + 1];
            }
            root = multiply(root, 2);
        }
        return r;
    }

    private static byte[] remainder(byte[] data, byte[] divisor) {
        byte[] r = new byte[divisor.length];
        for (byte b : data) {
            int factor = (b ^ r[0]) & 255;
            System.arraycopy(r, 1, r, 0, r.length - 1);
            r[r.length - 1] = 0;
            for (int i = 0; i < r.length; i++) r[i] ^= (byte) multiply(divisor[i] & 255, factor);
        }
        return r;
    }

    private static void set(boolean[][] m, boolean[][] fixed, int x, int y, boolean dark) {
        m[y][x] = dark;
        fixed[y][x] = true;
    }

    private static void patterns(boolean[][] m, boolean[][] fixed, int version) {
        int size = m.length;
        for (int i = 0; i < size; i++) {
            set(m, fixed, 6, i, i % 2 == 0);
            set(m, fixed, i, 6, i % 2 == 0);
        }
        int[][] finders = {{3, 3}, {size - 4, 3}, {3, size - 4}};
        for (int[] f : finders)
            for (int dy = -4; dy <= 4; dy++)
                for (int dx = -4; dx <= 4; dx++) {
                    int x = f[0] + dx, y = f[1] + dy, d = Math.max(Math.abs(dx), Math.abs(dy));
                    if (x >= 0 && x < size && y >= 0 && y < size) set(m, fixed, x, y, d != 2 && d != 4);
                }
        if (version > 1) {
            int count = version / 7 + 2;
            int step = (version * 4 + count * 2 + 1) / (count * 2 - 2) * 2;
            int[] pos = new int[count];
            pos[0] = 6;
            for (int i = count - 1, p = size - 7; i > 0; i--, p -= step) pos[i] = p;
            for (int i = 0; i < count; i++)
                for (int j = 0; j < count; j++) {
                    if ((i == 0 && j == 0) || (i == 0 && j == count - 1) || (i == count - 1 && j == 0)) continue;
                    for (int dy = -2; dy <= 2; dy++)
                        for (int dx = -2; dx <= 2; dx++)
                            set(m, fixed, pos[i] + dx, pos[j] + dy, Math.max(Math.abs(dx), Math.abs(dy)) != 1);
                }
        }
        format(m, fixed, 0);  // reserve
        if (version >= 7) {
            int rem = version;
            for (int i = 0; i < 12; i++) rem = (rem << 1) ^ ((rem >>> 11) * 0x1F25);
            int bits = version << 12 | rem;
            for (int i = 0; i < 18; i++) {
                boolean dark = ((bits >>> i) & 1) != 0;
                int a = size - 11 + i % 3, b = i / 3;
                set(m, fixed, a, b, dark);
                set(m, fixed, b, a, dark);
            }
        }
    }

    private static void format(boolean[][] m, boolean[][] fixed, int mask) {
        int size = m.length, data = mask;  // level M's bits are 00
        int rem = data;
        for (int i = 0; i < 10; i++) rem = (rem << 1) ^ ((rem >>> 9) * 0x537);
        int bits = (data << 10 | rem) ^ 0x5412;
        for (int i = 0; i <= 5; i++) set(m, fixed, 8, i, bit(bits, i));
        set(m, fixed, 8, 7, bit(bits, 6));
        set(m, fixed, 8, 8, bit(bits, 7));
        set(m, fixed, 7, 8, bit(bits, 8));
        for (int i = 9; i < 15; i++) set(m, fixed, 14 - i, 8, bit(bits, i));
        for (int i = 0; i < 8; i++) set(m, fixed, size - 1 - i, 8, bit(bits, i));
        for (int i = 8; i < 15; i++) set(m, fixed, 8, size - 15 + i, bit(bits, i));
        set(m, fixed, 8, size - 8, true);
    }

    private static boolean bit(int v, int i) {
        return ((v >>> i) & 1) != 0;
    }
}
