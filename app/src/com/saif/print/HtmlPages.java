package com.saif.print;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/** Lays HTML or a web address out in a WebView behind the screen and cuts it into pages. */
final class HtmlPages {
    interface Done {
        void pages(List<File> files);
        void failed(String why);
    }

    private static final int MAX_PAGES = 30;

    private HtmlPages() { }

    /**
     * cssWidth: the layout's width; outWidth: a page picture's; ratio: a page's height over its
     * width, or 0 for one long page (a receipt).
     */
    static void render(final Activity a, final FrameLayout behind, String html, String address,
                       final int cssWidth, final int outWidth, final float ratio, final Done done) {
        final WebView web = new WebView(a);
        web.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        web.setInitialScale(Math.round(a.getResources().getDisplayMetrics().density * 100));
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.getSettings().setJavaScriptEnabled(address != null);
        float density = a.getResources().getDisplayMetrics().density;
        final int width = Math.round(cssWidth * density);
        behind.addView(web, 0, new FrameLayout.LayoutParams(width, Math.round(width * 1.4f)));
        final Handler main = new Handler(Looper.getMainLooper());
        final boolean[] finished = {false};
        final Runnable capture = () -> {
            if (finished[0]) return;
            finished[0] = true;
            try {
                done.pages(cut(a, web, width, outWidth, ratio));
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                done.failed("تعذر رسم الصفحة: " + e.getMessage());
            } finally {
                behind.removeView(web);
                web.destroy();
            }
        };
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                main.removeCallbacks(capture);
                main.postDelayed(capture, address != null ? 2500 : 600);
            }
        });
        // A page that never finishes loading is printed as far as it got.
        main.postDelayed(capture, 25000);
        if (address != null) web.loadUrl(address);
        else web.loadDataWithBaseURL(null, html, "text/html", "utf-8", null);
    }

    private static List<File> cut(Activity a, WebView web, int width, int outWidth, float ratio) throws IOException {
        float density = a.getResources().getDisplayMetrics().density;
        int height = Math.max(1, Math.round(web.getContentHeight() * density));
        height = Math.min(height, width * (ratio == 0 ? 10 : MAX_PAGES * 2));
        web.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        web.layout(0, 0, width, height);
        int slice = ratio == 0 ? height : Math.max(1, Math.round(width * ratio));
        float scale = outWidth / (float) width;
        List<File> files = new ArrayList<>();
        File dir = new File(a.getCacheDir(), "html");
        dir.mkdirs();
        long stamp = System.nanoTime();
        for (int top = 0; top < height && files.size() < MAX_PAGES; top += slice) {
            int h = ratio == 0 ? Math.round(height * scale) : Math.round(outWidth * ratio);
            Bitmap b = Bitmap.createBitmap(outWidth, Math.max(1, h), Bitmap.Config.ARGB_8888);
            b.eraseColor(Color.WHITE);
            Canvas c = new Canvas(b);
            c.scale(scale, scale);
            c.translate(0, -top);
            c.clipRect(0, top, width, Math.min(height, top + slice));
            web.draw(c);
            File f = new File(dir, stamp + "-" + files.size() + ".png");
            try (OutputStream out = new FileOutputStream(f)) {
                b.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
            b.recycle();
            files.add(f);
        }
        return files;
    }
}
