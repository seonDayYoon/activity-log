package kr.cheheom.calendar;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.io.IOException;
import java.nio.ByteBuffer;

public final class FloatingCaptureService extends Service {
    static final String SCREEN_GRANT = "screenGrant";
    static final String PLATFORM_HINT = "capturePlatform";
    static final String OCR_DISAGREEMENT = "captureDisagreement";
    static final String OPEN_INBOX = "kr.cheheom.calendar.OPEN_INBOX";
    private static final String CHANNEL = "floating_capture";
    private static final int ONGOING = 1701;
    static boolean running;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable timeout = () -> captureFailed("캡처할 화면을 받지 못했습니다.");
    private WindowManager windows;
    private LinearLayout floating;
    private MediaProjection projection;
    private ImageReader reader;
    private VirtualDisplay display;
    private boolean captureRequested;
    private boolean captureReady;
    private boolean appendCapture;
    private boolean processing;
    private boolean destroyed;
    private String collected = "";
    private boolean disagreement;
    private CampaignPlatform selectedPlatform = CampaignPlatform.NONE;

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (running) return START_NOT_STICKY;
        Intent grant = intent == null ? null : intent.getParcelableExtra(SCREEN_GRANT);
        if (grant == null || !Settings.canDrawOverlays(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        selectedPlatform = CampaignPlatform.lookup(intent.getStringExtra(PLATFORM_HINT));
        try {
            notificationManager().createNotificationChannel(new NotificationChannel(
                CHANNEL, "플로팅 캡처", NotificationManager.IMPORTANCE_LOW));
            startForeground(ONGOING, notification("캡처 대기 중", "체험단 화면에서 카메라 버튼을 누르세요.", true),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            projection = getSystemService(MediaProjectionManager.class).getMediaProjection(Activity.RESULT_OK, grant);
            if (projection == null) throw new IllegalStateException("Projection unavailable");
            projection.registerCallback(new MediaProjection.Callback() {
                @Override public void onCapturedContentResize(int width, int height) {
                    resizeCapture(width, height);
                }

                @Override public void onStop() {
                    if (!destroyed) stopSelf();
                }
            }, main);
            windows = getSystemService(WindowManager.class);
            showControls();
            running = true;
        } catch (RuntimeException unavailable) {
            finishWithMessage("플로팅 캡처를 시작할 수 없습니다. 화면 공유 권한을 확인하세요.");
        }
        return START_NOT_STICKY;
    }

    private void showControls() {
        floating = new LinearLayout(this);
        floating.setGravity(Gravity.CENTER_VERTICAL);
        floating.setPadding(dp(6), dp(4), dp(6), dp(4));
        GradientDrawable surface = new GradientDrawable();
        surface.setColor(0xfff3eee4);
        surface.setCornerRadius(dp(28));
        surface.setStroke(dp(1), 0xffdedfd9);
        floating.setBackground(surface);
        if (processing) {
            LinearLayout loading = CaptureLoading.create(this, false);
            loading.setPadding(dp(12), dp(10), dp(12), dp(10));
            floating.addView(loading);
        } else if (collected.isEmpty()) {
            ImageButton capture = new ImageButton(this);
            capture.setImageResource(R.drawable.ic_capture_camera);
            capture.setColorFilter(Color.WHITE);
            capture.setContentDescription("화면 캡처");
            GradientDrawable captureBackground = new GradientDrawable();
            captureBackground.setColor(0xff4f6655);
            captureBackground.setShape(GradientDrawable.OVAL);
            capture.setBackground(captureBackground);
            capture.setOnClickListener(view -> beginCapture(false));
            floating.addView(capture, new LinearLayout.LayoutParams(dp(48), dp(48)));
        } else {
            addControl("새로 인식", () -> beginCapture(false));
            addControl("이어 붙이기", () -> beginCapture(true));
            addControl("검토", this::openReview);
        }

        Button close = new Button(this);
        close.setText("×");
        close.setTextSize(22);
        close.setPadding(0, 0, 0, 0);
        close.setBackground(null);
        close.setContentDescription("플로팅 캡처 종료");
        close.setOnClickListener(view -> stopSelf());
        floating.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48)));
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(-2, -2,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        params.x = dp(12);
        windows.addView(floating, params);
    }

    private void addControl(String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextColor(0xff4f6655);
        button.setBackground(null);
        PopupStyle.labelSpacing(button, 12, 4);
        button.setMinHeight(dp(48));
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setOnClickListener(view -> action.run());
        floating.addView(button, new LinearLayout.LayoutParams(-2, -2));
    }

    private void beginCapture(boolean append) {
        if (captureRequested || processing || projection == null) return;
        captureRequested = true;
        appendCapture = append;
        hideControls();
        main.postDelayed(this::createDisplay, 180);
    }

    private void createDisplay() {
        if (projection == null || destroyed) return;
        captureReady = true;
        try {
            if (display != null) {
                display.setSurface(reader.getSurface());
                main.postDelayed(timeout, 4500);
                return;
            }
            Rect bounds = windows.getMaximumWindowMetrics().getBounds();
            double scale = Math.min(1d, 2800d / Math.max(bounds.width(), bounds.height()));
            int width = Math.max(1, (int) (bounds.width() * scale));
            int height = Math.max(1, (int) (bounds.height() * scale));
            reader = openReader(width, height);
            display = projection.createVirtualDisplay("Cheheom floating capture", width, height,
                getResources().getConfiguration().densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.getSurface(), null, main);
            main.postDelayed(timeout, 4500);
        } catch (RuntimeException unavailable) {
            captureFailed("화면 캡처를 시작할 수 없습니다.");
        }
    }

    private ImageReader openReader(int width, int height) {
        ImageReader next = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2);
        next.setOnImageAvailableListener(this::onFrame, main);
        return next;
    }

    private void resizeCapture(int width, int height) {
        if (display == null || reader == null || destroyed || width < 1 || height < 1) return;
        double scale = Math.min(1d, 2800d / Math.max(width, height));
        int normalizedWidth = Math.max(1, (int) (width * scale));
        int normalizedHeight = Math.max(1, (int) (height * scale));
        if (reader.getWidth() == normalizedWidth && reader.getHeight() == normalizedHeight) return;
        ImageReader next = openReader(normalizedWidth, normalizedHeight);
        try {
            display.resize(normalizedWidth, normalizedHeight, getResources().getConfiguration().densityDpi);
            if (captureReady) display.setSurface(next.getSurface());
        } catch (RuntimeException unavailable) {
            next.close();
            return;
        }
        reader.close();
        reader = next;
    }

    private void onFrame(ImageReader source) {
        if (destroyed || source != reader) return;
        Bitmap frame;
        try (Image image = source.acquireLatestImage()) {
            if (image == null || !captureReady) return;
            Image.Plane plane = image.getPlanes()[0];
            int width = image.getWidth();
            int height = image.getHeight();
            int rowBytes = width * 4;
            int stride = plane.getRowStride();
            ByteBuffer sourceBytes = plane.getBuffer();
            if (plane.getPixelStride() != 4 || stride < rowBytes) throw new IllegalArgumentException("Unsupported frame layout");
            frame = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            try {
                if (stride == rowBytes) {
                    frame.copyPixelsFromBuffer(sourceBytes);
                } else {
                    ByteBuffer packed = ByteBuffer.allocate(rowBytes * height);
                    for (int row = 0; row < height; row++) {
                        sourceBytes.limit(row * stride + rowBytes);
                        sourceBytes.position(row * stride);
                        packed.put(sourceBytes);
                    }
                    packed.flip();
                    frame.copyPixelsFromBuffer(packed);
                }
            } catch (RuntimeException invalid) {
                frame.recycle();
                throw invalid;
            }
        } catch (RuntimeException invalid) {
            captureFailed("캡처 이미지를 읽지 못했습니다.");
            return;
        }
        if (isBlank(frame)) {
            frame.recycle();
            return;
        }
        processing = true;
        captureRequested = false;
        captureReady = false;
        main.removeCallbacks(timeout);
        try {
            display.setSurface(null);
        } catch (RuntimeException unavailable) {
            frame.recycle();
            finishWithMessage("화면 공유가 종료됐습니다.");
            return;
        }
        showControls();
        Context context = getApplicationContext();
        new Thread(() -> {
            CaptureOcr.Result result;
            try {
                result = CaptureOcr.readDetailed(context, frame);
            } catch (IOException | RuntimeException | LinkageError unavailable) {
                result = null;
            } finally {
                frame.recycle();
            }
            CaptureOcr.Result recognized = result;
            main.post(() -> acceptText(recognized));
        }, "floating-capture-ocr").start();
    }

    private static boolean isBlank(Bitmap frame) {
        int low = 255;
        int high = 0;
        for (int y = 1; y < 12; y++) {
            for (int x = 1; x < 12; x++) {
                int pixel = frame.getPixel(frame.getWidth() * x / 12, frame.getHeight() * y / 12);
                int brightness = (Color.red(pixel) + Color.green(pixel) + Color.blue(pixel)) / 3;
                low = Math.min(low, brightness);
                high = Math.max(high, brightness);
            }
        }
        return high - low < 12;
    }

    private void acceptText(CaptureOcr.Result result) {
        if (destroyed) return;
        hideControls();
        processing = false;
        String text = result == null ? "" : result.focused;
        String combined = appendCapture ? CaptureText.append(collected, text) : text.trim();
        if (text.trim().isEmpty()) Toast.makeText(this, "글자를 읽지 못했습니다. 화면을 확대하고 다시 시도하세요.", Toast.LENGTH_SHORT).show();
        else if (combined.length() > CaptureText.MAX_LENGTH) Toast.makeText(this, "텍스트가 너무 깁니다. 현재 내용부터 검토하세요.", Toast.LENGTH_SHORT).show();
        else {
            boolean unchanged = appendCapture && combined.equals(collected);
            collected = combined;
            disagreement = result.disagreement || (appendCapture && disagreement);
            Toast.makeText(this, unchanged ? "이어 붙일 새 문장이 없습니다." : "인식했습니다.", Toast.LENGTH_SHORT).show();
        }
        showControls();
    }

    private void captureFailed(String message) {
        captureRequested = false;
        captureReady = false;
        main.removeCallbacks(timeout);
        try {
            if (display != null) display.setSurface(null);
        } catch (RuntimeException unavailable) {
            finishWithMessage(message);
            return;
        }
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        showControls();
    }

    private void openReview() {
        Intent review = new Intent(this, CaptureReviewActivity.class)
            .putExtra(Intent.EXTRA_TEXT, collected)
            .putExtra(OCR_DISAGREEMENT, disagreement)
            .putExtra(PLATFORM_HINT, selectedPlatform.name())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(review);
            stopSelf();
        } catch (RuntimeException unavailable) {
            Toast.makeText(this, "검토 화면을 열지 못했습니다.", Toast.LENGTH_SHORT).show();
        }
    }

    private Intent inboxIntent() {
        return new Intent(this, MainActivity.class).setAction(OPEN_INBOX)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    private Notification notification(String title, String description, boolean ongoing) {
        return new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_schedule_notification)
            .setContentTitle(title).setContentText(description).setOngoing(ongoing).setAutoCancel(!ongoing)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(PendingIntent.getActivity(this, 0, inboxIntent(), PendingIntent.FLAG_IMMUTABLE))
            .build();
    }

    private NotificationManager notificationManager() { return getSystemService(NotificationManager.class); }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private void finishWithMessage(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        stopSelf();
    }

    private void hideControls() {
        if (floating != null && floating.isAttachedToWindow()) windows.removeViewImmediate(floating);
        floating = null;
    }

    private void releaseProjection() {
        main.removeCallbacks(timeout);
        if (display != null) { display.release(); display = null; }
        if (reader != null) { reader.close(); reader = null; }
        if (projection != null) { projection.stop(); projection = null; }
    }

    @Override public void onDestroy() {
        destroyed = true;
        running = false;
        main.removeCallbacksAndMessages(null);
        hideControls();
        releaseProjection();
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
