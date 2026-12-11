package com.daylist.app;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

public final class PlannerBoard extends ViewGroup {
    private boolean horizontal;

    public PlannerBoard(Context context) {
        super(context);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = MeasureSpec.getSize(heightMeasureSpec);
        setMeasuredDimension(width, height);
        int availableWidth = Math.max(0, width - getPaddingLeft() - getPaddingRight());
        int availableHeight = Math.max(0, height - getPaddingTop() - getPaddingBottom());
        horizontal = availableWidth >= dp(560) && availableWidth > availableHeight;
        View calendar = getChildAt(0);
        View agenda = getChildAt(1);
        if (horizontal) {
            int calendarWidth = (availableWidth - dp(14)) / 2;
            calendar.measure(exact(calendarWidth), exact(availableHeight));
            agenda.measure(exact(availableWidth - dp(14) - calendarWidth), exact(availableHeight));
        } else {
            int reserved = Math.min(dp(132), availableHeight / 2);
            calendar.measure(exact(availableWidth), MeasureSpec.makeMeasureSpec(availableHeight - reserved, MeasureSpec.AT_MOST));
            agenda.measure(exact(availableWidth), exact(availableHeight - calendar.getMeasuredHeight()));
        }
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        View calendar = getChildAt(0);
        View agenda = getChildAt(1);
        int x = getPaddingLeft();
        int y = getPaddingTop();
        calendar.layout(x, y, x + calendar.getMeasuredWidth(), y + calendar.getMeasuredHeight());
        if (horizontal) {
            x += calendar.getMeasuredWidth() + dp(14);
        } else {
            y += calendar.getMeasuredHeight();
        }
        agenda.layout(x, y, x + agenda.getMeasuredWidth(), y + agenda.getMeasuredHeight());
    }

    private int exact(int size) {
        return MeasureSpec.makeMeasureSpec(Math.max(0, size), MeasureSpec.EXACTLY);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
