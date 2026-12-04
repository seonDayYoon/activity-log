package kr.cheheom.calendar;

import java.text.Normalizer;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class MembershipCapture {
    private static final Pattern REGION = Pattern.compile(
        "(?:서울|경기|인천|부산|대구|광주|대전|울산|세종|강원|충북|충남|전북|전남|경북|경남|제주)"
        + "\\h+[가-힣]{2,10}(?:(?:시|군|구)\\h+[가-힣]{2,10})?");
    private static final Pattern STATION = Pattern.compile("^[^가-힣A-Za-z0-9]*([가-힣0-9]{2,12}역)[^가-힣A-Za-z0-9]*$");
    private static final Pattern DISCOUNT = Pattern.compile(
        "\\d+\\h*%\\h*할\\h*인|최대\\h*[\\d,]+\\h*원\\h*할\\h*인|이용\\h*금액\\h*[\\d,]+\\h*원");
    private static final Pattern RESERVATION = Pattern.compile("예\\h*약\\h*(여\\h*부|안\\h*내)\\h*[:：|]?\\h*(.*)");
    private static final Pattern RESERVATION_BODY = Pattern.compile(
        "예\\h*약\\h*(?:없\\h*이\\h*방\\h*문|후\\h*방\\h*문).*");
    private static final Pattern STATUS = Pattern.compile("예약\\h*(불\\h*필\\h*요|필\\h*수|필\\h*요)");
    private static final Pattern SECTION = Pattern.compile(
        "^(?:매장\\h*(?:소개|정보)|소개\\h*더보기|이용하기|리뷰\\h*(?:작성|등록)|영업\\h*시간)");

    final String region;
    final String business;
    final String note;
    final Reservation reservation;

    enum Reservation {
        UNKNOWN("미정"), REQUIRED("예약 필요"), NOT_REQUIRED("예약 불필요");

        final String label;
        Reservation(String label) { this.label = label; }

        static Reservation fromCode(String code) {
            for (Reservation value : values()) if (value.name().equals(code)) return value;
            return UNKNOWN;
        }
    }

    private MembershipCapture(String region, String business, String note, Reservation reservation) {
        this.region = region;
        this.business = business;
        this.note = note;
        this.reservation = reservation;
    }

    static MembershipCapture read(String text) {
        String[] lines = Normalizer.normalize(text, Normalizer.Form.NFKC).split("\\R");
        String region = "";
        String business = "";
        Set<String> details = new LinkedHashSet<>();
        Set<Reservation> badgeStatus = new LinkedHashSet<>();
        Set<Reservation> labeledStatus = new LinkedHashSet<>();
        boolean readingReservation = false;
        int reservationLines = 0;
        for (int index = 0; index < lines.length; index++) {
            String line = lines[index].trim();
            if (line.isEmpty()) continue;
            if (index < 12 && !readingReservation && !RESERVATION.matcher(line).find()) {
                collectStatus(line, badgeStatus);
            }
            if (DISCOUNT.matcher(line).find()) {
                details.add(line);
                if (business.isEmpty() && index > 0) {
                    int titleIndex = index - 1;
                    while (titleIndex >= 0 && lines[titleIndex].trim().isEmpty()) titleIndex--;
                    String title = titleIndex < 0 ? "" : lines[titleIndex].trim();
                    if (title.matches("[가-힣A-Za-z0-9][가-힣A-Za-z0-9\\h&'·-]{1,49}")) {
                        for (int previous = titleIndex - 1; previous >= Math.max(0, titleIndex - 4); previous--) {
                            Matcher location = REGION.matcher(lines[previous]);
                            Matcher station = STATION.matcher(lines[previous].trim());
                            if (location.find()) {
                                region = location.group();
                                business = title;
                                break;
                            } else if (station.matches()) {
                                region = station.group(1);
                                business = title;
                                break;
                            }
                        }
                    }
                }
            }
            Matcher reservation = RESERVATION.matcher(line);
            if (reservation.find()) {
                String value = reservation.group(2).trim();
                if ("여부".equals(reservation.group(1).replaceAll("\\h+", ""))) {
                    collectStatus(value, labeledStatus);
                    if (value.isEmpty() && index + 1 < lines.length
                        && STATUS.matcher(lines[index + 1].trim()).matches()) collectStatus(lines[index + 1], labeledStatus);
                    readingReservation = false;
                } else {
                    if (!value.isEmpty()) details.add("예약 안내 " + value);
                    readingReservation = true;
                }
                reservationLines = 0;
            } else if (!readingReservation && !business.isEmpty()) {
                Matcher body = RESERVATION_BODY.matcher(line);
                if (body.find()) {
                    details.add("예약 안내 " + body.group());
                    readingReservation = true;
                    reservationLines = 0;
                }
            } else if (readingReservation) {
                if (SECTION.matcher(line).find() || ++reservationLines > 4) readingReservation = false;
                else details.add(line);
            }
        }
        Set<Reservation> statuses = labeledStatus.isEmpty() ? badgeStatus : labeledStatus;
        Reservation status = statuses.size() == 1 ? statuses.iterator().next() : Reservation.UNKNOWN;
        return new MembershipCapture(region, business, String.join("\n", details), status);
    }

    private static void collectStatus(String text, Set<Reservation> statuses) {
        Matcher matcher = STATUS.matcher(text);
        while (matcher.find()) {
            statuses.add(matcher.group(1).startsWith("불") ? Reservation.NOT_REQUIRED : Reservation.REQUIRED);
        }
    }
}
