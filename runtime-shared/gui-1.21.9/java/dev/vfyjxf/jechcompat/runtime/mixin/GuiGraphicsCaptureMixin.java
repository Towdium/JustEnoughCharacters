package dev.vfyjxf.jechcompat.runtime.mixin;

import dev.vfyjxf.jechcompat.runtime.ui.RenderedUiCapture;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.joml.Matrix3x2fStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Captures all rendered strings and GUI items passing through vanilla GuiGraphics (MC 1.21.9+). */
@Mixin(GuiGraphics.class)
public abstract class GuiGraphicsCaptureMixin {

    @Shadow
    @Final
    private Matrix3x2fStack pose;

    @Inject(
            method = "drawString(Lnet/minecraft/client/gui/Font;Ljava/lang/String;IIIZ)V",
            at = @At("HEAD")
    )
    private void jechcompatCaptureString(
            Font font,
            String text,
            int x,
            int y,
            int color,
            boolean dropShadow,
            CallbackInfo ci
    ) {
        if (!RenderedUiCapture.isEnabled() || text == null || text.isBlank()) {
            return;
        }
        RenderedUiCapture.recordText(text, x + pose.m20(), y + pose.m21());
    }

    @Inject(
            method = "drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)V",
            at = @At("HEAD")
    )
    private void jechcompatCaptureFormattedText(
            Font font,
            FormattedCharSequence text,
            int x,
            int y,
            int color,
            boolean dropShadow,
            CallbackInfo ci
    ) {
        if (!RenderedUiCapture.isEnabled() || text == null) {
            return;
        }
        StringBuilder sb = new StringBuilder();
        text.accept((idx, style, codePoint) -> {
            sb.appendCodePoint(codePoint);
            return true;
        });
        if (!sb.isEmpty()) {
            RenderedUiCapture.recordText(sb.toString(), x + pose.m20(), y + pose.m21());
        }
    }

    /**
     * All public {@code renderItem(...)} and {@code renderFakeItem(...)} overloads in MC 1.21.9-26.1.2
     * delegate to this private 6-arg overload.
     */
    @Inject(
            method = "renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;III)V",
            at = @At("HEAD")
    )
    private void jechcompatCaptureRenderItem(
            LivingEntity entity,
            Level level,
            ItemStack stack,
            int x,
            int y,
            int seed,
            CallbackInfo ci
    ) {
        if (!RenderedUiCapture.isEnabled() || stack == null || stack.isEmpty()) {
            return;
        }
        RenderedUiCapture.recordItem(stack, x + pose.m20(), y + pose.m21());
    }
}
