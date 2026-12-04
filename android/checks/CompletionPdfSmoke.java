package kr.cheheom.calendar;

import android.app.Activity;
import android.app.Instrumentation;
import android.graphics.pdf.PdfRenderer;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import java.io.*;
import java.time.*;
import java.util.*;

public final class CompletionPdfSmoke extends Instrumentation {
    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override public void onStart() {
        Bundle results = new Bundle();
        try {
            verifyPdf();
            results.putString("stream", "\nCompletion PDF multi-page export passed\n");
            finish(Activity.RESULT_OK, results);
        } catch (IOException | RuntimeException failure) {
            results.putString("stream", "\nCompletion PDF failed: " + failure + "\n");
            finish(Activity.RESULT_CANCELED, results);
        }
    }

    private void verifyPdf() throws IOException {
        File file = File.createTempFile("completion-smoke-", ".pdf", getTargetContext().getCacheDir());
        try {
            List<Completion> rows = new ArrayList<>();
            for (int i = 1; i <= 45; i++) {
                rows.add(new Completion("디너의여왕", "한국어 업체명 " + i, LocalDate.of(2026, 11, 20),
                    LocalDate.of(2026, 11, 26)));
            }
            try (OutputStream out = new FileOutputStream(file)) {
                CompletionPdf.write(out, YearMonth.of(2026, 11), false, rows);
            }
            ParcelFileDescriptor pdf = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
            try (PdfRenderer rendered = new PdfRenderer(pdf)) {
                if (rendered.getPageCount() < 2) throw new IOException("PDF should paginate");
                try (PdfRenderer.Page page = rendered.openPage(0)) {
                    if (page.getWidth() != 595 || page.getHeight() != 842) throw new IOException("Unexpected page size");
                }
            }
        } finally {
            file.delete();
        }
    }
}
