package com.daylist.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

final class AppProgress extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float progress;

    AppProgress(Context context, int done, int total) {
        super(context);
        progress = total > 0 ? Math.min(1f, (float) done / total) : 0;
        setContentDescription("已完成 " + done + " / " + total + " 項");
    }

    @Override protected void onDraw(Canvas canvas) {
        float radius = getHeight() / 2f;
        paint.setColor(0xFFDFE8DC);
        canvas.drawRoundRect(0, 0, getWidth(), getHeight(), radius, radius, paint);
        paint.setColor(AppUi.ACCENT);
        canvas.drawRoundRect(0, 0, getWidth() * progress, getHeight(), radius, radius, paint);
    }
}
