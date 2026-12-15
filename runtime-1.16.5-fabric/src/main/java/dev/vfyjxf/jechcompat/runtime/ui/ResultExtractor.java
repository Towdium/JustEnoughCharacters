package dev.vfyjxf.jechcompat.runtime.ui;

import dev.vfyjxf.jechcompat.api.spec.StepSpec;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ResultExtractor {

    public static final class ExtractedResults {
        private final int count;
        private final List<String> entries;

        public ExtractedResults(int count, List<String> entries) {
            this.count = count;
            this.entries = entries;
        }

        public int count() { return count; }
        public List<String> entries() { return entries; }
    }

    private ResultExtractor() {}

    public static ExtractedResults extract(Screen screen, StepSpec.ExtractorSpec spec) {
        if (screen == null) {
            return new ExtractedResults(0, Collections.<String>emptyList());
        }
        String type = (spec == null || spec.type == null) ? "rendered_items" : spec.type.toLowerCase();
        if ("rendered_items".equals(type)) return extractRenderedItems(screen, spec);
        if ("rendered_texts".equals(type)) return extractRenderedTexts(screen, spec);
        if ("container_slots".equals(type)) return extractContainerSlots(screen, spec);
        if ("widget_texts".equals(type)) return extractWidgetTexts(screen, spec);
        if ("editbox_value".equals(type)) return extractEditBoxValue(screen);
        if ("field_collection".equals(type)) return extractFieldCollection(screen, spec != null ? spec.field : null);
        return new ExtractedResults(0, Collections.<String>emptyList());
    }

    private static ExtractedResults extractRenderedItems(Screen screen, StepSpec.ExtractorSpec spec) {
        double[] region = spec != null ? spec.region : null;
        String filter = spec != null ? spec.itemNameFilter : null;
        List<String> names = new ArrayList<String>();
        for (RenderedUiCapture.RenderedItem item : RenderedUiCapture.lastItems()) {
            if (!ScreenInspector.inRegion(screen, item.x(), item.y(), region)) continue;
            if (filter != null && !filter.trim().isEmpty() && !item.name().contains(filter)) continue;
            names.add(item.name());
        }
        return new ExtractedResults(names.size(), names);
    }

    private static ExtractedResults extractRenderedTexts(Screen screen, StepSpec.ExtractorSpec spec) {
        double[] region = spec != null ? spec.region : null;
        boolean excludeEditBox = spec == null || spec.excludeEditbox;
        Set<String> editBoxValues = new HashSet<String>();
        if (excludeEditBox) {
            for (EditBox box : ScreenInspector.collectEditBoxes(screen)) {
                String v = box.getValue();
                if (v != null && !v.trim().isEmpty()) {
                    editBoxValues.add(v.trim());
                }
            }
        }
        List<String> texts = new ArrayList<String>();
        for (RenderedUiCapture.RenderedText rt : RenderedUiCapture.lastTexts()) {
            if (!ScreenInspector.inRegion(screen, rt.x(), rt.y(), region)) continue;
            String trimmed = rt.text().trim();
            if (trimmed.isEmpty()) continue;
            if (excludeEditBox && editBoxValues.contains(trimmed)) continue;
            texts.add(trimmed);
        }
        return new ExtractedResults(texts.size(), texts);
    }

    private static ExtractedResults extractContainerSlots(Screen screen, StepSpec.ExtractorSpec spec) {
        if (screen instanceof CreativeModeInventoryScreen) {
            CreativeModeInventoryScreen creative = (CreativeModeInventoryScreen) screen;
            List<String> items = new ArrayList<String>();
            for (ItemStack stack : creative.getMenu().items) {
                if (!stack.isEmpty()) {
                    items.add(stack.getHoverName().getString());
                }
            }
            return new ExtractedResults(items.size(), items);
        }
        if (!(screen instanceof AbstractContainerScreen<?>)) {
            return new ExtractedResults(0, Collections.<String>emptyList());
        }
        AbstractContainerScreen<?> container = (AbstractContainerScreen<?>) screen;
        List<String> entries = new ArrayList<String>();
        for (Slot slot : container.getMenu().slots) {
            ItemStack stack = slot.getItem();
            if (spec != null && spec.nonEmptyOnly && stack.isEmpty()) continue;
            String name = stack.isEmpty() ? "" : stack.getHoverName().getString();
            if (spec != null && spec.itemNameFilter != null && !spec.itemNameFilter.trim().isEmpty()
                    && !name.contains(spec.itemNameFilter)) {
                continue;
            }
            entries.add(name);
        }
        return new ExtractedResults(entries.size(), entries);
    }

    private static ExtractedResults extractWidgetTexts(Screen screen, StepSpec.ExtractorSpec spec) {
        boolean excludeEditBox = spec == null || spec.excludeEditbox;
        List<String> texts = new ArrayList<String>();
        for (AbstractWidget w : ScreenInspector.collectAllWidgets(screen)) {
            if (!w.visible) continue;
            if (excludeEditBox && w instanceof EditBox) continue;
            String text = w.getMessage().getString();
            if (text != null && !text.trim().isEmpty()) {
                texts.add(text);
            }
        }
        return new ExtractedResults(texts.size(), texts);
    }

    private static ExtractedResults extractEditBoxValue(Screen screen) {
        List<EditBox> boxes = ScreenInspector.collectEditBoxes(screen);
        if (boxes.isEmpty()) {
            return new ExtractedResults(0, Collections.<String>emptyList());
        }
        String val = boxes.get(0).getValue();
        return new ExtractedResults(val.isEmpty() ? 0 : 1, Collections.singletonList(val));
    }

    private static ExtractedResults extractFieldCollection(Screen screen, String fieldPath) {
        if (fieldPath == null || fieldPath.trim().isEmpty()) {
            return new ExtractedResults(0, Collections.<String>emptyList());
        }
        Object current = screen;
        for (String part : fieldPath.split("\\.")) {
            current = readFieldOrMethod(current, part);
            if (current == null) {
                return new ExtractedResults(0, Collections.<String>emptyList());
            }
        }
        List<String> items = new ArrayList<String>();
        if (current instanceof Collection<?>) {
            for (Object o : (Collection<?>) current) {
                items.add(describeEntry(o));
            }
        } else if (current.getClass().isArray()) {
            int len = Array.getLength(current);
            for (int i = 0; i < len; i++) {
                items.add(describeEntry(Array.get(current, i)));
            }
        }
        return new ExtractedResults(items.size(), items);
    }

    private static Object readFieldOrMethod(Object target, String name) {
        if (target == null) return null;
        for (Class<?> c = target.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(target);
            } catch (NoSuchFieldException ignored) {
            } catch (Throwable ignored) {
                return null;
            }
        }
        try {
            Method m = target.getClass().getMethod(name);
            m.setAccessible(true);
            return m.invoke(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String describeEntry(Object obj) {
        if (obj == null) return "";
        if (obj instanceof ItemStack) {
            return ((ItemStack) obj).getHoverName().getString();
        }
        return String.valueOf(obj);
    }
}
