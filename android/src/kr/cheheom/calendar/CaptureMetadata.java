package kr.cheheom.calendar;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

final class CaptureMetadata {
    private static final String TAG_OPEN = "[\\[【(]\\h*";
    private static final String TAG_CLOSE = "\\h*[\\]】)]";
    private static final String REGION_NAME = "(?:서울|경기|인천|부산|대구|광주|대전|울산|세종|강원|충북|충남|전북|전남|경북|경남|제주|용인|수원|성남|고양|화성|부천|안양|안산|파주|김포|평택"
        + "|강릉|춘천|원주|속초|청주|천안|아산|전주|군산|여수|순천|목포|포항|경주|창원|김해|진주|거제|서귀포|강남|홍대|잠실|성수|신림)[가-힣\\h/·]{0,16}"
        + "|[가-힣]{2,12}(?:시|군|구|읍|면|동)";
    private static final String REGION_TAG = TAG_OPEN + "(?:" + REGION_NAME + ")" + TAG_CLOSE;
    private static final Pattern REGION = Pattern.compile(TAG_OPEN + "(" + REGION_NAME + ")" + TAG_CLOSE);
    private static final String HOME_TAG = TAG_OPEN + "재\\h*택" + TAG_CLOSE;
    private static final Pattern REGION_TITLE = Pattern.compile(
        "(?m)^\\h*(?:" + REGION_TAG + "\\h*|" + HOME_TAG + "\\h*(?:\\n\\h*)?)([^\\n]{1,100})");
    private static final Pattern CHANNEL_FIELD = Pattern.compile(
        "(?m)^\\h*(?:캠페인\\h*채널|콘텐츠\\h*(?:형식|유형|채널)|리뷰\\h*채널|매체|채널)\\h*[:：]\\h*([^\\n]+)");
    private static final String INSTAGRAM = "인\\h*스\\h*타(?:\\h*그\\h*램)?|\\binstagram\\b";
    private static final String REELS = "릴\\h*스|\\breels\\b|" + INSTAGRAM;
    private static final String BLOG = "블\\h*로\\h*그|\\bblog\\b";
    private static final String CLIP = "클\\h*립|\\bclip\\b";
    private static final String REELS_TAG = TAG_OPEN + "(?:" + REELS + ")" + TAG_CLOSE;
    private static final String TITLE_GAP = "\\h*(?:\\n\\h*)?";
    private static final Pattern TITLE_TAGS = Pattern.compile(
        "^\\h*(?:" + HOME_TAG + TITLE_GAP + "(?:" + REELS_TAG + TITLE_GAP + ")*"
        + "|(?:" + REGION_TAG + TITLE_GAP + ")?(?:" + REELS_TAG + TITLE_GAP + ")+)",
        Pattern.CASE_INSENSITIVE);
    private static final Pattern REELS_TITLE = Pattern.compile(
        "(?m)^\\h*(?:" + TAG_OPEN + "[가-힣][가-힣\\h/·0-9-]{0,24}" + TAG_CLOSE + TITLE_GAP + ")?"
        + "(?:" + REELS_TAG + TITLE_GAP + ")+([^\\n]{1,100})", Pattern.CASE_INSENSITIVE);
    private static final Pattern POSTER_BRAND = Pattern.compile(
        "(?m)^\\h*([A-Z]{3,14})(?:\\h+|\\h*\\n\\h*(?:\\n\\h*)?)([A-Z]{3,14})\\h*$");
    private static final Pattern OFFER = Pattern.compile(
        "^\\h*[•●▪*#-]?\\h*(?:\\[\\h*)?(?:체험\\h*)?제\\h*공\\h*(?:서\\h*비\\h*스\\h*/\\h*물\\h*품|내\\h*역|물\\h*품|사\\h*항|내\\h*용|상\\h*품)"
        + "\\h*\\]?(?:\\h*[:：|｜-]\\h*|\\h+|$)(.*)$");
    private static final Pattern OFFER_END = Pattern.compile(
        "^(?:캠페인|신청|모집|선정|리뷰|콘텐츠|가이드|방문\\h*(?:및|안내|기간|예약)|주\\h*의|키워드|플레이스|참고|고객센터|NOTICE)"
        + "|^[^:：]{1,18}[:：]", Pattern.CASE_INSENSITIVE);

    enum Channel {
        NONE("미정", ""),
        BLOG("블로그", CaptureMetadata.BLOG),
        CLIP("클립", CaptureMetadata.CLIP),
        BLOG_CLIP("블로그+클립", "(?:" + CaptureMetadata.BLOG + ")\\h*\\+\\h*(?:" + CaptureMetadata.CLIP + ")"),
        REELS("릴스", CaptureMetadata.REELS),
        YOUTUBE("유튜브", "유\\h*튜\\h*브|\\byoutube\\b");

        final String label;
        final Pattern pattern;

        Channel(String label, String pattern) {
            this.label = label;
            this.pattern = pattern.isEmpty() ? null : Pattern.compile(pattern, Pattern.CASE_INSENSITIVE);
        }

        static Channel fromCode(String code) {
            if ("INSTAGRAM".equals(code)) return REELS;
            for (Channel channel : values()) if (channel.name().equals(code)) return channel;
            return NONE;
        }
    }

    static String business(String text, String fallback) {
        String normalized = normalize(text);
        String reelsBusiness = headingBusiness(REELS_TITLE.matcher(normalized), "");
        return reelsBusiness.isEmpty()
            ? headingBusiness(REGION_TITLE.matcher(normalized), cleanBusinessName(fallback)) : reelsBusiness;
    }

    static String cleanBusinessName(String name) {
        Matcher prefix = TITLE_TAGS.matcher(normalize(name));
        return prefix.find() ? prefix.replaceFirst("").trim() : name.trim();
    }

    static String region(String text) {
        Matcher tags = REGION.matcher(normalize(text));
        Set<String> names = new LinkedHashSet<>();
        while (tags.find()) names.add(tags.group(1).trim());
        return names.size() == 1 ? names.iterator().next() : "";
    }

    static String offer(String text, CampaignPlatform platform) {
        String[] lines = normalize(text).split("\\n");
        Set<String> offers = new LinkedHashSet<>();
        for (int index = 0; index < lines.length; index++) {
            Matcher heading = OFFER.matcher(lines[index]);
            if (!heading.matches()) continue;
            String details = heading.group(1).trim();
            if (details.startsWith("에 대한") || details.startsWith("을 확인")) continue;
            if (!details.isEmpty() && !OFFER_END.matcher(details).find()) offers.add(details);
            for (int next = index + 1; next < Math.min(index + 5, lines.length); next++) {
                String line = lines[next].trim().replaceFirst("^[•●▪*#-]\\h*", "");
                if (line.isEmpty() || OFFER.matcher(line).matches() || OFFER_END.matcher(line).find()) break;
                offers.add(line);
            }
        }
        if (offers.isEmpty() && platform == CampaignPlatform.GANGNAM) {
            for (int index = 0; index + 1 < lines.length; index++) {
                if (!isBusinessHeading(lines[index])) continue;
                String details = lines[index + 1].trim();
                if (details.isEmpty() && index + 2 < lines.length) details = lines[index + 2].trim();
                if (details.length() <= 200 && !OFFER_END.matcher(details).find()
                    && details.matches(".*(?:체험권|식사권|이용권|제공|상당|\\d[\\d,]*\\h*원).*")) offers.add(details);
            }
        }
        String result = String.join("\n", offers);
        return result.length() <= 2000 ? result : result.substring(0, 2000).trim();
    }

    private static String headingBusiness(Matcher titles, String fallback) {
        Set<String> candidates = new LinkedHashSet<>();
        while (titles.find()) {
            String title = cleanBusinessName(titles.group(1)).split(
                "\\h*(?:\\||│|[\\[【](?:블로그|클립|인스타그램|릴\\h*스|예약필수)[\\]】])", 2)[0].trim()
                .replaceFirst("(점)\\h*_\\h*[가-힣]{2,6}$", "$1").trim();
            if (title.matches(".*[가-힣A-Za-z].*") && !title.matches("^(?:리뷰 기간|신청 기간|발표 날짜).*")) {
                candidates.add(title);
            }
        }
        return candidates.size() == 1 ? candidates.iterator().next() : fallback;
    }

    static boolean isBusinessHeading(String line) {
        String normalized = normalize(line);
        return REELS_TITLE.matcher(normalized).find() || REGION_TITLE.matcher(normalized).find();
    }

    static CampaignPlatform platform(String text, CampaignPlatform fallback) {
        String compact = normalize(text).toLowerCase(Locale.ROOT).replaceAll("\\h+", "");
        Set<CampaignPlatform> candidates = EnumSet.noneOf(CampaignPlatform.class);
        if (fallback != CampaignPlatform.NONE) candidates.add(fallback);
        if (compact.contains("dinnerqueen.net") || compact.contains("디너의여왕")) candidates.add(CampaignPlatform.DINNER);
        if (compact.contains("revu.net") || compact.matches("(?s).*\\brevu\\b.*")) candidates.add(CampaignPlatform.REVU);
        if (compact.contains("reviewnote.co.kr") || compact.contains("리뷰노트")) candidates.add(CampaignPlatform.REVIEWNOTE);
        if (compact.contains("gangnam-review.net") || compact.contains("강남맛집.net")) candidates.add(CampaignPlatform.GANGNAM);
        if (candidates.size() == 1) return candidates.iterator().next();
        if (!candidates.isEmpty()) return CampaignPlatform.NONE;
        if (compact.contains("리워드") && (compact.contains("pass") || (compact.contains("신청해주셔서")
            && (compact.contains("일정담기") || compact.contains("일정닫기"))))) return CampaignPlatform.DINNER;
        return CampaignPlatform.NONE;
    }

    static boolean hasNaverChannelLayout(String text) {
        String compact = normalize(text).replaceAll("\\s+", "");
        return compact.contains("캠페인신청기간") && compact.contains("인플루언서발표")
            && compact.contains("콘텐츠등록기간");
    }

    static String posterBusiness(String text) {
        Matcher brands = POSTER_BRAND.matcher(normalize(text));
        Set<String> names = new LinkedHashSet<>();
        while (brands.find()) names.add(brands.group(1) + " " + brands.group(2));
        return names.size() == 1 ? names.iterator().next() : "";
    }

    static Channel channel(String text) {
        text = normalize(text);
        if (REELS_TITLE.matcher(text).find()) return Channel.REELS;
        Matcher labeled = CHANNEL_FIELD.matcher(text);
        Set<Channel> fields = EnumSet.noneOf(Channel.class);
        boolean hasField = false;
        while (labeled.find()) {
            hasField = true;
            collectChannels(labeled.group(1), fields);
        }
        if (hasField) return onlyChannel(fields);
        collectChannels(text, fields);
        return onlyChannel(fields);
    }

    private static void collectChannels(String text, Set<Channel> matches) {
        for (Channel channel : Channel.values()) {
            if (channel.pattern != null && channel.pattern.matcher(text).find()) matches.add(channel);
        }
    }

    private static Channel onlyChannel(Set<Channel> fields) {
        if (fields.contains(Channel.BLOG_CLIP)) {
            fields.remove(Channel.BLOG);
            fields.remove(Channel.CLIP);
        }
        return fields.size() == 1 ? fields.iterator().next() : Channel.NONE;
    }

    private static String normalize(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC).replace("\r\n", "\n").replace('\r', '\n');
    }
}
