package kr.cheheom.calendar;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.util.List;
import java.util.zip.*;

final class CompletionWorkbook {
    static final String[] HEADINGS = {"순번", "제공방식", "캠페인 플랫폼", "업체명", "마감일", "완료일"};
    static final int HEADER_COLOR = 0xff4f6655;
    static final int ROW_COLOR = 0xfffffbf3;
    private static final String NS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";

    static void write(OutputStream output, YearMonth period, boolean annual, List<Completion> rows) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            entry(zip, "[Content_Types].xml",
                "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
                + "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
                + "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>"
                + "</Types>");
            entry(zip, "_rels/.rels",
                "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>"
                + "</Relationships>");
            entry(zip, "xl/_rels/workbook.xml.rels",
                "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>"
                + "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>"
                + "</Relationships>");
            entry(zip, "xl/workbook.xml",
                "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" "
                + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
                + "<sheets><sheet name=\"완료목록\" sheetId=\"1\" r:id=\"rId1\"/></sheets>"
                + "<definedNames><definedName name=\"_xlnm.Print_Titles\" localSheetId=\"0\">'완료목록'!$6:$6</definedName></definedNames></workbook>");
            entry(zip, "xl/styles.xml", styles());
            zip.putNextEntry(new ZipEntry("xl/worksheets/sheet1.xml"));
            Writer sheet = new OutputStreamWriter(zip, StandardCharsets.UTF_8);
            sheet.write("<worksheet xmlns=\"" + NS + "\">"
                + "<sheetPr><pageSetUpPr fitToPage=\"1\"/></sheetPr>"
                + "<sheetViews><sheetView workbookViewId=\"0\" showGridLines=\"0\">"
                + "<pane ySplit=\"6\" topLeftCell=\"A7\" activePane=\"bottomLeft\" state=\"frozen\"/>"
                + "</sheetView></sheetViews><cols>"
                + column(1, 1, 9) + column(2, 2, 17) + column(3, 3, 23) + column(4, 4, 38) + column(5, 6, 15)
                + "</cols><sheetData>");
            writeRow(sheet, 1, new String[]{Completion.periodLabel(period, annual) + " 체험단 완료 내역"}, 1, 34, 0);
            writeRow(sheet, 2, new String[]{"제공방식별 집계  ·  완료일 기준 총 " + rows.size() + "건"}, 3, 24, 0);
            writeRow(sheet, 3, Completion.METHODS, 2, 24, 0);
            writeRow(sheet, 4, Completion.countByMethod(rows), 3, 22, Completion.METHODS.length);
            writeRow(sheet, 6, HEADINGS, 2, 26, 0);
            int number = 1;
            for (Completion row : rows) {
                writeRow(sheet, number + 6, row.columns(number), 3, 0, 1);
                number++;
            }
            sheet.write("</sheetData><autoFilter ref=\"A6:F" + (number + 5) + "\"/>"
                + "<mergeCells count=\"2\"><mergeCell ref=\"A1:F1\"/><mergeCell ref=\"A2:F2\"/></mergeCells>"
                + "<pageMargins left=\"0.3\" right=\"0.3\" top=\"0.5\" bottom=\"0.5\" header=\"0.2\" footer=\"0.2\"/>"
                + "<pageSetup paperSize=\"9\" orientation=\"landscape\" fitToWidth=\"1\" fitToHeight=\"0\"/></worksheet>");
            sheet.flush();
            zip.closeEntry();
        }
    }

    private static String column(int first, int last, int width) {
        return "<col min=\"" + first + "\" max=\"" + last + "\" width=\"" + width + "\" customWidth=\"1\"/>";
    }

    private static String styles() {
        return "<styleSheet xmlns=\"" + NS + "\"><fonts count=\"3\">"
            + "<font><sz val=\"11\"/><color rgb=\"FF27332C\"/><name val=\"Arial\"/></font>"
            + "<font><b/><sz val=\"18\"/><color rgb=\"FF27332C\"/><name val=\"Arial\"/></font>"
            + "<font><b/><sz val=\"11\"/><color rgb=\"FFFFFFFF\"/><name val=\"Arial\"/></font></fonts>"
            + "<fills count=\"4\"><fill><patternFill patternType=\"none\"/></fill>"
            + "<fill><patternFill patternType=\"gray125\"/></fill>"
            + fill(HEADER_COLOR) + fill(ROW_COLOR) + "</fills>"
            + "<borders count=\"2\"><border><left/><right/><top/><bottom/><diagonal/></border><border>"
            + border("left") + border("right") + border("top") + border("bottom") + "<diagonal/></border></borders>"
            + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>"
            + "<cellXfs count=\"4\">" + xf(0, 0, 0) + xf(1, 0, 0) + xf(2, 2, 1) + xf(0, 3, 1) + "</cellXfs>"
            + "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles></styleSheet>";
    }

    private static String fill(int color) {
        return "<fill><patternFill patternType=\"solid\"><fgColor rgb=\""
            + Integer.toHexString(color).toUpperCase(java.util.Locale.ROOT) + "\"/><bgColor indexed=\"64\"/></patternFill></fill>";
    }

    private static String border(String side) {
        return "<" + side + " style=\"thin\"><color rgb=\"FFD4D7D1\"/></" + side + ">";
    }

    private static String xf(int font, int fill, int border) {
        return "<xf numFmtId=\"0\" fontId=\"" + font + "\" fillId=\"" + fill + "\" borderId=\"" + border
            + "\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\">"
            + "<alignment vertical=\"center\" wrapText=\"1\"/></xf>";
    }

    private static void writeRow(Writer sheet, int row, String[] cells, int style, int height,
                                 int numericColumns) throws IOException {
        sheet.write("<row r=\"" + row + "\"" + (height > 0 ? " ht=\"" + height + "\" customHeight=\"1\"" : "") + ">");
        for (int i = 0; i < cells.length; i++) {
            sheet.write("<c r=\"" + (char) ('A' + i) + row + "\" s=\"" + style + "\"");
            if (i < numericColumns) {
                sheet.write("><v>" + cells[i] + "</v></c>");
            } else {
                sheet.write(" t=\"inlineStr\"><is><t xml:space=\"preserve\">");
                sheet.write(xml(cells[i]));
                sheet.write("</t></is></c>");
            }
        }
        sheet.write("</row>");
    }

    private static String xml(String text) {
        return text.replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\uFFFE\\uFFFF]", "")
            .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static void entry(ZipOutputStream zip, String path, String xml) throws IOException {
        zip.putNextEntry(new ZipEntry(path));
        zip.write(xml.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
