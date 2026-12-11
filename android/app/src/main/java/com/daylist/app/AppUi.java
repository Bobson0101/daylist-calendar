package com.daylist.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

final class AppUi {
    static final int ACCENT = 0xFF256B55;
    static final int INK = 0xFF20372C;
    static final int MUTED = 0xFF718176;
    static final int PAGE = 0xFFF5F7F3;
    static final int LIGHT = 0xFFEAF2EC;
    static final int BORDER = 0xFFDFE7E0;
    static final int RED = 0xFFA4463B;

    private AppUi() { }

    static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static TextView text(Context context, CharSequence value, int size, int color, boolean bold) {
        TextView text = new TextView(context);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        text.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        text.setIncludeFontPadding(false);
        text.setLineSpacing(dp(context, 3), 1f);
        return text;
    }

    static LinearLayout column(Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    static LinearLayout row(Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    static GradientDrawable shape(Context context, int color, int radius, int stroke) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(context, radius));
        if (stroke != Color.TRANSPARENT) drawable.setStroke(dp(context, 1), stroke);
        return drawable;
    }

    static RippleDrawable ripple(Context context, int color, int radius, int stroke) {
        return new RippleDrawable(ColorStateList.valueOf(0x22256B55), shape(context, color, radius, stroke),
                shape(context, Color.WHITE, radius, Color.TRANSPARENT));
    }

    static void space(LinearLayout parent, int height) {
        parent.addView(new View(parent.getContext()), new LinearLayout.LayoutParams(1, dp(parent.getContext(), height)));
    }

    static void section(LinearLayout parent, String title, String subtitle) {
        Context context = parent.getContext();
        AppUi.space(parent, 20);
        parent.addView(text(context, title, 16, INK, true));
        if (subtitle != null) {
            TextView detail = text(context, subtitle, 13, MUTED, false);
            detail.setPadding(0, dp(context, 6), 0, dp(context, 4));
            parent.addView(detail);
        }
    }
}
