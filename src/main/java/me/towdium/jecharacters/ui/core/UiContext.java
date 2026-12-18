package me.towdium.jecharacters.ui.core;

import me.towdium.jecharacters.ui.render.RenderBatcher;
import me.towdium.jecharacters.ui.render.RuntimeSpriteAtlas;
import me.towdium.jecharacters.ui.spi.JechConfigBridge;
import me.towdium.jecharacters.ui.spi.UiFontBridge;
import me.towdium.jecharacters.ui.spi.UiPlatformServices;
import me.towdium.jecharacters.ui.spi.UiResourceBridge;
import me.towdium.jecharacters.ui.spi.UiScreenHost;
import me.towdium.jecharacters.ui.theme.OreTheme;
import me.towdium.jecharacters.ui.widget.OreModal;
import me.towdium.jecharacters.ui.widget.OreToastHost;
import org.jetbrains.annotations.Nullable;

/**
 * Shared frame & interaction state passed through the OreUI widget tree.
 */
public final class UiContext {

    private final UiPlatformServices services;
    private final RuntimeSpriteAtlas atlas;
    private final OreToastHost toastHost = new OreToastHost();

    private OreTheme theme = OreTheme.DARK;
    private boolean reducedMotion = false;
    private boolean soundEnabled = true;

    private int viewportWidth;
    private int viewportHeight;
    private double mouseX;
    private double mouseY;
    private float deltaSeconds;
    private float elapsedSeconds;

    @Nullable
    private OreWidget focusedWidget;
    @Nullable
    private OreModal activeModal;
    @Nullable
    private String pendingTooltip;
    private int tooltipX;
    private int tooltipY;
    @Nullable
    private RenderBatcher.RenderStats lastRenderStats;

    public UiContext(UiPlatformServices services, RuntimeSpriteAtlas atlas) {
        this.services = services;
        this.atlas = atlas;
    }

    public UiPlatformServices services() {
        return services;
    }

    public UiFontBridge font() {
        return services.fontBridge();
    }

    public UiResourceBridge resources() {
        return services.resourceBridge();
    }

    public UiScreenHost host() {
        return services.screenHost();
    }

    public JechConfigBridge configBridge() {
        return services.configBridge();
    }

    public RuntimeSpriteAtlas atlas() {
        return atlas;
    }

    public OreTheme theme() {
        return theme;
    }

    public void setTheme(OreTheme theme) {
        this.theme = theme;
    }

    public boolean reducedMotion() {
        return reducedMotion;
    }

    public void setReducedMotion(boolean reducedMotion) {
        this.reducedMotion = reducedMotion;
    }

    public boolean soundEnabled() {
        return soundEnabled;
    }

    public void setSoundEnabled(boolean soundEnabled) {
        this.soundEnabled = soundEnabled;
    }

    public void playSound(UiSound sound) {
        if (soundEnabled) {
            services.screenHost().playSound(sound);
        }
    }

    public String tr(String key, String fallback, Object... args) {
        return services.resourceBridge().translate(key, fallback, args);
    }

    public OreToastHost toasts() {
        return toastHost;
    }

    public void pushToast(OreToastHost.Tone tone, String message) {
        toastHost.push(tone, message, 3.2f);
    }

    public int viewportWidth() {
        return viewportWidth;
    }

    public int viewportHeight() {
        return viewportHeight;
    }

    public void setViewport(int width, int height) {
        this.viewportWidth = width;
        this.viewportHeight = height;
    }

    public double mouseX() {
        return mouseX;
    }

    public double mouseY() {
        return mouseY;
    }

    public void beginFrame(double mouseX, double mouseY, float dtSeconds) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        this.deltaSeconds = Math.max(0f, Math.min(dtSeconds, 0.1f));
        this.elapsedSeconds += this.deltaSeconds;
        this.pendingTooltip = null;
        toastHost.tick(this.deltaSeconds, reducedMotion);
    }

    public float deltaSeconds() {
        return deltaSeconds;
    }

    public float elapsedSeconds() {
        return elapsedSeconds;
    }

    @Nullable
    public OreWidget focusedWidget() {
        return focusedWidget;
    }

    public void setFocused(@Nullable OreWidget widget) {
        if (this.focusedWidget == widget) {
            return;
        }
        if (this.focusedWidget != null) {
            this.focusedWidget.setFocused(false);
        }
        this.focusedWidget = widget;
        if (this.focusedWidget != null) {
            this.focusedWidget.setFocused(true);
        }
    }

    @Nullable
    public OreModal activeModal() {
        return activeModal;
    }

    public void openModal(OreModal modal) {
        this.activeModal = modal;
        modal.layout(viewportWidth, viewportHeight);
        setFocused(null);
    }

    public void closeModal() {
        this.activeModal = null;
        setFocused(null);
    }

    public void requestTooltip(@Nullable String text, int x, int y) {
        if (text != null && !text.isEmpty()) {
            this.pendingTooltip = text;
            this.tooltipX = x;
            this.tooltipY = y;
        }
    }

    @Nullable
    public String pendingTooltip() {
        return pendingTooltip;
    }

    public int tooltipX() {
        return tooltipX;
    }

    public int tooltipY() {
        return tooltipY;
    }

    @Nullable
    public RenderBatcher.RenderStats lastRenderStats() {
        return lastRenderStats;
    }

    public void setLastRenderStats(RenderBatcher.RenderStats stats) {
        this.lastRenderStats = stats;
    }
}
