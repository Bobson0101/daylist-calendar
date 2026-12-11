package com.daylist.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.PersistableBundle;
import java.time.ZoneId;

public final class LineScheduler {
    static final String ACTION_FIRE = "com.daylist.app.LINE_REMINDER";
    static final long MAX_LATE = 24L * 60 * 60 * 1000;

    private LineScheduler() {
    }

    public static void restore(Context context) {
        for (Task task : TaskStore.get(context).pendingLine()) schedule(context, task);
    }

    public static void schedule(Context context, Task task) {
        if (task == null) return;
        cancelAlarm(context, task.id);
        JobScheduler jobs = context.getSystemService(JobScheduler.class);
        if (task.memo || task.done || task.lineAt() == null || task.lineSent || task.lineAttempts >= 5 || !LineConnection.configured(context)) {
            jobs.cancel((int) task.id);
            return;
        }
        long now = System.currentTimeMillis();
        long due = task.lineAt().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        if (due < now - MAX_LATE) {
            jobs.cancel((int) task.id);
            return;
        }
        JobInfo existing = jobs.getPendingJob((int) task.id);
        if (existing != null && existing.getExtras().getString("line_key", "").equals(task.lineKey) && due <= now + 1000) return;
        if (existing != null) jobs.cancel((int) task.id);
        Intent alarm = alarmIntent(context, task.id).putExtra("line_key", task.lineKey);
        PendingIntent operation = PendingIntent.getBroadcast(context, 0, alarm,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        AlarmManager manager = context.getSystemService(AlarmManager.class);
        long when = Math.max(due, now + 1000);
        if (ReminderScheduler.canBeExact(context)) {
            try {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, operation);
                return;
            } catch (SecurityException ignored) {
            }
        }
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, operation);
    }

    public static void enqueue(Context context, long id, String key) {
        Task task = TaskStore.get(context).find(id);
        if (task == null || task.memo || task.done || task.lineAt() == null || task.lineSent || !task.lineKey.equals(key)
                || !LineConnection.configured(context)) return;
        long due = task.lineAt().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        long now = System.currentTimeMillis();
        if (due > now + 1000) {
            schedule(context, task);
            return;
        }
        if (due < now - MAX_LATE) return;
        PersistableBundle extras = new PersistableBundle();
        extras.putLong("task_id", id);
        extras.putString("line_key", key);
        JobInfo info = new JobInfo.Builder((int) id, new ComponentName(context, LineDeliveryJob.class))
                .setExtras(extras).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .setBackoffCriteria(30000, JobInfo.BACKOFF_POLICY_EXPONENTIAL).build();
        int result = context.getSystemService(JobScheduler.class).schedule(info);
        if (result == JobScheduler.RESULT_FAILURE) {
            TaskStore.get(context).finishLineAttempt(id, key,
                    new LineApi.Result(false, true, "手機暫時無法安排 LINE 傳送，開啟 App 後會重試。"));
        }
    }

    public static void cancel(Context context, long id) {
        cancelAlarm(context, id);
        context.getSystemService(JobScheduler.class).cancel((int) id);
    }

    public static void disconnect(Context context) {
        for (Task task : TaskStore.get(context).pendingLine()) cancel(context, task.id);
        JobScheduler jobs = context.getSystemService(JobScheduler.class);
        for (JobInfo job : jobs.getAllPendingJobs()) {
            if (job.getService().getClassName().equals(LineDeliveryJob.class.getName())) jobs.cancel(job.getId());
        }
    }

    private static void cancelAlarm(Context context, long id) {
        PendingIntent existing = PendingIntent.getBroadcast(context, 0, alarmIntent(context, id),
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (existing != null) {
            context.getSystemService(AlarmManager.class).cancel(existing);
            existing.cancel();
        }
    }

    private static Intent alarmIntent(Context context, long id) {
        return new Intent(context, LineReminderReceiver.class).setAction(ACTION_FIRE)
                .setData(Uri.parse("daylist://line/alarm/" + id)).putExtra("task_id", id);
    }
}
