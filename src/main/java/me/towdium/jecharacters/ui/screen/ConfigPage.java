package me.towdium.jecharacters.ui.screen;

import me.towdium.jecharacters.ui.core.Rect;
import me.towdium.jecharacters.ui.core.UiContext;
import me.towdium.jecharacters.ui.render.DrawList;
import me.towdium.jecharacters.ui.render.SpriteId;

/**
 * Contract for each page hosted inside the OreUI AppShell.
 */
public interface ConfigPage {

    String id();

    String title(UiContext ctx);

    SpriteId icon();

    void onEnter(UiContext ctx);

    void layout(UiContext ctx, Rect contentArea);

    void tick(UiContext ctx, float dtSeconds);

    void render(UiContext ctx, DrawList draw, double mouseX, double mouseY);

    boolean mouseDown(UiContext ctx, double mouseX, double mouseY, int button, int mods);

    boolean mouseUp(UiContext ctx, double mouseX, double mouseY, int button, int mods);

    boolean mouseDrag(UiContext ctx, double mouseX, double mouseY, int button, double dx, double dy);

    boolean mouseScroll(UiContext ctx, double mouseX, double mouseY, double deltaY);

    boolean keyDown(UiContext ctx, int keyCode, int mods);

    boolean charTyped(UiContext ctx, char chr, int mods);
}
