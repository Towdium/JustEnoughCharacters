package me.towdium.jecharacters.ui.screen;

import me.towdium.jecharacters.ui.core.Rect;
import me.towdium.jecharacters.ui.core.UiContext;
import me.towdium.jecharacters.ui.core.UiSound;
import me.towdium.jecharacters.ui.model.DictEntry;
import me.towdium.jecharacters.ui.model.JechConfigSnapshot;
import me.towdium.jecharacters.ui.model.PhraseEntry;
import me.towdium.jecharacters.ui.model.ShuangpinScheme;
import me.towdium.jecharacters.ui.render.DrawList;
import me.towdium.jecharacters.ui.render.SpriteId;
import me.towdium.jecharacters.ui.theme.OreBrickPalette;
import me.towdium.jecharacters.ui.theme.OreMotion;
import me.towdium.jecharacters.ui.theme.OreTheme;
import me.towdium.jecharacters.ui.widget.OreBrick;
import me.towdium.jecharacters.ui.widget.OreButton;
import me.towdium.jecharacters.ui.widget.OreInput;
import me.towdium.jecharacters.ui.widget.OreScrollView;
import me.towdium.jecharacters.ui.widget.OreSegmentedControl;
import me.towdium.jecharacters.ui.widget.OreSurface;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

/**
 * Page 1: Keyboard Mode & Scheme Switcher with live match sandbox.
 */
public final class KeyboardSchemePage implements ConfigPage {

    private static final List<String> DEFAULT_SAMPLES = Arrays.asList(
            "安山岩", "钻石剑", "红石比较器", "下界合金锭", "附魔金苹果",
            "草方块", "沙子", "指南针", "萤石", "侦测器", "熔炉", "女巫",
            "重铸台", "音乐盒", "末影珍珠", "铁砧", "工作台", "钅麦"
    );

    private final Supplier<JechConfigSnapshot> draftSupplier;
    private final Runnable onDraftMutated;
    private final Runnable onOpenShuangpinEditor;

    private final OreScrollView scrollView = new OreScrollView();
    private final OreInput sandboxInput;
    private final OreButton openEditorBtn;
    private OreSegmentedControl<JechConfigSnapshot.KeyboardMode> modeControl;

    private final List<SchemeCard> schemeCards = new ArrayList<SchemeCard>();
    private Rect area = Rect.EMPTY;
    private Rect sandboxWell = Rect.EMPTY;
    private Rect samplesArea = Rect.EMPTY;

    public KeyboardSchemePage(
            Supplier<JechConfigSnapshot> draftSupplier,
            Runnable onDraftMutated,
            Runnable onOpenShuangpinEditor
    ) {
        this.draftSupplier = draftSupplier;
        this.onDraftMutated = onDraftMutated;
        this.onOpenShuangpinEditor = onOpenShuangpinEditor;
        this.sandboxInput = new OreInput("输入拼音或双拼即时测试 (如: ujyj / zms / jm)")
                .leadingIcon(SpriteId.ICON_SEARCH);
        this.openEditorBtn = new OreButton("自定义双拼键位", onOpenShuangpinEditor)
                .icon(SpriteId.NAV_SHUANGPIN)
                .tone(OreTheme.BrickTone.ACCENT)
                .lip(OreBrick.LipSize.SM);
    }

    @Override
    public String id() {
        return "keyboard";
    }

    @Override
    public String title(UiContext ctx) {
        return ctx.tr("jecharacters.gui.nav.keyboard", "键盘与方案");
    }

    @Override
    public SpriteId icon() {
        return SpriteId.NAV_KEYBOARD;
    }

    @Override
    public void onEnter(UiContext ctx) {
        rebuildControls(ctx);
        scrollView.scrollToTop();
    }

    private void rebuildControls(UiContext ctx) {
        JechConfigSnapshot draft = draftSupplier.get();
        List<OreSegmentedControl.Option<JechConfigSnapshot.KeyboardMode>> opts =
                new ArrayList<OreSegmentedControl.Option<JechConfigSnapshot.KeyboardMode>>();
        opts.add(new OreSegmentedControl.Option<JechConfigSnapshot.KeyboardMode>(
                JechConfigSnapshot.KeyboardMode.QUANPIN,
                ctx.tr("jecharacters.gui.keyboard.quanpin", "全拼 (Quanpin)"),
                ctx.tr("jecharacters.gui.keyboard.quanpin.desc", "标准汉语拼音与首字母缩写匹配")
        ));
        opts.add(new OreSegmentedControl.Option<JechConfigSnapshot.KeyboardMode>(
                JechConfigSnapshot.KeyboardMode.SHUANGPIN,
                ctx.tr("jecharacters.gui.keyboard.shuangpin", "双拼 (Shuangpin)"),
                ctx.tr("jecharacters.gui.keyboard.shuangpin.desc", "声母+韵母双键编码，支持内置与自定义键位方案")
        ));
        opts.add(new OreSegmentedControl.Option<JechConfigSnapshot.KeyboardMode>(
                JechConfigSnapshot.KeyboardMode.DAQIAN,
                ctx.tr("jecharacters.gui.keyboard.daqian", "大千注音 (Daqian)"),
                ctx.tr("jecharacters.gui.keyboard.daqian.desc", "台湾大千注音键盘布局匹配")
        ));
        this.modeControl = new OreSegmentedControl<JechConfigSnapshot.KeyboardMode>(
                opts, draft.keyboardMode, mode -> {
            draftSupplier.get().keyboardMode = mode;
            onDraftMutated.run();
            rebuildSchemeCards(ctx);
            if (!area.isEmpty()) {
                layout(ctx, area);
            }
        });
        rebuildSchemeCards(ctx);
    }

    private void rebuildSchemeCards(UiContext ctx) {
        schemeCards.clear();
        JechConfigSnapshot draft = draftSupplier.get();
        if (draft.keyboardMode != JechConfigSnapshot.KeyboardMode.SHUANGPIN) {
            return;
        }
        boolean includeAbc = ctx.configBridge().capabilities().supportsAbcPreset();
        for (ShuangpinScheme scheme : draft.allShuangpinSchemes(includeAbc)) {
            schemeCards.add(new SchemeCard(scheme));
        }
    }

    @Override
    public void layout(UiContext ctx, Rect contentArea) {
        this.area = contentArea;
        if (modeControl == null) {
            rebuildControls(ctx);
        }
        int sandboxH = 112;
        int scrollH = Math.max(76, contentArea.h - sandboxH - 6);
        Rect scrollViewport = new Rect(contentArea.x, contentArea.y, contentArea.w, scrollH);
        this.sandboxWell = new Rect(contentArea.x, contentArea.y + scrollH + 6, contentArea.w, sandboxH);

        // Layout scrollable content
        int cw = contentArea.w - OreScrollView.SCROLLBAR_WIDTH - 4;
        int curY = contentArea.y + 2;
        int x = contentArea.x + 1;

        // Mode segmented bar
        modeControl.setBounds(x, curY + 12, cw, 20);
        curY += 46;

        JechConfigSnapshot draft = draftSupplier.get();
        if (draft.keyboardMode == JechConfigSnapshot.KeyboardMode.SHUANGPIN) {
            openEditorBtn.setBounds(x + Math.max(0, cw - 110), curY - 2, 110, 18);
            curY += 22;
            int cols = cw >= 420 ? 3 : (cw >= 240 ? 2 : 1);
            int gap = 6;
            int cardW = (cw - gap * (cols - 1)) / cols;
            int cardH = 38;
            for (int i = 0; i < schemeCards.size(); i++) {
                int col = i % cols;
                int row = i / cols;
                int cx = x + col * (cardW + gap);
                int cy = curY + row * (cardH + gap);
                schemeCards.get(i).baseBounds = new Rect(cx, cy, cardW, cardH);
            }
            int rows = (schemeCards.size() + cols - 1) / cols;
            curY += rows * (cardH + gap) + 4;
        } else {
            curY += 54;
        }

        scrollView.setViewport(scrollViewport, Math.max(scrollH, curY - contentArea.y));

        // Multi-row sandbox strip layout
        sandboxInput.setBounds(sandboxWell.x + 6, sandboxWell.y + 18, sandboxWell.w - 12, 18);
        samplesArea = new Rect(sandboxWell.x + 6, sandboxWell.y + 40, sandboxWell.w - 12, sandboxWell.h - 44);
    }

    @Override
    public void tick(UiContext ctx, float dtSeconds) {
        scrollView.tick(dtSeconds, ctx.reducedMotion());
        if (modeControl != null) {
            modeControl.setSelectedValue(draftSupplier.get().keyboardMode);
            int scrollY = scrollView.scrollOffsetInt();
            Rect orig = modeControl.bounds();
            modeControl.setBounds(orig.x, orig.y - scrollY, orig.w, orig.h);
            modeControl.tick(ctx, dtSeconds);
            modeControl.setBounds(orig);
        }
        int scrollY = scrollView.scrollOffsetInt();
        if (draftSupplier.get().keyboardMode == JechConfigSnapshot.KeyboardMode.SHUANGPIN) {
            Rect eo = openEditorBtn.bounds();
            openEditorBtn.setBounds(eo.x, eo.y - scrollY, eo.w, eo.h);
            openEditorBtn.tick(ctx, dtSeconds);
            openEditorBtn.setBounds(eo);

            String activeId = draftSupplier.get().activeShuangpinId;
            for (SchemeCard card : schemeCards) {
                Rect shifted = shifted(card.baseBounds, scrollY);
                boolean hov = scrollView.viewport().contains(ctx.mouseX(), ctx.mouseY()) && shifted.contains(ctx.mouseX(), ctx.mouseY());
                boolean sel = card.scheme.id().equals(activeId);
                card.hover = OreMotion.approach(card.hover, hov ? 1f : 0f, dtSeconds, 18f, ctx.reducedMotion());
                card.press = OreMotion.approach(card.press, 0f, dtSeconds, 20f, ctx.reducedMotion());
            }
        }
        sandboxInput.tick(ctx, dtSeconds);
    }

    @Override
    public void render(UiContext ctx, DrawList draw, double mouseX, double mouseY) {
        OreTheme t = ctx.theme();
        JechConfigSnapshot draft = draftSupplier.get();
        int scrollY = scrollView.scrollOffsetInt();

        // Scrollable top section
        draw.pushScissor(scrollView.viewport());
        int x = area.x + 2;
        int y0 = area.y + 4 - scrollY;

        draw.drawText(ctx.tr("jecharacters.gui.keyboard.mode", "输入模式"), x, y0, t.ink, false);
        Rect origMode = modeControl.bounds();
        modeControl.setBounds(origMode.x, origMode.y - scrollY, origMode.w, origMode.h);
        modeControl.render(ctx, draw, mouseX, mouseY);
        modeControl.setBounds(origMode);

        String desc = modeControl.selectedDescription();
        if (desc != null) {
            draw.drawTrimmedText(desc, x, y0 + 35, scrollView.contentWidth(), t.muted, false);
        }

        if (draft.keyboardMode == JechConfigSnapshot.KeyboardMode.SHUANGPIN) {
            draw.drawText(ctx.tr("jecharacters.gui.keyboard.presets", "双拼方案预设与自定义"), x, y0 + 49, t.ink, false);
            Rect eo = openEditorBtn.bounds();
            openEditorBtn.setBounds(eo.x, eo.y - scrollY, eo.w, eo.h);
            openEditorBtn.render(ctx, draw, mouseX, mouseY);
            openEditorBtn.setBounds(eo);

            String activeId = draft.activeShuangpinId;
            for (SchemeCard card : schemeCards) {
                Rect r = shifted(card.baseBounds, scrollY);
                if (r.bottom() < scrollView.viewport().y || r.y > scrollView.viewport().bottom()) {
                    continue;
                }
                boolean sel = card.scheme.id().equals(activeId);
                OreTheme.BrickTone tone = sel ? OreTheme.BrickTone.PRIMARY : OreTheme.BrickTone.NEUTRAL;
                Rect cap = OreBrick.draw(
                        draw, t, r, tone, OreBrick.LipSize.SM,
                        card.hover, card.press, sel, false,
                        sel, t.tabIndicator, false, 0
                );
                OreBrickPalette pal = t.palette(tone);
                String name = card.scheme.displayName();
                if (!card.scheme.builtin()) {
                    name = "[自定义] " + name;
                }
                draw.drawTrimmedText(name, cap.x + 5, cap.y + 5, cap.w - 10, pal.text, pal.textShadow);
                int subColor = sel ? OreMotion.withAlpha(pal.text, 0.85f) : t.muted;
                draw.drawTrimmedText(card.scheme.summaryLine(), cap.x + 5, cap.y + 18, cap.w - 10, subColor, false);
            }
        } else {
            Rect infoBox = new Rect(x, y0 + 50, scrollView.contentWidth(), 44);
            OreSurface.draw(draw, t, infoBox, OreSurface.Variant.CARD);
            String title = draft.keyboardMode == JechConfigSnapshot.KeyboardMode.QUANPIN
                    ? ctx.tr("jecharacters.gui.keyboard.quanpin.card", "当前启用标准全拼")
                    : ctx.tr("jecharacters.gui.keyboard.daqian.card", "当前启用大千注音");
            String body = draft.keyboardMode == JechConfigSnapshot.KeyboardMode.QUANPIN
                    ? ctx.tr("jecharacters.gui.keyboard.quanpin.tip", "支持完整拼音、声母首字母简拼与模糊音配置；如需双键速输可切换至双拼模式。")
                    : ctx.tr("jecharacters.gui.keyboard.daqian.tip", "使用标准大千注音键盘映射（1-9 / q-p / a-; / z-/），兼容注音模糊规则。");
            draw.drawSpriteNative(SpriteId.ICON_INFO.forSurface(t.isDark()), infoBox.x + 8, infoBox.y + 8, 0xFFFFFFFF);
            draw.drawTrimmedText(title, infoBox.x + 22, infoBox.y + 8, infoBox.w - 30, t.ink, false);
            draw.drawTrimmedText(body, infoBox.x + 8, infoBox.y + 24, infoBox.w - 16, t.muted, false);
        }

        draw.popScissor();
        scrollView.renderScrollbar(ctx, draw, mouseX, mouseY);

        // Live Match Sandbox (docked compactly at bottom of page)
        OreSurface.draw(draw, t, sandboxWell, OreSurface.Variant.WELL);
        draw.drawSpriteNative(SpriteId.ICON_SPARK.forSurface(t.isDark()), sandboxWell.x + 6, sandboxWell.y + 4, 0xFFFFFFFF);
        String engineTag = ctx.configBridge().capabilities().engineLabel();
        draw.drawTrimmedText(
                ctx.tr("jecharacters.gui.sandbox.title", "实时匹配测试沙盒") + " (" + engineTag + ")",
                sandboxWell.x + 20, sandboxWell.y + 5, sandboxWell.w - 28, t.ink, false
        );
        sandboxInput.render(ctx, draw, mouseX, mouseY);
        renderSandboxChips(ctx, draw, draft);
    }

    private void renderSandboxChips(UiContext ctx, DrawList draw, JechConfigSnapshot draft) {
        OreTheme t = ctx.theme();
        String query = sandboxInput.value().trim();

        List<String> samples = new ArrayList<String>();
        for (int i = 0; i < Math.min(3, draft.phraseEntries.size()); i++) {
            PhraseEntry pe = draft.phraseEntries.get(i);
            if (!samples.contains(pe.phrase())) {
                samples.add(pe.phrase());
            }
        }
        int userCharsAdded = 0;
        for (DictEntry de : draft.charEntries) {
            if (!de.builtin() && userCharsAdded < 2 && !samples.contains(de.character())) {
                samples.add(de.character());
                userCharsAdded++;
            }
        }
        for (String s : DEFAULT_SAMPLES) {
            if (!samples.contains(s)) {
                samples.add(s);
            }
        }

        List<String> ordered;
        int matchedCount = 0;
        if (query.isEmpty()) {
            ordered = samples;
        } else {
            List<String> hits = new ArrayList<String>();
            List<String> misses = new ArrayList<String>();
            for (String sample : samples) {
                if (ctx.configBridge().testMatch(draft, sample, query)) {
                    hits.add(sample);
                } else {
                    misses.add(sample);
                }
            }
            matchedCount = hits.size();
            ordered = new ArrayList<String>(samples.size());
            ordered.addAll(hits);
            ordered.addAll(misses);

            String countLabel = "匹配 " + matchedCount + " / " + samples.size();
            int countW = draw.font().measureWidth(countLabel);
            int countCol = matchedCount > 0 ? t.success : t.muted;
            draw.drawText(countLabel, sandboxWell.right() - countW - 8, sandboxWell.y + 5, countCol, false);
        }

        int cx = samplesArea.x;
        int cy = samplesArea.y + 1;
        int chipH = 18;
        int gapX = 5;
        int gapY = 4;
        for (int i = 0; i < ordered.size(); i++) {
            String sample = ordered.get(i);
            boolean matched = !query.isEmpty() && i < matchedCount;
            String preview = ctx.configBridge().encodePreview(draft, sample);
            String label = preview.isEmpty() ? sample : (sample + " [" + preview + "]");
            int chipW = Math.min(samplesArea.w, draw.font().measureWidth(label) + 10);
            if (cx > samplesArea.x && cx + chipW > samplesArea.right()) {
                cx = samplesArea.x;
                cy += chipH + gapY;
            }
            if (cy + chipH > samplesArea.bottom()) {
                break;
            }

            int bg = query.isEmpty() ? t.bgElevated : (matched ? t.brickPrimary.face : t.bgPanel);
            int border = query.isEmpty() ? t.ruleColor : (matched ? t.brickPrimary.border : t.ctrlBorder);
            int textCol = (!query.isEmpty() && matched) ? t.brickPrimary.text : (query.isEmpty() ? t.inkSecondary : t.muted);

            draw.fillRect(cx, cy, chipW, chipH, bg);
            draw.drawBorder(cx, cy, chipW, chipH, 1f, border);
            if (matched) {
                draw.drawBottomShortBarCentered(cx, cy, chipW, chipH, 1f, t.ledOn);
            }
            draw.drawCenteredText(label, cx, cy, chipW, chipH, textCol, matched);
            cx += chipW + gapX;
        }
    }

    private static Rect shifted(Rect r, int scrollY) {
        return new Rect(r.x, r.y - scrollY, r.w, r.h);
    }

    @Override
    public boolean mouseDown(UiContext ctx, double mouseX, double mouseY, int button, int mods) {
        if (sandboxInput.mouseDown(ctx, mouseX, mouseY, button, mods)) {
            return true;
        }
        if (scrollView.mouseDown(mouseX, mouseY, button)) {
            return true;
        }
        if (!scrollView.viewport().contains(mouseX, mouseY)) {
            return false;
        }
        int scrollY = scrollView.scrollOffsetInt();
        Rect origMode = modeControl.bounds();
        modeControl.setBounds(origMode.x, origMode.y - scrollY, origMode.w, origMode.h);
        boolean modeHit = modeControl.mouseDown(ctx, mouseX, mouseY, button, mods);
        modeControl.setBounds(origMode);
        if (modeHit) {
            return true;
        }
        if (draftSupplier.get().keyboardMode == JechConfigSnapshot.KeyboardMode.SHUANGPIN) {
            Rect eo = openEditorBtn.bounds();
            openEditorBtn.setBounds(eo.x, eo.y - scrollY, eo.w, eo.h);
            boolean editHit = openEditorBtn.mouseDown(ctx, mouseX, mouseY, button, mods);
            openEditorBtn.setBounds(eo);
            if (editHit) {
                return true;
            }
            for (SchemeCard card : schemeCards) {
                if (shifted(card.baseBounds, scrollY).contains(mouseX, mouseY) && button == 0) {
                    draftSupplier.get().activeShuangpinId = card.scheme.id();
                    ctx.playSound(UiSound.CLICK);
                    onDraftMutated.run();
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean mouseUp(UiContext ctx, double mouseX, double mouseY, int button, int mods) {
        scrollView.mouseUp();
        int scrollY = scrollView.scrollOffsetInt();
        boolean res = false;
        if (modeControl != null) {
            Rect om = modeControl.bounds();
            modeControl.setBounds(om.x, om.y - scrollY, om.w, om.h);
            res |= modeControl.mouseUp(ctx, mouseX, mouseY, button, mods);
            modeControl.setBounds(om);
        }
        Rect eo = openEditorBtn.bounds();
        openEditorBtn.setBounds(eo.x, eo.y - scrollY, eo.w, eo.h);
        res |= openEditorBtn.mouseUp(ctx, mouseX, mouseY, button, mods);
        openEditorBtn.setBounds(eo);
        return res;
    }

    @Override
    public boolean mouseDrag(UiContext ctx, double mouseX, double mouseY, int button, double dx, double dy) {
        return scrollView.mouseDrag(mouseY, button);
    }

    @Override
    public boolean mouseScroll(UiContext ctx, double mouseX, double mouseY, double deltaY) {
        return scrollView.mouseScroll(mouseX, mouseY, deltaY);
    }

    @Override
    public boolean keyDown(UiContext ctx, int keyCode, int mods) {
        return sandboxInput.keyDown(ctx, keyCode, mods);
    }

    @Override
    public boolean charTyped(UiContext ctx, char chr, int mods) {
        return sandboxInput.charTyped(ctx, chr, mods);
    }

    private static final class SchemeCard {
        final ShuangpinScheme scheme;
        Rect baseBounds = Rect.EMPTY;
        float hover = 0f;
        float press = 0f;

        SchemeCard(ShuangpinScheme scheme) {
            this.scheme = scheme;
        }
    }
}
