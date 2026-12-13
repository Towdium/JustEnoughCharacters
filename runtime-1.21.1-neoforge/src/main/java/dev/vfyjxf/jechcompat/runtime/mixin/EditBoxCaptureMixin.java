package dev.vfyjxf.jechcompat.runtime.mixin;

import dev.vfyjxf.jechcompat.runtime.ui.RenderedUiCapture;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Captures visible EditBox widgets even when a mod (e.g. JEI GuiTextFieldFilter) invokes renderWidget directly
 * without going through AbstractWidget.render.
 */
@Mixin(EditBox.class)
public abstract class EditBoxCaptureMixin {

    @Inject(method = "renderWidget", at = @At("HEAD"))
    private void jechcompatCaptureRenderedEditBox(
            GuiGraphics guiGraphics,
            int mouseX,
            int mouseY,
            float partialTick,
            CallbackInfo ci
    ) {
        if (!RenderedUiCapture.isEnabled()) {
            return;
        }
        EditBox self = (EditBox) (Object) this;
        if (!self.visible) {
            return;
        }
        Matrix4f m = guiGraphics.pose().last().pose();
        RenderedUiCapture.recordWidget(self, self.getX() + m.m30(), self.getY() + m.m31());
    }
}
