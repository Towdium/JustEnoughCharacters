package me.towdium.jecharacters.ui.render;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

/**
 * Pure Java ARGB (0xAARRGGBB) pixel buffer used by the runtime sprite atlas packer.
 */
public final class RgbaImage {

    private final int width;
    private final int height;
    private final int[] argbPixels;

    public RgbaImage(int width, int height) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Image dimensions must be positive: " + width + "x" + height);
        }
        this.width = width;
        this.height = height;
        this.argbPixels = new int[width * height];
    }

    public RgbaImage(int width, int height, int[] argbPixels) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Image dimensions must be positive: " + width + "x" + height);
        }
        if (argbPixels.length != width * height) {
            throw new IllegalArgumentException("Pixel array size mismatch");
        }
        this.width = width;
        this.height = height;
        this.argbPixels = Arrays.copyOf(argbPixels, argbPixels.length);
    }

    public static RgbaImage solid(int width, int height, int argb) {
        RgbaImage image = new RgbaImage(width, height);
        Arrays.fill(image.argbPixels, argb);
        return image;
    }

    public static RgbaImage decodePng(InputStream in) throws IOException {
        BufferedImage buffered = ImageIO.read(in);
        if (buffered == null) {
            throw new IOException("Unable to decode PNG stream");
        }
        int w = buffered.getWidth();
        int h = buffered.getHeight();
        int[] pixels = new int[w * h];
        buffered.getRGB(0, 0, w, h, pixels, 0, w);
        return new RgbaImage(w, h, pixels);
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public int getPixel(int x, int y) {
        return argbPixels[y * width + x];
    }

    public void setPixel(int x, int y, int argb) {
        argbPixels[y * width + x] = argb;
    }

    public int[] rawPixels() {
        return argbPixels;
    }

    public void blitFrom(RgbaImage src, int dstX, int dstY) {
        for (int y = 0; y < src.height; y++) {
            System.arraycopy(src.argbPixels, y * src.width, this.argbPixels, (dstY + y) * this.width + dstX, src.width);
        }
    }

    /**
     * Copies {@code src} into {@code (dstX, dstY)} and extrudes its 1px border into the surrounding gutter
     * so sampling at sprite edges never bleeds from adjacent atlas entries.
     */
    public void blitWithExtrudedBorder(RgbaImage src, int dstX, int dstY) {
        blitFrom(src, dstX, dstY);
        int sw = src.width;
        int sh = src.height;

        // Top and bottom extruded edges
        if (dstY > 0) {
            for (int x = 0; x < sw; x++) {
                setPixel(dstX + x, dstY - 1, src.getPixel(x, 0));
            }
        }
        if (dstY + sh < height) {
            for (int x = 0; x < sw; x++) {
                setPixel(dstX + x, dstY + sh, src.getPixel(x, sh - 1));
            }
        }
        // Left and right extruded edges
        if (dstX > 0) {
            for (int y = 0; y < sh; y++) {
                setPixel(dstX - 1, dstY + y, src.getPixel(0, y));
            }
        }
        if (dstX + sw < width) {
            for (int y = 0; y < sh; y++) {
                setPixel(dstX + sw, dstY + y, src.getPixel(sw - 1, y));
            }
        }
        // Four corners
        if (dstX > 0 && dstY > 0) {
            setPixel(dstX - 1, dstY - 1, src.getPixel(0, 0));
        }
        if (dstX + sw < width && dstY > 0) {
            setPixel(dstX + sw, dstY - 1, src.getPixel(sw - 1, 0));
        }
        if (dstX > 0 && dstY + sh < height) {
            setPixel(dstX - 1, dstY + sh, src.getPixel(0, sh - 1));
        }
        if (dstX + sw < width && dstY + sh < height) {
            setPixel(dstX + sw, dstY + sh, src.getPixel(sw - 1, sh - 1));
        }
    }
}
