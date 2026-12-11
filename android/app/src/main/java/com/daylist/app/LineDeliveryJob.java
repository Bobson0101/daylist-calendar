package com.daylist.app;

import android.app.job.JobParameters;
import android.app.job.JobService;
import android.content.Context;
import android.content.Intent;
import java.time.ZoneId;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class LineDeliveryJob extends JobService {
    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final ConcurrentHashMap<Integer, AtomicBoolean> running = new ConcurrentHashMap<>();

    @Override
    public boolean onStartJob(JobParameters params) {
        AtomicBoolean stopped = new AtomicBoolean(false);
        running.put(params.getJobId(), stopped);
        executor.execute(() -> {
            LineApi.Result result = deliver(this, params.getExtras().getLong("task_id", -1), params.getExtras().getString("line_key", ""));
            if (!stopped.get()) jobFinished(params, result.retryable);
            running.remove(params.getJobId(), stopped);
        });
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        AtomicBoolean state = running.remove(params.getJobId());
        if (state != null) state.set(true);
        return true;
    }

    @Override
    public void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    static LineApi.Result deliver(Context context, long id, String key) {
        TaskStore store = TaskStore.get(context);
        Task task = store.find(id);
        if (task == null || task.memo || task.done || task.lineAt() == null || task.lineSent || !task.lineKey.equals(key)) {
            return new LineApi.Result(false, false, "排程已變更，不需傳送。");
        }
        long due = task.lineAt().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        long now = System.currentTimeMillis();
        if (due > now + 1000) {
            LineScheduler.schedule(context, task);
            return new LineApi.Result(false, false, "尚未到傳送時間。");
        }
        if (due < now - LineScheduler.MAX_LATE) {
            LineApi.Result expired = new LineApi.Result(false, false, "已超過 24 小時補送範圍，請重新設定提醒時間。");
            store.finishLineAttempt(id, key, expired);
            return expired;
        }
        LineApi.Result result;
        try {
            if (RelaySettings.configured(context)) {
                RelaySettings.Config config = RelaySettings.load(context);
                String payload = store.beginLineAttempt(id, key, LineApi.message(task), LineApi.targetHash(RelayApi.target(config)));
                if (payload == null) return new LineApi.Result(false, false, "此提醒已處理或達重試上限。");
                result = RelayApi.push(config, payload, key);
            } else {
                LineSettings.Config config = LineSettings.load(context);
                config.validate();
                String payload = store.beginLineAttempt(id, key, LineApi.message(task), LineApi.targetHash(config.userId));
                if (payload == null) return new LineApi.Result(false, false, "此提醒已處理或達重試上限。");
                result = LineApi.push(config, payload, key);
            }
        } catch (RuntimeException exception) {
            result = new LineApi.Result(false, false, exception.getMessage() == null ? "LINE 連線資料無法讀取，請重新設定。" : exception.getMessage());
        }
        store.finishLineAttempt(id, key, result);
        TodayWidgetProvider.updateAll(context);
        context.sendBroadcast(new Intent(ReminderReceiver.ACTION_CHANGED).setPackage(context.getPackageName()));
        Task current = store.find(id);
        return new LineApi.Result(result.accepted, result.retryable && current != null && current.lineAttempts < 5, result.message);
    }
}
