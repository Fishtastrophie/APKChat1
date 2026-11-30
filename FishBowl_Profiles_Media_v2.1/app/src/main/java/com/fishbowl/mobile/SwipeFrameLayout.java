package com.fishbowl.mobile;

import android.content.Context;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

/**
 * Root of the chat screen. Swipe right (from the left part of the screen) to open the menu drawer,
 * swipe left while it is open to close it. Vertical scrolling in the message list is untouched.
 */
final class SwipeFrameLayout extends FrameLayout {

    interface Listener {
        boolean isDrawerOpen();
        void onSwipeOpenDrawer();
        void onSwipeCloseDrawer();
    }

    private final Listener listener;
    private final float slop;
    private final float commitDistance;
    private float downX;
    private float downY;
    private boolean tracking;
    private boolean dragging;

    SwipeFrameLayout(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        float d = context.getResources().getDisplayMetrics().density;
        this.slop = ViewConfiguration.get(context).getScaledTouchSlop();
        this.commitDistance = 56f * d;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getX();
                downY = ev.getY();
                dragging = false;
                // Opening: start zone is the left 40% of the screen (the very edge is taken by the
                // system "back" gesture on modern Android). Closing: anywhere while open.
                tracking = listener.isDrawerOpen() || downX <= getWidth() * 0.40f;
                break;
            case MotionEvent.ACTION_MOVE:
                if (tracking && !dragging) {
                    float dx = ev.getX() - downX;
                    float dy = ev.getY() - downY;
                    if (Math.abs(dx) > slop * 2f && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                        boolean open = listener.isDrawerOpen();
                        if ((!open && dx > 0f) || (open && dx < 0f)) {
                            dragging = true;
                            return true;
                        }
                        tracking = false;
                    } else if (Math.abs(dy) > slop * 2f) {
                        tracking = false;
                    }
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                tracking = false;
                dragging = false;
                break;
            default:
                break;
        }
        return dragging;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (!dragging) return super.onTouchEvent(ev);
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            float dx = ev.getX() - downX;
            if (action == MotionEvent.ACTION_UP) {
                if (!listener.isDrawerOpen() && dx > commitDistance) listener.onSwipeOpenDrawer();
                else if (listener.isDrawerOpen() && dx < -commitDistance) listener.onSwipeCloseDrawer();
            }
            dragging = false;
            tracking = false;
        }
        return true;
    }
}
