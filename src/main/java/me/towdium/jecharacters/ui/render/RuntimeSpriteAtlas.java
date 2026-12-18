package me.towdium.jecharacters.ui.render;

import me.towdium.jecharacters.ui.spi.UiRenderBridge;
import me.towdium.jecharacters.ui.spi.UiResourceBridge;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Runtime sprite atlas packer using MaxRects Best-Short-Side-Fit (BSSF).
 *
 * <p>Individual standalone PNG files are packed dynamically at runtime into one power-of-two RGBA atlas
 * with 1px extruded gutter padding around every sprite, plus an embedded 4x4 opaque white slot
 * ({@link SpriteId#WHITE}) so solid OreUI rectangles and pixel icons share a single GPU texture and
 * collapse into minimal draw-call batches.</p>
 */
public final class RuntimeSpriteAtlas {

    private static final int EXTRUDE_PADDING = 1;
    private static final int MIN_ATLAS_SIZE = 64;
    private static final int MAX_ATLAS_SIZE = 2048;

    private final Map<SpriteId, SpriteRegion> regions;
    private final RgbaImage atlasImage;
    private final SpriteRegion whiteRegion;
    @Nullable
    private UiRenderBridge.AtlasHandle gpuHandle;

    private RuntimeSpriteAtlas(RgbaImage atlasImage, Map<SpriteId, SpriteRegion> regions) {
        this.atlasImage = atlasImage;
        this.regions = Collections.unmodifiableMap(regions);
        this.whiteRegion = regions.get(SpriteId.WHITE);
        if (this.whiteRegion == null) {
            throw new IllegalStateException("RuntimeSpriteAtlas missing WHITE batching slot");
        }
    }

    public static RuntimeSpriteAtlas packFromResources(UiResourceBridge resourceBridge, Collection<SpriteId> spriteIds) {
        Map<SpriteId, RgbaImage> loaded = new LinkedHashMap<SpriteId, RgbaImage>();
        for (SpriteId id : spriteIds) {
            if (SpriteId.WHITE.equals(id)) {
                continue;
            }
            RgbaImage img = resourceBridge.loadSprite(id);
            if (img == null) {
                img = createFallbackIcon();
            }
            loaded.put(id, img);
        }
        return pack(loaded);
    }

    public static RuntimeSpriteAtlas pack(Map<SpriteId, RgbaImage> sprites) {
        List<NamedImage> entries = new ArrayList<NamedImage>(sprites.size() + 1);
        entries.add(new NamedImage(SpriteId.WHITE, RgbaImage.solid(4, 4, 0xFFFFFFFF)));
        for (Map.Entry<SpriteId, RgbaImage> e : sprites.entrySet()) {
            if (SpriteId.WHITE.equals(e.getKey()) || e.getValue() == null) {
                continue;
            }
            entries.add(new NamedImage(e.getKey(), e.getValue()));
        }

        // Sort largest area / max side first for tight MaxRects packing
        Collections.sort(entries, new Comparator<NamedImage>() {
            @Override
            public int compare(NamedImage a, NamedImage b) {
                int maxA = Math.max(a.image.width(), a.image.height());
                int maxB = Math.max(b.image.width(), b.image.height());
                if (maxA != maxB) {
                    return Integer.compare(maxB, maxA);
                }
                int areaA = a.image.width() * a.image.height();
                int areaB = b.image.width() * b.image.height();
                if (areaA != areaB) {
                    return Integer.compare(areaB, areaA);
                }
                return a.id.toString().compareTo(b.id.toString());
            }
        });

        int totalArea = 0;
        int minDim = MIN_ATLAS_SIZE;
        for (NamedImage entry : entries) {
            int pw = entry.image.width() + EXTRUDE_PADDING * 2;
            int ph = entry.image.height() + EXTRUDE_PADDING * 2;
            totalArea += pw * ph;
            minDim = Math.max(minDim, Math.max(pw, ph));
        }

        int atlasSize = nextPowerOfTwo(Math.max(minDim, (int) Math.ceil(Math.sqrt(totalArea))));
        while (atlasSize <= MAX_ATLAS_SIZE) {
            Map<SpriteId, Placement> placed = tryPackMaxRects(entries, atlasSize, atlasSize);
            if (placed != null) {
                RgbaImage atlas = new RgbaImage(atlasSize, atlasSize);
                Map<SpriteId, SpriteRegion> regions = new LinkedHashMap<SpriteId, SpriteRegion>();
                for (NamedImage entry : entries) {
                    Placement p = placed.get(entry.id);
                    int innerX = p.x + EXTRUDE_PADDING;
                    int innerY = p.y + EXTRUDE_PADDING;
                    atlas.blitWithExtrudedBorder(entry.image, innerX, innerY);
                    if (SpriteId.WHITE.equals(entry.id)) {
                        // Sample strictly inside the 4x4 white block center (2x2) to guarantee zero bleed
                        regions.put(entry.id, new SpriteRegion(entry.id, innerX + 1, innerY + 1, 2, 2, atlasSize, atlasSize));
                    } else {
                        regions.put(entry.id, new SpriteRegion(entry.id, innerX, innerY, entry.image.width(), entry.image.height(), atlasSize, atlasSize));
                    }
                }
                return new RuntimeSpriteAtlas(atlas, regions);
            }
            atlasSize <<= 1;
        }
        throw new IllegalStateException("UI sprites exceed maximum runtime atlas size (" + MAX_ATLAS_SIZE + "x" + MAX_ATLAS_SIZE + ")");
    }

    @Nullable
    private static Map<SpriteId, Placement> tryPackMaxRects(List<NamedImage> entries, int binW, int binH) {
        List<IntRect> freeRects = new ArrayList<IntRect>();
        freeRects.add(new IntRect(0, 0, binW, binH));
        Map<SpriteId, Placement> result = new LinkedHashMap<SpriteId, Placement>();

        for (NamedImage entry : entries) {
            int rw = entry.image.width() + EXTRUDE_PADDING * 2;
            int rh = entry.image.height() + EXTRUDE_PADDING * 2;
            IntRect best = null;
            int bestShortSide = Integer.MAX_VALUE;
            int bestLongSide = Integer.MAX_VALUE;

            for (IntRect free : freeRects) {
                if (free.w >= rw && free.h >= rh) {
                    int leftoverH = Math.abs(free.w - rw);
                    int leftoverV = Math.abs(free.h - rh);
                    int shortSide = Math.min(leftoverH, leftoverV);
                    int longSide = Math.max(leftoverH, leftoverV);
                    if (shortSide < bestShortSide || (shortSide == bestShortSide && longSide < bestLongSide)) {
                        best = new IntRect(free.x, free.y, rw, rh);
                        bestShortSide = shortSide;
                        bestLongSide = longSide;
                    }
                }
            }

            if (best == null) {
                return null;
            }

            result.put(entry.id, new Placement(best.x, best.y));
            splitFreeRects(freeRects, best);
            pruneFreeRects(freeRects);
        }
        return result;
    }

    private static void splitFreeRects(List<IntRect> freeRects, IntRect used) {
        for (int i = 0; i < freeRects.size(); i++) {
            IntRect free = freeRects.get(i);
            if (!intersects(free, used)) {
                continue;
            }
            freeRects.remove(i);
            i--;
            if (used.x > free.x && used.x < free.x + free.w) {
                freeRects.add(new IntRect(free.x, free.y, used.x - free.x, free.h));
            }
            if (used.x + used.w < free.x + free.w) {
                freeRects.add(new IntRect(used.x + used.w, free.y, (free.x + free.w) - (used.x + used.w), free.h));
            }
            if (used.y > free.y && used.y < free.y + free.h) {
                freeRects.add(new IntRect(free.x, free.y, free.w, used.y - free.y));
            }
            if (used.y + used.h < free.y + free.h) {
                freeRects.add(new IntRect(free.x, used.y + used.h, free.w, (free.y + free.h) - (used.y + used.h)));
            }
        }
    }

    private static void pruneFreeRects(List<IntRect> freeRects) {
        for (int i = 0; i < freeRects.size(); i++) {
            for (int j = i + 1; j < freeRects.size(); j++) {
                if (contains(freeRects.get(j), freeRects.get(i))) {
                    freeRects.remove(i);
                    i--;
                    break;
                }
                if (contains(freeRects.get(i), freeRects.get(j))) {
                    freeRects.remove(j);
                    j--;
                }
            }
        }
    }

    private static boolean intersects(IntRect a, IntRect b) {
        return a.x < b.x + b.w && a.x + a.w > b.x && a.y < b.y + b.h && a.y + a.h > b.y;
    }

    private static boolean contains(IntRect outer, IntRect inner) {
        return inner.x >= outer.x
                && inner.y >= outer.y
                && inner.x + inner.w <= outer.x + outer.w
                && inner.y + inner.h <= outer.y + outer.h;
    }

    private static int nextPowerOfTwo(int v) {
        int n = Math.max(1, v - 1);
        n |= n >>> 1;
        n |= n >>> 2;
        n |= n >>> 4;
        n |= n >>> 8;
        n |= n >>> 16;
        return n + 1;
    }

    /**
     * Generates a clean 16x16 OreUI matte placeholder block when an individual sprite file is missing.
     */
    private static RgbaImage createFallbackIcon() {
        RgbaImage img = new RgbaImage(16, 16);
        int border = 0xFF1E1E1F;
        int fill = 0xFF5A616E;
        int hi = 0xFFB8C6D6;
        for (int y = 1; y < 15; y++) {
            for (int x = 1; x < 15; x++) {
                boolean corner = (x == 1 || x == 14) && (y == 1 || y == 14);
                if (corner) continue;
                boolean edge = x == 1 || x == 14 || y == 1 || y == 14;
                if (edge) {
                    img.setPixel(x, y, border);
                } else if (x == 2 || y == 2) {
                    img.setPixel(x, y, hi);
                } else {
                    img.setPixel(x, y, fill);
                }
            }
        }
        return img;
    }

    public UiRenderBridge.AtlasHandle ensureUploaded(UiRenderBridge renderBridge) {
        if (gpuHandle == null || !gpuHandle.isValid()) {
            gpuHandle = renderBridge.uploadAtlas("jecharacters_ore_ui_atlas", atlasImage);
        }
        return gpuHandle;
    }

    public void dispose(UiRenderBridge renderBridge) {
        if (gpuHandle != null) {
            renderBridge.destroyAtlas(gpuHandle);
            gpuHandle = null;
        }
    }

    public RgbaImage atlasImage() {
        return atlasImage;
    }

    public int width() {
        return atlasImage.width();
    }

    public int height() {
        return atlasImage.height();
    }

    public SpriteRegion whiteRegion() {
        return whiteRegion;
    }

    public SpriteRegion region(SpriteId id) {
        SpriteRegion region = regions.get(id);
        return region != null ? region : whiteRegion;
    }

    public Map<SpriteId, SpriteRegion> regions() {
        return regions;
    }

    private static final class NamedImage {
        final SpriteId id;
        final RgbaImage image;

        NamedImage(SpriteId id, RgbaImage image) {
            this.id = id;
            this.image = image;
        }
    }

    private static final class Placement {
        final int x;
        final int y;

        Placement(int x, int y) {
            this.x = x;
            this.y = y;
        }
    }

    private static final class IntRect {
        final int x;
        final int y;
        final int w;
        final int h;

        IntRect(int x, int y, int w, int h) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }
    }
}
