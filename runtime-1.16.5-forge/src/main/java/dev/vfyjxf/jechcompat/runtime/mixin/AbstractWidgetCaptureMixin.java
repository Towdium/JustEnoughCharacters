package dev.vfyjxf.jechcompat.runtime.mixin;

import com.mojang.blaze3d.matrix.MatrixStack;
import dev.vfyjxf.jechcompat.runtime.ui.RenderedUiCapture;
import net.minecraft.client.gui.widget.Widget;
import net.minecraft.util.math.vector.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Widget.class)
public abstract class AbstractWidgetCaptureMixin {

    @Inject(method = "render(Lcom/mojang/blaze3d/matrix/MatrixStack;IIF)V", at = @At("HEAD"))
    private void jechcompatCaptureRenderedWidget(MatrixStack poseStack, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        if (!RenderedUiCapture.isEnabled()) return;
        Widget self = (Widget) (Object) this;
        if (!self.visible) return;
        Vector4f pos = new Vector4f(self.x, self.y, 0.0f, 1.0f);
        pos.transform(poseStack.last().pose());
        RenderedUiCapture.recordWidget(self, pos.x(), pos.y());
    }
}
