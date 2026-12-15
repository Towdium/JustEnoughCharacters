package dev.vfyjxf.jechcompat.runtime.ui;

import net.minecraft.client.gui.widget.Widget;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

public final class RenderedUiCapture {

    public static final class RenderedItem {
        private final String name;
        private final String itemId;
        private final int count;
        private final float x;
        private final float y;

        public RenderedItem(String name, String itemId, int count, float x, float y) {
            this.name = name;
            this.itemId = itemId;
            this.count = count;
            this.x = x;
            this.y = y;
        }

        public String name() { return name; }
        public String itemId() { return itemId; }
        public int count() { return count; }
        public float x() { return x; }
        public float y() { return y; }
    }

    public static final class RenderedText {
        private final String text;
        private final float x;
        private final float y;

        public RenderedText(String text, float x, float y) {
            this.text = text;
            this.x = x;
            this.y = y;
        }

        public String text() { return text; }
        public float x() { return x; }
        public float y() { return y; }
    }

    public static final class RenderedWidget {
        private final Widget widget;
        private final float x;
        private final float y;
        private final int width;
        private final int height;

        public RenderedWidget(Widget widget, float x, float y, int width, int height) {
            this.widget = widget;
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }

        public Widget widget() { return widget; }
        public float x() { return x; }
        public float y() { return y; }
        public int width() { return width; }
        public int height() { return height; }
    }

    private static volatile boolean enabled;

    private static List<RenderedItem> curItems = new ArrayList<RenderedItem>();
    private static List<RenderedText> curTexts = new ArrayList<RenderedText>();
    private static List<RenderedWidget> curWidgets = new ArrayList<RenderedWidget>();
    private static Set<Object> curWidgetSet = Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());

    private static List<RenderedItem> lastItems = Collections.emptyList();
    private static List<RenderedText> lastTexts = Collections.emptyList();
    private static List<RenderedWidget> lastWidgets = Collections.emptyList();

    private RenderedUiCapture() {}

    public static void setEnabled(boolean active) {
        enabled = active;
        if (!active) {
            curItems.clear();
            curTexts.clear();
            curWidgets.clear();
            curWidgetSet.clear();
            lastItems = Collections.emptyList();
            lastTexts = Collections.emptyList();
            lastWidgets = Collections.emptyList();
        }
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static void beginFrame() {
        if (!enabled) return;
        curItems = new ArrayList<RenderedItem>(64);
        curTexts = new ArrayList<RenderedText>(64);
        curWidgets = new ArrayList<RenderedWidget>(16);
        curWidgetSet = Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());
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
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(stack.getItem());
        String id = key != null ? key.toString() : "unknown";
        curItems.add(new RenderedItem(name, id, stack.getCount(), screenX, screenY));
    }

    public static void recordText(String text, float screenX, float screenY) {
        if (!enabled || text == null || text.trim().isEmpty()) return;
        curTexts.add(new RenderedText(text, screenX, screenY));
    }

    public static void recordWidget(Widget widget, float screenX, float screenY) {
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
