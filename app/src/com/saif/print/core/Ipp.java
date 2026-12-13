package com.saif.print.core;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A small IPP/2.0 client (RFC 8010, 8011): ask a printer what it takes, then print. */
public final class Ipp {
    public static final int PRINT_JOB = 0x0002, CANCEL_JOB = 0x0008, GET_JOB_ATTRIBUTES = 0x0009, GET_JOBS = 0x000A,
            GET_PRINTER_ATTRIBUTES = 0x000B, IDENTIFY_PRINTER = 0x003C;

    public static final class Response {
        public int status;
        public final Map<String, List<String>> attributes = new LinkedHashMap<>();

        /** One map for each job in an answer to Get-Jobs. */
        public final List<Map<String, List<String>>> jobs = new ArrayList<>();

        public boolean ok() {
            return status < 0x0100;
        }

        public List<String> all(String name) {
            List<String> v = attributes.get(name);
            return v == null ? new ArrayList<>() : v;
        }

        public boolean supports(String name, String value) {
            return all(name).contains(value);
        }
    }

    public static final class Request {
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private final DataOutputStream out = new DataOutputStream(bytes);
        private int group = -1;

        public Request(int operation, String printerUri) throws IOException {
            out.writeShort(0x0200);
            out.writeShort(operation);
            out.writeInt(1);
            group(0x01);
            string(0x47, "attributes-charset", "utf-8");
            string(0x48, "attributes-natural-language", "en");
            string(0x45, "printer-uri", printerUri);
        }

        public void group(int tag) throws IOException {
            if (tag != group) out.writeByte(group = tag);
        }

        public void string(int tag, String name, String value) throws IOException {
            byte[] v = value.getBytes(StandardCharsets.UTF_8);
            head(tag, name, v.length);
            out.write(v);
        }

        public void integer(int tag, String name, int value) throws IOException {
            head(tag, name, 4);
            out.writeInt(value);
        }

        /** Paper size in hundredths of a millimetre with, where given, its type and tray. */
        public void mediaCol(int width, int height, String type, String source) throws IOException {
            mediaCol(width, height, type, source, false);
        }

        /** borderless: all four margins 0, for photos to the edge of the paper. */
        public void mediaCol(int width, int height, String type, String source, boolean borderless) throws IOException {
            head(0x34, "media-col", 0);
            member("media-size");
            head(0x34, "", 0);
            member("x-dimension");
            integer(0x21, "", width);
            member("y-dimension");
            integer(0x21, "", height);
            head(0x37, "", 0);
            if (type != null) {
                member("media-type");
                string(0x44, "", type);
            }
            if (source != null) {
                member("media-source");
                string(0x44, "", source);
            }
            if (borderless) {
                for (String side : new String[] {"bottom", "left", "right", "top"}) {
                    member("media-" + side + "-margin");
                    integer(0x21, "", 0);
                }
            }
            head(0x37, "", 0);
        }

        private void member(String name) throws IOException {
            string(0x4A, "", name);
        }

        /** printer-resolution and the like, in dots per inch. */
        public void resolution(String name, int x, int y) throws IOException {
            head(0x32, name, 9);
            out.writeInt(x);
            out.writeInt(y);
            out.writeByte(3);
        }

        public void range(String name, int from, int to) throws IOException {
            head(0x33, name, 8);
            out.writeInt(from);
            out.writeInt(to);
        }

        private void head(int tag, String name, int length) throws IOException {
            byte[] n = name.getBytes(StandardCharsets.UTF_8);
            out.writeByte(tag);
            out.writeShort(n.length);
            out.write(n);
            out.writeShort(length);
        }

        public byte[] finish() throws IOException {
            out.writeByte(0x03);
            return bytes.toByteArray();
        }
    }

    public static Response parse(InputStream stream) throws IOException {
        DataInputStream in = new DataInputStream(stream);
        Response r = new Response();
        in.readUnsignedShort();
        r.status = in.readUnsignedShort();
        in.readInt();
        String last = null;
        Map<String, List<String>> job = null;
        while (true) {
            int tag = in.read();
            if (tag < 0 || tag == 0x03) return r;
            if (tag < 0x10) {
                job = tag == 0x02 ? new LinkedHashMap<>() : null;
                if (job != null) r.jobs.add(job);
                continue;
            }
            byte[] name = new byte[in.readUnsignedShort()];
            in.readFully(name);
            byte[] value = new byte[in.readUnsignedShort()];
            in.readFully(value);
            if (name.length > 0) last = new String(name, StandardCharsets.UTF_8);
            if (last == null) continue;
            String text;
            if ((tag == 0x21 || tag == 0x23) && value.length == 4) {
                text = String.valueOf(((value[0] & 255) << 24) | ((value[1] & 255) << 16)
                        | ((value[2] & 255) << 8) | (value[3] & 255));
            } else if (tag == 0x33 && value.length == 8) {
                text = java.nio.ByteBuffer.wrap(value).getInt(0) + "-" + java.nio.ByteBuffer.wrap(value).getInt(4);
            } else if (tag == 0x32 && value.length == 9) {
                int x = java.nio.ByteBuffer.wrap(value).getInt(0), y = java.nio.ByteBuffer.wrap(value).getInt(4);
                if (value[8] == 4) {  // dots per centimetre
                    x = Math.round(x * 2.54f);
                    y = Math.round(y * 2.54f);
                }
                text = x + "x" + y;
            } else if (tag == 0x22 && value.length == 1) {
                text = value[0] != 0 ? "true" : "false";
            } else {
                text = new String(value, StandardCharsets.UTF_8);
            }
            r.attributes.computeIfAbsent(last, k -> new ArrayList<>()).add(text);
            if (job != null) job.computeIfAbsent(last, k -> new ArrayList<>()).add(text);
        }
    }

    // ---- sending, with every exchange written to the journal ----

    /** Printers found to want TLS (ipps), by host and port. */
    private static final java.util.Set<String> TLS = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public static void preferTls(String host, int port) {
        TLS.add(host + ":" + port);
    }

    private static final class NeedsTls extends IOException {
        NeedsTls() {
            super("HTTP 426");
        }
    }

    /** Sends the request, with the document after it for Print-Job. */
    public static Response send(String httpUrl, byte[] request, byte[] document) throws IOException {
        URL u = new URL(httpUrl);
        String key = u.getHost() + ":" + u.getPort();
        int operation = request.length > 3 ? ((request[2] & 255) << 8) | (request[3] & 255) : 0;
        long start = System.nanoTime();
        String secureUrl = "https" + httpUrl.substring(httpUrl.indexOf(':'));
        boolean tls = TLS.contains(key);
        try {
            Response r;
            if (tls) {
                r = post(secureUrl, request, document);
            } else {
                try {
                    r = post(httpUrl, request, document);
                } catch (java.net.ConnectException | java.net.SocketTimeoutException e) {
                    throw e;
                } catch (NeedsTls | java.net.SocketException | java.io.EOFException e) {
                    trace(operation, httpUrl, request, document, null, e, start);
                    // A printer that takes only encrypted IPP drops a plain request.
                    r = post(secureUrl, request, document);
                    TLS.add(key);
                    tls = true;
                    Journal.detail("الطابعة تطلب اتصالاً مشفراً (IPPS): سيُستخدم من الآن");
                }
            }
            if (!(operation == GET_JOB_ATTRIBUTES && r.ok())) trace(operation, tls ? secureUrl : httpUrl, request, document, r, null, start);
            return r;
        } catch (IOException e) {
            trace(operation, tls ? secureUrl : httpUrl, request, document, null, e, start);
            throw e;
        }
    }

    private static Response post(String url, byte[] request, byte[] document) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        if (c instanceof javax.net.ssl.HttpsURLConnection && local(c.getURL().getHost())) trustPrinter((javax.net.ssl.HttpsURLConnection) c);
        c.setConnectTimeout(8000);
        c.setReadTimeout(60000);
        c.setDoOutput(true);
        c.setRequestMethod("POST");
        c.setRequestProperty("Content-Type", "application/ipp");
        c.setFixedLengthStreamingMode(request.length + (document == null ? 0 : document.length));
        try (OutputStream out = c.getOutputStream()) {
            out.write(request);
            if (document != null) out.write(document);
        }
        int code = c.getResponseCode();
        if (code == 426) throw new NeedsTls();
        if (code != 200) throw new IOException("HTTP " + code + " " + (c.getResponseMessage() == null ? "" : c.getResponseMessage()));
        try (InputStream in = c.getInputStream()) {
            return parse(in);
        } finally {
            c.disconnect();
        }
    }

    /** A printer on the home network signs its own certificate: no authority can vouch for it. */
    private static boolean local(String host) {
        try {
            java.net.InetAddress a = java.net.InetAddress.getByName(host.replace("[", "").replace("]", ""));
            return a.isSiteLocalAddress() || a.isLinkLocalAddress() || a.isLoopbackAddress();
        } catch (IOException e) {
            return false;
        }
    }

    private static void trustPrinter(javax.net.ssl.HttpsURLConnection c) {
        try {
            javax.net.ssl.TrustManager[] any = {new javax.net.ssl.X509TrustManager() {
                @Override public void checkClientTrusted(java.security.cert.X509Certificate[] chain, String type) { }
                @Override public void checkServerTrusted(java.security.cert.X509Certificate[] chain, String type) { }
                @Override public java.security.cert.X509Certificate[] getAcceptedIssuers() {
                    return new java.security.cert.X509Certificate[0];
                }
            }};
            javax.net.ssl.SSLContext tls = javax.net.ssl.SSLContext.getInstance("TLS");
            tls.init(null, any, null);
            c.setSSLSocketFactory(tls.getSocketFactory());
            c.setHostnameVerifier((name, session) -> true);
        } catch (java.security.GeneralSecurityException e) {
            // The platform's own checks stay.
        }
    }

    private static void trace(int operation, String url, byte[] request, byte[] document, Response r, IOException e, long start) {
        StringBuilder b = new StringBuilder("IPP ").append(operationName(operation)).append(" → ").append(url);
        try {
            Response asked = parse(new java.io.ByteArrayInputStream(request));
            StringBuilder sent = new StringBuilder();
            for (Map.Entry<String, List<String>> a : asked.attributes.entrySet()) {
                if (a.getKey().startsWith("attributes-") || a.getKey().equals("printer-uri")) continue;
                sent.append(a.getKey()).append('=').append(String.join(",", a.getValue())).append("; ");
            }
            if (sent.length() > 0) b.append("\n    أُرسل: ").append(sent.length() > 600 ? sent.substring(0, 600) + "…" : sent);
        } catch (IOException | RuntimeException unreadable) {
            // The request is ours; it can always be read.
        }
        if (document != null) b.append("\n    المستند: ").append(document.length).append(" بايت");
        b.append("\n    المدة: ").append((System.nanoTime() - start) / 1_000_000).append(" ms");
        if (r != null) {
            b.append("\n    الرد: ").append(statusName(r.status)).append(" (0x").append(Integer.toHexString(r.status)).append(')');
            if (!r.all("status-message").isEmpty()) b.append(" · ").append(String.join(" ", r.all("status-message")));
            if (!r.all("job-id").isEmpty()) b.append(" · job-id=").append(r.all("job-id").get(0));
            if (!r.all("job-state-reasons").isEmpty()) b.append(" · ").append(r.all("job-state-reasons"));
            if (r.ok()) Journal.detail(b.toString());
            else Journal.failed(b.toString(), null);
        } else {
            b.append("\n    الخطأ: ").append(e);
            Journal.detail(b.toString());
        }
    }

    public static String operationName(int op) {
        switch (op) {
            case PRINT_JOB: return "Print-Job";
            case CANCEL_JOB: return "Cancel-Job";
            case GET_JOB_ATTRIBUTES: return "Get-Job-Attributes";
            case GET_JOBS: return "Get-Jobs";
            case GET_PRINTER_ATTRIBUTES: return "Get-Printer-Attributes";
            case IDENTIFY_PRINTER: return "Identify-Printer";
            default: return "0x" + Integer.toHexString(op);
        }
    }

    public static String statusName(int status) {
        switch (status) {
            case 0x0000: return "successful-ok";
            case 0x0001: return "ok-ignored-or-substituted-attributes";
            case 0x0002: return "ok-conflicting-attributes";
            case 0x0400: return "client-error-bad-request";
            case 0x0401: return "client-error-forbidden";
            case 0x0402: return "client-error-not-authenticated";
            case 0x0403: return "client-error-not-authorized";
            case 0x0404: return "client-error-not-possible";
            case 0x0405: return "client-error-timeout";
            case 0x0406: return "client-error-not-found";
            case 0x0408: return "client-error-request-entity-too-large";
            case 0x040A: return "client-error-document-format-not-supported";
            case 0x040B: return "client-error-attributes-or-values-not-supported";
            case 0x040C: return "client-error-uri-scheme-not-supported";
            case 0x040E: return "client-error-conflicting-attributes";
            case 0x0411: return "client-error-document-format-error";
            case 0x0412: return "client-error-document-access-error";
            case 0x0500: return "server-error-internal-error";
            case 0x0501: return "server-error-operation-not-supported";
            case 0x0502: return "server-error-service-unavailable";
            case 0x0503: return "server-error-version-not-supported";
            case 0x0504: return "server-error-device-error";
            case 0x0505: return "server-error-temporary-error";
            case 0x0506: return "server-error-not-accepting-jobs";
            case 0x0507: return "server-error-busy";
            case 0x0508: return "server-error-job-canceled";
            default: return "status";
        }
    }
}
