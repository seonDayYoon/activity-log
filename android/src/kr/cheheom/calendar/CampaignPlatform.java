package kr.cheheom.calendar;

import java.text.Normalizer;
import java.util.regex.Pattern;

enum CampaignPlatform {
    NONE("플랫폼 선택", "", "", ""),
    DINNER("디너의여왕", "com.dinnerqueen", "https://dinnerqueen.net/", true),
    REVU("레뷰", "kr.co.yellostory.weble", "https://www.revu.net/", true),
    GANGNAM("강남맛집", "", "https://gangnam-review.net/", true),
    REVIEWNOTE("리뷰노트", "kr.co.reviewnote", "https://www.reviewnote.co.kr/", true),
    SUPERMEMBERS("슈퍼멤버스", "kr.co.mayacrew.supermembers", "", true),
    CUSTOM("직접 입력", "", "", "");

    final String label;
    final String packageName;
    final String website;
    final String pattern;

    CampaignPlatform(String label, String packageName, String website, boolean recognized) {
        this(label, packageName, website, recognized
            ? "(?<![\\p{L}\\p{N}])" + String.join("[\\h\\p{P}\\p{S}]*", label.split(""))
            : "");
    }

    CampaignPlatform(String label, String packageName, String website, String pattern) {
        this.label = label;
        this.packageName = packageName;
        this.website = website;
        this.pattern = pattern;
    }

    static CampaignPlatform lookup(String value) {
        for (CampaignPlatform platform : values()) {
            if (platform.name().equals(value) || platform.label.equals(value)) return platform;
        }
        return NONE;
    }

    static CampaignPlatform detect(String text) {
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFKC).replace("\\n", "\n");
        CampaignPlatform found = NONE;
        for (CampaignPlatform platform : values()) {
            if (platform.pattern.isEmpty() || !Pattern.compile(platform.pattern).matcher(normalized).find()) continue;
            if (found != NONE) return NONE;
            found = platform;
        }
        return found;
    }
}
