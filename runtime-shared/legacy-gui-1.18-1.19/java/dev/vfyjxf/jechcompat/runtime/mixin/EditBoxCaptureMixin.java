package dev.vfyjxf.jechcompat.runtime.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Vector4f;
import dev.vfyjxf.jechcompat.runtime.ui.RenderedUiCapture;
import net.minecraft.client.gui.components.EditBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Captures visible EditBox widgets rendered via renderButton in MC 1.18.2 - 1.19.2. */
@Mixin(EditBox.class)
public abstract class EditBoxCaptureMixin {

    @Inject(method = "renderButton(Lcom/mojang/blaze3d/vertex/PoseStack;IIF)V", at = @At("HEAD"))
    private void jechcompatCaptureRenderedEditBox(
            PoseStack poseStack,
            int mouseX,
            int mouseY,
            float partialTick,
            CallbackInfo ci
    ) {
        if (!RenderedUiCapture.isEnabled()) return;
        EditBox self = (EditBox) (Object) this;
        if (!self.visible) return;
        Vector4f pos = new Vector4f(self.x, self.y, 0.0f, 1.0f);
        pos.transform(poseStack.last().pose());
        RenderedUiCapture.recordWidget(self, pos.x(), pos.y());
    }
}
