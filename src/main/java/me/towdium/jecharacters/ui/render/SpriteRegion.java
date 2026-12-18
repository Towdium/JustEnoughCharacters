package me.towdium.jecharacters.ui.render;

/**
 * Packed UV coordinates and pixel dimensions of a sprite inside the runtime atlas.
 */
public final class SpriteRegion {

    private final SpriteId id;
    private final int x;
    private final int y;
    private final int width;
    private final int height;
    private final float u0;
    private final float v0;
    private final float u1;
    private final float v1;

    public SpriteRegion(SpriteId id, int x, int y, int width, int height, int atlasWidth, int atlasHeight) {
        this.id = id;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.u0 = (float) x / (float) atlasWidth;
        this.v0 = (float) y / (float) atlasHeight;
        this.u1 = (float) (x + width) / (float) atlasWidth;
        this.v1 = (float) (y + height) / (float) atlasHeight;
    }

    public SpriteId id() {
        return id;
    }

    public int x() {
        return x;
    }

    public int y() {
        return y;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public float u0() {
        return u0;
    }

    public float v0() {
        return v0;
    }

    public float u1() {
        return u1;
    }

    public float v1() {
        return v1;
    }
}
