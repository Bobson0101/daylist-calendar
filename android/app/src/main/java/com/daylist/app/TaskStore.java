package com.daylist.app;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class TaskStore extends SQLiteOpenHelper {
    private final Context appContext;
    public static TaskStore get(Context context) {
        return ((DaylistApplication) context.getApplicationContext()).tasks();
    }

    TaskStore(Context context) {
        super(context, "daylist.db", null, 5);
        appContext = context.getApplicationContext();
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE tasks (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, note TEXT NOT NULL DEFAULT '', day TEXT NOT NULL, end_day TEXT NOT NULL, color INTEGER NOT NULL DEFAULT -14324907, time TEXT NOT NULL DEFAULT '', done INTEGER NOT NULL DEFAULT 0 CHECK(done IN (0,1)), created_at INTEGER NOT NULL, is_memo INTEGER NOT NULL DEFAULT 0 CHECK(is_memo IN (0,1)), reminder TEXT NOT NULL DEFAULT '', reminder_delivered INTEGER NOT NULL DEFAULT 0 CHECK(reminder_delivered IN (0,1)), line_minutes INTEGER NOT NULL DEFAULT -1, line_key TEXT NOT NULL DEFAULT '', line_sent INTEGER NOT NULL DEFAULT 0, line_error TEXT NOT NULL DEFAULT '', line_attempts INTEGER NOT NULL DEFAULT 0, line_payload TEXT NOT NULL DEFAULT '', line_target TEXT NOT NULL DEFAULT '')");
        db.execSQL("CREATE INDEX tasks_by_day ON tasks(day, done, time)");
        db.execSQL("CREATE INDEX tasks_by_range ON tasks(day, end_day)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE tasks ADD COLUMN end_day TEXT NOT NULL DEFAULT ''");
            db.execSQL("UPDATE tasks SET end_day=day");
            db.execSQL("ALTER TABLE tasks ADD COLUMN color INTEGER NOT NULL DEFAULT " + TaskColors.DEFAULT);
            db.execSQL("CREATE INDEX tasks_by_range ON tasks(day, end_day)");
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE tasks ADD COLUMN is_memo INTEGER NOT NULL DEFAULT 0 CHECK(is_memo IN (0,1))");
        }
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE tasks ADD COLUMN reminder TEXT NOT NULL DEFAULT ''");
            db.execSQL("ALTER TABLE tasks ADD COLUMN reminder_delivered INTEGER NOT NULL DEFAULT 0 CHECK(reminder_delivered IN (0,1))");
        }
        if (oldVersion < 5) {
            db.execSQL("ALTER TABLE tasks ADD COLUMN line_minutes INTEGER NOT NULL DEFAULT -1");
            db.execSQL("ALTER TABLE tasks ADD COLUMN line_key TEXT NOT NULL DEFAULT ''");
            db.execSQL("ALTER TABLE tasks ADD COLUMN line_sent INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE tasks ADD COLUMN line_error TEXT NOT NULL DEFAULT ''");
            db.execSQL("ALTER TABLE tasks ADD COLUMN line_attempts INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE tasks ADD COLUMN line_payload TEXT NOT NULL DEFAULT ''");
            db.execSQL("ALTER TABLE tasks ADD COLUMN line_target TEXT NOT NULL DEFAULT ''");
        }
    }

    public synchronized long save(Task task) {
        String title = task.title == null ? "" : task.title.trim();
        String note = task.note == null ? "" : task.note.trim();
        if (title.isEmpty() || title.length() > 160 || note.length() > 2000) {
            throw new IllegalArgumentException("請輸入 1～160 個字的事項名稱，備註最多 2000 個字。");
        }
        LocalDate start = LocalDate.parse(task.day);
        LocalDate end = LocalDate.parse(task.endDay);
        if (end.isBefore(start)) {
            throw new IllegalArgumentException("結束日期不能早於開始日期。");
        }
        String time = task.time == null ? "" : task.time;
        if (!time.isEmpty()) {
            LocalTime.parse(time);
            if (!time.matches("\\d{2}:\\d{2}")) {
                throw new IllegalArgumentException("時間格式必須為 HH:mm");
            }
        }
        if (!task.reminder.isEmpty()) {
            LocalDateTime parsed = LocalDateTime.parse(task.reminder);
            if (parsed.getSecond() != 0 || parsed.getNano() != 0) {
                throw new IllegalArgumentException("提醒時間請設定到分鐘。");
            }
        }
        if (task.lineMinutes < -1 || task.lineMinutes > 525600 || task.lineMinutes >= 0 && time.isEmpty()) {
            throw new IllegalArgumentException("LINE 提醒需設定開始時間，提前分鐘數可設為 0～525600。");
        }
        Task previous = task.id > 0 ? find(task.id) : null;
        ContentValues values = new ContentValues();
        values.put("title", title);
        values.put("note", note);
        values.put("day", task.day);
        values.put("end_day", task.endDay);
        values.put("color", task.color);
        values.put("time", time);
        values.put("done", task.done ? 1 : 0);
        values.put("is_memo", task.memo ? 1 : 0);
        values.put("reminder", task.reminder);
        values.put("reminder_delivered", previous != null && previous.reminder.equals(task.reminder) && previous.reminderDelivered ? 1 : 0);
        boolean sameLine = previous != null && previous.lineMinutes == task.lineMinutes && previous.day.equals(task.day)
                && previous.time.equals(task.time) && !previous.lineKey.isEmpty();
        values.put("line_minutes", task.lineMinutes);
        values.put("line_key", task.lineMinutes < 0 ? "" : sameLine ? previous.lineKey : UUID.randomUUID().toString());
        values.put("line_sent", sameLine && previous.lineSent ? 1 : 0);
        values.put("line_error", sameLine ? previous.lineError : "");
        values.put("line_attempts", sameLine ? previous.lineAttempts : 0);
        if (!sameLine) {
            values.put("line_payload", "");
            values.put("line_target", "");
        }
        if (task.id > 0) {
            if (getWritableDatabase().update("tasks", values, "id=?", new String[]{String.valueOf(task.id)}) != 1) {
                throw new IllegalStateException("這項待辦已被刪除，請重新新增。");
            }
            ReminderScheduler.schedule(appContext, find(task.id));
            LineScheduler.schedule(appContext, find(task.id));
            return task.id;
        }
        values.put("created_at", System.currentTimeMillis());
        long id = getWritableDatabase().insertOrThrow("tasks", null, values);
        ReminderScheduler.schedule(appContext, find(id));
        LineScheduler.schedule(appContext, find(id));
        return id;
    }

    public synchronized List<Task> forDay(LocalDate date) {
        List<Task> tasks = forRange(date, date);
        tasks.removeIf(task -> task.memo);
        return tasks;
    }

    public synchronized List<Task> memosForDay(LocalDate date) {
        List<Task> memos = forRange(date, date);
        memos.removeIf(task -> !task.memo);
        return memos;
    }

    public synchronized List<Task> allMemos() {
        List<Task> memos = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().query("tasks", null, "is_memo=1", null, null, null,
                "created_at DESC, id DESC")) {
            while (cursor.moveToNext()) {
                memos.add(readTask(cursor));
            }
        }
        return memos;
    }

    public synchronized List<Task> forRange(LocalDate start, LocalDate end) {
        if (end.isBefore(start)) {
            throw new IllegalArgumentException("結束日期不能早於開始日期。");
        }
        List<Task> tasks = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().query("tasks", null, "day<=? AND end_day>=?",
                new String[]{end.toString(), start.toString()}, null, null,
                "done ASC, CASE WHEN time='' THEN '99:99' ELSE time END ASC, created_at ASC, id ASC")) {
            while (cursor.moveToNext()) {
                tasks.add(readTask(cursor));
            }
        }
        return tasks;
    }

    public synchronized Task find(long id) {
        try (Cursor cursor = getReadableDatabase().query("tasks", null, "id=?", new String[]{String.valueOf(id)}, null, null, null)) {
            return cursor.moveToFirst() ? readTask(cursor) : null;
        }
    }

    public synchronized Map<LocalDate, Integer> monthCounts(YearMonth month) {
        Map<LocalDate, Integer> result = new HashMap<>();
        LocalDate first = month.atDay(1);
        LocalDate last = month.atEndOfMonth();
        for (Task task : forRange(first, last)) {
            LocalDate start = LocalDate.parse(task.day);
            LocalDate end = LocalDate.parse(task.endDay);
            LocalDate date = start.isBefore(first) ? first : start;
            LocalDate limit = end.isAfter(last) ? last : end;
            while (!date.isAfter(limit)) {
                result.put(date, result.getOrDefault(date, 0) + 1);
                date = date.plusDays(1);
            }
        }
        return result;
    }

    public synchronized void setDone(long id, boolean done) {
        ContentValues values = new ContentValues();
        values.put("done", done ? 1 : 0);
        getWritableDatabase().update("tasks", values, "id=? AND is_memo=0", new String[]{String.valueOf(id)});
        Task task = find(id);
        if (task != null && !task.memo) {
            ReminderScheduler.schedule(appContext, task);
            LineScheduler.schedule(appContext, task);
        }
    }

    public synchronized void delete(long id) {
        getWritableDatabase().delete("tasks", "id=?", new String[]{String.valueOf(id)});
        ReminderScheduler.cancel(appContext, id);
        LineScheduler.cancel(appContext, id);
    }

    public synchronized List<Task> pendingReminders() {
        List<Task> tasks = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().query("tasks", null,
                "is_memo=0 AND done=0 AND reminder<>'' AND reminder_delivered=0", null, null, null, "reminder ASC, id ASC")) {
            while (cursor.moveToNext()) {
                tasks.add(readTask(cursor));
            }
        }
        return tasks;
    }

    public synchronized boolean claimReminder(long id, String reminder) {
        ContentValues values = new ContentValues();
        values.put("reminder_delivered", 1);
        return getWritableDatabase().update("tasks", values,
                "id=? AND reminder=? AND is_memo=0 AND done=0 AND reminder_delivered=0",
                new String[]{String.valueOf(id), reminder}) == 1;
    }

    public synchronized void releaseReminder(long id, String reminder) {
        ContentValues values = new ContentValues();
        values.put("reminder_delivered", 0);
        getWritableDatabase().update("tasks", values, "id=? AND reminder=?", new String[]{String.valueOf(id), reminder});
    }

    public synchronized List<Task> pendingLine() {
        List<Task> result = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().query("tasks", null,
                "is_memo=0 AND done=0 AND line_minutes>=0 AND line_sent=0 AND line_attempts<5", null, null, null, "day ASC, time ASC, id ASC")) {
            while (cursor.moveToNext()) result.add(readTask(cursor));
        }
        return result;
    }

    public synchronized String beginLineAttempt(long id, String key, String message, String targetHash) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            Task task = find(id);
            if (task == null || task.memo || task.done || task.lineSent || task.lineMinutes < 0 || task.lineAttempts >= 5 || !task.lineKey.equals(key)) return null;
            String payload;
            String target;
            try (Cursor cursor = db.query("tasks", new String[]{"line_payload", "line_target"}, "id=?", new String[]{String.valueOf(id)}, null, null, null)) {
                if (!cursor.moveToFirst()) return null;
                payload = cursor.getString(0);
                target = cursor.getString(1);
            }
            if (!target.isEmpty() && !target.equals(targetHash)) {
                throw new IllegalArgumentException("接收者已變更，請重新設定這筆待辦的 LINE 提醒時間。");
            }
            if (payload.isEmpty()) payload = message;
            ContentValues values = new ContentValues();
            values.put("line_payload", payload);
            values.put("line_target", targetHash);
            values.put("line_attempts", task.lineAttempts + 1);
            db.update("tasks", values, "id=? AND line_key=?", new String[]{String.valueOf(id), key});
            db.setTransactionSuccessful();
            return payload;
        } finally { db.endTransaction(); }
    }

    public synchronized void finishLineAttempt(long id, String key, LineApi.Result result) {
        ContentValues values = new ContentValues();
        values.put("line_sent", result.accepted ? 1 : 0);
        values.put("line_error", result.accepted ? "" : result.message);
        if (!result.accepted && !result.retryable) values.put("line_attempts", 5);
        getWritableDatabase().update("tasks", values, "id=? AND line_key=?", new String[]{String.valueOf(id), key});
    }

    public synchronized void retryLineFailures() {
        getWritableDatabase().execSQL("UPDATE tasks SET line_attempts=0,line_error='' WHERE line_sent=0 AND line_minutes>=0 AND done=0");
    }

    private Task readTask(Cursor cursor) {
        return new Task(cursor.getLong(cursor.getColumnIndexOrThrow("id")),
                cursor.getString(cursor.getColumnIndexOrThrow("title")),
                cursor.getString(cursor.getColumnIndexOrThrow("note")),
                cursor.getString(cursor.getColumnIndexOrThrow("day")),
                cursor.getString(cursor.getColumnIndexOrThrow("end_day")),
                cursor.getString(cursor.getColumnIndexOrThrow("time")),
                cursor.getInt(cursor.getColumnIndexOrThrow("color")),
                cursor.getInt(cursor.getColumnIndexOrThrow("done")) == 1,
                cursor.getInt(cursor.getColumnIndexOrThrow("is_memo")) == 1,
                cursor.getString(cursor.getColumnIndexOrThrow("reminder")),
                cursor.getInt(cursor.getColumnIndexOrThrow("reminder_delivered")) == 1,
                cursor.getInt(cursor.getColumnIndexOrThrow("line_minutes")),
                cursor.getString(cursor.getColumnIndexOrThrow("line_key")),
                cursor.getInt(cursor.getColumnIndexOrThrow("line_sent")) == 1,
                cursor.getString(cursor.getColumnIndexOrThrow("line_error")),
                cursor.getInt(cursor.getColumnIndexOrThrow("line_attempts")));
    }
}
