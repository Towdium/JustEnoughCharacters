package dev.vfyjxf.jechcompat.runtime.mixin;

import dev.vfyjxf.jechcompat.runtime.ui.RenderedUiCapture;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Captures every visible AbstractWidget/EditBox rendered on screen, including overlay widgets outside Screen.children(). */
@Mixin(AbstractWidget.class)
public abstract class AbstractWidgetCaptureMixin {

    @Inject(method = "render", at = @At("HEAD"))
    private void jechcompatCaptureRenderedWidget(
            GuiGraphics guiGraphics,
            int mouseX,
            int mouseY,
            float partialTick,
            CallbackInfo ci
    ) {
        if (!RenderedUiCapture.isEnabled()) {
            return;
        }
        AbstractWidget self = (AbstractWidget) (Object) this;
        if (!self.visible) {
            return;
        }
        Matrix4f m = guiGraphics.pose().last().pose();
        RenderedUiCapture.recordWidget(self, self.getX() + m.m30(), self.getY() + m.m31());
    }
}
