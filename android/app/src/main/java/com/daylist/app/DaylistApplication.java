package com.daylist.app;

import android.app.Application;

public final class DaylistApplication extends Application {
    private TaskStore taskStore;

    synchronized TaskStore tasks() {
        if (taskStore == null) {
            taskStore = new TaskStore(this);
        }
        return taskStore;
    }
}
