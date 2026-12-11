package com.daylist.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class LineReminderReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (LineScheduler.ACTION_FIRE.equals(intent.getAction())) {
            LineScheduler.enqueue(context, intent.getLongExtra("task_id", -1), intent.getStringExtra("line_key"));
        } else {
            LineScheduler.restore(context);
        }
    }
}
