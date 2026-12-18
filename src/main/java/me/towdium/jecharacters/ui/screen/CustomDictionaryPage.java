package me.towdium.jecharacters.ui.screen;

import me.towdium.jecharacters.ui.core.Rect;
import me.towdium.jecharacters.ui.core.UiContext;
import me.towdium.jecharacters.ui.core.UiSound;
import me.towdium.jecharacters.ui.model.DictCodec;
import me.towdium.jecharacters.ui.model.DictEntry;
import me.towdium.jecharacters.ui.model.JechConfigSnapshot;
import me.towdium.jecharacters.ui.model.PhraseEntry;
import me.towdium.jecharacters.ui.render.DrawList;
import me.towdium.jecharacters.ui.render.SpriteId;
import me.towdium.jecharacters.ui.theme.OreMotion;
import me.towdium.jecharacters.ui.theme.OreTheme;
import me.towdium.jecharacters.ui.widget.OreBrick;
import me.towdium.jecharacters.ui.widget.OreButton;
import me.towdium.jecharacters.ui.widget.OreInput;
import me.towdium.jecharacters.ui.widget.OreModal;
import me.towdium.jecharacters.ui.widget.OreScrollView;
import me.towdium.jecharacters.ui.widget.OreSegmentedControl;
import me.towdium.jecharacters.ui.widget.OreSurface;
import me.towdium.jecharacters.ui.widget.OreToastHost;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * Page 3: Unified Custom Dictionary Manager supporting BOTH single-character overrides
 * ({@code DictionaryOverlay}) and multi-character phrase / polyphone word entries ({@code PolyphoneTable}).
 */
public final class CustomDictionaryPage implements ConfigPage {

    private enum DictTab {
        SINGLE_CHAR,
        PHRASE
    }

    private static final int ROW_HEIGHT = 20;

    private final Supplier<JechConfigSnapshot> draftSupplier;
    private final Runnable onDraftMutated;

    private DictTab activeTab = DictTab.SINGLE_CHAR;
    private OreSegmentedControl<DictTab> tabControl;
    private final OreInput searchInput;
    private final OreButton addBtn;
    private final OreButton importBtn;
    private final OreButton exportBtn;
    private final OreScrollView tableScroll = new OreScrollView();

    private Rect area = Rect.EMPTY;
    private Rect tableHeaderRect = Rect.EMPTY;
    private Rect tableBodyRect = Rect.EMPTY;
    private int selectedIndex = -1;

    public CustomDictionaryPage(Supplier<JechConfigSnapshot> draftSupplier, Runnable onDraftMutated) {
        this.draftSupplier = draftSupplier;
        this.onDraftMutated = onDraftMutated;
        this.searchInput = new OreInput("按汉字、词组或拼音筛选...").leadingIcon(SpriteId.ICON_SEARCH);
        this.addBtn = new OreButton("添加词条", null).icon(SpriteId.ICON_PLUS).tone(OreTheme.BrickTone.PRIMARY).lip(OreBrick.LipSize.SM);
        this.importBtn = new OreButton("导入", null).icon(SpriteId.ICON_IMPORT).lip(OreBrick.LipSize.SM);
        this.exportBtn = new OreButton("导出", null).icon(SpriteId.ICON_EXPORT).lip(OreBrick.LipSize.SM);
    }

    @Override
    public String id() {
        return "dictionary";
    }

    @Override
    public String title(UiContext ctx) {
        return ctx.tr("jecharacters.gui.nav.dictionary", "自定义词典");
    }

    @Override
    public SpriteId icon() {
        return SpriteId.NAV_DICTIONARY;
    }

    @Override
    public void onEnter(UiContext ctx) {
        initControls(ctx);
        selectedIndex = -1;
        tableScroll.scrollToTop();
    }

    private void initControls(UiContext ctx) {
        if (tabControl == null) {
            List<OreSegmentedControl.Option<DictTab>> opts = Arrays.asList(
                    new OreSegmentedControl.Option<DictTab>(DictTab.SINGLE_CHAR, "单字读音 (Char Overlay)", "为生僻字或自定义汉字指定/追加拼音读音"),
                    new OreSegmentedControl.Option<DictTab>(DictTab.PHRASE, "多字词组 (Polyphone)", "为多字词组指定精确分词读音（如 重庆 -> chong2 qing4）")
            );
            tabControl = new OreSegmentedControl<DictTab>(opts, activeTab, tab -> {
                activeTab = tab;
                selectedIndex = -1;
                tableScroll.scrollToTop();
                if (!area.isEmpty()) {
                    layout(ctx, area);
                }
            });
        }
        addBtn.setOnClick(() -> openEntryModal(ctx, null, null));
        importBtn.setOnClick(() -> importFromClipboard(ctx));
        exportBtn.setOnClick(() -> exportToClipboard(ctx));
        importBtn.withTooltip("从剪贴板批量导入 TSV（每行: 汉字/词组<Tab>读音...）");
        exportBtn.withTooltip("导出当前自定义词条为 TSV 到剪贴板");
    }

    private List<RowView> filteredRows() {
        String q = searchInput.value().trim().toLowerCase(Locale.ROOT);
        JechConfigSnapshot draft = draftSupplier.get();
        List<RowView> rows = new ArrayList<RowView>();
        if (activeTab == DictTab.SINGLE_CHAR) {
            for (DictEntry e : draft.charEntries) {
                if (q.isEmpty()
                        || e.character().toLowerCase(Locale.ROOT).contains(q)
                        || e.readingsJoined().toLowerCase(Locale.ROOT).contains(q)) {
                    rows.add(new RowView(e.character(), e.readingsJoined(), e.builtin(), e, null));
                }
            }
        } else {
            for (PhraseEntry e : draft.phraseEntries) {
                if (q.isEmpty()
                        || e.phrase().toLowerCase(Locale.ROOT).contains(q)
                        || e.readingsJoined().toLowerCase(Locale.ROOT).contains(q)) {
                    rows.add(new RowView(e.phrase(), e.readingsJoined(), e.builtin(), null, e));
                }
            }
        }
        return rows;
    }

    private void importFromClipboard(UiContext ctx) {
        String clip = ctx.host().getClipboard();
        if (clip == null || clip.trim().isEmpty()) {
            ctx.playSound(UiSound.ERROR);
            ctx.pushToast(OreToastHost.Tone.WARNING, "剪贴板为空，请先复制 TSV 词典内容");
            return;
        }
        JechConfigSnapshot draft = draftSupplier.get();
        int count = 0;
        if (activeTab == DictTab.SINGLE_CHAR) {
            List<DictEntry> parsed = DictCodec.parseCharTsv(clip);
            for (DictEntry entry : parsed) {
                upsertCharEntry(draft, entry);
                count++;
            }
        } else {
            List<PhraseEntry> parsed = DictCodec.parsePhraseTsv(clip);
            for (PhraseEntry entry : parsed) {
                upsertPhraseEntry(draft, entry);
                count++;
            }
        }
        if (count > 0) {
            onDraftMutated.run();
            ctx.playSound(UiSound.SAVE);
            ctx.pushToast(OreToastHost.Tone.SUCCESS, "已导入 " + count + " 条" + (activeTab == DictTab.SINGLE_CHAR ? "单字" : "词组") + "词条");
        } else {
            ctx.playSound(UiSound.ERROR);
            ctx.pushToast(OreToastHost.Tone.DANGER, "未解析到有效 TSV 行（词组读音数须与字数一致）");
        }
    }

    private void exportToClipboard(UiContext ctx) {
        JechConfigSnapshot draft = draftSupplier.get();
        String tsv = activeTab == DictTab.SINGLE_CHAR
                ? DictCodec.serializeCharTsv(draft.charEntries)
                : DictCodec.serializePhraseTsv(draft.phraseEntries);
        ctx.host().setClipboard(tsv);
        ctx.pushToast(OreToastHost.Tone.SUCCESS, "自定义词典 TSV 已复制到剪贴板");
    }

    private void upsertCharEntry(JechConfigSnapshot draft, DictEntry entry) {
        for (int i = 0; i < draft.charEntries.size(); i++) {
            if (draft.charEntries.get(i).character().equals(entry.character())) {
                draft.charEntries.set(i, entry);
                return;
            }
        }
        draft.charEntries.add(0, entry);
    }

    private void upsertPhraseEntry(JechConfigSnapshot draft, PhraseEntry entry) {
        for (int i = 0; i < draft.phraseEntries.size(); i++) {
            if (draft.phraseEntries.get(i).phrase().equals(entry.phrase())) {
                draft.phraseEntries.set(i, entry);
                return;
            }
        }
        draft.phraseEntries.add(0, entry);
    }

    private void openEntryModal(UiContext ctx, @Nullable DictEntry editChar, @Nullable PhraseEntry editPhrase) {
        boolean isPhrase = activeTab == DictTab.PHRASE;
        String modalTitle = isPhrase
                ? (editPhrase == null ? "添加多字词组读音" : "编辑多字词组读音")
                : (editChar == null ? "添加单字读音" : "编辑/覆盖单字读音");

        ctx.openModal(new EntryEditModal(modalTitle, isPhrase, editChar, editPhrase));
    }

    @Override
    public void layout(UiContext ctx, Rect contentArea) {
        this.area = contentArea;
        if (tabControl == null) {
            initControls(ctx);
        }
        int x = contentArea.x + 1;
        int w = contentArea.w - 2;
        int y = contentArea.y + 2;

        tabControl.setBounds(x, y, w, 20);
        y += 34;

        int right = x + w;
        exportBtn.setBounds(right - 46, y, 46, 18);
        importBtn.setBounds(right - 46 - 49, y, 46, 18);
        addBtn.setBounds(right - 46 - 49 - 68, y, 65, 18);
        int searchW = Math.max(80, addBtn.bounds().x - x - 5);
        searchInput.setBounds(x, y, searchW, 18);
        y += 23;

        tableHeaderRect = new Rect(x, y, w, 18);
        y += 18;
        int bodyH = Math.max(60, contentArea.bottom() - y - 2);
        tableBodyRect = new Rect(x, y, w, bodyH);

        List<RowView> rows = filteredRows();
        tableScroll.setViewport(tableBodyRect.inset(1), Math.max(bodyH - 2, rows.size() * ROW_HEIGHT));
    }

    @Override
    public void tick(UiContext ctx, float dtSeconds) {
        if (tabControl != null) {
            tabControl.tick(ctx, dtSeconds);
        }
        searchInput.tick(ctx, dtSeconds);
        addBtn.tick(ctx, dtSeconds);
        importBtn.tick(ctx, dtSeconds);
        exportBtn.tick(ctx, dtSeconds);
        List<RowView> rows = filteredRows();
        tableScroll.setViewport(tableBodyRect.inset(2), Math.max(tableBodyRect.h - 4, rows.size() * ROW_HEIGHT));
        tableScroll.tick(dtSeconds, ctx.reducedMotion());
    }

    @Override
    public void render(UiContext ctx, DrawList draw, double mouseX, double mouseY) {
        OreTheme t = ctx.theme();
        tabControl.render(ctx, draw, mouseX, mouseY);
        String desc = tabControl.selectedDescription();
        if (desc != null) {
            draw.drawTrimmedText(desc, area.x + 1, area.y + 24, area.w - 2, t.muted, false);
        }

        searchInput.render(ctx, draw, mouseX, mouseY);
        addBtn.render(ctx, draw, mouseX, mouseY);
        importBtn.render(ctx, draw, mouseX, mouseY);
        exportBtn.render(ctx, draw, mouseX, mouseY);

        // Table Header
        draw.fillRect(tableHeaderRect, t.bgHeader);
        draw.drawBorder(tableHeaderRect.x, tableHeaderRect.y, tableHeaderRect.w, tableHeaderRect.h, 1f, t.outerFrame);
        int colKeyW = Math.max(66, Math.min(110, tableHeaderRect.w / 4));
        int colActionW = 74;
        int colSourceW = 52;
        int colReadX = tableHeaderRect.x + colKeyW + 6;
        int colSourceX = tableHeaderRect.right() - colActionW - colSourceW;
        int colActionX = tableHeaderRect.right() - colActionW;

        int hdrY = tableHeaderRect.y + (tableHeaderRect.h - draw.font().lineHeight()) / 2;
        draw.drawText(activeTab == DictTab.SINGLE_CHAR ? "汉字" : "词组", tableHeaderRect.x + 10, hdrY, t.ink, false);
        draw.drawText("拼音读音", colReadX, hdrY, t.ink, false);
        draw.drawText("来源", colSourceX, hdrY, t.ink, false);
        draw.drawText("操作", colActionX + 12, hdrY, t.ink, false);

        // Table Body Well
        OreSurface.draw(draw, t, tableBodyRect, OreSurface.Variant.WELL);
        List<RowView> rows = filteredRows();
        Rect clip = tableScroll.viewport();
        draw.pushScissor(clip);
        if (rows.isEmpty()) {
            String emptyText = activeTab == DictTab.SINGLE_CHAR
                    ? "暂无匹配的单字词条 — 点击“添加词条”自定义生僻字读音"
                    : "暂无多字词组 — 点击“添加词条”为多音词指定读音（如 重庆 -> chong2 qing4）";
            draw.drawCenteredText(draw.font().trimToWidth(emptyText, clip.w - 16), clip.x, clip.y, clip.w, Math.min(60, clip.h), t.muted, false);
        } else {
            int sy = tableScroll.scrollOffsetInt();
            int rowW = tableScroll.contentWidth();
            for (int i = 0; i < rows.size(); i++) {
                int ry = clip.y + i * ROW_HEIGHT - sy;
                if (ry + ROW_HEIGHT < clip.y || ry > clip.bottom()) {
                    continue;
                }
                RowView row = rows.get(i);
                Rect rowRect = new Rect(clip.x, ry, rowW, ROW_HEIGHT);
                boolean selected = i == selectedIndex;
                boolean hovered = clip.contains(mouseX, mouseY) && rowRect.contains(mouseX, mouseY);
                int rowBg = selected
                        ? OreMotion.lerpArgb(t.bgElevated, t.accent, t.isDark() ? 0.16f : 0.12f)
                        : (hovered ? t.slotBgHover : (i % 2 == 0 ? t.bgPanel : t.bgInset));
                draw.fillRect(rowRect, rowBg);
                draw.fillRect(rowRect.x, rowRect.bottom() - 1, rowRect.w, 1f, t.ruleColor);

                // Selected row highlight: clean 3px left vertical accent rail + subtle top/bottom accent edge
                if (selected) {
                    draw.fillRect(rowRect.x, rowRect.y, 3f, rowRect.h - 1, t.accent);
                    int edge = OreMotion.withAlpha(t.accent, 0.55f);
                    draw.fillRect(rowRect.x + 3, rowRect.y, rowRect.w - 3, 1f, edge);
                    draw.fillRect(rowRect.x, rowRect.bottom() - 1, rowRect.w, 1f, edge);
                }

                int textY = ry + (ROW_HEIGHT - draw.font().lineHeight()) / 2;
                draw.drawTrimmedText(row.key, rowRect.x + 10, textY, colKeyW - 10, t.ink, false);
                draw.drawTrimmedText(row.readings, colReadX, textY, Math.max(20, colSourceX - colReadX - 8), t.inkSecondary, false);

                // Source badge
                String srcLabel = row.builtin ? "内置" : "自定义";
                int srcCol = row.builtin ? t.muted : t.success;
                draw.drawText(srcLabel, colSourceX, textY, srcCol, false);

                // Action mini icon buttons (Edit / Delete) with 1:1 native 10x10 icons
                Rect editR = rowEditRect(rowRect);
                Rect delR = rowDeleteRect(rowRect);
                boolean editHov = clip.contains(mouseX, mouseY) && editR.contains(mouseX, mouseY);
                draw.fillRect(editR, editHov ? t.brickAccent.faceHover : t.brickNeutral.face);
                draw.drawBorder(editR.x, editR.y, editR.w, editR.h, 1f, editHov ? t.contourWhite : t.ctrlBorder);
                draw.drawSpriteNativeCentered(SpriteId.ICON_EDIT.forSurface(t.isDark() || editHov), editR, 0xFFFFFFFF);

                if (row.builtin) {
                    draw.drawSpriteNativeCentered(SpriteId.ICON_LOCK.forSurface(t.isDark()), delR, 0x99FFFFFF);
                } else {
                    boolean delHov = clip.contains(mouseX, mouseY) && delR.contains(mouseX, mouseY);
                    draw.fillRect(delR, delHov ? t.brickDanger.faceHover : t.brickDanger.face);
                    draw.drawBorder(delR.x, delR.y, delR.w, delR.h, 1f, delHov ? t.contourWhite : t.brickDanger.border);
                    draw.drawSpriteNativeCentered(SpriteId.ICON_TRASH.darkVariant(), delR, 0xFFFFFFFF);
                }
            }
        }
        draw.popScissor();
        tableScroll.renderScrollbar(ctx, draw, mouseX, mouseY);
    }

    private Rect rowEditRect(Rect row) {
        return new Rect(row.right() - 38, row.y + 2, 16, 16);
    }

    private Rect rowDeleteRect(Rect row) {
        return new Rect(row.right() - 19, row.y + 2, 16, 16);
    }

    @Override
    public boolean mouseDown(UiContext ctx, double mouseX, double mouseY, int button, int mods) {
        if (tabControl.mouseDown(ctx, mouseX, mouseY, button, mods)) return true;
        if (searchInput.mouseDown(ctx, mouseX, mouseY, button, mods)) return true;
        if (addBtn.mouseDown(ctx, mouseX, mouseY, button, mods)) return true;
        if (importBtn.mouseDown(ctx, mouseX, mouseY, button, mods)) return true;
        if (exportBtn.mouseDown(ctx, mouseX, mouseY, button, mods)) return true;
        if (tableScroll.mouseDown(mouseX, mouseY, button)) return true;

        Rect clip = tableScroll.viewport();
        if (button == 0 && clip.contains(mouseX, mouseY)) {
            List<RowView> rows = filteredRows();
            int sy = tableScroll.scrollOffsetInt();
            int rowW = tableScroll.contentWidth();
            for (int i = 0; i < rows.size(); i++) {
                Rect rowRect = new Rect(clip.x, clip.y + i * ROW_HEIGHT - sy, rowW, ROW_HEIGHT);
                if (rowRect.contains(mouseX, mouseY)) {
                    selectedIndex = i;
                    RowView row = rows.get(i);
                    if (rowEditRect(rowRect).contains(mouseX, mouseY)) {
                        ctx.playSound(UiSound.CLICK);
                        openEntryModal(ctx, row.charEntry, row.phraseEntry);
                        return true;
                    }
                    if (!row.builtin && rowDeleteRect(rowRect).contains(mouseX, mouseY)) {
                        deleteRow(ctx, row);
                        return true;
                    }
                    ctx.playSound(UiSound.CLICK);
                    return true;
                }
            }
        }
        return false;
    }

    private void deleteRow(UiContext ctx, RowView row) {
        JechConfigSnapshot draft = draftSupplier.get();
        if (row.charEntry != null) {
            draft.charEntries.remove(row.charEntry);
        } else if (row.phraseEntry != null) {
            draft.phraseEntries.remove(row.phraseEntry);
        }
        selectedIndex = -1;
        onDraftMutated.run();
        ctx.playSound(UiSound.CLICK);
        ctx.pushToast(OreToastHost.Tone.INFO, "已删除词条: " + row.key);
    }

    @Override
    public boolean mouseUp(UiContext ctx, double mouseX, double mouseY, int button, int mods) {
        tableScroll.mouseUp();
        boolean res = false;
        if (tabControl != null) {
            res |= tabControl.mouseUp(ctx, mouseX, mouseY, button, mods);
        }
        res |= addBtn.mouseUp(ctx, mouseX, mouseY, button, mods);
        res |= importBtn.mouseUp(ctx, mouseX, mouseY, button, mods);
        res |= exportBtn.mouseUp(ctx, mouseX, mouseY, button, mods);
        return res;
    }

    @Override
    public boolean mouseDrag(UiContext ctx, double mouseX, double mouseY, int button, double dx, double dy) {
        return tableScroll.mouseDrag(mouseY, button);
    }

    @Override
    public boolean mouseScroll(UiContext ctx, double mouseX, double mouseY, double deltaY) {
        return tableScroll.mouseScroll(mouseX, mouseY, deltaY);
    }

    @Override
    public boolean keyDown(UiContext ctx, int keyCode, int mods) {
        return searchInput.keyDown(ctx, keyCode, mods);
    }

    @Override
    public boolean charTyped(UiContext ctx, char chr, int mods) {
        return searchInput.charTyped(ctx, chr, mods);
    }

    private static final class RowView {
        final String key;
        final String readings;
        final boolean builtin;
        @Nullable
        final DictEntry charEntry;
        @Nullable
        final PhraseEntry phraseEntry;

        RowView(String key, String readings, boolean builtin, @Nullable DictEntry charEntry, @Nullable PhraseEntry phraseEntry) {
            this.key = key;
            this.readings = readings;
            this.builtin = builtin;
            this.charEntry = charEntry;
            this.phraseEntry = phraseEntry;
        }
    }

    private final class EntryEditModal extends OreModal {
        private final boolean isPhrase;
        private final OreInput keyInput;
        private final OreInput readingsInput;
        private final OreButton cancelBtn;
        private final OreButton confirmBtn;
        private String errorMsg = "";

        EntryEditModal(String title, boolean isPhrase, @Nullable DictEntry editChar, @Nullable PhraseEntry editPhrase) {
            super(title, 310, 178);
            this.isPhrase = isPhrase;
            this.keyInput = new OreInput(isPhrase ? "输入多字词组 (如: 重庆)" : "输入单个汉字 (如: 钅麦)")
                    .maxLength(isPhrase ? 16 : 2);
            this.readingsInput = new OreInput(isPhrase ? "按字序空格分隔读音 (如: chong2 qing4)" : "空格分隔读音 (如: mai4 或 xing2 hang2)")
                    .maxLength(128);

            if (editChar != null) {
                keyInput.setValue(editChar.character());
                readingsInput.setValue(editChar.readingsJoined());
            } else if (editPhrase != null) {
                keyInput.setValue(editPhrase.phrase());
                readingsInput.setValue(editPhrase.readingsJoined());
            }

            this.cancelBtn = new OreButton("取消", null).lip(OreBrick.LipSize.SM);
            this.confirmBtn = new OreButton("确定", null).icon(SpriteId.ICON_CHECK).tone(OreTheme.BrickTone.PRIMARY).lip(OreBrick.LipSize.SM);
            children.add(keyInput);
            children.add(readingsInput);
            children.add(cancelBtn);
            children.add(confirmBtn);
        }

        @Override
        protected void layoutContent(Rect dialog, Rect body) {
            keyInput.setBounds(body.x, body.y + 12, body.w, 18);
            readingsInput.setBounds(body.x, body.y + 46, body.w, 18);
            int fy = dialog.bottom() - 23;
            confirmBtn.setBounds(dialog.right() - 68, fy, 60, 18);
            cancelBtn.setBounds(dialog.right() - 132, fy, 60, 18);
        }

        @Override
        public void tick(UiContext ctx, float dtSeconds) {
            cancelBtn.setOnClick(ctx::closeModal);
            confirmBtn.setOnClick(() -> saveEntry(ctx));
            super.tick(ctx, dtSeconds);
        }

        private void saveEntry(UiContext ctx) {
            String key = keyInput.value().trim();
            List<String> readings = DictCodec.parseReadings(readingsInput.value());
            int cpCount = key.codePointCount(0, key.length());
            if (!isPhrase && cpCount != 1) {
                errorMsg = "单字词条必须恰好为 1 个字符";
                ctx.playSound(UiSound.ERROR);
                return;
            }
            if (isPhrase && cpCount < 2) {
                errorMsg = "多字词组至少需要 2 个汉字";
                ctx.playSound(UiSound.ERROR);
                return;
            }
            if (readings.isEmpty()) {
                errorMsg = "请至少输入一个拼音读音";
                ctx.playSound(UiSound.ERROR);
                return;
            }
            if (isPhrase && readings.size() != cpCount) {
                errorMsg = "词组有 " + cpCount + " 个字，但提供了 " + readings.size() + " 个读音";
                ctx.playSound(UiSound.ERROR);
                return;
            }
            for (String r : readings) {
                if (!ctx.configBridge().isValidReading(r)) {
                    errorMsg = "无效拼音读音: " + r + " (仅允许字母与可选声调 1-5)";
                    ctx.playSound(UiSound.ERROR);
                    return;
                }
            }

            JechConfigSnapshot draft = draftSupplier.get();
            if (isPhrase) {
                upsertPhraseEntry(draft, new PhraseEntry(key, readings, false));
            } else {
                upsertCharEntry(draft, new DictEntry(key, readings, false));
            }
            onDraftMutated.run();
            ctx.playSound(UiSound.SAVE);
            ctx.pushToast(OreToastHost.Tone.SUCCESS, "已保存词条: " + key + " -> " + String.join(" ", readings));
            ctx.closeModal();
        }

        @Override
        protected void renderBody(UiContext ctx, DrawList draw, double mouseX, double mouseY) {
            OreTheme t = ctx.theme();
            draw.drawText(isPhrase ? "词组文本" : "单字字符", bodyBounds.x, bodyBounds.y + 1, t.muted, false);
            draw.drawText(isPhrase ? "逐字拼音（空格分隔，带声调如 chong2 qing4）" : "拼音读音（多音字用空格分隔）", bodyBounds.x, bodyBounds.y + 35, t.muted, false);
            if (!errorMsg.isEmpty()) {
                draw.drawTrimmedText(errorMsg, bodyBounds.x, bodyBounds.y + 70, bodyBounds.w, t.danger, false);
            }
        }
    }
}
