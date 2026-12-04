package kr.cheheom.calendar;

import android.app.Activity;
import android.app.Instrumentation;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import com.googlecode.tesseract.android.TessBaseAPI;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;

public final class OcrModelComparison extends Instrumentation {
    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        StringBuilder report = new StringBuilder();
        try {
            measure("fast", report);
            measure("best", report);
            result.putString("stream", "\n" + report + "Model comparison completed\n");
            finish(Activity.RESULT_OK, result);
        } catch (Exception | LinkageError failure) {
            result.putString("stream", "\n" + report + failure + "\n");
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private void measure(String model, StringBuilder report) throws IOException {
        File directory = Files.createTempDirectory(getTargetContext().getCacheDir().toPath(), "ocr-model-").toFile();
        File tessdata = new File(directory, "tessdata");
        File data = new File(tessdata, "kor.traineddata");
        if (!tessdata.mkdir()) throw new IOException("Model directory");
        TessBaseAPI engine = new TessBaseAPI();
        try {
            try (InputStream source = getContext().getAssets().open(model + ".traineddata")) {
                Files.copy(source, data.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            if (!engine.init(directory.getAbsolutePath(), "kor")) throw new IOException("Cannot initialize " + model);
            engine.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK);
            String[][] cases = {
                {"capture.jpg", "우이락 신림점", "리뷰기간", "26.12.17"},
                {"reviewnote.jpg", "아이디헤어 수지성복점", "콘텐츠 등록 기간", "12.25"},
                {"dear-melo.jpg", "체험단 신청기간", "리뷰 마감", "실시간 지원 현황"}
            };
            int total = 0;
            long start = android.os.SystemClock.elapsedRealtime();
            for (String[] sample : cases) {
                Bitmap bitmap;
                try (InputStream input = getContext().getAssets().open(sample[0])) {
                    bitmap = BitmapFactory.decodeStream(input);
                }
                if (bitmap == null) throw new IOException(sample[0]);
                float scale = Math.min(1400f / bitmap.getWidth(), 2800f / Math.max(bitmap.getWidth(), bitmap.getHeight()));
                Bitmap input = Bitmap.createScaledBitmap(bitmap, Math.round(bitmap.getWidth() * scale),
                    Math.round(bitmap.getHeight() * scale), true);
                String text;
                try {
                    engine.setImage(input);
                    text = compact(engine.getUTF8Text());
                } finally {
                    if (input != bitmap) input.recycle();
                    bitmap.recycle();
                }
                int found = 0;
                List<String> missing = new ArrayList<>();
                for (int i = 1; i < sample.length; i++) {
                    if (text.contains(compact(sample[i]))) found++;
                    else missing.add(sample[i]);
                }
                total += found;
                report.append(model).append(' ').append(sample[0]).append(": ").append(found)
                    .append("/3; missing=").append(missing).append('\n');
            }
            report.append(model).append(" total ").append(total).append("/9; ")
                .append(android.os.SystemClock.elapsedRealtime() - start).append(" ms\n");
        } finally {
            engine.recycle();
            data.delete();
            tessdata.delete();
            directory.delete();
        }
    }

    private String compact(String value) {
        return java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFKC).replaceAll("\\s+", "");
    }
}
