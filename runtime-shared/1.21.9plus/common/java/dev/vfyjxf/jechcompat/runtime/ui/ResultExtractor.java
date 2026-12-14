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
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Library-agnostic L3 result extractor using universal GuiGraphics render capture + vanilla containers. */
public final class ResultExtractor {

    public record ExtractedResults(int count, List<String> entries) {}

    private ResultExtractor() {}

    public static ExtractedResults extract(Screen screen, StepSpec.ExtractorSpec spec) {
        if (screen == null) {
            return new ExtractedResults(0, List.of());
        }
        String type = (spec == null || spec.type == null) ? "rendered_items" : spec.type.toLowerCase();
        return switch (type) {
            case "rendered_items" -> extractRenderedItems(screen, spec);
            case "rendered_texts" -> extractRenderedTexts(screen, spec);
            case "container_slots" -> extractContainerSlots(screen, spec);
            case "widget_texts" -> extractWidgetTexts(screen, spec);
            case "editbox_value" -> extractEditBoxValue(screen);
            case "field_collection" -> extractFieldCollection(screen, spec != null ? spec.field : null);
            default -> new ExtractedResults(0, List.of());
        };
    }

    /** Extracts all ItemStacks rendered via GuiGraphics.renderItem/renderFakeItem in the optional screen region. */
    private static ExtractedResults extractRenderedItems(Screen screen, StepSpec.ExtractorSpec spec) {
        double[] region = spec != null ? spec.region : null;
        String filter = spec != null ? spec.itemNameFilter : null;
        List<String> names = new ArrayList<>();
        for (RenderedUiCapture.RenderedItem item : RenderedUiCapture.lastItems()) {
            if (!ScreenInspector.inRegion(screen, item.x(), item.y(), region)) {
                continue;
            }
            if (filter != null && !filter.isBlank() && !item.name().contains(filter)) {
                continue;
            }
            names.add(item.name());
        }
        return new ExtractedResults(names.size(), names);
    }

    /** Extracts all strings rendered via GuiGraphics.drawString in the optional screen region. */
    private static ExtractedResults extractRenderedTexts(Screen screen, StepSpec.ExtractorSpec spec) {
        double[] region = spec != null ? spec.region : null;
        boolean excludeEditBox = spec == null || spec.excludeEditbox;
        Set<String> editBoxValues = new HashSet<>();
        if (excludeEditBox) {
            for (EditBox box : ScreenInspector.collectEditBoxes(screen)) {
                String v = box.getValue();
                if (v != null && !v.isBlank()) {
                    editBoxValues.add(v.trim());
                }
            }
        }
        List<String> texts = new ArrayList<>();
        for (RenderedUiCapture.RenderedText rt : RenderedUiCapture.lastTexts()) {
            if (!ScreenInspector.inRegion(screen, rt.x(), rt.y(), region)) {
                continue;
            }
            String trimmed = rt.text().trim();
            if (trimmed.isEmpty()) continue;
            if (excludeEditBox && editBoxValues.contains(trimmed)) continue;
            texts.add(trimmed);
        }
        return new ExtractedResults(texts.size(), texts);
    }

    private static ExtractedResults extractContainerSlots(Screen screen, StepSpec.ExtractorSpec spec) {
        if (screen instanceof CreativeModeInventoryScreen creative) {
            List<String> items = new ArrayList<>();
            for (ItemStack stack : creative.getMenu().items) {
                if (!stack.isEmpty()) {
                    items.add(stack.getHoverName().getString());
                }
            }
            return new ExtractedResults(items.size(), items);
        }
        if (!(screen instanceof AbstractContainerScreen<?> container)) {
            return new ExtractedResults(0, List.of());
        }
        List<String> entries = new ArrayList<>();
        for (Slot slot : container.getMenu().slots) {
            ItemStack stack = slot.getItem();
            if (spec != null && spec.nonEmptyOnly && stack.isEmpty()) {
                continue;
            }
            String name = stack.isEmpty() ? "" : stack.getHoverName().getString();
            if (spec != null && spec.itemNameFilter != null && !spec.itemNameFilter.isBlank()
                    && !name.contains(spec.itemNameFilter)) {
                continue;
            }
            entries.add(name);
        }
        return new ExtractedResults(entries.size(), entries);
    }

    private static ExtractedResults extractWidgetTexts(Screen screen, StepSpec.ExtractorSpec spec) {
        boolean excludeEditBox = spec == null || spec.excludeEditbox;
        List<String> texts = new ArrayList<>();
        for (AbstractWidget w : ScreenInspector.collectAllWidgets(screen)) {
            if (!w.visible) continue;
            if (excludeEditBox && w instanceof EditBox) continue;
            String text = w.getMessage().getString();
            if (text != null && !text.isBlank()) {
                texts.add(text);
            }
        }
        return new ExtractedResults(texts.size(), texts);
    }

    private static ExtractedResults extractEditBoxValue(Screen screen) {
        List<EditBox> boxes = ScreenInspector.collectEditBoxes(screen);
        if (boxes.isEmpty()) {
            return new ExtractedResults(0, List.of());
        }
        String val = boxes.get(0).getValue();
        return new ExtractedResults(val.isEmpty() ? 0 : 1, List.of(val));
    }

    private static ExtractedResults extractFieldCollection(Screen screen, String fieldPath) {
        if (fieldPath == null || fieldPath.isBlank()) {
            return new ExtractedResults(0, List.of());
        }
        Object current = screen;
        for (String part : fieldPath.split("\\.")) {
            current = readFieldOrMethod(current, part);
            if (current == null) {
                return new ExtractedResults(0, List.of());
            }
        }
        List<String> items = new ArrayList<>();
        if (current instanceof Collection<?> col) {
            for (Object o : col) {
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
                // continue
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
        if (obj instanceof ItemStack stack) {
            return stack.getHoverName().getString();
        }
        return String.valueOf(obj);
    }
}
