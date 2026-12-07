package kr.cheheom.calendar;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

final class BookingMessage {
    static final String NAME = "booking_name";
    static final String NICKNAME = "booking_nickname";
    static final String URL = "booking_url";
    static final String INQUIRY = "booking_inquiry";
    static final String DEFAULT_INQUIRY = "위 시간에 방문 가능한지 문의 드립니다. 감사합니다!";
    static final String SOLO_INQUIRY = "위 시간에 1인 방문 가능한지 문의 드립니다.";

    private static final DateTimeFormatter VISIT_DATE = DateTimeFormatter.ofPattern("uuuu년 M월 d일 (EEEE)", Locale.KOREAN);
    private static final DateTimeFormatter VISIT_TIME = DateTimeFormatter.ofPattern("a h시", Locale.KOREAN);

    private final String introduction;
    private final String visit;
    private final String party;
    private final boolean solo;

    BookingMessage(CampaignPlatform platform, String platformName, LocalDateTime dateTime, int people,
                   String name, String nickname) {
        String sender = name.isEmpty() ? nickname : nickname.isEmpty() ? name : name + "(" + nickname + ")";
        String prefix = platformName.isEmpty() ? "" : platformName + " ";
        if (platform == CampaignPlatform.SUPERMEMBERS) {
            introduction = prefix + (sender.isEmpty() ? "" : sender + "입니다. ") + "예약 문의드립니다.";
        } else {
            introduction = prefix + (sender.isEmpty() ? "체험단에 선정되어 예약 문의드립니다."
                : "체험단에 선정된 " + sender + "입니다.");
        }
        visit = "방문 일시 : " + visitLabel(dateTime);
        party = "방문인원 : " + people + "명";
        solo = people == 1;
    }

    static LocalDateTime halfHour(LocalDateTime date) {
        return date.withMinute(date.getMinute() < 30 ? 0 : 30).withSecond(0).withNano(0);
    }

    private String closing(String inquiry) {
        return solo ? SOLO_INQUIRY : inquiry.isBlank() ? DEFAULT_INQUIRY : inquiry.strip();
    }

    static String visitLabel(LocalDateTime dateTime) {
        return dateTime.format(VISIT_DATE) + " / " + dateTime.format(VISIT_TIME)
            + (dateTime.getMinute() == 0 ? "" : " " + dateTime.getMinute() + "분");
    }

    String format(String url, String inquiry) {
        return "안녕하세요.\n" + introduction + "\n\n업체명: \n" + visit + "\n" + party + "\n\n"
            + closing(inquiry)
            + (url.isEmpty() ? "" : "\n참고 URL: " + url);
    }

    String updateDraft(String draft, BookingMessage previous, String inquiry) {
        return replaceLine(replaceLine(replaceLine(replaceLine(draft, previous.introduction, introduction),
            previous.visit, visit), previous.party, party), previous.closing(inquiry), closing(inquiry));
    }

    private static String replaceLine(String draft, String previous, String replacement) {
        if (previous.equals(replacement)) return draft;
        String padded = "\n" + draft + "\n";
        int index = padded.indexOf("\n" + previous + "\n");
        if (index < 0) return draft;
        return draft.substring(0, index) + replacement + draft.substring(index + previous.length());
    }
}
