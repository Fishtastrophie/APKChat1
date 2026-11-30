package com.fishbowl.mobile;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Builds desktop-styled widgets (beveled buttons, sunken inputs, gradient bars) for one palette. */
final class Ui {

    final Context ctx;
    final Palette p;
    private final float density;

    Ui(Context ctx, Palette p) {
        this.ctx = ctx;
        this.p = p;
        this.density = ctx.getResources().getDisplayMetrics().density;
    }

    int dp(float v) {
        return Math.round(v * density);
    }

    // ---- drawables ------------------------------------------------------------------

    Drawable raised(int fill) {
        return new BevelDrawable(fill, p.highlight, p.border, true, dp(2));
    }

    Drawable sunken(int fill) {
        return new BevelDrawable(fill, p.highlight, p.border, false, dp(2));
    }

    /** Raised bevel with a custom border thickness (the outer window frame is 3dp). */
    Drawable raised(int fill, int borderDp) {
        return new BevelDrawable(fill, p.highlight, p.border, true, dp(borderDp));
    }

    /** Flat 1dp outlined box (header buttons, tag chips, badges). */
    GradientDrawable outlined(int fill, int stroke, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setStroke(Math.max(1, dp(1)), stroke);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    /** Raised bevel that flips to sunken while pressed - exactly like a desktop button. */
    Drawable pressable(int fill) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, sunken(fill));
        s.addState(new int[]{}, raised(fill));
        return s;
    }

    GradientDrawable gradient() {
        return new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{p.accent, p.accentLight});
    }

    // ---- text -----------------------------------------------------------------------

    TextView text(String s, float sp, int color, boolean bold, boolean mono) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTypeface(mono ? Typeface.MONOSPACE : Typeface.SANS_SERIF, bold ? Typeface.BOLD : Typeface.NORMAL);
        return t;
    }

    TextView body(String s) {
        TextView t = text(s, 14f, p.text, false, false);
        t.setLineSpacing(0f, 1.15f);
        return t;
    }

    TextView caption(String s) {
        TextView t = text(s, 12f, p.text, true, false);
        t.setPadding(dp(2), dp(10), dp(2), dp(4));
        return t;
    }

    // ---- controls -------------------------------------------------------------------

    Button button(String label, int fill, int textColor, float sp) {
        Button b = new Button(ctx);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(textColor);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        b.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
        b.setBackground(pressable(fill));
        b.setStateListAnimator(null);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(12), dp(6), dp(12), dp(6));
        return b;
    }

    /** Standard grey/beige desktop button. */
    Button button(String label) {
        return button(label, p.soft, p.text, 14f);
    }

    /** Sunken text field, as on desktop. */
    EditText input(String hint, int inputType) {
        EditText e = new EditText(ctx);
        e.setSingleLine(true);
        e.setHint(hint);
        e.setInputType(inputType);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        e.setTextColor(p.text);
        e.setHintTextColor(Palette.blend(p.text, p.input, 0.55f));
        e.setTypeface(Typeface.SANS_SERIF);
        e.setBackground(sunken(p.input));
        e.setPadding(dp(10), 0, dp(10), 0);
        return e;
    }

    /** A tappable multi-line row (used in the menu lists). */
    LinearLayout row() {
        LinearLayout r = new LinearLayout(ctx);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(pressable(p.surface));
        r.setPadding(dp(10), dp(6), dp(10), dp(6));
        r.setClickable(true);
        return r;
    }

    // ---- bars -----------------------------------------------------------------------

    /** Gradient window title bar with the fish logo, like the desktop .titlebar. */
    LinearLayout titleBar(String title, boolean logo) {
        LinearLayout bar = new LinearLayout(ctx);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(7), dp(8), dp(7));
        bar.setMinimumHeight(dp(52));
        bar.setBackground(gradient());

        if (logo) {
            ImageView img = new ImageView(ctx);
            img.setImageResource(R.drawable.headphone_fish);
            img.setScaleType(ImageView.ScaleType.FIT_CENTER);
            bar.addView(img, new LinearLayout.LayoutParams(dp(38), dp(38)));
        }

        TextView t = text(title, 17f, p.titleText, true, false);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = logo ? dp(9) : 0;
        bar.addView(t, lp);
        return bar;
    }

    /** Gradient section heading, like the desktop .panel-heading. */
    TextView heading(String label) {
        TextView t = text(label, 12f, p.titleText, true, false);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(dp(30));
        t.setPadding(dp(8), dp(4), dp(8), dp(4));
        t.setBackground(gradient());
        return t;
    }

    /** Raised, single-line strip (room label, footer) - the desktop .statusbar. */
    TextView statusStrip(String label, float sp, int color) {
        TextView t = text(label, sp, color, false, false);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setBackground(raised(p.panel));
        t.setPadding(dp(10), dp(8), dp(10), dp(8));
        return t;
    }


    // ---- desktop window pieces ------------------------------------------------------

    /** Small outlined button used in the title bar ("Pages", "Settings" on desktop). */
    Button headerButton(String label) {
        Button b = new Button(ctx);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(p.link);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        b.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_pressed}, outlined(p.soft, p.link, 2));
        bg.addState(new int[]{}, outlined(p.input, p.link, 2));
        b.setBackground(bg);
        b.setStateListAnimator(null);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(10), 0, dp(10), 0);
        return b;
    }

    /** Tiny square caption button (_ \u25a1 x) like a classic window frame. */
    Button winButton(String glyph) {
        Button b = button(glyph, p.panel, p.text, 13f);
        b.setPadding(0, 0, 0, 0);
        return b;
    }

    /** Small bordered tag, like the "Time Traveler" tag next to names on desktop. */
    TextView chip(String label, int fill, int textColor, int strokeColor) {
        TextView t = text(label, 10f, textColor, true, false);
        t.setBackground(outlined(fill, strokeColor, 3));
        t.setPadding(dp(5), dp(1), dp(5), dp(1));
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    /** Raised card holding a sidebar section (desktop .sidebar-section). */
    LinearLayout card() {
        LinearLayout c = new LinearLayout(ctx);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(raised(p.surface));
        c.setPadding(dp(6), dp(6), dp(6), dp(6));
        return c;
    }

    /** A row that is sunken at rest (desktop user-list entries). */
    LinearLayout sunkenRow() {
        LinearLayout r = new LinearLayout(ctx);
        r.setOrientation(LinearLayout.VERTICAL);
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_pressed}, sunken(p.soft));
        bg.addState(new int[]{}, sunken(p.input));
        r.setBackground(bg);
        r.setPadding(dp(10), dp(7), dp(10), dp(7));
        r.setClickable(true);
        return r;
    }

    View line() {
        View v = new View(ctx);
        v.setBackgroundColor(p.border);
        v.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
        return v;
    }

    /** Collapsible gradient section header with a [+]/[-] box and optional count badge. */
    static final class Header {
        LinearLayout view;
        TextView badge;
        TextView toggle;
    }

    Header sectionHeader(String title) {
        Header h = new Header();
        LinearLayout bar = new LinearLayout(ctx);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(gradient());
        bar.setPadding(dp(8), dp(4), dp(8), dp(4));
        bar.setMinimumHeight(dp(42));
        bar.setClickable(true);

        TextView t = text(title, 14f, p.titleText, true, false);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        bar.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        h.badge = text("", 12f, p.link, true, false);
        h.badge.setGravity(Gravity.CENTER);
        h.badge.setBackground(outlined(p.input, p.border, 3));
        h.badge.setPadding(dp(8), dp(2), dp(8), dp(2));
        h.badge.setVisibility(View.GONE);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bl.rightMargin = dp(8);
        bar.addView(h.badge, bl);

        h.toggle = text("+", 14f, p.titleText, true, false);
        h.toggle.setGravity(Gravity.CENTER);
        GradientDrawable box = new GradientDrawable();
        box.setColor(Color.TRANSPARENT);
        box.setStroke(Math.max(1, dp(1)), p.titleText);
        h.toggle.setBackground(box);
        bar.addView(h.toggle, new LinearLayout.LayoutParams(dp(24), dp(24)));

        h.view = bar;
        return h;
    }

    static int parseColor(String hex, int fallback) {
        try {
            return Color.parseColor(hex);
        } catch (Exception e) {
            return fallback;
        }
    }

    static View spacer(Context c, int heightPx) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, heightPx));
        return v;
    }
}
