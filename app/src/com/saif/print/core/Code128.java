package com.saif.print.core;

/** Code 128, set B (printable ASCII). Returns the modules, true = bar. */
public final class Code128 {
    private static final String[] W = ("212222 222122 222221 121223 121322 131222 122213 122312 132212 221213 "
            + "221312 231212 112232 122132 122231 113222 123122 123221 223211 221132 221231 213212 223112 312131 "
            + "311222 321122 321221 312212 322112 322211 212123 212321 232121 111323 131123 131321 112313 132113 "
            + "132311 211313 231113 231311 112133 112331 132131 113123 113321 133121 313121 211331 231131 213113 "
            + "213311 213131 311123 311321 331121 312113 312311 332111 314111 221411 431111 111224 111422 121124 "
            + "121421 141122 141221 112214 112412 122114 122411 142112 142211 241211 221114 413111 241112 134111 "
            + "111242 121142 121241 114212 124112 124211 411212 421112 421211 212141 214121 412121 111143 111341 "
            + "131141 114113 114311 411113 411311 113141 114131 311141 411131 211412 211214 211232 2331112").split(" ");

    private Code128() { }

    public static boolean[] encode(String text) {
        if (text.isEmpty()) throw new IllegalArgumentException("empty barcode");
        StringBuilder widths = new StringBuilder(W[104]);
        int sum = 104;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < 32 || c > 126) throw new IllegalArgumentException("barcode takes English letters and digits");
            widths.append(W[c - 32]);
            sum += (c - 32) * (i + 1);
        }
        widths.append(W[sum % 103]).append(W[106]);
        int n = 0;
        for (int i = 0; i < widths.length(); i++) n += widths.charAt(i) - '0';
        boolean[] out = new boolean[n];
        int at = 0;
        for (int i = 0; i < widths.length(); i++)
            for (int k = widths.charAt(i) - '0'; k > 0; k--) out[at++] = i % 2 == 0;
        return out;
    }
}
