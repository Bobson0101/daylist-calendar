package com.daylist.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import java.time.LocalDate;

public final class WidgetActionActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            Intent intent = getIntent();
            long memoId = intent.getLongExtra(MainActivity.EXTRA_EDIT_MEMO, -1);
            TaskStore store = TaskStore.get(this);
            if (memoId > 0) {
                Task memo = store.find(memoId);
                if (memo != null && memo.memo) {
                    startActivity(new Intent(this, MainActivity.class)
                            .putExtra(MainActivity.EXTRA_EDIT_MEMO, memoId)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                } else {
                    TodayWidgetProvider.updateAll(this);
                }
            } else {
                Task task = store.find(intent.getLongExtra("task_id", -1));
                if (task != null && !task.memo && task.includes(LocalDate.now()) && intent.hasExtra("done")) {
                    store.setDone(task.id, intent.getBooleanExtra("done", task.done));
                    sendBroadcast(new Intent(ReminderReceiver.ACTION_CHANGED).setPackage(getPackageName()));
                }
                TodayWidgetProvider.updateAll(this);
            }
        } finally {
            finish();
            overridePendingTransition(0, 0);
        }
    }
}
