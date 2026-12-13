package dev.vfyjxf.jechcompat.runtime.ui;

import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/** Universal per-frame UI render-sink capture (items, texts, visible widgets) independent of any mod UI library. */
public final class RenderedUiCapture {

    public record RenderedItem(String name, String itemId, int count, float x, float y) {}

    public record RenderedText(String text, float x, float y) {}

    public record RenderedWidget(AbstractWidget widget, float x, float y, int width, int height) {}

    private static volatile boolean enabled;

    private static List<RenderedItem> curItems = new ArrayList<>();
    private static List<RenderedText> curTexts = new ArrayList<>();
    private static List<RenderedWidget> curWidgets = new ArrayList<>();
    private static Set<Object> curWidgetSet = Collections.newSetFromMap(new IdentityHashMap<>());

    private static List<RenderedItem> lastItems = List.of();
    private static List<RenderedText> lastTexts = List.of();
    private static List<RenderedWidget> lastWidgets = List.of();

    private RenderedUiCapture() {}

    public static void setEnabled(boolean active) {
        enabled = active;
        if (!active) {
            curItems.clear();
            curTexts.clear();
            curWidgets.clear();
            curWidgetSet.clear();
            lastItems = List.of();
            lastTexts = List.of();
            lastWidgets = List.of();
        }
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static void beginFrame() {
        if (!enabled) return;
        curItems = new ArrayList<>(64);
        curTexts = new ArrayList<>(64);
        curWidgets = new ArrayList<>(16);
        curWidgetSet = Collections.newSetFromMap(new IdentityHashMap<>());
    }

    public static void endFrame() {
        if (!enabled) return;
        lastItems = curItems;
        lastTexts = curTexts;
        lastWidgets = curWidgets;
    }

    public static void recordItem(ItemStack stack, float screenX, float screenY) {
        if (!enabled || stack == null || stack.isEmpty()) return;
        String name = stack.getHoverName().getString();
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        curItems.add(new RenderedItem(name, id, stack.getCount(), screenX, screenY));
    }

    public static void recordText(String text, float screenX, float screenY) {
        if (!enabled || text == null || text.isBlank()) return;
        curTexts.add(new RenderedText(text, screenX, screenY));
    }

    public static void recordWidget(AbstractWidget widget, float screenX, float screenY) {
        if (!enabled || widget == null || !widget.visible) return;
        if (curWidgetSet.add(widget)) {
            curWidgets.add(new RenderedWidget(widget, screenX, screenY, widget.getWidth(), widget.getHeight()));
        }
    }

    public static List<RenderedItem> lastItems() {
        return lastItems;
    }

    public static List<RenderedText> lastTexts() {
        return lastTexts;
    }

    public static List<RenderedWidget> lastWidgets() {
        return lastWidgets;
    }
}
