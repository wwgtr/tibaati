package com.saif.print.core;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** What a network printer can be asked besides printing. */
public final class Wifi {
    private Wifi() { }

    public static final class Supply {
        public final String name;
        /** 0 to 100, or -1 where the printer does not say. */
        public final int level;
        public final int color;

        Supply(String name, int level, int color) {
            this.name = name;
            this.level = level;
            this.color = color;
        }
    }

    public static final class Job {
        public final int id;
        public final String name, state;

        Job(int id, String name, String state) {
            this.id = id;
            this.name = name;
            this.state = state;
        }
    }

    /** The address that answered IPP, with what the printer said there. */
    public static final class Printer {
        public final String url, uri;
        public final Ipp.Response about;

        Printer(String url, String uri, Ipp.Response about) {
            this.url = url;
            this.uri = uri;
            this.about = about;
        }

        public String first(String name) {
            List<String> v = about.all(name);
            return v.isEmpty() ? "" : v.get(0);
        }

        public String state() {
            switch (first("printer-state")) {
                case "3": return "جاهزة";
                case "4": return "تطبع الآن";
                case "5": return "متوقفة";
                default: return "غير معروفة";
            }
        }

        public List<String> problems() {
            List<String> out = new ArrayList<>();
            for (String r : about.all("printer-state-reasons")) {
                if (!r.equals("none")) out.add(reason(r));
            }
            return out;
        }

        public List<Supply> supplies() {
            List<String> names = about.all("marker-names"), levels = about.all("marker-levels"),
                    colors = about.all("marker-colors");
            List<Supply> out = new ArrayList<>();
            for (int i = 0; i < Math.min(names.size(), levels.size()); i++) {
                int level = number(levels.get(i), -1);
                int color = 0xFF9E9E9E;
                if (i < colors.size() && colors.get(i).matches("#[0-9a-fA-F]{6}.*"))
                    color = 0xFF000000 | Integer.parseInt(colors.get(i).substring(1, 7), 16);
                out.add(new Supply(names.get(i), level > 100 ? 100 : level < 0 ? -1 : level, color));
            }
            return out;
        }

        public List<Job> jobs() throws IOException {
            Ipp.Request r = new Ipp.Request(Ipp.GET_JOBS, uri);
            r.string(0x42, "requesting-user-name", "android");
            r.string(0x44, "requested-attributes", "job-id");
            r.string(0x44, "", "job-name");
            r.string(0x44, "", "job-state");
            Ipp.Response answer = ask(r);
            List<Job> out = new ArrayList<>();
            for (Map<String, List<String>> j : answer.jobs) {
                if (!j.containsKey("job-id")) continue;
                int state = number(one(j, "job-state"), 0);
                String[] words = {"في الانتظار", "محجوزة", "تطبع", "متوقفة", "ملغاة", "فشلت", "اكتملت"};
                out.add(new Job(number(one(j, "job-id"), 0), one(j, "job-name"),
                        state >= 3 && state <= 9 ? words[state - 3] : ""));
            }
            return out;
        }

        public void cancel(int job) throws IOException {
            Ipp.Request r = new Ipp.Request(Ipp.CANCEL_JOB, uri);
            r.integer(0x21, "job-id", job);
            r.string(0x42, "requesting-user-name", "android");
            ask(r);
        }

        /** Makes the printer beep or flash, to tell which one it is. */
        public void identify() throws IOException {
            Ipp.Request r = new Ipp.Request(Ipp.IDENTIFY_PRINTER, uri);
            r.string(0x42, "requesting-user-name", "android");
            ask(r);
        }

        private Ipp.Response ask(Ipp.Request r) throws IOException {
            Ipp.Response answer = Ipp.send(url, r.finish(), null);
            if (!answer.ok()) throw new IOException("الطابعة لا تدعم هذا الأمر (IPP " + Integer.toHexString(answer.status) + ")");
            return answer;
        }
    }

    public static Printer connect(String host, int port, String path) throws IOException {
        IOException last = null;
        for (String p : new String[] {path, "ipp/print", "ipp/printer", "ipp", ""}) {
            String at = host + ":" + port + "/" + p;
            try {
                String url = "http://" + at, uri = "ipp://" + at;
                Ipp.Request r = new Ipp.Request(Ipp.GET_PRINTER_ATTRIBUTES, uri);
                r.string(0x44, "requested-attributes", "all");
                Ipp.Response answer = Ipp.send(url, r.finish(), null);
                if (answer.ok()) return new Printer(url, uri, answer);
                last = new IOException("IPP " + Integer.toHexString(answer.status));
            } catch (java.net.ConnectException | java.net.SocketTimeoutException e) {
                throw new IOException("الطابعة لا تستجيب. تأكد أنها على نفس شبكة Wi-Fi");
            } catch (IOException e) {
                last = e;
            }
        }
        throw new IOException("الطابعة لا تدعم IPP: " + (last == null ? "" : last.getMessage()));
    }

    public static String reason(String r) {
        String[][] known = {{"media-empty", "الورق نفد"}, {"media-needed", "ضع ورقاً"}, {"media-jam", "ورق محشور"},
                {"media-low", "الورق قليل"}, {"toner-empty", "الحبر نفد"}, {"toner-low", "الحبر قليل"},
                {"marker-supply-empty", "الحبر نفد"}, {"marker-supply-low", "الحبر قليل"}, {"door-open", "باب مفتوح"},
                {"cover-open", "الغطاء مفتوح"}, {"offline", "غير متصلة"}, {"paused", "متوقفة مؤقتاً"}};
        for (String[] k : known) if (r.startsWith(k[0])) return k[1];
        return r;
    }

    private static String one(Map<String, List<String>> m, String name) {
        List<String> v = m.get(name);
        return v == null || v.isEmpty() ? "" : v.get(0);
    }

    private static int number(String s, int otherwise) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return otherwise;
        }
    }

    // ---- finding printers that do not announce themselves ----

    public static final class Found {
        public final String host;
        public final int port;

        Found(String host, int port) {
            this.host = host;
            this.port = port;
        }
    }

    /** The phone's own address on a private network, Wi-Fi first; null if it has none. */
    public static String localAddress() throws IOException {
        String other = null;
        Enumeration<NetworkInterface> all = NetworkInterface.getNetworkInterfaces();
        while (all != null && all.hasMoreElements()) {
            NetworkInterface n = all.nextElement();
            for (InetAddress a : Collections.list(n.getInetAddresses())) {
                if (!(a instanceof Inet4Address) || !a.isSiteLocalAddress()) continue;
                if (n.getName().startsWith("wlan")) return a.getHostAddress();
                other = a.getHostAddress();
            }
        }
        return other;
    }

    /** Knocks on the printing ports of the given addresses; the first open port of each counts. */
    public static List<Found> probe(List<String> hosts, int[] ports, int timeout) throws InterruptedException {
        ExecutorService pool = Executors.newFixedThreadPool(48);
        List<Found> found = Collections.synchronizedList(new ArrayList<>());
        for (String host : hosts) {
            pool.execute(() -> {
                for (int port : ports) {
                    try (Socket s = new Socket()) {
                        s.connect(new InetSocketAddress(host, port), timeout);
                        found.add(new Found(host, port));
                        return;
                    } catch (IOException closed) {
                        // Nothing there: try the next port.
                    }
                }
            });
        }
        pool.shutdown();
        pool.awaitTermination(60, TimeUnit.SECONDS);
        List<Found> out = new ArrayList<>(found);
        out.sort((a, b) -> a.host.compareTo(b.host));
        return out;
    }

    /** The other addresses of a /24 network. */
    public static List<String> neighbours(String own) {
        String base = own.substring(0, own.lastIndexOf('.') + 1);
        List<String> out = new ArrayList<>();
        for (int i = 1; i < 255; i++) if (!(base + i).equals(own)) out.add(base + i);
        return out;
    }
}
