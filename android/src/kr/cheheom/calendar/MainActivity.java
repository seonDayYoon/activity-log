package kr.cheheom.calendar;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Spannable;
import android.text.SpannableString;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.util.*;

public final class MainActivity extends Activity {
    private int INK = 0xff27332c;
    private int MUTED = 0xff515850;
    private int GREEN = 0xff4f6655;
    private static final int SURFACE = 0xfffffbf3;
    private static final int GRAY = 0xffe6e7e4;
    private int OUTLINE = 0xff8b968b;
    private static final int WHITE = Color.WHITE;
    private static final String NAVER_MAP = "com.nhn.android.nmap";
    private static final String ADDED_CHANNEL = "schedule_added";
    private static final String DISMISSED_DEADLINE_DAY = "dismissed_deadline_day";
    private static final String DISMISSED_DEADLINES = "dismissed_deadlines";
    private static final int ADDED_PERMISSION_REQUEST = 17;
    private static final int CAPTURE_REQUEST = 18;
    private static final int EXPORT_EXCEL = 19;
    private static final int EXPORT_PDF = 20;
    private static final int OVERLAY_ACCESS = 21;
    private static final int PICK_SCHEDULE_IMAGE = 23;
    private java.util.function.Consumer<Uri> scheduleImageResult;
    private static final int SCREEN_CAPTURE = 22;
    private CampaignPlatform floatingPlatform = CampaignPlatform.NONE;
    private boolean floatingBrowser;
    private boolean readingCapture;
    private boolean notifyAfterPermission;
    private Store store;
    private LinearLayout content;
    private FrameLayout tomorrowSlot;
    private FrameLayout screenLayer;
    private DropletActionMenu addMenu;
    private String screen = "calendar";
    private LocalDate selected = LocalDate.now(VisitParser.SEOUL);
    private YearMonth month = YearMonth.from(selected);
    private YearMonth completionMonth = YearMonth.from(selected);
    private boolean completionAnnual;
    private boolean completionOldestFirst;
    private int pendingFulfillment;
    private boolean showCompleted;
    private boolean editing;
    private boolean savingRemoval;
    private boolean scrollToDeadlines;
    private SwipeRow activeSwipeRow;
    private final android.os.Handler calendarClock = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable refreshCalendar = new Runnable() {
        @Override public void run() {
            if (!editing && "calendar".equals(screen)) show();
            scheduleCalendarRefresh();
        }
    };
    private boolean darkPalette;
    private boolean paletteInitialized;
    private final BroadcastReceiver powerChanges = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            scheduleCalendarRefresh();
            if (!editing) show();
        }
    };
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener changes =
        (preferences, key) -> { if ("items".equals(key) && !editing && !savingRemoval && "inbox".equals(screen)) show(); };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            notifyAfterPermission = state.getBoolean("notifyAfterPermission");
            completionMonth = YearMonth.parse(state.getString("completionMonth", completionMonth.toString()));
            completionAnnual = state.getBoolean("completionAnnual");
            completionOldestFirst = state.getBoolean("completionOldestFirst");
            pendingFulfillment = state.getInt("pendingFulfillment");
            showCompleted = state.getBoolean("showCompleted");
            screen = state.getString("screen", "calendar");
            floatingPlatform = CampaignPlatform.lookup(state.getString("floatingPlatform", ""));
            floatingBrowser = state.getBoolean("floatingBrowser");
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        store = new Store(this);
        openFloatingInbox(getIntent());
        show();
        boolean firstRun = !store.prefs().getBoolean(Store.ASKED, false);
        if (state == null) handleShare(getIntent(), !firstRun);
        if (firstRun) requestAccess();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("notifyAfterPermission", notifyAfterPermission);
        state.putBoolean("showCompleted", showCompleted);
        state.putString("completionMonth", completionMonth.toString());
        state.putBoolean("completionAnnual", completionAnnual);
        state.putBoolean("completionOldestFirst", completionOldestFirst);
        state.putInt("pendingFulfillment", pendingFulfillment);
        state.putString("screen", screen);
        state.putString("floatingPlatform", floatingPlatform.name());
        state.putBoolean("floatingBrowser", floatingBrowser);
    }

    @Override protected void onStart() {
        super.onStart();
        store.prefs().registerOnSharedPreferenceChangeListener(changes);
        IntentFilter power = new IntentFilter(android.os.PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
        power.addAction(Intent.ACTION_TIME_CHANGED);
        power.addAction(Intent.ACTION_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(powerChanges, power, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(powerChanges, power);
    }

    @Override protected void onStop() {
        calendarClock.removeCallbacks(refreshCalendar);
        if (addMenu != null) { addMenu.dismissImmediately(); addMenu = null; }
        unregisterReceiver(powerChanges);
        store.prefs().unregisterOnSharedPreferenceChangeListener(changes);
        super.onStop();
    }

    @Override protected void onResume() {
        super.onResume();
        VisitReminder.reschedule(this, store);
        if (!editing) show();
        scheduleCalendarRefresh();
    }

    private void scheduleCalendarRefresh() {
        ZonedDateTime now = ZonedDateTime.now(VisitParser.SEOUL);
        ZonedDateTime midnight = now.toLocalDate().plusDays(1).atStartOfDay(VisitParser.SEOUL);
        long delay = Duration.between(now, midnight).toMillis();
        long remaining = store.tomorrowHiddenUntil() - now.toInstant().toEpochMilli();
        if (remaining > 0) delay = Math.min(delay, remaining);
        calendarClock.removeCallbacks(refreshCalendar);
        calendarClock.postDelayed(refreshCalendar, delay + 1);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (openFloatingInbox(intent)) {
            if (!editing) show();
            return;
        }
        handleShare(intent, true);
    }

    private boolean openFloatingInbox(Intent intent) {
        if (intent == null || !FloatingCaptureService.OPEN_INBOX.equals(intent.getAction())) return false;
        screen = "inbox";
        showCompleted = false;
        setIntent(new Intent(this, MainActivity.class));
        return true;
    }

    private void handleShare(Intent intent, boolean openEditor) {
        if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction())
            || !"text/plain".equals(intent.getType())) return;
        setIntent(new Intent(this, MainActivity.class));
        try {
            String text = intent.getStringExtra(Intent.EXTRA_TEXT);
            if (text != null) importMessage(text, openEditor);
            else toast("공유할 일반 텍스트를 선택하세요.");
        } catch (RuntimeException malformed) {
            toast("공유 텍스트를 읽을 수 없습니다.");
        }
    }

    private void importMessage(String text, boolean openEditor) {
        if (text.trim().isEmpty() || text.length() > 4000) {
            toast("1~4,000자의 문자 본문을 입력하세요.");
            return;
        }
        Store.Item item = new Store.Item();
        item.source = "보낸 문자";
        item.fingerprint = Store.digest("sms\n" + text.trim());
        VisitParser.Result parsed = VisitParser.parse(text, LocalDate.now(VisitParser.SEOUL), true);
        item.date = parsed.date == null ? "" : parsed.date.toString();
        item.time = parsed.time == null ? "" : parsed.time.toString();
        item.region = CaptureMetadata.region(text);
        item.title = item.region.isEmpty() ? parsed.title : CaptureMetadata.business(text, parsed.title);
        item.place = parsed.place.equals(parsed.title) ? item.title : parsed.place;
        if (CaptureMetadata.channel(text) == CaptureMetadata.Channel.REELS) item.channel = "REELS";
        item.platform = parsed.platform.name();
        item.note = parsed.note;
        Store.Item stored = store.draft(item, true);
        if (stored == null) { toast("초안을 저장할 수 없습니다."); return; }
        if (!stored.id.equals(item.id)) {
            item.id = stored.id;
            item.created = stored.created;
            if (parsed.platform == CampaignPlatform.NONE) item.platform = stored.platform;
            if (item.region.isEmpty()) item.region = stored.region;
            item.fulfillment = stored.fulfillment;
            if (item.channel.isEmpty()) item.channel = stored.channel;
            if (store.save(item, null)) stored = item;
        }
        screen = "inbox";
        showCompleted = false;
        if (editing) { toast("확인대기에 초안을 추가했습니다."); return; }
        show();
        if (openEditor) edit(stored);
    }

    private boolean systemAccess() {
        return getSystemService(NotificationManager.class).isNotificationListenerAccessGranted(
            new ComponentName(this, CampaignListener.class));
    }

    private void importActiveNotifications() {
        if (!systemAccess() || !store.prefs().getBoolean(Store.CONSENT, false)) {
            toast("먼저 앱에서 동의하고 Android 알림 접근을 허용하세요.");
            return;
        }
        boolean hasSource = Arrays.stream(Store.PACKAGES).anyMatch(pkg ->
            CampaignListener.sourceEnabled(pkg) && store.prefs().getBoolean(pkg, false));
        if (!hasSource) {
            toast("알림 출처를 켜 주세요.");
            return;
        }
        int added = CampaignListener.importActiveNotifications();
        if (added < 0) {
            toast("알림 수집이 연결되지 않았습니다. 권한을 확인한 뒤 다시 시도하세요.");
            return;
        }
        showPrivate(new AlertDialog.Builder(this)
            .setTitle("현재 알림 다시 가져오기")
            .setMessage("확인대기에 추가한 일정 " + added + "건"
                + (added == 0 ? "\n이미 가져왔거나 조건에 맞는 알림이 없습니다." : ""))
            .setNegativeButton("닫기", null)
            .setPositiveButton("확인대기 보기", (dialog, which) -> {
                screen = "inbox";
                showCompleted = false;
                show();
            }).create());
    }

    private void editKakaoChannels() {
        LinearLayout area = dialogBody();
        EditText input = field("채팅방 이름을 한 줄에 하나씩 입력", String.join("\n", store.kakaoChannels()), 4000);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setMinLines(3);
        area.addView(input);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("카카오톡 채널 이름")
            .setView(scroll(area))
            .setPositiveButton("저장", null)
            .setNegativeButton("취소", null).create();
        showPrivate(dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            if (store.saveKakaoChannels(Arrays.asList(input.getText().toString().split("\\R")))) {
                dialog.dismiss();
            } else {
                toast("채팅방 이름을 저장할 수 없습니다.");
            }
        });
    }

    private void requestAccess() {
        showPrivate(new AlertDialog.Builder(this)
            .setTitle("체험단 알림 접근을 허용할까요?")
            .setMessage("Android 알림 접근을 허용하면 앱을 닫아도 기기에 게시된 알림을 받을 수 있습니다. "
                + "이 앱은 설정에서 켠 체험단 출처만 확인하고, 일정 후보만 기기에 저장합니다. "
                + "보낸 문자 공유와 수동 일정은 접근을 허용하지 않아도 사용할 수 있습니다.")
            .setPositiveButton("계속", (dialog, which) -> {
                if (!store.prefs().edit().putBoolean(Store.ASKED, true)
                    .putBoolean(Store.CONSENT, true).commit()) {
                    toast("동의 상태를 저장할 수 없습니다.");
                    return;
                }
                openAndroidSettings();
            })
            .setNegativeButton("나중에", (dialog, which) ->
                store.prefs().edit().putBoolean(Store.ASKED, true).apply())
            .setOnCancelListener(dialog -> store.prefs().edit().putBoolean(Store.ASKED, true).apply())
            .create());
    }

    private void openAndroidSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        } catch (ActivityNotFoundException unavailable) {
            toast("Android 설정에서 ‘알림 접근’을 검색하세요.");
        }
    }

    private LinearLayout detailHeader(String title, String backDescription, TextView back) {
        LinearLayout editorHeader = new LinearLayout(this);
        editorHeader.setGravity(Gravity.CENTER_VERTICAL);
        editorHeader.setPadding(dp(12), dp(4), dp(16), dp(4));
        back.setContentDescription(backDescription);
        editorHeader.addView(back, new LinearLayout.LayoutParams(dp(44), dp(48)));
        TextView editorTitle = new TextView(this);
        editorTitle.setText(title);
        editorTitle.setTextColor(INK);
        editorTitle.setTextSize(20);
        PopupStyle.title(editorTitle);
        editorTitle.setAccessibilityHeading(true);
        editorHeader.addView(editorTitle, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView editorLogo = new ImageView(this);
        editorLogo.setImageResource(R.mipmap.calendar_icon);
        editorLogo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        editorHeader.addView(editorLogo, new LinearLayout.LayoutParams(dp(32), dp(32)));
        return editorHeader;
    }

    private void show() {
        updatePalette();
        if (addMenu != null) { addMenu.dismissImmediately(); addMenu = null; }
        activeSwipeRow = null;
        LinearLayout root = column();
        if ("settings".equals(screen)) {
            TextView back = monthArrow(false, () -> { screen = "calendar"; show(); });
            root.addView(detailHeader("설정", "캘린더로 돌아가기", back));
        } else {
            LinearLayout header = row(root);
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.setPadding(dp(20), dp(8), dp(20), dp(8));
            TextView title = label(header, "체험로그", 25, INK, false);
            title.setTypeface(getResources().getFont(R.font.pretendard_bold));
            TextView calendarBadge = label(header, "Calendar", 12, MUTED, true);
            calendarBadge.setPadding(dp(6), dp(3), dp(6), dp(3));
            calendarBadge.setBackground(shape(0xfff3efe6));
            LinearLayout.LayoutParams badgeLayout = new LinearLayout.LayoutParams(-2, -2);
            badgeLayout.setMarginStart(dp(8));
            calendarBadge.setLayoutParams(badgeLayout);
            header.addView(new Space(this), new LinearLayout.LayoutParams(0, 1, 1));
            ImageButton settingsTab = new ImageButton(this);
            settingsTab.setImageResource(R.drawable.ic_settings);
            settingsTab.setColorFilter(GREEN);
            settingsTab.setBackground(null);
            settingsTab.setContentDescription("설정");
            settingsTab.setOnClickListener(view -> { screen = "settings"; show(); });
            header.addView(settingsTab, new LinearLayout.LayoutParams(dp(48), dp(48)));
        }
        addDivider(root);

        tomorrowSlot = new FrameLayout(this);
        root.addView(tomorrowSlot, new LinearLayout.LayoutParams(-1, -2));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = column();
        content.setPadding(dp(20), dp(10), dp(20), dp(12));
        scroll.addView(content);
        FrameLayout workspace = new FrameLayout(this);
        root.addView(workspace, new LinearLayout.LayoutParams(-1, 0, 1));
        workspace.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        scroll.setClipToPadding(false);
        addBottomNavigation(workspace);
        View dock = workspace.getChildAt(workspace.getChildCount() - 1);
        scroll.setPadding(0, 0, 0, dock.getLayoutParams().height + dp(24));
        screenLayer = new FrameLayout(this);
        screenLayer.setBackgroundColor(backgroundColor(WHITE));
        screenLayer.addView(root, new FrameLayout.LayoutParams(-1, -1));
        setContentView(screenLayer);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        root.requestApplyInsets();
        switch (screen) {
            case "settings": settings(); break;
            case "inbox": inbox(); break;
            default: calendar();
        }
    }

    private void addDivider(LinearLayout parent) {
        View divider = new View(this);
        divider.setBackgroundColor(backgroundColor(0xffd4d7d1));
        parent.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
    }

    private void addBottomNavigation(FrameLayout parent) {
        int barHeight = dp(60);
        int protrusion = Math.round(dp(56) * 0.2f);
        FrameLayout dock = new FrameLayout(this);
        dock.setClipChildren(false);
        parent.addView(dock, new FrameLayout.LayoutParams(-1, barHeight + protrusion, Gravity.BOTTOM));

        LinearLayout nav = new LinearLayout(this);
        nav.setBackgroundColor(backgroundColor(WHITE));
        nav.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout.LayoutParams railLayout = new FrameLayout.LayoutParams(-1, barHeight, Gravity.BOTTOM);
        dock.addView(nav, railLayout);
        addNavigationTab(nav, "캘린더", "calendar", R.drawable.ic_nav_calendar);
        nav.addView(new Space(this), new LinearLayout.LayoutParams(0, 1, 0.8f));
        addNavigationTab(nav, "확인대기", "inbox", R.drawable.ic_nav_pending);

        ImageButton add = new ImageButton(this);
        add.setImageResource(R.drawable.ic_nav_add);
        add.setColorFilter(WHITE);
        GradientDrawable circle = shape(0xff384e3e);
        circle.setShape(GradientDrawable.OVAL);
        add.setBackground(circle);
        add.setPadding(dp(16), dp(16), dp(16), dp(16));
        add.setStateListAnimator(null);
        add.setElevation(dp(5));
        add.setOutlineAmbientShadowColor(0xff698475);
        add.setOutlineSpotShadowColor(0xff567061);
        add.setContentDescription("일정 추가 메뉴");
        add.setOnClickListener(view -> showAddMenu(add));
        dock.addView(add, new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.TOP | Gravity.CENTER_HORIZONTAL));
    }

    private void addNavigationTab(LinearLayout parent, String title, String target, int icon) {
        boolean active = screen.equals(target);
        int color = active ? GREEN : foregroundColor(0xff646864);
        LinearLayout tab = column();
        tab.setGravity(Gravity.CENTER);
        tab.setPadding(0, dp(4), 0, dp(2));
        tab.setFocusable(true);
        tab.setSelected(active);
        tab.setContentDescription(title);
        tab.setOnClickListener(view -> { screen = target; show(); });
        ImageView image = new ImageView(this);
        image.setImageResource(icon);
        image.setColorFilter(color);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        tab.addView(image, new LinearLayout.LayoutParams(dp(22), dp(22)));
        TextView text = label(tab, title, 12, color, active);
        text.setPadding(0, dp(5), 0, 0);
        text.setIncludeFontPadding(false);
        text.setGravity(Gravity.CENTER);
        text.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        parent.addView(tab, new LinearLayout.LayoutParams(0, -1, 1));
    }

    private void calendar() {
        List<Store.Item> items = store.all();
        LocalDate today = LocalDate.now(VisitParser.SEOUL);
        Set<String> dismissed = dismissedDeadlines(today);
        renderTomorrowBanner(items, today);
        Map<String, Integer> counts = new HashMap<>();
        Set<String> deadlineDays = new HashSet<>();
        Set<String> visitDays = new HashSet<>();
        int activeCount = 0;
        NavigableMap<LocalDate, Integer> dueSoon = new TreeMap<>();
        for (Store.Item item : items) {
            if (!"saved".equals(item.state) || Store.isCompleted(item)) continue;
            if (Store.hasActiveVisit(item)) {
                counts.merge(item.date, 1, Integer::sum);
                visitDays.add(item.date);
            }
            String deadline = deadlineDate(item);
            if ((!deadline.isEmpty() && YearMonth.from(LocalDate.parse(deadline)).equals(month))
                || Store.hasActiveVisit(item) && item.date.startsWith(month.toString() + "-")) activeCount++;
            if (!deadline.isEmpty()) {
                counts.merge(deadline, 1, Integer::sum);
                deadlineDays.add(deadline);
                LocalDate due = LocalDate.parse(deadline);
                if (Store.isUpcomingDeadline(today, due) && !dismissed.contains(deadline)) {
                    dueSoon.merge(due, 1, Integer::sum);
                }
            }
        }
        LinearLayout header = row(content);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout monthSummary = column();
        header.addView(monthSummary, new LinearLayout.LayoutParams(0, -2, 1));
        TextView heading = label(monthSummary, month.getYear() + "년 " + month.getMonthValue() + "월", 22, INK, false);
        heading.setTypeface(getResources().getFont(R.font.pretendard_bold));
        TextView total = label(monthSummary, "총 " + activeCount + "건 진행중", 12, MUTED, true);
        total.setPadding(dp(6), dp(2), dp(6), dp(2));
        total.setBackground(shape(0xfff3efe6));
        TextView prev = monthArrow(false, () -> moveMonth(-1));
        prev.setContentDescription("이전 달");
        header.addView(prev, new LinearLayout.LayoutParams(dp(38), dp(48)));
        Button todayButton = button("오늘로 이동", false, () -> {
            selected = LocalDate.now(VisitParser.SEOUL);
            month = YearMonth.from(selected);
            show();
        });
        todayButton.setTextColor(foregroundColor(GREEN));
        header.addView(todayButton, new LinearLayout.LayoutParams(-2, -2));
        TextView next = monthArrow(true, () -> moveMonth(1));
        next.setContentDescription("다음 달");
        header.addView(next, new LinearLayout.LayoutParams(dp(38), dp(48)));
        HorizontalSwipeLayout calendarCard = new HorizontalSwipeLayout(this::moveMonth);
        LinearLayout card = attachCard(content, calendarCard);
        LinearLayout weekdays = row(card);
        for (String day : new String[]{"일", "월", "화", "수", "목", "금", "토"}) {
            TextView cell = label(weekdays, day, 13, "일".equals(day) ? 0xffc94230 : MUTED, true);
            cell.setLayoutParams(new LinearLayout.LayoutParams(0, dp(32), 1));
            cell.setGravity(Gravity.CENTER);
        }
        int offset = month.atDay(1).getDayOfWeek().getValue() % 7;
        int markerHeight = Math.round(android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_SP, 12, getResources().getDisplayMetrics()));
        int dayRowHeight = dp(36) + 2 * markerHeight;
        for (int index = 0; index < offset + month.lengthOfMonth(); index += 7) {
            LinearLayout week = row(card);
            for (int col = 0; col < 7; col++) {
                int day = index + col - offset + 1;
                LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(0, dayRowHeight, 1);
                if (day < 1 || day > month.lengthOfMonth()) {
                    TextView adjacent = label(week, String.valueOf(month.atDay(1).plusDays(day - 1L).getDayOfMonth()), 14, 0xffb7b9b2, false);
                    adjacent.setGravity(Gravity.CENTER);
                    adjacent.setLayoutParams(layout);
                    continue;
                }
                LocalDate date = month.atDay(day);
                int count = counts.getOrDefault(date.toString(), 0);
                TextView cell = new TextView(this);
                cell.setGravity(Gravity.CENTER);
                cell.setText(String.valueOf(day));
                cell.setIncludeFontPadding(false);
                cell.setMaxLines(1);
                cell.setAutoSizeTextTypeUniformWithConfiguration(9, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
                boolean selectedDay = date.equals(selected);
                boolean todayCell = date.equals(today);
                boolean hasDeadline = deadlineDays.contains(date.toString());
                boolean hasVisit = visitDays.contains(date.toString());
                styleCalendarDay(cell, date, today, selectedDay);
                cell.setContentDescription((todayCell ? "오늘 " : "") + date
                    + (count > 0 ? " 일정 " + count + "건" : "") + (hasDeadline ? ", 마감일 있음" : "")
                    + (hasVisit ? ", 방문예정일 있음" : ""));
                FrameLayout marked = new FrameLayout(this);
                marked.setContentDescription(cell.getContentDescription());
                cell.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                marked.setOnClickListener(view -> { selected = date; show(); });
                int diameter = dp(34);
                marked.addView(cell, new FrameLayout.LayoutParams(diameter, diameter, Gravity.CENTER));
                if (hasDeadline || hasVisit) addCalendarDot(marked, hasDeadline, hasVisit);
                if (count > 1) {
                    TextView countLabel = new TextView(this);
                    countLabel.setText("+" + count);
                    countLabel.setTextSize(9);
                    countLabel.setTextColor(GREEN);
                    countLabel.setIncludeFontPadding(false);
                    countLabel.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                    FrameLayout.LayoutParams countLayout = new FrameLayout.LayoutParams(-2, -2,
                        Gravity.BOTTOM | Gravity.END);
                    countLayout.bottomMargin = dp(2);
                    countLayout.setMarginEnd(dp(4));
                    marked.addView(countLabel, countLayout);
                }
                week.addView(marked, layout);
            }
        }
        LinearLayout legend = row(card);
        legend.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        label(legend, "●", 12, 0xffcf472f, false);
        label(legend, " 마감일    ", 12, MUTED, false);
        label(legend, "●", 12, GREEN, false);
        label(legend, " 방문예정일", 12, MUTED, false);
        Button booking = button("+ 예약 문자 복사하기", false, this::chooseBookingMessagePlatform);
        booking.setTextColor(foregroundColor(GREEN));
        booking.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x264f6655), null, shape(WHITE)));
        PopupStyle.labelSpacing(booking, 12, 6);
        LinearLayout.LayoutParams bookingLayout = new LinearLayout.LayoutParams(-2, -2);
        bookingLayout.gravity = Gravity.END;
        bookingLayout.topMargin = dp(2);
        bookingLayout.bottomMargin = dp(4);
        content.addView(booking, bookingLayout);
        dueSoon.forEach(this::addUpcomingDeadlineBanner);
        HorizontalSwipeLayout dailySection = new HorizontalSwipeLayout(this::moveDay);
        LinearLayout.LayoutParams dailyLayout = new LinearLayout.LayoutParams(-1, -2);
        dailyLayout.topMargin = dp(16);
        content.addView(dailySection, dailyLayout);
        int selectedCount = counts.getOrDefault(selected.toString(), 0);
        LinearLayout dailyHeader = row(dailySection);
        dailyHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView dailyTitle = label(dailyHeader, selected.format(java.time.format.DateTimeFormatter.ofPattern(
            "M월 d일 (E)", Locale.KOREAN)) + " 일정", 18, INK, false);
        dailyTitle.setTypeface(getResources().getFont(R.font.pretendard_bold));
        label(dailyHeader, "  " + selectedCount + "건", 13, MUTED, false);
        List<Store.Item> daily = new ArrayList<>();
        List<Store.Item> deadlines = new ArrayList<>();
        String activeDay = selected.toString();
        for (Store.Item item : items) {
            if (!"saved".equals(item.state) || Store.isCompleted(item)) continue;
            if (Store.hasActiveVisit(item) && activeDay.equals(item.date)) daily.add(item);
            if (activeDay.equals(deadlineDate(item))) deadlines.add(item);
        }
        daily.sort(Comparator.comparing(item -> item.time));
        if (!deadlines.isEmpty()) {
            TextView deadlineHeading = sectionTitle(dailySection, "마감일");
            for (Store.Item item : deadlines) deadlineLine(dailySection, item);
            if (scrollToDeadlines && content.getParent() instanceof ScrollView) {
                ScrollView calendarScroll = (ScrollView) content.getParent();
                deadlineHeading.post(() -> calendarScroll.smoothScrollTo(0,
                    dailySection.getTop() + deadlineHeading.getTop()));
            }
        }
        scrollToDeadlines = false;
        if (!daily.isEmpty()) {
            TextView swipeHint = label(dailyHeader, "좌측으로 밀어 삭제", 12, MUTED, false);
            swipeHint.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
            swipeHint.setGravity(Gravity.END);
            swipeHint.setPaddingRelative(dp(8), 0, 0, 0);
            if (!deadlines.isEmpty()) {
                View divider = new View(this);
                divider.setBackgroundColor(backgroundColor(0xffd4d7d1));
                LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-1, dp(1));
                gap.topMargin = dp(12);
                dailySection.addView(divider, gap);
            }
            sectionTitle(dailySection, "방문 예정일");
            for (Store.Item item : daily) itemCard(item, true);
        }
        if (daily.isEmpty() && deadlines.isEmpty()) addListEmptyState("등록된 일정이 없습니다");
    }

    private void renderTomorrowBanner(List<Store.Item> items, LocalDate today) {
        tomorrowSlot.removeAllViews();
        int count = Store.tomorrowBannerCount(items, today, System.currentTimeMillis(), store.tomorrowHiddenUntil());
        if (count == 0) return;
        LocalDate tomorrow = today.plusDays(1);
        LinearLayout banner = new LinearLayout(this);
        banner.setGravity(Gravity.CENTER_VERTICAL);
        banner.setBackground(shape(0xffe8eee5));
        FrameLayout.LayoutParams layout = new FrameLayout.LayoutParams(-1, -2);
        layout.setMargins(dp(20), dp(10), dp(20), 0);
        tomorrowSlot.addView(banner, layout);

        LinearLayout visitLink = new LinearLayout(this);
        visitLink.setGravity(Gravity.CENTER_VERTICAL);
        visitLink.setPaddingRelative(dp(14), 0, 0, 0);
        visitLink.setMinimumHeight(dp(48));
        banner.addView(visitLink, new LinearLayout.LayoutParams(0, -2, 1));
        VisitBell bell = new VisitBell(this);
        bell.setImageResource(R.drawable.ic_visit_bell);
        bell.setColorFilter(GREEN);
        bell.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        visitLink.addView(bell, new LinearLayout.LayoutParams(dp(20), dp(20)));

        String date = tomorrow.format(java.time.format.DateTimeFormatter.ofPattern("M/d (E)", Locale.KOREAN));
        String summary = "내일 방문 " + count + "건";
        TextView link = label(visitLink, summary + "  ·  " + date, 15, INK, false);
        link.setTypeface(getResources().getFont(R.font.pretendard_semibold));
        link.setSingleLine(true);
        link.setEllipsize(android.text.TextUtils.TruncateAt.END);
        link.setGravity(Gravity.CENTER_VERTICAL);
        link.setPaddingRelative(dp(8), dp(4), 0, dp(4));
        link.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        link.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        visitLink.setContentDescription(summary + ", " + date + " 일정 보기");
        visitLink.setOnClickListener(v -> {
            selected = tomorrow;
            month = YearMonth.from(tomorrow);
            show();
        });

        ImageButton close = new ImageButton(this);
        close.setImageResource(R.drawable.ic_visit_close);
        close.setColorFilter(MUTED);
        close.setBackground(null);
        close.setContentDescription("1일 전 알림 닫기");
        close.setOnClickListener(v -> showPrivate(new AlertDialog.Builder(this)
            .setTitle("1일 전 알림을 닫을까요?")
            .setMessage("24시간 동안 알림이 울리지 않습니다. 방문 1시간 전 알림은 그대로 유지됩니다.")
            .setNegativeButton("취소", null)
            .setPositiveButton("24시간 닫기", (dialog, which) -> {
                store.snoozeTomorrowVisits();
                tomorrowSlot.removeAllViews();
                scheduleCalendarRefresh();
            }).create()));
        banner.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48)));
    }

    private static final class VisitBell extends ImageView {
        private final android.animation.ValueAnimator swing = android.animation.ValueAnimator.ofFloat(0f, 1f);
        private final Runnable ring = this::ring;

        VisitBell(Context context) {
            super(context);
            swing.setDuration(840);
            swing.setInterpolator(new android.view.animation.LinearInterpolator());
            swing.addUpdateListener(frame -> {
                float t = frame.getAnimatedFraction();
                setRotation((float) (-20 * (1 - t) * Math.sin(6 * Math.PI * t)));
            });
        }

        private void ring() {
            if (!isShown() || !android.animation.ValueAnimator.areAnimatorsEnabled()
                    || getContext().getSystemService(android.os.PowerManager.class).isPowerSaveMode()) return;
            setPivotX(getWidth() / 2f);
            setPivotY(getHeight() * 0.13f);
            if (!swing.isRunning()) swing.start();
            postDelayed(ring, 5000);
        }

        @Override public void onVisibilityAggregated(boolean visible) {
            super.onVisibilityAggregated(visible);
            removeCallbacks(ring);
            swing.cancel();
            setRotation(0f);
            if (visible) postDelayed(ring, 350);
        }
    }

    private void addCalendarDot(FrameLayout day, boolean deadline, boolean visit) {
        View marker = new View(this) {
            private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

            @Override protected void onDraw(android.graphics.Canvas canvas) {
                if (deadline && visit) {
                    paint.setColor(0xffcf472f);
                    canvas.drawArc(0, 0, getWidth(), getHeight(), 90, 180, true, paint);
                    paint.setColor(GREEN);
                    canvas.drawArc(0, 0, getWidth(), getHeight(), -90, 180, true, paint);
                } else {
                    paint.setColor(deadline ? 0xffcf472f : GREEN);
                    canvas.drawOval(0, 0, getWidth(), getHeight(), paint);
                }
            }
        };
        marker.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams dot = new FrameLayout.LayoutParams(dp(8), dp(8), Gravity.TOP | Gravity.END);
        dot.topMargin = dp(3);
        dot.setMarginEnd(dp(5));
        day.addView(marker, dot);
    }

    private void addUpcomingDeadlineBanner(LocalDate deadline, int quantity) {
        LinearLayout banner = new LinearLayout(this);
        banner.setGravity(Gravity.CENTER_VERTICAL);
        banner.setMinimumHeight(dp(48));
        banner.setPadding(dp(14), dp(4), dp(14), dp(4));
        banner.setBackground(shape(0xfff4e4e1));
        LinearLayout.LayoutParams space = new LinearLayout.LayoutParams(-1, -2);
        space.bottomMargin = dp(4);
        content.addView(banner, space);
        addRedDot(banner);
        String date = deadline.format(java.time.format.DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN));
        String count = date + " 마감 예정 " + quantity + "건";
        TextView summary = label(banner, count, 15, INK, true);
        summary.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        label(banner, "›", 21, MUTED, false);
        banner.setFocusable(true);
        banner.setContentDescription(count + ", 마감일로 이동");
        banner.setOnClickListener(view -> {
            LocalDate today = LocalDate.now(VisitParser.SEOUL);
            Set<String> dismissed = new HashSet<>(dismissedDeadlines(today));
            dismissed.add(deadline.toString());
            store.prefs().edit().putString(DISMISSED_DEADLINE_DAY, today.toString())
                .putStringSet(DISMISSED_DEADLINES, dismissed).apply();
            selected = deadline;
            month = YearMonth.from(selected);
            scrollToDeadlines = true;
            show();
        });
    }

    private Set<String> dismissedDeadlines(LocalDate today) {
        return today.toString().equals(store.prefs().getString(DISMISSED_DEADLINE_DAY, ""))
            ? store.prefs().getStringSet(DISMISSED_DEADLINES, Collections.emptySet())
            : Collections.emptySet();
    }

    private TextView sectionTitle(LinearLayout parent, String title) {
        TextView heading = label(parent, title, 16, INK, true);
        heading.setPadding(0, dp(12), 0, dp(4));
        heading.setAccessibilityHeading(true);
        return heading;
    }

    private String deadlineDate(Store.Item item) {
        return Store.activeDeadline(item);
    }

    private void deadlineLine(LinearLayout parent, Store.Item item) {
        LinearLayout card = card(parent);
        applyListCardShadow(card, parent);
        LinearLayout header = row(card);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LocalDate due = LocalDate.parse(deadlineDate(item));
        long days = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(VisitParser.SEOUL), due);
        String status = days == 0 ? "캠페인 마감일 오늘"
            : days > 0 ? "캠페인 마감  D-" + days : "캠페인 마감일 지남";
        TextView badge = label(header, status, 14, 0xffbf4231, false);
        badge.setTypeface(getResources().getFont(R.font.pretendard_semibold));
        badge.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        addFulfillmentChip(header, item.fulfillment);
        LinearLayout entry = row(card);
        LinearLayout.LayoutParams entryLayout = (LinearLayout.LayoutParams) entry.getLayoutParams();
        entryLayout.topMargin = dp(8);
        entry.setLayoutParams(entryLayout);
        entry.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout details = column();
        entry.addView(details, new LinearLayout.LayoutParams(0, -2, 1));
        String title = item.title.isEmpty() ? "캠페인" : item.title;
        if (!item.region.isEmpty()) label(details, item.region, 13, MUTED, false);
        label(details, title, 18, INK, false).setTypeface(getResources().getFont(R.font.pretendard_semibold));
        CaptureMetadata.Channel channel = CaptureMetadata.Channel.fromCode(item.channel);
        if (channel != CaptureMetadata.Channel.NONE) label(details, channel.label, 13, MUTED, false);
        if (CampaignPlatform.lookup(item.platform) == CampaignPlatform.SUPERMEMBERS
            && item.reservation != MembershipCapture.Reservation.UNKNOWN) {
            label(details, item.reservation.label, 13, GREEN, true);
        }
        if (!item.note.trim().isEmpty()) label(details, item.note, 13, MUTED, false);
        if (item.fulfillment.hasVisit() && !Store.isVisit(item.type)) {
            label(details, "방문예정일이 필요합니다", 13, MUTED, false);
        }
        Button complete = button("완료", true, () -> confirmCompletion("완료하시겠습니까?", () -> {
            if (!store.completeDeadline(item.id, deadlineDate(item), LocalDate.now(VisitParser.SEOUL))) {
                toast("완료 상태를 저장할 수 없습니다.");
                return;
            }
            VisitReminder.cancel(this, item.id);
            toast("완료목록에 추가했습니다.");
            animateListRemoval(card);
        }));
        complete.setContentDescription(title + " 완료");
        LinearLayout.LayoutParams completeLayout = new LinearLayout.LayoutParams(-2, -2);
        completeLayout.gravity = Gravity.BOTTOM;
        completeLayout.setMarginStart(dp(12));
        entry.addView(complete, completeLayout);
    }

    private void addRedDot(LinearLayout parent) {
        View status = new View(this);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(0xffb53d46);
        status.setBackground(dot);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(9), dp(9));
        size.rightMargin = dp(8);
        parent.addView(status, size);
    }

    private void showAddMenu(View anchor) {
        if (addMenu != null && addMenu.isShowing()) return;
        String[] labels = {"직접 추가", "텍스트로 추가",
            readingCapture ? "캡처 분석 중…" : "캡처 이미지로 추가", "플로팅 캡처 추가"};
        Runnable[] actions = {() -> {
            Store.Item item = new Store.Item();
            item.date = selected.toString();
            edit(item);
        }, this::paste, this::pickCapture, this::explainFloatingCapture};
        addMenu = new DropletActionMenu(this, screenLayer, anchor, darkPalette, labels, actions);
    }

    @Override public void onBackPressed() {
        if (addMenu != null && addMenu.isShowing()) {
            addMenu.dismiss(null);
            return;
        }
        super.onBackPressed();
    }

    private void moveMonth(int delta) {
        month = month.plusMonths(delta);
        LocalDate today = LocalDate.now(VisitParser.SEOUL);
        selected = YearMonth.from(today).equals(month) ? today : month.atDay(1);
        refreshSwipedCalendar();
    }

    private void moveDay(int delta) {
        selected = selected.plusDays(delta);
        month = YearMonth.from(selected);
        refreshSwipedCalendar();
    }

    private void refreshSwipedCalendar() {
        ScrollView scroll = (ScrollView) content.getParent();
        int scrollY = scroll.getScrollY();
        activeSwipeRow = null;
        content.removeAllViews();
        calendar();
        scroll.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                scroll.getViewTreeObserver().removeOnPreDrawListener(this);
                scroll.scrollTo(0, scrollY);
                return true;
            }
        });
    }

    private final class HorizontalSwipeLayout extends LinearLayout {
        private final int slop = ViewConfiguration.get(MainActivity.this).getScaledTouchSlop();
        private final java.util.function.IntConsumer move;
        private float x;
        private float y;
        private boolean swiping;
        private boolean vertical;

        HorizontalSwipeLayout(java.util.function.IntConsumer move) {
            super(MainActivity.this);
            this.move = move;
            setOrientation(VERTICAL);
            setClickable(true);
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                x = event.getX();
                y = event.getY();
                swiping = false;
                vertical = false;
            } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE && lockHorizontalSwipe(event)) {
                return true;
            }
            return super.onInterceptTouchEvent(event);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_MOVE && (swiping || lockHorizontalSwipe(event))) return true;
            if (swiping && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)) {
                swiping = false;
                getParent().requestDisallowInterceptTouchEvent(false);
                float distance = event.getX() - x;
                if (action == MotionEvent.ACTION_UP && Math.abs(distance) >= dp(48)) move.accept(distance < 0 ? 1 : -1);
                return true;
            }
            return super.onTouchEvent(event);
        }

        private boolean lockHorizontalSwipe(MotionEvent event) {
            float width = Math.abs(event.getX() - x);
            float height = Math.abs(event.getY() - y);
            if (height > slop && width < height * 1.25f) vertical = true;
            if (vertical || width <= slop || width < height * 1.25f) return false;
            swiping = true;
            getParent().requestDisallowInterceptTouchEvent(true);
            return true;
        }
    }

    private void inbox() {
        List<Store.Item> pending = store.all();
        pending.removeIf(item -> !Store.needsInbox(item));
        if (!showCompleted && pendingFulfillment != 0) {
            Store.Fulfillment mode = Store.Fulfillment.values()[pendingFulfillment - 1];
            pending.removeIf(item -> item.fulfillment != mode);
        }
        List<Completion> completed = showCompleted ? completionRows(completionMonth, completionAnnual)
            : Collections.emptyList();
        addCompletionHeader(showCompleted ? completed.size() : pending.size());
        if (showCompleted) {
            completedList(completed);
            return;
        }
        Collections.reverse(pending);
        for (Store.Item item : pending) itemCard(item);
        if (pending.isEmpty()) addListEmptyState(pendingFulfillment == 0
            ? "확인할 일정이 없습니다." : "선택한 제공방식의 일정이 없습니다.");
    }

    private void addCompletionHeader(int periodCount) {
        android.content.res.Configuration config =
            new android.content.res.Configuration(getResources().getConfiguration());
        config.uiMode = (config.uiMode & ~android.content.res.Configuration.UI_MODE_NIGHT_MASK)
            | (darkPalette ? android.content.res.Configuration.UI_MODE_NIGHT_YES
                : android.content.res.Configuration.UI_MODE_NIGHT_NO);
        View header = LayoutInflater.from(createConfigurationContext(config))
            .inflate(R.layout.layout_completed_top_header, content, false);
        content.addView(header);
        TextView pending = header.findViewById(R.id.completed_pending_tab);
        TextView done = header.findViewById(R.id.completed_done_tab);
        bindCompletionSegment(pending, !showCompleted, true, () -> switchInboxTab(false));
        bindCompletionSegment(done, showCompleted, true, () -> switchInboxTab(true));
        TextView sort = header.findViewById(R.id.completed_sort);
        int completionVisibility = showCompleted ? View.VISIBLE : View.GONE;
        header.findViewById(R.id.completed_period_controls).setVisibility(completionVisibility);
        header.findViewById(R.id.completed_export_heading).setVisibility(completionVisibility);
        header.findViewById(R.id.completed_export_actions).setVisibility(completionVisibility);
        TextView summary = header.findViewById(R.id.completed_summary);
        if (!showCompleted) {
            summary.setText("확인대기 " + periodCount + "건");
            bindPendingFulfillment(sort);
            return;
        }

        sort.setText(completionOldestFirst ? "오래된순 ▾" : "최신순 ▾");
        sort.setContentDescription("완료일 정렬, " + (completionOldestFirst ? "오래된순" : "최신순"));
        sort.setOnClickListener(view -> showPrivate(new AlertDialog.Builder(this).setTitle("완료일 정렬")
            .setSingleChoiceItems(new String[]{"최신순", "오래된순"}, completionOldestFirst ? 1 : 0, (picker, index) -> {
                completionOldestFirst = index == 1;
                picker.dismiss();
                show();
            }).setNegativeButton("닫기", null).create()));

        bindCompletionSegment(header.findViewById(R.id.completed_monthly), !completionAnnual, false,
            () -> { completionAnnual = false; show(); });
        bindCompletionSegment(header.findViewById(R.id.completed_annual), completionAnnual, false,
            () -> { completionAnnual = true; show(); });
        View previous = header.findViewById(R.id.completed_previous);
        View next = header.findViewById(R.id.completed_next);
        previous.setContentDescription(completionAnnual ? "이전 연도" : "이전 완료 월");
        next.setContentDescription(completionAnnual ? "다음 연도" : "다음 완료 월");
        previous.setOnClickListener(view -> { completionMonth = completionMonth.minusMonths(completionAnnual ? 12 : 1); show(); });
        next.setOnClickListener(view -> { completionMonth = completionMonth.plusMonths(completionAnnual ? 12 : 1); show(); });
        ((TextView) header.findViewById(R.id.completed_date)).setText(Completion.periodLabel(completionMonth, completionAnnual));
        String period = completionAnnual ? completionMonth.getYear() + "년" : completionMonth.getMonthValue() + "월";
        summary.setText("완료 건수 " + periodCount + "건");
        bindCompletionExport(header.findViewById(R.id.completed_excel), "Excel 저장", "상세 일정 내역",
            R.drawable.ic_completed_excel, EXPORT_EXCEL, periodCount > 0);
        bindCompletionExport(header.findViewById(R.id.completed_pdf), "PDF 저장", period + " 활동 요약",
            R.drawable.ic_completed_pdf, EXPORT_PDF, periodCount > 0);
    }

    private void bindPendingFulfillment(TextView picker) {
        Store.Fulfillment[] modes = Store.Fulfillment.values();
        String[] labels = new String[modes.length + 1];
        labels[0] = "전체";
        for (int i = 0; i < modes.length; i++) labels[i + 1] = modes[i].label;
        picker.setText((pendingFulfillment == 0 ? "제공방식" : labels[pendingFulfillment]) + " ▾");
        picker.setContentDescription("제공방식, " + labels[pendingFulfillment]);
        picker.setOnClickListener(view -> showPrivate(new AlertDialog.Builder(this)
            .setTitle("제공방식 선택").setSingleChoiceItems(labels, pendingFulfillment, (dialog, index) -> {
                pendingFulfillment = index;
                dialog.dismiss();
                show();
            }).setNegativeButton("닫기", null).create()));
    }

    private void bindCompletionSegment(TextView segment, boolean selected, boolean elevated, Runnable action) {
        segment.setSelected(selected);
        if (selected) segment.setTextColor(elevated ? WHITE : segment.getContext().getColor(R.color.completed_text));
        if (selected && elevated) segment.setElevation(dp(2));
        segment.setOnClickListener(view -> { if (!selected) action.run(); });
    }

    private void switchInboxTab(boolean completed) {
        showCompleted = completed;
        show();
        View selectedTab = content.findViewById(completed ? R.id.completed_done_tab : R.id.completed_pending_tab);
        if (selectedTab == null || !android.animation.ValueAnimator.areAnimatorsEnabled()) return;
        selectedTab.setScaleX(0.93f);
        selectedTab.setScaleY(0.88f);
        selectedTab.animate().scaleX(1f).scaleY(1f).setDuration(280)
            .setInterpolator(new android.view.animation.OvershootInterpolator(1.1f)).start();
    }

    private void bindCompletionExport(View card, String title, String subtitle, int icon, int format, boolean enabled) {
        ((ImageView) card.findViewById(R.id.completed_export_icon)).setImageResource(icon);
        ((TextView) card.findViewById(R.id.completed_export_title)).setText(title);
        ((TextView) card.findViewById(R.id.completed_export_subtitle)).setText(subtitle);
        card.setContentDescription(title + ", " + subtitle);
        card.setOnClickListener(view -> requestExport(format));
        card.setEnabled(enabled);
        card.setAlpha(enabled ? 1f : 0.5f);
    }

    private List<Completion> completionRows(YearMonth period, boolean annual) {
        List<Completion> rows = store.completions(period, annual);
        if (completionOldestFirst) Collections.reverse(rows);
        return rows;
    }

    private void completedList(List<Completion> completed) {
        if (completed.isEmpty()) {
            addListEmptyState("선택한 기간에 완료한 체험단이 없습니다.");
            return;
        }
        for (Completion item : completed) {
            LinearLayout entry = swipeCardBody();
            TextView title = label(entry, item.title, 17, INK, false);
            title.setTypeface(getResources().getFont(R.font.pretendard_semibold));
            label(entry, item.fulfillment + "  ·  " + item.platform, 14, MUTED, false);
            label(entry, "마감일 " + item.deadline + "  ·  완료일 " + item.completedOn, 14, MUTED, false);
            Button restore = button("완료 취소", false, () -> confirmCompletion("완료를 취소하시겠습니까?", () -> {
                Store.Item restored = store.restoreCompletion(item);
                if (restored == null) {
                    toast("원래 일정을 확인할 수 없거나 저장에 실패했습니다.");
                    return;
                }
                VisitReminder.schedule(this, restored);
                toast("일정을 다시 진행 중으로 되돌렸습니다.");
                animateListRemoval((View) entry.getParent());
            }));
            restore.setContentDescription(item.title + " 완료 취소");
            attachCardActions(entry, restore, target -> confirmCompletionDelete(item, target), null);
        }
    }

    private void addListEmptyState(String message) {
        LinearLayout state = column();
        state.setGravity(Gravity.CENTER);
        state.setMinimumHeight(dp(156));
        state.setPadding(dp(16), dp(16), dp(16), dp(16));
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_list_empty);
        icon.setColorFilter(MUTED);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        state.addView(icon, new LinearLayout.LayoutParams(dp(42), dp(42)));
        TextView text = label(state, message, 15, MUTED, false);
        text.setGravity(Gravity.CENTER);
        text.setPadding(0, dp(10), 0, 0);
        content.addView(state, new LinearLayout.LayoutParams(-1, -2, 1));
    }

    private void confirmCompletionDelete(Completion item, View card) {
        showDeleteConfirmation("삭제하시겠습니까?", "완료목록과 새로 내보내는 파일에서 이 기록을 삭제합니다.", () -> {
                if (store.discardCompletion(item)) animateListRemoval(card);
                else toast("완료 기록을 삭제할 수 없습니다.");
        });
    }

    private void requestExport(int format) {
        boolean pdf = format == EXPORT_PDF;
        Intent save = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType(pdf ? "application/pdf" : "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
            .putExtra(Intent.EXTRA_TITLE, "체험단-완료목록-"
                + (completionAnnual ? completionMonth.getYear() : completionMonth.toString())
                + (pdf ? ".pdf" : ".xlsx"));
        try {
            startActivityForResult(save, format);
        } catch (ActivityNotFoundException unavailable) {
            toast("파일을 저장할 위치를 열 수 없습니다.");
        }
    }

    private void exportCompletions(Uri destination, int format) {
        YearMonth requested = completionMonth;
        boolean annual = completionAnnual;
        List<Completion> entries = completionRows(requested, annual);
        if (entries.isEmpty()) { toast("선택한 기간에 내보낼 완료 기록이 없습니다."); return; }
        ContentResolver documents = getContentResolver();
        new Thread(() -> {
            boolean written = false;
            try (java.io.OutputStream output = documents.openOutputStream(destination, "wt")) {
                if (output == null) throw new java.io.IOException("Document destination unavailable");
                if (format == EXPORT_PDF) CompletionPdf.write(output, requested, annual, entries);
                else CompletionWorkbook.write(output, requested, annual, entries);
                written = true;
            } catch (java.io.IOException | RuntimeException unavailable) {
                written = false;
            }
            boolean success = written;
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) toast(success ? "완료목록 파일을 저장했습니다." : "파일을 저장할 수 없습니다.");
            });
        }, "completion-export").start();
    }

    private void itemCard(Store.Item item) {
        itemCard(item, false);
    }

    private void itemCard(Store.Item item, boolean calendarCard) {
        boolean draft = "draft".equals(item.state);
        boolean missingVisit = Store.needsVisitDate(item);
        LinearLayout area = swipeCardBody();
        if (calendarCard) {
            LinearLayout badgeRow = row(area);
            badgeRow.setGravity(Gravity.TOP);
            area.setBackground(shape(0xffe6ede2));
            LinearLayout statusSlot = column();
            badgeRow.addView(statusSlot, new LinearLayout.LayoutParams(0, -2, 1));
            boolean todayVisit = item.date.equals(LocalDate.now(VisitParser.SEOUL).toString());
            String visitStatus = (todayVisit ? "오늘 방문 예정" : "방문예정")
                + (item.time.isEmpty() ? "" : "  " + item.time);
            TextView badge = listChip(statusSlot, visitStatus, 14, WHITE,
                todayVisit ? 0xffb33e32 : GREEN, Color.TRANSPARENT);
            LinearLayout.LayoutParams badgeLayout = new LinearLayout.LayoutParams(-2, -2);
            badgeLayout.bottomMargin = dp(8);
            badge.setLayoutParams(badgeLayout);
            addFulfillmentChip(badgeRow, item.fulfillment);
        }
        boolean canOpenMap = item.fulfillment.hasVisit()
            && !item.title.trim().isEmpty() && !draft && !missingVisit;
        LinearLayout titleRow = row(area);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView businessTitle = label(titleRow,
            item.title.trim().isEmpty() ? item.source + "에서 가져온 일정" : item.title, 17, INK, false);
        businessTitle.setTypeface(getResources().getFont(R.font.pretendard_semibold));
        businessTitle.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        if (!calendarCard) addFulfillmentChip(titleRow, item.fulfillment);
        if (canOpenMap) {
            ImageButton map = editorIcon(R.drawable.ic_editor_map, "네이버 지도에서 검색");
            map.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x33ffffff), shape(0xff008f46), null));
            map.setOnClickListener(view -> searchMap(item.title.trim()));
            addEditorIcon(titleRow, map);
        }
        CampaignPlatform platform = CampaignPlatform.lookup(item.platform);
        if (calendarCard && (!platform.packageName.isEmpty() || !platform.website.isEmpty())) {
            ImageButton shortcut = platformShortcut(platform.label + " 바로가기");
            shortcut.setOnClickListener(view -> openPlatform(platform));
            addEditorIcon(titleRow, shortcut);
        }
        if (platform != CampaignPlatform.NONE) {
            label(area, platform == CampaignPlatform.CUSTOM ? item.customPlatform : platform.label, 14, MUTED, false);
        }
        CaptureMetadata.Channel channel = CaptureMetadata.Channel.fromCode(item.channel);
        if (channel != CaptureMetadata.Channel.NONE) label(area, channel.label, 14, MUTED, false);
        if (!calendarCard && !"리뷰 마감".equals(item.type)) {
            label(area, item.type + "  ·  " + (item.date.isEmpty() ? "날짜 확인 필요" : item.date)
                + (item.time.isEmpty() ? "" : " " + item.time), 14, MUTED, false);
        }
        String deadline = "리뷰 마감".equals(item.type) ? item.date : item.deadline;
        if (missingVisit || item.noDeadline || (draft && (!deadline.isEmpty() || "리뷰 마감".equals(item.type)))) {
            label(area, "캠페인 마감일  ·  " + (item.noDeadline ? "없음" : deadline.isEmpty() ? "날짜 확인 필요" : deadline),
                14, MUTED, false);
        }
        String dateNotice = Store.captureDateNotice(item);
        if (!dateNotice.isEmpty()) {
            label(area, dateNotice, 14, 0xffa12834, true);
        } else if (item.fulfillment.hasVisit() && missingVisit) {
            label(area, "방문 예정일이 필요합니다", 14, 0xffa12834, true);
        }
        if (!item.region.isEmpty()) label(area, item.region, 14, MUTED, false);
        if (canOpenMap && !item.latitude.isEmpty() && !item.longitude.isEmpty()) {
            action(area, "네이버 지도 길찾기 · 대중교통", false, () -> startRoute(item, "public"));
            action(area, "다른 이동 수단", false, () -> chooseRoute(item));
        }
        Button editButton = button(draft ? "검토하기" : "일정 편집", draft, () -> edit(item));
        attachCardActions(area, editButton, target -> confirmDelete(item, target), calendarCard ? item : null);
    }

    private void attachCardActions(LinearLayout area, Button action,
            java.util.function.Consumer<View> onDelete, Store.Item visit) {
        FrameLayout actions = new FrameLayout(this);
        LinearLayout.LayoutParams actionLayout = new LinearLayout.LayoutParams(-1, -2);
        actionLayout.topMargin = dp(12);
        area.addView(actions, actionLayout);
        LinearLayout buttons = new LinearLayout(this);
        actions.addView(buttons, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL));
        buttons.addView(action, new LinearLayout.LayoutParams(0, -2, 1));
        SwipeRow card = new SwipeRow(area, onDelete, actions, buttons);
        if (visit != null) addVisitCompletionButton(buttons, card, visit);
        attachSwipeCard(card, area);
    }

    private void addVisitCompletionButton(LinearLayout buttons, View card, Store.Item item) {
        Instant available = Store.visitCompletionTime(item);
        if (available == null) return;
        Button complete = button("방문 완료", true, () -> confirmCompletion("방문을 완료하시겠습니까?", () -> {
            if (!store.completeVisit(item.id, item.date, item.time, Instant.now())) {
                toast("방문 완료 상태를 저장할 수 없습니다.");
                return;
            }
            VisitReminder.cancel(this, item.id);
            animateListRemoval(card);
        }));
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-2, -2);
        layout.setMarginStart(dp(8));
        buttons.addView(complete, layout);
        long delay = Duration.between(Instant.now(), available).toMillis();
        if (delay <= 0) return;
        complete.setVisibility(View.GONE);
        Runnable reveal = () -> complete.setVisibility(View.VISIBLE);
        complete.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) {
                view.postDelayed(reveal, Math.max(0, Duration.between(Instant.now(), available).toMillis() + 1));
            }
            @Override public void onViewDetachedFromWindow(View view) { view.removeCallbacks(reveal); }
        });
    }

    private void animateListRemoval(View card) {
        card.setEnabled(false);
        jellyOut(card, true, () -> {
            if (!card.isAttachedToWindow()) return;
            ScrollView previous = (ScrollView) content.getParent();
            int position = previous.getScrollY();
            show();
            ScrollView current = (ScrollView) content.getParent();
            current.post(() -> current.scrollTo(0, position));
        });
    }

    private void confirmCompletion(String title, Runnable action) {
        showPrivate(new AlertDialog.Builder(this).setTitle(title)
            .setNegativeButton("취소", null)
            .setPositiveButton("확인", (dialog, which) -> action.run()).create());
    }

    private void jellyOut(View view, boolean collapse, Runnable finished) {
        if (!android.animation.ValueAnimator.areAnimatorsEnabled() || !view.isAttachedToWindow()
            || view.getHeight() == 0) {
            finished.run();
            return;
        }
        int height = view.getHeight();
        view.animate().scaleX(1.035f).scaleY(0.93f).setDuration(85)
            .setInterpolator(new android.view.animation.DecelerateInterpolator()).withEndAction(() -> {
                android.animation.ValueAnimator exit = android.animation.ValueAnimator.ofFloat(0f, 1f);
                exit.setDuration(240);
                exit.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
                exit.addUpdateListener(animation -> {
                    float progress = (float) animation.getAnimatedValue();
                    view.setScaleX(1.035f - 0.18f * progress);
                    view.setScaleY(0.93f - 0.35f * progress);
                    view.setAlpha(1f - progress);
                    if (collapse) {
                        ViewGroup.LayoutParams params = view.getLayoutParams();
                        params.height = Math.round(height * (1f - progress));
                        view.setLayoutParams(params);
                    }
                });
                exit.addListener(new android.animation.AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(android.animation.Animator animation) { finished.run(); }
                });
                exit.start();
            }).start();
    }

    private void addFulfillmentChip(LinearLayout header, Store.Fulfillment mode) {
        int textColor;
        int background;
        switch (mode) {
            case TAKEOUT: textColor = 0xff74501f; background = 0xffffefce; break;
            case DELIVERY: textColor = 0xff3e526d; background = 0xffe4edf8; break;
            case HOME: textColor = 0xff644579; background = 0xfff1e7f7; break;
            default: textColor = 0xff385440; background = 0xffdcebdd; break;
        }
        TextView chip = listChip(header, mode.label, 12, textColor, background, textColor);
        LinearLayout.LayoutParams format = new LinearLayout.LayoutParams(-2, -2);
        format.setMarginStart(dp(8));
        chip.setLayoutParams(format);
    }

    private TextView listChip(LinearLayout parent, String value, int size, int textColor,
                              int background, int borderColor) {
        TextView chip = label(parent, value, size, textColor, false);
        chip.setTypeface(getResources().getFont(R.font.pretendard_semibold));
        chip.setPadding(dp(9), dp(4), dp(9), dp(4));
        GradientDrawable outline = shape(background);
        if (borderColor != Color.TRANSPARENT) outline.setStroke(dp(1), borderColor);
        chip.setBackground(outline);
        return chip;
    }

    private LinearLayout swipeCardBody() {
        LinearLayout area = column();
        area.setBackground(shape(SURFACE));
        area.setPadding(dp(12), dp(10), dp(12), dp(10));
        return area;
    }

    private void attachSwipeCard(SwipeRow swipeRow, View cardBody) {
        LinearLayout.LayoutParams rowLayout = new LinearLayout.LayoutParams(-1, -2);
        rowLayout.setMargins(0, dp(8), 0, dp(8));
        swipeRow.setBackground(cardBody.getBackground().getConstantState().newDrawable());
        applyListCardShadow(swipeRow, content);
        content.addView(swipeRow, rowLayout);
    }

    private void applyListCardShadow(View card, ViewGroup parent) {
        card.setElevation(dp(1));
        int shadowColor = 0xe6000000; // 90% of the previous shadow opacity.
        card.setOutlineAmbientShadowColor(shadowColor);
        card.setOutlineSpotShadowColor(shadowColor);
        parent.setClipToPadding(false);
        content.setClipToPadding(false);
        content.setClipChildren(false);
    }

    private final class SwipeRow extends FrameLayout {
        private final ImageButton delete;
        private final View actionRow;
        private final int slop = ViewConfiguration.get(MainActivity.this).getScaledTouchSlop();
        private final int revealWidth = dp(64);
        private float downX;
        private float downY;
        private float startOffset;
        private boolean dragging;
        private boolean vertical;
        private boolean open;

        SwipeRow(View card, java.util.function.Consumer<View> onDelete, FrameLayout inlineActions, View actionRow) {
            super(MainActivity.this);
            this.actionRow = actionRow;
            setClickable(true);
            addView(card, new FrameLayout.LayoutParams(-1, -2));
            delete = new ImageButton(MainActivity.this);
            delete.setImageResource(R.drawable.ic_trash);
            delete.setColorFilter(WHITE);
            delete.setContentDescription("삭제");
            delete.setOnClickListener(view -> onDelete.accept(this));
            delete.setStateListAnimator(null);
            GradientDrawable droplet = shape(0xffae4a51);
            float round = dp(26);
            droplet.setCornerRadii(new float[]{round, round, dp(9), dp(9), round, round, round, round});
            delete.setBackground(droplet);
            int deleteSize = dp(48);
            FrameLayout.LayoutParams size = new FrameLayout.LayoutParams(deleteSize, deleteSize,
                Gravity.RIGHT | Gravity.CENTER_VERTICAL);
            inlineActions.addView(delete, size);
            delete.setVisibility(INVISIBLE);
            delete.setEnabled(false);
            delete.setTranslationX(revealWidth);
            setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override public void onInitializeAccessibilityNodeInfo(View host,
                    android.view.accessibility.AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                        android.view.accessibility.AccessibilityNodeInfo.ACTION_DISMISS, "삭제"));
                }
                @Override public boolean performAccessibilityAction(View host, int action, Bundle args) {
                    if (action != android.view.accessibility.AccessibilityNodeInfo.ACTION_DISMISS) {
                        return super.performAccessibilityAction(host, action, args);
                    }
                    onDelete.accept(SwipeRow.this);
                    return true;
                }
            });
        }

        @Override public boolean onInterceptTouchEvent(android.view.MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                downX = event.getX();
                downY = event.getY();
                dragging = false;
                vertical = false;
            } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE && beginDrag(event)) {
                dragTo(event.getX());
                return true;
            }
            return super.onInterceptTouchEvent(event);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_MOVE && (dragging || beginDrag(event))) {
                dragTo(event.getX());
                return true;
            }
            if (dragging && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)) {
                if (action == MotionEvent.ACTION_UP) dragTo(event.getX());
                boolean reveal = action == MotionEvent.ACTION_CANCEL ? open : delete.getTranslationX() < revealWidth / 2f;
                dragging = false;
                getParent().requestDisallowInterceptTouchEvent(false);
                settle(reveal);
                return true;
            }
            return super.onTouchEvent(event);
        }

        private boolean beginDrag(MotionEvent event) {
            float dx = event.getX() - downX;
            float dy = Math.abs(event.getY() - downY);
            if (dy > slop && Math.abs(dx) < dy * 1.25f) vertical = true;
            if (vertical || Math.abs(dx) <= slop || Math.abs(dx) < dy * 1.25f
                || (dx > 0 && !open && delete.getTranslationX() >= revealWidth)) return false;
            if (dx < 0) claimOpenRow();
            delete.animate().cancel();
            startOffset = delete.getTranslationX();
            delete.setVisibility(VISIBLE);
            delete.setEnabled(false);
            dragging = true;
            getParent().requestDisallowInterceptTouchEvent(true);
            return true;
        }

        private void dragTo(float x) {
            float offset = Math.max(0, Math.min(revealWidth, startOffset + x - downX));
            float progress = 1f - offset / revealWidth;
            delete.setTranslationX(offset);
            delete.setAlpha(progress);
            delete.setScaleX(0.72f + 0.28f * progress);
            delete.setScaleY(0.72f + 0.28f * progress);
            resizeActionRow();
        }

        private void resizeActionRow() {
            int margin = Math.max(0, Math.min(revealWidth, Math.round(revealWidth - delete.getTranslationX())));
            FrameLayout.LayoutParams layout = (FrameLayout.LayoutParams) actionRow.getLayoutParams();
            if (layout.rightMargin == margin) return;
            layout.rightMargin = margin;
            actionRow.setLayoutParams(layout);
        }

        private void settle(boolean reveal) {
            delete.animate().cancel();
            delete.setEnabled(false);
            open = reveal;
            if (reveal) claimOpenRow();
            if (!reveal && activeSwipeRow == this) activeSwipeRow = null;
            android.animation.TimeInterpolator easing = reveal ? new android.view.animation.OvershootInterpolator(1.6f)
                : new android.view.animation.AnticipateInterpolator(1.5f);
            delete.animate().translationX(reveal ? 0 : revealWidth)
                .scaleX(reveal ? 1f : 0.72f).scaleY(reveal ? 1f : 0.72f)
                .alpha(reveal ? 1f : 0f).setDuration(240).setInterpolator(easing)
                .setUpdateListener(animation -> resizeActionRow()).withEndAction(() -> {
                delete.setVisibility(reveal ? VISIBLE : INVISIBLE);
                delete.setEnabled(reveal);
                resizeActionRow();
            }).start();
        }

        private void claimOpenRow() {
            if (activeSwipeRow == this) return;
            SwipeRow previous = activeSwipeRow;
            activeSwipeRow = this;
            if (previous != null) previous.settle(false);
        }
    }

    private void confirmDelete(Store.Item item, View card) {
        boolean visit = "saved".equals(item.state) && Store.isVisit(item.type);
        String message = visit && !item.deadline.isEmpty() ? "방문 일정과 연결된 캠페인 마감일을 함께 삭제합니다."
            : "이 일정을 목록에서 삭제합니다.";
        showDeleteConfirmation("삭제하시겠습니까?", message, () -> {
            boolean discarded;
            savingRemoval = true;
            try {
                discarded = store.discard(item);
            } finally {
                savingRemoval = false;
            }
            if (discarded) {
                VisitReminder.cancel(this, item.id);
                animateListRemoval(card);
            } else toast("변경을 저장할 수 없습니다.");
        });
    }

    private void showDeleteConfirmation(String title, String message, Runnable onDelete) {
        LinearLayout body = dialogBody();
        label(body, PopupStyle.sentences(message), 16, INK, false);
        LinearLayout footer = row(body);
        footer.setPadding(0, dp(16), 0, dp(8));
        Button cancel = button("취소", false, () -> {});
        Button delete = button("삭제", true, () -> {});
        styleEditorButton(cancel, false);
        styleEditorButton(delete, true);
        footer.addView(cancel, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams deleteLayout = new LinearLayout.LayoutParams(0, -2, 1);
        deleteLayout.setMarginStart(dp(12));
        footer.addView(delete, deleteLayout);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title).setView(scroll(body)).create();
        cancel.setOnClickListener(view -> dialog.dismiss());
        delete.setOnClickListener(view -> {
            delete.setEnabled(false);
            cancel.setEnabled(false);
            dialog.dismiss();
            onDelete.run();
        });
        showPrivate(dialog);
    }

    private void paste() {
        EditText input = field("보낸 문자 내용", "", 4000);
        input.setMinLines(3);
        LinearLayout area = dialogBody();
        action(area, "보낸 문자 붙여넣기", false, () -> {
            android.content.ClipboardManager clipboard = getSystemService(android.content.ClipboardManager.class);
            ClipData clip = clipboard == null ? null : clipboard.getPrimaryClip();
            CharSequence message = clip == null || clip.getItemCount() == 0 ? null : clip.getItemAt(0).getText();
            if (message == null || message.toString().trim().isEmpty()) {
                toast("복사된 문자가 없습니다.");
                return;
            }
            input.setText(message);
            input.setSelection(input.length());
        });
        area.addView(input);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("텍스트로 추가").setView(scroll(area))
            .setPositiveButton("분석하기", (clicked, which) -> importMessage(input.getText().toString(), true))
            .setNegativeButton("닫기", null).create();
        showPrivate(dialog);
    }

    private void chooseBookingMessagePlatform() {
        CampaignPlatform[] options = Arrays.stream(CampaignPlatform.values())
            .filter(platform -> platform != CampaignPlatform.NONE)
            .toArray(CampaignPlatform[]::new);
        String[] labels = Arrays.stream(options).map(platform -> platform.label).toArray(String[]::new);
        LinearLayout area = dialogBody();
        label(area, "캠페인 플랫폼", 14, MUTED, true);
        android.content.SharedPreferences prefs = store.prefs();
        int[] selection = {0};
        for (int i = 0; i < options.length; i++) {
            if (options[i].name().equals(prefs.getString("booking_platform", ""))) selection[0] = i;
        }
        Button platformButton = button(labels[selection[0]] + " ▾", false, () -> {});
        area.addView(platformButton, new LinearLayout.LayoutParams(-1, -2));
        EditText customPlatform = field("플랫폼 이름 입력", prefs.getString("booking_custom_platform", ""), 60);
        customPlatform.setSingleLine(true);
        area.addView(customPlatform, new LinearLayout.LayoutParams(-1, -2));
        Runnable updateCustomVisibility = () -> customPlatform.setVisibility(
            options[selection[0]] == CampaignPlatform.CUSTOM ? View.VISIBLE : View.GONE);
        updateCustomVisibility.run();

        java.util.function.Supplier<String> platformName = () -> options[selection[0]] == CampaignPlatform.CUSTOM
            ? customPlatform.getText().toString().trim() : labels[selection[0]];
        int[] people = {2};
        LocalDateTime[] visitDateTime = {BookingMessage.halfHour(LocalDateTime.now(VisitParser.SEOUL))};
        label(area, "예약 전화번호 (선택)", 14, MUTED, true);
        EditText phone = field("받는 사람 전화번호", "", 32);
        phone.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        phone.setSingleLine(true);
        area.addView(phone, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout visitRow = row(area);
        visitRow.setBaselineAligned(false);
        LinearLayout guestField = column();
        LinearLayout dateTimeField = column();
        visitRow.addView(guestField, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams dateTimeLayout = new LinearLayout.LayoutParams(0, -2, 2);
        dateTimeLayout.setMarginStart(dp(8));
        visitRow.addView(dateTimeField, dateTimeLayout);
        label(guestField, "방문 인원", 14, MUTED, true);
        label(dateTimeField, "방문 일시", 14, MUTED, true);
        Button guestButton = button(people[0] + "명 ▾", false, () -> {});
        guestField.addView(guestButton, new LinearLayout.LayoutParams(-1, -2));
        Button dateTimeButton = button("", false, () -> {});
        dateTimeButton.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        dateTimeButton.setSingleLine(false);
        dateTimeButton.setMaxLines(2);
        dateTimeField.addView(dateTimeButton, new LinearLayout.LayoutParams(-1, -2));
        java.time.format.DateTimeFormatter compactDateTime =
            java.time.format.DateTimeFormatter.ofPattern("M월 d일 HH:mm", Locale.KOREAN);
        Runnable refreshDateTimeButton = () -> {
            dateTimeButton.setText(visitDateTime[0].format(compactDateTime));
            dateTimeButton.setContentDescription("방문 날짜 및 시간 선택, " + BookingMessage.visitLabel(visitDateTime[0]));
        };
        refreshDateTimeButton.run();

        java.util.function.Supplier<BookingMessage> template = () -> new BookingMessage(
            options[selection[0]], platformName.get(), visitDateTime[0], people[0],
            prefs.getString(BookingMessage.NAME, ""), prefs.getString(BookingMessage.NICKNAME, ""));
        BookingMessage[] generated = {template.get()};
        EditText message = new EditText(this);
        message.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        message.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        message.setHint("예약 문자 내용 입력");
        message.setGravity(Gravity.TOP | Gravity.START);
        message.setTextSize(15);
        message.setTextColor(foregroundColor(INK));
        message.setPadding(dp(12), dp(12), dp(12), dp(12));
        message.setBackground(shape(0xfff8f5ec));
        message.setText(generated[0].format(prefs.getString(BookingMessage.URL, ""),
            prefs.getString(BookingMessage.INQUIRY, "")));
        LinearLayout.LayoutParams messageLayout = new LinearLayout.LayoutParams(-1, -2);
        messageLayout.topMargin = dp(12);
        area.addView(message, messageLayout);

        Runnable refreshMessage = () -> {
            BookingMessage next = template.get();
            String draft = message.getText().toString();
            String updated = next.updateDraft(draft, generated[0], prefs.getString(BookingMessage.INQUIRY, ""));
            if (!draft.equals(updated)) message.setText(updated);
            generated[0] = next;
        };
        String[] guestOptions = new String[10];
        for (int i = 0; i < guestOptions.length; i++) guestOptions[i] = (i + 1) + "명";
        guestButton.setOnClickListener(view -> showPrivate(new AlertDialog.Builder(this).setTitle("방문 인원 선택")
            .setSingleChoiceItems(guestOptions, people[0] - 1, (dialog, index) -> {
                people[0] = index + 1;
                guestButton.setText(guestOptions[index] + " ▾");
                refreshMessage.run();
                dialog.dismiss();
            }).setNegativeButton("닫기", null).create()));
        dateTimeButton.setOnClickListener(view -> pickBookingVisitDateTime(visitDateTime[0], dateTime -> {
            visitDateTime[0] = dateTime;
            refreshDateTimeButton.run();
            refreshMessage.run();
        }));
        customPlatform.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(android.text.Editable s) { refreshMessage.run(); }
        });
        platformButton.setOnClickListener(view -> showPrivate(new AlertDialog.Builder(this)
            .setTitle("캠페인 플랫폼 선택").setSingleChoiceItems(labels, selection[0], (dialog, index) -> {
                selection[0] = index;
                platformButton.setText(labels[index] + " ▾");
                updateCustomVisibility.run();
                refreshMessage.run();
                dialog.dismiss();
                if (options[index] == CampaignPlatform.CUSTOM) customPlatform.requestFocus();
            }).setNegativeButton("닫기", null).create()));
        area.setFocusableInTouchMode(true);
        area.requestFocus();
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("예약 문자 복사")
            .setView(scroll(area)).setNegativeButton("닫기", null).setPositiveButton("문자 복사하기", null).create();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setGravity(Gravity.CENTER);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
        showPrivate(dialog);
        fitBookingPopup(dialog, 440);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            CampaignPlatform platform = options[selection[0]];
            if (platform == CampaignPlatform.CUSTOM && platformName.get().isEmpty()) {
                customPlatform.setError("플랫폼 이름을 입력하세요.");
                customPlatform.requestFocus();
                return;
            }
            String text = message.getText().toString();
            if (text.trim().isEmpty()) {
                message.setError("예약 문자 내용을 입력하세요.");
                message.requestFocus();
                return;
            }
            ClipData clip = ClipData.newPlainText("보낼 예약 문자", text);
            if (Build.VERSION.SDK_INT >= 33) {
                android.os.PersistableBundle extras = new android.os.PersistableBundle();
                extras.putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true);
                clip.getDescription().setExtras(extras);
            }
            getSystemService(android.content.ClipboardManager.class).setPrimaryClip(clip);
            android.content.SharedPreferences.Editor settings = prefs.edit().putString("booking_platform", platform.name());
            if (platform == CampaignPlatform.CUSTOM) settings.putString("booking_custom_platform", platformName.get());
            settings.apply();
            toast("예약 문자를 복사했습니다.");
            dialog.dismiss();
            String recipient = phone.getText().toString().replaceAll("[ ()-]", "");
            if (!recipient.isEmpty()) {
                if (!recipient.matches("\\+?[0-9]+")) {
                    toast("전화번호를 확인한 뒤 문자 앱에 붙여넣어 주세요.");
                    return;
                }
                Intent compose = new Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", recipient, null))
                    .putExtra("sms_body", text);
                try { startActivity(compose); }
                catch (ActivityNotFoundException unavailable) { toast("문자 작성 앱을 열 수 없습니다. 복사한 문자를 붙여넣어 주세요."); }
            }
        });
    }

    private void pickBookingVisitDateTime(LocalDateTime initial, java.util.function.Consumer<LocalDateTime> apply) {
        View pickers = getLayoutInflater().inflate(R.layout.booking_visit_picker, null);
        LinearLayout dateSlot = pickers.findViewById(R.id.booking_visit_date);
        CalendarDateSelection date = new CalendarDateSelection(initial.toLocalDate(), null, null);
        dateSlot.addView(date);
        NumberPicker hour = pickers.findViewById(R.id.booking_visit_hour);
        NumberPicker minute = pickers.findViewById(R.id.booking_visit_minute);
        GradientDrawable timePanel = shape(SURFACE);
        timePanel.setColor(darkPalette ? backgroundColor(SURFACE) : 0xfff7f3eb);
        timePanel.setCornerRadius(dp(18));
        pickers.findViewById(R.id.booking_time_panel).setBackground(timePanel);
        GradientDrawable highlight = shape(WHITE);
        highlight.setCornerRadius(dp(20));
        pickers.findViewById(R.id.booking_time_highlight).setBackground(highlight);
        TextView separator = pickers.findViewById(R.id.booking_time_separator);
        separator.setTextColor(foregroundColor(INK));
        PopupStyle.title(separator);
        hour.setMinValue(0);
        hour.setMaxValue(23);
        hour.setFormatter(value -> String.format(Locale.ROOT, "%02d", value));
        hour.setValue(initial.getHour());
        minute.setMinValue(0);
        minute.setMaxValue(1);
        minute.setDisplayedValues(new String[]{"00", "30"});
        minute.setValue(initial.getMinute() / 30);
        for (NumberPicker part : new NumberPicker[]{hour, minute}) {
            part.setSelectionDividerHeight(0);
            part.setTextColor(foregroundColor(INK));
            part.setTextSize(android.util.TypedValue.applyDimension(
                android.util.TypedValue.COMPLEX_UNIT_SP, 20, getResources().getDisplayMetrics()));
            part.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        }
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("방문 날짜 및 시간")
            .setView(scroll(pickers)).setNegativeButton("닫기", null)
            .setPositiveButton("확인", (selected, which) -> {
                apply.accept(date.chosen.atTime(hour.getValue(), minute.getValue() * 30));
            }).create();
        showPrivate(dialog);
        fitBookingPopup(dialog, 380);
    }

    private void fitBookingPopup(AlertDialog dialog, int widthDp) {
        WindowMetrics metrics = getWindowManager().getCurrentWindowMetrics();
        android.graphics.Insets edges = metrics.getWindowInsets().getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        int available = metrics.getBounds().width() - edges.left - edges.right;
        dialog.getWindow().setLayout(Math.min(dp(widthDp), available), ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private void pickCapture() {
        if (readingCapture) return;
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        try {
            startActivityForResult(picker, CAPTURE_REQUEST);
        } catch (ActivityNotFoundException unavailable) {
            toast("이미지를 선택할 수 있는 앱이 없습니다.");
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_SCHEDULE_IMAGE) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null && scheduleImageResult != null) {
                scheduleImageResult.accept(data.getData());
            }
            return;
        }
        if (requestCode == OVERLAY_ACCESS) {
            if (Settings.canDrawOverlays(this)) requestScreenCapture();
            return;
        }
        if (requestCode == SCREEN_CAPTURE) {
            if (resultCode != RESULT_OK || data == null || !Settings.canDrawOverlays(this)) return;
            try {
                startForegroundService(new Intent(this, FloatingCaptureService.class)
                    .putExtra(FloatingCaptureService.SCREEN_GRANT, data)
                    .putExtra(FloatingCaptureService.PLATFORM_HINT, floatingPlatform.name()));
                moveTaskToBack(true);
            } catch (RuntimeException unavailable) {
                toast("플로팅 캡처를 시작할 수 없습니다.");
            }
            return;
        }
        if (requestCode == EXPORT_EXCEL || requestCode == EXPORT_PDF) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) exportCompletions(data.getData(), requestCode);
            return;
        }
        if (requestCode != CAPTURE_REQUEST || resultCode != RESULT_OK || data == null || readingCapture) return;
        Uri uri = data.getData();
        if (uri == null || !"content".equals(uri.getScheme())) return;
        readingCapture = true;
        AlertDialog loading = new AlertDialog.Builder(this)
            .setView(CaptureLoading.create(this, darkPalette)).setCancelable(false).create();
        Window loadingWindow = loading.getWindow();
        loadingWindow.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        loadingWindow.setDimAmount(0.38f);
        PopupStyle.show(loading, darkPalette, backgroundColor(SURFACE));
        WindowMetrics metrics = getWindowManager().getCurrentWindowMetrics();
        android.graphics.Insets edges = metrics.getWindowInsets().getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        int availableWidth = metrics.getBounds().width() - edges.left - edges.right - dp(32);
        loadingWindow.setLayout(Math.min(dp(272), availableWidth), ViewGroup.LayoutParams.WRAP_CONTENT);
        Context app = getApplicationContext();
        new Thread(() -> {
            CaptureOcr.Result result;
            try {
                result = CaptureOcr.readDetailed(app, uri);
            } catch (java.io.IOException | RuntimeException | LinkageError unavailable) {
                result = null;
            }
            CaptureOcr.Result recognized = result;
            runOnUiThread(() -> {
                if (loading.isShowing() && !isDestroyed()) loading.dismiss();
                if (isDestroyed() || isFinishing()) return;
                readingCapture = false;
                show();
                if (recognized == null || recognized.raw.isEmpty()) toast("글자를 읽지 못했습니다. 글자가 선명한 캡처를 선택하세요.");
                else reviewCapture(recognized);
            });
        }, "capture-ocr").start();
    }

    private void reviewCapture(CaptureOcr.Result result) {
        LinearLayout form = dialogBody();
        label(form, "자동 추출한 항목", 15, INK, true);
        if (result.disagreement) label(form, "두 인식 결과가 달라 이름·날짜·비고를 확인해 주세요.", 13, MUTED, false);
        String text = result.focused;
        String original = text.substring(0, Math.min(text.length(), CaptureText.MAX_LENGTH));
        label(form, CaptureReviewFields.summary(original, CampaignPlatform.NONE), 14, MUTED, false);
        EditText recognized = field("인식된 텍스트", CaptureText.forReview(original), CaptureText.MAX_LENGTH);
        recognized.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        recognized.setMinLines(4);
        CaptureReviewFields.addOriginalReview(form, recognized, darkPalette);
        showPrivate(new AlertDialog.Builder(this).setTitle("캡처 분석 결과").setView(scroll(form))
            .setPositiveButton("초안 만들기", (dialog, which) ->
                createCaptureDraft(CaptureText.withOriginalMarkers(original, recognized.getText().toString())))
            .setNegativeButton("취소", null).create());
    }

    private void createCaptureDraft(String text) {
        if (text.trim().isEmpty()) { toast("확인할 텍스트가 없습니다."); return; }
        Store.Item saved = store.captureDraft(text, LocalDate.now(VisitParser.SEOUL), false);
        if (saved == null) { toast("초안을 저장할 수 없습니다."); return; }
        screen = "inbox";
        showCompleted = false;
        show();
        if (!editing) edit(saved);
    }

    private void edit(Store.Item item) {
        editing = true;
        boolean saved = "saved".equals(item.state);
        LinearLayout page = column();
        page.setPadding(dp(16), dp(20), dp(16), dp(16));
        LinearLayout form = editorSection(page, "방문 업체 정보", R.drawable.ic_form_shop);
        LinearLayout areaFields = row(form);
        LinearLayout regionField = column();
        LinearLayout fulfillmentField = column();
        areaFields.addView(regionField, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams fulfillmentLayout = new LinearLayout.LayoutParams(0, -2, 1);
        fulfillmentLayout.setMarginStart(dp(8));
        areaFields.addView(fulfillmentField, fulfillmentLayout);
        editorLabel(regionField, "지역명");
        editorLabel(fulfillmentField, "제공방식");
        EditText region = field("", item.region, 100);
        region.setSingleLine(true);
        addEditorTextField(regionField, region);
        Store.Fulfillment[] fulfillment = {item.fulfillment};
        Button fulfillmentSelect = outlinedField(fulfillment[0].label + "  ▾");
        styleDateControl(fulfillmentSelect, 0);
        fulfillmentField.addView(fulfillmentSelect, new LinearLayout.LayoutParams(-1, -2));
        setRequiredEditorLabel(editorLabel(form, "업체명"), "업체명", true);
        EditText title = field("예 : 길동이네", item.title, 100);
        title.setSingleLine(true);
        title.setMinHeight(dp(48));
        styleFormInput(title);
        String originalTitle = item.title;
        String originalPlace = item.place;
        LinearLayout businessRow = row(form);
        businessRow.setGravity(Gravity.CENTER_VERTICAL);
        businessRow.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        ImageButton map = editorIcon(R.drawable.ic_editor_map, "네이버 지도에서 검색");
        map.setBackground(shape(0xff008f46));
        addEditorIcon(businessRow, map);
        map.setOnClickListener(view ->
            searchMap(title.getText().toString().trim()));
        TextView titleError = fieldError(form, "업체명을 입력하세요.");
        hideErrorOnEdit(title, titleError);
        TextView mapHint = label(form, "ⓘ  네이버 지도 검색에는 업체명만 전달됩니다.", 12, MUTED, false);
        form = editorSection(page, "플랫폼 및 콘텐츠 유형", R.drawable.ic_form_platform);
        CampaignPlatform[] platform = {CampaignPlatform.lookup(item.platform)};
        Runnable[] updateDeadlineRequirement = {() -> {}};
        Runnable[] updateReservationVisibility = {() -> {}};
        EditText customPlatform = addPlatformPicker(form, platform, item.customPlatform,
            () -> {
                updateDeadlineRequirement[0].run();
                updateReservationVisibility[0].run();
            });
        TextView platformError = fieldError(form, "캠페인 플랫폼 이름을 입력하세요.");
        hideErrorOnEdit(customPlatform, platformError);
        CaptureMetadata.Channel[] channel = {CaptureMetadata.Channel.fromCode(item.channel)};
        addChannelPicker(form, channel);
        form = editorSection(page, "일정 및 마감 기한", R.drawable.ic_form_deadline);
        String originalLatitude = item.latitude;
        String originalLongitude = item.longitude;
        boolean wasDeadlineOnly = "리뷰 마감".equals(item.type);
        String originalVisitDate = item.date;
        String originalVisitTime = item.time;
        boolean originalVisitCompleted = item.visitCompleted;
        String[] value = {wasDeadlineOnly ? "" : item.date, wasDeadlineOnly ? "" : item.time,
            wasDeadlineOnly ? item.date : item.deadline};
        LinearLayout deadlineHeading = row(form);
        deadlineHeading.setGravity(Gravity.CENTER_VERTICAL);
        TextView deadlineLabel = editorLabel(deadlineHeading, "캠페인 마감일");
        deadlineLabel.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        CheckBox noDeadline = new CheckBox(this);
        noDeadline.setText("마감일 없음");
        noDeadline.setTextSize(13);
        noDeadline.setTextColor(foregroundColor(MUTED));
        noDeadline.setGravity(Gravity.CENTER_VERTICAL);
        noDeadline.setPaddingRelative(dp(6), 0, 0, 0);
        noDeadline.setMinHeight(dp(48));
        noDeadline.setChecked(item.noDeadline);
        deadlineHeading.addView(noDeadline, new LinearLayout.LayoutParams(-2, -2));
        Button deadline = outlinedField(value[2].isEmpty() ? "마감일 선택" : value[2]);
        styleDateControl(deadline, R.drawable.ic_form_deadline);
        addOutlinedField(form, deadline);
        TextView deadlineError = fieldError(form, "캠페인 마감일 작성은 필수입니다.");
        updateDeadlineRequirement[0] = () -> {
            boolean absent = noDeadline.isChecked();
            boolean required = !absent && platform[0] != CampaignPlatform.SUPERMEMBERS;
            setRequiredEditorLabel(deadlineLabel, "캠페인 마감일", required);
            deadline.setEnabled(!absent);
            deadline.setAlpha(absent ? 0.5f : 1f);
            deadline.setText(absent ? "마감일 없음" : value[2].isEmpty() ? "마감일 선택" : value[2]);
            if (!required) deadlineError.setVisibility(View.GONE);
        };
        updateDeadlineRequirement[0].run();
        LinearLayout visitFields = column();
        form.addView(visitFields, new LinearLayout.LayoutParams(-1, -2));
        editorLabel(visitFields, "방문예정일 및 시간");
        Button date = outlinedField(value[0].isEmpty() ? "방문예정일 선택" : value[0]);
        styleDateControl(date, R.drawable.ic_form_deadline);
        addOutlinedField(visitFields, date);
        TextView dateError = fieldError(visitFields, "방문 시간을 저장하려면 방문예정일을 선택하세요.");
        noDeadline.setOnCheckedChangeListener((view, checked) -> {
            updateDeadlineRequirement[0].run();
            dateError.setVisibility(View.GONE);
        });
        deadline.setOnClickListener(view -> pickDate("캠페인 마감일", value[2],
            fulfillment[0].hasVisit() ? value[0] : "", "", updated -> {
            value[2] = updated;
            deadline.setText(updated);
            deadlineError.setVisibility(View.GONE);
            dateError.setVisibility(View.GONE);
        }));
        date.setOnClickListener(view -> pickDate("방문예정일", value[0], "",
            noDeadline.isChecked() || platform[0] == CampaignPlatform.SUPERMEMBERS ? "" : value[2], updated -> {
            boolean changed = !updated.equals(value[0]);
            value[0] = updated;
            date.setText(updated);
            if (changed && platform[0] == CampaignPlatform.SUPERMEMBERS) {
                value[2] = Store.supermembersDeadline(LocalDate.parse(updated)).toString();
                noDeadline.setChecked(false);
                updateDeadlineRequirement[0].run();
            }
            dateError.setVisibility(View.GONE);
        }));
        Button time = outlinedField(timeLabel(value[1]));
        styleDateControl(time, R.drawable.ic_form_clock);
        time.setOnClickListener(view -> {
            LocalTime initial = value[1].isEmpty() ? LocalTime.of(12, 0) : LocalTime.parse(value[1]);
            TimePickerDialog clock = new TimePickerDialog(this,
                darkPalette ? R.style.ScheduleClockDialogDark : R.style.ScheduleClockDialog, (picker, h, m) -> {
                value[1] = LocalTime.of(h, m).toString();
                time.setText(timeLabel(value[1]));
            }, initial.getHour(), initial.getMinute(), false);
            showPrivate(clock);
        });
        addOutlinedField(visitFields, time);
        action(visitFields, "방문 예정 지우기", false, () -> {
            value[0] = "";
            value[1] = "";
            date.setText("방문예정일 선택");
            time.setText(timeLabel(value[1]));
            dateError.setVisibility(View.GONE);
        });
        label(visitFields, "방문 1시간 전 알림이 발송됩니다.", 12, MUTED, false);
        Runnable updateFulfillment = () -> {
            int visibility = fulfillment[0].hasVisit() ? View.VISIBLE : View.GONE;
            map.setVisibility(visibility);
            mapHint.setVisibility(visibility);
            visitFields.setVisibility(visibility);
            dateError.setVisibility(View.GONE);
        };
        updateFulfillment.run();
        fulfillmentSelect.setOnClickListener(view -> {
            Store.Fulfillment[] modes = Store.Fulfillment.values();
            String[] labels = Arrays.stream(modes).map(mode -> mode.label).toArray(String[]::new);
            showPrivate(new AlertDialog.Builder(this).setTitle("제공방식")
                .setSingleChoiceItems(labels, fulfillment[0].ordinal(), (picker, index) -> {
                    fulfillment[0] = modes[index];
                    fulfillmentSelect.setText(fulfillment[0].label + "  ▾");
                    updateFulfillment.run();
                    picker.dismiss();
                }).setNegativeButton("닫기", null).create());
        });
        form = editorSection(page, "제공 내역 & 비고", R.drawable.ic_form_note);
        LinearLayout reservationFields = column();
        form.addView(reservationFields, new LinearLayout.LayoutParams(-1, -2));
        editorLabel(reservationFields, "예약 여부");
        MembershipCapture.Reservation[] reservation = {item.reservation};
        Button reservationSelect = outlinedField(reservation[0].label + "  ▾");
        styleDateControl(reservationSelect, 0);
        addOutlinedField(reservationFields, reservationSelect);
        reservationSelect.setOnClickListener(view -> {
            MembershipCapture.Reservation[] options = MembershipCapture.Reservation.values();
            String[] names = Arrays.stream(options).map(option -> option.label).toArray(String[]::new);
            showPrivate(new AlertDialog.Builder(this).setTitle("예약 여부")
                .setSingleChoiceItems(names, reservation[0].ordinal(), (picker, index) -> {
                    reservation[0] = options[index];
                    reservationSelect.setText(reservation[0].label + "  ▾");
                    picker.dismiss();
                }).setNegativeButton("닫기", null).create());
        });
        updateReservationVisibility[0] = () -> reservationFields.setVisibility(
            platform[0] == CampaignPlatform.SUPERMEMBERS ? View.VISIBLE : View.GONE);
        updateReservationVisibility[0].run();
        editorLabel(form, "비고 및 필수 가이드");
        EditText note = field("", item.note, 2000);
        note.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        note.setGravity(Gravity.TOP | Gravity.START);
        note.setMinLines(3);
        addEditorTextField(form, note);
        LinearLayout.LayoutParams noteLayout = (LinearLayout.LayoutParams) note.getLayoutParams();
        noteLayout.topMargin = dp(6);
        String originalImage = item.image;
        String[] pendingImage = {originalImage};
        editorLabel(form, "캠페인 캡처 이미지");
        ImageView preview = new ImageView(this);
        preview.setAdjustViewBounds(true);
        preview.setMaxHeight(dp(170));
        preview.setContentDescription("첨부 이미지 크게 보기");
        form.addView(preview, new LinearLayout.LayoutParams(-1, -2));
        preview.setOnClickListener(view -> showScheduleImage(pendingImage[0]));
        LinearLayout imageActions = row(form);
        LinearLayout.LayoutParams imageRow = (LinearLayout.LayoutParams) imageActions.getLayoutParams();
        imageRow.topMargin = dp(8);
        imageRow.bottomMargin = dp(16);
        Button chooseImage = button("이미지 첨부", false, this::pickScheduleImage);
        GradientDrawable attachmentOutline = shape(WHITE);
        attachmentOutline.setStroke(dp(1), GREEN);
        chooseImage.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x264f6655), attachmentOutline, null));
        PopupStyle.labelSpacing(chooseImage, 12, 6);
        Button removeImage = button("첨부 삭제", false, () -> {});
        imageActions.addView(chooseImage, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams removeLayout = new LinearLayout.LayoutParams(0, -2, 1);
        removeLayout.setMarginStart(dp(12));
        imageActions.addView(removeImage, removeLayout);
        Runnable showAttachment = () -> {
            android.graphics.Bitmap bitmap = ScheduleImage.read(this, pendingImage[0], true);
            preview.setImageBitmap(bitmap);
            preview.setVisibility(bitmap == null ? View.GONE : View.VISIBLE);
            removeImage.setVisibility(pendingImage[0].isEmpty() ? View.GONE : View.VISIBLE);
            setInlineIcon(chooseImage, pendingImage[0].isEmpty() ? "새 이미지 첨부" : "이미지 변경",
                R.drawable.ic_form_attach, GREEN);
        };
        showAttachment.run();
        removeImage.setOnClickListener(view -> {
            if (!pendingImage[0].equals(originalImage)) ScheduleImage.remove(this, pendingImage[0]);
            pendingImage[0] = "";
            removeImage.setEnabled(false);
            chooseImage.setEnabled(false);
            jellyOut(preview, false, () -> {
                showAttachment.run();
                preview.setAlpha(1f);
                preview.setScaleX(1f);
                preview.setScaleY(1f);
                removeImage.setEnabled(true);
                chooseImage.setEnabled(true);
            });
        });
        ScrollView editorScroll = scroll(page);
        TextView back = monthArrow(false, () -> {});
        LinearLayout editorHeader = detailHeader(saved ? "일정 편집" : "캠페인 등록",
            "일정 관리 닫기", back);
        LinearLayout editorContent = column();
        editorContent.setBackgroundColor(backgroundColor(WHITE));
        editorContent.addView(editorHeader);
        addDivider(editorContent);
        editorContent.addView(editorScroll, new LinearLayout.LayoutParams(-1, 0, 1));
        View footerDivider = new View(this);
        footerDivider.setBackgroundColor(backgroundColor(GRAY));
        editorContent.addView(footerDivider, new LinearLayout.LayoutParams(-1, dp(1)));
        LinearLayout footer = row(editorContent);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setPadding(dp(20), dp(16), dp(20), dp(16));
        Button closeButton = button("닫기", false, () -> {});
        String saveCaption = saved ? "저장" : "등록";
        Button saveButton = button(saveCaption, true, () -> {});
        styleEditorButton(closeButton, false);
        styleEditorButton(saveButton, true);
        setInlineIcon(saveButton, saveCaption, R.drawable.ic_form_check, WHITE);
        footer.addView(closeButton, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams saveLayout = new LinearLayout.LayoutParams(0, -2, 1);
        saveLayout.setMarginStart(dp(12));
        footer.addView(saveButton, saveLayout);
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setView(editorContent)
            .create();
        dialog.setOnDismissListener(closed -> {
            scheduleImageResult = null;
            if (!pendingImage[0].equals(originalImage) && !pendingImage[0].isEmpty()
                && store.all().stream().noneMatch(savedItem -> pendingImage[0].equals(savedItem.image))) {
                ScheduleImage.remove(this, pendingImage[0]);
            }
            editing = false;
            if (!isFinishing() && !isDestroyed()) show();
        });
        dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(backgroundColor(WHITE)));
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
        dialog.getWindow().setLayout(-1, -1);
        editorContent.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        editorContent.requestApplyInsets();
        back.setOnClickListener(view -> dialog.dismiss());
        scheduleImageResult = uri -> {
            chooseImage.setEnabled(false);
            removeImage.setEnabled(false);
            saveButton.setEnabled(false);
            Context app = getApplicationContext();
            new Thread(() -> {
                String key;
                try {
                    key = ScheduleImage.copy(app, uri);
                } catch (java.io.IOException | RuntimeException unavailable) {
                    key = "";
                }
                String copied = key;
                runOnUiThread(() -> {
                    if (!dialog.isShowing() || isDestroyed()) {
                        ScheduleImage.remove(app, copied);
                        return;
                    }
                    chooseImage.setEnabled(true);
                    removeImage.setEnabled(true);
                    saveButton.setEnabled(true);
                    if (copied.isEmpty()) {
                        toast("이미지를 읽을 수 없습니다.");
                        return;
                    }
                    if (!pendingImage[0].equals(originalImage)) ScheduleImage.remove(this, pendingImage[0]);
                    pendingImage[0] = copied;
                    showAttachment.run();
                });
            }, "schedule-image-copy").start();
        };
        closeButton.setOnClickListener(view -> dialog.dismiss());
        saveButton.setOnClickListener(view -> {
            String name = title.getText().toString().trim();
            String destination = placeQuery(name, originalTitle, originalPlace);
            boolean samePlace = destination.equals(originalPlace);
            String customName = customPlatform.getText().toString().trim();
            boolean noPlatformName = platform[0] == CampaignPlatform.CUSTOM && customName.isEmpty();
            String deadlineDate = noDeadline.isChecked() ? "" : value[2];
            boolean missingDeadline = deadlineDate.isEmpty() && !noDeadline.isChecked()
                && platform[0] != CampaignPlatform.SUPERMEMBERS;
            String visitDate = fulfillment[0].hasVisit() ? value[0] : "";
            String visitTime = fulfillment[0].hasVisit() ? value[1] : "";
            boolean noVisitForTime = visitDate.isEmpty() && !visitTime.isEmpty();
            boolean visitAfterDeadline = !visitDate.isEmpty() && !deadlineDate.isEmpty()
                && LocalDate.parse(visitDate).isAfter(LocalDate.parse(deadlineDate));
            titleError.setVisibility(name.isEmpty() ? View.VISIBLE : View.GONE);
            platformError.setVisibility(noPlatformName ? View.VISIBLE : View.GONE);
            deadlineError.setVisibility(missingDeadline ? View.VISIBLE : View.GONE);
            dateError.setText("방문 시간을 저장하려면 방문예정일을 선택하세요.");
            if (visitAfterDeadline) dateError.setText("방문예정일은 캠페인 마감일보다 늦을 수 없습니다.");
            dateError.setVisibility(noVisitForTime || visitAfterDeadline ? View.VISIBLE : View.GONE);
            if (name.isEmpty() || noPlatformName || missingDeadline || noVisitForTime || visitAfterDeadline) {
                View error = name.isEmpty() ? titleError : noPlatformName ? platformError : missingDeadline ? deadlineError : dateError;
                editorScroll.post(() -> {
                    android.graphics.Rect target = new android.graphics.Rect(0, 0, error.getWidth(), error.getHeight());
                    page.offsetDescendantRectToMyCoords(error, target);
                    editorScroll.smoothScrollTo(0, Math.max(0, target.top - dp(56)));
                });
                return;
            }
            item.title = name;
            item.note = note.getText().toString().trim();
            item.image = pendingImage[0];
            item.region = region.getText().toString().trim();
            item.fulfillment = fulfillment[0];
            item.platform = platform[0].name();
            item.reservation = platform[0] == CampaignPlatform.SUPERMEMBERS
                ? reservation[0] : MembershipCapture.Reservation.UNKNOWN;
            item.customPlatform = platform[0] == CampaignPlatform.CUSTOM ? customName : "";
            item.channel = channel[0].name();
            item.place = destination;
            item.latitude = samePlace ? originalLatitude : "";
            item.longitude = samePlace ? originalLongitude : "";
            boolean deadlineOnly = visitDate.isEmpty();
            item.type = deadlineOnly ? "리뷰 마감" : "예약 확정".equals(item.type) ? item.type : "방문 예정";
            item.date = deadlineOnly ? deadlineDate : visitDate;
            item.deadline = deadlineOnly ? "" : deadlineDate;
            item.noDeadline = noDeadline.isChecked();
            item.time = deadlineOnly ? "" : visitTime;
            item.visitCompleted = originalVisitCompleted && !deadlineOnly
                && originalVisitDate.equals(visitDate) && originalVisitTime.equals(visitTime);
            if (!"리뷰 마감".equals(item.type) && LocalDate.parse(item.date).isBefore(LocalDate.now(VisitParser.SEOUL))) {
                showPrivate(new AlertDialog.Builder(this).setTitle("해당일은 이미 지났습니다")
                    .setMessage(item.date + " 일정을 등록할까요?")
                    .setNegativeButton("날짜 수정", null)
                    .setPositiveButton("확인", (warning, which) -> confirmSave(dialog, item))
                    .create());
            } else {
                confirmSave(dialog, item);
            }
        });
    }

    private void pickScheduleImage() {
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        try {
            startActivityForResult(picker, PICK_SCHEDULE_IMAGE);
        } catch (ActivityNotFoundException unavailable) {
            toast("이미지를 선택할 수 있는 앱이 없습니다.");
        }
    }

    private void showScheduleImage(String key) {
        android.graphics.Bitmap bitmap = ScheduleImage.read(this, key, false);
        if (bitmap == null) {
            toast("첨부 이미지를 열 수 없습니다.");
            return;
        }
        ImageView image = new ImageView(this);
        image.setAdjustViewBounds(true);
        image.setImageBitmap(bitmap);
        showPrivate(new AlertDialog.Builder(this).setTitle("캡처 이미지")
            .setView(scroll(image)).setPositiveButton("닫기", null).create());
    }

    private LinearLayout editorSection(LinearLayout page, String title, int icon) {
        LinearLayout section = column();
        GradientDrawable surface = shape(0xfffcf8ef);
        surface.setCornerRadius(dp(16));
        section.setBackground(surface);
        section.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
        size.bottomMargin = dp(14);
        page.addView(section, size);
        TextView heading = label(section, title, 18, INK, false);
        heading.setTypeface(getResources().getFont(R.font.pretendard_bold));
        setInlineIcon(heading, title, icon, INK);
        heading.setAccessibilityHeading(true);
        return section;
    }

    private TextView editorLabel(LinearLayout form, String title) {
        TextView label = label(form, title, 14, MUTED, false);
        label.setTypeface(getResources().getFont(R.font.pretendard_semibold));
        label.setAccessibilityHeading(true);
        return label;
    }

    private void setRequiredEditorLabel(TextView label, String title, boolean required) {
        if (required) {
            SpannableString text = new SpannableString(title + " *");
            text.setSpan(new android.text.style.ForegroundColorSpan(foregroundColor(0xffb33e32)),
                text.length() - 1, text.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            label.setText(text);
            label.setContentDescription(title + ", 필수 입력");
        } else {
            label.setText(title);
            label.setContentDescription(null);
        }
    }

    private void styleFormInput(EditText input) {
        input.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        input.setBackground(shape(WHITE));
        input.setTextColor(INK);
        input.setHintTextColor(MUTED);
        input.setTextSize(15);
        input.setPadding(dp(14), dp(10), dp(14), dp(10));
    }

    private void styleDateControl(Button control, int icon) {
        control.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        control.setBackground(shape(WHITE));
        PopupStyle.labelSpacing(control, 14, 12);
        control.setMinHeight(dp(48));
        control.setTextColor(INK);
        control.setTextSize(15);
        control.setIncludeFontPadding(false);
        if (icon != 0) {
            control.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, icon, 0);
            control.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(MUTED));
            control.setCompoundDrawablePadding(dp(8));
        }
    }

    private void addEditorTextField(LinearLayout form, EditText input) {
        input.setMinHeight(dp(48));
        styleFormInput(input);
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
        layout.bottomMargin = dp(12);
        form.addView(input, layout);
    }

    private ImageButton editorIcon(int image, String description) {
        ImageButton button = new ImageButton(this);
        button.setImageResource(image);
        button.setScaleType(ImageView.ScaleType.CENTER);
        button.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x33ffffff), shape(GREEN), null));
        button.setStateListAnimator(null);
        button.setElevation(0);
        button.setContentDescription(description);
        return button;
    }

    private void addEditorIcon(LinearLayout row, ImageButton button) {
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(dp(48), dp(48));
        layout.setMarginStart(dp(8));
        row.addView(button, layout);
    }

    private ImageButton platformShortcut(String description) {
        ImageButton shortcut = editorIcon(R.drawable.ic_form_external, description);
        shortcut.setColorFilter(WHITE);
        shortcut.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x33ffffff), shape(0xff384e3e), null));
        return shortcut;
    }

    private void styleEditorButton(Button button, boolean primary) {
        PopupStyle.button(button, primary, darkPalette, false);
    }

    private void addEditorDivider(LinearLayout form) {
        View divider = new View(this);
        divider.setBackgroundColor(backgroundColor(0xffd4d7d1));
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, dp(1));
        layout.setMargins(0, dp(16), 0, dp(16));
        form.addView(divider, layout);
    }

    private void addChannelPicker(LinearLayout form, CaptureMetadata.Channel[] selectedChannel) {
        editorLabel(form, "콘텐츠 유형 (단일 선택)");
        CaptureMetadata.Channel[] channels = CaptureMetadata.Channel.values();
        RadioButton[] buttons = new RadioButton[channels.length];
        LinearLayout choices = column();
        LinearLayout optionRow = null;
        for (int index = 0; index < channels.length; index++) {
            if (index % 2 == 0) optionRow = row(choices);
            CaptureMetadata.Channel channel = channels[index];
            RadioButton button = new RadioButton(this);
            button.setId(View.generateViewId());
            button.setTextColor(INK);
            button.setTypeface(getResources().getFont(R.font.pretendard_semibold));
            button.setMinHeight(dp(44));
            button.setButtonDrawable((android.graphics.drawable.Drawable) null);
            button.setGravity(Gravity.CENTER);
            styleChannelTile(button, channel, channel == selectedChannel[0]);
            button.setOnClickListener(view -> {
                selectedChannel[0] = channel;
                for (int i = 0; i < buttons.length; i++) styleChannelTile(buttons[i], channels[i], buttons[i] == button);
            });
            buttons[index] = button;
            LinearLayout.LayoutParams tile = new LinearLayout.LayoutParams(0, -2, 1);
            tile.setMargins(index % 2 == 0 ? 0 : dp(4), dp(3), index % 2 == 0 ? dp(4) : 0, dp(3));
            optionRow.addView(button, tile);
        }
        if (channels.length % 2 != 0) optionRow.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        choices.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host,
                android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setCollectionInfo(android.view.accessibility.AccessibilityNodeInfo.CollectionInfo.obtain(
                    (channels.length + 1) / 2, 2, false,
                    android.view.accessibility.AccessibilityNodeInfo.CollectionInfo.SELECTION_MODE_SINGLE));
            }
        });
        form.addView(choices, new LinearLayout.LayoutParams(-1, -2));
    }

    private void styleChannelTile(RadioButton tile, CaptureMetadata.Channel channel, boolean selected) {
        int ink = selected ? WHITE : MUTED;
        tile.setChecked(selected);
        tile.setBackground(shape(selected ? GREEN : WHITE));
        PopupStyle.labelSpacing(tile, 12, 4);
        tile.setTextColor(ink);
        int icon;
        switch (channel) {
            case BLOG: icon = R.drawable.ic_form_note; break;
            case CLIP: icon = R.drawable.ic_content_clip; break;
            case BLOG_CLIP: icon = R.drawable.ic_content_blog_clip; break;
            case REELS: icon = R.drawable.ic_content_reels; break;
            case YOUTUBE: icon = R.drawable.ic_content_youtube; break;
            default: icon = R.drawable.ic_editor_more;
        }
        setInlineIcon(tile, channel.label, icon, ink);
    }

    private void setInlineIcon(TextView view, String title, int resource, int tint) {
        android.graphics.drawable.Drawable icon = getDrawable(resource).mutate();
        icon.setTint(tint);
        int size = dp(18);
        int gap = dp(6);
        icon.setBounds(0, 0, size, size);
        SpannableString text = new SpannableString("\ufffc" + title);
        text.setSpan(new android.text.style.ReplacementSpan() {
            @Override public int getSize(android.graphics.Paint paint, CharSequence value, int start, int end,
                                         android.graphics.Paint.FontMetricsInt metrics) {
                if (metrics != null) {
                    paint.getFontMetricsInt(metrics);
                    int iconTop = Math.round((paint.ascent() + paint.descent() - size) / 2f);
                    metrics.ascent = Math.min(metrics.ascent, iconTop);
                    metrics.descent = Math.max(metrics.descent, iconTop + size);
                    metrics.top = Math.min(metrics.top, metrics.ascent);
                    metrics.bottom = Math.max(metrics.bottom, metrics.descent);
                }
                return size + gap;
            }

            @Override public void draw(android.graphics.Canvas canvas, CharSequence value, int start, int end,
                                       float x, int top, int baseline, int bottom, android.graphics.Paint paint) {
                int saved = canvas.save();
                float offset = (paint.ascent() + paint.descent() - size) / 2f;
                canvas.translate(x, Math.round(baseline + offset));
                icon.draw(canvas);
                canvas.restoreToCount(saved);
            }
        }, 0, 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        view.setIncludeFontPadding(false);
        view.setGravity((view.getGravity() & ~Gravity.VERTICAL_GRAVITY_MASK) | Gravity.CENTER_VERTICAL);
        view.setText(text);
        view.setContentDescription(title);
    }

    private String placeQuery(String name, String originalName, String originalPlace) {
        return name.equals(originalName) && !originalPlace.isEmpty() ? originalPlace : name;
    }

    private TextView fieldError(LinearLayout form, String message) {
        TextView helper = label(form, message, 13, 0xffa12834, false);
        helper.setVisibility(View.GONE);
        return helper;
    }

    private void hideErrorOnEdit(EditText field, TextView helper) {
        field.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (!s.toString().trim().isEmpty()) helper.setVisibility(View.GONE);
            }
            @Override public void afterTextChanged(android.text.Editable s) {}
        });
    }

    private void pickDate(String title, String existing, String earliest, String latest,
                          java.util.function.Consumer<String> apply) {
        LocalDate initial = existing.isEmpty() ? LocalDate.now(VisitParser.SEOUL) : LocalDate.parse(existing);
        LocalDate min = earliest.isEmpty() ? null : LocalDate.parse(earliest);
        LocalDate max = latest.isEmpty() ? null : LocalDate.parse(latest);
        CalendarDateSelection picker = new CalendarDateSelection(initial, min, max);
        LinearLayout body = column();
        body.setPadding(dp(12), dp(12), dp(12), dp(8));
        TextView heading = label(body, title, 18, INK, false);
        PopupStyle.title(heading);
        LinearLayout.LayoutParams headingLayout = new LinearLayout.LayoutParams(-1, -2);
        headingLayout.bottomMargin = dp(10);
        heading.setLayoutParams(headingLayout);
        ScrollView dateScroll = scroll(picker);
        body.addView(dateScroll, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView error = fieldError(body, "");
        LinearLayout footer = row(body);
        footer.setPadding(dp(4), dp(12), dp(4), dp(4));
        footer.setBaselineAligned(false);
        Button close = button("닫기", false, () -> {});
        Button save = button("확인", true, () -> {});
        styleEditorButton(close, false);
        styleEditorButton(save, true);
        setInlineIcon(save, "확인", R.drawable.ic_form_check, WHITE);
        footer.addView(close, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams saveLayout = new LinearLayout.LayoutParams(0, -2, 1);
        saveLayout.setMarginStart(dp(12));
        footer.addView(save, saveLayout);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(body).create();
        close.setOnClickListener(view -> dialog.dismiss());
        save.setOnClickListener(view -> {
            LocalDate chosen = picker.chosen;
            if ((min != null && chosen.isBefore(min)) || (max != null && chosen.isAfter(max))) {
                error.setText("방문예정일은 캠페인 마감일보다 늦을 수 없습니다.");
                error.setVisibility(View.VISIBLE);
                return;
            }
            apply.accept(chosen.toString());
            dialog.dismiss();
        });
        showPrivate(dialog);
        WindowMetrics metrics = getWindowManager().getCurrentWindowMetrics();
        android.graphics.Insets insets = metrics.getWindowInsets().getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        int width = Math.min(dp(380), metrics.getBounds().width() - insets.left - insets.right);
        int maxHeight = metrics.getBounds().height() - insets.top - insets.bottom;

        // Measure the full calendar first, then let only that portion scroll on shorter screens.
        LinearLayout.LayoutParams scrollLayout = (LinearLayout.LayoutParams) dateScroll.getLayoutParams();
        scrollLayout.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        scrollLayout.weight = 0;
        body.measure(View.MeasureSpec.makeMeasureSpec(Math.max(0, width - dp(20)), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int height = Math.min(maxHeight, body.getMeasuredHeight() + dp(32));
        scrollLayout.height = 0;
        scrollLayout.weight = 1;
        dateScroll.setLayoutParams(scrollLayout);
        dateScroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        dateScroll.setVerticalScrollBarEnabled(false);
        dialog.getWindow().setLayout(width, height);
    }

    private void styleCalendarDay(TextView cell, LocalDate date, LocalDate today, boolean selectedDay) {
        boolean isToday = date.equals(today);
        int color = isToday ? foregroundColor(GREEN)
            : date.getDayOfWeek() == DayOfWeek.SUNDAY ? foregroundColor(0xffc94230) : INK;
        cell.setTextColor(selectedDay ? WHITE : color);
        if (isToday) cell.setTypeface(getResources().getFont(R.font.pretendard_bold));
        if (selectedDay) {
            GradientDrawable circle = shape(isToday ? 0xffb33e32 : GREEN);
            circle.setShape(GradientDrawable.OVAL);
            cell.setBackground(circle);
        }
    }

    private final class CalendarDateSelection extends LinearLayout {
        private final LocalDate min;
        private final LocalDate max;
        private LocalDate chosen;
        private YearMonth displayed;

        CalendarDateSelection(LocalDate initial, LocalDate min, LocalDate max) {
            super(MainActivity.this);
            this.min = min;
            this.max = max;
            chosen = initial;
            displayed = YearMonth.from(initial);
            setOrientation(VERTICAL);
            redraw(null);
        }

        private void redraw(LocalDate accessibilityFocus) {
            removeAllViews();
            LocalDate today = LocalDate.now(VisitParser.SEOUL);
            LinearLayout header = row(this);
            header.setGravity(Gravity.CENTER_VERTICAL);
            TextView previous = monthArrow(false, () -> move(-1));
            previous.setContentDescription("이전 달");
            header.addView(previous, new LinearLayout.LayoutParams(dp(48), dp(48)));
            TextView caption = label(header, displayed.getYear() + "년 " + displayed.getMonthValue() + "월", 17, INK, false);
            caption.setGravity(Gravity.CENTER);
            PopupStyle.title(caption);
            caption.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
            TextView next = monthArrow(true, () -> move(1));
            next.setContentDescription("다음 달");
            header.addView(next, new LinearLayout.LayoutParams(dp(48), dp(48)));
            LinearLayout weekdays = row(this);
            for (String day : new String[]{"일", "월", "화", "수", "목", "금", "토"}) {
                TextView heading = label(weekdays, day, 13, "일".equals(day) ? 0xffc94230 : MUTED, true);
                heading.setGravity(Gravity.CENTER);
                heading.setLayoutParams(new LinearLayout.LayoutParams(0, dp(32), 1));
            }
            LocalDate first = displayed.atDay(1);
            int offset = first.getDayOfWeek().getValue() % 7;
            int rows = (offset + displayed.lengthOfMonth() + 6) / 7;
            for (int week = 0; week < rows; week++) {
                LinearLayout dates = row(this);
                for (int column = 0; column < 7; column++) {
                    LocalDate date = first.plusDays(week * 7L + column - offset);
                    FrameLayout slot = new FrameLayout(MainActivity.this);
                    dates.addView(slot, new LinearLayout.LayoutParams(0, dp(48), 1));
                    if (!YearMonth.from(date).equals(displayed)) continue;
                    TextView cell = new TextView(MainActivity.this);
                    cell.setGravity(Gravity.CENTER);
                    cell.setIncludeFontPadding(false);
                    cell.setTextSize(14);
                    cell.setText(Integer.toString(date.getDayOfMonth()));
                    cell.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                    boolean selectedDay = chosen.equals(date);
                    styleCalendarDay(cell, date, today, selectedDay);
                    slot.addView(cell, new FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER));
                    slot.setContentDescription((date.equals(today) ? "오늘 " : "") + date);
                    slot.setSelected(selectedDay);
                    boolean allowed = (min == null || !date.isBefore(min)) && (max == null || !date.isAfter(max));
                    slot.setEnabled(allowed);
                    if (allowed) {
                        slot.setFocusable(true);
                        slot.setOnClickListener(view -> { chosen = date; redraw(date); });
                    } else {
                        slot.setAlpha(0.45f);
                    }
                    if (date.equals(accessibilityFocus)) slot.requestFocus();
                }
            }
        }

        private void move(int delta) {
            displayed = displayed.plusMonths(delta);
            redraw(null);
        }
    }

    private String timeLabel(String value) {
        if (value.isEmpty()) return "시간 선택 (선택 사항)";
        return LocalTime.parse(value).format(java.time.format.DateTimeFormatter.ofPattern("a h:mm", Locale.KOREAN));
    }

    private EditText addPlatformPicker(LinearLayout form, CampaignPlatform[] selectedPlatform, String customName,
                                       Runnable onPlatformChanged) {
        editorLabel(form, "캠페인 플랫폼");
        LinearLayout controls = row(form);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams controlsLayout = (LinearLayout.LayoutParams) controls.getLayoutParams();
        controlsLayout.setMargins(0, dp(4), 0, dp(8));
        Button select = outlinedField(selectedPlatform[0].label + "  ▾");
        styleDateControl(select, 0);
        LinearLayout.LayoutParams selectLayout = new LinearLayout.LayoutParams(0, -2, 1);
        selectLayout.setMarginEnd(dp(8));
        controls.addView(select, selectLayout);
        EditText input = field("플랫폼 이름 직접 입력", customName, 80);
        input.setSingleLine(true);
        input.setMinHeight(dp(56));
        styleFormInput(input);
        FrameLayout inputSlot = new FrameLayout(this);
        controls.addView(inputSlot, new LinearLayout.LayoutParams(0, -2, 1));
        input.setPaddingRelative(dp(14), dp(10), dp(44), dp(10));
        inputSlot.addView(input, new FrameLayout.LayoutParams(-1, -2));
        TextView warning = new TextView(this);
        warning.setText("!");
        warning.setTextColor(INK);
        warning.setGravity(Gravity.CENTER);
        PopupStyle.title(warning);
        GradientDrawable warningCircle = shape(GRAY);
        warningCircle.setShape(GradientDrawable.OVAL);
        warning.setBackground(warningCircle);
        warning.setVisibility(View.GONE);
        FrameLayout.LayoutParams warningLayout = new FrameLayout.LayoutParams(dp(24), dp(24),
            Gravity.END | Gravity.CENTER_VERTICAL);
        warningLayout.setMarginEnd(dp(12));
        inputSlot.addView(warning, warningLayout);
        hideErrorOnEdit(input, warning);
        ImageButton shortcut = platformShortcut("선택한 캠페인 플랫폼 열기");
        LinearLayout.LayoutParams shortcutLayout = new LinearLayout.LayoutParams(dp(48), dp(48));
        controls.addView(shortcut, shortcutLayout);
        ImageButton backToList = editorIcon(R.drawable.ic_editor_more, "플랫폼 목록에서 선택");
        addEditorIcon(controls, backToList);
        boolean[] manualEntry = {selectedPlatform[0] == CampaignPlatform.CUSTOM
            && !store.customPlatforms().contains(customName)};
        LinearLayout optionActions = row(form);
        optionActions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        Button removePlatform = button("옵션 삭제하기", false, () -> {});
        removePlatform.setBackground(shape(0xff565e58));
        removePlatform.setTextColor(WHITE);
        PopupStyle.labelSpacing(removePlatform, 12, 6);
        setInlineIcon(removePlatform, "옵션 삭제하기", R.drawable.ic_trash, WHITE);
        optionActions.addView(removePlatform, new LinearLayout.LayoutParams(-2, -2));
        Button addPlatform = button("옵션 추가하기", false, () -> {});
        addPlatform.setTextColor(INK);
        setInlineIcon(addPlatform, "옵션 추가하기", R.drawable.ic_nav_add, INK);
        LinearLayout.LayoutParams addLayout = new LinearLayout.LayoutParams(-2, -2);
        addLayout.setMarginStart(dp(8));
        optionActions.addView(addPlatform, addLayout);
        Runnable refresh = () -> {
            boolean custom = selectedPlatform[0] == CampaignPlatform.CUSTOM;
            select.setText((custom ? input.getText().toString() : selectedPlatform[0].label) + "  ▾");
            select.setVisibility(manualEntry[0] ? View.GONE : View.VISIBLE);
            inputSlot.setVisibility(manualEntry[0] ? View.VISIBLE : View.GONE);
            shortcut.setVisibility(custom ? View.GONE : View.VISIBLE);
            boolean hasPlatform = selectedPlatform[0] != CampaignPlatform.NONE;
            shortcut.setEnabled(hasPlatform);
            shortcut.setAlpha(hasPlatform ? 1f : 0.45f);
            backToList.setVisibility(manualEntry[0] ? View.VISIBLE : View.GONE);
            warning.setVisibility(View.GONE);
            optionActions.setVisibility(custom ? View.VISIBLE : View.GONE);
        };
        refresh.run();
        removePlatform.setOnClickListener(view -> {
            List<String> saved = store.customPlatforms();
            if (saved.isEmpty()) {
                toast("삭제할 옵션이 없습니다.");
                return;
            }
            showPrivate(new AlertDialog.Builder(this).setTitle("삭제할 옵션 선택")
                .setItems(saved.toArray(new String[0]), (picker, index) -> {
                    String name = saved.get(index);
                    showDeleteConfirmation("옵션을 삭제할까요?", name + " 항목을 내 플랫폼 목록에서 삭제합니다.", () -> {
                        if (!store.removeCustomPlatform(name)) {
                            toast("옵션을 삭제할 수 없습니다.");
                            return;
                        }
                        if (name.equals(input.getText().toString())) manualEntry[0] = true;
                        refresh.run();
                        toast("옵션을 삭제했어요.");
                    });
                }).setNegativeButton("닫기", null).create());
        });
        addPlatform.setOnClickListener(view -> {
            if (!manualEntry[0]) {
                manualEntry[0] = true;
                input.setText("");
                refresh.run();
                input.requestFocus();
                return;
            }
            String name = input.getText().toString().trim();
            if (name.isEmpty()) {
                showPlatformWarning(warning, "플랫폼 이름을 입력하세요.");
                return;
            }
            for (CampaignPlatform platform : CampaignPlatform.values()) {
                if (platform.label.equalsIgnoreCase(name) || platform.name().equalsIgnoreCase(name)) {
                    showPlatformWarning(warning, "기본 플랫폼 목록에서 선택해 주세요.");
                    return;
                }
            }
            String saved = store.customPlatforms().stream().filter(existing -> existing.equalsIgnoreCase(name))
                .findFirst().orElse(null);
            if (saved == null && !store.saveCustomPlatform(name)) {
                toast("플랫폼을 저장할 수 없습니다.");
                return;
            }
            input.setText(saved == null ? name : saved);
            input.clearFocus();
            getSystemService(android.view.inputmethod.InputMethodManager.class)
                .hideSoftInputFromWindow(input.getWindowToken(), 0);
            manualEntry[0] = false;
            refresh.run();
            toast(saved == null ? "내 플랫폼 목록에 추가했어요." : "이미 저장한 플랫폼을 선택했어요.");
        });
        shortcut.setOnClickListener(view -> openPlatform(selectedPlatform[0]));
        View.OnClickListener choose = view -> {
            List<CampaignPlatform> platforms = Arrays.stream(CampaignPlatform.values())
                .filter(platform -> platform != CampaignPlatform.NONE && platform != CampaignPlatform.CUSTOM)
                .collect(java.util.stream.Collectors.toList());
            List<String> saved = store.customPlatforms();
            List<String> names = new ArrayList<>();
            for (CampaignPlatform platform : platforms) names.add(platform.label);
            names.addAll(saved);
            names.add(CampaignPlatform.CUSTOM.label);
            int checked = platforms.indexOf(selectedPlatform[0]);
            if (selectedPlatform[0] == CampaignPlatform.CUSTOM) {
                int customIndex = saved.indexOf(input.getText().toString());
                checked = manualEntry[0] || customIndex < 0 ? names.size() - 1 : platforms.size() + customIndex;
            }
            showPrivate(new AlertDialog.Builder(this).setTitle("캠페인 플랫폼")
                .setSingleChoiceItems(names.toArray(new String[0]), checked, (picker, index) -> {
                    boolean wasManual = manualEntry[0];
                    manualEntry[0] = index == names.size() - 1;
                    selectedPlatform[0] = index < platforms.size() ? platforms.get(index) : CampaignPlatform.CUSTOM;
                    if (manualEntry[0] && !wasManual) input.setText("");
                    else if (!manualEntry[0] && index >= platforms.size()) input.setText(names.get(index));
                    refresh.run();
                    onPlatformChanged.run();
                    picker.dismiss();
                    if (manualEntry[0]) input.requestFocus();
                }).setNegativeButton("닫기", null).create());
        };
        select.setOnClickListener(choose);
        backToList.setOnClickListener(choose);
        return input;
    }

    private void showPlatformWarning(TextView warning, String message) {
        warning.setVisibility(View.VISIBLE);
        warning.setContentDescription(message);
        warning.setOnClickListener(view -> showSettingsHelp(view, view.getWidth() / 2, message));
        warning.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                warning.getViewTreeObserver().removeOnPreDrawListener(this);
                warning.post(() -> {
                    if (warning.isShown()) showSettingsHelp(warning, warning.getWidth() / 2, message);
                });
                return true;
            }
        });
    }

    private void openPlatform(CampaignPlatform platform) {
        launchPlatform(platform);
    }

    private boolean launchPlatform(CampaignPlatform platform) {
        if (tryOpenPlatformApp(platform)) return true;
        if (platform.website.isEmpty()) return false;
        if (platform == CampaignPlatform.DINNER) return launchPlatformBrowser(platform);
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(platform.website)));
            return true;
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            toast("플랫폼을 열 수 있는 앱이 없습니다.");
            return false;
        }
    }

    private boolean tryOpenPlatformApp(CampaignPlatform platform) {
        if (!platform.packageName.isEmpty()) {
            Intent launch = getPackageManager().getLaunchIntentForPackage(platform.packageName);
            if (launch != null) {
                try {
                    startActivity(launch);
                    return true;
                } catch (ActivityNotFoundException | SecurityException unavailable) {
                    // The official site is still available if the app cannot be launched.
                }
            }
        }
        return false;
    }

    private boolean launchPlatformBrowser(CampaignPlatform platform) {
        Intent url = new Intent(Intent.ACTION_VIEW, Uri.parse(platform.website))
            .addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return launchBrowser(url, platform.label + " 웹사이트를 열 수 있는 브라우저가 없습니다.");
    }

    private boolean launchBrowser(Intent destination, String failureMessage) {
        PackageManager packages = getPackageManager();
        Intent browserProbe = new Intent(Intent.ACTION_VIEW, Uri.parse("https://browser-check.invalid/"))
            .addCategory(Intent.CATEGORY_BROWSABLE);
        Set<String> browsers = new LinkedHashSet<>();
        for (android.content.pm.ResolveInfo browser : packages.queryIntentActivities(browserProbe, PackageManager.MATCH_DEFAULT_ONLY)) {
            if (browser.activityInfo != null) browsers.add(browser.activityInfo.packageName);
        }
        android.content.pm.ResolveInfo defaultBrowser = packages.resolveActivity(
            browserProbe, PackageManager.MATCH_DEFAULT_ONLY);
        if (defaultBrowser != null && defaultBrowser.activityInfo != null
            && browsers.contains(defaultBrowser.activityInfo.packageName)) {
            String preferred = defaultBrowser.activityInfo.packageName;
            if (tryOpenBrowser(destination, preferred)) return true;
            browsers.remove(preferred);
        }
        for (String browser : browsers) {
            if (tryOpenBrowser(destination, browser)) return true;
        }
        toast(failureMessage);
        return false;
    }

    private boolean tryOpenBrowser(Intent url, String browser) {
        try {
            Intent launch = url == null ? getPackageManager().getLaunchIntentForPackage(browser)
                : new Intent(url).setPackage(browser);
            if (launch == null) return false;
            startActivity(launch);
            return true;
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            return false;
        }
    }

    private void searchMap(String query) {
        if (query.isEmpty()) {
            toast("장소명이나 주소를 먼저 입력하세요.");
            return;
        }
        Uri map = new Uri.Builder().scheme("nmap").authority("search")
            .appendQueryParameter("query", query).appendQueryParameter("appname", getPackageName()).build();
        if (!openNaverMap(map)) {
            openExternal(Uri.parse("https://map.naver.com/p/search/").buildUpon().appendPath(query).build());
        }
    }

    private void chooseRoute(Store.Item item) {
        String[] labels = {"자동차", "도보"};
        String[] modes = {"car", "walk"};
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("길찾기 이동 수단")
            .setItems(labels, (choice, index) -> startRoute(item, modes[index]))
            .setNegativeButton("닫기", null).create();
        showPrivate(dialog);
    }

    private void startRoute(Store.Item item, String mode) {
        Uri map = new Uri.Builder().scheme("nmap").authority("route").appendPath(mode)
            .appendQueryParameter("dlat", item.latitude).appendQueryParameter("dlng", item.longitude)
            .appendQueryParameter("dname", item.place).appendQueryParameter("appname", getPackageName()).build();
        if (openNaverMap(map)) return;
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("네이버 지도 앱이 필요합니다")
            .setPositiveButton("설치 페이지", (clicked, which) ->
                openExternal(Uri.parse("https://play.google.com/store/apps/details?id=" + NAVER_MAP)))
            .setNeutralButton("웹에서 장소 검색", (clicked, which) -> searchMap(item.title.trim()))
            .setNegativeButton("닫기", null).create();
        showPrivate(dialog);
    }

    private boolean openNaverMap(Uri uri) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, uri).setPackage(NAVER_MAP));
            return true;
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            return false;
        }
    }

    private void openExternal(Uri uri) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            toast("링크를 열 수 있는 앱이 없습니다.");
        }
    }

    private void confirmSave(AlertDialog editor, Store.Item item) {
        if (warnIfVisitOverlap(item, null)) return;
        List<Store.Item> conflicts = new ArrayList<>();
        for (Store.Item existing : store.all()) {
            if (existing.id.equals(item.id) || !"saved".equals(existing.state) || Store.isCompleted(existing)
                || existing.visitCompleted || !existing.title.equalsIgnoreCase(item.title)
                || !existing.type.equals(item.type)) continue;
            if (existing.date.equals(item.date) && existing.time.equals(item.time)
                && existing.place.equalsIgnoreCase(item.place)) {
                toast("같은 일정이 이미 등록돼 있습니다.");
                return;
            }
            conflicts.add(existing);
        }
        if (conflicts.isEmpty()) {
            finishSave(editor, item, null);
            return;
        }
        String[] options = new String[conflicts.size() + 1];
        options[0] = "별도 일정으로 추가";
        for (int i = 0; i < conflicts.size(); i++) {
            Store.Item old = conflicts.get(i);
            options[i + 1] = old.date + " " + old.time + " 일정을 변경";
        }
        showPrivate(new AlertDialog.Builder(this).setTitle("기존 일정과 비교")
            .setItems(options, (dialog, choice) -> {
                Store.Item old = choice == 0 ? null : conflicts.get(choice - 1);
                String before = old == null ? "" : "기존 " + old.date + " " + old.time + "\n";
                showPrivate(new AlertDialog.Builder(this).setTitle(choice == 0 ? "방문 추가" : "일정 변경")
                    .setMessage(before + "새 일정 " + item.date + " " + item.time)
                    .setNegativeButton("취소", null)
                    .setPositiveButton("확인", (confirm, which) ->
                        finishSave(editor, item, old == null ? null : old.id)).create());
            }).setNegativeButton("취소", null).create());
    }

    private void finishSave(AlertDialog editor, Store.Item item, String replaceId) {
        if (warnIfVisitOverlap(item, replaceId)) return;
        String previousState = item.state;
        boolean added = replaceId == null && !"saved".equals(previousState);
        item.state = "saved";
        if (!store.save(item, replaceId)) {
            item.state = previousState;
            toast("일정을 저장할 수 없습니다.");
            return;
        }
        if (replaceId != null) VisitReminder.cancel(this, replaceId);
        VisitReminder.schedule(this, item);
        if (!item.date.isEmpty()) {
            selected = LocalDate.parse(item.date);
            month = YearMonth.from(selected);
        }
        screen = Store.needsInbox(item) ? "inbox" : "calendar";
        if ("inbox".equals(screen)) showCompleted = false;
        editor.dismiss();
        toast("inbox".equals(screen) ? "확인대기에 등록했습니다." : "캘린더에 등록했습니다.");
        if (added) notifyNewSchedule();
    }

    private boolean warnIfVisitOverlap(Store.Item item, String replaceId) {
        for (Store.Item existing : store.all()) {
            if (!Store.overlapsVisit(item, existing, replaceId)) continue;
            showPrivate(new AlertDialog.Builder(this).setTitle("같은 시간에 방문 일정이 있습니다")
                .setMessage(item.date + " " + timeLabel(item.time) + "에 이미 방문 일정이 등록돼 있습니다. 다른 시간을 선택해 주세요.")
                .setPositiveButton("확인", null).create());
            return true;
        }
        return false;
    }

    private void notifyNewSchedule() {
        if (canPostNotifications()) {
            postAddedNotification();
        } else if (Build.VERSION.SDK_INT >= 33
            && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            && !store.prefs().getBoolean("asked_added_notifications", false)) {
            showPrivate(new AlertDialog.Builder(this).setTitle("일정 추가 알림을 받을까요?")
                .setMessage("새 일정이 저장되면 알림을 표시합니다. 알림에는 업체명이나 장소를 넣지 않습니다.")
                .setPositiveButton("계속", (dialog, which) -> {
                    store.prefs().edit().putBoolean("asked_added_notifications", true).apply();
                    notifyAfterPermission = true;
                    requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, ADDED_PERMISSION_REQUEST);
                })
                .setNegativeButton("나중에", (dialog, which) ->
                    store.prefs().edit().putBoolean("asked_added_notifications", true).apply())
                .create());
        }
    }

    private boolean canPostNotifications() {
        return getSystemService(NotificationManager.class).areNotificationsEnabled()
            && (Build.VERSION.SDK_INT < 33 || checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED);
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(requestCode, permissions, grants);
        if (requestCode != ADDED_PERMISSION_REQUEST) return;
        if (notifyAfterPermission && canPostNotifications()) postAddedNotification();
        notifyAfterPermission = false;
        if ("settings".equals(screen)) show();
    }

    private void postAddedNotification() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(
            ADDED_CHANNEL, "일정 추가", NotificationManager.IMPORTANCE_DEFAULT));
        Intent home = new Intent(this, MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent open = PendingIntent.getActivity(this, 0, home, PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(this, ADDED_CHANNEL)
            .setSmallIcon(R.drawable.ic_schedule_notification)
            .setContentTitle("새 일정이 등록됐어요")
            .setContentText("체험로그에서 확인할 수 있습니다.")
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build();
        try {
            manager.notify("added-" + UUID.randomUUID(), 1, notification);
        } catch (SecurityException revoked) {
            // Saving remains successful if notification permission changes during delivery.
        }
    }

    private EditText bookingProfileField(LinearLayout section, String title, String key, int limit) {
        TextView titleView = label(section, title, 14, MUTED, true);
        ((LinearLayout.LayoutParams) titleView.getLayoutParams()).topMargin = dp(8);
        EditText input = field(title, store.prefs().getString(key, ""), limit);
        input.setSingleLine();
        input.setMinHeight(dp(48));
        styleFormInput(input);
        section.addView(input, new LinearLayout.LayoutParams(-1, -2));
        input.setId(View.generateViewId());
        titleView.setLabelFor(input.getId());
        return input;
    }

    private void settingsHeadingWithHelp(LinearLayout parent, String title, String message) {
        LinearLayout heading = row(parent);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        label(heading, title, 19, INK, true);
        TextView help = label(heading, "ⓘ", 19, MUTED, false);
        help.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        help.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        help.setPaddingRelative(dp(8), 0, dp(8), 0);
        help.setContentDescription(title + " 안내");
        help.setOnClickListener(anchor -> showSettingsHelp(anchor,
            dp(8) + Math.round(help.getPaint().measureText("ⓘ") / 2), message));
    }

    private void bookingProfileSettings() {
        LinearLayout booking = card(content);
        settingsHeadingWithHelp(booking, "예약 문자 기본 정보",
            "이 정보는 이 휴대폰에만 저장됩니다. 앱을 삭제하면 함께 지워집니다.");
        android.content.SharedPreferences prefs = store.prefs();
        boolean saved = prefs.contains(BookingMessage.NAME);
        LinearLayout fields = column();
        fields.setVisibility(saved ? View.GONE : View.VISIBLE);
        booking.addView(fields, new LinearLayout.LayoutParams(-1, -2));
        EditText profileName = bookingProfileField(fields, "이름", BookingMessage.NAME, 60);
        EditText nickname = bookingProfileField(fields, "닉네임", BookingMessage.NICKNAME, 60);
        EditText url = bookingProfileField(fields, "내 URL", BookingMessage.URL, 500);
        url.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        EditText inquiry = bookingProfileField(fields, "예약 문의 문구", BookingMessage.INQUIRY, 500);
        inquiry.setSingleLine(false);
        inquiry.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        inquiry.setMinLines(2);
        inquiry.setHint(BookingMessage.DEFAULT_INQUIRY);
        label(fields, "저장한 정보는 예약 문자에 자동으로 들어갑니다.", 13, MUTED, false);
        Button save = button(saved ? "재설정" : "저장", true, () -> {});
        LinearLayout.LayoutParams saveLayout = new LinearLayout.LayoutParams(-1, -2);
        saveLayout.topMargin = dp(8);
        booking.addView(save, saveLayout);
        save.setOnClickListener(view -> {
            if (fields.getVisibility() != View.VISIBLE) {
                animateBookingFields(booking, fields, save, true);
                save.setText("저장");
                return;
            }
            prefs.edit().putString(BookingMessage.NAME, profileName.getText().toString().trim())
                .putString(BookingMessage.NICKNAME, nickname.getText().toString().trim())
                .putString(BookingMessage.URL, url.getText().toString().trim())
                .putString(BookingMessage.INQUIRY, inquiry.getText().toString().trim()).apply();
            getSystemService(android.view.inputmethod.InputMethodManager.class)
                .hideSoftInputFromWindow(save.getWindowToken(), 0);
            fields.clearFocus();
            animateBookingFields(booking, fields, save, false);
            save.setText("재설정");
            toast("예약 문자 기본 정보를 저장했습니다.");
        });
    }

    private void animateBookingFields(LinearLayout card, LinearLayout fields, Button action, boolean expanded) {
        int start = expanded ? 0 : fields.getHeight();
        if (expanded) {
            int width = card.getWidth() - card.getPaddingLeft() - card.getPaddingRight();
            fields.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        }
        int end = expanded ? fields.getMeasuredHeight() : 0;
        ViewGroup.LayoutParams layout = fields.getLayoutParams();
        layout.height = start;
        fields.setLayoutParams(layout);
        fields.setVisibility(View.VISIBLE);
        action.setEnabled(false);
        android.animation.ValueAnimator resize = android.animation.ValueAnimator.ofInt(start, end);
        resize.setDuration(220);
        resize.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
        resize.addUpdateListener(animation -> {
            layout.height = (int) animation.getAnimatedValue();
            fields.setLayoutParams(layout);
        });
        resize.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                fields.setVisibility(expanded ? View.VISIBLE : View.GONE);
                layout.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                fields.setLayoutParams(layout);
                action.setEnabled(true);
            }
        });
        resize.start();
    }

    private void settings() {
        LinearLayout permissions = card(content);
        label(permissions, "알림 접근", 19, INK, true);
        boolean allowed = systemAccess();
        boolean consent = store.prefs().getBoolean(Store.CONSENT, false);
        label(permissions, "Android 권한 " + (allowed ? "허용" : "미허용") + " · 앱 동의 "
            + (consent ? "있음" : "없음") + " · 수집 "
            + (allowed && consent && CampaignListener.isConnected() ? "연결됨" : "중지"), 14, MUTED, false);
        action(permissions, "접근 안내 및 허용", true, this::requestAccess);
        action(permissions, "일정 추가 알림 설정", false, () -> openExternalNotificationSettings());
        label(permissions, VisitReminder.exactAllowed(this)
            ? "방문 알림 · 1시간 전 예약 가능" : "방문 알림 · 정확한 알림을 허용하면 방문 1시간 전에 울립니다.", 14, MUTED, false);
        if (!VisitReminder.exactAllowed(this)) {
            action(permissions, "방문시간 알림 설정", false, () -> {
                try {
                    startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                        .setData(Uri.fromParts("package", getPackageName(), null)));
                } catch (ActivityNotFoundException | SecurityException unavailable) {
                    toast("Android 설정에서 ‘알람 및 리마인더’를 검색하세요.");
                }
            });
        }
        if (consent) {
            addEditorDivider(permissions);
            action(permissions, "앱 수집 동의 철회", false, () -> {
                if (!store.prefs().edit().putBoolean(Store.CONSENT, false).commit()) {
                    toast("동의 상태를 저장할 수 없습니다.");
                    return;
                }
                show();
            });
        }
        LinearLayout sources = card(content);
        settingsHeadingWithHelp(sources, "검증할 알림 출처",
            "알림 접근을 허용하면 여기서 켠 앱의 알림을 확인합니다. 체험단 일정으로 보이는 내용은 확인대기에 추가되며, 내용을 확인한 뒤 등록할 수 있습니다.");
        LinearLayout kakaoActions = new LinearLayout(this);
        Button channelSettings = button("카카오톡 채널 이름 설정", false, this::editKakaoChannels);
        for (int i = 0; i < Store.PACKAGES.length; i++) {
            String pkg = Store.PACKAGES[i];
            if (!CampaignListener.sourceEnabled(pkg)) continue;
            Switch toggle = new Switch(this);
            toggle.setText(Store.LABELS[i]);
            toggle.setTextColor(INK);
            toggle.setMinHeight(dp(48));
            toggle.setChecked(store.prefs().getBoolean(pkg, false));
            toggle.setOnCheckedChangeListener((view, checked) -> {
                store.prefs().edit().putBoolean(pkg, checked).apply();
                if (Store.KAKAO.equals(pkg)) channelSettings.setVisibility(checked ? View.VISIBLE : View.GONE);
            });
            if (Store.KAKAO.equals(pkg)) {
                LinearLayout kakao = row(sources);
                kakao.setGravity(Gravity.CENTER_VERTICAL);
                TextView name = new TextView(this);
                name.setText(toggle.getText());
                name.setTextColor(INK);
                name.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, toggle.getTextSize());
                name.setOnClickListener(view -> toggle.toggle());
                kakao.addView(name);
                TextView info = new TextView(this);
                info.setText("ⓘ");
                info.setTextColor(foregroundColor(0xff68716c));
                info.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, toggle.getTextSize());
                info.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                info.setPaddingRelative(dp(6), 0, 0, 0);
                info.setContentDescription("카카오톡 채널 이름 안내");
                info.setOnClickListener(this::showKakaoHelp);
                kakao.addView(info, new LinearLayout.LayoutParams(dp(44), dp(48)));
                kakao.addView(new Space(this), new LinearLayout.LayoutParams(0, 0, 1));
                toggle.setContentDescription("카카오톡");
                toggle.setText("");
                kakao.addView(toggle);
            } else {
                sources.addView(toggle);
            }
        }
        kakaoActions.setGravity(Gravity.CENTER_VERTICAL);
        channelSettings.setVisibility(CampaignListener.sourceEnabled(Store.KAKAO)
            && store.prefs().getBoolean(Store.KAKAO, false) ? View.VISIBLE : View.GONE);
        LinearLayout.LayoutParams kakaoRow = new LinearLayout.LayoutParams(-1, -2);
        kakaoRow.setMargins(0, dp(7), 0, dp(7));
        sources.addView(kakaoActions, kakaoRow);
        kakaoActions.addView(channelSettings, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams importLayout = new LinearLayout.LayoutParams(0, -2, 1);
        importLayout.setMarginStart(dp(8));
        kakaoActions.addView(button("현재 알림 다시 가져오기", false, this::importActiveNotifications), importLayout);
        bookingProfileSettings();
        action(content, "앱 데이터 전체 삭제", false, () ->
            showDeleteConfirmation("앱 데이터를 삭제할까요?", "일정, 확인대기, 앱 동의와 출처 설정을 지웁니다.", () -> {
                    List<Store.Item> items = store.all();
                    if (store.clear()) {
                        for (Store.Item item : items) VisitReminder.cancel(this, item.id);
                        getSystemService(NotificationManager.class).cancelAll();
                        show();
                        toast("앱 데이터를 삭제했습니다.");
                    }
                    else toast("삭제 상태를 저장할 수 없습니다.");
                }));
    }

    private void showKakaoHelp(View anchor) {
        showSettingsHelp(anchor, dp(14),
            "알림에 표시된 채팅방 이름을 한 줄에 하나씩 입력하세요. 등록한 이름과 정확히 일치하는 알림을 가져옵니다.");
    }

    private void showSettingsHelp(View anchor, int iconCenter, String message) {
        Dialog dialog = new Dialog(this);
        FrameLayout overlay = new FrameLayout(this);
        overlay.setOnClickListener(view -> dialog.dismiss());
        dialog.setContentView(overlay);
        Window window = dialog.getWindow();
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE | WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setDimAmount(0.48f);

        View pointer = new View(this);
        pointer.setBackgroundColor(backgroundColor(SURFACE));
        pointer.setRotation(45f);
        TextView bubble = new TextView(this);
        bubble.setText(PopupStyle.sentences(message));
        bubble.setTextColor(INK);
        bubble.setTextSize(14);
        bubble.setPadding(dp(16), dp(12), dp(16), dp(12));
        bubble.setBackground(PopupStyle.roundedSurface(this, backgroundColor(SURFACE)));
        bubble.setClickable(true);
        overlay.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View view, int l, int t, int r, int b,
                                                 int oldL, int oldT, int oldR, int oldB) {
                if (overlay.getWidth() <= dp(32)) return;
                overlay.removeOnLayoutChangeListener(this);
                overlay.post(() -> {
                    if (dialog.isShowing()) placeSettingsHelp(overlay, anchor, iconCenter, pointer, bubble);
                });
            }
        });
        dialog.show();
        window.setLayout(-1, -1);
    }

    private void placeSettingsHelp(FrameLayout overlay, View anchor, int iconCenter, View pointer, TextView bubble) {
        int[] icon = new int[2];
        int[] origin = new int[2];
        anchor.getLocationOnScreen(icon);
        overlay.getLocationOnScreen(origin);
        int center = icon[0] - origin[0] + iconCenter;
        int top = icon[1] - origin[1];
        int margin = dp(16);
        int width = Math.min(dp(300), overlay.getWidth() - 2 * margin);
        int left = Math.max(margin, Math.min(center - dp(28), overlay.getWidth() - width - margin));
        bubble.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int height = bubble.getMeasuredHeight();
        int below = top + anchor.getHeight() + dp(4);
        boolean showBelow = below + height + margin <= overlay.getHeight();
        int bubbleTop = showBelow ? below : Math.max(margin, top - height - dp(4));
        int pointerSize = dp(12);
        FrameLayout.LayoutParams triangle = new FrameLayout.LayoutParams(pointerSize, pointerSize);
        triangle.leftMargin = Math.max(left + dp(8), Math.min(center - pointerSize / 2,
            left + width - dp(8) - pointerSize));
        triangle.topMargin = (showBelow ? bubbleTop : bubbleTop + height) - pointerSize / 2;
        overlay.addView(pointer, triangle);
        FrameLayout.LayoutParams card = new FrameLayout.LayoutParams(width, -2);
        card.leftMargin = left;
        card.topMargin = bubbleTop;
        overlay.addView(bubble, card);
        bubble.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
    }

    private void explainFloatingCapture() {
        if (FloatingCaptureService.running) {
            toast("이미 플로팅 캡처가 켜져 있습니다.");
            return;
        }
        CampaignPlatform[] candidates = {CampaignPlatform.NONE, CampaignPlatform.DINNER,
            CampaignPlatform.REVIEWNOTE, CampaignPlatform.REVU, CampaignPlatform.GANGNAM, CampaignPlatform.SUPERMEMBERS};
        String[] names = {"자동 인식", "디너의여왕", "리뷰노트", "레뷰", "강남맛집", "슈퍼멤버스", "브라우저"};
        showPrivate(new AlertDialog.Builder(this).setTitle("캡처할 플랫폼")
            .setItems(names, (dialog, which) -> {
                floatingBrowser = which == candidates.length;
                floatingPlatform = floatingBrowser ? CampaignPlatform.NONE : candidates[which];
                if (Settings.canDrawOverlays(this)) {
                    requestScreenCapture();
                    return;
                }
                try {
                    startActivityForResult(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.fromParts("package", getPackageName(), null)), OVERLAY_ACCESS);
                } catch (ActivityNotFoundException unavailable) {
                    toast("Android 설정에서 ‘다른 앱 위에 표시’를 허용하세요.");
                }
            }).setNegativeButton("취소", null).create());
    }

    private void requestScreenCapture() {
        try {
            android.media.projection.MediaProjectionManager manager =
                getSystemService(android.media.projection.MediaProjectionManager.class);
            Intent consent = manager.createScreenCaptureIntent();
            String shareTarget = "캡처할 앱";
            boolean openedWebsite = false;
            if (floatingBrowser) {
                if (!launchBrowser(null, "실행할 수 있는 브라우저가 없습니다.")) return;
                shareTarget = "방금 연 브라우저";
            } else if (floatingPlatform != CampaignPlatform.NONE) {
                if (tryOpenPlatformApp(floatingPlatform)) {
                    shareTarget = floatingPlatform.label;
                } else if (floatingPlatform == CampaignPlatform.DINNER || floatingPlatform.website.isEmpty()) {
                    toast(floatingPlatform.label + " 앱을 열 수 없습니다.");
                    return;
                } else {
                    if (!launchPlatformBrowser(floatingPlatform)) return;
                    shareTarget = floatingPlatform.label + "을 연 브라우저";
                    openedWebsite = true;
                }
            }
            if (Build.VERSION.SDK_INT >= 34) toast("공유 창에서 ‘앱 하나 공유’와 ‘" + shareTarget + "’를 선택하세요.");
            if (openedWebsite) {
                // Give browser launcher activities time to forward the URL to the browser task.
                new android.os.Handler(getMainLooper()).postDelayed(() -> openCaptureConsent(consent), 650);
            } else {
                openCaptureConsent(consent);
            }
        } catch (ActivityNotFoundException unavailable) {
            toast("화면 공유를 시작할 수 없습니다.");
        }
    }

    private void openCaptureConsent(Intent consent) {
        if (isFinishing() || isDestroyed()) return;
        try {
            startActivityForResult(consent, SCREEN_CAPTURE);
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            toast("화면 공유를 시작할 수 없습니다.");
        }
    }

    private void openExternalNotificationSettings() {
        startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout layout = new LinearLayout(this);
        parent.addView(layout, new LinearLayout.LayoutParams(-1, -2));
        return layout;
    }

    private LinearLayout card(LinearLayout parent) {
        return attachCard(parent, column());
    }

    private LinearLayout attachCard(LinearLayout parent, LinearLayout layout) {
        layout.setBackground(shape(SURFACE));
        layout.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(0, dp(8), 0, dp(8));
        parent.addView(layout, params);
        return layout;
    }

    private LinearLayout dialogBody() {
        LinearLayout layout = column();
        layout.setPadding(dp(20), dp(8), dp(20), dp(8));
        return layout;
    }

    private ScrollView scroll(View child) {
        ScrollView scroll = new ScrollView(this);
        scroll.addView(child);
        return scroll;
    }

    private EditText field(String hint, String value, int maxLength) {
        EditText input = new EditText(this);
        input.setHint(hint);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(maxLength)});
        input.setText(value);
        input.setSaveEnabled(false);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        return input;
    }

    private TextView label(LinearLayout parent, String value, int size, int color, boolean emphasized) {
        TextView label = new TextView(this);
        label.setText(value);
        label.setTextColor(foregroundColor(color));
        label.setTextSize(size);
        if (emphasized) label.setLetterSpacing(0.02f);
        label.setPadding(0, dp(4), 0, dp(4));
        parent.addView(label);
        return label;
    }

    private Button button(String title, boolean primary, Runnable action) {
        Button button = new Button(this);
        button.setText(title);
        button.setAllCaps(false);
        button.setTextColor(primary ? WHITE : GREEN);
        button.setTypeface(getResources().getFont(R.font.pretendard_semibold));
        button.setMinHeight(dp(48));
        button.setStateListAnimator(null);
        button.setElevation(0);
        boolean paleGreen = "일정 편집".equals(title) || "완료 취소".equals(title);
        GradientDrawable background = shape(paleGreen ? 0xffe8eee5 : primary ? GREEN : GRAY);
        if (paleGreen) {
            background.setStroke(dp(1), 0xff8b9e8c);
            button.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x264f6655), background, null));
        } else {
            button.setBackground(background);
        }
        PopupStyle.labelSpacing(button, 12, 6);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private Button outlinedField(String title) {
        Button field = button(title, false, () -> {});
        field.setTextSize(16);
        field.setMinHeight(dp(56));
        field.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        GradientDrawable background = shape(SURFACE);
        background.setStroke(dp(1), OUTLINE);
        field.setBackground(background);
        PopupStyle.labelSpacing(field, 14, 12);
        return field;
    }

    private void addOutlinedField(LinearLayout parent, Button field) {
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
        layout.setMargins(0, dp(4), 0, dp(8));
        parent.addView(field, layout);
    }

    private void action(LinearLayout parent, String title, boolean primary, Runnable action) {
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
        layout.setMargins(0, dp(7), 0, dp(7));
        parent.addView(button(title, primary, action), layout);
    }

    private GradientDrawable shape(int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(backgroundColor(color));
        shape.setCornerRadius(dp(12));
        return shape;
    }

    private void updatePalette() {
        boolean night = (getResources().getConfiguration().uiMode
            & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        boolean dark = night || getSystemService(android.os.PowerManager.class).isPowerSaveMode();
        if (paletteInitialized && dark == darkPalette) return;
        paletteInitialized = true;
        darkPalette = dark;
        setTheme(dark ? R.style.CalendarThemeDark : R.style.CalendarTheme);
        INK = dark ? 0xffeff5ef : 0xff27332c;
        MUTED = dark ? 0xffb4c0b6 : 0xff515850;
        GREEN = dark ? 0xffb6d3bc : 0xff4f6655;
        OUTLINE = dark ? 0xff829587 : 0xff8b968b;
        getWindow().setStatusBarColor(backgroundColor(WHITE));
        getWindow().setNavigationBarColor(backgroundColor(WHITE));
        getWindow().getDecorView().setSystemUiVisibility(dark ? 0
            : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    }

    private int foregroundColor(int color) {
        if (!darkPalette) return color;
        switch (color) {
            case 0xffc94230: case 0xffbf4231: case 0xffcf472f:
            case 0xffa12834: case 0xffb33e32: return 0xffff9c91;
            case 0xff74501f: return 0xfff5c789;
            case 0xff3e526d: return 0xffbbd4f6;
            case 0xff644579: return 0xffe0c2f5;
            case 0xff385440: return 0xffc0dbc4;
            case 0xffb7b9b2: return 0xff89968b;
            case 0xff646864: case 0xff68716c: return MUTED;
            default: return color;
        }
    }

    private int backgroundColor(int color) {
        if (!darkPalette) return color;
        if (color == GREEN) return 0xff3d5f48;
        switch (color) {
            case WHITE: return 0xff171b18;
            case SURFACE: case 0xfffcf8ef: return 0xff28251e;
            case GRAY: case 0xfff3efe6: return 0xff303932;
            case 0xffe6ede2: case 0xffe8eee5: case 0xffdcebdd: return 0xff26392b;
            case 0xffd4d7d1: return 0xff49554b;
            case 0xfff4e4e1: return 0xff4a2b28;
            case 0xffffefce: return 0xff463520;
            case 0xffe4edf8: return 0xff273950;
            case 0xfff1e7f7: return 0xff3d2d49;
            default: return color;
        }
    }

    private TextView monthArrow(boolean forward, Runnable action) {
        TextView arrow = new TextView(this);
        arrow.setText(forward ? "›" : "‹");
        arrow.setTextSize(28);
        arrow.setTextColor(GREEN);
        arrow.setGravity(Gravity.CENTER);
        arrow.setPadding(0, 0, 0, 0);
        arrow.setIncludeFontPadding(false);
        arrow.setBackground(null);
        arrow.setStateListAnimator(null);
        arrow.setElevation(0);
        arrow.setFocusable(true);
        arrow.setOnClickListener(view -> action.run());
        return arrow;
    }

    private int dp(int amount) { return Math.round(amount * getResources().getDisplayMetrics().density); }
    private void toast(String value) { Toast.makeText(this, value, Toast.LENGTH_SHORT).show(); }

    private void showPrivate(AlertDialog dialog) {
        PopupStyle.show(dialog, darkPalette, backgroundColor(WHITE));
    }
}
