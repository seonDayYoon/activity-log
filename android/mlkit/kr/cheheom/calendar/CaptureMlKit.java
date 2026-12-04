package kr.cheheom.calendar;

import android.graphics.Bitmap;
import android.graphics.Rect;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

final class CaptureMlKit {
    static CaptureOcr.Result read(Bitmap bitmap) throws IOException {
        TextRecognizer recognizer = TextRecognition.getClient(new KoreanTextRecognizerOptions.Builder().build());
        try {
            Text result = Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, 0)), 15, TimeUnit.SECONDS);
            List<Text.Line> positioned = new ArrayList<>();
            for (Text.TextBlock block : result.getTextBlocks()) {
                for (Text.Line line : block.getLines()) {
                    if (line.getBoundingBox() != null) positioned.add(line);
                }
            }
            positioned.sort(Comparator.comparingInt(line -> line.getBoundingBox().centerY()));
            // ML Kit may split the label and its value into two blocks in a two-column schedule.
            List<Text.Line> row = new ArrayList<>();
            List<CaptureText.Line> positions = new ArrayList<>();
            StringBuilder text = new StringBuilder();
            for (Text.Line line : positioned) {
                if (!row.isEmpty() && !sameRow(row.get(0).getBoundingBox(), line.getBoundingBox())) {
                    appendRow(row, positions, text, bitmap.getHeight());
                    row.clear();
                }
                row.add(line);
            }
            if (!row.isEmpty()) appendRow(row, positions, text, bitmap.getHeight());
            String organized = text.length() == 0 ? result.getText() : text.toString();
            String title = MembershipCapture.read(organized).business;
            String refined = retryTitle(recognizer, bitmap, positioned, title);
            if (!refined.isEmpty() && !refined.equals(title)) {
                organized = organized.replace(title, refined);
            }
            return new CaptureOcr.Result(result.getText(), organized, positions, !refined.isEmpty());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("ML Kit interrupted", interrupted);
        } catch (ExecutionException | TimeoutException unavailable) {
            throw new IOException("ML Kit recognition failed", unavailable);
        } finally {
            recognizer.close();
        }
    }

    private static String retryTitle(TextRecognizer recognizer, Bitmap bitmap, List<Text.Line> lines, String title)
        throws InterruptedException {
        if (title.isEmpty()) return "";
        for (Text.Line line : lines) {
            if (!title.equals(line.getText().trim())) continue;
            Rect rect = new Rect(line.getBoundingBox());
            int padding = Math.max(6, rect.height() / 3);
            rect.inset(-padding, -padding);
            if (!rect.intersect(0, 0, bitmap.getWidth(), bitmap.getHeight()) || rect.isEmpty()) return "";
            Bitmap crop = Bitmap.createBitmap(bitmap, rect.left, rect.top, rect.width(), rect.height());
            Bitmap larger = Bitmap.createScaledBitmap(crop, crop.getWidth() * 2, crop.getHeight() * 2, true);
            try {
                String first = Tasks.await(recognizer.process(InputImage.fromBitmap(crop, 0)), 5, TimeUnit.SECONDS)
                    .getText().trim();
                String second = Tasks.await(recognizer.process(InputImage.fromBitmap(larger, 0)), 5, TimeUnit.SECONDS)
                    .getText().trim();
                return first.equals(second) && first.matches("[가-힣A-Za-z0-9][가-힣A-Za-z0-9 \\h&'·-]{1,49}")
                    ? first : "";
            } catch (ExecutionException | TimeoutException unavailable) {
                return "";
            } finally {
                larger.recycle();
                if (crop != bitmap) crop.recycle();
            }
        }
        return "";
    }

    private static boolean sameRow(Rect first, Rect next) {
        int tolerance = Math.max(2, Math.min(first.height(), next.height()) / 2);
        return Math.abs(first.centerY() - next.centerY()) <= tolerance;
    }

    private static void appendRow(List<Text.Line> row, List<CaptureText.Line> positions,
                                  StringBuilder text, int height) {
        row.sort(Comparator.comparingInt(line -> line.getBoundingBox().left));
        List<String> segments = new ArrayList<>();
        int top = height;
        int bottom = 0;
        for (Text.Line line : row) {
            segments.add(line.getText());
            top = Math.min(top, line.getBoundingBox().top);
            bottom = Math.max(bottom, line.getBoundingBox().bottom);
        }
        String combined = String.join("  ", segments);
        if (text.length() > 0) text.append('\n');
        text.append(combined);
        positions.add(new CaptureText.Line(combined, top / (float) height, bottom / (float) height));
    }
}
