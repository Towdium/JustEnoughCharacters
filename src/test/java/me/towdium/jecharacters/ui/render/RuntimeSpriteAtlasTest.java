package me.towdium.jecharacters.ui.render;

import me.towdium.jecharacters.ui.spi.UiResourceBridge;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuntimeSpriteAtlasTest {

    @Test
    void packsAllStandaloneIconsWithoutOverlapIntoSinglePowerOfTwoAtlas() {
        UiResourceBridge classpathResources = new UiResourceBridge() {
            @Override
            public InputStream openSpriteStream(SpriteId spriteId) {
                return RuntimeSpriteAtlasTest.class.getClassLoader().getResourceAsStream(spriteId.classpathPath());
            }

            @Override
            public String translate(String key, String fallback, Object... args) {
                return fallback;
            }

            @Override
            public boolean openConfigFolder() {
                return false;
            }
        };

        SpriteId[] icons = SpriteId.allBuiltinIcons();
        for (SpriteId icon : icons) {
            assertNotNull(classpathResources.loadSprite(icon), "Missing standalone PNG icon: " + icon.classpathPath());
        }

        RuntimeSpriteAtlas atlas = RuntimeSpriteAtlas.packFromResources(classpathResources, Arrays.asList(icons));
        assertTrue(atlas.width() >= 64 && (atlas.width() & (atlas.width() - 1)) == 0, "Atlas width must be power of two");
        assertEquals(atlas.width(), atlas.height());
        assertEquals(icons.length + 1, atlas.regions().size(), "Expected all icons + WHITE batching slot");

        // Verify WHITE region pixels are completely opaque white
        SpriteRegion white = atlas.whiteRegion();
        for (int y = white.y(); y < white.y() + white.height(); y++) {
            for (int x = white.x(); x < white.x() + white.width(); x++) {
                assertEquals(0xFFFFFFFF, atlas.atlasImage().getPixel(x, y), "WHITE slot must be pure opaque white");
            }
        }

        // Verify zero overlap (including 1px extruded gutter) across all packed sprites
        List<SpriteRegion> all = new ArrayList<SpriteRegion>(atlas.regions().values());
        for (int i = 0; i < all.size(); i++) {
            SpriteRegion a = all.get(i);
            assertTrue(a.x() >= 1 && a.y() >= 1);
            assertTrue(a.x() + a.width() <= atlas.width() - 1);
            assertTrue(a.y() + a.height() <= atlas.height() - 1);
            for (int j = i + 1; j < all.size(); j++) {
                SpriteRegion b = all.get(j);
                boolean separated = (a.x() + a.width() + 1 <= b.x())
                        || (b.x() + b.width() + 1 <= a.x())
                        || (a.y() + a.height() + 1 <= b.y())
                        || (b.y() + b.height() + 1 <= a.y());
                assertTrue(separated, "Overlap detected between " + a.id() + " and " + b.id());
            }
        }
    }
}
