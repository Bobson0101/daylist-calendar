package com.daylist.app;

import android.content.Context;
import android.graphics.Color;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Locale;

public final class AppDatePicker extends AppDialog {
    public interface OnDateSetListener { void onDateSet(AppDatePicker picker, int year, int month, int day); }
    private LocalDate selected;
    private LocalDate minimum;
    private YearMonth month;
    private final LinearLayout calendar;
    private final TextView selectedLabel;
    private final OnDateSetListener listener;

    public AppDatePicker(Context context, OnDateSetListener listener, int year, int month, int day) {
        super(context);
        this.listener = listener;
        selected = LocalDate.of(year, month + 1, day);
        this.month = YearMonth.from(selected);
        LinearLayout body = AppUi.column(context);
        body.setPadding(AppUi.dp(context, 16), 0, AppUi.dp(context, 16), AppUi.dp(context, 8));
        selectedLabel = AppUi.text(context, "", 18, AppUi.ACCENT, true);
        selectedLabel.setGravity(Gravity.CENTER);
        selectedLabel.setPadding(0, AppUi.dp(context, 14), 0, AppUi.dp(context, 14));
        selectedLabel.setBackground(AppUi.shape(context, AppUi.LIGHT, 16, Color.TRANSPARENT));
        body.addView(selectedLabel, new LinearLayout.LayoutParams(-1, -2));
        calendar = AppUi.column(context);
        body.addView(calendar, new LinearLayout.LayoutParams(-1, -2));
        ScrollView scroll = new ScrollView(context);
        scroll.addView(body);
        LinkedHashMap<Integer, String> labels = new LinkedHashMap<>();
        labels.put(BUTTON_NEGATIVE, "取消");
        labels.put(BUTTON_POSITIVE, "選好日期");
        build("選擇日期", "點選年月可快速跳到其他月份", scroll, labels, new LinkedHashMap<>());
        getButton(BUTTON_POSITIVE).setOnClickListener(view -> {
            if (this.listener != null) this.listener.onDateSet(this, selected.getYear(), selected.getMonthValue() - 1, selected.getDayOfMonth());
            dismiss();
        });
        refresh();
    }

    public void updateDate(int year, int month, int day) {
        selected = LocalDate.of(year, month + 1, day);
        if (minimum != null && selected.isBefore(minimum)) selected = minimum;
        this.month = YearMonth.from(selected);
        refresh();
    }

    public LocalDate getSelectedDate() { return selected; }

    public void setMinDate(long millis) {
        minimum = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate();
        if (selected.isBefore(minimum)) updateDate(minimum.getYear(), minimum.getMonthValue() - 1, minimum.getDayOfMonth());
        else refresh();
    }

    private void refresh() {
        Context context = getContext();
        selectedLabel.setText(selected.format(DateTimeFormatter.ofPattern("yyyy / M / d  EEEE", Locale.TAIWAN)));
        calendar.removeAllViews();
        LinearLayout navigation = AppUi.row(context);
        AppButton previous = new AppButton(context).style(Color.TRANSPARENT, AppUi.ACCENT);
        previous.setText("‹");
        previous.setTextSize(28);
        previous.setContentDescription("上個月");
        previous.setEnabled(month.isAfter(YearMonth.of(1, 1))
                && (minimum == null || month.atDay(1).isAfter(minimum.withDayOfMonth(1))));
        previous.setOnClickListener(view -> { month = month.minusMonths(1); refresh(); });
        navigation.addView(previous, new LinearLayout.LayoutParams(AppUi.dp(context, 48), AppUi.dp(context, 52)));
        AppButton title = new AppButton(context).style(Color.TRANSPARENT, AppUi.INK);
        title.setText(month.format(DateTimeFormatter.ofPattern("yyyy年 M月", Locale.TAIWAN)) + "  ⌄");
        title.setTextSize(16);
        title.setContentDescription("快速選擇年月");
        title.setOnClickListener(view -> chooseMonth());
        navigation.addView(title, new LinearLayout.LayoutParams(0, AppUi.dp(context, 52), 1));
        AppButton next = new AppButton(context).style(Color.TRANSPARENT, AppUi.ACCENT);
        next.setText("›");
        next.setTextSize(28);
        next.setContentDescription("下個月");
        next.setEnabled(month.isBefore(YearMonth.of(9999, 12)));
        next.setOnClickListener(view -> { month = month.plusMonths(1); refresh(); });
        navigation.addView(next, new LinearLayout.LayoutParams(AppUi.dp(context, 48), AppUi.dp(context, 52)));
        calendar.addView(navigation);
        LinearLayout weekdays = AppUi.row(context);
        String[] names = {"日", "一", "二", "三", "四", "五", "六"};
        for (int index = 0; index < 7; index++) {
            TextView name = AppUi.text(context, names[index], 12, index == 0 || index == 6 ? 0xFFA26E59 : AppUi.MUTED, false);
            name.setGravity(Gravity.CENTER);
            weekdays.addView(name, new LinearLayout.LayoutParams(0, AppUi.dp(context, 30), 1));
        }
        calendar.addView(weekdays);
        GridLayout grid = new GridLayout(context);
        grid.setColumnCount(7);
        int offset = month.atDay(1).getDayOfWeek().getValue() % 7;
        int count = ((offset + month.lengthOfMonth() + 6) / 7) * 7;
        LocalDate start = month.atDay(1).minusDays(offset);
        for (int index = 0; index < count; index++) {
            LocalDate date = start.plusDays(index);
            boolean chosen = date.equals(selected);
            boolean current = YearMonth.from(date).equals(month);
            AppButton cell = new AppButton(context).style(chosen ? AppUi.ACCENT : Color.TRANSPARENT,
                    chosen ? Color.WHITE : current ? AppUi.INK : 0xFFABB7AF);
            cell.setPadding(0, 0, 0, 0);
            cell.setText(String.valueOf(date.getDayOfMonth()));
            cell.setTag(date);
            cell.setSelected(chosen);
            cell.setEnabled(minimum == null || !date.isBefore(minimum));
            cell.setContentDescription(date.format(DateTimeFormatter.ofPattern("yyyy年M月d日 EEEE", Locale.TAIWAN)) + (chosen ? "，已選取" : ""));
            cell.setOnClickListener(view -> updateDate(date.getYear(), date.getMonthValue() - 1, date.getDayOfMonth()));
            GridLayout.LayoutParams params = new GridLayout.LayoutParams(GridLayout.spec(index / 7), GridLayout.spec(index % 7, 1f));
            params.width = 0;
            params.height = AppUi.dp(context, 44);
            params.setMargins(AppUi.dp(context, 1), AppUi.dp(context, 2), AppUi.dp(context, 1), AppUi.dp(context, 2));
            grid.addView(cell, params);
        }
        calendar.addView(grid);
    }

    private void chooseMonth() {
        Context context = getContext();
        LinearLayout content = AppUi.column(context);
        content.setPadding(AppUi.dp(context, 20), 0, AppUi.dp(context, 20), AppUi.dp(context, 8));
        AppInput year = new AppInput(context);
        year.setInputType(InputType.TYPE_CLASS_NUMBER);
        year.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        year.setSingleLine(true);
        year.setContentDescription("年份");
        year.setText(String.valueOf(month.getYear()));
        content.addView(year, new LinearLayout.LayoutParams(-1, -2));
        AppUi.space(content, 12);
        GridLayout months = new GridLayout(context);
        months.setColumnCount(3);
        AppDialog jump = new AppDialog.Builder(context).setTitle("快速選擇年月").setSubtitle("輸入年份，再點選月份")
                .setView(content).setNegativeButton("取消", null).create();
        for (int index = 0; index < 12; index++) {
            final int value = index + 1;
            AppButton item = new AppButton(context);
            item.setText(value + "月");
            item.setOnClickListener(view -> {
                try {
                    int chosenYear = Integer.parseInt(year.getText().toString());
                    if (chosenYear < 1 || chosenYear > 9999) throw new IllegalArgumentException();
                    YearMonth target = YearMonth.of(chosenYear, value);
                    if (minimum != null && target.atEndOfMonth().isBefore(minimum)) {
                        year.setError("不能早於開始日期");
                        return;
                    }
                    month = target;
                    refresh();
                    jump.dismiss();
                } catch (IllegalArgumentException exception) { year.setError("請輸入有效的年份"); }
            });
            GridLayout.LayoutParams params = new GridLayout.LayoutParams(GridLayout.spec(index / 3), GridLayout.spec(index % 3, 1f));
            params.width = 0;
            params.height = AppUi.dp(context, 48);
            params.setMargins(AppUi.dp(context, 3), AppUi.dp(context, 4), AppUi.dp(context, 3), AppUi.dp(context, 4));
            months.addView(item, params);
        }
        content.addView(months);
        jump.show();
    }
}
