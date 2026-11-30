package com.fishbowl.mobile;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/**
 * The classic 2px beveled border from the desktop UI:
 *   raised : light top/left edge, dark bottom/right edge   (buttons, panels)
 *   sunken : dark top/left edge, light bottom/right edge   (text fields, message area, pressed buttons)
 */
final class BevelDrawable extends Drawable {

    private final Paint paint = new Paint();
    private final int fill;
    private final int light;
    private final int dark;
    private final boolean raised;
    private final int width;

    BevelDrawable(int fill, int light, int dark, boolean raised, int widthPx) {
        this.fill = fill;
        this.light = light;
        this.dark = dark;
        this.raised = raised;
        this.width = Math.max(1, widthPx);
        paint.setStyle(Paint.Style.FILL);
        paint.setAntiAlias(false);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        int topLeft = raised ? light : dark;
        int bottomRight = raised ? dark : light;

        paint.setColor(fill);
        canvas.drawRect(b, paint);

        paint.setColor(topLeft);
        canvas.drawRect(b.left, b.top, b.right, b.top + width, paint);
        canvas.drawRect(b.left, b.top, b.left + width, b.bottom, paint);

        paint.setColor(bottomRight);
        canvas.drawRect(b.left, b.bottom - width, b.right, b.bottom, paint);
        canvas.drawRect(b.right - width, b.top, b.right, b.bottom, paint);
    }

    @Override
    public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        paint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.OPAQUE;
    }
}
