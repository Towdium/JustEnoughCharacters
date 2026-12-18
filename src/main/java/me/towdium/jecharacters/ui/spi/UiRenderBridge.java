package me.towdium.jecharacters.ui.spi;

import me.towdium.jecharacters.ui.render.RenderBatcher;
import me.towdium.jecharacters.ui.render.RgbaImage;

/**
 * Platform/version SPI for uploading the runtime-packed sprite atlas and executing batched draw commands.
 */
public interface UiRenderBridge {

    /**
     * Uploads an RGBA atlas texture to the GPU using nearest-neighbor filtering.
     */
    AtlasHandle uploadAtlas(String debugName, RgbaImage atlasImage);

    /**
     * Releases a previously uploaded atlas texture handle.
     */
    void destroyAtlas(AtlasHandle handle);

    /**
     * Submits a compiled, scissor-grouped batch plan for the current frame.
     *
     * @param context platform frame handle (e.g. GuiGraphics / PoseStack wrapper, or null in headless tests)
     * @param atlas   the single active runtime sprite atlas handle
     * @param frame   batched draw commands for the current frame
     */
    void submitFrame(Object context, AtlasHandle atlas, RenderBatcher.CompiledFrame frame);

    /**
     * Opaque handle to a GPU texture owned by the platform SPI.
     */
    interface AtlasHandle {
        int width();

        int height();

        boolean isValid();
    }
}
