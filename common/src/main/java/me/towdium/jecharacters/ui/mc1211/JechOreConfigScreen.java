package me.towdium.jecharacters.ui.mc1211;

import com.mojang.blaze3d.platform.Window;
import me.towdium.jecharacters.ui.core.InputModifiers;
import me.towdium.jecharacters.ui.core.UiSound;
import me.towdium.jecharacters.ui.screen.JechConfigScreenController;
import me.towdium.jecharacters.ui.spi.UiPlatformServices;
import me.towdium.jecharacters.ui.spi.UiScreenHost;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * Thin Minecraft 1.21.1 {@link Screen} shell delegating all layout, rendering, batching,
 * and interaction to the cross-version {@link JechConfigScreenController}.
 *
 * <p>Automatically picks an integer physical pixel target scale when Minecraft's GUI scale
 * is very high (e.g. guiScale=6 on Retina displays) so the OreUI screen remains crisp,
 * pixel-aligned, and well-proportioned instead of bloated.</p>
 */
public final class JechOreConfigScreen extends Screen implements UiScreenHost {

    @Nullable
    private final Screen parent;
    private final JechConfigScreenController controller;
    private float renderScale = 1.0f;
    private int virtualWidth = 640;
    private int virtualHeight = 360;

    public JechOreConfigScreen(@Nullable Screen parent) {
        super(Component.translatable("jecharacters.gui.title"));
        this.parent = parent;
        this.controller = new JechConfigScreenController(UiPlatformServices.discover(this));
    }

    private void updateAdaptiveScale() {
        Window window = Minecraft.getInstance().getWindow();
        int fbW = Math.max(1, window.getWidth());
        int fbH = Math.max(1, window.getHeight());
        double nativeScale = Math.max(1.0, window.getGuiScale());

        int targetScale = Math.max(1, (int) Math.round(nativeScale));
        while (targetScale > 1 && (fbW / (double) targetScale < 600.0 || fbH / (double) targetScale < 340.0)) {
            targetScale--;
        }

        this.renderScale = (float) (targetScale / nativeScale);
        this.virtualWidth = Math.max(320, (int) Math.ceil(this.width / (double) this.renderScale));
        this.virtualHeight = Math.max(200, (int) Math.ceil(this.height / (double) this.renderScale));
        controller.resize(virtualWidth, virtualHeight);
    }

    @Override
    protected void init() {
        updateAdaptiveScale();
    }

    @Override
    public void resize(Minecraft mc, int width, int height) {
        super.resize(mc, width, height);
        updateAdaptiveScale();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        double vx = mouseX / (double) renderScale;
        double vy = mouseY / (double) renderScale;
        controller.render(new Mc1211RenderBridge.FrameContext(graphics, renderScale), vx, vy);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Rendered inside OreUI BACKGROUND layer to prevent double scrim & preserve full batching
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return controller.mouseDown(mouseX / renderScale, mouseY / renderScale, button, currentModifiers())
                || super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return controller.mouseUp(mouseX / renderScale, mouseY / renderScale, button, currentModifiers())
                || super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return controller.mouseDrag(mouseX / renderScale, mouseY / renderScale, button, dragX / renderScale, dragY / renderScale)
                || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return controller.mouseScroll(mouseX / renderScale, mouseY / renderScale, scrollY)
                || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return controller.keyDown(keyCode, mapGlfwModifiers(modifiers))
                || super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        return controller.charTyped(codePoint, mapGlfwModifiers(modifiers))
                || super.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false; // Delegated to controller so active modals close first on Esc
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
        return Minecraft.getInstance().keyboardHandler.getClipboard();
    }

    @Override
    public void setClipboard(String text) {
        Minecraft.getInstance().keyboardHandler.setClipboard(text == null ? "" : text);
    }

    @Override
    public void playSound(UiSound sound) {
        float pitch;
        switch (sound) {
            case TOGGLE_ON:
                pitch = 1.15f;
                break;
            case TOGGLE_OFF:
                pitch = 0.88f;
                break;
            case TAB_SWITCH:
                pitch = 1.08f;
                break;
            case SAVE:
                pitch = 1.25f;
                break;
            case ERROR:
                pitch = 0.65f;
                break;
            case CLICK:
            default:
                pitch = 1.0f;
                break;
        }
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, pitch));
    }

    @Override
    public void closeScreen() {
        Minecraft.getInstance().setScreen(parent);
    }

    @Override
    public float guiScale() {
        return (float) (Minecraft.getInstance().getWindow().getGuiScale() * renderScale);
    }

    private static int currentModifiers() {
        int mods = 0;
        if (Screen.hasShiftDown()) mods |= InputModifiers.SHIFT;
        if (Screen.hasControlDown()) mods |= InputModifiers.CTRL;
        if (Screen.hasAltDown()) mods |= InputModifiers.ALT;
        return mods;
    }

    private static int mapGlfwModifiers(int glfwMods) {
        int mods = 0;
        if ((glfwMods & GLFW.GLFW_MOD_SHIFT) != 0) mods |= InputModifiers.SHIFT;
        if ((glfwMods & GLFW.GLFW_MOD_CONTROL) != 0) mods |= InputModifiers.CTRL;
        if ((glfwMods & GLFW.GLFW_MOD_ALT) != 0) mods |= InputModifiers.ALT;
        if ((glfwMods & GLFW.GLFW_MOD_SUPER) != 0) mods |= InputModifiers.SUPER;
        return mods;
    }
}
