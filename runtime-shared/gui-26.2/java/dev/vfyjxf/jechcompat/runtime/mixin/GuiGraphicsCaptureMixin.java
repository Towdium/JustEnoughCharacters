package dev.vfyjxf.jechcompat.runtime.mixin;

import dev.vfyjxf.jechcompat.runtime.ui.RenderedUiCapture;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.joml.Matrix3x2fStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Captures rendered strings and GUI items passing through GuiGraphicsExtractor (MC 26.2+). */
@Mixin(GuiGraphicsExtractor.class)
public abstract class GuiGraphicsCaptureMixin {

    @Shadow
    public abstract Matrix3x2fStack pose();

    @Inject(
            method = "text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)V",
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
            Matrix3x2fStack p = pose();
            RenderedUiCapture.recordText(sb.toString(), x + p.m20(), y + p.m21());
        }
    }

    /**
     * All public {@code item(...)} and {@code fakeItem(...)} overloads in MC 26.2+ delegate to this
     * private 6-arg overload.
     */
    @Inject(
            method = "item(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;III)V",
            at = @At("HEAD")
    )
    private void jechcompatCaptureItem(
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
        Matrix3x2fStack p = pose();
        RenderedUiCapture.recordItem(stack, x + p.m20(), y + p.m21());
    }
}
