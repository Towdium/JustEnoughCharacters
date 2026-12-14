package dev.vfyjxf.jechcompat.runtime.mixin;

import net.minecraft.client.renderer.state.gui.GuiTextRenderState;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GuiTextRenderState.class)
public interface GuiTextRenderStateAccessor {

    @Accessor("text")
    FormattedCharSequence jechcompat$getText();

    @Accessor("x")
    int jechcompat$getX();

    @Accessor("y")
    int jechcompat$getY();
}
