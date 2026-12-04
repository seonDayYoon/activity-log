package kr.cheheom.calendar;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Build;
import java.time.*;

public final class VisitReminder extends BroadcastReceiver {
    private static final String ACTION = "kr.cheheom.calendar.VISIT_REMINDER";
    private static final String CHANNEL = "visit_reminder";
    private static final long HOUR = Duration.ofHours(1).toMillis();

    static long visitTime(Store.Item item) {
        if (!"saved".equals(item.state) || Store.isCompleted(item) || !Store.isVisit(item.type)
            || item.date.isEmpty() || item.time.isEmpty()) return -1;
        return LocalDateTime.of(LocalDate.parse(item.date), LocalTime.parse(item.time))
            .atZone(VisitParser.SEOUL).toInstant().toEpochMilli();
    }

    static long reminderTime(Store.Item item, long now) {
        long visit = visitTime(item);
        return visit - HOUR > now ? visit - HOUR : -1;
    }

    static boolean exactAllowed(Context context) {
        return Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }

    static void reschedule(Context context, Store store) {
        for (Store.Item item : store.all()) {
            if (reminderTime(item, System.currentTimeMillis()) > 0) schedule(context, item);
        }
    }

    static void schedule(Context context, Store.Item item) {
        cancel(context, item.id);
        long requested = reminderTime(item, System.currentTimeMillis());
        if (requested < 0) return;
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        PendingIntent delivery = PendingIntent.getBroadcast(context, 0,
            alarmIntent(context, item.id).putExtra("visit", visitTime(item)),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        if (exactAllowed(context)) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, requested, delivery);
                return;
            } catch (SecurityException changed) {
                // Permission may be revoked between the check and scheduling.
            }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, requested, delivery);
    }

    static void cancel(Context context, String id) {
        PendingIntent delivery = PendingIntent.getBroadcast(context, 0, alarmIntent(context, id),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_NO_CREATE);
        if (delivery != null) {
            context.getSystemService(AlarmManager.class).cancel(delivery);
            delivery.cancel();
        }
        context.getSystemService(NotificationManager.class).cancel(id, 2);
    }

    private static Intent alarmIntent(Context context, String id) {
        return new Intent(context, VisitReminder.class).setAction(ACTION)
            .setData(Uri.fromParts("visit", id, null)).putExtra("id", id);
    }

    @Override public void onReceive(Context context, Intent intent) {
        Store store = new Store(context);
        if (!ACTION.equals(intent.getAction())) {
            reschedule(context, store);
            return;
        }
        String id = intent.getStringExtra("id");
        long expected = intent.getLongExtra("visit", -1);
        long now = System.currentTimeMillis();
        if (id == null || expected <= now || expected - HOUR > now) return;
        for (Store.Item item : store.all()) {
            if (id.equals(item.id) && visitTime(item) == expected) {
                post(context, id);
                return;
            }
        }
    }

    private void post(Context context, String id) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (!manager.areNotificationsEnabled()) return;
        manager.createNotificationChannel(new NotificationChannel(
            CHANNEL, "방문 1시간 전 알림", NotificationManager.IMPORTANCE_HIGH));
        Intent home = new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
        Notification alert = new Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_schedule_notification)
            .setContentTitle("방문 시간이 다가옵니다")
            .setContentText("체험로그에서 방문 일정을 확인하세요.")
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(PendingIntent.getActivity(context, 0, home, PendingIntent.FLAG_IMMUTABLE))
            .setAutoCancel(true).build();
        try {
            manager.notify(id, 2, alert);
        } catch (SecurityException revoked) {
            // The user can turn notifications off at any time.
        }
    }
}
