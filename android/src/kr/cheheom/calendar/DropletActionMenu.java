package kr.cheheom.calendar;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowInsets;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

final class DropletActionMenu {
    private static final int[] ITEM_IDS = {
        R.id.droplet_manual, R.id.droplet_text, R.id.droplet_image, R.id.droplet_floating
    };
    private static final int[] ICONS = {
        R.drawable.ic_add_manual, R.drawable.ic_add_text, R.drawable.ic_add_image, R.drawable.ic_add_floating
    };
    private final FrameLayout parent;
    private final View anchor;
    private final View overlay;
    private final View backdrop;
    private final View close;
    private final View screen;
    private final int screenAccessibility;
    private final View[] items = new View[ITEM_IDS.length];
    private Runnable unregisterBack;
    private boolean closing;
    private boolean removed;

    DropletActionMenu(Activity activity, FrameLayout parent, View anchor, boolean dark,
                      String[] titles, Runnable[] actions) {
        this.parent = parent;
        this.anchor = anchor;
        Configuration config = new Configuration(activity.getResources().getConfiguration());
        config.uiMode = (config.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
            | (dark ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
        Context themed = activity.createConfigurationContext(config);
        overlay = LayoutInflater.from(themed).inflate(R.layout.layout_droplet_action_menu, parent, false);
        backdrop = overlay.findViewById(R.id.droplet_backdrop);
        close = overlay.findViewById(R.id.droplet_close);
        screen = parent.getChildAt(0);
        screenAccessibility = screen.getImportantForAccessibility();
        backdrop.setOnClickListener(view -> dismiss(null));
        close.setOnClickListener(view -> dismiss(null));
        backdrop.setAlpha(0);
        for (int i = 0; i < items.length; i++) {
            View item = overlay.findViewById(ITEM_IDS[i]);
            items[i] = item;
            ((TextView) item.findViewById(R.id.droplet_title)).setText(titles[i]);
            ((ImageView) item.findViewById(R.id.droplet_icon)).setImageResource(ICONS[i]);
            item.setContentDescription(titles[i]);
            Runnable action = actions[i];
            item.setOnClickListener(view -> dismiss(action));
            item.setAlpha(0);
            item.setTranslationY(dp(18));
            item.setScaleX(0.96f);
            item.setScaleY(0.96f);
        }
        position();
        screen.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        parent.addView(overlay);
        if (Build.VERSION.SDK_INT >= 33) {
            android.window.OnBackInvokedDispatcher dispatcher = activity.getOnBackInvokedDispatcher();
            android.window.OnBackInvokedCallback callback = () -> dismiss(null);
            dispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_OVERLAY, callback);
            unregisterBack = () -> dispatcher.unregisterOnBackInvokedCallback(callback);
        }
        close.requestFocus();
        backdrop.animate().alpha(1).setDuration(180).start();
        OvershootInterpolator spring = new OvershootInterpolator(1.2f);
        close.animate().rotation(45).setDuration(280).setInterpolator(spring).start();
        for (int i = 0; i < items.length; i++) {
            items[i].animate().translationY(0).scaleX(1).scaleY(1).alpha(1)
                .setStartDelay((items.length - 1 - i) * 30L).setDuration(290).setInterpolator(spring).start();
        }
    }

    private void position() {
        int[] origin = new int[2];
        int[] point = new int[2];
        parent.getLocationInWindow(origin);
        anchor.getLocationInWindow(point);
        int y = point[1] - origin[1];
        FrameLayout.LayoutParams closeLayout = new FrameLayout.LayoutParams(anchor.getWidth(), anchor.getHeight(),
            Gravity.TOP | Gravity.LEFT);
        closeLayout.leftMargin = point[0] - origin[0];
        closeLayout.topMargin = y;
        close.setLayoutParams(closeLayout);

        ScrollView scroll = overlay.findViewById(R.id.droplet_scroll);
        LinearLayout menu = overlay.findViewById(R.id.droplet_items);
        menu.measure(View.MeasureSpec.makeMeasureSpec(Math.max(1, parent.getWidth() - dp(48)), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        WindowInsets insets = parent.getRootWindowInsets();
        int top = insets == null ? dp(8) : insets.getInsets(WindowInsets.Type.systemBars()).top + dp(8);
        int bottom = y - dp(12);
        int height = Math.min(menu.getMeasuredHeight() + scroll.getPaddingTop() + scroll.getPaddingBottom(),
            Math.max(dp(62), bottom - top));
        FrameLayout.LayoutParams menuLayout = new FrameLayout.LayoutParams(-1, height, Gravity.TOP);
        menuLayout.topMargin = Math.max(top, bottom - height);
        scroll.setLayoutParams(menuLayout);
    }

    void dismiss(Runnable action) {
        if (closing || removed) return;
        closing = true;
        android.view.animation.Interpolator exit = android.view.animation.AnimationUtils.loadInterpolator(
            parent.getContext(), android.R.interpolator.fast_out_linear_in);
        for (View item : items) {
            item.animate().cancel();
            item.setClickable(false);
            item.animate().translationY(dp(18)).scaleX(0.96f).scaleY(0.96f).alpha(0)
                .setStartDelay(0).setDuration(180).setInterpolator(exit).start();
        }
        backdrop.animate().cancel();
        backdrop.animate().alpha(0).setDuration(180).setInterpolator(exit).start();
        close.animate().cancel();
        close.animate().rotation(0).setDuration(180).setInterpolator(exit)
            .withEndAction(() -> {
                dismissImmediately();
                if (action != null) action.run();
            }).start();
    }

    void dismissImmediately() {
        if (removed) return;
        removed = true;
        for (View item : items) item.animate().cancel();
        backdrop.animate().cancel();
        close.animate().cancel();
        if (unregisterBack != null) unregisterBack.run();
        parent.removeView(overlay);
        screen.setImportantForAccessibility(screenAccessibility);
    }

    boolean isShowing() { return !removed; }

    private int dp(int value) {
        return Math.round(value * parent.getResources().getDisplayMetrics().density);
    }
}
