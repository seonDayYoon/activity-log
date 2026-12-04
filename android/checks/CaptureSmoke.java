package kr.cheheom.calendar;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.graphics.*;
import android.net.Uri;
import android.os.Bundle;
import java.io.*;
import java.time.LocalDate;

public final class CaptureSmoke extends Instrumentation {
    private boolean attachedCapture;
    private boolean newCaptures;
    private boolean membershipCapture;
    private boolean compareEngines;
    private boolean stationCapture;

    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        attachedCapture = "true".equals(arguments.getString("attachedCapture"));
        newCaptures = "true".equals(arguments.getString("newCaptures"));
        membershipCapture = "true".equals(arguments.getString("membershipCapture"));
        compareEngines = "true".equals(arguments.getString("compareEngines"));
        stationCapture = "true".equals(arguments.getString("stationCapture"));
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            if (compareEngines) {
                result.putString("stream", "\n" + compareEngines(getTargetContext()) + "\n");
                finish(Activity.RESULT_OK, result);
                return;
            } else if (stationCapture) {
                String text = readAsset(getTargetContext(), "membership-station.jpg");
                Store.Item item = Store.previewCapture(text, LocalDate.of(2026, 12, 2), true, CampaignPlatform.NONE);
                if (item == null || !"여울 혼술바".equals(item.title) || !"신논현역".equals(item.region)
                    || item.reservation != MembershipCapture.Reservation.NOT_REQUIRED
                    || !CampaignPlatform.SUPERMEMBERS.name().equals(item.platform)
                    || !item.note.contains("50,000원") || !item.note.contains("대기")) {
                    throw new IOException("Station capture fields: " + (item == null ? "missing"
                        : item.title + " / " + item.region + " / " + item.reservation + " / " + item.note));
                }
            } else if (membershipCapture) {
                String text = readAsset(getTargetContext(), "membership.jpg");
                MembershipCapture parsed = MembershipCapture.read(text);
                if (!"오얏리라멘".equals(parsed.business) || !"충남 홍성군".equals(parsed.region)
                    || !parsed.note.contains("20,000") || !parsed.note.contains("대기")) {
                    throw new IOException("Membership extraction failed: " + text);
                }
            } else if (newCaptures) verifyNewCaptures(getTargetContext());
            else if (attachedCapture) verifyAttachedCapture(getTargetContext());
            else verifyImage(getTargetContext());
            result.putString("stream", "\nKorean screenshot OCR and deadline extraction passed\n");
            finish(Activity.RESULT_OK, result);
        } catch (Exception | LinkageError failure) {
            result.putString("stream", "\nOCR smoke test failed: " + failure + "\n");
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private String compareEngines(Context context) throws Exception {
        StringBuilder report = new StringBuilder();
        for (String name : new String[]{"capture.jpg", "reviewnote.jpg", "membership.jpg"}) {
            android.graphics.Bitmap bitmap;
            try (InputStream image = getContext().getAssets().open(name)) {
                bitmap = android.graphics.BitmapFactory.decodeStream(image);
            }
            if (bitmap == null) throw new IOException("Could not decode fixture " + name);
            try {
                CaptureOcr.Result baseline = CaptureOcr.readTesseract(context, bitmap);
                CaptureOcr.Result mlKit = CaptureMlKit.read(bitmap);
                LocalDate reference = LocalDate.of(2026, 11, 26);
                report.append(name).append(" Tesseract ").append(matchFields(name, baseline.focused, reference));
                if (mlKit == null) throw new IOException("ML Kit is not included in this APK");
                report.append(" / ML Kit ").append(matchFields(name, mlKit.focused, reference));
                if ("membership.jpg".equals(name)) {
                    for (String line : mlKit.focused.split("\\R")) {
                        if (line.matches("^[가-힣]{2,16}라멘$")) report.append(" / OCR 제목 줄=").append(line);
                    }
                }
                CaptureOcr.Result chosen = CaptureOcr.compare(baseline, mlKit, reference);
                report.append(" / review ").append(matchFields(name, chosen.focused, reference)).append('\n');
            } finally {
                bitmap.recycle();
            }
        }
        return report.toString();
    }

    private String matchFields(String fixture, String text, LocalDate reference) {
        Store.Item parsed = Store.previewCapture(text, reference, false, CampaignPlatform.NONE);
        if (parsed == null) return "no text";
        if ("membership.jpg".equals(fixture)) {
            return "업체명=" + "오얏리라멘".equals(parsed.title) + " [" + parsed.title + "]"
                + ", 지역=" + "충남 홍성군".equals(parsed.region)
                + ", 할인=" + parsed.note.contains("20,000") + ", 예약=" + parsed.note.contains("대기");
        }
        boolean dinner = "capture.jpg".equals(fixture);
        return "업체명=" + (dinner ? "우이락 신림점" : "아이디헤어 수지성복점").equals(parsed.title)
            + ", 마감일=" + (dinner ? "2026-12-17" : "2026-12-25").equals(parsed.date)
            + ", 블로그=" + CaptureMetadata.Channel.BLOG.name().equals(parsed.channel);
    }

    private void verifyNewCaptures(Context context) throws Exception {
        String first = readAsset(context, "reviewnote.jpg");
        String second = readAsset(context, "dear-melo.jpg");
        LocalDate reference = LocalDate.of(2026, 11, 26);
        String firstTitle = CaptureMetadata.business(first, "");
        String secondTitle = CaptureMetadata.business(second, VisitParser.parse(second, reference, true).title);
        if (!"아이디헤어 수지성복점".equals(firstTitle)
            || CaptureMetadata.channel(first) != CaptureMetadata.Channel.BLOG
            || !LocalDate.of(2026, 12, 25).equals(VisitParser.captureDeadline(first, reference))
            || !"DEAR MELO".equals(secondTitle)
            || CaptureMetadata.channel(second) != CaptureMetadata.Channel.NONE
            || !LocalDate.of(2027, 1, 2).equals(VisitParser.captureDeadline(second, reference))) {
            throw new IOException("First: " + firstTitle + "/" + CaptureMetadata.channel(first) + "/"
                + VisitParser.captureDeadline(first, reference) + "\n" + first + "\nSecond: " + secondTitle + "/"
                + CaptureMetadata.channel(second) + "/" + VisitParser.captureDeadline(second, reference) + "\n" + second);
        }
    }

    private String readAsset(Context context, String name) throws Exception {
        File sample = File.createTempFile("ocr-capture-", ".jpg", context.getCacheDir());
        try {
            try (InputStream image = getContext().getAssets().open(name)) {
                java.nio.file.Files.copy(image, sample.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            return CaptureOcr.read(context, Uri.fromFile(sample));
        } finally {
            sample.delete();
        }
    }

    private void verifyAttachedCapture(Context context) throws Exception {
        File sample = File.createTempFile("ocr-capture-", ".jpg", context.getCacheDir());
        try {
            try (InputStream image = getContext().getAssets().open("capture.jpg")) {
                java.nio.file.Files.copy(image, sample.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            String text = CaptureOcr.read(context, Uri.fromFile(sample));
            LocalDate actual = VisitParser.captureDeadline(text, LocalDate.of(2026, 11, 26));
            String title = CaptureMetadata.business(text, "");
            CampaignPlatform platform = CaptureMetadata.platform(text, CampaignPlatform.NONE);
            CaptureMetadata.Channel channel = CaptureMetadata.channel(text);
            if (!LocalDate.of(2026, 12, 17).equals(actual) || !"우이락 신림점".equals(title)
                || platform != CampaignPlatform.DINNER || channel != CaptureMetadata.Channel.BLOG) {
                throw new IOException("Capture fields: " + actual + " / " + title + " / " + platform + " / " + channel + ". OCR: " + text);
            }
        } finally {
            sample.delete();
        }
    }

    private void verifyImage(Context context) throws Exception {
        File sample = File.createTempFile("ocr-smoke-", ".png", context.getCacheDir());
        try {
            Bitmap bitmap = Bitmap.createBitmap(1040, 480, Bitmap.Config.ARGB_8888);
            try (OutputStream file = new FileOutputStream(sample)) {
                Canvas canvas = new Canvas(bitmap);
                canvas.drawColor(Color.WHITE);
                Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
                ink.setColor(Color.BLACK);
                ink.setTextSize(55);
                canvas.drawText("[서울 관악] 떴다 해물찜", 45, 125, ink);
                canvas.drawText("신청 마감: 2026-11-27", 45, 245, ink);
                canvas.drawText("리뷰 마감: 2026-12-04", 45, 365, ink);
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, file)) throw new IOException("PNG");
            } finally {
                bitmap.recycle();
            }
            String text = CaptureOcr.read(context, Uri.fromFile(sample));
            LocalDate actual = VisitParser.captureDeadline(text, LocalDate.of(2026, 11, 26));
            if (!LocalDate.of(2026, 12, 4).equals(actual)) {
                throw new IOException("Expected review deadline 2026-12-04, OCR read: " + text);
            }
            if (!"떴다 해물찜".equals(CaptureMetadata.business(text, ""))) {
                throw new IOException("Expected Korean business name, OCR read: " + text);
            }
        } finally {
            sample.delete();
        }
    }
}
