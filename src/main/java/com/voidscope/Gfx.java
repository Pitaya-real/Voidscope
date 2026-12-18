package com.voidscope;

import net.minecraft.client.gui.DrawContext;

/** Các hàm vẽ 2D dùng chung (khung, đường, chấm, panel vát góc, gradient). */
public final class Gfx {
    private Gfx() {}

    public static int argb(int alpha, int rgb) { return (alpha << 24) | (rgb & 0xFFFFFF); }

    public static int lerp(int c0, int c1, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int a = (int) (((c0 >>> 24) & 255) + (((c1 >>> 24) & 255) - ((c0 >>> 24) & 255)) * t);
        int r = (int) (((c0 >> 16) & 255) + (((c1 >> 16) & 255) - ((c0 >> 16) & 255)) * t);
        int g = (int) (((c0 >> 8) & 255) + (((c1 >> 8) & 255) - ((c0 >> 8) & 255)) * t);
        int b = (int) ((c0 & 255) + ((c1 & 255) - (c0 & 255)) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    public static void outline(DrawContext c, int x1, int y1, int x2, int y2, int col) {
        c.fill(x1, y1, x2, y1 + 1, col);
        c.fill(x1, y2 - 1, x2, y2, col);
        c.fill(x1, y1 + 1, x1 + 1, y2 - 1, col);
        c.fill(x2 - 1, y1 + 1, x2, y2 - 1, col);
    }

    /** Khung kiểu "ngắm bắn": chỉ vẽ 4 góc. */
    public static void corners(DrawContext c, int x1, int y1, int x2, int y2, int len, int col) {
        c.fill(x1, y1, x1 + len, y1 + 1, col); c.fill(x1, y1, x1 + 1, y1 + len, col);
        c.fill(x2 - len, y1, x2, y1 + 1, col); c.fill(x2 - 1, y1, x2, y1 + len, col);
        c.fill(x1, y2 - 1, x1 + len, y2, col); c.fill(x1, y2 - len, x1 + 1, y2, col);
        c.fill(x2 - len, y2 - 1, x2, y2, col); c.fill(x2 - 1, y2 - len, x2, y2, col);
    }

    public static void line(DrawContext c, int x0, int y0, int x1, int y1, int col) {
        int dx = x1 - x0, dy = y1 - y0;
        int steps = Math.max(Math.abs(dx), Math.abs(dy));
        if (steps == 0 || steps > 3000) return;
        for (int i = 0; i <= steps; i++) {
            int x = x0 + dx * i / steps, y = y0 + dy * i / steps;
            c.fill(x, y, x + 1, y + 1, col);
        }
    }

    public static void disc(DrawContext c, int cx, int cy, int r, int col) {
        for (int dy = -r; dy <= r; dy++) {
            int w = (int) Math.round(Math.sqrt(r * r - dy * dy));
            c.fill(cx - w, cy + dy, cx + w + 1, cy + dy + 1, col);
        }
    }

    public static void diamond(DrawContext c, int cx, int cy, int r, int col) {
        for (int dy = -r; dy <= r; dy++) {
            int w = r - Math.abs(dy);
            c.fill(cx - w, cy + dy, cx + w + 1, cy + dy + 1, col);
        }
    }

    /** Gradient ngang bằng các đoạn 2px. */
    public static void hGradient(DrawContext c, int x1, int y1, int x2, int y2, int c0, int c1) {
        int w = x2 - x1;
        if (w <= 0) return;
        for (int x = 0; x < w; x += 2) {
            c.fill(x1 + x, y1, Math.min(x1 + x + 2, x2), y2, lerp(c0, c1, x / (float) w));
        }
    }

    /** Gradient dọc bằng các hàng 2px. */
    public static void vGradient(DrawContext c, int x1, int y1, int x2, int y2, int c0, int c1) {
        int h = y2 - y1;
        if (h <= 0) return;
        for (int y = 0; y < h; y += 2) {
            c.fill(x1, y1 + y, x2, Math.min(y1 + y + 2, y2), lerp(c0, c1, y / (float) h));
        }
    }

    /** Hình chữ nhật vát 4 góc (phong cách riêng của VoidScope). */
    public static void panel(DrawContext c, int x, int y, int w, int h, int cut, int col) {
        for (int r = 0; r < cut; r++) {
            int inset = cut - r;
            c.fill(x + inset, y + r, x + w - inset, y + r + 1, col);
            c.fill(x + inset, y + h - 1 - r, x + w - inset, y + h - r, col);
        }
        c.fill(x, y + cut, x + w, y + h - cut, col);
    }

    /** Viền 1px cho panel vát góc, đường trên/dưới có gradient. */
    public static void panelBorder(DrawContext c, int x, int y, int w, int h, int cut, int top, int bottom, int side) {
        hGradient(c, x + cut, y, x + w - cut, y + 1, top, bottom);
        hGradient(c, x + cut, y + h - 1, x + w - cut, y + h, bottom, top);
        c.fill(x, y + cut, x + 1, y + h - cut, side);
        c.fill(x + w - 1, y + cut, x + w, y + h - cut, side);
        for (int i = 0; i < cut; i++) {
            c.fill(x + i, y + cut - i - 1, x + i + 1, y + cut - i, top);
            c.fill(x + w - i - 1, y + cut - i - 1, x + w - i, y + cut - i, bottom);
            c.fill(x + i, y + h - cut + i, x + i + 1, y + h - cut + i + 1, bottom);
            c.fill(x + w - i - 1, y + h - cut + i, x + w - i, y + h - cut + i + 1, top);
        }
    }

    public static void pill(DrawContext c, int x, int y, int w, int h, int col) {
        c.fill(x + 1, y, x + w - 1, y + h, col);
        c.fill(x, y + 1, x + w, y + h - 1, col);
    }
}
