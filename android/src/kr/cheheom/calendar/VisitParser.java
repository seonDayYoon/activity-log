package kr.cheheom.calendar;

import java.time.*;
import java.util.*;
import java.util.regex.*;
import java.text.Normalizer;
import java.time.temporal.TemporalAdjusters;

final class VisitParser {
    static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final Pattern DATE = Pattern.compile(
        "(?<!\\d)(?:(\\d{4})\\s*(?:년\\s*|[./-]\\s*))?(\\d{1,2})\\s*(?:월\\s*|[./-]\\s*)(\\d{1,2})(?:\\s*일)?(?!\\d)");
    private static final Pattern TIME = Pattern.compile(
        "(?<![\\d:])(?:(오전|오후|아침|저녁|밤|새벽)\\s*)?(\\d{1,2})\\s*(?:시(?:\\s*(?:(\\d{1,2})\\s*분|반))?|:\\s*(\\d{2}))(?![\\d:])");
    private static final Pattern UNCERTAIN = Pattern.compile(
        "가능\\s*(?:할|한가|한지)|될까요|어떨까요|또는|혹은|\\d\\s*(?:시|일)\\s*이나|바꿀|변경|취소|못\\s*갈|못\\s*가|~|〜|～");
    private static final Pattern ALTERNATIVE_OR_CHANGE = Pattern.compile(
        "또는|혹은|\\d\\s*(?:시|일)\\s*이나|바꿀|변경|취소|못\\s*갈|못\\s*가|~|〜|～");
    private static final Pattern RELATIVE = Pattern.compile("오늘|내일|모레|다음\\s*주|이번\\s*주");
    private static final Pattern NEXT_WEEKDAY = Pattern.compile("다음\\h*주\\h*([월화수목금토일])\\h*요일");
    private static final Pattern DAY_ONLY = Pattern.compile("(?<![\\d월])([0-9]{1,2})\\s*일(?!\\s*(?:이내|후|전|동안|간))");
    private static final Pattern WEEKDAY = Pattern.compile(
        "(?:일|\\d)\\s*(?:\\(\\s*([월화수목금토일])(?:요일)?\\s*\\)|([월화수목금토일])요일)");
    private static final Pattern OTHER_SCHEDULE = Pattern.compile(
        "(?:리뷰\\s*(?:제출|등록|마감)|제출\\s*기한|신청\\s*마감|모집\\s*(?:마감|기간)|방문\\s*가능\\s*기간)");
    private static final Pattern VISIT_FIELD = Pattern.compile(
        "(?m)(?:^\\h*(?:[-•*]\\h*)?|\\h+)(?:방문\\h*(?:일시|날짜|일자|일정|일|시간)|예약\\h*(?:일시|날짜|일자|일정|일|시간)|일시|날짜|일자|시간)\\h*[:：]\\h*");
    private static final Pattern PLACE_FIELD = Pattern.compile(
        "(?m)(?:^\\h*(?:[-•*]\\h*)?|\\h+)(방문\\h*장소|예약\\h*장소|업체(?:명)?|매장(?:명)?|가게(?:명)?|상호(?:명)?|주소|장소)\\h*[:：]\\h*");
    private static final Pattern NEXT_FIELD = Pattern.compile(
        "\\h+(?=(?:(?:(?:방문|예약)\\h*)?(?:일시|날짜|일자|일정|일|시간|장소)|"
        + "업체(?:명)?|매장(?:명)?|가게(?:명)?|상호(?:명)?|주소|연락처|리뷰\\h*(?:제출|등록|마감))\\h*[:：])");
    private static final Pattern AFTER_TIME_PLACE = Pattern.compile(
        "^\\h*(?:에\\h+|,\\h*|\\h+)([가-힣A-Za-z][가-힣A-Za-z0-9&'· -]{1,39}?)"
        + "(?:으로|에|에서)\\h*(?:방문|갈게요|가겠습니다)(?:\\b|[가-힣])");
    private static final Pattern ADDRESS = Pattern.compile(
        "(?m)^\\h*((?:서울|부산|대구|인천|광주|대전|울산|세종|경기|강원|충북|충남|전북|전남|경북|경남|제주)[가-힣]*\\h+[가-힣]+[시군구]\\h+[^\\n]{1,70}?(?:로|길)\\h*\\d{1,5}(?:-\\d{1,5})?)(?=\\h|$|[,.(])");
    private static final Pattern BRANCH = Pattern.compile(
        "(?m)(?:^|[\\s,])([가-힣A-Za-z0-9][가-힣A-Za-z0-9&'·-]*(?:\\s+[가-힣A-Za-z0-9&'·-]+){0,2}\\s+[가-힣A-Za-z0-9]+점)\\s*(?:으로|에서|에|[,，]|\\n|$)");
    private static final Pattern PHONE_OR_LINK = Pattern.compile("(?:https?://|\\b\\d{2,3}[- ]\\d{3,4}[- ]\\d{4}\\b)");
    private static final Pattern DEADLINE = Pattern.compile(
        "(?m)^\\h*[•*\\-]?\\h*(?:(리\\h*뷰\\h*(?:기간|(?:등\\h*록|작\\h*성|제\\h*출)\\h*(?:기간|마감(?:일)?|기한|일정)?)(?![가-힣])"
        + "|콘텐츠\\h*등록\\h*기간|체험기\\h*(?:등록\\h*)?기간)"
        + "|캠페인\\h*마감(?:일)?|리뷰\\h*(?:마감(?:일)?|제출\\h*(?:마감(?:일)?|기한|기간)))"
        + "\\h*[:：]?\\h*(?:\\n\\h*)?([^\\n]+(?:\\n\\h*[-~〜–—]\\h*[^\\n]+)?)");
    private static final Pattern RANGE_SEPARATOR = Pattern.compile(
        "\\s*\\.?\\s*(?:\\([월화수목금토일](?:요일)?\\)\\s*)?[-~〜–—]\\s*");
    private static final String CAMPAIGN_NAME =
        "(?:\\h*(?:에서|의|로))?(?:\\h*[:：-]\\h*|\\h+)"
        + "([가-힣A-Za-z0-9][가-힣A-Za-z0-9&'·-]*(?:\\h+[가-힣A-Za-z0-9&'·-]+){0,5}?)"
        + "(?=\\h+체험단(?:에|으로|입니다|\\h|$)|\\h+(?:당첨|선정|예약|방문|다음\\h*주|이번\\h*주|오늘|내일|모레|\\d{1,4}[./월일 -])|\\h*(?:[,!.?]|$))";

    static final class Result {
        final LocalDate date;
        final LocalTime time;
        final String note;
        final String place;
        final String title;
        CampaignPlatform platform = CampaignPlatform.NONE;
        Result(LocalDate date, LocalTime time, String note, String place, String title) {
            this.date = date;
            this.time = time;
            this.note = note;
            this.place = place;
            this.title = title;
        }
    }

    static Result parse(String message, LocalDate reference, boolean sentText) {
        Result result = parseSchedule(message, reference, sentText);
        result.platform = CampaignPlatform.detect(message);
        return result;
    }

    static LocalDate captureDeadline(String text, LocalDate reference) {
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFKC).replace("\r\n", "\n").replace('\r', '\n')
            .replace('−', '-')
            .replaceAll("(?m)^(\\h*리뷰)\\h*\\n\\h*기간", "$1 기간")
            .replaceAll("([-~〜–—])\\h*\\n\\h*(?=\\d)", "$1 ")
            .replaceAll("(?<![\\d./-])(\\d{2})([./-])(\\d{1,2})\\2(\\d{1,2})(?!\\d|[./-]\\d)", "20$1$2$3$2$4");
        Matcher labels = DEADLINE.matcher(normalized);
        LocalDate deadline = null;
        LocalDate reviewPeriodEnd = null;
        boolean hasReviewPeriod = false;
        boolean invalidReviewPeriod = false;
        boolean invalidOtherDeadline = false;
        while (labels.find()) {
            String periodLabel = labels.group(1);
            boolean reviewPeriod = periodLabel != null && periodLabel.replaceAll("\\h+", "").equals("리뷰기간");
            String field = labels.group(2);
            LocalDate candidate = null;
            if (!OTHER_SCHEDULE.matcher(field).find() && DATE.matcher(field).find()) {
                if (periodLabel != null) candidate = rangeEnd(field, reference);
                if (candidate == null && (periodLabel == null
                    || !periodLabel.replaceAll("\\h+", "").endsWith("기간"))) {
                    candidate = parseSchedule(field, reference, true).date;
                }
            }
            if (reviewPeriod) {
                hasReviewPeriod = true;
                invalidReviewPeriod |= candidate == null || (reviewPeriodEnd != null && !reviewPeriodEnd.equals(candidate));
                reviewPeriodEnd = candidate;
            } else {
                invalidOtherDeadline |= candidate == null || (deadline != null && !deadline.equals(candidate));
                deadline = candidate;
            }
        }
        if (hasReviewPeriod) return invalidReviewPeriod ? null : reviewPeriodEnd;
        return invalidOtherDeadline ? null : deadline;
    }

    private static LocalDate rangeEnd(String field, LocalDate reference) {
        Matcher dates = DATE.matcher(field);
        if (!dates.find()) return null;
        String startText = dates.group();
        int startEnd = dates.end();
        if (!dates.find()) return null;
        String separator = field.substring(startEnd, dates.start());
        if (!RANGE_SEPARATOR.matcher(separator).matches()
            && !(separator.matches("\\.?\\h+") && field.substring(dates.end()).matches("\\.?\\h*"))) return null;
        String endText = dates.group();
        if (dates.find()) return null;
        LocalDate start = parseSchedule(startText, reference, true).date;
        if (start == null) return null;
        LocalDate end = parseSchedule(endText, start, true).date;
        return end != null && !end.isBefore(start) ? end : null;
    }

    private static Result parseSchedule(String message, LocalDate reference, boolean sentText) {
        message = Normalizer.normalize(message, Normalizer.Form.NFKC).replace("\r\n", "\n").replace('\r', '\n')
            .replaceAll("(?<!\\d)(20\\d{2})(\\d{2})(\\d{2})(?!\\d)", "$1-$2-$3");
        String place = "";
        String title = "";
        Matcher places = PLACE_FIELD.matcher(message);
        Set<String> locations = new LinkedHashSet<>();
        Set<String> names = new LinkedHashSet<>();
        while (places.find()) {
            String label = places.group(1);
            String value = fieldValue(message, places.end());
            if (value.isEmpty() || value.length() > 100 || PHONE_OR_LINK.matcher(value).find()) continue;
            if (label.startsWith("업체") || label.startsWith("매장") || label.startsWith("가게")
                || label.startsWith("상호")) names.add(value);
            else locations.add(value);
        }
        if (sentText && names.isEmpty()) {
            for (CampaignPlatform platform : CampaignPlatform.values()) {
                if (platform.pattern.isEmpty()) continue;
                Matcher campaigns = Pattern.compile(platform.pattern + CAMPAIGN_NAME, Pattern.MULTILINE)
                    .matcher(message.replace("\\n", "\n"));
                while (campaigns.find()) {
                    String candidate = campaigns.group(1).trim();
                    if (!candidate.matches("^(?:체험단|당첨|선정|방문|예약|신청|리뷰|오늘|내일)(?:.*)$")
                        && !candidate.matches("^\\d+.*")) names.add(candidate);
                }
            }
        }
        if (names.size() == 1) title = names.iterator().next();
        if (locations.isEmpty() && sentText) {
            Matcher addresses = ADDRESS.matcher(message);
            while (addresses.find()) locations.add(addresses.group(1));
        }
        if (locations.size() == 1) place = locations.iterator().next();
        if (locations.isEmpty()) place = title;
        if (place.isEmpty() && locations.isEmpty() && names.isEmpty() && sentText) {
            Matcher branches = BRANCH.matcher(message);
            if (branches.find()) {
                String candidate = branches.group(1);
                if (!branches.find() && !candidate.matches(".*(?:방문|예정|합니다|시 |일 |에 |제가 |안녕하세요).*")) {
                    place = candidate;
                }
            }
        }
        String schedule = sentText ? visitText(message) : message;
        Matcher dates = DATE.matcher(schedule);
        LocalDate date = null;
        int count = 0;
        while (dates.find()) {
            count++;
            try {
                int month = Integer.parseInt(dates.group(2));
                int day = Integer.parseInt(dates.group(3));
                if (dates.group(1) != null) {
                    date = LocalDate.of(Integer.parseInt(dates.group(1)), month, day);
                } else {
                    date = null;
                    for (int year = reference.getYear(); year <= reference.getYear() + 1; year++) {
                        if (!YearMonth.of(year, month).isValidDay(day)) continue;
                        LocalDate candidate = LocalDate.of(year, month, day);
                        if (!candidate.isBefore(reference) && !candidate.isAfter(reference.plusDays(90))) {
                            date = candidate;
                            break;
                        }
                    }
                    if (sentText && date == null) {
                        int year = reference.getYear();
                        if (YearMonth.of(year, month).isValidDay(day)) {
                            LocalDate candidate = LocalDate.of(year, month, day);
                            if (candidate.isBefore(reference)) date = candidate;
                        }
                    }
                }
            } catch (DateTimeException invalid) {
                date = null;
            }
        }

        if (count == 0 && sentText) {
            Matcher day = DAY_ONLY.matcher(schedule);
            if (day.find()) {
                count++;
                int dayNumber = Integer.parseInt(day.group(1));
                YearMonth current = YearMonth.from(reference);
                for (int offset = 0; offset <= 1; offset++) {
                    YearMonth month = current.plusMonths(offset);
                    if (!month.isValidDay(dayNumber)) continue;
                    LocalDate candidate = month.atDay(dayNumber);
                    if (!candidate.isBefore(reference) && !candidate.isAfter(reference.plusDays(31))) {
                        date = candidate;
                        break;
                    }
                }
                if (day.find()) count++;
            }
        }

        Matcher times = TIME.matcher(schedule);
        LocalTime time = null;
        int timeCount = 0;
        while (times.find()) {
            timeCount++;
            int hour = Integer.parseInt(times.group(2));
            String period = times.group(1);
            String minutes = times.group(3) != null ? times.group(3) : times.group(4);
            int minute = minutes == null ? (times.group().endsWith("반") ? 30 : 0)
                                         : Integer.parseInt(minutes);
            boolean valid = minute < 60 && (period == null ? hour < 24 : hour >= 1 && hour <= 12);
            if (valid && period != null) {
                boolean pm = "오후".equals(period) || "저녁".equals(period) || "밤".equals(period);
                if ("밤".equals(period) && hour == 12) valid = false;
                hour = hour % 12 + (pm ? 12 : 0);
            }
            time = valid ? LocalTime.of(hour, minute) : null;
            if (period == null && hour >= 1 && hour <= 12 && times.group().contains("시")) time = null;
            if (sentText && place.isEmpty() && locations.isEmpty() && timeCount == 1) {
                Matcher candidate = AFTER_TIME_PLACE.matcher(schedule.substring(times.end()));
                if (candidate.find()) place = candidate.group(1).trim();
            }
        }
        if (sentText && title.isEmpty() && names.isEmpty() && !place.isEmpty()
            && !place.matches(".*(?:시|군|구)\\h+.*\\d.*") && !Character.isDigit(place.charAt(place.length() - 1))) {
            title = place;
        }
        boolean inquiry = UNCERTAIN.matcher(schedule).find();
        if (count > 1 || timeCount > 1 || (sentText ? ALTERNATIVE_OR_CHANGE.matcher(schedule).find() : inquiry)) {
            return new Result(null, null, "후보가 여러 개이거나 변경·문의 문구가 있습니다. 날짜와 시간을 직접 확인하세요.", place, title);
        }
        Matcher nextWeek = NEXT_WEEKDAY.matcher(schedule);
        if (sentText && nextWeek.find()) {
            int weekday = "월화수목금토일".indexOf(nextWeek.group(1));
            LocalDate next = reference.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                .plusWeeks(1).plusDays(weekday);
            if (nextWeek.find()) return new Result(null, time, "다음 주 요일 후보가 여러 개입니다. 날짜를 확인하세요.", place, title);
            String note = date != null && !next.equals(date)
                ? "오늘 기준 다음 주 요일로 계산했습니다. 문자에 적힌 일자와 다르니 확인하세요."
                : "오늘 기준 다음 주 요일로 계산했습니다. 방문일을 확인하세요.";
            return new Result(next, time, note, place, title);
        }
        if (RELATIVE.matcher(schedule).find()) {
            String note = sentText
                ? "문자 발송일 기준으로 실제 방문일을 선택하세요."
                : "알림 내용을 확인해 날짜를 선택하세요.";
            if (sentText && count > 0) note = "‘다음 주’ 같은 표현과 일자가 함께 있습니다. 실제 방문일을 확인해 선택하세요.";
            return new Result(null, time, note, place, title);
        }
        Matcher weekday = WEEKDAY.matcher(schedule);
        if (date != null && weekday.find()) {
            String korean = weekday.group(1) != null ? weekday.group(1) : weekday.group(2);
            if ("월화수목금토일".indexOf(korean) + 1 != date.getDayOfWeek().getValue()) {
                return new Result(null, time, "날짜와 요일이 일치하지 않습니다. 실제 방문일을 선택하세요.", place, title);
            }
        }
        if (date == null) return new Result(null, time, "", place, title);
        if (timeCount > 0 && time == null) {
            return new Result(date, null, "시간을 확인해 선택하세요. 시간이 없으면 날짜만 저장할 수 있습니다.", place, title);
        }
        if (sentText && inquiry) {
            return new Result(date, time, "예약을 문의한 일정입니다. 방문 희망 일시를 확인하세요.", place, title);
        }
        return new Result(date, time, "본문에서 추출한 날짜·시간·장소 후보를 확인하세요.", place, title);
    }

    private static String visitText(String message) {
        StringBuilder fields = new StringBuilder();
        Matcher labeled = VISIT_FIELD.matcher(message);
        while (labeled.find()) fields.append(OTHER_SCHEDULE.split(fieldValue(message, labeled.end()), 2)[0]).append('\n');
        if (fields.length() > 0) return fields.toString();
        StringBuilder remaining = new StringBuilder();
        for (String line : message.split("\n")) {
            if (PLACE_FIELD.matcher(line).lookingAt()) continue;
            remaining.append(OTHER_SCHEDULE.split(line, 2)[0]).append('\n');
        }
        return remaining.toString();
    }

    private static String fieldValue(String message, int start) {
        int lineEnd = message.indexOf('\n', start);
        String line = message.substring(start, lineEnd == -1 ? message.length() : lineEnd);
        Matcher next = NEXT_FIELD.matcher(line);
        return (next.find() ? line.substring(0, next.start()) : line).trim();
    }
}
