package com.saif.print;

import android.content.Context;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.print.PageRange;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintDocumentInfo;
import android.print.PrintManager;

import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/**
 * Android's own print service: it reaches every printer that has a service or a maker's
 * plugin installed, including those whose language this app does not speak.
 */
final class SystemPrint {
    private SystemPrint() { }

    static void print(Context activity, final Job job, final int pageCount, final Runnable done) {
        PrintManager m = (PrintManager) activity.getSystemService(Context.PRINT_SERVICE);
        m.print("طباعتي", new PrintDocumentAdapter() {
            @Override
            public void onLayout(PrintAttributes old, PrintAttributes now, CancellationSignal cancel,
                                 LayoutResultCallback callback, Bundle extras) {
                if (cancel.isCanceled()) {
                    callback.onLayoutCancelled();
                    return;
                }
                callback.onLayoutFinished(new PrintDocumentInfo.Builder("print.pdf")
                        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(pageCount).build(), true);
            }

            @Override
            public void onWrite(PageRange[] ranges, ParcelFileDescriptor to, CancellationSignal cancel,
                                WriteResultCallback callback) {
                try (OutputStream out = new FileOutputStream(to.getFileDescriptor())) {
                    job.writePdf(out);
                    callback.onWriteFinished(new PageRange[] {PageRange.ALL_PAGES});
                } catch (IOException | RuntimeException | OutOfMemoryError e) {
                    callback.onWriteFailed(String.valueOf(e.getMessage()));
                }
            }

            @Override
            public void onFinish() {
                done.run();
            }
        }, null);
    }
}
