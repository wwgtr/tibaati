package com.saif.print;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;

import java.io.IOException;
import java.util.List;

/** Several pages on a sheet, a watermark and page numbers, drawn by the app so every printer gets them. */
final class Layout {
    private Layout() { }

    static Pages compose(final Pages source, final List<Integer> chosen, final int perSheet,
                         final String watermark, final boolean numbers) {
        final int sheets = (chosen.size() + perSheet - 1) / perSheet;
        return new Pages() {
            @Override int count() {
                return sheets;
            }

            // The source stays open: it belongs to the activity.
            @Override Bitmap page(int index, int width) throws IOException {
                Bitmap out;
                if (perSheet == 1) {
                    out = source.page(chosen.get(index), width).copy(Bitmap.Config.ARGB_8888, true);
                } else {
                    out = Bitmap.createBitmap(width, Math.round(width * 297f / 210), Bitmap.Config.ARGB_8888);
                    out.eraseColor(Color.WHITE);
                    Canvas canvas = new Canvas(out);
                    int columns = perSheet == 4 ? 2 : 1;
                    float cw = out.getWidth() / (float) columns, ch = out.getHeight() / 2f, gap = width / 80f;
                    for (int k = 0; k < perSheet && index * perSheet + k < chosen.size(); k++) {
                        Bitmap b = source.page(chosen.get(index * perSheet + k), Math.round(cw));
                        // Two upright pages share a sheet by lying on their sides.
                        if (perSheet == 2 && b.getHeight() > b.getWidth()) {
                            Matrix m = new Matrix();
                            m.postRotate(90);
                            b = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
                        }
                        float x = (k % columns) * cw, y = (k / columns) * ch;
                        float scale = Math.min((cw - 2 * gap) / b.getWidth(), (ch - 2 * gap) / b.getHeight());
                        float w = b.getWidth() * scale, h = b.getHeight() * scale;
                        canvas.drawBitmap(b, null, new RectF(x + (cw - w) / 2, y + (ch - h) / 2,
                                x + (cw + w) / 2, y + (ch + h) / 2), new Paint(Paint.FILTER_BITMAP_FLAG));
                    }
                }
                Canvas canvas = new Canvas(out);
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setTextAlign(Paint.Align.CENTER);
                if (!watermark.isEmpty()) {
                    p.setColor(0x40000000);
                    p.setTextSize(width / 9f);
                    float fits = p.measureText(watermark);
                    if (fits > width * 0.9f) p.setTextSize(width / 9f * width * 0.9f / fits);
                    canvas.save();
                    canvas.rotate(-35, out.getWidth() / 2f, out.getHeight() / 2f);
                    canvas.drawText(watermark, out.getWidth() / 2f, out.getHeight() / 2f, p);
                    canvas.restore();
                }
                if (numbers) {
                    p.setColor(Color.BLACK);
                    p.setTextSize(width / 40f);
                    canvas.drawText((index + 1) + " / " + sheets, out.getWidth() / 2f, out.getHeight() - width / 50f, p);
                }
                return out;
            }
        };
    }
}
