package com.saif.print.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Scanning from a network multifunction printer with eSCL (Apple AirScan, Mopria Scan). */
public final class Escl {
    private Escl() { }

    public static String settings(boolean color, int dpi, boolean feeder) {
        // Regions are given in three hundredths of an inch whatever the resolution; this is A4.
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<scan:ScanSettings xmlns:scan=\"http://schemas.hp.com/imaging/escl/2011/05/03\""
                + " xmlns:pwg=\"http://www.pwg.org/schemas/2010/12/sm\">"
                + "<pwg:Version>2.0</pwg:Version><scan:Intent>Document</scan:Intent>"
                + "<pwg:ScanRegions><pwg:ScanRegion>"
                + "<pwg:ContentRegionUnits>escl:ThreeHundredthsOfInches</pwg:ContentRegionUnits>"
                + "<pwg:XOffset>0</pwg:XOffset><pwg:YOffset>0</pwg:YOffset>"
                + "<pwg:Width>2480</pwg:Width><pwg:Height>3508</pwg:Height>"
                + "</pwg:ScanRegion></pwg:ScanRegions>"
                + "<pwg:InputSource>" + (feeder ? "Feeder" : "Platen") + "</pwg:InputSource>"
                + "<scan:ColorMode>" + (color ? "RGB24" : "Grayscale8") + "</scan:ColorMode>"
                + "<scan:XResolution>" + dpi + "</scan:XResolution><scan:YResolution>" + dpi + "</scan:YResolution>"
                + "<pwg:DocumentFormat>image/jpeg</pwg:DocumentFormat>"
                + "</scan:ScanSettings>";
    }

    /** The first base address whose scanner describes itself, as http://host:port/eSCL. */
    public static String find(String host, int[] ports) throws IOException {
        for (int port : ports) {
            String base = "http://" + host + ":" + port + "/eSCL";
            try {
                HttpURLConnection c = open(base + "/ScannerCapabilities", 4000);
                int code = c.getResponseCode();
                c.disconnect();
                if (code == 200) return base;
            } catch (IOException next) {
                // Not on this port.
            }
        }
        throw new IOException("لم أجد ماسحاً ضوئياً في هذه الطابعة (eSCL)");
    }

    /** Scans and returns the pages as JPEG: one from the glass, all of them from the feeder. */
    public static List<byte[]> scan(String base, boolean color, int dpi, boolean feeder) throws IOException, InterruptedException {
        byte[] body = settings(color, dpi, feeder).getBytes(StandardCharsets.UTF_8);
        HttpURLConnection c = open(base + "/ScanJobs", 15000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setInstanceFollowRedirects(false);
        c.setRequestProperty("Content-Type", "text/xml");
        try (OutputStream out = c.getOutputStream()) {
            out.write(body);
        }
        int code = c.getResponseCode();
        String location = c.getHeaderField("Location");
        c.disconnect();
        if (code == 503) throw new IOException("الماسح مشغول، حاول بعد قليل");
        if (code != 201 || location == null) throw new IOException("رفض الماسح الطلب (HTTP " + code + ")");
        // Printers often name themselves in a way the phone cannot resolve: keep our host and their path.
        URL at = new URL(new URL(base + "/"), location);
        URL ours = new URL(base);
        String job = "http://" + ours.getAuthority() + at.getPath();
        if (job.endsWith("/")) job = job.substring(0, job.length() - 1);

        List<byte[]> pages = new ArrayList<>();
        long total = 0;
        int busy = 0;
        while (pages.size() < 50) {
            HttpURLConnection next = open(job + "/NextDocument", 90000);
            int status = next.getResponseCode();
            if (status == 503 && busy++ < 30) {
                next.disconnect();
                Thread.sleep(1000);
                continue;
            }
            if (status != 200) {
                next.disconnect();
                if ((status == 404 || status == 410) && !pages.isEmpty()) break;
                throw new IOException("تعذر استلام الصورة من الماسح (HTTP " + status + ")");
            }
            ByteArrayOutputStream page = new ByteArrayOutputStream();
            try (InputStream in = next.getInputStream()) {
                byte[] buf = new byte[65536];
                for (int n; (n = in.read(buf)) > 0; ) {
                    if ((total += n) > 100_000_000) throw new IOException("الصور الممسوحة كبيرة جداً");
                    page.write(buf, 0, n);
                }
            }
            next.disconnect();
            pages.add(page.toByteArray());
            busy = 0;
            if (!feeder) break;
        }
        return pages;
    }

    private static HttpURLConnection open(String url, int read) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(5000);
        c.setReadTimeout(read);
        return c;
    }
}
