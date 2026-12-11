package com.daylist.app;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class ThinRanges {
    public static final class Mark {
        public final int week;
        public final int column;
        public final int span;
        public final int colorIndex;
        public final boolean continuesBefore;
        public final boolean continuesAfter;

        Mark(int week, int column, int span, int colorIndex, boolean before, boolean after) {
            this.week = week;
            this.column = column;
            this.span = span;
            this.colorIndex = colorIndex;
            continuesBefore = before;
            continuesAfter = after;
        }
    }

    private ThinRanges() {
    }

    public static List<Mark> marks(List<Task> tasks, LocalDate first, int weekCount) {
        List<Mark> marks = new ArrayList<>();
        LocalDate last = first.plusDays(weekCount * 7L - 1);
        for (int color = 0; color < TaskColors.VALUES.length; color++) {
            List<Task> ranges = new ArrayList<>();
            for (Task task : tasks) {
                if (task.color == TaskColors.VALUES[color]
                        && !LocalDate.parse(task.endDay).isBefore(first) && !LocalDate.parse(task.day).isAfter(last)) {
                    ranges.add(task);
                }
            }
            ranges.sort(Comparator.comparing(task -> LocalDate.parse(task.day)));
            LocalDate start = null;
            LocalDate end = null;
            for (Task task : ranges) {
                LocalDate nextStart = LocalDate.parse(task.day);
                LocalDate nextEnd = LocalDate.parse(task.endDay);
                if (start == null) {
                    start = nextStart;
                    end = nextEnd;
                } else if (!nextStart.isAfter(end)) {
                    if (nextEnd.isAfter(end)) {
                        end = nextEnd;
                    }
                } else {
                    append(marks, start, end, first, weekCount, color);
                    start = nextStart;
                    end = nextEnd;
                }
            }
            if (start != null) {
                append(marks, start, end, first, weekCount, color);
            }
        }
        return marks;
    }

    private static void append(List<Mark> marks, LocalDate start, LocalDate end, LocalDate first, int weekCount, int color) {
        for (int week = 0; week < weekCount; week++) {
            LocalDate weekStart = first.plusDays(week * 7L);
            LocalDate weekEnd = weekStart.plusDays(6);
            if (end.isBefore(weekStart) || start.isAfter(weekEnd)) {
                continue;
            }
            LocalDate visibleStart = start.isBefore(weekStart) ? weekStart : start;
            LocalDate visibleEnd = end.isAfter(weekEnd) ? weekEnd : end;
            marks.add(new Mark(week, (int) ChronoUnit.DAYS.between(weekStart, visibleStart),
                    (int) ChronoUnit.DAYS.between(visibleStart, visibleEnd) + 1, color,
                    start.isBefore(weekStart), end.isAfter(weekEnd)));
        }
    }
}
