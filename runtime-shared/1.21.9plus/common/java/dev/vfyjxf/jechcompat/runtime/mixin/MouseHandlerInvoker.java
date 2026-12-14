package dev.vfyjxf.jechcompat.runtime.mixin;

import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Remapping-safe invoker and cursor-position accessor for MouseHandler (MC 1.21.9+). */
@Mixin(MouseHandler.class)
public interface MouseHandlerInvoker {

    @Accessor("xpos")
    void jechcompat$setXpos(double xpos);

    @Accessor("ypos")
    void jechcompat$setYpos(double ypos);

    @Invoker("onButton")
    void jechcompat$onButton(long window, MouseButtonInfo buttonInfo, int action);
}
