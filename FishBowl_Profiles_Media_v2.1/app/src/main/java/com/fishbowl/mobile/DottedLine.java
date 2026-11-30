package com.fishbowl.mobile;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.view.View;

/** 1dp dotted divider between chat messages (desktop: "border-bottom: 1px dotted"). */
final class DottedLine extends View {

    private final Paint paint = new Paint();

    DottedLine(Context context, int color) {
        super(context);
        float d = context.getResources().getDisplayMetrics().density;
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, d));
        paint.setPathEffect(new DashPathEffect(new float[]{2f * d, 2f * d}, 0f));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float y = getHeight() / 2f;
        canvas.drawLine(0f, y, getWidth(), y, paint);
    }
}
