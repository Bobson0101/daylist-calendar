package com.daylist.app;

import android.app.Activity;
import android.annotation.SuppressLint;
import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.Settings;
import android.appwidget.AppWidgetManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.Editable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.GridLayout;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.HashSet;

public final class MainActivity extends Activity {
    static final String EXTRA_OPEN_TODAY = "open_today";
    static final String EXTRA_ADD = "add_task";
    static final String EXTRA_ADD_MEMO = "add_memo";
    static final String EXTRA_EDIT_MEMO = "edit_memo_id";
    static final String EXTRA_OPEN_TASK = "open_task_id";
    private static final int NOTIFICATION_PERMISSION = 41;
    private static final int ACCENT = 0xFF256B55;
    private static final int INK = 0xFF20372C;
    private static final int MUTED = 0xFF718176;
    private static final int PAGE = 0xFFF5F7F3;
    private static final int LIGHT = 0xFFE9F1E7;
    private static final Locale LOCALE = Locale.TAIWAN;
    private static final DateTimeFormatter DAY_FORMAT = DateTimeFormatter.ofPattern("M月d日 EEEE", LOCALE);
    private LocalDate selectedDate;
    private LocalDate lastToday;
    private YearMonth displayedMonth;
    private TaskStore store;
    private LinearLayout content;
    private ScrollView scroll;
    private ScrollView calendarScroll;
    private LinearLayout agenda;
    private boolean receiverRegistered;
    private Runnable refreshReminderStatus;
    private Runnable refreshLineStatus;

    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            followToday();
            render(true);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        store = TaskStore.get(this);
        lastToday = LocalDate.now();
        selectedDate = state == null ? lastToday : LocalDate.parse(state.getString("selected", lastToday.toString()));
        displayedMonth = state == null ? YearMonth.from(selectedDate)
                : YearMonth.parse(state.getString("month", YearMonth.from(selectedDate).toString()));
        createScreen();
        handleIntent(getIntent());
        render(false);
    }

    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter(Intent.ACTION_DATE_CHANGED);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        filter.addAction(ReminderReceiver.ACTION_CHANGED);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(changes, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerLegacyReceiver(filter);
        }
        receiverRegistered = true;
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private void registerLegacyReceiver(IntentFilter filter) {
        registerReceiver(changes, filter);
    }

    @Override
    protected void onResume() {
        super.onResume();
        followToday();
        ReminderScheduler.restore(this);
        LineScheduler.restore(this);
        render(true);
        TodayWidgetProvider.updateAll(this);
        if (refreshReminderStatus != null) {
            refreshReminderStatus.run();
        }
        if (refreshLineStatus != null) refreshLineStatus.run();
    }

    @Override
    protected void onStop() {
        if (receiverRegistered) {
            unregisterReceiver(changes);
            receiverRegistered = false;
        }
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putString("selected", selectedDate.toString());
        state.putString("month", displayedMonth.toString());
        super.onSaveInstanceState(state);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
        render(false);
    }

    private void handleIntent(Intent intent) {
        if (intent.getBooleanExtra(EXTRA_OPEN_TODAY, false)) {
            selectedDate = LocalDate.now();
            displayedMonth = YearMonth.from(selectedDate);
            intent.removeExtra(EXTRA_OPEN_TODAY);
        }
        long taskId = intent.getLongExtra(EXTRA_OPEN_TASK, -1);
        if (taskId > 0) {
            intent.removeExtra(EXTRA_OPEN_TASK);
            Task task = store.find(taskId);
            if (task != null && !task.memo) {
                selectedDate = task.includes(LocalDate.now()) ? LocalDate.now() : LocalDate.parse(task.day);
                displayedMonth = YearMonth.from(selectedDate);
                content.post(() -> {
                    Task latest = store.find(taskId);
                    if (latest != null && !latest.memo) {
                        showEditor(latest);
                    }
                });
            } else {
                Toast.makeText(this, "這項待辦已被刪除。", Toast.LENGTH_SHORT).show();
            }
            return;
        }
        long memoId = intent.getLongExtra(EXTRA_EDIT_MEMO, -1);
        if (memoId > 0) {
            intent.removeExtra(EXTRA_EDIT_MEMO);
            Task memo = store.find(memoId);
            if (memo != null && memo.memo) {
                selectedDate = memo.includes(LocalDate.now()) ? LocalDate.now() : LocalDate.parse(memo.day);
                displayedMonth = YearMonth.from(selectedDate);
                content.post(() -> {
                    Task latest = store.find(memoId);
                    if (latest != null && latest.memo) {
                        showEditor(latest);
                    } else {
                        Toast.makeText(this, "這則備忘錄已被刪除。", Toast.LENGTH_SHORT).show();
                    }
                });
            } else {
                Toast.makeText(this, "這則備忘錄已被刪除。", Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (intent.getBooleanExtra(EXTRA_ADD_MEMO, false)) {
            intent.removeExtra(EXTRA_ADD_MEMO);
            content.post(() -> showEditor(null, true));
            return;
        }
        if (intent.getBooleanExtra(EXTRA_ADD, false)) {
            intent.removeExtra(EXTRA_ADD);
            content.post(() -> showEditor(null));
        }
    }

    private void followToday() {
        LocalDate today = LocalDate.now();
        if (!today.equals(lastToday) && selectedDate.equals(lastToday)) {
            selectedDate = today;
            displayedMonth = YearMonth.from(today);
        }
        lastToday = today;
    }

    private void createScreen() {
        LinearLayout root = column();
        root.setBackgroundColor(PAGE);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            } else {
                view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
        LinearLayout header = row();
        header.setPadding(dp(16), dp(6), dp(16), dp(6));
        TextView logo = label("✓", 21, ACCENT, true);
        logo.setGravity(Gravity.CENTER);
        logo.setBackground(shape(LIGHT, 12));
        header.addView(logo, new LinearLayout.LayoutParams(dp(34), dp(34)));
        TextView name = label("日常清單", 18, INK, true);
        name.setPadding(dp(9), 0, 0, 0);
        header.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        TextView today = button("今天", LIGHT, ACCENT);
        today.setId(R.id.main_today);
        today.setContentDescription("回到今天");
        today.setTextSize(12);
        today.setOnClickListener(view -> {
            selectedDate = LocalDate.now();
            displayedMonth = YearMonth.from(selectedDate);
            render(false);
        });
        header.addView(today, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView pin = button("設定", Color.TRANSPARENT, ACCENT);
        pin.setId(R.id.main_pin);
        pin.setTextSize(12);
        pin.setOnClickListener(view -> showSettingsMenu());
        header.addView(pin, new LinearLayout.LayoutParams(dp(60), dp(48)));
        root.addView(header, new LinearLayout.LayoutParams(-1, -2));
        PlannerBoard board = new PlannerBoard(this);
        board.setId(R.id.planner_board);
        board.setPadding(dp(16), 0, dp(16), 0);
        calendarScroll = new ScrollView(this);
        calendarScroll.setId(R.id.calendar_scroll);
        calendarScroll.setVerticalScrollBarEnabled(false);
        content = column();
        content.setPadding(0, dp(4), 0, 0);
        calendarScroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        board.addView(calendarScroll, new ViewGroup.LayoutParams(-1, -2));
        scroll = new ScrollView(this);
        scroll.setId(R.id.agenda_scroll);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        agenda = column();
        agenda.setPadding(0, dp(12), 0, dp(8));
        scroll.addView(agenda, new ScrollView.LayoutParams(-1, -2));
        board.addView(scroll, new ViewGroup.LayoutParams(-1, -1));
        root.addView(board, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout footer = row();
        footer.setPadding(dp(16), dp(8), dp(16), dp(10));
        TextView add = button("＋ 待辦", ACCENT, Color.WHITE);
        add.setId(R.id.main_add);
        add.setTextSize(16);
        add.setContentDescription("新增待辦");
        add.setOnClickListener(view -> showEditor(null));
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(0, dp(50), 1);
        addParams.setMarginEnd(dp(8));
        footer.addView(add, addParams);
        TextView memo = button("＋ 備忘錄", LIGHT, ACCENT);
        memo.setId(R.id.main_memo_add);
        memo.setTextSize(16);
        memo.setContentDescription("新增備忘錄");
        memo.setOnClickListener(view -> showEditor(null, true));
        footer.addView(memo, new LinearLayout.LayoutParams(0, dp(50), 1));
        root.addView(footer, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
    }

    private void render(boolean keepScroll) {
        if (content == null) {
            return;
        }
        int position = keepScroll ? scroll.getScrollY() : 0;
        int calendarPosition = keepScroll ? calendarScroll.getScrollY() : 0;
        content.removeAllViews();
        agenda.removeAllViews();
        addCalendar();
        addTasks();
        scroll.post(() -> scroll.scrollTo(0, position));
        calendarScroll.post(() -> calendarScroll.scrollTo(0, calendarPosition));
    }

    private void addCalendar() {
        int offset = displayedMonth.atDay(1).getDayOfWeek().getValue() % 7;
        LocalDate firstCell = displayedMonth.atDay(1).minusDays(offset);
        int cellCount = ((offset + displayedMonth.lengthOfMonth() + 6) / 7) * 7;
        LocalDate lastCell = firstCell.plusDays(cellCount - 1);
        List<Task> items = store.forRange(firstCell, lastCell);
        Set<LocalDate> activeDates = new HashSet<>();
        for (Task task : items) {
            LocalDate start = LocalDate.parse(task.day);
            LocalDate end = LocalDate.parse(task.endDay);
            LocalDate date = start.isBefore(firstCell) ? firstCell : start;
            LocalDate limit = end.isAfter(lastCell) ? lastCell : end;
            while (!date.isAfter(limit)) {
                activeDates.add(date);
                date = date.plusDays(1);
            }
        }
        LinearLayout card = column();
        card.setPadding(dp(12), dp(12), dp(12), dp(12));
        card.setBackground(shape(Color.WHITE, 22));
        card.setId(R.id.calendar_card);
        LinearLayout monthRow = row();
        TextView previous = button("‹", Color.WHITE, INK);
        previous.setTextSize(30);
        previous.setId(R.id.calendar_prev);
        previous.setContentDescription("上個月");
        previous.setOnClickListener(view -> {
            displayedMonth = displayedMonth.minusMonths(1);
            selectedDate = displayedMonth.atDay(Math.min(selectedDate.getDayOfMonth(), displayedMonth.lengthOfMonth()));
            render(false);
        });
        monthRow.addView(previous, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView monthTitle = label(displayedMonth.format(DateTimeFormatter.ofPattern("yyyy年 M月", LOCALE)), 18, INK, true);
        monthTitle.setId(R.id.month_title);
        monthTitle.setGravity(Gravity.CENTER);
        monthTitle.setContentDescription("選擇日期，現在顯示" + monthTitle.getText());
        monthTitle.setOnClickListener(view -> pickMainDate());
        monthRow.addView(monthTitle, new LinearLayout.LayoutParams(0, dp(48), 1));
        TextView next = button("›", Color.WHITE, INK);
        next.setTextSize(30);
        next.setId(R.id.calendar_next);
        next.setContentDescription("下個月");
        next.setOnClickListener(view -> {
            displayedMonth = displayedMonth.plusMonths(1);
            selectedDate = displayedMonth.atDay(Math.min(selectedDate.getDayOfMonth(), displayedMonth.lengthOfMonth()));
            render(false);
        });
        monthRow.addView(next, new LinearLayout.LayoutParams(dp(48), dp(48)));
        card.addView(monthRow);
        LinearLayout weekdays = row();
        String[] names = {"日", "一", "二", "三", "四", "五", "六"};
        for (int index = 0; index < names.length; index++) {
            TextView text = label(names[index], 12, index == 0 || index == 6 ? 0xFFA26E59 : MUTED, false);
            text.setGravity(Gravity.CENTER);
            weekdays.addView(text, new LinearLayout.LayoutParams(0, dp(30), 1));
        }
        card.addView(weekdays);
        GridLayout days = new GridLayout(this);
        days.setColumnCount(7);
        days.setId(R.id.calendar_grid);
        for (int index = 0; index < cellCount; index++) {
            LocalDate date = firstCell.plusDays(index);
            boolean inMonth = YearMonth.from(date).equals(displayedMonth);
            boolean selected = date.equals(selectedDate);
            boolean today = date.equals(LocalDate.now());
            LinearLayout cell = column();
            cell.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            cell.setClickable(true);
            cell.setFocusable(true);
            cell.setTag(date);
            cell.setContentDescription(date.format(DateTimeFormatter.ofPattern("yyyy年M月d日 EEEE", LOCALE))
                    + (selected ? "，已選取" : "") + (activeDates.contains(date) ? "，有待辦或備忘錄" : ""));
            cell.setOnClickListener(view -> {
                selectedDate = date;
                displayedMonth = YearMonth.from(date);
                render(false);
            });
            TextView day = label(String.valueOf(date.getDayOfMonth()), 15,
                    selected ? Color.WHITE : !inMonth ? 0xFFBCC4BC : today ? ACCENT : INK, selected || today);
            day.setGravity(Gravity.CENTER);
            if (selected || today) {
                day.setBackground(shape(selected ? ACCENT : LIGHT, 16));
            }
            LinearLayout.LayoutParams dayParams = new LinearLayout.LayoutParams(dp(32), dp(32));
            dayParams.topMargin = dp(3);
            cell.addView(day, dayParams);
            GridLayout.LayoutParams params = new GridLayout.LayoutParams(GridLayout.spec(index / 7), GridLayout.spec(index % 7, 1f));
            params.width = 0;
            params.height = dp(49);
            days.addView(cell, params);
        }
        FrameLayout dateGrid = new FrameLayout(this);
        dateGrid.addView(days, new FrameLayout.LayoutParams(-1, -2));
        RangeIndicatorView indicators = new RangeIndicatorView(this);
        indicators.setId(R.id.range_indicators);
        indicators.setRanges(items, firstCell, cellCount / 7);
        dateGrid.addView(indicators, new FrameLayout.LayoutParams(-1, -1));
        card.addView(dateGrid, new LinearLayout.LayoutParams(-1, -2));
        content.addView(card, new LinearLayout.LayoutParams(-1, -2));
    }

    private void addTasks() {
        List<Task> tasks = store.forDay(selectedDate);
        List<Task> memos = store.memosForDay(selectedDate);
        long done = tasks.stream().filter(task -> task.done).count();
        LinearLayout heading = row();
        TextView title = label(selectedDate.equals(LocalDate.now()) ? "今天的待辦／備忘錄"
                : selectedDate.format(DateTimeFormatter.ofPattern("M月d日", LOCALE)) + "的清單", 18, INK, true);
        title.setId(R.id.day_heading);
        heading.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView count = label((tasks.size() - done) + " 項未完成", 11, ACCENT, true);
        count.setPadding(dp(8), dp(6), dp(8), dp(6));
        count.setBackground(shape(LIGHT, 12));
        heading.addView(count);
        agenda.addView(heading);
        TextView detail = label(selectedDate.format(DateTimeFormatter.ofPattern("M月d日 E", LOCALE))
                + " · 待辦 " + done + "/" + tasks.size() + " · 備忘錄 " + memos.size(), 11, MUTED, false);
        detail.setPadding(0, dp(6), 0, dp(10));
        agenda.addView(detail);
        if (tasks.stream().anyMatch(task -> !task.done && !task.reminder.isEmpty() && !task.reminderDelivered)
                && !ReminderScheduler.canNotify(this)) {
            TextView permission = button("通知尚未開啟 · 點此開啟通知", LIGHT, ACCENT);
            permission.setTextSize(12);
            permission.setOnClickListener(view -> requestNotificationAccess());
            agenda.addView(permission, new LinearLayout.LayoutParams(-1, dp(44)));
            addSpace(agenda, 8);
        }
        if (!tasks.isEmpty()) {
            AppProgress progress = new AppProgress(this, (int) done, tasks.size());
            agenda.addView(progress, new LinearLayout.LayoutParams(-1, dp(3)));
            addSpace(agenda, 10);
        }
        LinearLayout taskContainer = column();
        taskContainer.setId(R.id.task_container);
        if (tasks.isEmpty() && memos.isEmpty()) {
            LinearLayout empty = column();
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(14), dp(20), dp(14), dp(20));
            empty.setBackground(shape(Color.WHITE, 20));
            empty.addView(label("這一天還沒有安排", 16, INK, true));
            TextView text = label("用下方按鈕新增待辦或備忘錄。", 12, MUTED, false);
            text.setGravity(Gravity.CENTER);
            text.setPadding(0, dp(8), 0, 0);
            empty.addView(text);
            taskContainer.addView(empty, new LinearLayout.LayoutParams(-1, -2));
        }
        for (Task task : tasks) {
            if (!task.done) {
                addTaskCard(taskContainer, task);
            }
        }
        LinearLayout memoContainer = column();
        memoContainer.setId(R.id.memo_container);
        if (!memos.isEmpty()) {
            TextView memoHeading = label("備忘錄 · " + memos.size(), 12, MUTED, true);
            memoHeading.setPadding(0, dp(6), 0, dp(8));
            memoContainer.addView(memoHeading);
            for (Task memo : memos) {
                addMemoCard(memoContainer, memo);
            }
        } else {
            memoContainer.setVisibility(View.GONE);
        }
        taskContainer.addView(memoContainer, new LinearLayout.LayoutParams(-1, -2));
        if (done > 0) {
            TextView completed = label("已完成", 12, MUTED, true);
            completed.setPadding(0, dp(7), 0, dp(10));
            taskContainer.addView(completed);
            for (Task task : tasks) {
                if (task.done) {
                    addTaskCard(taskContainer, task);
                }
            }
        }
        agenda.addView(taskContainer, new LinearLayout.LayoutParams(-1, -2));
    }

    private void addMemoCard(LinearLayout parent, Task memo) {
        LinearLayout card = row();
        card.setPadding(dp(12), dp(12), dp(14), dp(12));
        card.setBackground(shape(TaskColors.light(memo.color), 17));
        View stripe = new View(this);
        stripe.setBackground(shape(memo.color, 3));
        card.addView(stripe, new LinearLayout.LayoutParams(dp(4), dp(44)));
        LinearLayout text = column();
        text.setPadding(dp(12), 0, dp(8), 0);
        TextView title = label(memo.title, 16, INK, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        text.addView(title);
        if (!memo.note.isEmpty()) {
            TextView note = label(memo.note, 13, INK, false);
            note.setPadding(0, dp(7), 0, 0);
            note.setMaxLines(5);
            note.setEllipsize(TextUtils.TruncateAt.END);
            text.addView(note);
        }
        if (memo.spansDays()) {
            TextView dates = label(memo.dateRangeLabel(), 11, memo.color, false);
            dates.setPadding(0, dp(7), 0, 0);
            text.addView(dates);
        }
        card.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        TextView edit = label("›", 23, memo.color, false);
        card.addView(edit, new LinearLayout.LayoutParams(dp(18), -2));
        card.setOnClickListener(view -> showEditor(memo));
        card.setContentDescription("編輯備忘錄：" + memo.title + "，" + memo.dateRangeLabel());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(9);
        parent.addView(card, params);
    }

    private void addTaskCard(LinearLayout parent, Task task) {
        LinearLayout card = row();
        card.setPadding(dp(10), dp(12), dp(14), dp(12));
        card.setBackground(shape(TaskColors.light(task.color), 17));
        View stripe = new View(this);
        stripe.setBackground(shape(task.color, 3));
        card.addView(stripe, new LinearLayout.LayoutParams(dp(4), dp(48)));
        AppCheck check = new AppCheck(this);
        check.setButtonTintList(ColorStateList.valueOf(task.color));
        check.setChecked(task.done);
        check.setContentDescription(task.title + (task.done ? "，恢復待辦" : "，標示完成"));
        check.setOnCheckedChangeListener((button, isChecked) -> {
            store.setDone(task.id, isChecked);
            changed();
        });
        card.addView(check, new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout text = column();
        text.setPadding(dp(3), 0, 0, 0);
        TextView title = label(task.title, 16, task.done ? MUTED : INK, !task.done);
        title.setMaxLines(3);
        title.setEllipsize(TextUtils.TruncateAt.END);
        if (task.done) {
            title.setPaintFlags(title.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        }
        text.addView(title);
        TextView time = label(task.scheduleLabel(), 12, task.done ? MUTED : task.color, false);
        time.setPadding(0, dp(5), 0, 0);
        text.addView(time);
        if (!task.reminder.isEmpty()) {
            String status = task.done ? " · 已取消" : task.reminderDelivered ? " · 已提醒" : "";
            TextView reminder = label("提醒 " + LocalDateTime.parse(task.reminder)
                    .format(DateTimeFormatter.ofPattern("M/d HH:mm", LOCALE)) + status, 11, MUTED, false);
            reminder.setPadding(0, dp(5), 0, 0);
            text.addView(reminder);
        }
        if (task.lineMinutes >= 0) {
            String lineText = task.lineSent ? "LINE 提醒已提交" : task.done ? "LINE 提醒已取消"
                    : !task.lineError.isEmpty() ? "LINE：" + task.lineError
                    : "LINE 提前 " + task.lineMinutes + " 分鐘 · " + task.lineAt().format(DateTimeFormatter.ofPattern("M/d HH:mm", LOCALE));
            TextView line = label(lineText, 11, MUTED, false);
            line.setPadding(0, dp(5), 0, 0);
            text.addView(line);
        }
        if (!task.note.isEmpty()) {
            TextView note = label(task.note, 12, MUTED, false);
            note.setPadding(0, dp(5), 0, 0);
            note.setMaxLines(2);
            note.setEllipsize(TextUtils.TruncateAt.END);
            text.addView(note);
        }
        card.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        TextView edit = label("›", 24, 0xFFA6B4A8, false);
        edit.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        card.addView(edit, new LinearLayout.LayoutParams(dp(20), -1));
        card.setOnClickListener(view -> showEditor(task));
        card.setContentDescription("編輯待辦：" + task.title + "，" + task.dateRangeLabel() + "，" + TaskColors.name(task.color));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(9);
        parent.addView(card, params);
    }

    private void changed() {
        TodayWidgetProvider.updateAll(this);
        render(true);
    }

    private void pickMainDate() {
        new AppDatePicker(this, (picker, year, month, day) -> {
            selectedDate = LocalDate.of(year, month + 1, day);
            displayedMonth = YearMonth.from(selectedDate);
            render(true);
        }, selectedDate.getYear(), selectedDate.getMonthValue() - 1, selectedDate.getDayOfMonth()).show();
    }

    private void showEditor(Task original) {
        showEditor(original, original != null && original.memo);
    }

    private void showEditor(Task original, boolean memo) {
        LocalDate[] editorDates = {original == null ? selectedDate : LocalDate.parse(original.day),
                original == null ? selectedDate : LocalDate.parse(original.endDay)};
        int[] editorColor = {original == null ? TaskColors.DEFAULT : original.color};
        String[] editorTime = {original == null ? "" : original.time};
        Runnable[] linePreview = {() -> { }};
        AppCheck lineEnabled = new AppCheck(this);
        lineEnabled.setId(R.id.task_line_enabled);
        lineEnabled.setText("LINE 訊息提醒");
        lineEnabled.setTextColor(INK);
        lineEnabled.setButtonTintList(ColorStateList.valueOf(ACCENT));
        lineEnabled.setChecked(original != null && original.lineMinutes >= 0);
        AppInput lineMinutes = new AppInput(this);
        lineMinutes.setId(R.id.task_line_minutes);
        lineMinutes.setSingleLine(true);
        lineMinutes.setInputType(InputType.TYPE_CLASS_NUMBER);
        lineMinutes.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        lineMinutes.setText(String.valueOf(original != null && original.lineMinutes >= 0 ? original.lineMinutes : 15));
        LocalDateTime initialReminder = editorDates[0].atTime(editorTime[0].isEmpty() ? LocalTime.of(9, 0) : LocalTime.parse(editorTime[0]));
        if (!initialReminder.isAfter(LocalDateTime.now())) {
            initialReminder = LocalDateTime.now().plusMinutes(10).withSecond(0).withNano(0);
        }
        LocalDateTime[] reminderAt = {original != null && !original.reminder.isEmpty()
                ? LocalDateTime.parse(original.reminder) : initialReminder};
        AppCheck remind = new AppCheck(this);
        remind.setId(R.id.task_reminder_enabled);
        remind.setText("通知提醒（一次）");
        remind.setTextColor(INK);
        remind.setTextSize(15);
        remind.setButtonTintList(ColorStateList.valueOf(ACCENT));
        remind.setChecked(original != null && !original.reminder.isEmpty());
        LinearLayout form = column();
        form.setPadding(dp(20), dp(4), dp(20), dp(16));
        AppInput title = new AppInput(this);
        title.setId(R.id.task_title_input);
        title.setHint(memo ? "標題（可留空）" : "要做什麼？");
        title.setTextSize(18);
        title.setSingleLine(true);
        title.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        title.setFilters(new InputFilter[]{new InputFilter.LengthFilter(160)});
        title.setText(original == null ? "" : original.title);
        form.addView(title, new LinearLayout.LayoutParams(-1, dp(56)));
        AppInput note = new AppInput(this);
        note.setId(R.id.task_note_input);
        note.setHint(memo ? "在這裡寫下想法、會議紀錄或提醒自己的話…" : "補充細節、地點或準備事項");
        note.setTextSize(memo ? 16 : 14);
        note.setMinLines(memo ? 6 : 2);
        note.setMaxLines(memo ? 12 : 5);
        note.setGravity(Gravity.TOP | Gravity.START);
        note.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        note.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2000)});
        note.setText(original == null ? "" : original.note);
        if (memo) {
            addSpace(form, 12);
            note.setPadding(dp(14), dp(14), dp(14), dp(14));
            note.setBackground(shape(0xFFFFFEF4, 12));
            note.setLineSpacing(dp(4), 1f);
            form.addView(note, new LinearLayout.LayoutParams(-1, -2));
            TextView notebookHint = label("小工具的記事本會持續保留這則內容，點開即可再次編輯。", 11, MUTED, false);
            notebookHint.setPadding(0, dp(9), 0, 0);
            form.addView(notebookHint);
        }
        addSpace(form, 16);
        DateTimeFormatter dateFormat = DateTimeFormatter.ofPattern("yyyy/M/d E", LOCALE);
        TextView startDate = button(editorDates[0].format(dateFormat), LIGHT, ACCENT);
        startDate.setId(R.id.task_start_date);
        startDate.setContentDescription("開始日期");
        TextView endDate = button(editorDates[1].format(dateFormat), LIGHT, ACCENT);
        endDate.setId(R.id.task_end_date);
        endDate.setContentDescription("結束日期");
        Runnable refreshDates = () -> {
            startDate.setText(editorDates[0].format(dateFormat));
            endDate.setText(editorDates[1].format(dateFormat));
            linePreview[0].run();
        };
        startDate.setOnClickListener(view -> new AppDatePicker(this, (picker, year, month, day) -> {
            boolean singleDay = editorDates[0].equals(editorDates[1]);
            editorDates[0] = LocalDate.of(year, month + 1, day);
            if (singleDay || editorDates[1].isBefore(editorDates[0])) {
                editorDates[1] = editorDates[0];
            }
            refreshDates.run();
        }, editorDates[0].getYear(), editorDates[0].getMonthValue() - 1, editorDates[0].getDayOfMonth()).show());
        endDate.setOnClickListener(view -> {
            AppDatePicker picker = new AppDatePicker(this, (datePicker, year, month, day) -> {
                editorDates[1] = LocalDate.of(year, month + 1, day);
                refreshDates.run();
            }, editorDates[1].getYear(), editorDates[1].getMonthValue() - 1, editorDates[1].getDayOfMonth());
            picker.setMinDate(editorDates[0].atStartOfDay(java.time.ZoneId.systemDefault())
                    .toInstant().toEpochMilli());
            picker.show();
        });
        form.addView(label("開始日期", 12, MUTED, true));
        LinearLayout.LayoutParams startParams = new LinearLayout.LayoutParams(-1, dp(48));
        startParams.topMargin = dp(7);
        form.addView(startDate, startParams);
        addSpace(form, 12);
        form.addView(label("結束日期", 12, MUTED, true));
        LinearLayout.LayoutParams endParams = new LinearLayout.LayoutParams(-1, dp(48));
        endParams.topMargin = dp(7);
        form.addView(endDate, endParams);
        TextView rangeHint = label("跨天事項會顯示在期間的每一天，包含開始與結束日。", 11, MUTED, false);
        rangeHint.setPadding(0, dp(8), 0, 0);
        form.addView(rangeHint);
        if (!memo) {
            addSpace(form, 14);
            form.addView(remind, new LinearLayout.LayoutParams(-1, dp(48)));
            LinearLayout reminderPanel = column();
            reminderPanel.setPadding(dp(10), dp(10), dp(10), dp(10));
            reminderPanel.setBackground(shape(0xFFF1F5EF, 14));
            TextView reminderDate = button("", Color.WHITE, ACCENT);
            reminderDate.setId(R.id.task_reminder_date);
            reminderDate.setContentDescription("提醒日期");
            TextView reminderTime = button("", Color.WHITE, ACCENT);
            reminderTime.setId(R.id.task_reminder_time);
            reminderTime.setContentDescription("提醒時間");
            Runnable refreshReminderDate = () -> {
                reminderDate.setText(reminderAt[0].format(DateTimeFormatter.ofPattern("yyyy/M/d E", LOCALE)));
                reminderTime.setText(reminderAt[0].format(DateTimeFormatter.ofPattern("HH:mm", LOCALE)));
            };
            reminderDate.setOnClickListener(view -> new AppDatePicker(this, (picker, year, month, day) -> {
                reminderAt[0] = LocalDateTime.of(LocalDate.of(year, month + 1, day), reminderAt[0].toLocalTime());
                refreshReminderDate.run();
            }, reminderAt[0].getYear(), reminderAt[0].getMonthValue() - 1, reminderAt[0].getDayOfMonth()).show());
            reminderTime.setOnClickListener(view -> new AppTimePicker(this, (picker, hour, minute) -> {
                reminderAt[0] = reminderAt[0].withHour(hour).withMinute(minute).withSecond(0).withNano(0);
                refreshReminderDate.run();
            }, reminderAt[0].getHour(), reminderAt[0].getMinute(), true).show());
            refreshReminderDate.run();
            reminderPanel.addView(label("提醒日期", 11, MUTED, true));
            LinearLayout.LayoutParams reminderDateParams = new LinearLayout.LayoutParams(-1, dp(48));
            reminderDateParams.topMargin = dp(5);
            reminderPanel.addView(reminderDate, reminderDateParams);
            addSpace(reminderPanel, 9);
            reminderPanel.addView(label("提醒時間", 11, MUTED, true));
            LinearLayout.LayoutParams reminderTimeParams = new LinearLayout.LayoutParams(-1, dp(48));
            reminderTimeParams.topMargin = dp(5);
            reminderPanel.addView(reminderTime, reminderTimeParams);
            TextView reminderHint = label("到時提醒一次；完成、刪除或關閉提醒後會取消。", 11, MUTED, false);
            reminderHint.setPadding(0, dp(9), 0, dp(7));
            reminderPanel.addView(reminderHint);
            TextView status = label("", 11, MUTED, false);
            status.setId(R.id.task_reminder_status);
            reminderPanel.addView(status);
            TextView notificationSettings = button("開啟通知", Color.WHITE, ACCENT);
            notificationSettings.setId(R.id.reminder_notification_settings);
            notificationSettings.setOnClickListener(view -> requestNotificationAccess());
            LinearLayout.LayoutParams notificationParams = new LinearLayout.LayoutParams(-1, dp(48));
            notificationParams.topMargin = dp(7);
            reminderPanel.addView(notificationSettings, notificationParams);
            TextView exactSettings = button("開啟準時提醒", Color.WHITE, ACCENT);
            exactSettings.setId(R.id.reminder_exact_settings);
            exactSettings.setOnClickListener(view -> openExactSettings());
            LinearLayout.LayoutParams exactParams = new LinearLayout.LayoutParams(-1, dp(48));
            exactParams.topMargin = dp(7);
            reminderPanel.addView(exactSettings, exactParams);
            refreshReminderStatus = () -> {
                boolean allowed = ReminderScheduler.canNotify(this);
                boolean exact = ReminderScheduler.canBeExact(this);
                status.setText(!allowed ? "尚未允許通知，提醒暫時無法顯示。"
                        : exact ? "通知與準時提醒已開啟。" : "通知已開啟；尚未允許準時提醒，系統可能延後通知。");
                notificationSettings.setVisibility(allowed ? View.GONE : View.VISIBLE);
                exactSettings.setVisibility(exact ? View.GONE : View.VISIBLE);
            };
            refreshReminderStatus.run();
            reminderPanel.setVisibility(remind.isChecked() ? View.VISIBLE : View.GONE);
            remind.setOnCheckedChangeListener((button, checked) -> {
                reminderPanel.setVisibility(checked ? View.VISIBLE : View.GONE);
                if (checked && Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    requestNotificationAccess();
                }
            });
            form.addView(reminderPanel, new LinearLayout.LayoutParams(-1, -2));
        }
        addSpace(form, 16);
        form.addView(label("事項顏色", 12, MUTED, true));
        TextView[] swatches = new TextView[TaskColors.VALUES.length];
        Runnable refreshColors = () -> {
            for (int index = 0; index < swatches.length; index++) {
                int color = TaskColors.VALUES[index];
                boolean chosen = color == editorColor[0];
                swatches[index].setText((chosen ? "✓ " : "") + TaskColors.NAMES[index]);
                swatches[index].setTextColor(chosen ? Color.WHITE : color);
                swatches[index].setBackground(shape(chosen ? color : TaskColors.light(color), 12));
                swatches[index].setSelected(chosen);
                swatches[index].setContentDescription(TaskColors.NAMES[index] + (chosen ? "，已選取" : "，點選使用"));
            }
        };
        LinearLayout palette = column();
        palette.setId(R.id.task_color_picker);
        for (int line = 0; line < 2; line++) {
            LinearLayout colorRow = row();
            for (int column = 0; column < 3; column++) {
                int index = line * 3 + column;
                swatches[index] = button(TaskColors.NAMES[index], LIGHT, TaskColors.VALUES[index]);
                swatches[index].setTag(TaskColors.VALUES[index]);
                swatches[index].setOnClickListener(view -> {
                    editorColor[0] = TaskColors.VALUES[index];
                    refreshColors.run();
                });
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(48), 1);
                params.setMarginEnd(column == 2 ? 0 : dp(6));
                params.topMargin = dp(6);
                colorRow.addView(swatches[index], params);
            }
            palette.addView(colorRow, new LinearLayout.LayoutParams(-1, -2));
        }
        form.addView(palette, new LinearLayout.LayoutParams(-1, -2));
        refreshColors.run();
        if (!memo) {
            addSpace(form, 16);
            form.addView(label("開始時間（選填）", 12, MUTED, true));
            LinearLayout timeRow = row();
            TextView time = button(editorTime[0].isEmpty() ? "不指定時間" : editorTime[0], LIGHT, ACCENT);
            TextView clearTime = button("清除", Color.TRANSPARENT, MUTED);
            clearTime.setTextSize(12);
            clearTime.setPadding(dp(12), 0, dp(12), 0);
            clearTime.setOnClickListener(view -> {
                editorTime[0] = "";
                time.setText("不指定時間");
                clearTime.setVisibility(View.GONE);
                linePreview[0].run();
            });
            clearTime.setVisibility(editorTime[0].isEmpty() ? View.GONE : View.VISIBLE);
            time.setOnClickListener(view -> {
                LocalTime initial = editorTime[0].isEmpty() ? LocalTime.now() : LocalTime.parse(editorTime[0]);
                new AppTimePicker(this, (picker, hour, minute) -> {
                    editorTime[0] = String.format(Locale.ROOT, "%02d:%02d", hour, minute);
                    time.setText(editorTime[0]);
                    clearTime.setVisibility(View.VISIBLE);
                    linePreview[0].run();
                }, initial.getHour(), initial.getMinute(), true).show();
            });
            timeRow.addView(time, new LinearLayout.LayoutParams(0, dp(48), 1));
            timeRow.addView(clearTime, new LinearLayout.LayoutParams(-2, dp(48)));
            LinearLayout.LayoutParams timeParams = new LinearLayout.LayoutParams(-1, -2);
            timeParams.topMargin = dp(7);
            form.addView(timeRow, timeParams);
            addSpace(form, 16);
        }
        if (!memo) {
            form.addView(lineEnabled, new LinearLayout.LayoutParams(-1, dp(48)));
            LinearLayout linePanel = column();
            linePanel.setPadding(dp(12), dp(10), dp(12), dp(12));
            linePanel.setBackground(shape(0xFFF0F5EF, 14));
            linePanel.addView(label("提前多久傳送（分鐘；0 代表開始時傳送）", 12, MUTED, true));
            linePanel.addView(lineMinutes, new LinearLayout.LayoutParams(-1, dp(48)));
            LinearLayout presets = row();
            int[] presetValues = {15, 30, 60, 1440};
            String[] presetNames = {"15 分", "30 分", "1 小時", "1 天"};
            for (int index = 0; index < presetValues.length; index++) {
                int value = presetValues[index];
                TextView preset = button(presetNames[index], Color.WHITE, ACCENT);
                preset.setTextSize(12);
                preset.setOnClickListener(view -> lineMinutes.setText(String.valueOf(value)));
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(44), 1);
                params.setMarginEnd(dp(4));
                presets.addView(preset, params);
            }
            linePanel.addView(presets, new LinearLayout.LayoutParams(-1, -2));
            TextView status = label("", 12, MUTED, false);
            status.setId(R.id.task_line_preview);
            status.setPadding(0, dp(10), 0, dp(8));
            linePanel.addView(status);
            TextView settings = button("LINE 連線設定", Color.WHITE, ACCENT);
            settings.setOnClickListener(view -> showLineSettings());
            linePanel.addView(settings, new LinearLayout.LayoutParams(-1, dp(48)));
            TextView exact = button("準時提醒設定", Color.TRANSPARENT, ACCENT);
            exact.setTextSize(12);
            exact.setOnClickListener(view -> openExactSettings());
            exact.setVisibility(ReminderScheduler.canBeExact(this) ? View.GONE : View.VISIBLE);
            linePanel.addView(exact, new LinearLayout.LayoutParams(-1, dp(44)));
            TextView hint = label("訊息由手機連網傳送，關機、離線或省電限制可能延後。", 11, MUTED, false);
            hint.setPadding(0, dp(8), 0, 0);
            linePanel.addView(hint);
            linePreview[0] = () -> {
                if (!LineConnection.configured(this)) { status.setText("尚未設定 LINE，請先完成連線設定。"); return; }
                if (editorTime[0].isEmpty()) { status.setText("請先在上方設定待辦開始時間。"); return; }
                try {
                    int minutes = Integer.parseInt(lineMinutes.getText().toString());
                    if (minutes < 0 || minutes > 525600) throw new NumberFormatException();
                    LocalDateTime sendAt = editorDates[0].atTime(LocalTime.parse(editorTime[0])).minusMinutes(minutes);
                    status.setText("預計傳送：" + sendAt.format(DateTimeFormatter.ofPattern("yyyy/M/d HH:mm", LOCALE)));
                } catch (NumberFormatException exception) { status.setText("請輸入 0～525600 分鐘。"); }
            };
            refreshLineStatus = linePreview[0];
            lineMinutes.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) { }
                @Override public void onTextChanged(CharSequence text, int start, int before, int count) { linePreview[0].run(); }
                @Override public void afterTextChanged(Editable text) { }
            });
            linePanel.setVisibility(lineEnabled.isChecked() ? View.VISIBLE : View.GONE);
            lineEnabled.setOnCheckedChangeListener((button, checked) -> {
                linePanel.setVisibility(checked ? View.VISIBLE : View.GONE);
                linePreview[0].run();
            });
            linePreview[0].run();
            form.addView(linePanel, new LinearLayout.LayoutParams(-1, -2));
        }
        if (!memo) {
            addSpace(form, 16);
            form.addView(label("備註（選填）", 12, MUTED, true));
            form.addView(note, new LinearLayout.LayoutParams(-1, -2));
        }
        ScrollView formScroll = new ScrollView(this);
        formScroll.addView(form);
        AppDialog.Builder builder = new AppDialog.Builder(this).setTitle((original == null ? "新增" : "編輯") + (memo ? "備忘錄" : "待辦"))
                .setSubtitle(memo ? "留下想法，在 App 和桌面小工具隨時接著寫" : "安排日期、選擇顏色，設定適合你的提醒")
                .setView(formScroll).setNegativeButton("取消", null).setPositiveButton("儲存", null);
        if (original != null) {
            builder.setNeutralButton("刪除", null);
        }
        AppDialog dialog = builder.create();
        dialog.setOnShowListener(ignored -> {
            dialog.getButton(AppDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
                if (memo && title.getText().toString().trim().isEmpty() && !note.getText().toString().trim().isEmpty()) {
                    String firstLine = note.getText().toString().trim().split("\n", 2)[0];
                    int length = Math.min(160, firstLine.length());
                    if (length > 0 && Character.isHighSurrogate(firstLine.charAt(length - 1))) {
                        length--;
                    }
                    title.setText(firstLine.substring(0, length));
                }
                if (title.getText().toString().trim().isEmpty()) {
                    title.setError(memo ? "請輸入標題或記事內容" : "請輸入事項名稱");
                    title.requestFocus();
                    return;
                }
                String reminderValue = !memo && remind.isChecked() ? reminderAt[0].toString() : "";
                if (!reminderValue.isEmpty() && !reminderAt[0].isAfter(LocalDateTime.now())
                        && (original == null || !original.reminder.equals(reminderValue))) {
                    Toast.makeText(this, "請選擇未來的提醒日期與時間。", Toast.LENGTH_LONG).show();
                    return;
                }
                int lineLead = -1;
                if (!memo && lineEnabled.isChecked()) {
                    if (!LineConnection.configured(this)) {
                        Toast.makeText(this, "請先完成 LINE 連線設定。", Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (editorTime[0].isEmpty()) {
                        Toast.makeText(this, "請先設定待辦開始時間。", Toast.LENGTH_LONG).show();
                        return;
                    }
                    try {
                        lineLead = Integer.parseInt(lineMinutes.getText().toString());
                        if (lineLead < 0 || lineLead > 525600) throw new NumberFormatException();
                    } catch (NumberFormatException exception) {
                        lineMinutes.setError("請輸入 0～525600 分鐘");
                        return;
                    }
                    LocalDateTime lineAt = editorDates[0].atTime(LocalTime.parse(editorTime[0])).minusMinutes(lineLead);
                    boolean unchanged = original != null && original.lineMinutes == lineLead
                            && original.day.equals(editorDates[0].toString()) && original.time.equals(editorTime[0]);
                    if (!lineAt.isAfter(LocalDateTime.now()) && !unchanged) {
                        Toast.makeText(this, "LINE 預計傳送時間已過，請調整開始時間或提前分鐘數。", Toast.LENGTH_LONG).show();
                        return;
                    }
                }
                try {
                    Task latest = original == null ? null : store.find(original.id);
                    if (original != null && latest == null) {
                        Toast.makeText(this, "這項待辦已被刪除，請重新新增。", Toast.LENGTH_LONG).show();
                        dialog.dismiss();
                        changed();
                        return;
                    }
                    Task saved = new Task(original == null ? 0 : original.id, title.getText().toString(), note.getText().toString(),
                            editorDates[0].toString(), editorDates[1].toString(), editorTime[0], editorColor[0], latest != null && latest.done, memo, reminderValue, lineLead);
                    store.save(saved);
                    if (original == null || !saved.includes(selectedDate)) {
                        selectedDate = editorDates[0];
                    }
                    displayedMonth = YearMonth.from(selectedDate);
                    dialog.dismiss();
                    changed();
                } catch (IllegalArgumentException exception) {
                    title.setError(exception.getMessage());
                }
            });
            if (original != null) {
                dialog.getButton(AppDialog.BUTTON_NEUTRAL).setTextColor(0xFFA4463B);
                dialog.getButton(AppDialog.BUTTON_NEUTRAL).setOnClickListener(view -> new AppDialog.Builder(this)
                        .setTitle(memo ? "刪除這則備忘錄？" : "刪除這項待辦？").setMessage(original.title)
                        .setNegativeButton("取消", null).setPositiveButton("刪除", (confirm, which) -> {
                            store.delete(original.id);
                            dialog.dismiss();
                            changed();
                        }).show());
            }
        });
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        title.setSelection(title.length());
    }

    private void showSettingsMenu() {
        new AppDialog.Builder(this).setTitle("設定").setItems(new String[]{"桌面小工具", "LINE 通知設定", "LINE 綁定說明"}, (dialog, index) -> {
            if (index == 0) showWidgetHelp();
            else if (index == 1) showLineSettings();
            else LineBindingHelp.show(this);
        }).show();
    }

    private void showLineSettings() {
        RelaySettingsDialog.show(this, () -> {
            if (refreshLineStatus != null) refreshLineStatus.run();
            render(true);
        });
    }

    private void requestNotificationAccess() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            boolean asked = getPreferences(MODE_PRIVATE).getBoolean("notification_permission_asked", false);
            if (!asked || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
                getPreferences(MODE_PRIVATE).edit().putBoolean("notification_permission_asked", true).apply();
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFICATION_PERMISSION);
                return;
            }
        }
        openSettings(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
    }

    private void openExactSettings() {
        if (Build.VERSION.SDK_INT >= 31) {
            openSettings(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + getPackageName())));
        }
    }

    private void openSettings(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException ignored) {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == NOTIFICATION_PERMISSION) {
            if (refreshReminderStatus != null) {
                refreshReminderStatus.run();
            }
            ReminderScheduler.restore(this);
            render(true);
        }
    }

    private void showWidgetHelp() {
        AppWidgetManager manager = AppWidgetManager.getInstance(this);
        boolean supported = manager.isRequestPinAppWidgetSupported();
        AppDialog.Builder builder = new AppDialog.Builder(this).setTitle("待辦與記事本，放在桌面")
                .setMessage("今天的待辦與全部備忘錄共用一個可捲動清單。沒有備忘錄時，整個空間都可顯示待辦；項目較多可上下捲動查看。點待辦可勾選完成，點記事內容可開啟編輯，儲存後小工具會同步更新。\n\n你也可以回到手機桌面，長按空白處 →「小工具」→ 找到「日常清單」，再拖到桌面。長按小工具並拉高邊框，可同時看到更多內容。")
                .setNegativeButton("知道了", null);
        if (supported) {
            builder.setPositiveButton("加入桌面", (dialog, which) -> {
                boolean requested = manager.requestPinAppWidget(new ComponentName(this, TodayWidgetProvider.class), null, null);
                Toast.makeText(this, requested ? "請在手機提示中確認加入小工具。" : "請長按桌面空白處，從小工具選單加入。", Toast.LENGTH_LONG).show();
            });
        }
        builder.show();
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    private TextView label(String text, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setFontFeatureSettings("kern");
        view.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        view.setIncludeFontPadding(false);
        return view;
    }

    private TextView button(String text, int background, int foreground) {
        AppButton view = new AppButton(this).style(background, foreground);
        view.setText(text);
        view.setPadding(0, 0, 0, 0);
        return view;
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private void addSpace(LinearLayout parent, int height) {
        parent.addView(new View(this), new LinearLayout.LayoutParams(1, dp(height)));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
