package kr.cheheom.calendar;

import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

final class CaptureText {
    static final int MAX_LENGTH = 32000;
    private static final Pattern STATUS = Pattern.compile(
        "^\\d{1,2}:\\d{2}(?:\\h+(?:[0-9%]+|[45]G|LTE|Wi-?Fi|[A-Z]))*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern STATUS_PREFIX = Pattern.compile("^\\d{1,2}:\\d{2}(?!\\d).*");
    private static final Pattern CAMPAIGN_CONTEXT = Pattern.compile("예약|방문|마감|리뷰|제공|업체|매장");
    private static final Pattern NAVIGATION = Pattern.compile(
        "^(?:홈|검색|마이페이지|고객센터|리워드|PASS|신청하기|이용하기|캘린더보기|일정담기|소개더보기)"
        + "(?:(?:[|·•])?(?:홈|검색|마이페이지|고객센터|리워드|PASS))*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern CALENDAR_UI = Pattern.compile(
        "^(?:[일월화수목금토]{5,7}|(?:\\d{1,2}일?\\s+){3,}\\d{1,2}일?)$");
    private static final Pattern ACTION_UI = Pattern.compile("^(?:신청하기|이용하기|캘린더보기|일정담기|소개더보기)$");

    static final class Line {
        final String text;
        final float top;
        final float bottom;
        Line(String text, float top, float bottom) {
            this.text = text;
            this.top = top;
            this.bottom = bottom;
        }
    }

    static String focus(String raw, List<Line> lines) {
        Set<String> edgeNoise = new HashSet<>();
        Set<String> bodyLines = new HashSet<>();
        for (Line line : lines) {
            String text = line.text.trim();
            String compact = text.replaceAll("\\s+", "");
            if ((line.top < 0.07f && STATUS.matcher(text).matches())
                || (line.bottom < 0.045f && STATUS_PREFIX.matcher(text).matches()
                    && !CAMPAIGN_CONTEXT.matcher(text).find())
                || (line.bottom > 0.88f && NAVIGATION.matcher(compact).matches())) {
                edgeNoise.add(text);
            } else {
                bodyLines.add(text);
            }
        }
        edgeNoise.removeAll(bodyLines);
        StringBuilder result = new StringBuilder();
        String[] originals = raw.split("\\R");
        for (int index = 0; index < originals.length; index++) {
            String text = originals[index].trim();
            String compact = text.replaceAll("\\s+", "");
            if (text.isEmpty() || edgeNoise.contains(text)
                || ACTION_UI.matcher(compact).matches()
                || (index >= originals.length - 5 && NAVIGATION.matcher(compact).matches() && !bodyLines.contains(text))
                || CALENDAR_UI.matcher(text).matches() || CALENDAR_UI.matcher(compact).matches()) continue;
            if (result.length() > 0) result.append('\n');
            result.append(text);
        }
        String filtered = result.toString();
        if (filtered.isEmpty()) return filtered;
        CampaignPlatform platform = CaptureMetadata.platform(raw, CampaignPlatform.NONE);
        if (platform != CampaignPlatform.NONE
            && CaptureMetadata.platform(filtered, CampaignPlatform.NONE) == CampaignPlatform.NONE) {
            return filtered + "\n캠페인 플랫폼: " + platform.label;
        }
        return filtered;
    }

    static String forReview(String text) {
        return text.replaceAll("[\\p{P}\\p{S}&&[^\\[\\]()\"',!./\\-［］（）＂＇，！．／－]]", "");
    }

    static String withOriginalMarkers(String original, String edited) {
        if (forReview(original).equals(edited)) return original;
        Map<String, String> originalLines = new HashMap<>();
        for (String line : original.split("\\R", -1)) {
            String visible = forReview(line);
            if (!visible.trim().isEmpty()) {
                originalLines.merge(visible, line, (first, second) -> first.equals(second) ? first : visible);
            }
        }
        String[] lines = edited.split("\\n", -1);
        for (int index = 0; index < lines.length; index++) {
            lines[index] = originalLines.getOrDefault(lines[index], lines[index]);
        }
        return String.join("\n", lines);
    }

    static String append(String previous, String next) {
        previous = previous.trim();
        next = next.trim();
        if (previous.isEmpty() || next.isEmpty()) return previous.isEmpty() ? next : previous;
        String[] before = previous.split("\\R");
        String[] after = next.split("\\R");
        int shared = Math.min(2, Math.min(before.length, after.length));
        while (shared > 0) {
            boolean same = true;
            for (int line = 0; line < shared; line++) {
                String left = before[before.length - shared + line].trim().replaceAll("\\h+", " ");
                String right = after[line].trim().replaceAll("\\h+", " ");
                if (left.isEmpty() || !left.equals(right)) same = false;
            }
            if (same) break;
            shared--;
        }
        if (shared == after.length) return previous;
        StringBuilder combined = new StringBuilder(previous);
        for (int line = shared; line < after.length; line++) combined.append('\n').append(after[line]);
        return combined.toString();
    }
}
