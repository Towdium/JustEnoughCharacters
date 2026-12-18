package me.towdium.jecharacters.ui.screen;

import me.towdium.jecharacters.ui.core.KeyCodes;
import me.towdium.jecharacters.ui.core.Rect;
import me.towdium.jecharacters.ui.core.UiContext;
import me.towdium.jecharacters.ui.core.UiSound;
import me.towdium.jecharacters.ui.model.JechConfigSnapshot;
import me.towdium.jecharacters.ui.render.DrawList;
import me.towdium.jecharacters.ui.render.RenderBatcher;
import me.towdium.jecharacters.ui.render.RenderLayer;
import me.towdium.jecharacters.ui.render.RuntimeSpriteAtlas;
import me.towdium.jecharacters.ui.render.SpriteId;
import me.towdium.jecharacters.ui.spi.UiPlatformServices;
import me.towdium.jecharacters.ui.spi.UiRenderBridge;
import me.towdium.jecharacters.ui.theme.OreTheme;
import me.towdium.jecharacters.ui.widget.OreBrick;
import me.towdium.jecharacters.ui.widget.OreButton;
import me.towdium.jecharacters.ui.widget.OreModal;
import me.towdium.jecharacters.ui.widget.OreSurface;
import me.towdium.jecharacters.ui.widget.OreToastHost;
import me.towdium.jecharacters.ui.widget.OreTooltipOverlay;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Root cross-version OreAppShell controller for JECH's In-Game OreUI Configuration Screen.
 *
 * <p>Platform screens (1.12.2 GuiScreen, 1.16.5-1.21.8 Screen, 1.21.9+/26.x Screen) are thin shells
 * forwarding lifecycle, frame render, and input events directly to this controller.</p>
 */
public final class JechConfigScreenController {

    private static final int HEADER_HEIGHT = 26;
    private static final int FOOTER_HEIGHT = 28;

    private final UiPlatformServices services;
    private final RuntimeSpriteAtlas atlas;
    private final UiContext ctx;
    private final DrawList drawList;

    private JechConfigSnapshot baseline;
    private JechConfigSnapshot draft;
    private boolean dirty = false;

    private final List<ConfigPage> pages = new ArrayList<ConfigPage>();
    private final List<OreButton> navButtons = new ArrayList<OreButton>();
    private int activePageIndex = 0;

    private final OreButton themeToggleBtn;
    private final OreButton soundToggleBtn;
    private final OreButton closeHeaderBtn;
    private final OreButton resetFooterBtn;
    private final OreButton cancelFooterBtn;
    private final OreButton applyFooterBtn;
    private final OreButton saveFooterBtn;

    private Rect shellBounds = Rect.EMPTY;
    private Rect headerRect = Rect.EMPTY;
    private Rect sidebarRect = Rect.EMPTY;
    private Rect contentRect = Rect.EMPTY;
    private Rect footerRect = Rect.EMPTY;
    private boolean sidebarCollapsed = false;
    private long lastRenderNanos = -1L;

    public JechConfigScreenController(UiPlatformServices services) {
        this.services = services;
        this.atlas = RuntimeSpriteAtlas.packFromResources(
                services.resourceBridge(),
                Arrays.asList(SpriteId.allBuiltinIcons())
        );
        this.ctx = new UiContext(services, atlas);
        this.drawList = new DrawList(atlas, services.fontBridge());

        this.baseline = services.configBridge().loadSnapshot();
        this.draft = baseline.copy();
        applyUiPreferencesFromDraft();

        this.pages.add(new KeyboardSchemePage(() -> draft, this::markDirty, () -> selectPage(1)));
        this.pages.add(new ShuangpinEditorPage(() -> draft, this::markDirty));
        this.pages.add(new CustomDictionaryPage(() -> draft, this::markDirty));
        this.pages.add(new FuzzyMatchingPage(() -> draft, this::markDirty));
        this.pages.add(new GeneralUtilitiesPage(() -> draft, this::markDirty));

        for (int i = 0; i < pages.size(); i++) {
            final int idx = i;
            ConfigPage page = pages.get(i);
            OreButton nav = new OreButton(page.title(ctx), () -> selectPage(idx))
                    .icon(page.icon())
                    .iconSize(14)
                    .alignLeft(true)
                    .lip(OreBrick.LipSize.SM)
                    .depressedWhenSelected(false);
            navButtons.add(nav);
        }

        this.themeToggleBtn = new OreButton("", this::toggleTheme).iconSize(14).lip(OreBrick.LipSize.SM);
        this.soundToggleBtn = new OreButton("", this::toggleSound).iconSize(14).lip(OreBrick.LipSize.SM);
        this.closeHeaderBtn = new OreButton("", () -> services.screenHost().closeScreen())
                .icon(SpriteId.ICON_CLOSE).iconSize(12).lip(OreBrick.LipSize.SM);

        this.resetFooterBtn = new OreButton("恢复默认", this::resetToDefaults)
                .icon(SpriteId.ICON_RESET).lip(OreBrick.LipSize.SM);
        this.cancelFooterBtn = new OreButton("取消", () -> services.screenHost().closeScreen())
                .lip(OreBrick.LipSize.SM);
        this.applyFooterBtn = new OreButton("应用", this::applyOnly)
                .tone(OreTheme.BrickTone.ACCENT).lip(OreBrick.LipSize.SM);
        this.saveFooterBtn = new OreButton("保存并关闭", this::saveAndClose)
                .icon(SpriteId.ICON_SAVE).tone(OreTheme.BrickTone.PRIMARY).lip(OreBrick.LipSize.SM);

        refreshHeaderIcons();
        pages.get(activePageIndex).onEnter(ctx);
    }

    public UiContext context() {
        return ctx;
    }

    public RuntimeSpriteAtlas atlas() {
        return atlas;
    }

    public JechConfigSnapshot draft() {
        return draft;
    }

    public boolean isDirty() {
        return dirty;
    }

    public int activePageIndex() {
        return activePageIndex;
    }

    public void selectPage(int index) {
        if (index < 0 || index >= pages.size()) {
            return;
        }
        if (activePageIndex != index) {
            ctx.playSound(UiSound.TAB_SWITCH);
        }
        activePageIndex = index;
        ctx.setFocused(null);
        pages.get(activePageIndex).onEnter(ctx);
        if (!contentRect.isEmpty()) {
            pages.get(activePageIndex).layout(ctx, contentRect);
        }
    }

    private void markDirty() {
        applyUiPreferencesFromDraft();
        refreshHeaderIcons();
        dirty = !draft.equals(baseline);
    }

    private void applyUiPreferencesFromDraft() {
        ctx.setTheme(OreTheme.byId(draft.themeId));
        ctx.setReducedMotion(draft.reducedMotion);
        ctx.setSoundEnabled(draft.uiSoundEnabled);
    }

    private void refreshHeaderIcons() {
        boolean isDark = ctx.theme().mode == OreTheme.Mode.DARK;
        themeToggleBtn.icon(isDark ? SpriteId.ICON_SUN : SpriteId.ICON_MOON)
                .withTooltip(isDark ? "切换至 OreUI Light 亮色主题" : "切换至 OreUI Dark 暗色主题");
        soundToggleBtn.icon(ctx.soundEnabled() ? SpriteId.ICON_SOUND_ON : SpriteId.ICON_SOUND_OFF)
                .withTooltip(ctx.soundEnabled() ? "关闭界面音效" : "开启界面音效");
    }

    private void toggleTheme() {
        draft.themeId = (ctx.theme().mode == OreTheme.Mode.DARK) ? "ore-light" : "ore-dark";
        markDirty();
    }

    private void toggleSound() {
        draft.uiSoundEnabled = !draft.uiSoundEnabled;
        markDirty();
    }

    private void resetToDefaults() {
        draft = services.configBridge().defaultSnapshot();
        markDirty();
        pages.get(activePageIndex).onEnter(ctx);
        if (!contentRect.isEmpty()) {
            pages.get(activePageIndex).layout(ctx, contentRect);
        }
        ctx.pushToast(OreToastHost.Tone.INFO, "已重置为默认配置（点击“保存”生效）");
    }

    private void applyOnly() {
        services.configBridge().applyAndSave(draft.copy());
        baseline = draft.copy();
        dirty = false;
        ctx.playSound(UiSound.SAVE);
        ctx.pushToast(OreToastHost.Tone.SUCCESS, "JECH 配置与词典已保存并即时生效");
    }

    private void saveAndClose() {
        services.configBridge().applyAndSave(draft.copy());
        baseline = draft.copy();
        dirty = false;
        ctx.playSound(UiSound.SAVE);
        services.screenHost().closeScreen();
    }

    public void resize(int viewportW, int viewportH) {
        ctx.setViewport(viewportW, viewportH);

        // Full-bleed edge-to-edge OreAppShell filling the entire viewport
        shellBounds = new Rect(0, 0, viewportW, viewportH);

        headerRect = new Rect(0, 0, viewportW, HEADER_HEIGHT);
        footerRect = new Rect(0, viewportH - FOOTER_HEIGHT, viewportW, FOOTER_HEIGHT);

        sidebarCollapsed = viewportW < 520;
        int sidebarW = sidebarCollapsed ? 32 : 118;
        int bodyTop = headerRect.bottom();
        int bodyH = Math.max(80, footerRect.y - bodyTop);
        sidebarRect = new Rect(0, bodyTop, sidebarW, bodyH);
        contentRect = new Rect(sidebarRect.right() + 8, bodyTop + 6, Math.max(120, viewportW - sidebarRect.right() - 16), Math.max(60, bodyH - 12));

        // Header buttons (20px tall with crisp 3px OreUI 3D base)
        int btnY = headerRect.y + 3;
        closeHeaderBtn.setBounds(headerRect.right() - 26, btnY, 20, 20);
        soundToggleBtn.setBounds(headerRect.right() - 49, btnY, 20, 20);
        themeToggleBtn.setBounds(headerRect.right() - 72, btnY, 20, 20);

        // Sidebar buttons (sleek CalculatorCirrus full-height left rail)
        int navY = sidebarRect.y + 8;
        int navH = 24;
        for (int i = 0; i < navButtons.size(); i++) {
            OreButton nav = navButtons.get(i);
            nav.setLabel(sidebarCollapsed ? "" : pages.get(i).title(ctx));
            nav.alignLeft(!sidebarCollapsed);
            nav.withTooltip(sidebarCollapsed ? pages.get(i).title(ctx) : null);
            nav.setBounds(sidebarRect.x + 4, navY + i * (navH + 4), sidebarW - 8, navH);
        }

        // Footer buttons (20px tall with clear 3D OreBrick base)
        int fBtnY = footerRect.y + 4;
        resetFooterBtn.setBounds(footerRect.x + 8, fBtnY, 72, 20);
        saveFooterBtn.setBounds(footerRect.right() - 86, fBtnY, 78, 20);
        applyFooterBtn.setBounds(saveFooterBtn.bounds().x - 48, fBtnY, 44, 20);
        cancelFooterBtn.setBounds(applyFooterBtn.bounds().x - 48, fBtnY, 44, 20);

        pages.get(activePageIndex).layout(ctx, contentRect);
        OreModal modal = ctx.activeModal();
        if (modal != null) {
            modal.layout(viewportW, viewportH);
        }
    }

    public RenderBatcher.CompiledFrame render(Object platformContext, double mouseX, double mouseY) {
        long now = System.nanoTime();
        float dt = lastRenderNanos < 0L ? 0.016f : (float) ((now - lastRenderNanos) / 1_000_000_000.0);
        lastRenderNanos = now;
        return renderWithDelta(platformContext, mouseX, mouseY, dt);
    }

    public RenderBatcher.CompiledFrame renderWithDelta(Object platformContext, double mouseX, double mouseY, float dtSeconds) {
        ctx.beginFrame(mouseX, mouseY, dtSeconds);
        tickAll(dtSeconds);

        drawList.reset();
        OreTheme t = ctx.theme();

        // Layer 0: Full-bleed OreUI Page Background (no outer floating window gap)
        drawList.pushLayer(RenderLayer.BACKGROUND);
        drawList.fillRect(0, 0, ctx.viewportWidth(), ctx.viewportHeight(), t.bgPage);
        drawList.popLayer();

        // Layer 1: Docked Header, Sidebar, Footer
        drawList.pushLayer(RenderLayer.SURFACE);
        drawDockedHeader(t);
        drawDockedSidebar(t);
        drawDockedFooter(t);
        drawList.popLayer();

        // Layer 2: Controls & Active Page
        drawList.pushLayer(RenderLayer.CONTROL);
        themeToggleBtn.render(ctx, drawList, mouseX, mouseY);
        soundToggleBtn.render(ctx, drawList, mouseX, mouseY);
        closeHeaderBtn.render(ctx, drawList, mouseX, mouseY);

        for (int i = 0; i < navButtons.size(); i++) {
            OreButton nav = navButtons.get(i);
            boolean active = i == activePageIndex;
            nav.selected(active)
                    .tone(active ? OreTheme.BrickTone.ACCENT : OreTheme.BrickTone.GHOST)
                    .lip(active ? OreBrick.LipSize.SM : OreBrick.LipSize.NONE);
            nav.render(ctx, drawList, mouseX, mouseY);
        }

        pages.get(activePageIndex).render(ctx, drawList, mouseX, mouseY);

        resetFooterBtn.render(ctx, drawList, mouseX, mouseY);
        cancelFooterBtn.render(ctx, drawList, mouseX, mouseY);
        applyFooterBtn.render(ctx, drawList, mouseX, mouseY);
        saveFooterBtn.render(ctx, drawList, mouseX, mouseY);
        drawList.popLayer();

        // Layer 3+: Active Modal, Toasts, Tooltip
        OreModal modal = ctx.activeModal();
        if (modal != null) {
            modal.render(ctx, drawList, mouseX, mouseY);
        }
        ctx.toasts().render(ctx, drawList);
        OreTooltipOverlay.render(ctx, drawList);

        RenderBatcher.CompiledFrame frame = drawList.compile();
        ctx.setLastRenderStats(frame.stats());
        UiRenderBridge.AtlasHandle handle = atlas.ensureUploaded(services.renderBridge());
        services.renderBridge().submitFrame(platformContext, handle, frame);
        return frame;
    }

    private void tickAll(float dt) {
        themeToggleBtn.tick(ctx, dt);
        soundToggleBtn.tick(ctx, dt);
        closeHeaderBtn.tick(ctx, dt);
        for (OreButton nav : navButtons) {
            nav.tick(ctx, dt);
        }
        resetFooterBtn.tick(ctx, dt);
        cancelFooterBtn.tick(ctx, dt);
        applyFooterBtn.tick(ctx, dt);
        saveFooterBtn.tick(ctx, dt);
        pages.get(activePageIndex).tick(ctx, dt);
        OreModal modal = ctx.activeModal();
        if (modal != null) {
            modal.tick(ctx, dt);
        }
    }

    private void drawDockedHeader(OreTheme t) {
        drawList.fillRect(headerRect, t.bgHeader);
        drawList.fillRect(headerRect.x, headerRect.y, headerRect.w, 1f, t.panelTopHi);
        drawList.fillRect(headerRect.x, headerRect.bottom() - 1, headerRect.w, 1f, t.outerFrame);

        drawList.drawSpriteNative(SpriteId.NAV_SHUANGPIN.forSurface(t.isDark()), headerRect.x + 8, headerRect.y + 5, 0xFFFFFFFF);
        String title = ctx.tr("jecharacters.gui.title", "Just Enough Characters");
        int titleX = headerRect.x + 29;
        int titleY = headerRect.y + (headerRect.h - drawList.font().lineHeight()) / 2 + 1;
        drawList.drawText(title, titleX, titleY, t.ink, false);

        // Active mode status pill in header
        String activeMode = activeModeLabel();
        int titleW = drawList.font().measureWidth(title);
        int pillX = titleX + titleW + 8;
        int pillW = drawList.font().measureWidth(activeMode) + 10;
        if (pillX + pillW < themeToggleBtn.bounds().x - 6) {
            int pillY = headerRect.y + 5;
            drawList.fillRect(pillX, pillY, pillW, 16, t.bgInset);
            drawList.drawBorder(pillX, pillY, pillW, 16, 1f, t.ruleColor);
            drawList.drawBottomShortBarCentered(pillX, pillY, pillW, 16, 1f, t.accent);
            drawList.drawCenteredText(activeMode, pillX, pillY, pillW, 16, t.inkSecondary, false);
        }
    }

    private void drawDockedSidebar(OreTheme t) {
        drawList.fillRect(sidebarRect, t.bgPanel);
        // Full-height docked sidebar right 1px divider
        drawList.fillRect(sidebarRect.right() - 1, sidebarRect.y, 1f, sidebarRect.h, t.outerFrame);
    }

    private void drawDockedFooter(OreTheme t) {
        drawList.fillRect(footerRect, t.bgFooter);
        drawList.fillRect(footerRect.x, footerRect.y, footerRect.w, 1f, t.outerFrame);
        drawList.fillRect(footerRect.x, footerRect.y + 1, footerRect.w, 1f, t.panelTopHi);

        if (dirty) {
            String badge = ctx.tr("jecharacters.gui.unsaved", "有未保存更改");
            int bx = resetFooterBtn.bounds().right() + 8;
            int bw = drawList.font().measureWidth(badge) + 12;
            if (bx + bw < cancelFooterBtn.bounds().x - 6) {
                int by = footerRect.y + 6;
                drawList.fillRect(bx, by, bw, 16, t.bgInset);
                drawList.drawBorder(bx, by, bw, 16, 1f, t.ruleColor);
                drawList.drawBottomShortBarCentered(bx, by, bw, 16, 1f, t.warning);
                drawList.drawCenteredText(badge, bx, by, bw, 16, t.warning, false);
            }
        }
    }

    private String activeModeLabel() {
        switch (draft.keyboardMode) {
            case SHUANGPIN:
                return "双拼 · " + draft.resolveActiveShuangpin().displayName();
            case DAQIAN:
                return "大千注音";
            case QUANPIN:
            default:
                return "全拼";
        }
    }

    public boolean mouseDown(double mouseX, double mouseY, int button, int mods) {
        OreModal modal = ctx.activeModal();
        if (modal != null) {
            return modal.mouseDown(ctx, mouseX, mouseY, button, mods);
        }
        if (themeToggleBtn.mouseDown(ctx, mouseX, mouseY, button, mods)) return true;
        if (soundToggleBtn.mouseDown(ctx, mouseX, mouseY, button, mods)) return true;
        if (closeHeaderBtn.mouseDown(ctx, mouseX, mouseY, button, mods)) return true;
        for (OreButton nav : navButtons) {
            if (nav.mouseDown(ctx, mouseX, mouseY, button, mods)) return true;
        }
        if (resetFooterBtn.mouseDown(ctx, mouseX, mouseY, button, mods)) return true;
        if (cancelFooterBtn.mouseDown(ctx, mouseX, mouseY, button, mods)) return true;
        if (applyFooterBtn.mouseDown(ctx, mouseX, mouseY, button, mods)) return true;
        if (saveFooterBtn.mouseDown(ctx, mouseX, mouseY, button, mods)) return true;
        return pages.get(activePageIndex).mouseDown(ctx, mouseX, mouseY, button, mods);
    }

    public boolean mouseUp(double mouseX, double mouseY, int button, int mods) {
        OreModal modal = ctx.activeModal();
        if (modal != null) {
            return modal.mouseUp(ctx, mouseX, mouseY, button, mods);
        }
        boolean any = false;
        any |= themeToggleBtn.mouseUp(ctx, mouseX, mouseY, button, mods);
        any |= soundToggleBtn.mouseUp(ctx, mouseX, mouseY, button, mods);
        any |= closeHeaderBtn.mouseUp(ctx, mouseX, mouseY, button, mods);
        for (OreButton nav : navButtons) {
            any |= nav.mouseUp(ctx, mouseX, mouseY, button, mods);
        }
        any |= resetFooterBtn.mouseUp(ctx, mouseX, mouseY, button, mods);
        any |= cancelFooterBtn.mouseUp(ctx, mouseX, mouseY, button, mods);
        any |= applyFooterBtn.mouseUp(ctx, mouseX, mouseY, button, mods);
        any |= saveFooterBtn.mouseUp(ctx, mouseX, mouseY, button, mods);
        any |= pages.get(activePageIndex).mouseUp(ctx, mouseX, mouseY, button, mods);
        return any;
    }

    public boolean mouseDrag(double mouseX, double mouseY, int button, double dx, double dy) {
        if (ctx.activeModal() != null) {
            return true;
        }
        return pages.get(activePageIndex).mouseDrag(ctx, mouseX, mouseY, button, dx, dy);
    }

    public boolean mouseScroll(double mouseX, double mouseY, double deltaY) {
        if (ctx.activeModal() != null) {
            return true;
        }
        return pages.get(activePageIndex).mouseScroll(ctx, mouseX, mouseY, deltaY);
    }

    public boolean keyDown(int keyCode, int mods) {
        OreModal modal = ctx.activeModal();
        if (modal != null) {
            return modal.keyDown(ctx, keyCode, mods);
        }
        if (keyCode == KeyCodes.ESCAPE) {
            services.screenHost().closeScreen();
            return true;
        }
        return pages.get(activePageIndex).keyDown(ctx, keyCode, mods);
    }

    public boolean charTyped(char chr, int mods) {
        OreModal modal = ctx.activeModal();
        if (modal != null) {
            return modal.charTyped(ctx, chr, mods);
        }
        return pages.get(activePageIndex).charTyped(ctx, chr, mods);
    }

    public void dispose() {
        atlas.dispose(services.renderBridge());
    }
}
