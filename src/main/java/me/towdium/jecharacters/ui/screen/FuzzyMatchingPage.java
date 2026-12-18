package me.towdium.jecharacters.ui.screen;

import me.towdium.jecharacters.ui.core.OreWidget;
import me.towdium.jecharacters.ui.core.Rect;
import me.towdium.jecharacters.ui.core.UiContext;
import me.towdium.jecharacters.ui.core.UiSound;
import me.towdium.jecharacters.ui.model.JechConfigSnapshot;
import me.towdium.jecharacters.ui.render.DrawList;
import me.towdium.jecharacters.ui.render.SpriteId;
import me.towdium.jecharacters.ui.theme.OreTheme;
import me.towdium.jecharacters.ui.widget.OreBrick;
import me.towdium.jecharacters.ui.widget.OreButton;
import me.towdium.jecharacters.ui.widget.OreScrollView;
import me.towdium.jecharacters.ui.widget.OreSegmentedControl;
import me.towdium.jecharacters.ui.widget.OreSurface;
import me.towdium.jecharacters.ui.widget.OreSwitch;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Page 4: Fuzzy Spelling Rules (Standard + Extended PhonIn rules) and Polyphone Mode.
 */
public final class FuzzyMatchingPage implements ConfigPage {

    private static final int ROW_H = 28;

    private final Supplier<JechConfigSnapshot> draftSupplier;
    private final Runnable onDraftMutated;

    private final OreScrollView scrollView = new OreScrollView();
    private final OreButton allOnBtn;
    private final OreButton allOffBtn;
    private final OreButton defaultsBtn;
    private OreSegmentedControl<JechConfigSnapshot.PolyphoneModeOption> polyphoneControl;

    private final List<FieldGroup> groups = new ArrayList<FieldGroup>();
    private Rect area = Rect.EMPTY;
    private Rect polyphoneCard = Rect.EMPTY;

    public FuzzyMatchingPage(Supplier<JechConfigSnapshot> draftSupplier, Runnable onDraftMutated) {
        this.draftSupplier = draftSupplier;
        this.onDraftMutated = onDraftMutated;
        this.allOnBtn = new OreButton("基础全开", null).lip(OreBrick.LipSize.SM);
        this.allOffBtn = new OreButton("全部关闭", null).lip(OreBrick.LipSize.SM);
        this.defaultsBtn = new OreButton("默认组合", null).icon(SpriteId.ICON_RESET).lip(OreBrick.LipSize.SM);
    }

    @Override
    public String id() {
        return "fuzzy";
    }

    @Override
    public String title(UiContext ctx) {
        return ctx.tr("jecharacters.gui.nav.fuzzy", "模糊音与匹配");
    }

    @Override
    public SpriteId icon() {
        return SpriteId.NAV_FUZZY;
    }

    @Override
    public void onEnter(UiContext ctx) {
        rebuildGroups(ctx);
        scrollView.scrollToTop();
    }

    private void rebuildGroups(UiContext ctx) {
        groups.clear();

        allOnBtn.setOnClick(() -> {
            JechConfigSnapshot d = draftSupplier.get();
            d.fuzzyZh2z = d.fuzzySh2s = d.fuzzyCh2c = true;
            d.fuzzyAng2an = d.fuzzyIng2in = d.fuzzyEng2en = d.fuzzyU2v = true;
            syncSwitches();
            onDraftMutated.run();
        });
        allOffBtn.setOnClick(() -> {
            JechConfigSnapshot d = draftSupplier.get();
            d.fuzzyZh2z = d.fuzzySh2s = d.fuzzyCh2c = false;
            d.fuzzyAng2an = d.fuzzyIng2in = d.fuzzyEng2en = d.fuzzyU2v = false;
            d.fuzzyL2n = d.fuzzyF2h = d.fuzzyR2l = d.fuzzyK2g = d.fuzzyIang2ian = d.fuzzyUang2uan = false;
            syncSwitches();
            onDraftMutated.run();
        });
        defaultsBtn.setOnClick(() -> {
            JechConfigSnapshot def = ctx.configBridge().defaultSnapshot();
            JechConfigSnapshot d = draftSupplier.get();
            d.fuzzyZh2z = def.fuzzyZh2z;
            d.fuzzySh2s = def.fuzzySh2s;
            d.fuzzyCh2c = def.fuzzyCh2c;
            d.fuzzyAng2an = def.fuzzyAng2an;
            d.fuzzyIng2in = def.fuzzyIng2in;
            d.fuzzyEng2en = def.fuzzyEng2en;
            d.fuzzyU2v = def.fuzzyU2v;
            d.fuzzyL2n = def.fuzzyL2n;
            d.fuzzyF2h = def.fuzzyF2h;
            d.fuzzyR2l = def.fuzzyR2l;
            d.fuzzyK2g = def.fuzzyK2g;
            d.fuzzyIang2ian = def.fuzzyIang2ian;
            d.fuzzyUang2uan = def.fuzzyUang2uan;
            d.polyphoneMode = def.polyphoneMode;
            syncSwitches();
            onDraftMutated.run();
        });

        FieldGroup baseInitials = new FieldGroup("基础声母模糊音");
        baseInitials.add("zh <=> z", "平翘舌模糊匹配（如 砖石 / zhuanshi / zuanshi）", d -> d.fuzzyZh2z, (d, v) -> d.fuzzyZh2z = v);
        baseInitials.add("sh <=> s", "平翘舌模糊匹配（如 红石 / hongshi / hongsi）", d -> d.fuzzySh2s, (d, v) -> d.fuzzySh2s = v);
        baseInitials.add("ch <=> c", "平翘舌模糊匹配（如 炽足兽 / chi / ci）", d -> d.fuzzyCh2c, (d, v) -> d.fuzzyCh2c = v);
        groups.add(baseInitials);

        FieldGroup baseFinals = new FieldGroup("基础韵母模糊音");
        baseFinals.add("ang <=> an", "前后鼻音模糊匹配（如 钢 / gang / gan）", d -> d.fuzzyAng2an, (d, v) -> d.fuzzyAng2an = v);
        baseFinals.add("ing <=> in", "前后鼻音模糊匹配（如 金苹果 / ping / pin）", d -> d.fuzzyIng2in, (d, v) -> d.fuzzyIng2in = v);
        baseFinals.add("eng <=> en", "前后鼻音模糊匹配（如 橙色 / cheng / chen）", d -> d.fuzzyEng2en, (d, v) -> d.fuzzyEng2en = v);
        baseFinals.add("u <=> v (ü)", "u 与 ü 模糊匹配（如 绿宝石 / lv / lu）", d -> d.fuzzyU2v, (d, v) -> d.fuzzyU2v = v);
        groups.add(baseFinals);

        if (ctx.configBridge().capabilities().supportsExtendedFuzzy()) {
            FieldGroup extended = new FieldGroup("PhonIn 扩展模糊音");
            extended.add("l <=> n", "边鼻音模糊匹配（如 蓝 / lan / nan）", d -> d.fuzzyL2n, (d, v) -> d.fuzzyL2n = v);
            extended.add("f <=> h", "唇齿与舌根模糊匹配（如 火 / huo / fuo）", d -> d.fuzzyF2h, (d, v) -> d.fuzzyF2h = v);
            extended.add("r <=> l", "卷舌与边音模糊匹配（如 熔炉 / rong / long）", d -> d.fuzzyR2l, (d, v) -> d.fuzzyR2l = v);
            extended.add("k <=> g", "清浊舌根模糊匹配", d -> d.fuzzyK2g, (d, v) -> d.fuzzyK2g = v);
            extended.add("iang <=> ian", "撮口前后鼻音模糊匹配", d -> d.fuzzyIang2ian, (d, v) -> d.fuzzyIang2ian = v);
            extended.add("uang <=> uan", "合口前后鼻音模糊匹配", d -> d.fuzzyUang2uan, (d, v) -> d.fuzzyUang2uan = v);
            groups.add(extended);
        }

        if (ctx.configBridge().capabilities().supportsPolyphoneMode()) {
            List<OreSegmentedControl.Option<JechConfigSnapshot.PolyphoneModeOption>> polyOpts = Arrays.asList(
                    new OreSegmentedControl.Option<JechConfigSnapshot.PolyphoneModeOption>(
                            JechConfigSnapshot.PolyphoneModeOption.ANY,
                            "宽松模式 (ANY)",
                            "保留全部常见读音并叠加上下文词组读音，搜索容错率最高"
                    ),
                    new OreSegmentedControl.Option<JechConfigSnapshot.PolyphoneModeOption>(
                            JechConfigSnapshot.PolyphoneModeOption.PRECISE,
                            "词组精准模式 (PRECISE)",
                            "命中多字词组词典时严格按词组读音匹配，减少误命中"
                    )
            );
            polyphoneControl = new OreSegmentedControl<JechConfigSnapshot.PolyphoneModeOption>(
                    polyOpts, draftSupplier.get().polyphoneMode, mode -> {
                draftSupplier.get().polyphoneMode = mode;
                onDraftMutated.run();
            }).activeTone(OreTheme.BrickTone.ACCENT);
        }
        syncSwitches();
    }

    private void syncSwitches() {
        JechConfigSnapshot d = draftSupplier.get();
        for (FieldGroup g : groups) {
            for (SwitchRow r : g.rows) {
                r.toggle.setChecked(r.getter.apply(d));
            }
        }
        if (polyphoneControl != null) {
            polyphoneControl.setSelectedValue(d.polyphoneMode);
        }
    }

    @Override
    public void layout(UiContext ctx, Rect contentArea) {
        this.area = contentArea;
        if (groups.isEmpty()) {
            rebuildGroups(ctx);
        }
        int cw = contentArea.w - OreScrollView.SCROLLBAR_WIDTH - 4;
        int x = contentArea.x + 1;
        int y = contentArea.y + 2;

        // Top quick actions (shared -1px border)
        allOnBtn.setBounds(x, y, 64, 18);
        allOffBtn.setBounds(x + 63, y, 64, 18);
        defaultsBtn.setBounds(x + 126, y, 74, 18);
        y += 24;

        if (polyphoneControl != null) {
            polyphoneCard = new Rect(x, y, cw, 56);
            polyphoneControl.setBounds(x + 6, y + 18, cw - 12, 20);
            y += 62;
        } else {
            polyphoneCard = Rect.EMPTY;
        }

        for (FieldGroup g : groups) {
            int cardH = 20 + g.rows.size() * ROW_H;
            g.cardBounds = new Rect(x, y, cw, cardH);
            int ry = y + 18;
            for (SwitchRow row : g.rows) {
                row.rowBounds = new Rect(x + 2, ry, cw - 4, ROW_H);
                row.toggle.setBounds(
                        x + cw - OreSwitch.DEFAULT_WIDTH - 10,
                        ry + (ROW_H - OreSwitch.DEFAULT_HEIGHT) / 2,
                        OreSwitch.DEFAULT_WIDTH,
                        OreSwitch.DEFAULT_HEIGHT
                );
                ry += ROW_H;
            }
            y += cardH + 6;
        }

        scrollView.setViewport(contentArea, Math.max(contentArea.h, y - contentArea.y));
    }

    @Override
    public void tick(UiContext ctx, float dtSeconds) {
        scrollView.tick(dtSeconds, ctx.reducedMotion());
        syncSwitches();
        int sy = scrollView.scrollOffsetInt();
        tickShifted(allOnBtn, ctx, dtSeconds, sy);
        tickShifted(allOffBtn, ctx, dtSeconds, sy);
        tickShifted(defaultsBtn, ctx, dtSeconds, sy);
        if (polyphoneControl != null) {
            tickShifted(polyphoneControl, ctx, dtSeconds, sy);
        }
        for (FieldGroup g : groups) {
            for (SwitchRow r : g.rows) {
                tickShifted(r.toggle, ctx, dtSeconds, sy);
            }
        }
    }

    @Override
    public void render(UiContext ctx, DrawList draw, double mouseX, double mouseY) {
        OreTheme t = ctx.theme();
        int sy = scrollView.scrollOffsetInt();
        draw.pushScissor(scrollView.viewport());

        renderShifted(allOnBtn, ctx, draw, mouseX, mouseY, sy);
        renderShifted(allOffBtn, ctx, draw, mouseX, mouseY, sy);
        renderShifted(defaultsBtn, ctx, draw, mouseX, mouseY, sy);

        if (polyphoneControl != null && !polyphoneCard.isEmpty()) {
            Rect pc = shifted(polyphoneCard, sy);
            OreSurface.draw(draw, t, pc, OreSurface.Variant.CARD);
            draw.drawText("多字词组多音字策略", pc.x + 6, pc.y + 5, t.ink, false);
            renderShifted(polyphoneControl, ctx, draw, mouseX, mouseY, sy);
            String desc = polyphoneControl.selectedDescription();
            if (desc != null) {
                draw.drawTrimmedText(desc, pc.x + 6, pc.y + 42, pc.w - 12, t.muted, false);
            }
        }

        for (FieldGroup g : groups) {
            Rect card = shifted(g.cardBounds, sy);
            if (card.bottom() < scrollView.viewport().y || card.y > scrollView.viewport().bottom()) {
                continue;
            }
            OreSurface.draw(draw, t, card, OreSurface.Variant.CARD);
            draw.fillRect(card.x + 1, card.y + 1, card.w - 2, 16, t.bgHeader);
            draw.drawText(g.title, card.x + 7, card.y + 5, t.ink, false);

            for (int i = 0; i < g.rows.size(); i++) {
                SwitchRow row = g.rows.get(i);
                Rect rr = shifted(row.rowBounds, sy);
                if (i > 0) {
                    draw.fillRect(rr.x + 5, rr.y, rr.w - 10, 1f, t.ruleColor);
                }
                int textMaxW = Math.max(40, rr.w - OreSwitch.DEFAULT_WIDTH - 20);
                draw.drawTrimmedText(row.label, rr.x + 6, rr.y + 3, textMaxW, t.ink, false);
                draw.drawTrimmedText(row.description, rr.x + 6, rr.y + 14, textMaxW, t.muted, false);
                renderShifted(row.toggle, ctx, draw, mouseX, mouseY, sy);
            }
        }

        draw.popScissor();
        scrollView.renderScrollbar(ctx, draw, mouseX, mouseY);
    }

    private void tickShifted(OreWidget w, UiContext ctx, float dt, int sy) {
        Rect orig = w.bounds();
        w.setBounds(orig.x, orig.y - sy, orig.w, orig.h);
        w.tick(ctx, dt);
        w.setBounds(orig);
    }

    private void renderShifted(OreWidget w, UiContext ctx, DrawList draw, double mx, double my, int sy) {
        Rect orig = w.bounds();
        w.setBounds(orig.x, orig.y - sy, orig.w, orig.h);
        w.render(ctx, draw, mx, my);
        w.setBounds(orig);
    }

    private boolean downShifted(OreWidget w, UiContext ctx, double mx, double my, int btn, int mods, int sy) {
        Rect orig = w.bounds();
        w.setBounds(orig.x, orig.y - sy, orig.w, orig.h);
        boolean r = w.mouseDown(ctx, mx, my, btn, mods);
        w.setBounds(orig);
        return r;
    }

    private boolean upShifted(OreWidget w, UiContext ctx, double mx, double my, int btn, int mods, int sy) {
        Rect orig = w.bounds();
        w.setBounds(orig.x, orig.y - sy, orig.w, orig.h);
        boolean r = w.mouseUp(ctx, mx, my, btn, mods);
        w.setBounds(orig);
        return r;
    }

    private static Rect shifted(Rect r, int sy) {
        return new Rect(r.x, r.y - sy, r.w, r.h);
    }

    @Override
    public boolean mouseDown(UiContext ctx, double mouseX, double mouseY, int button, int mods) {
        if (scrollView.mouseDown(mouseX, mouseY, button)) return true;
        if (!scrollView.viewport().contains(mouseX, mouseY)) return false;
        int sy = scrollView.scrollOffsetInt();
        if (downShifted(allOnBtn, ctx, mouseX, mouseY, button, mods, sy)) return true;
        if (downShifted(allOffBtn, ctx, mouseX, mouseY, button, mods, sy)) return true;
        if (downShifted(defaultsBtn, ctx, mouseX, mouseY, button, mods, sy)) return true;
        if (polyphoneControl != null && downShifted(polyphoneControl, ctx, mouseX, mouseY, button, mods, sy)) return true;
        for (FieldGroup g : groups) {
            for (SwitchRow r : g.rows) {
                if (downShifted(r.toggle, ctx, mouseX, mouseY, button, mods, sy)) return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseUp(UiContext ctx, double mouseX, double mouseY, int button, int mods) {
        scrollView.mouseUp();
        int sy = scrollView.scrollOffsetInt();
        boolean any = false;
        any |= upShifted(allOnBtn, ctx, mouseX, mouseY, button, mods, sy);
        any |= upShifted(allOffBtn, ctx, mouseX, mouseY, button, mods, sy);
        any |= upShifted(defaultsBtn, ctx, mouseX, mouseY, button, mods, sy);
        if (polyphoneControl != null) {
            any |= upShifted(polyphoneControl, ctx, mouseX, mouseY, button, mods, sy);
        }
        return any;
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
        return false;
    }

    @Override
    public boolean charTyped(UiContext ctx, char chr, int mods) {
        return false;
    }

    private final class FieldGroup {
        final String title;
        final List<SwitchRow> rows = new ArrayList<SwitchRow>();
        Rect cardBounds = Rect.EMPTY;

        FieldGroup(String title) {
            this.title = title;
        }

        void add(String label, String description, Function<JechConfigSnapshot, Boolean> getter, BiConsumer<JechConfigSnapshot, Boolean> setter) {
            OreSwitch sw = new OreSwitch(getter.apply(draftSupplier.get()), val -> {
                setter.accept(draftSupplier.get(), val);
                onDraftMutated.run();
            });
            rows.add(new SwitchRow(label, description, getter, sw));
        }
    }

    private static final class SwitchRow {
        final String label;
        final String description;
        final Function<JechConfigSnapshot, Boolean> getter;
        final OreSwitch toggle;
        Rect rowBounds = Rect.EMPTY;

        SwitchRow(String label, String description, Function<JechConfigSnapshot, Boolean> getter, OreSwitch toggle) {
            this.label = label;
            this.description = description;
            this.getter = getter;
            this.toggle = toggle;
        }
    }
}
