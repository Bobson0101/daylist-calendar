package com.daylist.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.ActivityOptions;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.widget.RemoteViews;
import android.view.View;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

public final class TodayWidgetProvider extends AppWidgetProvider {
    static final String ACTION_SET_DONE = "com.daylist.app.SET_DONE";
    static final String ACTION_REFRESH = "com.daylist.app.REFRESH";
    static final String ACTION_ROLLOVER = "com.daylist.app.ROLLOVER";
    static final String ACTION_ITEM = "com.daylist.app.WIDGET_ITEM_BROADCAST";
    static final int ROW_LIMIT = 80;

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        updateAll(context);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id, Bundle options) {
        updateAll(context);
    }

    @Override
    public void onDisabled(Context context) {
        cancelRollover(context);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        String action = intent.getAction();
        if (ACTION_ITEM.equals(action) || ACTION_SET_DONE.equals(action)) {
            TaskStore store = TaskStore.get(context);
            long memoId = intent.getLongExtra(MainActivity.EXTRA_EDIT_MEMO, -1);
            if (memoId > 0) {
                Task memo = store.find(memoId);
                if (memo != null && memo.memo) openMemo(context, memoId);
                updateAll(context);
                return;
            }
            Task task = store.find(intent.getLongExtra("task_id", -1));
            if (task != null && !task.memo && task.includes(LocalDate.now()) && intent.hasExtra("done")) {
                store.setDone(task.id, intent.getBooleanExtra("done", task.done));
                context.sendBroadcast(new Intent(ReminderReceiver.ACTION_CHANGED).setPackage(context.getPackageName()));
            }
            updateAll(context);
        } else if (ACTION_REFRESH.equals(action) || ACTION_ROLLOVER.equals(action)
                || Intent.ACTION_BOOT_COMPLETED.equals(action) || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            updateAll(context);
        }
    }

    public static void updateAll(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, TodayWidgetProvider.class));
        if (ids.length == 0) {
            cancelRollover(context);
            return;
        }
        LocalDate today = LocalDate.now();
        for (int id : ids) {
            manager.updateAppWidget(id, buildViews(context, id, today));
        }
        if (Build.VERSION.SDK_INT < 31 || WidgetItems.load(context, today).size() > ROW_LIMIT) {
            manager.notifyAppWidgetViewDataChanged(ids, R.id.widget_list);
        }
        scheduleRollover(context);
    }

    static RemoteViews buildViews(Context context, int id, LocalDate today) {
        List<Task> tasks = TaskStore.get(context).forDay(today);
        List<Task> memos = TaskStore.get(context).allMemos();
        List<Task> entries = WidgetItems.load(context, today);
        long remaining = tasks.stream().filter(task -> !task.done).count();
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_today);
        views.setTextViewText(R.id.widget_date, today.format(DateTimeFormatter.ofPattern("M月d日 · EEEE", Locale.TAIWAN)));
        String count = tasks.isEmpty() ? "今天想完成哪些事？"
                : remaining == 0 ? "今天的 " + tasks.size() + " 項待辦都完成了！"
                : "剩下 " + remaining + " 項 · 已完成 " + (tasks.size() - remaining) + " / " + tasks.size();
        if (!memos.isEmpty()) {
            count = tasks.isEmpty() ? "記事本 " + memos.size() + " 則 · 點內容編輯"
                    : count + " · 記事 " + memos.size();
        }
        views.setTextViewText(R.id.widget_count, count);
        views.setViewVisibility(R.id.widget_progress, tasks.isEmpty() ? View.GONE : View.VISIBLE);
        int progress = tasks.isEmpty() ? 0 : (int) ((tasks.size() - remaining) * 100 / tasks.size());
        views.setProgressBar(R.id.widget_progress, 100, progress, false);
        views.setEmptyView(R.id.widget_list, R.id.widget_empty);
        views.setTextViewText(R.id.widget_hint, context.getString(R.string.widget_hint));
        Intent item = new Intent(context, TodayWidgetProvider.class).setAction(ACTION_ITEM)
                .setData(Uri.parse("daylist://widget/broadcast/" + id));
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
        views.setPendingIntentTemplate(R.id.widget_list, PendingIntent.getBroadcast(context, id, item, flags));
        if (Build.VERSION.SDK_INT >= 31 && entries.size() <= ROW_LIMIT) {
            RemoteViews.RemoteCollectionItems.Builder items = new RemoteViews.RemoteCollectionItems.Builder()
                    .setHasStableIds(true).setViewTypeCount(2);
            for (Task entry : entries) {
                items.addItem(entry.id, WidgetItems.row(context, entry));
            }
            views.setRemoteAdapter(R.id.widget_list, items.build());
        } else {
            Intent service = new Intent(context, TodayWidgetService.class)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).setData(Uri.parse("daylist://list/" + id));
            views.setRemoteAdapter(R.id.widget_list, service);
        }
        Intent newMemo = activityIntent(context, false).setAction("com.daylist.app.ADD_MEMO")
                .putExtra(MainActivity.EXTRA_ADD_MEMO, true);
        views.setOnClickPendingIntent(R.id.widget_memo_add, PendingIntent.getActivity(context, 103,
                newMemo, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        Intent open = activityIntent(context, false);
        Intent add = activityIntent(context, true);
        views.setOnClickPendingIntent(R.id.widget_open, PendingIntent.getActivity(context, 100,
                open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        views.setOnClickPendingIntent(R.id.widget_add, PendingIntent.getActivity(context, 101,
                add, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        views.setOnClickPendingIntent(R.id.widget_empty, PendingIntent.getActivity(context, 101,
                add, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        views.setOnClickPendingIntent(R.id.widget_refresh, PendingIntent.getBroadcast(context, 102,
                new Intent(context, TodayWidgetProvider.class).setAction(ACTION_REFRESH),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        return views;
    }

    static RemoteViews memoRow(Context context, Task memo) {
        RemoteViews row = new RemoteViews(context.getPackageName(), R.layout.widget_memo_row);
        row.setTextViewText(R.id.widget_memo_title, memo.title);
        row.setTextViewText(R.id.widget_memo_body, memo.note.isEmpty() ? "點此補充記事內容" : memo.note);
        row.setTextViewText(R.id.widget_memo_dates, memo.dateRangeLabel());
        row.setInt(R.id.widget_memo_color, "setBackgroundColor", memo.color);
        row.setContentDescription(R.id.widget_memo_row, memo.title + "，備忘錄，點選編輯內容");
        row.setOnClickFillInIntent(R.id.widget_memo_row, new Intent().putExtra(MainActivity.EXTRA_EDIT_MEMO, memo.id));
        return row;
    }

    static RemoteViews taskRow(Context context, Task task) {
        RemoteViews row = new RemoteViews(context.getPackageName(), R.layout.widget_task_row);
        row.setTextViewText(R.id.widget_task_title, task.title);
        row.setTextViewText(R.id.widget_task_time, task.scheduleLabel());
        row.setInt(R.id.widget_task_color, "setBackgroundColor", task.color);
        row.setImageViewResource(R.id.widget_check, task.done ? R.drawable.ic_check_done : R.drawable.ic_check_empty);
        row.setTextColor(R.id.widget_task_title, task.done ? 0xFF819286 : 0xFF20372C);
        row.setInt(R.id.widget_task_title, "setPaintFlags", Paint.ANTI_ALIAS_FLAG | (task.done ? Paint.STRIKE_THRU_TEXT_FLAG : 0));
        row.setContentDescription(R.id.widget_row, task.title + (task.done ? "，已完成，點選恢復待辦" : "，未完成，點選標示完成"));
        row.setOnClickFillInIntent(R.id.widget_row, new Intent().putExtra("task_id", task.id).putExtra("done", !task.done));
        return row;
    }

    private static Intent activityIntent(Context context, boolean add) {
        return new Intent(context, MainActivity.class).setAction(add ? "com.daylist.app.ADD" : "com.daylist.app.TODAY")
                .putExtra(MainActivity.EXTRA_OPEN_TODAY, true).putExtra(MainActivity.EXTRA_ADD, add)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    private static void openMemo(Context context, long id) {
        Intent open = new Intent(context, MainActivity.class).setAction("com.daylist.app.EDIT_MEMO")
                .setData(Uri.parse("daylist://memo/edit/" + id)).putExtra(MainActivity.EXTRA_EDIT_MEMO, id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        ActivityOptions options = ActivityOptions.makeBasic();
        if (Build.VERSION.SDK_INT >= 35) options.setPendingIntentCreatorBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
        PendingIntent operation = PendingIntent.getActivity(context, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE, options.toBundle());
        if (Build.VERSION.SDK_INT >= 34) options.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
        try {
            operation.send(context, 0, null, null, null, null, options.toBundle());
        } catch (PendingIntent.CanceledException ignored) {
        }
    }

    static long nextMidnightMillis(LocalDate today, ZoneId zone) {
        return today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
    }

    private static PendingIntent rolloverIntent(Context context) {
        return PendingIntent.getBroadcast(context, 103, new Intent(context, TodayWidgetProvider.class)
                .setAction(ACTION_ROLLOVER), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void scheduleRollover(Context context) {
        AlarmManager alarm = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarm != null) {
            ZoneId zone = ZoneId.systemDefault();
            alarm.setAndAllowWhileIdle(AlarmManager.RTC,
                    nextMidnightMillis(LocalDate.now(zone), zone), rolloverIntent(context));
        }
    }

    private static void cancelRollover(Context context) {
        AlarmManager alarm = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarm != null) {
            alarm.cancel(rolloverIntent(context));
        }
    }
}
