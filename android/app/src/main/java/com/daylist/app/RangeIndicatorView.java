package com.daylist.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public final class RangeIndicatorView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private List<ThinRanges.Mark> marks = new ArrayList<>();

    public RangeIndicatorView(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    public void setRanges(List<Task> tasks, LocalDate first, int weeks) {
        marks = ThinRanges.marks(tasks, first, weeks);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float density = getResources().getDisplayMetrics().density;
        float rowHeight = Math.round(49 * density);
        paint.setStrokeWidth(density);
        for (ThinRanges.Mark mark : marks) {
            paint.setColor(TaskColors.VALUES[mark.colorIndex]);
            float left = getWidth() * mark.column / 7f + (mark.continuesBefore ? 0 : 3 * density);
            float right = getWidth() * (mark.column + mark.span) / 7f - (mark.continuesAfter ? 0 : 3 * density);
            float y = mark.week * rowHeight + (40.5f + mark.colorIndex * 1.3f) * density;
            canvas.drawLine(left, y, right, y, paint);
        }
    }
}
