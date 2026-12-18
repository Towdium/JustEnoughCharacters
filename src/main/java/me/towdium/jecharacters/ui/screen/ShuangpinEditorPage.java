package me.towdium.jecharacters.ui.screen;

import me.towdium.jecharacters.ui.core.OreWidget;
import me.towdium.jecharacters.ui.core.Rect;
import me.towdium.jecharacters.ui.core.UiContext;
import me.towdium.jecharacters.ui.core.UiSound;
import me.towdium.jecharacters.ui.model.JechConfigSnapshot;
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
import me.towdium.jecharacters.ui.widget.OreSwitch;
import me.towdium.jecharacters.ui.widget.OreToastHost;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * Page 2: Interactive 27-Key OreUI Shuangpin Visual Keyboard & Custom Layout Editor.
 *
 * <p>Allows inspecting any built-in scheme, duplicating/creating custom schemes, visually binding
 * initials (zh/ch/sh) and all 34 Mandarin finals per keycap, choosing zero-initial rules, validating
 * completeness, and importing/exporting JSON via clipboard.</p>
 */
public final class ShuangpinEditorPage implements ConfigPage {

    private final Supplier<JechConfigSnapshot> draftSupplier;
    private final Runnable onDraftMutated;

    private final OreScrollView scrollView = new OreScrollView();
    private final List<KeycapCell> keycaps = new ArrayList<KeycapCell>();
    private final List<FinalChip> finalChips = new ArrayList<FinalChip>();
    private final List<OreButton> initialButtons = new ArrayList<OreButton>();

    private final OreButton prevSchemeBtn;
    private final OreButton nextSchemeBtn;
    private final OreButton duplicateBtn;
    private final OreButton importBtn;
    private final OreButton exportBtn;
    private final OreButton deleteBtn;
    private final OreInput schemeNameInput;
    private final OreSwitch twoLetterZeroSwitch;
    private OreSegmentedControl<ShuangpinScheme.ZeroInitialMode> zeroModeControl;

    private char selectedKey = 'v';
    private Rect area = Rect.EMPTY;
    private Rect toolbarRect = Rect.EMPTY;
    private Rect keyboardWellRect = Rect.EMPTY;
    private Rect inspectorRect = Rect.EMPTY;
    private Rect statusRect = Rect.EMPTY;

    public ShuangpinEditorPage(Supplier<JechConfigSnapshot> draftSupplier, Runnable onDraftMutated) {
        this.draftSupplier = draftSupplier;
        this.onDraftMutated = onDraftMutated;

        this.prevSchemeBtn = new OreButton("<", null).lip(OreBrick.LipSize.SM);
        this.nextSchemeBtn = new OreButton(">", null).lip(OreBrick.LipSize.SM);
        this.duplicateBtn = new OreButton("复制自定义", null).icon(SpriteId.ICON_COPY).tone(OreTheme.BrickTone.PRIMARY).lip(OreBrick.LipSize.SM);
        this.importBtn = new OreButton("导入", null).icon(SpriteId.ICON_IMPORT).lip(OreBrick.LipSize.SM);
        this.exportBtn = new OreButton("导出", null).icon(SpriteId.ICON_EXPORT).lip(OreBrick.LipSize.SM);
        this.deleteBtn = new OreButton("", null).icon(SpriteId.ICON_TRASH).tone(OreTheme.BrickTone.DANGER).lip(OreBrick.LipSize.SM);
        this.schemeNameInput = new OreInput("自定义方案名称").clearable(false).maxLength(32);
        this.twoLetterZeroSwitch = new OreSwitch(true, null);

        buildKeycaps();
        buildFinalChips();
    }

    private void buildKeycaps() {
        keycaps.clear();
        char[][] rows = {ShuangpinScheme.ROW_1, ShuangpinScheme.ROW_2, ShuangpinScheme.ROW_3};
        for (int r = 0; r < rows.length; r++) {
            for (int c = 0; c < rows[r].length; c++) {
                keycaps.add(new KeycapCell(rows[r][c], r, c));
            }
        }
    }

    private void buildFinalChips() {
        finalChips.clear();
        for (String fin : ShuangpinScheme.ALL_FINALS) {
            finalChips.add(new FinalChip(fin));
        }
    }

    @Override
    public String id() {
        return "shuangpin";
    }

    @Override
    public String title(UiContext ctx) {
        return ctx.tr("jecharacters.gui.nav.shuangpin", "双拼键位");
    }

    @Override
    public SpriteId icon() {
        return SpriteId.NAV_SHUANGPIN;
    }

    @Override
    public void onEnter(UiContext ctx) {
        initActionHandlers(ctx);
        syncEditorFromActiveScheme(ctx);
        scrollView.scrollToTop();
    }

    private void initActionHandlers(UiContext ctx) {
        prevSchemeBtn.setOnClick(() -> cycleScheme(ctx, -1));
        nextSchemeBtn.setOnClick(() -> cycleScheme(ctx, 1));
        duplicateBtn.setOnClick(() -> duplicateCurrentAsCustom(ctx));
        importBtn.setOnClick(() -> importFromClipboard(ctx));
        exportBtn.setOnClick(() -> exportToClipboard(ctx));
        deleteBtn.setOnClick(() -> deleteActiveCustom(ctx));
        deleteBtn.withTooltip("删除当前自定义双拼方案");
        importBtn.withTooltip("从剪贴板导入双拼方案 JSON");
        exportBtn.withTooltip("导出当前双拼方案 JSON 到剪贴板");

        schemeNameInput.onChange(name -> {
            ShuangpinScheme active = activeScheme();
            if (!active.builtin() && !name.trim().isEmpty()) {
                replaceCustomScheme(active.withDisplayName(name.trim()));
            }
        });

        twoLetterZeroSwitch.setOnChange(allow -> {
            ShuangpinScheme active = activeScheme();
            if (!active.builtin()) {
                replaceCustomScheme(active.withZeroInitial(active.zeroInitialMode(), active.zeroInitialKey(), allow));
            }
        });

        List<OreSegmentedControl.Option<ShuangpinScheme.ZeroInitialMode>> zeroOpts = Arrays.asList(
                new OreSegmentedControl.Option<ShuangpinScheme.ZeroInitialMode>(ShuangpinScheme.ZeroInitialMode.FIRST_LETTER, "首字母引导", null),
                new OreSegmentedControl.Option<ShuangpinScheme.ZeroInitialMode>(ShuangpinScheme.ZeroInitialMode.O_PREFIX, "O 键引导", null),
                new OreSegmentedControl.Option<ShuangpinScheme.ZeroInitialMode>(ShuangpinScheme.ZeroInitialMode.CUSTOM_KEY, "自定义键", null)
        );
        zeroModeControl = new OreSegmentedControl<ShuangpinScheme.ZeroInitialMode>(
                zeroOpts, activeScheme().zeroInitialMode(), mode -> {
            ShuangpinScheme active = activeScheme();
            if (!active.builtin()) {
                char zKey = mode == ShuangpinScheme.ZeroInitialMode.O_PREFIX ? 'o' : selectedKey;
                replaceCustomScheme(active.withZeroInitial(mode, zKey, active.allowTwoLetterZeroInitial()));
            }
        }).activeTone(OreTheme.BrickTone.ACCENT);

        initialButtons.clear();
        initialButtons.add(new OreButton("无声母", () -> assignInitialToSelectedKey(null)).lip(OreBrick.LipSize.SM));
        for (String ini : ShuangpinScheme.SPECIAL_INITIALS) {
            initialButtons.add(new OreButton(ini, () -> assignInitialToSelectedKey(ini)).lip(OreBrick.LipSize.SM));
        }
    }

    private ShuangpinScheme activeScheme() {
        return draftSupplier.get().resolveActiveShuangpin();
    }

    private void syncEditorFromActiveScheme(UiContext ctx) {
        ShuangpinScheme active = activeScheme();
        schemeNameInput.setValue(active.displayName());
        schemeNameInput.setEnabled(!active.builtin());
        deleteBtn.setEnabled(!active.builtin());
        if (zeroModeControl != null) {
            zeroModeControl.setSelectedValue(active.zeroInitialMode());
            zeroModeControl.setEnabled(!active.builtin());
        }
        twoLetterZeroSwitch.setChecked(active.allowTwoLetterZeroInitial());
        twoLetterZeroSwitch.setEnabled(!active.builtin());
    }

    private void cycleScheme(UiContext ctx, int delta) {
        JechConfigSnapshot draft = draftSupplier.get();
        List<ShuangpinScheme> all = draft.allShuangpinSchemes(ctx.configBridge().capabilities().supportsAbcPreset());
        if (all.isEmpty()) return;
        int cur = 0;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id().equals(draft.activeShuangpinId)) {
                cur = i;
                break;
            }
        }
        int next = (cur + delta + all.size()) % all.size();
        draft.activeShuangpinId = all.get(next).id();
        draft.keyboardMode = JechConfigSnapshot.KeyboardMode.SHUANGPIN;
        syncEditorFromActiveScheme(ctx);
        onDraftMutated.run();
    }

    private void duplicateCurrentAsCustom(UiContext ctx) {
        JechConfigSnapshot draft = draftSupplier.get();
        ShuangpinScheme base = activeScheme();
        int suffix = draft.customShuangpinSchemes.size() + 1;
        String newId = "custom_" + suffix;
        while (containsSchemeId(draft, newId)) {
            suffix++;
            newId = "custom_" + suffix;
        }
        ShuangpinScheme copy = base.copyAsCustom(newId, base.displayName() + " 自定义");
        draft.customShuangpinSchemes.add(copy);
        draft.activeShuangpinId = newId;
        draft.keyboardMode = JechConfigSnapshot.KeyboardMode.SHUANGPIN;
        syncEditorFromActiveScheme(ctx);
        onDraftMutated.run();
        ctx.pushToast(OreToastHost.Tone.SUCCESS, "已创建自定义双拼方案: " + copy.displayName());
    }

    private void deleteActiveCustom(UiContext ctx) {
        JechConfigSnapshot draft = draftSupplier.get();
        ShuangpinScheme active = activeScheme();
        if (active.builtin()) return;
        draft.customShuangpinSchemes.removeIf(s -> s.id().equals(active.id()));
        draft.activeShuangpinId = "flypy";
        syncEditorFromActiveScheme(ctx);
        onDraftMutated.run();
        ctx.pushToast(OreToastHost.Tone.INFO, "已删除自定义双拼方案");
    }

    private void exportToClipboard(UiContext ctx) {
        String json = activeScheme().toJson();
        ctx.host().setClipboard(json);
        ctx.pushToast(OreToastHost.Tone.SUCCESS, "双拼方案 JSON 已复制到剪贴板");
    }

    private void importFromClipboard(UiContext ctx) {
        String raw = ctx.host().getClipboard();
        try {
            ShuangpinScheme imported = ShuangpinScheme.fromJson(raw);
            JechConfigSnapshot draft = draftSupplier.get();
            String id = imported.id();
            if (id.isEmpty() || isBuiltinId(id)) {
                id = "custom_imp_" + (draft.customShuangpinSchemes.size() + 1);
            }
            ShuangpinScheme normalized = imported.copyAsCustom(id, imported.displayName());
            draft.customShuangpinSchemes.removeIf(s -> s.id().equals(normalized.id()));
            draft.customShuangpinSchemes.add(normalized);
            draft.activeShuangpinId = normalized.id();
            draft.keyboardMode = JechConfigSnapshot.KeyboardMode.SHUANGPIN;
            syncEditorFromActiveScheme(ctx);
            onDraftMutated.run();
            ctx.pushToast(OreToastHost.Tone.SUCCESS, "已导入双拼方案: " + normalized.displayName());
        } catch (Exception e) {
            ctx.playSound(UiSound.ERROR);
            ctx.pushToast(OreToastHost.Tone.DANGER, "剪贴板不是有效的双拼 JSON");
        }
    }

    private static boolean isBuiltinId(String id) {
        for (ShuangpinScheme b : ShuangpinScheme.builtinSchemes()) {
            if (b.id().equalsIgnoreCase(id)) return true;
        }
        return false;
    }

    private static boolean containsSchemeId(JechConfigSnapshot draft, String id) {
        for (ShuangpinScheme s : draft.customShuangpinSchemes) {
            if (s.id().equals(id)) return true;
        }
        return false;
    }

    private void replaceCustomScheme(ShuangpinScheme updated) {
        JechConfigSnapshot draft = draftSupplier.get();
        for (int i = 0; i < draft.customShuangpinSchemes.size(); i++) {
            if (draft.customShuangpinSchemes.get(i).id().equals(updated.id())) {
                draft.customShuangpinSchemes.set(i, updated);
                onDraftMutated.run();
                return;
            }
        }
    }

    private void assignInitialToSelectedKey(String initial) {
        ShuangpinScheme active = activeScheme();
        if (active.builtin()) return;
        // Clear any existing initial bound to selectedKey
        String existing = active.initialForKey(selectedKey);
        ShuangpinScheme updated = active;
        if (!existing.isEmpty()) {
            updated = updated.withInitialKey(existing, null);
        }
        if (initial != null) {
            updated = updated.withInitialKey(initial, selectedKey);
        }
        replaceCustomScheme(updated);
    }

    private void toggleFinalOnSelectedKey(UiContext ctx, String fin) {
        ShuangpinScheme active = activeScheme();
        if (active.builtin()) {
            ctx.pushToast(OreToastHost.Tone.INFO, "内置预设为只读，请先点击“复制自定义”再编辑");
            return;
        }
        Character cur = active.finals().get(fin);
        ShuangpinScheme updated;
        if (cur != null && cur == selectedKey) {
            updated = active.withFinalKey(fin, null);
        } else {
            updated = active.withFinalKey(fin, selectedKey);
        }
        replaceCustomScheme(updated);
        ctx.playSound(UiSound.CLICK);
    }

    @Override
    public void layout(UiContext ctx, Rect contentArea) {
        this.area = contentArea;
        if (zeroModeControl == null) {
            initActionHandlers(ctx);
        }
        int cw = contentArea.w - OreScrollView.SCROLLBAR_WIDTH - 4;
        int x = contentArea.x + 1;
        int y = contentArea.y + 2;

        // 1. Toolbar (20px tall with clear 3px OreBrick base)
        toolbarRect = new Rect(x, y, cw, 22);
        prevSchemeBtn.setBounds(x, y, 20, 20);
        nextSchemeBtn.setBounds(x + Math.min(168, Math.max(96, cw - 230)), y, 20, 20);

        int rightX = x + cw;
        deleteBtn.setBounds(rightX - 22, y, 22, 20);
        exportBtn.setBounds(rightX - 22 - 48, y, 46, 20);
        importBtn.setBounds(rightX - 22 - 48 - 48, y, 46, 20);
        duplicateBtn.setBounds(rightX - 22 - 48 - 48 - 82, y, 80, 20);
        y += 26;

        // 2. Interactive 27-Key Visual Keyboard Well
        int keyGap = 2;
        int keyH = 29;
        int kbPad = 5;
        int kbInnerW = cw - kbPad * 2;
        int keyW = Math.max(20, (kbInnerW - keyGap * 9) / 10);
        int kbH = kbPad * 2 + keyH * 3 + keyGap * 2;
        keyboardWellRect = new Rect(x, y, cw, kbH);

        for (KeycapCell cell : keycaps) {
            int rowCols = cell.row == 2 ? 7 : 10;
            int rowW = rowCols * keyW + (rowCols - 1) * keyGap;
            int rowOffsetX = (kbInnerW - rowW) / 2;
            int kx = x + kbPad + rowOffsetX + cell.col * (keyW + keyGap);
            int ky = y + kbPad + cell.row * (keyH + keyGap);
            cell.baseBounds = new Rect(kx, ky, keyW, keyH);
        }
        y += kbH + 6;

        // 3. Validation status strip
        statusRect = new Rect(x, y, cw, 18);
        y += 23;

        // 4. Key Inspector & Custom Scheme Properties
        int inspectorTop = y;
        int iy = inspectorTop + 6;
        int ix = x + 6;
        int iw = cw - 12;

        // Row A: scheme name + zero-initial mode + two-letter switch
        int nameW = Math.min(140, iw / 3);
        schemeNameInput.setBounds(ix, iy + 11, nameW, 20);
        int zeroX = ix + nameW + 6;
        int zeroW = Math.max(110, iw - nameW - 6 - 52);
        zeroModeControl.setBounds(zeroX, iy + 10, zeroW, 22);
        twoLetterZeroSwitch.setBounds(ix + iw - OreSwitch.DEFAULT_WIDTH, iy + 14, OreSwitch.DEFAULT_WIDTH, OreSwitch.DEFAULT_HEIGHT);
        iy += 38;

        // Row B: selected keycap initial binding
        int iniBtnW = 48;
        for (int i = 0; i < initialButtons.size(); i++) {
            initialButtons.get(i).setBounds(ix + 82 + i * (iniBtnW + 3), iy, iniBtnW, 20);
        }
        iy += 26;

        // Row C: Finals assignment grid (all 34 finals with real 3D OreBrick bases)
        int chipW = 46;
        int chipH = 20;
        int chipGap = 3;
        int cols = Math.max(5, (iw + chipGap) / (chipW + chipGap));
        int actualChipW = (iw - chipGap * (cols - 1)) / cols;
        for (int i = 0; i < finalChips.size(); i++) {
            int col = i % cols;
            int row = i / cols;
            finalChips.get(i).baseBounds = new Rect(
                    ix + col * (actualChipW + chipGap),
                    iy + 12 + row * (chipH + chipGap),
                    actualChipW,
                    chipH
            );
        }
        int chipRows = (finalChips.size() + cols - 1) / cols;
        iy += 12 + chipRows * (chipH + chipGap) + 6;

        inspectorRect = new Rect(x, inspectorTop, cw, iy - inspectorTop);
        y = iy + 4;

        scrollView.setViewport(contentArea, Math.max(contentArea.h, y - contentArea.y));
    }

    @Override
    public void tick(UiContext ctx, float dtSeconds) {
        scrollView.tick(dtSeconds, ctx.reducedMotion());
        syncEditorFromActiveScheme(ctx);
        int sy = scrollView.scrollOffsetInt();

        tickShifted(prevSchemeBtn, ctx, dtSeconds, sy);
        tickShifted(nextSchemeBtn, ctx, dtSeconds, sy);
        tickShifted(duplicateBtn, ctx, dtSeconds, sy);
        tickShifted(importBtn, ctx, dtSeconds, sy);
        tickShifted(exportBtn, ctx, dtSeconds, sy);
        tickShifted(deleteBtn, ctx, dtSeconds, sy);
        tickShifted(schemeNameInput, ctx, dtSeconds, sy);
        tickShifted(zeroModeControl, ctx, dtSeconds, sy);
        tickShifted(twoLetterZeroSwitch, ctx, dtSeconds, sy);

        ShuangpinScheme active = activeScheme();
        String boundIni = active.initialForKey(selectedKey);
        for (int i = 0; i < initialButtons.size(); i++) {
            OreButton b = initialButtons.get(i);
            b.setEnabled(!active.builtin());
            boolean isSel = (i == 0 && boundIni.isEmpty()) || (i > 0 && ShuangpinScheme.SPECIAL_INITIALS.get(i - 1).equals(boundIni));
            b.selected(isSel).tone(isSel ? OreTheme.BrickTone.GOLD : OreTheme.BrickTone.NEUTRAL).depressedWhenSelected(false);
            tickShifted(b, ctx, dtSeconds, sy);
        }

        for (KeycapCell cell : keycaps) {
            Rect r = shifted(cell.baseBounds, sy);
            boolean hov = scrollView.viewport().contains(ctx.mouseX(), ctx.mouseY()) && r.contains(ctx.mouseX(), ctx.mouseY());
            boolean sel = cell.key == selectedKey;
            cell.hover = OreMotion.approach(cell.hover, hov ? 1f : 0f, dtSeconds, 20f, ctx.reducedMotion());
            cell.press = OreMotion.approach(cell.press, 0f, dtSeconds, 24f, ctx.reducedMotion());
        }
    }

    private void tickShifted(OreWidget w, UiContext ctx, float dt, int sy) {
        Rect orig = w.bounds();
        w.setBounds(orig.x, orig.y - sy, orig.w, orig.h);
        w.tick(ctx, dt);
        w.setBounds(orig);
    }

    @Override
    public void render(UiContext ctx, DrawList draw, double mouseX, double mouseY) {
        OreTheme t = ctx.theme();
        ShuangpinScheme active = activeScheme();
        int sy = scrollView.scrollOffsetInt();

        draw.pushScissor(scrollView.viewport());

        // 1. Toolbar
        renderShifted(prevSchemeBtn, ctx, draw, mouseX, mouseY, sy);
        renderShifted(nextSchemeBtn, ctx, draw, mouseX, mouseY, sy);

        int labelX = prevSchemeBtn.bounds().right() + 3;
        int labelW = Math.max(20, nextSchemeBtn.bounds().x - labelX - 3);
        Rect schemeBadge = new Rect(labelX, toolbarRect.y - sy, labelW, 20);
        OreSurface.draw(draw, t, schemeBadge, OreSurface.Variant.WELL);
        String badgeText = (active.builtin() ? "" : "* ") + active.displayName();
        draw.drawCenteredText(draw.font().trimToWidth(badgeText, labelW - 8), schemeBadge.x, schemeBadge.y, schemeBadge.w, schemeBadge.h, t.ink, false);

        renderShifted(duplicateBtn, ctx, draw, mouseX, mouseY, sy);
        renderShifted(importBtn, ctx, draw, mouseX, mouseY, sy);
        renderShifted(exportBtn, ctx, draw, mouseX, mouseY, sy);
        renderShifted(deleteBtn, ctx, draw, mouseX, mouseY, sy);

        // 2. 27-Key Visual Keyboard
        OreSurface.draw(draw, t, shifted(keyboardWellRect, sy), OreSurface.Variant.WELL);
        for (KeycapCell cell : keycaps) {
            Rect r = shifted(cell.baseBounds, sy);
            boolean sel = cell.key == selectedKey;
            String ini = active.initialForKey(cell.key);
            List<String> fins = active.finalsForKey(cell.key);

            OreTheme.BrickTone tone;
            if (sel) {
                tone = OreTheme.BrickTone.PRIMARY;
            } else if (!ini.isEmpty()) {
                tone = OreTheme.BrickTone.ACCENT;
            } else {
                tone = OreTheme.BrickTone.NEUTRAL;
            }

            Rect cap = OreBrick.draw(
                    draw, t, r, tone, OreBrick.LipSize.SM,
                    cell.hover, cell.press, sel, false,
                    sel, t.tabIndicator, false, 0
            );
            OreBrickPalette pal = t.palette(tone);
            String keyLabel = String.valueOf(cell.key).toUpperCase(Locale.ROOT);
            draw.drawText(keyLabel, cap.x + 3, cap.y + 2, pal.text, pal.textShadow);

            if (!ini.isEmpty()) {
                int iniW = draw.font().measureWidth(ini);
                int iniCol = sel ? t.brickGold.rim : t.brickGold.faceHover;
                draw.drawText(ini, cap.right() - iniW - 2, cap.y + 2, iniCol, false);
            }

            if (!fins.isEmpty()) {
                String finSummary = joinFinalsCompact(fins);
                String trimmed = draw.font().trimToWidth(finSummary, cap.w - 4);
                int finCol = sel ? pal.text : t.inkSecondary;
                draw.drawText(trimmed, cap.x + 2, cap.bottom() - draw.font().lineHeight() - (sel ? 3 : 2), finCol, false);
            }

            if (r.contains(mouseX, mouseY) && scrollView.viewport().contains(mouseX, mouseY)) {
                String tip = "键位 [" + keyLabel + "]"
                        + (ini.isEmpty() ? "" : (" · 声母: " + ini))
                        + (fins.isEmpty() ? " · 无韵母" : (" · 韵母: " + String.join(", ", fins)));
                ctx.requestTooltip(tip, (int) mouseX, (int) mouseY);
            }
        }

        // 3. Validation Status Bar
        Rect sr = shifted(statusRect, sy);
        ShuangpinScheme.ValidationReport report = active.validate();
        OreSurface.draw(draw, t, sr, OreSurface.Variant.CARD);
        if (report.isComplete()) {
            draw.drawSpriteNative(SpriteId.ICON_CHECK.forSurface(t.isDark()), sr.x + 5, sr.y + 4, 0xFFFFFFFF);
            String okMsg = active.builtin()
                    ? "方案完整 (内置只读预设 — 点击右上角“复制自定义”即可编辑)"
                    : "自定义方案校验通过：全部 3 个翘舌声母与 34 个韵母已覆盖";
            draw.drawTrimmedText(okMsg, sr.x + 19, sr.y + 5, sr.w - 24, t.success, false);
        } else {
            draw.drawSpriteNative(SpriteId.ICON_WARNING.forSurface(t.isDark()), sr.x + 5, sr.y + 4, 0xFFFFFFFF);
            StringBuilder warn = new StringBuilder("映射未覆盖: ");
            if (!report.missingInitials().isEmpty()) {
                warn.append("声母[").append(String.join(",", report.missingInitials())).append("] ");
            }
            if (!report.missingFinals().isEmpty()) {
                warn.append("韵母[").append(String.join(",", report.missingFinals())).append("]");
            }
            draw.drawTrimmedText(warn.toString(), sr.x + 19, sr.y + 5, sr.w - 24, t.warning, false);
        }

        // 4. Key Inspector Panel
        Rect ir = shifted(inspectorRect, sy);
        OreSurface.draw(draw, t, ir, OreSurface.Variant.ELEVATED);
        int ix = ir.x + 6;
        draw.drawText("方案名称", ix, ir.y + 6, t.muted, false);
        draw.drawText("零声母规则", zeroModeControl.bounds().x, ir.y + 6, t.muted, false);
        draw.drawText("双字母", twoLetterZeroSwitch.bounds().x - 6, ir.y + 6, t.muted, false);

        renderShifted(schemeNameInput, ctx, draw, mouseX, mouseY, sy);
        renderShifted(zeroModeControl, ctx, draw, mouseX, mouseY, sy);
        renderShifted(twoLetterZeroSwitch, ctx, draw, mouseX, mouseY, sy);

        String selTitle = "当前键 [" + String.valueOf(selectedKey).toUpperCase(Locale.ROOT) + "] 声母:";
        draw.drawText(selTitle, ix, ir.y + 49, t.ink, false);
        for (OreButton b : initialButtons) {
            renderShifted(b, ctx, draw, mouseX, mouseY, sy);
        }

        draw.drawText("点击韵母分配或取消绑定到 [" + String.valueOf(selectedKey).toUpperCase(Locale.ROOT) + "] 键:", ix, ir.y + 72, t.ink, false);
        for (FinalChip chip : finalChips) {
            Rect cr = shifted(chip.baseBounds, sy);
            if (cr.bottom() < scrollView.viewport().y || cr.y > scrollView.viewport().bottom()) {
                continue;
            }
            Character owner = active.finals().get(chip.fin);
            boolean onThisKey = owner != null && owner == selectedKey;
            boolean unmapped = owner == null;
            OreTheme.BrickTone tone = onThisKey
                    ? OreTheme.BrickTone.PRIMARY
                    : (unmapped ? OreTheme.BrickTone.GOLD : OreTheme.BrickTone.NEUTRAL);
            boolean hov = scrollView.viewport().contains(mouseX, mouseY) && cr.contains(mouseX, mouseY);
            Rect cap = OreBrick.draw(
                    draw, t, cr, tone, OreBrick.LipSize.SM,
                    hov ? 1f : 0f, 0f, onThisKey, active.builtin() && !onThisKey,
                    onThisKey, t.tabIndicator, false, 0
            );
            String text = onThisKey ? chip.fin : (owner == null ? chip.fin + ":?" : chip.fin + ":" + owner);
            OreBrickPalette pal = t.palette(tone);
            draw.drawCenteredText(text, cap.x, cap.y + (onThisKey ? -1 : 0), cap.w, cap.h, onThisKey || unmapped ? pal.text : t.muted, onThisKey);
        }

        draw.popScissor();
        scrollView.renderScrollbar(ctx, draw, mouseX, mouseY);
    }

    private static String joinFinalsCompact(List<String> fins) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < fins.size(); i++) {
            String f = fins.get(i);
            if (f.length() == 1 && fins.size() > 1) {
                continue; // omit single-vowel identity when compound finals exist on same key
            }
            if (sb.length() > 0) sb.append('/');
            sb.append(f);
        }
        if (sb.length() == 0 && !fins.isEmpty()) {
            return fins.get(0);
        }
        return sb.toString();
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
        boolean res = w.mouseDown(ctx, mx, my, btn, mods);
        w.setBounds(orig);
        return res;
    }

    private boolean upShifted(OreWidget w, UiContext ctx, double mx, double my, int btn, int mods, int sy) {
        Rect orig = w.bounds();
        w.setBounds(orig.x, orig.y - sy, orig.w, orig.h);
        boolean res = w.mouseUp(ctx, mx, my, btn, mods);
        w.setBounds(orig);
        return res;
    }

    private static Rect shifted(Rect r, int sy) {
        return new Rect(r.x, r.y - sy, r.w, r.h);
    }

    @Override
    public boolean mouseDown(UiContext ctx, double mouseX, double mouseY, int button, int mods) {
        if (scrollView.mouseDown(mouseX, mouseY, button)) {
            return true;
        }
        if (!scrollView.viewport().contains(mouseX, mouseY)) {
            return false;
        }
        int sy = scrollView.scrollOffsetInt();
        if (downShifted(prevSchemeBtn, ctx, mouseX, mouseY, button, mods, sy)) return true;
        if (downShifted(nextSchemeBtn, ctx, mouseX, mouseY, button, mods, sy)) return true;
        if (downShifted(duplicateBtn, ctx, mouseX, mouseY, button, mods, sy)) return true;
        if (downShifted(importBtn, ctx, mouseX, mouseY, button, mods, sy)) return true;
        if (downShifted(exportBtn, ctx, mouseX, mouseY, button, mods, sy)) return true;
        if (downShifted(deleteBtn, ctx, mouseX, mouseY, button, mods, sy)) return true;
        if (downShifted(schemeNameInput, ctx, mouseX, mouseY, button, mods, sy)) return true;
        if (downShifted(zeroModeControl, ctx, mouseX, mouseY, button, mods, sy)) return true;
        if (downShifted(twoLetterZeroSwitch, ctx, mouseX, mouseY, button, mods, sy)) return true;

        for (OreButton b : initialButtons) {
            if (downShifted(b, ctx, mouseX, mouseY, button, mods, sy)) return true;
        }

        if (button == 0) {
            for (KeycapCell cell : keycaps) {
                if (shifted(cell.baseBounds, sy).contains(mouseX, mouseY)) {
                    selectedKey = cell.key;
                    ctx.playSound(UiSound.CLICK);
                    return true;
                }
            }
            for (FinalChip chip : finalChips) {
                if (shifted(chip.baseBounds, sy).contains(mouseX, mouseY)) {
                    toggleFinalOnSelectedKey(ctx, chip.fin);
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean mouseUp(UiContext ctx, double mouseX, double mouseY, int button, int mods) {
        scrollView.mouseUp();
        int sy = scrollView.scrollOffsetInt();
        boolean any = false;
        any |= upShifted(prevSchemeBtn, ctx, mouseX, mouseY, button, mods, sy);
        any |= upShifted(nextSchemeBtn, ctx, mouseX, mouseY, button, mods, sy);
        any |= upShifted(duplicateBtn, ctx, mouseX, mouseY, button, mods, sy);
        any |= upShifted(importBtn, ctx, mouseX, mouseY, button, mods, sy);
        any |= upShifted(exportBtn, ctx, mouseX, mouseY, button, mods, sy);
        any |= upShifted(deleteBtn, ctx, mouseX, mouseY, button, mods, sy);
        if (zeroModeControl != null) {
            any |= upShifted(zeroModeControl, ctx, mouseX, mouseY, button, mods, sy);
        }
        for (OreButton b : initialButtons) {
            any |= upShifted(b, ctx, mouseX, mouseY, button, mods, sy);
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
        return schemeNameInput.keyDown(ctx, keyCode, mods);
    }

    @Override
    public boolean charTyped(UiContext ctx, char chr, int mods) {
        return schemeNameInput.charTyped(ctx, chr, mods);
    }

    private static final class KeycapCell {
        final char key;
        final int row;
        final int col;
        Rect baseBounds = Rect.EMPTY;
        float hover = 0f;
        float press = 0f;

        KeycapCell(char key, int row, int col) {
            this.key = key;
            this.row = row;
            this.col = col;
        }
    }

    private static final class FinalChip {
        final String fin;
        Rect baseBounds = Rect.EMPTY;

        FinalChip(String fin) {
            this.fin = fin;
        }
    }
}
