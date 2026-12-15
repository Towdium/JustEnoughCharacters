package dev.vfyjxf.jechcompat.runtime.mixin;

import dev.vfyjxf.jechcompat.runtime.ui.RenderedUiCapture;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Captures every visible AbstractWidget rendered via GuiGraphics in MC 1.20.1. */
@Mixin(AbstractWidget.class)
public abstract class AbstractWidgetCaptureMixin {

    @Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V", at = @At("HEAD"))
    private void jechcompatCaptureRenderedWidget(
            GuiGraphics guiGraphics,
            int mouseX,
            int mouseY,
            float partialTick,
            CallbackInfo ci
    ) {
        if (!RenderedUiCapture.isEnabled()) return;
        AbstractWidget self = (AbstractWidget) (Object) this;
        if (!self.visible) return;
        Matrix4f m = guiGraphics.pose().last().pose();
        RenderedUiCapture.recordWidget(self, self.getX() + m.m30(), self.getY() + m.m31());
    }
}
