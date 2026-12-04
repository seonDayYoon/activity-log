package kr.cheheom.calendar;

import android.content.Context;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.time.LocalDate;

final class CaptureReviewFields {
    static String summary(String text, CampaignPlatform platform) {
        Store.Item item = Store.previewCapture(text, LocalDate.now(VisitParser.SEOUL), false, platform);
        if (item == null) return "인식 후보가 없습니다. 원문에서 필요한 내용을 확인해 주세요.";
        CampaignPlatform detected = CampaignPlatform.lookup(item.platform);
        CaptureMetadata.Channel channel = CaptureMetadata.Channel.fromCode(item.channel);
        return "업체명  " + display(item.title)
            + "\n지역명  " + display(item.region)
            + "\n플랫폼  " + (detected == CampaignPlatform.NONE ? "확인 필요" : detected.label)
            + "\n콘텐츠 유형  " + (channel == CaptureMetadata.Channel.NONE ? "확인 필요" : channel.label)
            + "\n캠페인 마감일  " + display(item.date)
            + (detected == CampaignPlatform.SUPERMEMBERS ? "\n예약 여부  " + item.reservation.label : "")
            + "\n비고  " + display(item.note.length() > 160 ? item.note.substring(0, 160) + "…" : item.note);
    }

    static void addOriginalReview(LinearLayout panel, TextView recognized, boolean dark) {
        Context context = panel.getContext();
        Button toggle = new Button(context);
        toggle.setText("원문 보기");
        PopupStyle.button(toggle, false, dark, false);
        panel.addView(toggle, new LinearLayout.LayoutParams(-1, -2));
        recognized.setVisibility(View.GONE);
        panel.addView(recognized, new LinearLayout.LayoutParams(-1, -2));
        toggle.setOnClickListener(view -> {
            boolean expand = recognized.getVisibility() != View.VISIBLE;
            if (!expand) recognized.clearFocus();
            recognized.setVisibility(expand ? View.VISIBLE : View.GONE);
            toggle.setText(expand ? "원문 숨기기" : "원문 보기");
        });
    }

    private static String display(String text) {
        return text.isEmpty() ? "확인 필요" : text;
    }
}
