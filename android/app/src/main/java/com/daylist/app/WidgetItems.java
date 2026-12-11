package com.daylist.app;

import android.content.Context;
import android.widget.RemoteViews;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public final class WidgetItems {
    private WidgetItems() {
    }

    public static List<Task> load(Context context, LocalDate date) {
        TaskStore store = TaskStore.get(context);
        List<Task> tasks = store.forDay(date);
        List<Task> items = new ArrayList<>();
        for (Task task : tasks) {
            if (!task.done) items.add(task);
        }
        items.addAll(store.allMemos());
        for (Task task : tasks) {
            if (task.done) items.add(task);
        }
        return items;
    }

    static RemoteViews row(Context context, Task item) {
        return item.memo ? TodayWidgetProvider.memoRow(context, item) : TodayWidgetProvider.taskRow(context, item);
    }
}
