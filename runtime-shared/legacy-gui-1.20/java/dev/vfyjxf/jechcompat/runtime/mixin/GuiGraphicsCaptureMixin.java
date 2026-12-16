package dev.vfyjxf.jechcompat.runtime.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.vfyjxf.jechcompat.runtime.ui.RenderedUiCapture;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTextTooltip;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Field;
import java.util.List;

/** Captures rendered strings and tooltips passing through GuiGraphics in MC 1.20.1. */
@Mixin(GuiGraphics.class)
public abstract class GuiGraphicsCaptureMixin {

    @Shadow
    @Final
    private PoseStack pose;

    @Inject(
            method = "drawString(Lnet/minecraft/client/gui/Font;Ljava/lang/String;IIIZ)I",
            at = @At("HEAD")
    )
    private void jechcompatCaptureString(
            Font font,
            String text,
            int x,
            int y,
            int color,
            boolean dropShadow,
            CallbackInfoReturnable<Integer> cir
    ) {
        if (!RenderedUiCapture.isEnabled() || text == null || text.isBlank()) return;
        Matrix4f m = pose.last().pose();
        RenderedUiCapture.recordText(text, x * m.m00() + m.m30(), y * m.m11() + m.m31());
    }

    @Inject(
            method = "drawString(Lnet/minecraft/client/gui/Font;Ljava/lang/String;FFIZ)I",
            at = @At("HEAD"),
            require = 0,
            remap = false
    )
    private void jechcompatCaptureStringFloat(
            Font font,
            String text,
            float x,
            float y,
            int color,
            boolean dropShadow,
            CallbackInfoReturnable<Integer> cir
    ) {
        if (!RenderedUiCapture.isEnabled() || text == null || text.isBlank()) return;
        Matrix4f m = pose.last().pose();
        RenderedUiCapture.recordText(text, x * m.m00() + m.m30(), y * m.m11() + m.m31());
    }

    @Inject(
            method = "drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)I",
            at = @At("HEAD")
    )
    private void jechcompatCaptureFormattedText(
            Font font,
            FormattedCharSequence text,
            int x,
            int y,
            int color,
            boolean dropShadow,
            CallbackInfoReturnable<Integer> cir
    ) {
        if (!RenderedUiCapture.isEnabled() || text == null) return;
        StringBuilder sb = new StringBuilder();
        text.accept((idx, style, codePoint) -> {
            sb.appendCodePoint(codePoint);
            return true;
        });
        if (!sb.isEmpty()) {
            Matrix4f m = pose.last().pose();
            RenderedUiCapture.recordText(sb.toString(), x + m.m30(), y + m.m31());
        }
    }

    @Inject(
            method = "renderTooltipInternal(Lnet/minecraft/client/gui/Font;Ljava/util/List;IILnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;)V",
            at = @At("HEAD")
    )
    private void jechcompatCaptureTooltip(
            Font font,
            List<ClientTooltipComponent> components,
            int x,
            int y,
            ClientTooltipPositioner positioner,
            CallbackInfo ci
    ) {
        if (!RenderedUiCapture.isEnabled() || components == null || components.isEmpty()) return;
        int dy = 0;
        for (ClientTooltipComponent comp : components) {
            if (comp instanceof ClientTextTooltip textTooltip) {
                try {
                    Field field = ClientTextTooltip.class.getDeclaredField("text");
                    field.setAccessible(true);
                    Object seqObj = field.get(textTooltip);
                    if (seqObj instanceof FormattedCharSequence seq) {
                        StringBuilder sb = new StringBuilder();
                        seq.accept((idx, style, codePoint) -> {
                            sb.appendCodePoint(codePoint);
                            return true;
                        });
                        if (!sb.isEmpty()) {
                            RenderedUiCapture.recordText(sb.toString(), x, y + dy);
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
            dy += comp.getHeight();
        }
    }
}
