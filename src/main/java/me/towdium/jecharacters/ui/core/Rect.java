package me.towdium.jecharacters.ui.core;

/**
 * Integer-aligned logical UI rectangle.
 */
public final class Rect {

    public static final Rect EMPTY = new Rect(0, 0, 0, 0);

    public final int x;
    public final int y;
    public final int w;
    public final int h;

    public Rect(int x, int y, int w, int h) {
        this.x = x;
        this.y = y;
        this.w = Math.max(0, w);
        this.h = Math.max(0, h);
    }

    public int right() {
        return x + w;
    }

    public int bottom() {
        return y + h;
    }

    public boolean isEmpty() {
        return w <= 0 || h <= 0;
    }

    public boolean contains(double px, double py) {
        return px >= x && py >= y && px < x + w && py < y + h;
    }

    public Rect intersect(Rect other) {
        int ix0 = Math.max(this.x, other.x);
        int iy0 = Math.max(this.y, other.y);
        int ix1 = Math.min(this.right(), other.right());
        int iy1 = Math.min(this.bottom(), other.bottom());
        return new Rect(ix0, iy0, Math.max(0, ix1 - ix0), Math.max(0, iy1 - iy0));
    }

    public Rect inset(int all) {
        return new Rect(x + all, y + all, Math.max(0, w - all * 2), Math.max(0, h - all * 2));
    }

    public Rect inset(int horizontal, int vertical) {
        return new Rect(x + horizontal, y + vertical, Math.max(0, w - horizontal * 2), Math.max(0, h - vertical * 2));
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Rect)) return false;
        Rect r = (Rect) o;
        return x == r.x && y == r.y && w == r.w && h == r.h;
    }

    @Override
    public int hashCode() {
        int h = x;
        h = 31 * h + y;
        h = 31 * h + w;
        h = 31 * h + this.h;
        return h;
    }

    @Override
    public String toString() {
        return "Rect[" + x + "," + y + "," + w + "x" + h + "]";
    }
}
