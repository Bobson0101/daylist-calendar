package com.daylist.app;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

public final class ReminderScheduler {
    static final String CHANNEL = "task_reminders";
    static final long MAX_LATE_MILLIS = 24L * 60 * 60 * 1000;

    private ReminderScheduler() {
    }

    public static void ensureChannel(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        NotificationChannel channel = new NotificationChannel(CHANNEL, "待辦事項提醒", NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription("依設定的時間提醒未完成待辦，點通知可開啟該事項。");
        channel.enableVibration(true);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        manager.createNotificationChannel(channel);
    }

    public static boolean canNotify(Context context) {
        ensureChannel(context);
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        NotificationChannel channel = manager.getNotificationChannel(CHANNEL);
        return manager.areNotificationsEnabled() && channel != null && channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    public static boolean canBeExact(Context context) {
        return Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }

    public static long triggerMillis(String reminder, ZoneId zone) {
        return LocalDateTime.parse(reminder).atZone(zone).toInstant().toEpochMilli();
    }

    public static void restore(Context context) {
        ensureChannel(context);
        for (Task task : TaskStore.get(context).pendingReminders()) {
            schedule(context, task);
        }
    }

    public static void schedule(Context context, Task task) {
        if (task == null) {
            return;
        }
        cancel(context, task.id);
        if (task.memo || task.done || task.reminder.isEmpty() || task.reminderDelivered) {
            return;
        }
        long now = System.currentTimeMillis();
        long when = triggerMillis(task.reminder, ZoneId.systemDefault());
        if (when < now - MAX_LATE_MILLIS) {
            return;
        }
        when = Math.max(when, now + 1000);
        Intent intent = alarmIntent(context, task.id).putExtra("reminder", task.reminder);
        PendingIntent operation = PendingIntent.getBroadcast(context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        AlarmManager manager = context.getSystemService(AlarmManager.class);
        if (canBeExact(context)) {
            try {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, operation);
                return;
            } catch (SecurityException ignored) {
            }
        }
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, operation);
    }

    public static void cancel(Context context, long id) {
        PendingIntent existing = PendingIntent.getBroadcast(context, 0, alarmIntent(context, id),
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (existing != null) {
            context.getSystemService(AlarmManager.class).cancel(existing);
            existing.cancel();
        }
        context.getSystemService(NotificationManager.class).cancel("task:" + id, 0);
    }

    private static Intent alarmIntent(Context context, long id) {
        return new Intent(context, ReminderReceiver.class).setAction(ReminderReceiver.ACTION_FIRE)
                .setData(Uri.parse("daylist://reminder/alarm/" + id)).putExtra("task_id", id);
    }

    public static boolean deliver(Context context, long id, String expected) {
        TaskStore store = TaskStore.get(context);
        Task task = store.find(id);
        if (task == null || task.memo || task.done || task.reminderDelivered || task.reminder.isEmpty()
                || !task.reminder.equals(expected)) {
            return false;
        }
        long due = triggerMillis(task.reminder, ZoneId.systemDefault());
        long now = System.currentTimeMillis();
        if (due > now + 1000) {
            schedule(context, task);
            return false;
        }
        if (due < now - MAX_LATE_MILLIS || !canNotify(context) || !store.claimReminder(id, expected)) {
            return false;
        }
        Intent open = new Intent(context, MainActivity.class).setAction("com.daylist.app.OPEN_REMINDER")
                .setData(Uri.parse("daylist://reminder/open/" + task.id))
                .putExtra(MainActivity.EXTRA_OPEN_TASK, task.id)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent content = PendingIntent.getActivity(context, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent complete = new Intent(context, ReminderReceiver.class).setAction(ReminderReceiver.ACTION_COMPLETE)
                .setData(Uri.parse("daylist://reminder/complete/" + task.id)).putExtra("task_id", task.id);
        PendingIntent done = PendingIntent.getBroadcast(context, 0, complete,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String detail = task.dateRangeLabel() + (task.time.isEmpty() ? "" : " · " + task.time)
                + (task.note.isEmpty() ? "" : "\n" + task.note);
        Notification notification = new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(task.title)
                .setContentText("待辦提醒 · " + LocalDateTime.parse(task.reminder).format(DateTimeFormatter.ofPattern("M/d HH:mm")))
                .setStyle(new Notification.BigTextStyle().bigText(detail))
                .setColor(task.color)
                .setCategory(Notification.CATEGORY_REMINDER)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setContentIntent(content)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .addAction(new Notification.Action.Builder(null, "標示完成", done).build())
                .build();
        try {
            context.getSystemService(NotificationManager.class).notify("task:" + task.id, 0, notification);
            context.sendBroadcast(new Intent(ReminderReceiver.ACTION_CHANGED).setPackage(context.getPackageName()));
            return true;
        } catch (SecurityException ignored) {
            store.releaseReminder(id, expected);
            return false;
        }
    }
}
