package me.towdium.jecharacters.ui.render;

/**
 * Deterministic Z-ordered render layers so geometry and text can be batched cleanly
 * within each layer without breaking overlapping UI elements.
 */
public enum RenderLayer {
    BACKGROUND,
    SURFACE,
    CONTROL,
    CONTROL_RAISED,
    POPUP,
    MODAL,
    TOAST,
    TOOLTIP
}
