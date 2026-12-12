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
    public static final int PRINT_JOB = 0x0002, CANCEL_JOB = 0x0008, GET_JOBS = 0x000A,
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
            head(0x37, "", 0);
        }

        private void member(String name) throws IOException {
            string(0x4A, "", name);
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

    /** Sends the request, with the document after it for Print-Job. */
    public static Response send(String httpUrl, byte[] request, byte[] document) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(httpUrl).openConnection();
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
        if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
        try (InputStream in = c.getInputStream()) {
            return parse(in);
        } finally {
            c.disconnect();
        }
    }
}
