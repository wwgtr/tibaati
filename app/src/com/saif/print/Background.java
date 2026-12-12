package com.saif.print;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/** The colour behind the glass: glass shows nothing over a flat one. */
final class Background extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    Background(Context c) {
        super(c);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        paint.setShader(new LinearGradient(0, 0, w, h, 0xFF121638, 0xFF241445, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, paint);
        orb(canvas, w * 0.85f, h * 0.10f, w * 0.55f, 0xFF3D7BFF);
        orb(canvas, w * 0.05f, h * 0.36f, w * 0.50f, 0xFFB04CFF);
        orb(canvas, w * 0.95f, h * 0.62f, w * 0.48f, 0xFF00C2B8);
        orb(canvas, w * 0.20f, h * 0.90f, w * 0.58f, 0xFFFF5C8A);
    }

    private void orb(Canvas canvas, float x, float y, float r, int color) {
        paint.setShader(new RadialGradient(x, y, r, new int[] {color, color & 0x99FFFFFF, color & 0x00FFFFFF},
                new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, r, paint);
    }
}
