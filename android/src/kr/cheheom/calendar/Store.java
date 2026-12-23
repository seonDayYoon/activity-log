package kr.cheheom.calendar;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;

final class Store {
    static LocalDate supermembersDeadline(LocalDate visit) { return visit.plusDays(7); }
    static final String CONSENT = "consent";
    static final String ASKED = "asked";
    private static final String TOMORROW_HIDDEN_UNTIL = "tomorrow_visit_hidden_until";
    static final String KAKAO = "com.kakao.talk";
    private static final String KAKAO_CHANNELS = "kakaoChannels";
    private static final String LEGACY_KAKAO_CHANNEL = "channel";
    static final String[] PACKAGES = {"com.dinnerqueen", "kr.co.yellostory.weble", "kr.co.reviewnote", KAKAO};
    static final String[] LABELS = {"디너의여왕", "레뷰", "리뷰노트", "카카오톡"};
    private static final String ITEMS = "items";
    private static final String COMPLETIONS = "completions";
    private static final String CUSTOM_PLATFORMS = "customPlatforms";
    private final SharedPreferences prefs;
    private final Context context;

    Store(Context context) {
        this.context = context.getApplicationContext();
        prefs = context.getSharedPreferences("calendar", Context.MODE_PRIVATE);
    }

    SharedPreferences prefs() { return prefs; }

    long tomorrowHiddenUntil() {
        return prefs.getLong(TOMORROW_HIDDEN_UNTIL, 0L);
    }

    static long tomorrowSnoozeEnd(long now) {
        return now + Duration.ofHours(24).toMillis();
    }

    void snoozeTomorrowVisits() {
        prefs.edit().putLong(TOMORROW_HIDDEN_UNTIL, tomorrowSnoozeEnd(System.currentTimeMillis())).apply();
    }

    static int tomorrowBannerCount(List<Item> items, LocalDate today, long now, long hiddenUntil) {
        return now < hiddenUntil ? 0 : countVisitsOn(items, today.plusDays(1));
    }

    List<String> customPlatforms() {
        List<String> names = new ArrayList<>();
        try {
            JSONArray saved = new JSONArray(prefs.getString(CUSTOM_PLATFORMS, "[]"));
            for (int i = 0; i < saved.length(); i++) names.add(saved.getString(i));
        } catch (JSONException invalid) {
            names.clear();
        }
        return names;
    }

    boolean saveCustomPlatform(String name) {
        List<String> names = customPlatforms();
        names.add(name);
        return prefs.edit().putString(CUSTOM_PLATFORMS, new JSONArray(names).toString()).commit();
    }

    boolean removeCustomPlatform(String name) {
        List<String> names = customPlatforms();
        names.remove(name);
        return prefs.edit().putString(CUSTOM_PLATFORMS, new JSONArray(names).toString()).commit();
    }

    List<String> kakaoChannels() {
        String stored = prefs.getString(KAKAO_CHANNELS, null);
        if (stored == null) {
            return normalizedKakaoChannels(Collections.singletonList(prefs.getString(LEGACY_KAKAO_CHANNEL, "")));
        }
        try {
            JSONArray rooms = new JSONArray(stored);
            List<String> names = new ArrayList<>();
            for (int index = 0; index < rooms.length(); index++) names.add(rooms.getString(index));
            return normalizedKakaoChannels(names);
        } catch (JSONException invalid) {
            return Collections.emptyList();
        }
    }

    boolean saveKakaoChannels(Collection<String> names) {
        JSONArray rooms = new JSONArray(normalizedKakaoChannels(names));
        return prefs.edit().putString(KAKAO_CHANNELS, rooms.toString()).remove(LEGACY_KAKAO_CHANNEL).commit();
    }

    static List<String> normalizedKakaoChannels(Collection<String> names) {
        Set<String> unique = new LinkedHashSet<>();
        for (String name : names) {
            String trimmed = name.trim();
            if (!trimmed.isEmpty()) unique.add(trimmed);
        }
        return new ArrayList<>(unique);
    }

    enum Fulfillment {
        VISIT("방문"), TAKEOUT("테이크아웃"), DELIVERY("배송"), HOME("재택");

        final String label;

        Fulfillment(String label) { this.label = label; }

        boolean hasVisit() { return this == VISIT || this == TAKEOUT; }

        static Fulfillment fromCode(String code) {
            for (Fulfillment mode : values()) if (mode.name().equals(code)) return mode;
            return VISIT;
        }
    }

    static final class Item {
        String id = UUID.randomUUID().toString();
        String fingerprint = "";
        String title = "";
        String region = "";
        Fulfillment fulfillment = Fulfillment.VISIT;
        MembershipCapture.Reservation reservation = MembershipCapture.Reservation.UNKNOWN;
        String date = "";
        String deadline = "";
        boolean noDeadline;
        boolean visitCompleted;
        final Set<String> completedDeadlines = new LinkedHashSet<>();
        String time = "";
        String place = "";
        String latitude = "";
        String longitude = "";
        String note = "";
        String image = "";
        String source = "직접 입력";
        String platform = "";
        String customPlatform = "";
        String channel = "";
        String type = "방문 예정";
        String state = "draft";
        long created = System.currentTimeMillis();

        JSONObject toJson() throws JSONException {
            return new JSONObject().put("id", id).put("fingerprint", fingerprint)
                .put("title", title).put("region", region).put("fulfillment", fulfillment.name())
                .put("reservation", reservation.name())
                .put("date", date).put("deadline", deadline).put("time", time).put("place", place)
                .put("noDeadline", noDeadline)
                .put("visitCompleted", visitCompleted)
                .put("completedDeadlines", new JSONArray(completedDeadlines))
                .put("latitude", latitude).put("longitude", longitude)
                .put("note", note).put("image", image).put("source", source).put("platform", platform)
                .put("customPlatform", customPlatform).put("channel", channel).put("type", type).put("state", state)
                .put("created", created);
        }

        static Item fromJson(JSONObject json) {
            Item item = new Item();
            item.id = json.optString("id");
            item.fingerprint = json.optString("fingerprint");
            item.title = json.optString("title");
            item.region = json.optString("region");
            item.fulfillment = Fulfillment.fromCode(json.optString("fulfillment"));
            item.date = json.optString("date");
            item.deadline = json.optString("deadline");
            item.noDeadline = json.optBoolean("noDeadline");
            item.visitCompleted = json.optBoolean("visitCompleted");
            JSONArray completed = json.optJSONArray("completedDeadlines");
            if (completed != null) {
                for (int i = 0; i < completed.length(); i++) item.completedDeadlines.add(completed.optString(i));
            }
            item.time = json.optString("time");
            item.place = json.optString("place");
            item.latitude = json.optString("latitude");
            item.longitude = json.optString("longitude");
            item.note = json.optString("note");
            item.image = json.optString("image");
            item.source = json.optString("source");
            if ("캡처 분석".equals(item.source)) {
                if ("마감일을 한 날짜로 정할 수 없습니다. 원본에서 확인해 선택하세요.".equals(item.note)
                    || "캡처에서 읽은 업체와 캠페인 마감일을 확인하세요.".equals(item.note)) item.note = "";
                if (!json.has("region")) item.region = CaptureMetadata.region(item.title);
                String originalTitle = item.title;
                item.title = CaptureMetadata.cleanBusinessName(originalTitle);
                if (item.place.equals(originalTitle)) item.place = item.title;
            }
            item.platform = json.optString("platform", CampaignPlatform.lookup(item.source).name());
            item.reservation = json.has("reservation")
                ? MembershipCapture.Reservation.fromCode(json.optString("reservation"))
                : CampaignPlatform.lookup(item.platform) == CampaignPlatform.SUPERMEMBERS
                    ? MembershipCapture.read(item.note).reservation : MembershipCapture.Reservation.UNKNOWN;
            item.customPlatform = json.optString("customPlatform");
            item.channel = json.optString("channel");
            item.type = json.optString("type");
            item.state = json.optString("state");
            item.created = json.optLong("created");
            return item;
        }
    }

    // The activity and notification listener use the same process and main looper.
    List<Item> all() {
        List<Item> items = new ArrayList<>();
        long cutoff = System.currentTimeMillis() - Duration.ofDays(30).toMillis();
        try {
            JSONArray json = new JSONArray(prefs.getString(ITEMS, "[]"));
            for (int i = 0; i < json.length(); i++) {
                Item item = Item.fromJson(json.getJSONObject(i));
                if (!"ignored".equals(item.state) || item.created >= cutoff) items.add(item);
            }
        } catch (JSONException invalid) {
            throw new IllegalStateException("일정 저장소를 읽을 수 없습니다.", invalid);
        }
        return items;
    }

    private boolean write(List<Item> items) {
        try {
            return prefs.edit().putString(ITEMS, encodeItems(items).toString()).commit();
        } catch (JSONException invalid) {
            return false;
        }
    }

    private JSONArray encodeItems(List<Item> items) throws JSONException {
        JSONArray json = new JSONArray();
        for (Item item : items) json.put(item.toJson());
        return json;
    }

    boolean completeDeadline(String id, String expectedDate, LocalDate today) {
        List<Item> items = all();
        for (Item item : items) {
            if (!item.id.equals(id) || !"saved".equals(item.state)) continue;
            String deadline = activeDeadline(item);
            if (deadline.isEmpty() || !deadline.equals(expectedDate)) return false;
            try {
                JSONArray completed = new JSONArray(prefs.getString(COMPLETIONS, "[]"));
                completed.put(new JSONObject().put("itemId", item.id)
                    .put("platform", completionPlatform(item)).put("title", item.title)
                    .put("fulfillment", item.fulfillment.name())
                    .put("deadline", deadline).put("completedOn", today.toString()));
                item.completedDeadlines.add(deadline);
                return prefs.edit().putString(ITEMS, encodeItems(items).toString())
                    .putString(COMPLETIONS, completed.toString()).commit();
            } catch (JSONException invalid) {
                return false;
            }
        }
        return false;
    }

    private static String completionPlatform(Item item) {
        CampaignPlatform platform = CampaignPlatform.lookup(item.platform);
        return platform == CampaignPlatform.CUSTOM ? item.customPlatform
            : platform == CampaignPlatform.NONE ? "미지정" : platform.label;
    }

    List<Completion> completions(YearMonth period, boolean annual) {
        List<Completion> matches = new ArrayList<>();
        try {
            JSONArray records = new JSONArray(prefs.getString(COMPLETIONS, "[]"));
            for (int i = records.length() - 1; i >= 0; i--) {
                JSONObject row = records.getJSONObject(i);
                LocalDate completedOn = LocalDate.parse(row.getString("completedOn"));
                if (Completion.inPeriod(completedOn, period, annual)) {
                    matches.add(new Completion(row.getString("platform"), row.getString("title"),
                        LocalDate.parse(row.getString("deadline")), completedOn, i,
                        row.optString("fulfillment"), row.optString("itemId")));
                }
            }
        } catch (JSONException invalid) {
            throw new IllegalStateException("완료 기록을 읽을 수 없습니다.", invalid);
        }
        matches.sort(Comparator.comparing((Completion row) -> row.completedOn).reversed());
        return matches;
    }

    boolean discardCompletion(Completion item) {
        try {
            JSONArray records = new JSONArray(prefs.getString(COMPLETIONS, "[]"));
            if (!matchesCompletion(records.optJSONObject(item.recordIndex), item)) return false;
            records.remove(item.recordIndex);
            return prefs.edit().putString(COMPLETIONS, records.toString()).commit();
        } catch (JSONException invalid) {
            return false;
        }
    }

    private static boolean matchesCompletion(JSONObject record, Completion item) {
        return record != null && item.itemId.equals(record.optString("itemId"))
            && item.fulfillmentCode.equals(record.optString("fulfillment"))
            && item.title.equals(record.optString("title"))
            && item.platform.equals(record.optString("platform"))
            && item.deadline.toString().equals(record.optString("deadline"))
            && item.completedOn.toString().equals(record.optString("completedOn"));
    }

    Item restoreCompletion(Completion completion) {
        String deadline = completion.deadline.toString();
        List<Item> items = all();
        Item match = null;
        for (Item item : items) {
            if (!"saved".equals(item.state) || !item.completedDeadlines.contains(deadline)) continue;
            if (!completion.itemId.isEmpty()) {
                if (!completion.itemId.equals(item.id)) continue;
            } else if (!completion.title.equals(item.title)
                || !completion.platform.equals(completionPlatform(item))
                || (!completion.fulfillmentCode.isEmpty() && !completion.fulfillmentCode.equals(item.fulfillment.name()))) {
                continue;
            }
            // Legacy completion records lack an item ID. Leave ambiguous records intact.
            if (match != null) return null;
            match = item;
        }
        if (match == null) return null;
        try {
            JSONArray records = new JSONArray(prefs.getString(COMPLETIONS, "[]"));
            if (!matchesCompletion(records.optJSONObject(completion.recordIndex), completion)) return null;
            match.completedDeadlines.remove(deadline);
            records.remove(completion.recordIndex);
            return prefs.edit().putString(ITEMS, encodeItems(items).toString())
                .putString(COMPLETIONS, records.toString()).commit() ? match : null;
        } catch (JSONException invalid) {
            return null;
        }
    }

    static String activeDeadline(Item item) {
        String date = "리뷰 마감".equals(item.type) ? item.date : item.deadline;
        return isCompleted(item) ? "" : date;
    }

    static boolean isCompleted(Item item) {
        String deadline = "리뷰 마감".equals(item.type) ? item.date : item.deadline;
        return !deadline.isEmpty() && item.completedDeadlines.contains(deadline);
    }

    Item draft(Item item) {
        return draft(item, false);
    }

    Item draft(Item item, boolean allowReuse) {
        return draft(item, allowReuse, "");
    }

    Item draftNotification(Item item, String legacyFingerprint) {
        return draft(item, false, legacyFingerprint);
    }

    private Item draft(Item item, boolean allowReuse, String legacyFingerprint) {
        List<Item> items = all();
        for (Item existing : items) {
            if (matchesImport(item, existing, allowReuse)
                || (!legacyFingerprint.isEmpty() && legacyFingerprint.equals(existing.fingerprint))) return existing;
        }
        if (items.size() >= 500) return null;
        items.add(item);
        return write(items) ? item : null;
    }

    static boolean matchesImport(Item item, Item existing, boolean allowReuse) {
        return existing.fingerprint.equals(item.fingerprint)
            && (!allowReuse || "draft".equals(existing.state));
    }

    Item captureDraft(String text, LocalDate today, boolean requireRecognizedFields) {
        return captureDraft(text, today, requireRecognizedFields, CampaignPlatform.NONE);
    }

    Item captureDraft(String text, LocalDate today, boolean requireRecognizedFields, CampaignPlatform selectedPlatform) {
        Item item = previewCapture(text, today, requireRecognizedFields, selectedPlatform);
        if (item == null) return null;
        Item existing = draft(item, true);
        if (existing == null || existing.id.equals(item.id)) return existing;
        if (existing.title.isEmpty()) existing.title = item.title;
        if (existing.region.isEmpty()) existing.region = item.region;
        if (existing.reservation == MembershipCapture.Reservation.UNKNOWN) existing.reservation = item.reservation;
        if (existing.note.isEmpty()) existing.note = item.note;
        if (existing.place.isEmpty()) existing.place = item.place;
        if (selectedPlatform != CampaignPlatform.NONE || CampaignPlatform.lookup(existing.platform) == CampaignPlatform.NONE) {
            existing.platform = item.platform;
        }
        if (CaptureMetadata.Channel.fromCode(existing.channel) == CaptureMetadata.Channel.NONE) existing.channel = item.channel;
        if (existing.date.isEmpty()) existing.date = item.date;
        return save(existing, null) ? existing : null;
    }

    static Item previewCapture(String text, LocalDate today, boolean requireRecognizedFields, CampaignPlatform selectedPlatform) {
        if (text.trim().isEmpty()) return null;
        VisitParser.Result parsed = VisitParser.parse(text, today, true);
        String business = CaptureMetadata.business(text, parsed.title);
        CampaignPlatform platform = CaptureMetadata.platform(text, parsed.platform);
        if (selectedPlatform != CampaignPlatform.NONE) platform = selectedPlatform;
        MembershipCapture membership = selectedPlatform == CampaignPlatform.NONE || platform == CampaignPlatform.SUPERMEMBERS
            ? MembershipCapture.read(text) : null;
        if (membership != null && !membership.business.isEmpty()) {
            if (platform == CampaignPlatform.NONE) platform = CampaignPlatform.SUPERMEMBERS;
            if (platform == CampaignPlatform.SUPERMEMBERS) business = membership.business;
        }
        LocalDate deadline = VisitParser.captureDeadline(text, today);
        if (requireRecognizedFields && deadline == null && business.isEmpty() && platform == CampaignPlatform.NONE) {
            return null;
        }
        Item item = new Item();
        item.fingerprint = digest("capture\n" + text.trim());
        item.source = "캡처 분석";
        item.type = "리뷰 마감";
        item.title = business;
        item.region = CaptureMetadata.region(text);
        item.place = parsed.place.isEmpty() || parsed.place.equals(parsed.title) ? business : parsed.place;
        item.platform = platform.name();
        item.channel = CaptureMetadata.channel(text).name();
        item.date = deadline == null ? "" : deadline.toString();
        item.note = CaptureMetadata.offer(text, platform);
        if (membership != null && platform == CampaignPlatform.SUPERMEMBERS) {
            if (!membership.region.isEmpty()) item.region = membership.region;
            item.reservation = membership.reservation;
            if (!membership.note.isEmpty()) {
                item.note = item.note.isEmpty() ? membership.note : item.note + "\n" + membership.note;
            }
        }
        return item;
    }

    static boolean overlapsVisit(Item item, Item existing, String replaceId) {
        return !item.id.equals(existing.id) && !existing.id.equals(replaceId)
            && "saved".equals(existing.state) && !isCompleted(existing) && !item.time.isEmpty()
            && !item.visitCompleted && isVisit(item.type) && hasActiveVisit(existing)
            && item.date.equals(existing.date) && item.time.equals(existing.time);
    }

    static boolean isVisit(String type) {
        return "방문 예정".equals(type) || "예약 확정".equals(type);
    }

    static boolean hasActiveVisit(Item item) {
        return "saved".equals(item.state) && isVisit(item.type) && !item.date.isEmpty()
            && !item.visitCompleted && !isCompleted(item);
    }

    static Instant visitCompletionTime(Item item) {
        if (!hasActiveVisit(item)) return null;
        LocalDate date = LocalDate.parse(item.date);
        return (item.time.isEmpty() ? date.plusDays(1).atStartOfDay(VisitParser.SEOUL)
            : date.atTime(LocalTime.parse(item.time)).atZone(VisitParser.SEOUL)).toInstant();
    }

    boolean completeVisit(String id, String date, String time, Instant now) {
        List<Item> items = all();
        for (Item item : items) {
            if (!item.id.equals(id) || !item.date.equals(date) || !item.time.equals(time)) continue;
            Instant available = visitCompletionTime(item);
            if (available == null || now.isBefore(available)) return false;
            item.visitCompleted = true;
            return write(items);
        }
        return false;
    }

    static int countVisitsOn(List<Item> items, LocalDate date) {
        String day = date.toString();
        int count = 0;
        for (Item item : items) {
            if (hasActiveVisit(item) && day.equals(item.date)) count++;
        }
        return count;
    }

    static boolean needsVisitDate(Item item) {
        return "saved".equals(item.state) && "리뷰 마감".equals(item.type)
            && (item.fulfillment.hasVisit() && (item.noDeadline || !activeDeadline(item).isEmpty())
                || item.date.isEmpty() && CampaignPlatform.lookup(item.platform) == CampaignPlatform.SUPERMEMBERS);
    }

    static boolean needsInbox(Item item) {
        return "draft".equals(item.state) || needsVisitDate(item)
            || ("saved".equals(item.state) && item.noDeadline && item.date.isEmpty());
    }

    static String captureDateNotice(Item item) {
        if (!"캡처 분석".equals(item.source) || !"리뷰 마감".equals(item.type)) return "";
        boolean missingDeadline = item.date.isEmpty() && !item.noDeadline;
        if (item.fulfillment.hasVisit()) {
            return missingDeadline ? "마감, 방문 예정일이 필요합니다" : "방문 예정일이 필요합니다";
        }
        return missingDeadline ? "마감 예정일이 필요합니다" : "";
    }

    static boolean isUpcomingDeadline(LocalDate today, LocalDate deadline) {
        return deadline.isAfter(today) && !deadline.isAfter(today.plusDays(3));
    }

    boolean save(Item item, String replaceId) {
        List<Item> items = all();
        Item previous = null;
        Set<String> obsoleteImages = new HashSet<>();
        for (Item other : items) {
            if (other.id.equals(replaceId)) previous = other;
            if ((other.id.equals(item.id) || other.id.equals(replaceId)) && !other.image.equals(item.image)) {
                obsoleteImages.add(other.image);
            }
        }
        items.removeIf(other -> other.id.equals(item.id) || other.id.equals(replaceId));
        if (previous != null && !previous.fingerprint.isEmpty()) items.add(marker(previous));
        if (items.size() >= 500) return false;
        items.add(item);
        if (!write(items)) return false;
        for (String key : obsoleteImages) ScheduleImage.remove(context, key);
        return true;
    }

    boolean discard(Item item) {
        List<Item> items = all();
        items.removeIf(other -> other.id.equals(item.id));
        if (!item.fingerprint.isEmpty()) items.add(marker(item));
        if (!write(items)) return false;
        ScheduleImage.remove(context, item.image);
        return true;
    }

    private Item marker(Item item) {
        Item marker = new Item();
        marker.id = item.id;
        marker.fingerprint = item.fingerprint;
        marker.state = "ignored";
        return marker;
    }

    boolean clear() {
        List<Item> items = all();
        if (!prefs.edit().clear().putBoolean(ASKED, true).commit()) return false;
        for (Item item : items) ScheduleImage.remove(context, item.image);
        return true;
    }

    static String digest(String text) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
