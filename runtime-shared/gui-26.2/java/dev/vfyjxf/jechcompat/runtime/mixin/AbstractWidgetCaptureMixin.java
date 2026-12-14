package dev.vfyjxf.jechcompat.runtime.mixin;

import dev.vfyjxf.jechcompat.runtime.ui.RenderedUiCapture;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import org.joml.Matrix3x2fStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Captures every visible AbstractWidget/EditBox rendered on screen (MC 26.2+ GuiGraphicsExtractor). */
@Mixin(AbstractWidget.class)
public abstract class AbstractWidgetCaptureMixin {

    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void jechcompatCaptureRenderedWidget(
            GuiGraphicsExtractor guiGraphics,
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
        Matrix3x2fStack m = guiGraphics.pose();
        RenderedUiCapture.recordWidget(self, self.getX() + m.m20(), self.getY() + m.m21());
    }
}
