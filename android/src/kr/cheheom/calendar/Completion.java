package kr.cheheom.calendar;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

final class Completion {
    final String platform;
    final String title;
    final LocalDate deadline;
    final LocalDate completedOn;
    final int recordIndex;
    final String fulfillment;
    final String itemId;
    final String fulfillmentCode;
    static final String[] METHODS = {"방문", "테이크아웃", "배송", "재택", "미기록"};

    Completion(String platform, String title, LocalDate deadline, LocalDate completedOn) {
        this(platform, title, deadline, completedOn, -1, "");
    }

    Completion(String platform, String title, LocalDate deadline, LocalDate completedOn,
               int recordIndex, String fulfillmentCode) {
        this(platform, title, deadline, completedOn, recordIndex, fulfillmentCode, "");
    }

    Completion(String platform, String title, LocalDate deadline, LocalDate completedOn,
               int recordIndex, String fulfillmentCode, String itemId) {
        this.platform = platform;
        this.title = title;
        this.deadline = deadline;
        this.completedOn = completedOn;
        this.recordIndex = recordIndex;
        this.itemId = itemId;
        this.fulfillmentCode = fulfillmentCode;
        String method = "미기록";
        for (Store.Fulfillment mode : Store.Fulfillment.values()) {
            if (mode.name().equals(fulfillmentCode)) method = mode.label;
        }
        this.fulfillment = method;
    }

    static boolean inMonth(LocalDate completedOn, YearMonth requested) {
        return YearMonth.from(completedOn).equals(requested);
    }

    static boolean inPeriod(LocalDate date, YearMonth period, boolean annual) {
        return annual ? date.getYear() == period.getYear() : inMonth(date, period);
    }

    static String periodLabel(YearMonth period, boolean annual) {
        return period.getYear() + "년" + (annual ? "" : " " + period.getMonthValue() + "월");
    }

    static String[] countByMethod(List<Completion> rows) {
        String[] counts = new String[METHODS.length];
        for (int i = 0; i < METHODS.length; i++) {
            String method = METHODS[i];
            counts[i] = Long.toString(rows.stream().filter(row -> method.equals(row.fulfillment)).count());
        }
        return counts;
    }

    static String summary(List<Completion> rows) {
        String[] counts = countByMethod(rows);
        StringBuilder summary = new StringBuilder();
        for (int i = 0; i < METHODS.length; i++) {
            if (i > 0) summary.append("  ·  ");
            summary.append(METHODS[i]).append(" ").append(counts[i]).append("건");
        }
        return summary.toString();
    }

    String[] columns(int number) {
        return new String[]{Integer.toString(number), fulfillment, platform, title, deadline.toString(), completedOn.toString()};
    }
}
