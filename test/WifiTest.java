import com.saif.print.core.*;
import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.InetSocketAddress;
import java.util.*;

/** The network features against a pretend printer on this machine. */
public class WifiTest {
    static int passed;
    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        passed++;
    }

    static void attr(DataOutputStream d, int tag, String name, byte[] value) throws IOException {
        d.writeByte(tag); d.writeShort(name.length()); d.writeBytes(name); d.writeShort(value.length); d.write(value);
    }

    static byte[] number(int v) { return java.nio.ByteBuffer.allocate(4).putInt(v).array(); }

    public static void main(String[] args) throws Exception {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        final int[] operation = {0}, documents = {0};
        final String[] settings = {""};
        s.createContext("/ipp/print", x -> {
            byte[] q = x.getRequestBody().readAllBytes();
            operation[0] = q[3];
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            DataOutputStream d = new DataOutputStream(b);
            d.writeShort(0x0200); d.writeShort(0); d.writeInt(1);
            if (q[3] == Ipp.GET_JOBS) {
                for (int id = 7; id <= 8; id++) {
                    d.writeByte(2);
                    attr(d, 0x21, "job-id", number(id));
                    attr(d, 0x42, "job-name", ("doc" + id).getBytes());
                    attr(d, 0x23, "job-state", number(id == 7 ? 5 : 3));
                }
            } else {
                d.writeByte(4);
                attr(d, 0x23, "printer-state", number(3));
                attr(d, 0x44, "printer-state-reasons", "toner-low-warning".getBytes());
                attr(d, 0x42, "marker-names", "Black".getBytes());
                attr(d, 0x42, "", "Cyan".getBytes());
                attr(d, 0x21, "marker-levels", number(42));
                attr(d, 0x21, "", number(-2));
                attr(d, 0x42, "marker-colors", "#000000".getBytes());
                attr(d, 0x42, "", "#00FFFF".getBytes());
            }
            d.writeByte(3);
            x.sendResponseHeaders(200, b.size());
            x.getResponseBody().write(b.toByteArray());
            x.close();
        });
        s.createContext("/eSCL", x -> {
            String path = x.getRequestURI().getPath();
            if (path.endsWith("ScannerCapabilities")) {
                x.sendResponseHeaders(200, -1);
            } else if (path.endsWith("ScanJobs")) {
                settings[0] = new String(x.getRequestBody().readAllBytes(), "UTF-8");
                documents[0] = 0;
                x.getResponseHeaders().add("Location", "http://printer.local/eSCL/ScanJobs/1");
                x.sendResponseHeaders(201, -1);
            } else if (path.equals("/eSCL/ScanJobs/1/NextDocument") && documents[0] < 2) {
                documents[0]++;
                x.sendResponseHeaders(200, 3);
                x.getResponseBody().write(new byte[] {1, 2, 3});
            } else {
                x.sendResponseHeaders(404, -1);
            }
            x.close();
        });
        s.start();
        int port = s.getAddress().getPort();

        Wifi.Printer p = Wifi.connect("127.0.0.1", port, "ipp/print");
        check(p.state().equals("جاهزة") && p.problems().equals(List.of("الحبر قليل")), "state");
        List<Wifi.Supply> ink = p.supplies();
        check(ink.size() == 2 && ink.get(0).level == 42 && ink.get(1).level == -1 && ink.get(1).color == 0xFF00FFFF, "ink");
        List<String> report = Report.lines(p);
        check(report.contains("Black: 42%") && report.contains("⚠ الحبر قليل"), "report");
        check(Report.everything(p.about).contains("marker-levels = 42, -2"), "everything");
        String id = "MFG:Xprinter;CMD:TSPL,EPL;MDL:XP-420B;";
        byte[] answer = new byte[id.length() + 2];
        answer[1] = (byte) answer.length;
        System.arraycopy(id.getBytes("US-ASCII"), 0, answer, 2, id.length());
        check(DeviceId.parse(DeviceId.text(answer, answer.length)).get("MDL").equals("XP-420B"), "device id");
        check(DeviceId.language("TSPL,EPL").equals("TSPL") && DeviceId.language("ESC/POS").equals("ESCPOS")
                && DeviceId.language("PJL,PCL5E,PCLXL").equals("PCL") && DeviceId.language("PCLXL,PCL3GUI").isEmpty()
                && DeviceId.language("URF,PWG").isEmpty(), "language");
        List<Wifi.Job> jobs = p.jobs();
        check(jobs.size() == 2 && jobs.get(0).id == 7 && jobs.get(1).name.equals("doc8") && jobs.get(0).state.equals("تطبع"), "jobs");
        p.cancel(7);
        check(operation[0] == Ipp.CANCEL_JOB, "cancel");
        p.identify();
        check(operation[0] == Ipp.IDENTIFY_PRINTER, "identify");

        String base = Escl.find("127.0.0.1", new int[] {1, port});
        check(Escl.scan(base, true, 300, false).size() == 1, "glass gives one page");
        check(settings[0].contains("<pwg:InputSource>Platen<") && settings[0].contains("RGB24"), "settings");
        check(Escl.scan(base, false, 150, true).size() == 2, "feeder gives all pages");

        List<Wifi.Found> found = Wifi.probe(List.of("127.0.0.1"), new int[] {1, port}, 500);
        check(found.size() == 1 && found.get(0).port == port, "probe");
        check(Wifi.neighbours("192.168.1.5").size() == 253, "neighbours");

        check(Select.pages("", 4, 0, false).equals(List.of(0, 1, 2, 3)), "all");
        check(Select.pages("١-٣، ٥", 9, 0, false).equals(List.of(0, 1, 2, 4)), "arabic range");
        check(Select.pages("", 5, 2, true).equals(List.of(3, 1)), "even reversed");
        check(Select.pages("x", 5, 0, false).isEmpty(), "bad range");
        float[] a5 = Select.size("iso_a5_148x210mm"), letter = Select.size("na_letter_8.5x11in");
        check(a5[0] == 148 && Math.abs(letter[1] - 279.4f) < 0.01f && Select.size("auto") == null, "media");

        check(Plan.grid(6)[0] == 3 && Plan.grid(2)[2] == 1, "grid");
        List<int[]> book = Plan.booklet(5, false);
        check(book.size() == 4 && book.get(0)[0] == -1 && book.get(0)[1] == 0 && book.get(1)[0] == 1 && book.get(1)[1] == -1
                && book.get(3)[0] == 3 && book.get(3)[1] == 4, "booklet");
        check(Plan.booklet(4, true).get(0)[0] == 0 && Plan.booklet(4, true).get(0)[1] == 3, "arabic booklet");
        check(Plan.copies(List.of(0, 1), 2, true).equals(List.of(0, 1, 0, 1))
                && Plan.copies(List.of(0, 1), 2, false).equals(List.of(0, 0, 1, 1)), "copies");
        check(Plan.faces(List.of(5, 6, 7), 1).equals(List.of(5, 7)) && Plan.faces(List.of(5, 6, 7), 2).equals(List.of(6)), "faces");
        check(Plan.natural(List.of(0, 1), 2) && !Plan.natural(List.of(1, 0), 2), "natural");

        Ipp.Request col = new Ipp.Request(Ipp.PRINT_JOB, "ipp://x/ipp/print");
        col.group(2);
        col.mediaCol(21000, 29700, "photographic", null);
        col.string(0x44, "sides", "one-sided");
        Ipp.Response back = Ipp.parse(new ByteArrayInputStream(col.finish()));
        check(back.all("sides").equals(List.of("one-sided")) && back.all("media-col").contains("photographic")
                && back.all("media-col").contains("29700"), "media-col");

        File dir = java.nio.file.Files.createTempDirectory("journal").toFile();
        Journal.open(dir);
        Journal.done("one");
        Journal.failed("two", new IOException("why"));
        List<String> log = Journal.last(10);
        check(log.size() == 2 && log.get(0).contains("❌ two") && log.get(0).contains("why") && log.get(1).contains("✅ one"),
                "journal");
        Journal.clear();
        check(Journal.last(10).isEmpty(), "journal cleared");

        // A PowerPoint file with one slide, a line of text and a picture.
        ByteArrayOutputStream pptx = new ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(pptx)) {
            String[][] parts = {
                {"ppt/presentation.xml", "<p:presentation xmlns:p=\"p\" xmlns:r=\"r\"><p:sldIdLst><p:sldId r:id=\"rId2\"/></p:sldIdLst></p:presentation>"},
                {"ppt/_rels/presentation.xml.rels", "<Relationships><Relationship Id=\"rId2\" Target=\"slides/slide1.xml\"/></Relationships>"},
                {"ppt/slides/slide1.xml", "<p:sld xmlns:p=\"p\" xmlns:a=\"a\" xmlns:r=\"r\"><a:p><a:r><a:t>مرحبا </a:t></a:r><a:r><a:t>&lt;world&gt;</a:t></a:r></a:p><a:blip r:embed=\"rId5\"/></p:sld>"},
                {"ppt/slides/_rels/slide1.xml.rels", "<Relationships><Relationship Id=\"rId5\" Target=\"../media/image1.png\"/></Relationships>"},
                {"ppt/media/image1.png", "PNG"}};
            for (String[] part : parts) {
                z.putNextEntry(new java.util.zip.ZipEntry(part[0]));
                z.write(part[1].getBytes("UTF-8"));
            }
        }
        String slides = Office.pptx(new ByteArrayInputStream(pptx.toByteArray()));
        check(slides.contains("مرحبا &lt;world&gt;") && slides.contains("data:image/png;base64,UE5H"), "pptx");

        // LPD against a pretend print server that accepts everything.
        java.net.ServerSocket lpd = new java.net.ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"));
        ByteArrayOutputStream got = new ByteArrayOutputStream();
        Thread server = new Thread(() -> {
            try (java.net.Socket c = lpd.accept()) {
                InputStream in = c.getInputStream();
                OutputStream out = c.getOutputStream();
                // queue, control header, control, data header, data: five answers.
                byte[] buf = new byte[4096];
                int answers = 0;
                while (answers < 5) {
                    int n = in.read(buf);
                    if (n < 0) break;
                    got.write(buf, 0, n);
                    String all = got.toString("ISO-8859-1");
                    int want = all.contains("dfA") && all.endsWith("\u0000") && all.lastIndexOf("data!") > 0 ? 5
                            : all.contains("\u0003") ? 4 : all.contains("Pandroid") && all.endsWith("\u0000") ? 3
                            : all.contains("cfA") ? 2 : 1;
                    while (answers < want) {
                        out.write(0);
                        answers++;
                    }
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        server.start();
        Lpd.print("127.0.0.1", lpd.getLocalPort(), "PASSTHRU", "job", "data!".getBytes("US-ASCII"));
        server.join(5000);
        String lpdSent = got.toString("ISO-8859-1");
        check(lpdSent.startsWith("\u0002PASSTHRU\n") && lpdSent.contains("ldfA") && lpdSent.contains("data!"), "lpd");
        lpd.close();

        s.stop(0);
        System.out.println("wifi passed " + passed);
        System.exit(0);
    }
}
