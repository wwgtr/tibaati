package com.saif.print.core;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * DOCX and XLSX as simple HTML: text, headings, tables and cells. Pictures, fonts and page
 * layout are not kept; a file that needs them is printed as PDF.
 */
public final class Office {
    private static final int LIMIT = 30_000_000;

    private Office() { }

    public static String docx(InputStream in) throws IOException {
        Map<String, byte[]> files = unzip(in);
        Document d = xml(files.get("word/document.xml"));
        StringBuilder html = start();
        NodeList body = d.getElementsByTagName("w:body");
        if (body.getLength() > 0) blocks((Element) body.item(0), html);
        return html.append("</body></html>").toString();
    }

    private static void blocks(Element parent, StringBuilder html) {
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (!(n instanceof Element)) continue;
            Element e = (Element) n;
            switch (e.getTagName()) {
                case "w:p":
                    paragraph(e, html);
                    break;
                case "w:tbl":
                    html.append("<table>");
                    for (Element row : children(e, "w:tr")) {
                        html.append("<tr>");
                        for (Element cell : children(row, "w:tc")) {
                            html.append("<td>");
                            blocks(cell, html);
                            html.append("</td>");
                        }
                        html.append("</tr>");
                    }
                    html.append("</table>");
                    break;
                default:
                    blocks(e, html);
            }
        }
    }

    private static void paragraph(Element p, StringBuilder html) {
        NodeList style = p.getElementsByTagName("w:pStyle");
        String s = style.getLength() > 0 ? ((Element) style.item(0)).getAttribute("w:val") : "";
        String tag = s.startsWith("Heading") || s.equals("Title") ? "h2" : "p";
        html.append('<').append(tag).append(" dir=\"auto\">");
        NodeList runs = p.getElementsByTagName("w:r");
        for (int i = 0; i < runs.getLength(); i++) {
            Element r = (Element) runs.item(i);
            boolean bold = r.getElementsByTagName("w:b").getLength() > 0;
            if (bold) html.append("<b>");
            for (Node n = r.getFirstChild(); n != null; n = n.getNextSibling()) {
                String name = n.getNodeName();
                if (name.equals("w:t")) escape(n.getTextContent(), html);
                else if (name.equals("w:tab")) html.append("&emsp;");
                else if (name.equals("w:br")) html.append("<br>");
            }
            if (bold) html.append("</b>");
        }
        html.append("&nbsp;</").append(tag).append('>');
    }

    public static String xlsx(InputStream in) throws IOException {
        Map<String, byte[]> files = unzip(in);
        List<String> shared = new ArrayList<>();
        if (files.containsKey("xl/sharedStrings.xml")) {
            NodeList items = xml(files.get("xl/sharedStrings.xml")).getElementsByTagName("si");
            for (int i = 0; i < items.getLength(); i++) {
                NodeList t = ((Element) items.item(i)).getElementsByTagName("t");
                StringBuilder s = new StringBuilder();
                for (int k = 0; k < t.getLength(); k++) s.append(t.item(k).getTextContent());
                shared.add(s.toString());
            }
        }
        StringBuilder html = start();
        for (Map.Entry<String, byte[]> f : files.entrySet()) {
            if (!f.getKey().startsWith("xl/worksheets/sheet")) continue;
            html.append("<table>");
            NodeList rows = xml(f.getValue()).getElementsByTagName("row");
            for (int i = 0; i < rows.getLength(); i++) {
                html.append("<tr>");
                int column = 0;
                for (Element c : children((Element) rows.item(i), "c")) {
                    int at = column(c.getAttribute("r"), column);
                    for (; column < at; column++) html.append("<td></td>");
                    String type = c.getAttribute("t");
                    NodeList v = c.getElementsByTagName(type.equals("inlineStr") ? "t" : "v");
                    String value = v.getLength() > 0 ? v.item(0).getTextContent() : "";
                    if (type.equals("s") && !value.isEmpty()) {
                        int index = Integer.parseInt(value.trim());
                        value = index >= 0 && index < shared.size() ? shared.get(index) : "";
                    }
                    html.append("<td dir=\"auto\">");
                    escape(value, html);
                    html.append("</td>");
                    column++;
                }
                html.append("</tr>");
            }
            html.append("</table><br>");
        }
        return html.append("</body></html>").toString();
    }

    /** "C7" is column 2; where there is no reference, the next one. */
    static int column(String ref, int fallback) {
        int n = 0;
        for (int i = 0; i < ref.length() && ref.charAt(i) >= 'A' && ref.charAt(i) <= 'Z' && n < 1000; i++)
            n = n * 26 + ref.charAt(i) - 'A' + 1;
        return n == 0 ? fallback : Math.min(n - 1, 255);
    }

    private static StringBuilder start() {
        return new StringBuilder("<!DOCTYPE html><html dir=\"auto\"><head><meta charset=\"utf-8\">"
                + "<style>body{font-family:sans-serif;font-size:14px;margin:16px;background:#fff;color:#000}"
                + "table{border-collapse:collapse;width:100%}td{border:1px solid #000;padding:3px}p{margin:4px 0}"
                + "</style></head><body>");
    }

    public static void escape(String s, StringBuilder out) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '<') out.append("&lt;");
            else if (c == '>') out.append("&gt;");
            else if (c == '&') out.append("&amp;");
            else if (c == '"') out.append("&quot;");
            else out.append(c);
        }
    }

    private static List<Element> children(Element parent, String tag) {
        List<Element> out = new ArrayList<>();
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling())
            if (n instanceof Element && ((Element) n).getTagName().equals(tag)) out.add((Element) n);
        return out;
    }

    private static Map<String, byte[]> unzip(InputStream in) throws IOException {
        Map<String, byte[]> out = new TreeMap<>();
        int total = 0;
        try (ZipInputStream zip = new ZipInputStream(in)) {
            byte[] buf = new byte[8192];
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                if (!e.getName().endsWith(".xml")) continue;
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                for (int n; (n = zip.read(buf)) > 0; ) {
                    if ((total += n) > LIMIT) throw new IOException("file too large");
                    b.write(buf, 0, n);
                }
                out.put(e.getName(), b.toByteArray());
            }
        }
        return out;
    }

    private static Document xml(byte[] bytes) throws IOException {
        if (bytes == null) throw new IOException("not an Office file");
        try {
            // A DTD has no place in these files; refusing it also refuses entity expansion.
            String head = new String(bytes, 0, Math.min(bytes.length, 4096), "UTF-8");
            if (head.contains("<!DOCTYPE")) throw new IOException("unexpected DOCTYPE");
            return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new ByteArrayInputStream(bytes));
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("cannot read the file", e);
        }
    }
}
