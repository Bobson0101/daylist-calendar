package com.daylist.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.EditText;

public final class AppInput extends EditText {
    private CharSequence error;
    private final Paint errorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public AppInput(Context context) {
        super(context);
        setTextSize(15);
        setTextColor(AppUi.INK);
        setHintTextColor(0xFF9AA69D);
        setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        setIncludeFontPadding(false);
        setBackgroundTintList(null);
        setMinHeight(AppUi.dp(context, 52));
        setPadding(AppUi.dp(context, 14), AppUi.dp(context, 13), AppUi.dp(context, 14), AppUi.dp(context, 13));
        updateSurface();
        addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                if (error != null) setError(null);
            }
            @Override public void afterTextChanged(Editable text) { }
        });
    }

    private void updateSurface() {
        setBackground(AppUi.shape(getContext(), 0xFFF8FAF7, 14,
                error != null ? AppUi.RED : hasFocus() ? AppUi.ACCENT : AppUi.BORDER));
    }

    @Override
    protected void onFocusChanged(boolean focused, int direction, android.graphics.Rect rect) {
        super.onFocusChanged(focused, direction, rect);
        updateSurface();
    }

    @Override
    public void setError(CharSequence value) {
        error = value;
        setPadding(getPaddingLeft(), AppUi.dp(getContext(), value == null ? 13 : 5), getPaddingRight(), AppUi.dp(getContext(), value == null ? 13 : 23));
        updateSurface();
        if (value != null) announceForAccessibility(value);
        invalidate();
    }

    @Override public void setError(CharSequence value, Drawable icon) { setError(value); }
    @Override public CharSequence getError() { return error; }

    @Override
    public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setContentInvalid(error != null);
        info.setError(error);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (error != null) {
            errorPaint.setColor(AppUi.RED);
            errorPaint.setTextSize(11 * getResources().getDisplayMetrics().scaledDensity);
            canvas.drawText(error.toString(), getScrollX() + getPaddingLeft(),
                    getScrollY() + getHeight() - AppUi.dp(getContext(), 9), errorPaint);
        }
    }
}
