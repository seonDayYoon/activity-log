package kr.cheheom.calendar;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.time.*;
import java.util.List;
import java.util.regex.Pattern;

public final class CampaignListener extends NotificationListenerService {
    private static CampaignListener active;
    private static final Pattern CAMPAIGN = Pattern.compile("체험단|캠페인|방문\\s*(?:기간|예약)|리뷰\\s*(?:마감|제출|등록)");
    private static final Pattern PRIVATE = Pattern.compile("인증\\s*번호|인증\\s*코드|비밀번호|결제|카드\\s*승인|\\bOTP\\b", Pattern.CASE_INSENSITIVE);

    static boolean isConnected() { return active != null; }

    // KakaoTalk capture is paused. Keep its saved preferences and parser for rollback.
    static boolean sourceEnabled(String packageName) { return !Store.KAKAO.equals(packageName); }

    @Override public void onListenerConnected() { active = this; }
    @Override public void onListenerDisconnected() { if (active == this) active = null; }
    @Override public void onDestroy() {
        if (active == this) active = null;
        super.onDestroy();
    }

    static int importActiveNotifications() {
        CampaignListener listener = active;
        if (listener == null) return -1;
        StatusBarNotification[] notifications;
        try {
            notifications = listener.getActiveNotifications();
        } catch (SecurityException unavailable) {
            return -1;
        }
        if (notifications == null) return -1;
        int added = 0;
        for (StatusBarNotification notification : notifications) {
            if (notification != null) added += listener.importNotification(notification);
        }
        return added;
    }

    @Override public void onNotificationPosted(StatusBarNotification posted) {
        if (active == this && posted != null) importNotification(posted);
    }

    private int importNotification(StatusBarNotification posted) {
        String pkg = posted.getPackageName();
        if (!sourceEnabled(pkg)) return 0;
        int sourceIndex = -1;
        for (int i = 0; i < Store.PACKAGES.length; i++) {
            if (Store.PACKAGES[i].equals(pkg)) sourceIndex = i;
        }
        if (sourceIndex < 0) return 0;
        Store store = new Store(this);
        if (!store.prefs().getBoolean(Store.CONSENT, false) || !store.prefs().getBoolean(pkg, false)
            || !getSystemService(NotificationManager.class).isNotificationListenerAccessGranted(
                new ComponentName(this, CampaignListener.class))) return 0;

        Notification notification = posted.getNotification();
        if (notification == null || (notification.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return 0;
        Bundle extras = notification.extras;
        if (extras == null) return 0;
        String title = field(extras, Notification.EXTRA_TITLE);
        String body = field(extras, Notification.EXTRA_BIG_TEXT);
        if (body.trim().isEmpty()) body = field(extras, Notification.EXTRA_TEXT);
        if (Store.KAKAO.equals(pkg)) {
            String conversation = field(extras, Notification.EXTRA_CONVERSATION_TITLE);
            String roomName = conversation.isEmpty() ? title : conversation;
            if (!store.kakaoChannels().contains(roomName)) return 0;
            List<Notification.MessagingStyle.Message> messages = Notification.MessagingStyle.Message
                .getMessagesFromBundleArray(extras.getParcelableArray(Notification.EXTRA_MESSAGES));
            if (!messages.isEmpty()) {
                int added = 0;
                for (Notification.MessagingStyle.Message message : messages) {
                    if (message == null) continue;
                    String text = normalize(message.getText());
                    if (!CAMPAIGN.matcher(text).find()) continue;
                    long timestamp = message.getTimestamp();
                    String identity = pkg + "\nmessage\n" + roomName + "\n" + timestamp + "\n" + text;
                    if (importCandidate(store, sourceIndex, roomName, text,
                        timestamp > 0 ? timestamp : posted.getPostTime(), identity, "")) added++;
                }
                return added;
            }
        }
        String content = (title + "\n" + body).trim();
        String legacy = Store.digest(pkg + "\n" + content);
        String identity = pkg + "\nnotification\n" + posted.getKey() + "\n" + content;
        return importCandidate(store, sourceIndex, title, body, posted.getPostTime(), identity, legacy) ? 1 : 0;
    }

    private boolean importCandidate(Store store, int sourceIndex, String title, String body,
                                    long timestamp, String identity, String legacyFingerprint) {
        if (body.isEmpty() || PRIVATE.matcher(title).find() || PRIVATE.matcher(body).find()) return false;
        String content = title + "\n" + body;
        if (!CAMPAIGN.matcher(content).find()) return false;

        LocalDate reference = Instant.ofEpochMilli(timestamp).atZone(VisitParser.SEOUL).toLocalDate();
        VisitParser.Result result = VisitParser.parse(content, reference, false);
        Store.Item item = new Store.Item();
        item.source = Store.LABELS[sourceIndex];
        item.region = CaptureMetadata.region(body);
        item.title = item.region.isEmpty() ? result.title : CaptureMetadata.business(body, result.title);
        if (CaptureMetadata.channel(body) == CaptureMetadata.Channel.REELS) item.channel = "REELS";
        boolean kakao = Store.KAKAO.equals(Store.PACKAGES[sourceIndex]);
        CampaignPlatform platform = kakao ? CampaignPlatform.detect(body) : CampaignPlatform.lookup(Store.LABELS[sourceIndex]);
        item.platform = platform.name();
        item.fingerprint = Store.digest(identity);
        item.type = content.matches("(?s).*리뷰\\s*(마감|제출|등록).*") ? "리뷰 마감" : "방문 예정";
        item.date = result.date == null ? "" : result.date.toString();
        item.time = result.time == null ? "" : result.time.toString();
        item.note = "실기기 알림 후보입니다. 원래 알림에서 캠페인과 날짜를 확인하세요.";
        return store.draftNotification(item, legacyFingerprint) == item;
    }

    private String field(Bundle extras, String key) {
        return normalize(extras.getCharSequence(key));
    }

    private String normalize(CharSequence value) {
        return value == null || value.length() > 4000 ? "" : value.toString().trim();
    }
}
