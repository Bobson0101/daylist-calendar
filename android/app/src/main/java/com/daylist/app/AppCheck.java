package com.daylist.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Checkable;
import android.widget.TextView;

public final class AppCheck extends TextView implements Checkable {
    public interface OnCheckedChangeListener { void onCheckedChanged(AppCheck view, boolean checked); }
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean checked;
    private int color = AppUi.ACCENT;
    private OnCheckedChangeListener listener;

    public AppCheck(Context context) {
        super(context);
        setTextSize(15);
        setTextColor(AppUi.INK);
        setGravity(android.view.Gravity.CENTER_VERTICAL);
        setIncludeFontPadding(false);
        setMinHeight(AppUi.dp(context, 48));
        setPadding(0, 0, AppUi.dp(context, 58), 0);
        setBackground(AppUi.ripple(context, Color.TRANSPARENT, 12, Color.TRANSPARENT));
        setClickable(true);
        setFocusable(true);
    }

    public void setButtonTintList(ColorStateList tint) { color = tint.getDefaultColor(); invalidate(); }
    public void setOnCheckedChangeListener(OnCheckedChangeListener value) { listener = value; }
    @Override public boolean isChecked() { return checked; }
    @Override public void toggle() { setChecked(!checked); }

    @Override
    public void setChecked(boolean value) {
        if (checked == value) return;
        checked = value;
        refreshDrawableState();
        invalidate();
        if (android.os.Build.VERSION.SDK_INT >= 30) setStateDescription(getText().length() == 0
                ? value ? "已完成" : "未完成" : value ? "已開啟" : "已關閉");
        if (listener != null) listener.onCheckedChanged(this, value);
    }

    @Override
    public boolean performClick() {
        toggle();
        super.performClick();
        return true;
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName(getText().length() == 0 ? "android.widget.CheckBox" : "android.widget.Switch");
        info.setCheckable(true);
        info.setChecked(checked);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float density = getResources().getDisplayMetrics().density;
        float cy = getHeight() / 2f;
        paint.setStyle(Paint.Style.FILL);
        if (getText().length() > 0) {
            float right = getWidth() - 2 * density;
            float left = right - 44 * density;
            paint.setColor(checked ? color : 0xFFD9E2D9);
            canvas.drawRoundRect(left, cy - 13 * density, right, cy + 13 * density, 13 * density, 13 * density, paint);
            paint.setColor(Color.WHITE);
            canvas.drawCircle(checked ? right - 13 * density : left + 13 * density, cy, 10 * density, paint);
        } else {
            float cx = getWidth() / 2f;
            paint.setColor(checked ? color : 0xFFFFFFFF);
            canvas.drawRoundRect(cx - 10 * density, cy - 10 * density, cx + 10 * density, cy + 10 * density, 6 * density, 6 * density, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.5f * density);
            paint.setColor(checked ? color : 0xFFA8B8AC);
            canvas.drawRoundRect(cx - 10 * density, cy - 10 * density, cx + 10 * density, cy + 10 * density, 6 * density, 6 * density, paint);
            if (checked) {
                paint.setColor(Color.WHITE);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeJoin(Paint.Join.ROUND);
                paint.setStrokeWidth(2 * density);
                Path path = new Path();
                path.moveTo(cx - 5 * density, cy);
                path.lineTo(cx - density, cy + 4 * density);
                path.lineTo(cx + 5 * density, cy - 4 * density);
                canvas.drawPath(path, paint);
            }
        }
    }
}
