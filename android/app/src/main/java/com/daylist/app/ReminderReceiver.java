package com.daylist.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class ReminderReceiver extends BroadcastReceiver {
    static final String ACTION_FIRE = "com.daylist.app.REMIND";
    static final String ACTION_COMPLETE = "com.daylist.app.COMPLETE_FROM_REMINDER";
    static final String ACTION_CHANGED = "com.daylist.app.CONTENT_CHANGED";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (ACTION_FIRE.equals(intent.getAction())) {
            ReminderScheduler.deliver(context, intent.getLongExtra("task_id", -1), intent.getStringExtra("reminder"));
        } else if (ACTION_COMPLETE.equals(intent.getAction())) {
            TaskStore store = TaskStore.get(context);
            Task task = store.find(intent.getLongExtra("task_id", -1));
            if (task != null && !task.memo) {
                store.setDone(task.id, true);
                TodayWidgetProvider.updateAll(context);
                context.sendBroadcast(new Intent(ACTION_CHANGED).setPackage(context.getPackageName()));
            }
        } else {
            ReminderScheduler.restore(context);
        }
    }
}
