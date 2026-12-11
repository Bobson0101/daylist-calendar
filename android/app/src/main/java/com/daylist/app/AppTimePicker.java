package com.daylist.app;

import android.content.Context;
import android.graphics.Color;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.Locale;

public final class AppTimePicker extends AppDialog {
    public interface OnTimeSetListener { void onTimeSet(AppTimePicker picker, int hour, int minute); }
    private final AppInput hour;
    private final AppInput minute;

    public AppTimePicker(Context context, OnTimeSetListener listener, int hour, int minute, boolean use24Hour) {
        super(context);
        LinearLayout content = AppUi.column(context);
        content.setPadding(AppUi.dp(context, 20), 0, AppUi.dp(context, 20), AppUi.dp(context, 12));
        LinearLayout clock = AppUi.row(context);
        this.hour = number(context, R.id.picker_time_hour, "小時");
        this.minute = number(context, R.id.picker_time_minute, "分鐘");
        clock.addView(stepper(context, this.hour, 24), new LinearLayout.LayoutParams(0, -2, 1));
        TextView colon = AppUi.text(context, ":", 32, AppUi.ACCENT, true);
        colon.setGravity(Gravity.CENTER);
        clock.addView(colon, new LinearLayout.LayoutParams(AppUi.dp(context, 32), -2));
        clock.addView(stepper(context, this.minute, 60), new LinearLayout.LayoutParams(0, -2, 1));
        content.addView(clock, new LinearLayout.LayoutParams(-1, -2));
        AppUi.space(content, 16);
        content.addView(AppUi.text(context, "常用時間", 12, AppUi.MUTED, true));
        LinearLayout presets = AppUi.row(context);
        String[] titles = {"現在", "09:00", "12:00", "18:00"};
        for (int index = 0; index < titles.length; index++) {
            String title = titles[index];
            AppButton preset = new AppButton(context).style(Color.WHITE, AppUi.ACCENT);
            preset.setTextSize(12);
            preset.setPadding(0, AppUi.dp(context, 12), 0, AppUi.dp(context, 12));
            preset.setText(title);
            preset.setOnClickListener(view -> {
                LocalTime value = title.equals("現在") ? LocalTime.now() : LocalTime.parse(title);
                updateTime(value.getHour(), value.getMinute());
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
            if (index > 0) params.setMarginStart(AppUi.dp(context, 5));
            presets.addView(preset, params);
        }
        AppUi.space(content, 8);
        content.addView(presets);
        ScrollView scroll = new ScrollView(context);
        scroll.addView(content);
        LinkedHashMap<Integer, String> labels = new LinkedHashMap<>();
        labels.put(BUTTON_NEGATIVE, "取消");
        labels.put(BUTTON_POSITIVE, "選好時間");
        build("選擇時間", "24 小時制，可輸入數字或用上下按鈕調整", scroll, labels, new LinkedHashMap<>());
        updateTime(hour, minute);
        getButton(BUTTON_POSITIVE).setOnClickListener(view -> {
            Integer h = valid(this.hour, 23);
            Integer m = valid(this.minute, 59);
            if (h == null || m == null) return;
            if (listener != null) listener.onTimeSet(this, h, m);
            dismiss();
        });
    }

    public void updateTime(int hour, int minute) {
        this.hour.setText(String.format(Locale.ROOT, "%02d", hour));
        this.minute.setText(String.format(Locale.ROOT, "%02d", minute));
    }

    private AppInput number(Context context, int id, String label) {
        AppInput input = new AppInput(context);
        input.setId(id);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2)});
        input.setTextSize(32);
        input.setGravity(Gravity.CENTER);
        input.setSelectAllOnFocus(true);
        input.setContentDescription(label);
        return input;
    }

    private View stepper(Context context, AppInput input, int modulus) {
        LinearLayout column = AppUi.column(context);
        column.addView(AppUi.text(context, modulus == 24 ? "小時" : "分鐘", 12, AppUi.MUTED, true));
        for (int delta : new int[]{1, 0, -1}) {
            if (delta == 0) {
                column.addView(input, new LinearLayout.LayoutParams(-1, AppUi.dp(context, 80)));
            } else {
                AppButton button = new AppButton(context).style(Color.TRANSPARENT, AppUi.ACCENT);
                button.setText(delta > 0 ? "＋" : "−");
                button.setTextSize(22);
                button.setContentDescription((delta > 0 ? "增加" : "減少") + (modulus == 24 ? "一小時" : "一分鐘"));
                button.setOnClickListener(view -> {
                    int current;
                    try { current = Integer.parseInt(input.getText().toString()); }
                    catch (NumberFormatException exception) { current = 0; }
                    input.setText(String.format(Locale.ROOT, "%02d", Math.floorMod(current + delta, modulus)));
                });
                column.addView(button, new LinearLayout.LayoutParams(-1, AppUi.dp(context, 48)));
            }
        }
        return column;
    }

    private Integer valid(AppInput input, int maximum) {
        try {
            int value = Integer.parseInt(input.getText().toString());
            if (value < 0 || value > maximum) throw new NumberFormatException();
            return value;
        } catch (NumberFormatException exception) {
            input.setError("0～" + maximum);
            return null;
        }
    }
}
