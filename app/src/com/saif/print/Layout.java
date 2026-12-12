package com.saif.print;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;

import com.saif.print.core.Plan;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * The print settings that change what is on the paper, drawn by the app itself, so that
 * every printer gets them and the preview shows them.
 */
final class Layout {
    private Layout() { }

    /** True when the settings leave the pages as they are. */
    static boolean plain(Job.Options o) {
        return o.color == 0 && o.orientation == 0 && o.scale == 100 && !o.fill && o.margin == 0 && o.brightness == 0
                && o.contrast == 0 && o.saturation == 0 && !o.mirror && !o.negative && o.perSheet == 1 && !o.booklet
                && o.poster == 1 && o.watermark.isEmpty() && o.header.isEmpty() && !o.numbers && !o.stamp && o.rotate == 0;
    }

    private static final class Face {
        final int[] pages;
        final int tile;

        Face(int[] pages, int tile) {
            this.pages = pages;
            this.tile = tile;
        }
    }

    /**
     * The sheets to print. paper is the width and height in millimetres, null on a receipt roll.
     * For the screen a sideways sheet is shown sideways; for the printer it is turned to fit the paper.
     */
    static Pages compose(final Pages source, List<Integer> chosen, final Job.Options o, final float[] paper,
                         final boolean forScreen) {
        final int perSheet = paper == null ? 1 : o.perSheet;
        final boolean booklet = paper != null && o.booklet;
        final int poster = paper == null || booklet || perSheet > 1 ? 1 : o.poster;
        final List<Face> faces = new ArrayList<>();
        if (booklet) {
            for (int[] pair : Plan.booklet(chosen.size(), o.rtl)) {
                faces.add(new Face(new int[] {pair[0] < 0 ? -1 : chosen.get(pair[0]), pair[1] < 0 ? -1 : chosen.get(pair[1])}, 0));
            }
        } else if (poster > 1) {
            for (int page : chosen) {
                for (int t = 0; t < poster * poster; t++) faces.add(new Face(new int[] {page}, t));
            }
        } else {
            for (int i = 0; i < chosen.size(); i += perSheet) {
                int[] some = new int[Math.min(perSheet, chosen.size() - i)];
                for (int k = 0; k < some.length; k++) some[k] = chosen.get(i + k);
                faces.add(new Face(some, 0));
            }
        }
        return new Pages() {
            @Override int count() {
                return faces.size();
            }

            // The source stays open: it belongs to the activity.
            @Override Bitmap page(int index, int width) throws IOException {
                Face face = faces.get(index);
                Bitmap out;
                boolean sideways = false;
                if (paper == null) {
                    out = turned(source.page(face.pages[0], width), o.rotate).copy(Bitmap.Config.ARGB_8888, true);
                } else {
                    int height = Math.round(width * paper[1] / paper[0]);
                    int[] grid = booklet ? new int[] {2, 1, 1} : Plan.grid(perSheet);
                    sideways = grid[2] == 1;
                    if (perSheet == 1 && !booklet) {
                        Bitmap probe = turned(source.page(face.pages[0], 200), o.rotate);
                        sideways = (probe.getWidth() > probe.getHeight()) != (width > height);
                    }
                    if (o.orientation == 1) sideways = false;
                    if (o.orientation == 2) sideways = true;
                    int w = sideways ? height : width, h = sideways ? width : height;
                    int columns = grid[0], rows = grid[1];
                    // The longer side of the grid follows the longer side of the sheet.
                    if ((w > h) != (columns > rows) && columns != rows) {
                        columns = grid[1];
                        rows = grid[0];
                    }
                    out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                    out.eraseColor(Color.WHITE);
                    Canvas canvas = new Canvas(out);
                    float margin = o.margin * width / paper[0];
                    RectF area = new RectF(margin, margin, w - margin, h - margin);
                    float cw = area.width() / columns, ch = area.height() / rows;
                    float gap = columns * rows > 1 ? width / 100f : 0;
                    Paint smooth = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
                    Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
                    line.setStyle(Paint.Style.STROKE);
                    line.setStrokeWidth(Math.max(1, width / 600f));
                    for (int k = 0; k < face.pages.length; k++) {
                        if (face.pages[k] < 0) continue;
                        int column = k % columns, row = k / columns;
                        // A booklet's pair is already left and right.
                        if (o.rtl && !booklet) column = columns - 1 - column;
                        RectF cell = new RectF(area.left + column * cw, area.top + row * ch,
                                area.left + (column + 1) * cw, area.top + (row + 1) * ch);
                        cell.inset(gap, gap);
                        Bitmap b = turned(source.page(face.pages[k], Math.round(cell.width()) * poster), o.rotate);
                        float bw = cell.width() * poster, bh = cell.height() * poster;
                        float sx = bw / b.getWidth(), sy = bh / b.getHeight();
                        float s = (o.fill ? Math.max(sx, sy) : Math.min(sx, sy)) * o.scale / 100f;
                        float dw = b.getWidth() * s, dh = b.getHeight() * s;
                        float x = cell.left + (bw - dw) / 2 - (face.tile % poster) * cell.width();
                        float y = cell.top + (bh - dh) / 2 - (face.tile / poster) * cell.height();
                        canvas.save();
                        canvas.clipRect(cell);
                        canvas.drawBitmap(b, null, new RectF(x, y, x + dw, y + dh), smooth);
                        canvas.restore();
                        if (o.border) canvas.drawRect(cell, line);
                    }
                }
                out = coloured(out, o);
                write(out, index, faces.size(), width);
                if (sideways && !forScreen) out = turned(out, 90);
                return out;
            }

            private void write(Bitmap out, int index, int count, int width) {
                Canvas canvas = new Canvas(out);
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setTextAlign(Paint.Align.CENTER);
                float cx = out.getWidth() / 2f;
                if (!o.watermark.isEmpty()) {
                    p.setColor(0x40000000);
                    fit(p, o.watermark, width / 9f, out.getWidth() * 0.9f);
                    canvas.save();
                    canvas.rotate(-35, cx, out.getHeight() / 2f);
                    canvas.drawText(o.watermark, cx, out.getHeight() / 2f, p);
                    canvas.restore();
                }
                p.setColor(Color.BLACK);
                if (!o.header.isEmpty()) {
                    fit(p, o.header, width / 36f, out.getWidth() * 0.9f);
                    canvas.drawText(o.header, cx, width / 24f, p);
                }
                String foot = o.numbers ? (index + 1) + " / " + count : "";
                if (o.stamp) {
                    String date = android.text.format.DateFormat.format("yyyy-MM-dd HH:mm", new java.util.Date()).toString();
                    foot = foot.isEmpty() ? date : foot + "  ·  " + date;
                }
                if (!foot.isEmpty()) {
                    fit(p, foot, width / 42f, out.getWidth() * 0.9f);
                    canvas.drawText(foot, cx, out.getHeight() - width / 60f, p);
                }
            }
        };
    }

    private static void fit(Paint p, String text, float size, float most) {
        p.setTextSize(size);
        float wide = p.measureText(text);
        if (wide > most) p.setTextSize(size * most / wide);
    }

    private static Bitmap turned(Bitmap b, int degrees) {
        if (degrees == 0) return b;
        Matrix m = new Matrix();
        m.postRotate(degrees);
        return Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
    }

    /** Colour mode, brightness, contrast, saturation, negative and mirror, over the whole sheet. */
    private static Bitmap coloured(Bitmap in, Job.Options o) {
        ColorMatrix m = new ColorMatrix();
        m.setSaturation(o.color > 0 ? 0 : 1 + o.saturation / 100f);
        float c = 1 + o.contrast / 100f, shift = 128 * (1 - c) + o.brightness * 1.27f;
        m.postConcat(new ColorMatrix(new float[] {c, 0, 0, 0, shift, 0, c, 0, 0, shift, 0, 0, c, 0, shift, 0, 0, 0, 1, 0}));
        if (o.negative) {
            m.postConcat(new ColorMatrix(new float[] {-1, 0, 0, 0, 255, 0, -1, 0, 0, 255, 0, 0, -1, 0, 255, 0, 0, 0, 1, 0}));
        }
        Bitmap out = Bitmap.createBitmap(in.getWidth(), in.getHeight(), Bitmap.Config.ARGB_8888);
        Paint paint = new Paint();
        paint.setColorFilter(new ColorMatrixColorFilter(m));
        Canvas canvas = new Canvas(out);
        if (o.mirror) canvas.scale(-1, 1, in.getWidth() / 2f, 0);
        canvas.drawBitmap(in, (Rect) null, new Rect(0, 0, in.getWidth(), in.getHeight()), paint);
        if (o.color == 2) {
            int[] row = new int[out.getWidth()];
            for (int y = 0; y < out.getHeight(); y++) {
                out.getPixels(row, 0, row.length, 0, y, row.length, 1);
                for (int x = 0; x < row.length; x++) row[x] = (row[x] & 255) < 160 ? Color.BLACK : Color.WHITE;
                out.setPixels(row, 0, row.length, 0, y, row.length, 1);
            }
        }
        return out;
    }
}
