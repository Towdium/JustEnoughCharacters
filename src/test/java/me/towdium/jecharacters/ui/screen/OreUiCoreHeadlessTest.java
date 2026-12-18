package me.towdium.jecharacters.ui.screen;

import me.towdium.jecharacters.ui.core.Rect;
import me.towdium.jecharacters.ui.core.UiSound;
import me.towdium.jecharacters.ui.model.DictCodec;
import me.towdium.jecharacters.ui.model.DictEntry;
import me.towdium.jecharacters.ui.model.JechConfigSnapshot;
import me.towdium.jecharacters.ui.model.PhraseEntry;
import me.towdium.jecharacters.ui.model.ShuangpinScheme;
import me.towdium.jecharacters.ui.render.DrawList;
import me.towdium.jecharacters.ui.render.RenderBatcher;
import me.towdium.jecharacters.ui.render.RgbaImage;
import me.towdium.jecharacters.ui.render.RuntimeSpriteAtlas;
import me.towdium.jecharacters.ui.render.SpriteId;
import me.towdium.jecharacters.ui.spi.JechConfigBridge;
import me.towdium.jecharacters.ui.spi.UiFontBridge;
import me.towdium.jecharacters.ui.spi.UiPlatformServices;
import me.towdium.jecharacters.ui.spi.UiRenderBridge;
import me.towdium.jecharacters.ui.spi.UiResourceBridge;
import me.towdium.jecharacters.ui.spi.UiScreenHost;
import me.towdium.jecharacters.ui.theme.OreTheme;
import me.towdium.jecharacters.ui.widget.OreBrick;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OreUiCoreHeadlessTest {

    @Test
    void rendersAllFivePagesWithAggressiveAtlasBatching() {
        StubServices bundle = new StubServices();
        JechConfigScreenController controller = new JechConfigScreenController(bundle.services);
        controller.resize(640, 380);

        for (int page = 0; page < 5; page++) {
            controller.selectPage(page);
            RenderBatcher.CompiledFrame frame = controller.renderWithDelta(null, 200, 150, 0.016f);
            RenderBatcher.RenderStats stats = frame.stats();
            assertTrue(stats.quadCount() > 30, "Page " + page + " should emit OreUI quads");
            assertTrue(stats.quadBatchCount() <= 8,
                    "Page " + page + " should collapse quads into <=8 atlas batches, got " + stats);
        }

        // Verify Shuangpin editor page has high quad count compressed into very few batches
        controller.selectPage(1);
        RenderBatcher.CompiledFrame spFrame = controller.renderWithDelta(null, 200, 150, 0.016f);
        assertTrue(spFrame.stats().quadCount() > 250, "27-key keyboard + 34 final chips should emit >250 quads");
        assertTrue(spFrame.stats().quadBatchCount() <= 8,
                "Shuangpin page must still batch into <=8 atlas draw calls, got " + spFrame.stats());

        controller.dispose();
        assertTrue(bundle.destroyedAtlas);
    }

    @Test
    void oreBrickFixedBaseTranslatesCapOnlyWithoutShiftingOuterBox() {
        RuntimeSpriteAtlas atlas = RuntimeSpriteAtlas.pack(Collections.<SpriteId, RgbaImage>emptyMap());
        DrawList draw = new DrawList(atlas, new StubFont());
        Rect outer = new Rect(10, 20, 100, 28);

        Rect capIdle = OreBrick.draw(draw, OreTheme.DARK, outer, OreTheme.BrickTone.PRIMARY, OreBrick.LipSize.MD,
                0f, 0f, false, false, false, 0, false, 0);
        Rect capPressed = OreBrick.draw(draw, OreTheme.DARK, outer, OreTheme.BrickTone.PRIMARY, OreBrick.LipSize.MD,
                0f, 1f, true, false, true, OreTheme.DARK.tabIndicator, false, 0);

        assertEquals(capIdle.x, capPressed.x);
        assertEquals(capIdle.w, capPressed.w);
        assertEquals(capIdle.h, capPressed.h);
        assertEquals(capIdle.y + OreBrick.LipSize.MD.pressTravel, capPressed.y, "Cap must shift down by pressTravel without resizing");
    }

    @Test
    void shuangpinSchemeValidationEncodingAndJsonRoundTrip() {
        for (ShuangpinScheme builtin : ShuangpinScheme.builtinSchemes()) {
            assertTrue(builtin.validate().isComplete(), "Built-in scheme incomplete: " + builtin.id());
        }
        ShuangpinScheme flypy = ShuangpinScheme.findBuiltin("flypy");
        assertEquals("uj", flypy.encode("shan1"));
        assertEquals("yj", flypy.encode("yan2"));
        assertEquals("aj", flypy.encode("an1"));

        ShuangpinScheme custom = flypy.copyAsCustom("my_sp", "我的双拼")
                .withInitialKey("zh", 'a')
                .withZeroInitial(ShuangpinScheme.ZeroInitialMode.O_PREFIX, 'o', true);
        ShuangpinScheme parsed = ShuangpinScheme.fromJson(custom.toJson());
        assertEquals("my_sp", parsed.id());
        assertEquals("我的双拼", parsed.displayName());
        assertEquals(Character.valueOf('a'), parsed.initials().get("zh"));
        assertEquals(ShuangpinScheme.ZeroInitialMode.O_PREFIX, parsed.zeroInitialMode());
        assertEquals("oj", parsed.encode("an1"));
    }

    @Test
    void dictCodecRoundTripsSingleCharsAndMultiCharPhrases() {
        List<DictEntry> chars = Arrays.asList(
                new DictEntry("钅", Arrays.asList("jin1"), false),
                new DictEntry("鿏", Arrays.asList("mai4"), false)
        );
        String charTsv = DictCodec.serializeCharTsv(chars);
        List<DictEntry> parsedChars = DictCodec.parseCharTsv(charTsv);
        assertEquals(chars, parsedChars);

        List<PhraseEntry> phrases = Arrays.asList(
                new PhraseEntry("重庆", Arrays.asList("chong2", "qing4"), false),
                new PhraseEntry("银行", Arrays.asList("yin2", "hang2"), false)
        );
        String phraseTsv = DictCodec.serializePhraseTsv(phrases);
        List<PhraseEntry> parsedPhrases = DictCodec.parsePhraseTsv(phraseTsv);
        assertEquals(phrases, parsedPhrases);
    }

    private static final class StubFont implements UiFontBridge {
        @Override
        public int measureWidth(String text) {
            return text == null ? 0 : text.length() * 6;
        }

        @Override
        public int lineHeight() {
            return 9;
        }
    }

    private static final class StubServices {
        boolean destroyedAtlas = false;
        String clipboard = "";
        final UiPlatformServices services;

        StubServices() {
            UiRenderBridge render = new UiRenderBridge() {
                @Override
                public AtlasHandle uploadAtlas(String debugName, RgbaImage atlasImage) {
                    return new AtlasHandle() {
                        @Override
                        public int width() {
                            return atlasImage.width();
                        }

                        @Override
                        public int height() {
                            return atlasImage.height();
                        }

                        @Override
                        public boolean isValid() {
                            return !destroyedAtlas;
                        }
                    };
                }

                @Override
                public void destroyAtlas(AtlasHandle handle) {
                    destroyedAtlas = true;
                }

                @Override
                public void submitFrame(Object context, AtlasHandle atlas, RenderBatcher.CompiledFrame frame) {
                }
            };
            UiResourceBridge res = new UiResourceBridge() {
                @Override
                public InputStream openSpriteStream(SpriteId spriteId) {
                    return OreUiCoreHeadlessTest.class.getClassLoader().getResourceAsStream(spriteId.classpathPath());
                }

                @Override
                public String translate(String key, String fallback, Object... args) {
                    return fallback;
                }

                @Override
                public boolean openConfigFolder() {
                    return true;
                }
            };
            UiScreenHost host = new UiScreenHost() {
                @Override
                public String getClipboard() {
                    return clipboard;
                }

                @Override
                public void setClipboard(String text) {
                    clipboard = text;
                }

                @Override
                public void playSound(UiSound sound) {
                }

                @Override
                public void closeScreen() {
                }
            };
            JechConfigBridge cfg = new JechConfigBridge() {
                @Override
                public Capabilities capabilities() {
                    return Capabilities.fullPhonin();
                }

                @Override
                public JechConfigSnapshot loadSnapshot() {
                    JechConfigSnapshot s = new JechConfigSnapshot();
                    s.charEntries.add(new DictEntry("\u9FCF", Arrays.asList("mai4"), true));
                    s.phraseEntries.add(new PhraseEntry("重庆", Arrays.asList("chong2", "qing4"), false));
                    return s;
                }

                @Override
                public void applyAndSave(JechConfigSnapshot snapshot) {
                }

                @Override
                public JechConfigSnapshot defaultSnapshot() {
                    return new JechConfigSnapshot();
                }

                @Override
                public boolean testMatch(JechConfigSnapshot draft, String candidateText, String query) {
                    return candidateText.contains(query);
                }

                @Override
                public String encodePreview(JechConfigSnapshot draft, String candidateText) {
                    return "preview";
                }

                @Override
                public boolean isValidReading(String reading) {
                    return reading != null && reading.matches("[a-z]+[1-5]?");
                }

                @Override
                public void runProfilerAsync(Consumer<ProfilerResult> onComplete) {
                    onComplete.accept(new ProfilerResult(true, "Done"));
                }
            };
            this.services = new UiPlatformServices(render, new StubFont(), res, host, cfg);
        }
    }
}
