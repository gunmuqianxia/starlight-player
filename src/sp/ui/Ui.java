package sp.ui;

import net.minecraft.class_327;
import net.minecraft.class_332;

/** Squircle primitives plus an iOS-style translucent glass panel (specular rim, tinted depth, moving sheen). */
final class Ui {
    static final int TEXT = 0xffe8eef8, MUTED = 0xff94a4bb, CYAN = 0xff79e1e8, LAVENDER = 0xffb7a2ef;
    private static final double SQUIRCLE = 3.0;
    private Ui() { }
    static int alpha(int color, double opacity) {
        return ((int) Math.round((color >>> 24) * Math.max(0, Math.min(1, opacity))) << 24) | (color & 0xffffff);
    }
    static int accent() { return 0xff000000 | sp.Player.get().config.accentColor; }
    static int secondary() { return 0xff000000 | sp.Player.get().config.secondaryColor; }
    static int glass() { return 0xff000000 | sp.Player.get().config.glassColor; }
    /** RGB for an HSV colour; hue in degrees, saturation and value in 0..1. */
    static int hsv(double hue, double saturation, double value) {
        double h = ((hue % 360) + 360) % 360 / 60;
        double s = Math.max(0, Math.min(1, saturation)), v = Math.max(0, Math.min(1, value));
        int sector = (int) Math.floor(h) % 6;
        double f = h - Math.floor(h);
        double p = v * (1 - s), q = v * (1 - f * s), t = v * (1 - (1 - f) * s);
        double r, g, b;
        switch (sector) {
            case 0 -> { r = v; g = t; b = p; }
            case 1 -> { r = q; g = v; b = p; }
            case 2 -> { r = p; g = v; b = t; }
            case 3 -> { r = p; g = q; b = v; }
            case 4 -> { r = t; g = p; b = v; }
            default -> { r = v; g = p; b = q; }
        }
        return (int) Math.round(r * 255) << 16 | (int) Math.round(g * 255) << 8 | (int) Math.round(b * 255);
    }
    /** Hue (degrees), saturation and value for an RGB colour. */
    static double[] toHsv(int rgb) {
        double r = ((rgb >> 16) & 255) / 255.0, g = ((rgb >> 8) & 255) / 255.0, b = (rgb & 255) / 255.0;
        double max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min;
        double h = 0;
        if (d > 1e-9) {
            if (max == r) h = 60 * (((g - b) / d) % 6);
            else if (max == g) h = 60 * ((b - r) / d + 2);
            else h = 60 * ((r - g) / d + 4);
        }
        if (h < 0) h += 360;
        return new double[] {h, max <= 1e-9 ? 0 : d / max, max};
    }
    static int mix(int a, int b, double amount) {
        double t = Math.max(0, Math.min(1, amount));
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return 0xff000000 | r << 16 | g << 8 | bl;
    }
    /** Horizontal inset of a row for a superellipse corner; continuous curvature near the corner. */
    private static int inset(int row, int height, double radius) {
        if (radius < 0.75) return 0;
        double dy = Math.min(row + 0.5, height - row - 0.5);
        if (dy >= radius) return 0;
        double u = (radius - dy) / radius;
        double k = Math.pow(Math.max(0, 1 - Math.pow(u, SQUIRCLE)), 1 / SQUIRCLE);
        return (int) Math.round(radius - radius * k);
    }
    @FunctionalInterface interface RowColor { int color(int row, int inset, int width); }
    private static void rows(class_332 d, int x, int y, int w, int h, double radius, RowColor fn) {
        if (w <= 0 || h <= 0) return;
        for (int row = 0; row < h; row++) {
            int inset = inset(row, h, radius);
            if (w - 2 * inset <= 0) continue;
            d.method_25294(x + inset, y + row, x + w - inset, y + row + 1, fn.color(row, inset, w - 2 * inset));
        }
    }
    static void round(class_332 d, int x, int y, int w, int h, int radius, int color) {
        rows(d, x, y, w, h, Math.min(radius, Math.min(w, h) / 2.0), (row, inset, width) -> color);
    }
    static void panel(class_332 d, int x, int y, int w, int h, double opacity) {
        panel(d, x, y, w, h, opacity, Math.max(14, Math.min(24, h * 0.3)));
    }
    static void panel(class_332 d, int x, int y, int w, int h, double opacity, double radius) {
        if (w <= 4 || h <= 4) return;
        double r = Math.max(2, Math.min(radius, Math.min(w, h) / 2.0));
        // Soft multi-step drop shadow, like a floating glass slab.
        rows(d, x, y + 6, w, h, r, (row, inset, width) -> alpha(0x30000000, opacity * 0.5));
        rows(d, x, y + 3, w, h, r, (row, inset, width) -> alpha(0x26000000, opacity * 0.6));
        // Slow breathing accent on the rim instead of a moving highlight slab.
        long now = System.currentTimeMillis();
        double breathe = 0.60 + 0.05 * Math.sin(now / 2100.0);
        int rimTop = mix(accent(), 0xffffffff, 0.72), rimBottom = mix(secondary(), glass(), 0.45);
        rows(d, x, y, w, h, r, (row, inset, width) -> alpha(mix(rimTop, rimBottom, row / (double) h), opacity * breathe));
        // Glass body: subtle vertical tint over the live background.
        int bodyTop = mix(glass(), 0xffffffff, 0.16), bodyBottom = mix(glass(), 0x000000, 0.22);
        rows(d, x + 1, y + 1, w - 2, h - 2, r - 1, (row, inset, width) -> {
            double t = row / (double) Math.max(1, h - 2);
            return alpha(mix(bodyTop, bodyBottom, 0.08 + 0.92 * t * t), opacity * 0.72);
        });
        // Specular cap across the upper part of the glass.
        int cap = Math.max(6, (int) (h * 0.42));
        rows(d, x + 2, y + 2, w - 4, cap, Math.max(2, r - 2), (row, inset, width) -> {
            double t = 1 - row / (double) cap;
            return alpha(mix(secondary(), 0xffffffff, 0.78), opacity * 0.085 * t * t);
        });
        // Bright 1px top edge and faint accent at the bottom edge.
        d.method_25294(x + Math.max(3, (int) r / 2), y + 1, x + w - Math.max(3, (int) r / 2), y + 2, alpha(mix(accent(), 0xffffffff, 0.75), opacity * 0.55));
        d.method_25294(x + Math.max(3, (int) r / 2), y + h - 2, x + w - Math.max(3, (int) r / 2), y + h - 1, alpha(secondary(), opacity * 0.22));
    }
    static final class Spectrum {
        private final float[] levels = new float[24];
        private final float[] peaks = new float[24];
        private long last;
        void render(class_332 d, int x, int y, int w, int h, float[] bins, boolean playing, double opacity) {
            long now = System.nanoTime();
            double dt = last == 0 ? 1.0 / 60 : Math.max(0, Math.min(0.1, (now - last) / 1_000_000_000.0));
            last = now;
            for (int i = 0; i < levels.length; i++) {
                float target = playing && bins != null && i < bins.length && Float.isFinite(bins[i]) ? Math.max(0, Math.min(1, bins[i])) : 0;
                levels[i] += (target - levels[i]) * Math.min(1, dt * (target > levels[i] ? 28 : 8));
                int bx = x + i * w / levels.length, end = x + (i + 1) * w / levels.length - 2;
                int bh = Math.max(1, Math.round(levels[i] * h));
                int color = mix(accent(), secondary(), i / 23.0);
                round(d, bx, y + h - bh, Math.max(1, end - bx), bh, 2, alpha(color, opacity * (levels[i] > 0.01 ? 0.95 : 0.18)));
                peaks[i] = Math.max(levels[i], peaks[i] - (float) dt * 0.55f);
                int py = y + h - Math.max(1, Math.round(peaks[i] * h));
                if (peaks[i] > 0.03 && end - bx > 1) d.method_25294(bx, py, end, py + 1, alpha(0xffffffff, opacity * 0.55));
            }
        }
    }
    static String trim(class_327 font, String s, int width) {
        if (s == null || width < 1) return "";
        s = s.replace('\n', ' ').replace('\r', ' ');
        if (font.method_1727(s) <= width) return s;
        String dots = "…";
        int remain = width - font.method_1727(dots);
        return remain < 0 ? "" : font.method_27523(s, remain) + dots;
    }
    static void text(class_332 d, class_327 f, String s, int x, int y, int width, int color) {
        String t = trim(f, s, width);
        if (!t.isEmpty() && (color >>> 24) > 3) d.method_51433(f, t, x, y, color, false);
    }
    static void center(class_332 d, class_327 f, String s, int x, int y, int w, int color) {
        String t = trim(f, s, w - 4);
        text(d, f, t, x + (w - f.method_1727(t)) / 2, y, w - 4, color);
    }
    static void note(class_332 d, int x, int y, int size, int color) {
        int stem = Math.max(2, size / 9), h = size * 2 / 3;
        d.method_25294(x + size / 3, y + 2, x + size / 3 + stem, y + h + 2, color);
        d.method_25294(x + size - stem - 1, y, x + size - 1, y + h, color);
        d.method_25294(x + size / 3, y + 1, x + size - 1, y + 1 + stem, color);
        round(d, x, y + h - 1, size / 3 + stem, Math.max(3, size / 4), 2, color);
        round(d, x + size * 2 / 3 - stem, y + h - 3, size / 3 + stem, Math.max(3, size / 4), 2, color);
    }
    static void play(class_332 d, int x, int y, boolean playing, int color) {
        if (playing) {
            d.method_25294(x, y, x + 3, y + 10, color);
            d.method_25294(x + 6, y, x + 9, y + 10, color);
        } else for (int i = 0; i < 9; i++) d.method_25294(x + i, y + i / 2, x + i + 1, y + 10 - i / 2, color);
    }
    static String time(long ms) {
        long s = Math.max(0, ms / 1000);
        return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + s % 60;
    }
}
