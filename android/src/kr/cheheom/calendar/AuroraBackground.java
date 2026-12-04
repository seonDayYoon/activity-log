package kr.cheheom.calendar;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

final class AuroraBackground extends View {
    static final int BASE = 0xfff1eee5;
    private static final long CYCLE_MS = 2000;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Matrix position = new Matrix();
    private final Shader mutedGreen = glow(0xd0a2b8a1, 0x72a2b8a1, 0x00a2b8a1);
    private final Shader softGray = glow(0xc4ced5cd, 0x68ced5cd, 0x00ced5cd);
    private final Shader lightGreen = glow(0xdabecdb4, 0x78becdb4, 0x00becdb4);
    private final Shader beige = glow(0x94f1dfc1, 0x46f1dfc1, 0x00f1dfc1);

    AuroraBackground(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float width = getWidth();
        float height = getHeight();
        if (width == 0 || height == 0) return;

        boolean animate = ValueAnimator.areAnimatorsEnabled();
        double phase = animate ? (SystemClock.uptimeMillis() % CYCLE_MS) * (2 * Math.PI / CYCLE_MS) : 0;
        float drift = (float) Math.sin(phase);
        float sway = (float) Math.cos(phase);

        canvas.drawColor(BASE);
        drawGlow(canvas, mutedGreen, width * (0.18f + 0.08f * drift), height * (0.12f + 0.05f * sway),
            width * 1.02f, height * 0.69f);
        drawGlow(canvas, softGray, width * (0.83f - 0.09f * sway), height * (0.34f + 0.08f * drift),
            width * 0.92f, height * 0.57f);
        drawGlow(canvas, lightGreen, width * (0.23f + 0.12f * sway), height * (0.77f - 0.07f * drift),
            width * 1.13f, height * 0.66f);
        drawGlow(canvas, beige, width * (0.87f + 0.05f * drift), height * (0.92f + 0.04f * sway),
            width * 0.88f, height * 0.58f);

        if (animate && isShown() && getWindowVisibility() == VISIBLE) {
            postInvalidateOnAnimation();
        }
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) invalidate();
    }

    private void drawGlow(Canvas canvas, Shader shader, float x, float y, float radiusX, float radiusY) {
        position.setScale(radiusX, radiusY);
        position.postTranslate(x, y);
        shader.setLocalMatrix(position);
        paint.setShader(shader);
        canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
    }

    private static Shader glow(int center, int middle, int edge) {
        return new RadialGradient(0f, 0f, 1f, new int[]{center, middle, edge},
            new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
    }
}
