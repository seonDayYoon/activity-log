package kr.cheheom.calendar;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputFilter;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.*;
import java.time.LocalDate;

public final class CaptureReviewActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        CampaignPlatform platform = CampaignPlatform.lookup(getIntent().getStringExtra(FloatingCaptureService.PLATFORM_HINT));
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(20), dp(20), dp(20), dp(16));
        panel.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            android.graphics.Insets keyboard = insets.getInsets(WindowInsets.Type.ime());
            view.setPadding(dp(20) + bars.left, dp(20) + bars.top,
                dp(20) + bars.right, dp(16) + Math.max(bars.bottom, keyboard.bottom));
            return insets;
        });
        panel.setBackgroundColor(android.graphics.Color.WHITE);
        panel.setFocusableInTouchMode(true);
        TextView title = new TextView(this);
        title.setText("캡처 텍스트 검토");
        title.setTextSize(22);
        title.setTextColor(0xff243528);
        PopupStyle.title(title);
        panel.addView(title);
        ScrollView scroll = new ScrollView(this);
        LinearLayout review = new LinearLayout(this);
        review.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(review);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        EditText text = new EditText(this);
        text.setId(android.R.id.input);
        text.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        text.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        text.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        text.setFilters(new InputFilter[] {new InputFilter.LengthFilter(CaptureText.MAX_LENGTH)});
        String original = getIntent().getStringExtra(Intent.EXTRA_TEXT);
        if (original == null) original = "";
        String originalText = original;
        TextView summary = new TextView(this);
        String guidance = getIntent().getBooleanExtra(FloatingCaptureService.OCR_DISAGREEMENT, false)
            ? "두 인식 결과가 달라 이름·날짜·비고를 확인해 주세요.\n" : "";
        summary.setText(guidance + CaptureReviewFields.summary(originalText, platform));
        summary.setTextColor(0xff515850);
        summary.setTextSize(14);
        summary.setPadding(0, dp(8), 0, dp(12));
        review.addView(summary);
        text.setText(CaptureText.forReview(originalText));
        text.setMinLines(3);
        CaptureReviewFields.addOriginalReview(review, text, false);
        LinearLayout footer = new LinearLayout(this);
        footer.setPadding(0, dp(12), 0, 0);
        footer.setGravity(android.view.Gravity.CENTER_VERTICAL);
        panel.addView(footer);
        Button save = new Button(this);
        save.setText("확인대기에 추가");
        PopupStyle.button(save, true, false, false);
        save.setOnClickListener(view -> {
            Store.Item draft = new Store(this).captureDraft(
                CaptureText.withOriginalMarkers(originalText, text.getText().toString()),
                LocalDate.now(VisitParser.SEOUL), true, platform);
            if (draft == null) {
                Toast.makeText(this, "원문 보기에서 업체명이나 캠페인 마감일을 확인해 주세요.", Toast.LENGTH_SHORT).show();
                return;
            }
            startActivity(new Intent(this, MainActivity.class).setAction(FloatingCaptureService.OPEN_INBOX)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            finish();
        });
        Button cancel = new Button(this);
        cancel.setText("닫기");
        PopupStyle.button(cancel, false, false, false);
        cancel.setOnClickListener(view -> finish());
        footer.addView(cancel, new LinearLayout.LayoutParams(-2, -2, 1));
        LinearLayout.LayoutParams saveLayout = new LinearLayout.LayoutParams(-2, -2, 1);
        saveLayout.setMarginStart(dp(12));
        footer.addView(save, saveLayout);
        setContentView(panel);
        panel.requestFocus();
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
