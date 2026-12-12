package com.saif.print;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;

import com.saif.print.core.Code128;
import com.saif.print.core.Qr;

/** A barcode or QR code as a picture, with its quiet zone. */
final class Barcodes {
    private Barcodes() { }

    static Bitmap qr(String text) {
        boolean[][] m = Qr.encode(text);
        int scale = 12, size = (m.length + 8) * scale;
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        b.eraseColor(Color.WHITE);
        Canvas c = new Canvas(b);
        Paint p = new Paint();
        p.setColor(Color.BLACK);
        for (int y = 0; y < m.length; y++)
            for (int x = 0; x < m.length; x++)
                if (m[y][x]) c.drawRect((x + 4) * scale, (y + 4) * scale, (x + 5) * scale, (y + 5) * scale, p);
        return b;
    }

    static Bitmap code128(String text) {
        boolean[] bars = Code128.encode(text);
        int scale = 3, width = (bars.length + 20) * scale, height = Math.max(180, width / 3);
        Bitmap b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        b.eraseColor(Color.WHITE);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.BLACK);
        p.setAntiAlias(false);
        for (int i = 0; i < bars.length; i++)
            if (bars[i]) c.drawRect((i + 10) * scale, 12, (i + 11) * scale, height - 48, p);
        p.setAntiAlias(true);
        p.setTextSize(30);
        p.setTextAlign(Paint.Align.CENTER);
        c.drawText(text, width / 2f, height - 12, p);
        return b;
    }
}
