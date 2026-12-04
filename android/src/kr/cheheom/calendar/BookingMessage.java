package kr.cheheom.calendar;

import java.time.ZonedDateTime;
import java.util.Locale;

final class BookingMessage {
    static final String NAME = "booking_name";
    static final String NICKNAME = "booking_nickname";
    static final String URL = "booking_url";

    static String format(CampaignPlatform platform, ZonedDateTime instant) {
        return format(platform, instant, "", "", "");
    }

    static String format(CampaignPlatform platform, ZonedDateTime instant, String name, String nickname, String url) {
        ZonedDateTime now = instant.withZoneSameInstant(VisitParser.SEOUL);
        int hour = now.getHour();
        int hour12 = (hour + 11) % 12 + 1;
        String dateTime = String.format(Locale.KOREA, "%d년 %d월 %d일 %s %d시%s",
            now.getYear(), now.getMonthValue(), now.getDayOfMonth(), hour < 12 ? "오전" : "오후",
            hour12, now.getMinute() < 30 ? "" : " 30분");
        String sender = name.isEmpty() ? nickname : nickname.isEmpty() ? name : name + "(" + nickname + ")";
        String intro = sender.isEmpty() ? "체험단에 선정되어 예약 문의드립니다."
            : "체험단에 선정된 " + sender + "입니다.";
        return "안녕하세요! " + platform.label + " " + intro + "\n\n"
            + "업체명: \n방문일시: " + dateTime + "\n\n위 시간에 방문 가능한가요? 감사합니다!"
            + (url.isEmpty() ? "" : "\n참고 URL: " + url);
    }
}
