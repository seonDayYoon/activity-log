package kr.cheheom.calendar;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.UUID;

final class ScheduleImage {
    private static File directory(Context context) {
        return new File(context.getNoBackupFilesDir(), "schedule-images");
    }

    static String copy(Context context, Uri uri) throws IOException {
        File folder = directory(context);
        if (!folder.mkdirs() && !folder.isDirectory()) throw new IOException("Image folder unavailable");
        String key = UUID.randomUUID().toString();
        File output = new File(folder, key + ".jpg");
        Bitmap bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.getContentResolver(), uri),
            (decoder, info, source) -> {
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                int width = info.getSize().getWidth();
                int height = info.getSize().getHeight();
                double scale = Math.min(1d, 1800d / Math.max(width, height));
                decoder.setTargetSize(Math.max(1, (int) (width * scale)), Math.max(1, (int) (height * scale)));
            });
        boolean written = false;
        try (FileOutputStream stream = new FileOutputStream(output)) {
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, stream)) throw new IOException("Image write failed");
            written = true;
            return key;
        } finally {
            bitmap.recycle();
            if (!written) output.delete();
        }
    }

    static Bitmap read(Context context, String key, boolean thumbnail) {
        if (!valid(key)) return null;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = thumbnail ? 4 : 1;
        return BitmapFactory.decodeFile(new File(directory(context), key + ".jpg").getPath(), options);
    }

    static void remove(Context context, String key) {
        if (valid(key)) new File(directory(context), key + ".jpg").delete();
    }

    private static boolean valid(String key) {
        return key != null && key.matches("[a-f0-9-]{36}");
    }
}
