package kr.cheheom.calendar;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import java.io.*;
import java.time.YearMonth;
import java.util.List;

final class CompletionPdf {
    private static final int PAGE_WIDTH = 595;
    private static final int PAGE_HEIGHT = 842;
    private static final int LEFT = 34;
    private static final int[] WIDTHS = {36, 73, 103, 161, 77, 77};
    private static final int PADDING = 8;
    private static final int LINE = 0xffd4d7d1;

    static void write(OutputStream destination, YearMonth period, boolean annual, List<Completion> rows) throws IOException {
        TextPaint body = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        body.setColor(0xff27332c);
        body.setTextSize(11);
        TextPaint bold = new TextPaint(body);
        bold.setTypeface(Typeface.DEFAULT_BOLD);
        TextPaint header = new TextPaint(bold);
        header.setColor(0xffffffff);
        StaticLayout[] headings = layout(CompletionWorkbook.HEADINGS, header);
        String title = Completion.periodLabel(period, annual) + " 체험단 완료 내역";
        String summary = "제공방식별 집계  ·  " + Completion.summary(rows);
        Paint boxes = new Paint();
        PdfDocument pdf = new PdfDocument();
        try {
            int pageNumber = 1;
            PdfDocument.Page page = startPage(pdf, pageNumber, title, summary, rows.size(), body, bold);
            int y = drawRow(page.getCanvas(), 106, headings, boxes, true);
            int number = 1;
            for (Completion row : rows) {
                StaticLayout[] cells = layout(row.columns(number++), body);
                if (y + height(cells) > PAGE_HEIGHT - 42) {
                    pdf.finishPage(page);
                    page = startPage(pdf, ++pageNumber, title, summary, rows.size(), body, bold);
                    y = drawRow(page.getCanvas(), 106, headings, boxes, true);
                }
                y = drawRow(page.getCanvas(), y, cells, boxes, false);
            }
            pdf.finishPage(page);
            pdf.writeTo(destination);
        } finally {
            pdf.close();
        }
    }

    private static PdfDocument.Page startPage(PdfDocument pdf, int number, String titleText, String summary, int count,
                                                TextPaint body, TextPaint bold) {
        PdfDocument.Page page = pdf.startPage(new PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, number).create());
        Canvas canvas = page.getCanvas();
        TextPaint title = new TextPaint(bold);
        title.setTextSize(21);
        canvas.drawText(titleText, LEFT, 48, title);
        canvas.drawText("완료일 기준 총 " + count + "건", LEFT, 68, body);
        canvas.drawText(summary, LEFT, 88, body);
        canvas.drawText(Integer.toString(number), PAGE_WIDTH - LEFT - 20, PAGE_HEIGHT - 24, body);
        return page;
    }

    private static StaticLayout[] layout(String[] fields, TextPaint paint) {
        StaticLayout[] layouts = new StaticLayout[fields.length];
        for (int i = 0; i < fields.length; i++) {
            String text = fields[i];
            layouts[i] = StaticLayout.Builder.obtain(text, 0, text.length(), paint, WIDTHS[i] - PADDING * 2)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).build();
        }
        return layouts;
    }

    private static int height(StaticLayout[] cells) {
        int height = 30;
        for (StaticLayout cell : cells) height = Math.max(height, cell.getHeight() + PADDING * 2);
        return height;
    }

    private static int drawRow(Canvas canvas, int top, StaticLayout[] cells, Paint boxes, boolean header) {
        int height = height(cells);
        int x = LEFT;
        for (int i = 0; i < cells.length; i++) {
            boxes.setColor(header ? CompletionWorkbook.HEADER_COLOR : CompletionWorkbook.ROW_COLOR);
            boxes.setStyle(Paint.Style.FILL);
            canvas.drawRect(x, top, x + WIDTHS[i], top + height, boxes);
            boxes.setColor(LINE);
            boxes.setStyle(Paint.Style.STROKE);
            canvas.drawRect(x, top, x + WIDTHS[i], top + height, boxes);
            canvas.save();
            canvas.translate(x + PADDING, top + (height - cells[i].getHeight()) / 2f);
            cells[i].draw(canvas);
            canvas.restore();
            x += WIDTHS[i];
        }
        return top + height;
    }
}
