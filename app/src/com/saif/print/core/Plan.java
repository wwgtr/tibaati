package com.saif.print.core;

import java.util.ArrayList;
import java.util.List;

/** How pages fall onto sheets. */
public final class Plan {
    private Plan() { }

    /** Columns, rows, and 1 where the sheet lies on its side, for so many pages a sheet. */
    public static int[] grid(int perSheet) {
        switch (perSheet) {
            case 2: return new int[] {2, 1, 1};
            case 4: return new int[] {2, 2, 0};
            case 6: return new int[] {3, 2, 1};
            case 9: return new int[] {3, 3, 0};
            case 16: return new int[] {4, 4, 0};
            default: return new int[] {1, 1, 0};
        }
    }

    /**
     * The two pages on each face of a folded booklet, as {left, right}, -1 for a blank.
     * Faces alternate front and back; print on both sides, turning on the short edge.
     */
    public static List<int[]> booklet(int pages, boolean rightToLeft) {
        int n = (pages + 3) / 4 * 4;
        List<int[]> out = new ArrayList<>();
        for (int i = 0; i < n / 2; i++) {
            int low = i, high = n - 1 - i;
            int left = i % 2 == 0 ? high : low, right = i % 2 == 0 ? low : high;
            if (rightToLeft) {
                int t = left;
                left = right;
                right = t;
            }
            out.add(new int[] {left < pages ? left : -1, right < pages ? right : -1});
        }
        return out;
    }

    /** The list printed `copies` times: whole sets when collated, else each entry repeated. */
    public static List<Integer> copies(List<Integer> list, int copies, boolean collate) {
        List<Integer> out = new ArrayList<>();
        if (collate) {
            for (int c = 0; c < copies; c++) out.addAll(list);
        } else {
            for (int i : list) for (int c = 0; c < copies; c++) out.add(i);
        }
        return out;
    }

    /** Only the front faces (1), only the backs (2), or all (0): printing both sides by hand. */
    public static List<Integer> faces(List<Integer> list, int which) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) if (which == 0 || i % 2 == which - 1) out.add(list.get(i));
        return out;
    }

    /** Whether the list is every page once, in order. */
    public static boolean natural(List<Integer> list, int count) {
        if (list.size() != count) return false;
        for (int i = 0; i < count; i++) if (list.get(i) != i) return false;
        return true;
    }
}
