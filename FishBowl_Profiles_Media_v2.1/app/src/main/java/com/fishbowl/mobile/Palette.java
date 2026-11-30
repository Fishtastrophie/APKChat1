package com.fishbowl.mobile;

import android.graphics.Color;

/**
 * Interface themes. The values are copied from the desktop app's theme variables
 * (--theme-accent, --theme-accent-light, --panel, --surface, ...) so a theme looks
 * the same on phone and PC. Names match the desktop theme picker.
 */
final class Palette {

    final String name;
    final int accent;       // title bar / headings, dark end of the gradient
    final int accentLight;  // light end of the gradient
    final int titleText;    // text drawn on the gradient
    final int desktop;
    final int panel;        // window background (desktop: --panel)
    final int surface;      // message area (desktop: --surface)
    final int soft;         // buttons (desktop: --surface-soft)
    final int input;        // text fields (desktop: --surface-input)
    final int border;       // bevel shadow edge (desktop: --surface-border)
    final int highlight;    // bevel light edge (desktop: --surface-highlight)
    final int text;         // body text (desktop: --surface-text)
    final int link;         // accent-coloured text drawn on the panel (always legible)

    private Palette(String name, String accent, String accentLight, String titleText,
                    String desktop, String panel, String surface, String soft,
                    String input, String border, String highlight, String text) {
        this.name = name;
        this.accent = Color.parseColor(accent);
        this.accentLight = Color.parseColor(accentLight);
        this.titleText = Color.parseColor(titleText);
        this.desktop = Color.parseColor(desktop);
        this.panel = Color.parseColor(panel);
        this.surface = Color.parseColor(surface);
        this.soft = Color.parseColor(soft);
        this.input = Color.parseColor(input);
        this.border = Color.parseColor(border);
        this.highlight = Color.parseColor(highlight);
        this.text = Color.parseColor(text);
        boolean darkPanel = luminance(this.panel) < 0.45f;
        if (!darkPanel) {
            this.link = this.accent;
        } else if (luminance(this.accentLight) >= 0.35f) {
            this.link = this.accentLight;
        } else {
            this.link = this.titleText;
        }
    }

    /** Same order as the original mobile theme list. */
    static final Palette[] ALL = {
        new Palette("Classic",           "#000080", "#1084d0", "#ffffff", "#c8c5bd", "#d4d0c8", "#f4f2ec", "#e7e4da", "#fffdf7", "#aaa69b", "#fffaf0", "#171717"),
        new Palette("Coral",             "#e76f68", "#ffaaa0", "#ffffff", "#d8f2f3", "#fff0e6", "#ffe0d2", "#f0fbf8", "#fffdf8", "#e7a69a", "#ffe8a8", "#3d3544"),
        new Palette("Strawberry",        "#650b12", "#b72f40", "#ffffff", "#952835", "#f1b0b8", "#f8dce0", "#efc4ca", "#fff0f2", "#c77b85", "#ffe9ec", "#3b1016"),
        new Palette("Orange Creamsicle", "#873b12", "#d96b27", "#ffffff", "#e6a064", "#f7d4ad", "#fff5e9", "#f8e2cc", "#fffaf4", "#dca06f", "#fff0dc", "#422412"),
        new Palette("Lemon",             "#704900", "#c18a18", "#ffffff", "#d8b75d", "#f2df9b", "#fff8df", "#f3e5b5", "#fffdf5", "#c3a65d", "#fffdf0", "#382a0d"),
        new Palette("Forest",            "#103b2a", "#218451", "#ffffff", "#2d8149", "#9acba7", "#d9efdf", "#bfe0c8", "#f0fbf2", "#76a987", "#e9f8ed", "#10351f"),
        new Palette("Water",             "#102c59", "#3976b8", "#ffffff", "#345b91", "#a9c5e8", "#dce8f8", "#c8d9f0", "#f0f6ff", "#7898c3", "#eaf2ff", "#10213b"),
        new Palette("Sky",               "#28618f", "#62a9e5", "#ffffff", "#d7edff", "#eaf6ff", "#f5fbff", "#e2f2ff", "#ffffff", "#9cc8e8", "#edf8ff", "#173b57"),
        new Palette("Lavender",          "#7051a3", "#a88ad8", "#ffffff", "#e3d9f3", "#f0e9fb", "#faf7ff", "#eee6fa", "#fffaff", "#b9a5d8", "#f4edff", "#302044"),
        new Palette("Grape Soda",        "#422052", "#8955a3", "#ffffff", "#77518a", "#c4a4d3", "#f0e2f7", "#dfc8eb", "#fcf6ff", "#a985bc", "#f8edff", "#321b3d"),
        new Palette("Bubblegum",         "#ad245f", "#ed6fa5", "#ffffff", "#f8dce8", "#ffeaf2", "#fff7fa", "#fce3ed", "#fffafd", "#d99ab5", "#fff0f6", "#4a1830"),
        new Palette("Zombie",            "#344b24", "#78964b", "#ffffff", "#26331e", "#34452a", "#202b1b", "#2d3b25", "#192216", "#61784b", "#3b4d2e", "#e7f0dc"),
        new Palette("Vampire",           "#65091c", "#b83250", "#ffffff", "#210910", "#35101b", "#260b13", "#38111d", "#19060c", "#713044", "#481827", "#f8e3e9"),
        new Palette("Hacker",            "#020805", "#0b3a1d", "#39ff88", "#000000", "#000000", "#000000", "#07140c", "#000000", "#245c38", "#1d5c37", "#b7ffca"),
    };

    static String[] names() {
        String[] n = new String[ALL.length];
        for (int i = 0; i < ALL.length; i++) n[i] = ALL[i].name;
        return n;
    }

    static boolean exists(String name) {
        if (name == null) return false;
        for (Palette p : ALL) if (p.name.equalsIgnoreCase(name)) return true;
        return false;
    }

    static Palette byName(String name) {
        if (name != null) {
            for (Palette p : ALL) if (p.name.equalsIgnoreCase(name)) return p;
        }
        return ALL[0];
    }

    // ---- colour helpers -------------------------------------------------------------

    static float luminance(int c) {
        return (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f;
    }

    static int blend(int from, int to, float t) {
        int r = Math.round(Color.red(from) + (Color.red(to) - Color.red(from)) * t);
        int g = Math.round(Color.green(from) + (Color.green(to) - Color.green(from)) * t);
        int b = Math.round(Color.blue(from) + (Color.blue(to) - Color.blue(from)) * t);
        return Color.rgb(r, g, b);
    }

    boolean isDark() {
        return luminance(surface) < 0.45f;
    }

    /**
     * Makes a user-chosen colour (e.g. black or blue) legible on the given background by
     * lightening or darkening it. Lets dark themes (Zombie, Vampire, Hacker) coexist with
     * username colours picked on a light theme.
     */
    static int readable(int color, int background) {
        boolean darkBg = luminance(background) < 0.45f;
        int out = color;
        if (darkBg) {
            for (float t = 0.15f; luminance(out) < 0.55f && t <= 0.9f; t += 0.15f) {
                out = blend(color, Color.WHITE, t);
            }
        } else {
            for (float t = 0.15f; luminance(out) > 0.62f && t <= 0.9f; t += 0.15f) {
                out = blend(color, Color.BLACK, t);
            }
        }
        return out;
    }
}
