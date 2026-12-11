package com.daylist.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

public final class AppButton extends TextView {
    public AppButton(Context context) {
        super(context);
        setTextSize(14);
        setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        setGravity(Gravity.CENTER);
        setIncludeFontPadding(false);
        setPadding(AppUi.dp(context, 12), AppUi.dp(context, 12), AppUi.dp(context, 12), AppUi.dp(context, 12));
        setMinHeight(AppUi.dp(context, 48));
        setClickable(true);
        setFocusable(true);
        style(AppUi.LIGHT, AppUi.ACCENT);
    }

    public AppButton style(int background, int foreground) {
        setBackground(AppUi.ripple(getContext(), background, 15,
                background == Color.WHITE ? AppUi.BORDER : Color.TRANSPARENT));
        setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}},
                new int[]{0xFF98A69D, foreground}));
        return this;
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        setAlpha(enabled ? 1f : 0.5f);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.Button");
    }
}
