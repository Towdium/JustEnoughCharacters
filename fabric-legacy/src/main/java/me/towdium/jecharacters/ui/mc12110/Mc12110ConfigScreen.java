package me.towdium.jecharacters.ui.mc12110;

import com.google.auto.service.AutoService;
import me.towdium.jecharacters.ui.core.UiSound;
import me.towdium.jecharacters.ui.modern.JechScreenFactory;
import me.towdium.jecharacters.ui.modern.ModernScreenSupport;
import me.towdium.jecharacters.ui.screen.JechConfigScreenController;
import me.towdium.jecharacters.ui.spi.UiPlatformServices;
import me.towdium.jecharacters.ui.spi.UiScreenHost;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * Thin Minecraft 1.21.10 {@link Screen} shell delegating to {@link JechConfigScreenController}.
 */
public final class Mc12110ConfigScreen extends Screen implements UiScreenHost {

    @AutoService(JechScreenFactory.class)
    public static final class Factory implements JechScreenFactory {
        @Override
        public Screen create(@Nullable Screen parent) {
            return new Mc12110ConfigScreen(parent);
        }

        @Override
        @Nullable
        public Screen currentScreen() {
            return Minecraft.getInstance().screen;
        }

        @Override
        public void setScreen(@Nullable Screen screen) {
            Minecraft.getInstance().setScreen(screen);
        }
    }

    @Nullable
    private final Screen parent;
    private final JechConfigScreenController controller;
    private float renderScale = 1.0f;

    public Mc12110ConfigScreen(@Nullable Screen parent) {
        super(Component.translatable("jecharacters.gui.title"));
        this.parent = parent;
        this.controller = new JechConfigScreenController(UiPlatformServices.discover(this));
    }

    private void updateAdaptiveScale() {
        ModernScreenSupport.ScaleMetrics m = ModernScreenSupport.computeAdaptiveScale(this.width, this.height);
        this.renderScale = m.renderScale;
        controller.resize(m.virtualWidth, m.virtualHeight);
    }

    @Override
    protected void init() {
        updateAdaptiveScale();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        double vx = mouseX / (double) renderScale;
        double vy = mouseY / (double) renderScale;
        controller.render(new Mc12110RenderBridge.FrameContext(graphics, renderScale), vx, vy);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Rendered inside OreUI BACKGROUND layer
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
        return controller.mouseDown(
                event.x() / renderScale,
                event.y() / renderScale,
                event.button(),
                ModernScreenSupport.mapGlfwModifiers(event.modifiers())
        ) || super.mouseClicked(event, isDoubleClick);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        return controller.mouseUp(
                event.x() / renderScale,
                event.y() / renderScale,
                event.button(),
                ModernScreenSupport.mapGlfwModifiers(event.modifiers())
        ) || super.mouseReleased(event);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        return controller.mouseDrag(
                event.x() / renderScale,
                event.y() / renderScale,
                event.button(),
                dragX / renderScale,
                dragY / renderScale
        ) || super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return controller.mouseScroll(mouseX / renderScale, mouseY / renderScale, scrollY)
                || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        return controller.keyDown(event.key(), ModernScreenSupport.mapGlfwModifiers(event.modifiers()))
                || super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        int cp = event.codepoint();
        if (Character.isBmpCodePoint(cp)
                && controller.charTyped((char) cp, ModernScreenSupport.mapGlfwModifiers(event.modifiers()))) {
            return true;
        }
        return super.charTyped(event);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public void onClose() {
        closeScreen();
    }

    @Override
    public void removed() {
        controller.dispose();
        super.removed();
    }

    @Override
    public String getClipboard() {
        return ModernScreenSupport.getClipboard();
    }

    @Override
    public void setClipboard(String text) {
        ModernScreenSupport.setClipboard(text);
    }

    @Override
    public void playSound(UiSound sound) {
        ModernScreenSupport.playSound(sound);
    }

    @Override
    public void closeScreen() {
        Minecraft.getInstance().setScreen(parent);
    }

    @Override
    public float guiScale() {
        return ModernScreenSupport.effectiveGuiScale(renderScale);
    }
}
