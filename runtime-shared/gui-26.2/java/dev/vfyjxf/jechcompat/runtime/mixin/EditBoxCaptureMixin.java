package dev.vfyjxf.jechcompat.runtime.mixin;

import dev.vfyjxf.jechcompat.runtime.ui.RenderedUiCapture;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import org.joml.Matrix3x2fStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Captures visible EditBox widgets even when rendered directly via extractWidgetRenderState (MC 26.2+). */
@Mixin(EditBox.class)
public abstract class EditBoxCaptureMixin {

    @Inject(method = "extractWidgetRenderState", at = @At("HEAD"))
    private void jechcompatCaptureRenderedEditBox(
            GuiGraphicsExtractor guiGraphics,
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
        Matrix3x2fStack m = guiGraphics.pose();
        RenderedUiCapture.recordWidget(self, self.getX() + m.m20(), self.getY() + m.m21());
    }
}
