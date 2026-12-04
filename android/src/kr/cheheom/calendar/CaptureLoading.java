package kr.cheheom.calendar;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

final class CaptureLoading {
    static LinearLayout create(Context context, boolean dark) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER);
        float density = context.getResources().getDisplayMetrics().density;
        int horizontal = Math.round(20 * density);
        int vertical = Math.round(16 * density);
        row.setPaddingRelative(horizontal, vertical, horizontal, vertical);
        row.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        ProgressBar spinner = new ProgressBar(context);
        spinner.setIndeterminateTintList(ColorStateList.valueOf(dark ? 0xffb6d3bc : 0xff4f6655));
        spinner.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int size = Math.round(24 * density);
        row.addView(spinner, new LinearLayout.LayoutParams(size, size));
        TextView label = new TextView(context);
        label.setText("캡처 분석 중…");
        label.setTextSize(15);
        label.setGravity(Gravity.CENTER);
        label.setIncludeFontPadding(false);
        label.setTextColor(dark ? 0xffedf2ed : 0xff27332c);
        PopupStyle.title(label);
        LinearLayout.LayoutParams caption = new LinearLayout.LayoutParams(-2, -2);
        caption.setMarginStart(Math.round(12 * density));
        row.addView(label, caption);
        return row;
    }
}
