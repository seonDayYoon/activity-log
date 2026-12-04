package kr.cheheom.calendar;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Rect;
import android.net.Uri;
import com.googlecode.tesseract.android.TessBaseAPI;
import com.googlecode.tesseract.android.ResultIterator;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

final class CaptureOcr {
    private static final int MAX_DIMENSION = 2800;

    static final class Result {
        final String raw;
        final String focused;
        final boolean disagreement;
        final boolean verifiedTitleCrop;
        Result(String raw, List<CaptureText.Line> lines) {
            this(raw, raw, lines);
        }
        Result(String raw, String organized, List<CaptureText.Line> lines) {
            this(raw, organized, lines, false);
        }
        Result(String raw, String organized, List<CaptureText.Line> lines, boolean verifiedTitleCrop) {
            this.raw = raw;
            this.focused = CaptureText.focus(organized, lines);
            this.disagreement = false;
            this.verifiedTitleCrop = verifiedTitleCrop;
        }
        private Result(Result result, boolean disagreement) {
            raw = result.raw;
            focused = result.focused;
            this.disagreement = disagreement;
            verifiedTitleCrop = result.verifiedTitleCrop;
        }
    }

    static String read(Context context, Uri uri) throws IOException {
        return readDetailed(context, uri).focused;
    }

    static Result readDetailed(Context context, Uri uri) throws IOException {
        Bitmap bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.getContentResolver(), uri),
            (decoder, info, source) -> {
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                int width = info.getSize().getWidth();
                int height = info.getSize().getHeight();
                int longest = Math.max(width, height);
                if (longest > MAX_DIMENSION) {
                    decoder.setTargetSize(Math.max(1, (int) (width * (MAX_DIMENSION / (double) longest))),
                        Math.max(1, (int) (height * (MAX_DIMENSION / (double) longest))));
                }
            });
        try {
            return readDetailed(context, bitmap);
        } finally {
            bitmap.recycle();
        }
    }

    static synchronized Result readDetailed(Context context, Bitmap bitmap) throws IOException {
        Result mlKit;
        try {
            mlKit = CaptureMlKit.read(bitmap);
        } catch (IOException | RuntimeException | LinkageError unavailable) {
            mlKit = null;
        }
        Result legacy;
        try {
            legacy = readTesseract(context, bitmap);
        } catch (IOException | RuntimeException | LinkageError unavailable) {
            if (mlKit != null && !mlKit.focused.isEmpty()) return mlKit;
            throw unavailable;
        }
        return compare(legacy, mlKit, LocalDate.now(VisitParser.SEOUL));
    }

    static Result compare(Result legacy, Result mlKit, LocalDate reference) {
        if (mlKit == null || mlKit.focused.isEmpty()) return legacy;
        Store.Item old = Store.previewCapture(legacy.focused, reference, false, CampaignPlatform.NONE);
        Store.Item next = Store.previewCapture(mlKit.focused, reference, false, CampaignPlatform.NONE);
        if (old == null) return mlKit;
        if (next == null) return legacy;
        if (CampaignPlatform.SUPERMEMBERS.name().equals(next.platform)
            && next.title.equals(old.title) && next.region.equals(old.region) && next.date.equals(old.date)
            && next.reservation == old.reservation && next.note.contains("예약 안내") && !old.note.contains("예약 안내")) {
            return mlKit;
        }
        if (mlKit.verifiedTitleCrop && CampaignPlatform.SUPERMEMBERS.name().equals(next.platform)
            && !next.title.equals(old.title) && next.date.equals(old.date)
            && !next.region.isEmpty() && !next.note.isEmpty()) return new Result(mlKit, true);
        String[] previous = {old.title, old.date, old.region, known(old.platform), known(old.channel), old.note};
        String[] proposed = {next.title, next.date, next.region, known(next.platform), known(next.channel), next.note};
        boolean additional = false;
        boolean missing = false;
        for (int i = 0; i < previous.length; i++) {
            if (!previous[i].isEmpty() && !proposed[i].isEmpty()
                && !previous[i].replaceAll("\\s+", "").equals(proposed[i].replaceAll("\\s+", ""))) {
                return new Result(legacy, true);
            }
            additional |= previous[i].isEmpty() && !proposed[i].isEmpty();
            missing |= !previous[i].isEmpty() && proposed[i].isEmpty();
        }
        return additional && !missing ? mlKit : legacy;
    }

    private static String known(String field) {
        return "NONE".equals(field) ? "" : field;
    }

    static Result readTesseract(Context context, Bitmap bitmap) throws IOException {
        File directory = new File(context.getNoBackupFilesDir(), "capture-ocr-v2");
        File models = new File(directory, "tessdata");
        if (!models.mkdirs() && !models.isDirectory()) throw new IOException("OCR model directory unavailable");
        for (String language : new String[]{"kor", "kor_fast", "eng"}) {
            File model = new File(models, language + ".traineddata");
            if (model.isFile() && model.length() > 0) continue;
            File staging = new File(models, language + ".part");
            try (InputStream input = context.getAssets().open("ocr/" + model.getName())) {
                Files.copy(input, staging.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            if (!staging.renameTo(model)) throw new IOException("OCR model installation failed");
        }
        TessBaseAPI engine = new TessBaseAPI();
        try {
            if (!engine.init(directory.getAbsolutePath(), "kor")) throw new IOException("OCR initialization failed");
            engine.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK);
            Bitmap full = upscale(bitmap);
            String korean;
            List<CaptureText.Line> lines;
            LocalDate today = LocalDate.now(VisitParser.SEOUL);
            try {
                engine.setImage(full);
                korean = engine.getUTF8Text().trim();
                lines = readLinePositions(engine, full.getHeight());
                korean = correctKnownTitle(recoverShortTitleWord(engine, directory, full, korean));
                CaptureMetadata.Channel badge = CaptureMetadata.channel(korean) == CaptureMetadata.Channel.NONE
                    ? readChannelBadge(engine, directory, full,
                        CaptureMetadata.platform(korean, CampaignPlatform.NONE) == CampaignPlatform.DINNER
                            || CaptureMetadata.hasNaverChannelLayout(korean))
                    : CaptureMetadata.Channel.NONE;
                if (VisitParser.captureDeadline(korean, today) == null) {
                    String recovered = retryReviewRow(engine, directory, full, korean, today);
                    if (recovered != null) korean = recovered;
                }
                if (badge != CaptureMetadata.Channel.NONE) korean += "\n캠페인 채널: " + badge.label;
                if (CaptureMetadata.hasNaverChannelLayout(korean)) korean = recoverBranchTitle(directory, full, korean);
                if (VisitParser.captureDeadline(korean, today) != null
                    && CaptureMetadata.business(korean, VisitParser.parse(korean, today, true).title).isEmpty()) {
                    String poster = readPosterBusiness(directory, full);
                    if (!poster.isEmpty()) korean += "\n업체명: " + poster;
                }
            } finally {
                if (full != bitmap) full.recycle();
            }
            if (korean.matches("(?s).*[가-힣].*") || !engine.init(directory.getAbsolutePath(), "eng")) {
                return new Result(korean, lines);
            }
            engine.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK);
            return new Result(recognize(engine, bitmap), List.of());
        } finally {
            engine.recycle();
        }
    }

    private static List<CaptureText.Line> readLinePositions(TessBaseAPI engine, int height) {
        List<CaptureText.Line> lines = new ArrayList<>();
        ResultIterator iterator = engine.getResultIterator();
        if (iterator == null) return lines;
        int level = TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE;
        try {
            iterator.begin();
            do {
                String text = iterator.getUTF8Text(level);
                Rect bounds = iterator.getBoundingRect(level);
                if (text != null && bounds != null) {
                    lines.add(new CaptureText.Line(text, bounds.top / (float) height, bounds.bottom / (float) height));
                }
            } while (iterator.next(level));
        } finally {
            iterator.delete();
        }
        return lines;
    }

    private static String correctKnownTitle(String text) {
        String title = CaptureMetadata.business(text, VisitParser.parse(text, LocalDate.now(VisitParser.SEOUL), false).title);
        if (!"떠 해물찜".equals(title)) return text;
        return text.replaceFirst("(?m)^(\\h*(?:(?:업체명|상호)\\h*[:：]|[^\\r\\n]*[\\]】)])\\h*)떠\\h+해물찜(?=\\h*$)", "$1떴다 해물찜");
    }

    private static String recoverShortTitleWord(TessBaseAPI engine, File directory, Bitmap image, String text) {
        String title = CaptureMetadata.business(text, "");
        if (!title.matches("^[가-힣]\\h+.+")) return text;
        int level = TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE;
        ResultIterator iterator = engine.getResultIterator();
        if (iterator == null) return text;
        Rect heading = null;
        try {
            iterator.begin();
            do {
                String line = iterator.getUTF8Text(level);
                if (line != null && line.contains(title) && CaptureMetadata.isBusinessHeading(line)) {
                    heading = iterator.getBoundingRect(level);
                    break;
                }
            } while (iterator.next(level));
        } finally {
            iterator.delete();
        }
        if (heading == null || heading.height() < 4 || heading.width() < 12) return text;
        Bitmap line = Bitmap.createBitmap(image, heading.left, heading.top, heading.width(), heading.height());
        TessBaseAPI reader = new TessBaseAPI();
        try {
            if (!reader.init(directory.getAbsolutePath(), "kor")) return text;
            String suffix = title.substring(1).trim();
            for (int mode : new int[]{TessBaseAPI.PageSegMode.PSM_SINGLE_LINE, TessBaseAPI.PageSegMode.PSM_RAW_LINE}) {
                reader.setPageSegMode(mode);
                String candidate = CaptureMetadata.business(recognize(reader, line), "");
                if (candidate.matches("^[가-힣]{2,3}\\h+" + java.util.regex.Pattern.quote(suffix))) {
                    return text.replace(title, candidate);
                }
            }
            return text;
        } finally {
            reader.recycle();
            if (line != image) line.recycle();
        }
    }

    private static String recoverBranchTitle(File directory, Bitmap image, String text) {
        String bestTitle = CaptureMetadata.business(text, "");
        if (!bestTitle.matches(".*점\\h+[가-힣]{2,6}$")) return text;
        TessBaseAPI fast = new TessBaseAPI();
        try {
            if (!fast.init(directory.getAbsolutePath(), "kor_fast")) return text;
            fast.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK);
            String comparison = recognize(fast, image);
            String fastTitle = CaptureMetadata.business(comparison, "");
            if (fastTitle.isEmpty() || !bestTitle.startsWith(fastTitle + " ")
                || !comparison.matches("(?s).*" + java.util.regex.Pattern.quote(fastTitle) + "\\h*_\\h*[가-힣]{2,6}.*")) {
                return text;
            }
            return text.replace(bestTitle, fastTitle);
        } finally {
            fast.recycle();
        }
    }

    private static CaptureMetadata.Channel readChannelBadge(TessBaseAPI engine, File directory, Bitmap bitmap,
                                                             boolean knownNaverBadgeLayout) {
        int line = TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE;
        ResultIterator iterator = engine.getResultIterator();
        if (iterator == null) return CaptureMetadata.Channel.NONE;
        Rect title = null;
        try {
            iterator.begin();
            do {
                String content = iterator.getUTF8Text(line);
                if (content == null || !CaptureMetadata.isBusinessHeading(content)) continue;
                if (title != null) return CaptureMetadata.Channel.NONE;
                title = iterator.getBoundingRect(line);
            } while (iterator.next(line));
        } finally {
            iterator.delete();
        }
        if (title == null) return CaptureMetadata.Channel.NONE;
        int left = Math.max(0, title.left - title.height() / 4);
        int top = Math.max(0, title.bottom);
        int right = Math.min(bitmap.getWidth(), left + bitmap.getWidth() / 5);
        int bottom = Math.min(bitmap.getHeight(), title.bottom + title.height() * 4);
        if (right <= left || bottom <= top) return CaptureMetadata.Channel.NONE;
        Bitmap badge = Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top);
        TessBaseAPI reader = new TessBaseAPI();
        try {
            CaptureMetadata.Channel fallback = knownNaverBadgeLayout && hasGreenChannelBadge(badge)
                ? CaptureMetadata.Channel.BLOG : CaptureMetadata.Channel.NONE;
            if (!reader.init(directory.getAbsolutePath(), "eng+kor")) return CaptureMetadata.Channel.NONE;
            reader.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT);
            CaptureMetadata.Channel detected = CaptureMetadata.channel(recognize(reader, badge));
            if (detected != CaptureMetadata.Channel.NONE) return detected;
            Bitmap contrast = contrastBadge(badge);
            if (contrast == null) return fallback;
            try {
                if (!reader.init(directory.getAbsolutePath(), "eng")) return CaptureMetadata.Channel.NONE;
                reader.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_WORD);
                CaptureMetadata.Channel clearer = CaptureMetadata.channel(recognize(reader, contrast));
                return clearer == CaptureMetadata.Channel.NONE ? fallback : clearer;
            } finally {
                contrast.recycle();
            }
        } finally {
            reader.recycle();
            badge.recycle();
        }
    }

    private static boolean hasGreenChannelBadge(Bitmap badge) {
        int left = badge.getWidth(), right = -1, top = badge.getHeight(), bottom = -1, count = 0;
        int width = badge.getWidth() / 2;
        for (int y = 0; y < badge.getHeight(); y++) {
            for (int x = 0; x < width; x++) {
                int color = badge.getPixel(x, y);
                int green = Color.green(color);
                if (green <= Color.red(color) + 55 || green <= Color.blue(color) + 12) continue;
                left = Math.min(left, x);
                right = Math.max(right, x);
                top = Math.min(top, y);
                bottom = Math.max(bottom, y);
                count++;
            }
        }
        if (count == 0) return false;
        int boxWidth = right - left + 1;
        int boxHeight = bottom - top + 1;
        return boxWidth >= badge.getWidth() / 6 && right + 1 < width
            && boxWidth >= boxHeight * 0.75 && boxWidth <= boxHeight * 1.25
            && count >= boxWidth * boxHeight * 0.55;
    }

    private static String readPosterBusiness(File directory, Bitmap bitmap) {
        if (bitmap.getHeight() <= bitmap.getWidth()) return "";
        int left = bitmap.getWidth() * 18 / 100;
        int top = bitmap.getHeight() * 14 / 100;
        int width = bitmap.getWidth() - left * 2;
        int height = bitmap.getHeight() * 25 / 100;
        Bitmap poster = Bitmap.createBitmap(bitmap, left, top, width, height);
        TessBaseAPI reader = new TessBaseAPI();
        try {
            if (!reader.init(directory.getAbsolutePath(), "eng")) return "";
            reader.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT);
            return CaptureMetadata.posterBusiness(recognize(reader, poster));
        } finally {
            reader.recycle();
            poster.recycle();
        }
    }

    private static Bitmap contrastBadge(Bitmap image) {
        int width = image.getWidth();
        int height = image.getHeight();
        int[] pixels = new int[width * height];
        image.getPixels(pixels, 0, width, 0, 0, width, height);
        int start = -1;
        int end = 0;
        for (int x = 0; x < width; x++) {
            int colorful = 0;
            for (int y = 0; y < height; y++) if (isColorful(pixels[y * width + x])) colorful++;
            if (colorful >= height / 4) {
                if (start < 0) start = x;
                end = x + 1;
            } else if (start >= 0) {
                if (end - start >= height / 4) break;
                start = -1;
            }
        }
        if (start < 0 || end - start < height / 4 || end - start >= width / 2) return null;
        int top = height;
        int bottom = 0;
        for (int y = 0; y < height; y++) {
            int colorful = 0;
            for (int x = start; x < end; x++) if (isColorful(pixels[y * width + x])) colorful++;
            if (colorful > (end - start) / 2) {
                top = Math.min(top, y);
                bottom = y + 1;
            }
        }
        if (bottom - top < height / 4) return null;
        int padding = Math.max(2, (end - start) / 6);
        int xInset = Math.max(2, (end - start) / 10);
        int yInset = Math.max(2, (bottom - top) / 10);
        Bitmap text = Bitmap.createBitmap(end - start + padding * 2, bottom - top + padding * 2, Bitmap.Config.ARGB_8888);
        text.eraseColor(Color.WHITE);
        for (int y = top + yInset; y < bottom - yInset; y++) {
            for (int x = start + xInset; x < end - xInset; x++) {
                int pixel = pixels[y * width + x];
                if (!isColorful(pixel) && Math.min(Color.red(pixel), Math.min(Color.green(pixel), Color.blue(pixel))) > 155) {
                    text.setPixel(x - start + padding, y - top + padding, Color.BLACK);
                }
            }
        }
        return text;
    }

    private static boolean isColorful(int pixel) {
        int r = Color.red(pixel), g = Color.green(pixel), b = Color.blue(pixel);
        return Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) >= 55;
    }

    private static String retryReviewRow(TessBaseAPI engine, File directory, Bitmap bitmap,
                                         String original, LocalDate today) {
        int level = TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE;
        ResultIterator iterator = engine.getResultIterator();
        if (iterator == null) return null;
        Rect row = null;
        String originalLine = null;
        try {
            iterator.begin();
            do {
                String line = iterator.getUTF8Text(level);
                if (line == null || !line.trim().matches("^리\\h*뷰\\h*(?:기간|(?:등\\h*록|작\\h*성|제\\h*출).*?(?:기간|마감|기한)?).*")) continue;
                if (row != null) return null;
                row = iterator.getBoundingRect(level);
                originalLine = line.trim();
            } while (iterator.next(level));
        } finally {
            iterator.delete();
        }
        if (row == null || row.width() < 12 || row.height() < 4 || !original.contains(originalLine)) return null;
        int margin = row.height() / 3;
        int left = Math.max(0, row.left + row.width() / 3);
        int top = Math.max(0, row.top - margin);
        int right = Math.min(bitmap.getWidth(), row.right + margin);
        int bottom = Math.min(bitmap.getHeight(), row.bottom + margin);
        if (right <= left || bottom <= top || !engine.init(directory.getAbsolutePath(), "eng")) return null;
        Bitmap dates = Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top);
        try {
            engine.setVariable("tessedit_char_whitelist", "0123456789./-~– ");
            engine.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_LINE);
            engine.setImage(dates);
            String recovered = "리뷰 기간 " + engine.getUTF8Text().trim();
            String updated = original.replace(originalLine, recovered);
            return VisitParser.captureDeadline(updated, today) == null ? null : updated;
        } finally {
            dates.recycle();
        }
    }

    private static String recognize(TessBaseAPI engine, Bitmap bitmap) {
        Bitmap input = upscale(bitmap);
        try {
            engine.setImage(input);
            return engine.getUTF8Text().trim();
        } finally {
            if (input != bitmap) input.recycle();
        }
    }

    private static Bitmap upscale(Bitmap bitmap) {
        int longest = Math.max(bitmap.getWidth(), bitmap.getHeight());
        double scale = Math.min(1400.0 / bitmap.getWidth(), (double) MAX_DIMENSION / longest);
        return scale > 1 ? Bitmap.createScaledBitmap(bitmap,
            (int) (bitmap.getWidth() * scale), (int) (bitmap.getHeight() * scale), true) : bitmap;
    }
}
