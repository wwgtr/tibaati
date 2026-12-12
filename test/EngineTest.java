import com.saif.print.core.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;

public class EngineTest {
    static int passed;
    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        passed++;
    }

    public static void main(String[] args) throws Exception {
        Random random = new Random(7);
        int w = 301, h = 40;
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                px[y * w + x] = 0xFF000000 | (y < 10 ? 0xFFFFFF : y < 20 ? random.nextInt(0xFFFFFF) : (x / 7 % 2) * 0xFFFFFF);
        Raster r = new Raster(w, h, px);

        for (boolean urf : new boolean[] {false, true})
            for (boolean color : new boolean[] {false, true}) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                new DriverlessRaster(out, urf, color, false, 300, 1).page(r, "iso_a4_210x297mm");
                decode(out.toByteArray(), urf ? 12 + 32 : 4 + 1796, r, color);
            }

        byte[] esc = Encoders.escPos(r, false, true);
        check(esc[0] == 0x1B && esc[1] == '@' && esc[2] == 0x1D && esc[3] == 'v', "escpos header");
        check((esc[6] & 255) == 38 && (esc[8] & 255) == 40, "escpos size");
        check(Encoders.tspl(r, false, 40, 30, 2, 2).length > 38 * 40, "tspl");
        String zpl = new String(Encoders.zpl(r, false, 1), "US-ASCII");
        check(zpl.startsWith("^XA^PW301^LL40^FO0,0^GFA,1520,1520,38,") && zpl.endsWith("^XZ\n"), "zpl");
        check(Encoders.pcl(r, false, 300, 1, true).length > 38 * 40, "pcl");

        Ipp.Request q = new Ipp.Request(Ipp.GET_PRINTER_ATTRIBUTES, "ipp://x/ipp/print");
        byte[] b = q.finish();
        check(b[0] == 2 && b[3] == 0x0B && b[b.length - 1] == 3, "ipp request");
        ByteArrayOutputStream resp = new ByteArrayOutputStream();
        DataOutputStream d = new DataOutputStream(resp);
        d.writeShort(0x0200); d.writeShort(0); d.writeInt(1); d.writeByte(4);
        attr(d, 0x49, "document-format-supported", "image/urf".getBytes());
        attr(d, 0x49, "", "application/pdf".getBytes());
        attr(d, 0x33, "copies-supported", new byte[] {0, 0, 0, 1, 0, 0, 0, 99});
        d.writeByte(3);
        Ipp.Response p = Ipp.parse(new ByteArrayInputStream(resp.toByteArray()));
        check(p.ok() && p.supports("document-format-supported", "application/pdf"), "ipp formats");
        check(p.all("copies-supported").get(0).equals("1-99"), "ipp range");

        check(Code128.encode("A").length == 11 * 3 + 13, "code128 length");

        String doc = Office.docx(zip("word/document.xml", "<w:document xmlns:w=\"u\"><w:body><w:p><w:r><w:t>مرحبا &lt;x&gt;</w:t></w:r></w:p>"
                + "<w:tbl><w:tr><w:tc><w:p><w:r><w:t>cell</w:t></w:r></w:p></w:tc></w:tr></w:tbl></w:body></w:document>"));
        check(doc.contains("مرحبا &lt;x&gt;") && doc.contains("<td><p dir=\"auto\">cell"), "docx");
        String xls = Office.xlsx(zip("xl/worksheets/sheet1.xml",
                "<worksheet><sheetData><row><c r=\"B1\"><v>42</v></c></row></sheetData></worksheet>"));
        check(xls.contains("<td></td><td dir=\"auto\">42</td>"), "xlsx");

        // QR codes, written as pictures for test/qr.py to read back.
        File dir = new File(args[0]);
        int[] lengths = {5, 20, 35, 55, 80, 100, 120, 145, 175, 210};
        for (int n : lengths) {
            StringBuilder s = new StringBuilder();
            while (s.length() < n) s.append((char) ('a' + random.nextInt(26)));
            boolean[][] m = Qr.encode(s.toString());
            try (PrintStream o = new PrintStream(new File(dir, n + ".pbm"))) {
                int size = (m.length + 8) * 6;
                o.println("P1 " + size + " " + size);
                for (int y = 0; y < size; y++) {
                    for (int x = 0; x < size; x++) {
                        int cx = x / 6 - 4, cy = y / 6 - 4;
                        o.print(cx >= 0 && cy >= 0 && cx < m.length && cy < m.length && m[cy][cx] ? "1 " : "0 ");
                    }
                    o.println();
                }
            }
            try (PrintStream o = new PrintStream(new File(dir, n + ".txt"))) { o.print(s); }
        }
        System.out.println("passed " + passed);
    }

    static void attr(DataOutputStream d, int tag, String name, byte[] value) throws IOException {
        d.writeByte(tag); d.writeShort(name.length()); d.writeBytes(name); d.writeShort(value.length); d.write(value);
    }

    static InputStream zip(String name, String content) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(b)) {
            z.putNextEntry(new ZipEntry(name));
            z.write(content.getBytes("UTF-8"));
        }
        return new ByteArrayInputStream(b.toByteArray());
    }

    /** Reads a PWG or URF page back and compares it with what was encoded. */
    static void decode(byte[] data, int at, Raster r, boolean color) {
        int bpp = color ? 3 : 1, y = 0;
        while (y < r.height) {
            int repeat = (data[at++] & 255) + 1;
            byte[] line = new byte[r.width * bpp];
            for (int x = 0; x < line.length; ) {
                int c = data[at++] & 255;
                if (c < 128) {
                    for (int k = 0; k <= c; k++, x += bpp) System.arraycopy(data, at, line, x, bpp);
                    at += bpp;
                } else {
                    check(c != 128, "reserved code");
                    int n = (257 - c) * bpp;
                    System.arraycopy(data, at, line, x, n);
                    at += n;
                    x += n;
                }
            }
            for (int i = 0; i < repeat; i++, y++)
                for (int x = 0; x < r.width; x++) {
                    int got = line[x * bpp] & 255;
                    int want = color ? (r.argb[y * r.width + x] >> 16) & 255 : r.gray(x, y);
                    if (got != want) throw new AssertionError("pixel " + x + "," + y);
                }
        }
        check(at == data.length, "raster length");
    }
}
