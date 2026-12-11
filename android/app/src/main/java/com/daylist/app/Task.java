package com.daylist.app;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

public final class Task {
    public final long id;
    public final String title;
    public final String note;
    public final String day;
    public final String endDay;
    public final String time;
    public final int color;
    public final boolean done;
    public final boolean memo;
    public final String reminder;
    public final boolean reminderDelivered;
    public final int lineMinutes;
    public final String lineKey;
    public final boolean lineSent;
    public final String lineError;
    public final int lineAttempts;

    public Task(long id, String title, String note, String day, String time, boolean done) {
        this(id, title, note, day, day, time, TaskColors.DEFAULT, done);
    }

    public Task(long id, String title, String note, String day, String endDay, String time, int color, boolean done) {
        this(id, title, note, day, endDay, time, color, done, false);
    }

    public Task(long id, String title, String note, String day, String endDay, String time, int color, boolean done, boolean memo) {
        this(id, title, note, day, endDay, time, color, done, memo, "");
    }

    public Task(long id, String title, String note, String day, String endDay, String time, int color, boolean done, boolean memo, String reminder) {
        this(id, title, note, day, endDay, time, color, done, memo, reminder, false);
    }

    public Task(long id, String title, String note, String day, String endDay, String time, int color, boolean done, boolean memo, String reminder, boolean reminderDelivered) {
        this(id, title, note, day, endDay, time, color, done, memo, reminder, reminderDelivered, -1, "", false, "", 0);
    }

    public Task(long id, String title, String note, String day, String endDay, String time, int color, boolean done, boolean memo, String reminder, int lineMinutes) {
        this(id, title, note, day, endDay, time, color, done, memo, reminder, false, lineMinutes, "", false, "", 0);
    }

    public Task(long id, String title, String note, String day, String endDay, String time, int color, boolean done, boolean memo, String reminder, boolean reminderDelivered,
                int lineMinutes, String lineKey, boolean lineSent, String lineError, int lineAttempts) {
        this.id = id;
        this.title = title;
        this.note = note;
        this.day = day;
        this.endDay = endDay;
        this.time = memo ? "" : time;
        this.color = TaskColors.normalize(color);
        this.done = !memo && done;
        this.memo = memo;
        this.reminder = memo || reminder == null || reminder.isEmpty() ? "" : LocalDateTime.parse(reminder).toString();
        this.reminderDelivered = !memo && !this.reminder.isEmpty() && reminderDelivered;
        this.lineMinutes = memo ? -1 : lineMinutes;
        this.lineKey = lineKey == null ? "" : lineKey;
        this.lineSent = !memo && lineSent;
        this.lineError = lineError == null ? "" : lineError;
        this.lineAttempts = lineAttempts;
    }

    public LocalDateTime startAt() {
        return time.isEmpty() ? null : LocalDate.parse(day).atTime(LocalTime.parse(time));
    }

    public LocalDateTime lineAt() {
        return lineMinutes < 0 || startAt() == null ? null : startAt().minusMinutes(lineMinutes);
    }

    public boolean includes(LocalDate date) {
        return !date.isBefore(LocalDate.parse(day)) && !date.isAfter(LocalDate.parse(endDay));
    }

    public boolean spansDays() {
        return !day.equals(endDay);
    }

    public String dateRangeLabel() {
        LocalDate start = LocalDate.parse(day);
        LocalDate end = LocalDate.parse(endDay);
        DateTimeFormatter full = DateTimeFormatter.ofPattern("yyyy/M/d");
        if (start.equals(end)) {
            return start.format(full);
        }
        return start.format(full) + "～" + end.format(start.getYear() == end.getYear()
                ? DateTimeFormatter.ofPattern("M/d") : full);
    }

    public String scheduleLabel() {
        if (!spansDays()) {
            return time.isEmpty() ? "當天完成" : time;
        }
        long days = ChronoUnit.DAYS.between(LocalDate.parse(day), LocalDate.parse(endDay)) + 1;
        return dateRangeLabel() + " · " + days + " 天" + (time.isEmpty() ? "" : " · " + time);
    }
}
