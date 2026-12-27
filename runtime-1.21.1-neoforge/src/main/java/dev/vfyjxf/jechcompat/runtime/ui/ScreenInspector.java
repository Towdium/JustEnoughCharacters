package dev.vfyjxf.jechcompat.runtime.ui;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.vfyjxf.jechcompat.api.spec.StepSpec;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/** Library-agnostic UI inspector and locator backed by RenderedUiCapture + vanilla Screen widgets (zero mod reflection). */
public final class ScreenInspector {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public record TargetPoint(float xGui, float yGui, Object widget) {}

    private ScreenInspector() {}

    /** Collects rendered visible widgets first (including overlays like JEI/AE2/REI), then screen children/fields. */
    public static List<AbstractWidget> collectAllWidgets(Screen screen) {
        List<AbstractWidget> out = new ArrayList<>();
        if (screen == null) return out;
        Set<Object> seen = java.util.Collections.newSetFromMap(new IdentityHashMap<>());

        // 1. Live rendered widgets from the current frame (covers all overlay & custom-container widgets)
        for (RenderedUiCapture.RenderedWidget rw : RenderedUiCapture.lastWidgets()) {
            if (rw.widget() != null && seen.add(rw.widget())) {
                out.add(rw.widget());
            }
        }
        // 2. Vanilla Screen children
        for (GuiEventListener child : screen.children()) {
            if (child instanceof AbstractWidget w && seen.add(w)) {
                out.add(w);
            }
        }
        // 3. Screen fields storing AbstractWidget references
        for (Class<?> cls = screen.getClass(); cls != null && cls != Object.class; cls = cls.getSuperclass()) {
            for (Field f : cls.getDeclaredFields()) {
                if (AbstractWidget.class.isAssignableFrom(f.getType())) {
                    try {
                        f.setAccessible(true);
                        Object val = f.get(screen);
                        if (val instanceof AbstractWidget w && seen.add(w)) {
                            out.add(w);
                        }
                    } catch (Throwable ignored) {
                        // Skip inaccessible fields
                    }
                }
            }
        }
        return out;
    }

    public static List<EditBox> collectEditBoxes(Screen screen) {
        List<EditBox> boxes = new ArrayList<>();
        for (AbstractWidget w : collectAllWidgets(screen)) {
            if (w instanceof EditBox box) {
                boxes.add(box);
            }
        }
        return boxes;
    }

    public static TargetPoint resolveLocator(Screen screen, StepSpec.LocatorSpec locator) {
        if (screen == null) return null;
        if (locator == null) {
            return resolveEditBox(screen, "first", 0, null);
        }
        String type = locator.type == null ? "editbox" : locator.type.toLowerCase();
        return switch (type) {
            case "editbox" -> resolveEditBox(screen, locator.strategy, locator.index, locator.region);
            case "widget_class" -> resolveByClass(screen, locator.value, locator.index);
            case "widget_text" -> resolveByText(screen, locator.value, locator.index);
            case "blockui_pane" -> resolveBlockUiPane(screen, locator.value, locator.index);
            case "blockui_rel" -> resolveBlockUiRel(screen, locator.xPercent, locator.yPercent);
            case "field" -> resolveByField(screen, locator.value);
            case "coord" -> {
                double xp = locator.xPercent != null ? locator.xPercent : 0.5;
                double yp = locator.yPercent != null ? locator.yPercent : 0.5;
                yield new TargetPoint((float) (screen.width * xp), (float) (screen.height * yp), null);
            }
            default -> null;
        };
    }

    private static TargetPoint resolveEditBox(Screen screen, String strategy, int index, double[] region) {
        // 1. Prefer actually rendered EditBoxes so hidden vanilla boxes never shadow visible overlay/mod search boxes
        List<RenderedUiCapture.RenderedWidget> renderedBoxes = new ArrayList<>();
        for (RenderedUiCapture.RenderedWidget rw : RenderedUiCapture.lastWidgets()) {
            if (rw.widget() instanceof EditBox && inRegion(screen, rw.x() + rw.width() / 2.0f, rw.y() + rw.height() / 2.0f, region)) {
                renderedBoxes.add(rw);
            }
        }
        if (!renderedBoxes.isEmpty()) {
            RenderedUiCapture.RenderedWidget chosen = pickRenderedWidget(renderedBoxes, strategy, index);
            if (chosen != null) {
                float cx = chosen.x() + Math.max(1, chosen.width()) / 2.0f;
                float cy = chosen.y() + Math.max(1, chosen.height()) / 2.0f;
                return new TargetPoint(cx, cy, chosen.widget());
            }
        }

        // 2. Real EditBox children/fields on the screen (e.g. Modonomicon BookSearchScreen's searchField)
        List<EditBox> boxes = new ArrayList<>();
        for (EditBox b : collectEditBoxes(screen)) {
            float cx = b.getX() + Math.max(1, b.getWidth()) / 2.0f;
            float cy = b.getY() + Math.max(1, b.getHeight()) / 2.0f;
            if (inRegion(screen, cx, cy, region)) {
                boxes.add(b);
            }
        }
        if (!boxes.isEmpty()) {
            String strat = strategy == null ? "first" : strategy.toLowerCase();
            EditBox chosen = switch (strat) {
                case "last" -> boxes.get(boxes.size() - 1);
                case "rightmost" -> boxes.stream().max(Comparator.comparingInt(AbstractWidget::getX)).orElse(boxes.get(0));
                case "leftmost" -> boxes.stream().min(Comparator.comparingInt(AbstractWidget::getX)).orElse(boxes.get(0));
                case "focused" -> boxes.stream().filter(EditBox::isFocused).findFirst().orElse(boxes.get(0));
                case "index" -> (index >= 0 && index < boxes.size()) ? boxes.get(index) : null;
                default -> boxes.stream().filter(w -> w.visible).findFirst().orElse(boxes.get(0));
            };
            return chosen != null ? centerOf(chosen) : null;
        }

        // 3. Fallback for custom non-EditBox search widgets (e.g. Ars Nouveau SearchBar, Patchouli, LDLib), excluding buttons
        List<RenderedUiCapture.RenderedWidget> customBoxes = new ArrayList<>();
        for (RenderedUiCapture.RenderedWidget rw : RenderedUiCapture.lastWidgets()) {
            if (rw.widget() instanceof net.minecraft.client.gui.components.AbstractButton) {
                continue;
            }
            String cls = rw.widget().getClass().getSimpleName().toLowerCase();
            if (!cls.contains("button")
                    && (cls.contains("search") || cls.contains("textfield") || cls.contains("textbox") || cls.contains("input"))
                    && inRegion(screen, rw.x() + rw.width() / 2.0f, rw.y() + rw.height() / 2.0f, region)) {
                customBoxes.add(rw);
            }
        }
        if (!customBoxes.isEmpty()) {
            RenderedUiCapture.RenderedWidget chosen = pickRenderedWidget(customBoxes, strategy, index);
            if (chosen != null) {
                float cx = chosen.x() + Math.max(1, chosen.width()) / 2.0f;
                float cy = chosen.y() + Math.max(1, chosen.height()) / 2.0f;
                return new TargetPoint(cx, cy, chosen.widget());
            }
        }
        return null;
    }

    private static RenderedUiCapture.RenderedWidget pickRenderedWidget(
            List<RenderedUiCapture.RenderedWidget> list,
            String strategy,
            int index
    ) {
        String strat = strategy == null ? "first" : strategy.toLowerCase();
        return switch (strat) {
            case "last" -> list.get(list.size() - 1);
            case "rightmost" -> list.stream().max(Comparator.comparingDouble(RenderedUiCapture.RenderedWidget::x)).orElse(list.get(0));
            case "leftmost" -> list.stream().min(Comparator.comparingDouble(RenderedUiCapture.RenderedWidget::x)).orElse(list.get(0));
            case "focused" -> list.stream().filter(rw -> rw.widget().isFocused()).findFirst().orElse(list.get(0));
            case "index" -> (index >= 0 && index < list.size()) ? list.get(index) : null;
            default -> list.get(0);
        };
    }

    public static boolean inRegion(Screen screen, float x, float y, double[] region) {
        if (region == null || region.length < 4 || screen == null || screen.width <= 0 || screen.height <= 0) {
            return true;
        }
        double nx = x / (double) screen.width;
        double ny = y / (double) screen.height;
        return nx >= region[0] && ny >= region[1] && nx <= region[2] && ny <= region[3];
    }

    private static TargetPoint resolveByClass(Screen screen, String classSubstr, int index) {
        if (classSubstr == null || classSubstr.isBlank()) return null;
        List<AbstractWidget> matches = new ArrayList<>();
        for (AbstractWidget w : collectAllWidgets(screen)) {
            if (w.getClass().getName().contains(classSubstr) || w.getClass().getSimpleName().contains(classSubstr)) {
                matches.add(w);
            }
        }
        if (index < 0 || index >= matches.size()) return null;
        return centerOf(matches.get(index));
    }

    private static TargetPoint resolveByText(Screen screen, String textSubstr, int index) {
        if (textSubstr == null || textSubstr.isBlank()) return null;
        List<AbstractWidget> matches = new ArrayList<>();
        for (AbstractWidget w : collectAllWidgets(screen)) {
            String msg = w.getMessage() != null ? w.getMessage().getString() : "";
            if (msg != null && msg.contains(textSubstr)) {
                matches.add(w);
            }
        }
        if (index < 0 || index >= matches.size()) return null;
        return centerOf(matches.get(index));
    }

    private static TargetPoint resolveByField(Screen screen, String fieldName) {
        if (fieldName == null || fieldName.isBlank()) return null;
        for (Class<?> cls = screen.getClass(); cls != null && cls != Object.class; cls = cls.getSuperclass()) {
            try {
                Field f = cls.getDeclaredField(fieldName);
                f.setAccessible(true);
                Object val = f.get(screen);
                if (val instanceof AbstractWidget w) {
                    return centerOf(w);
                }
            } catch (NoSuchFieldException ignored) {
                // Keep walking superclass
            } catch (Throwable ignored) {
                return null;
            }
        }
        return null;
    }

    private static TargetPoint centerOf(AbstractWidget w) {
        float cx = w.getX() + Math.max(1, w.getWidth()) / 2.0f;
        float cy = w.getY() + Math.max(1, w.getHeight()) / 2.0f;
        return new TargetPoint(cx, cy, w);
    }

    private static TargetPoint resolveBlockUiPane(Screen screen, String paneId, int index) {
        if (screen == null || paneId == null || paneId.isBlank()) return null;
        if (!"com.ldtteam.blockui.BOScreen".equals(screen.getClass().getName())) return null;
        try {
            Object window = readField(screen, "window");
            double renderScale = ((Number) readField(screen, "renderScale")).doubleValue();
            double mcScale = ((Number) readField(screen, "mcScale")).doubleValue();
            double originX = ((Number) readField(screen, "x")).doubleValue();
            double originY = ((Number) readField(screen, "y")).doubleValue();
            if (window == null || renderScale <= 0 || mcScale <= 0) return null;

            List<Object> matches = new ArrayList<>();
            collectBlockUiPanes(window, paneId, matches);
            if (index < 0 || index >= matches.size()) {
                return null;
            }
            Object pane = matches.get(index);
            double[] abs = computeBlockUiAbsoluteOrigin(pane, window);
            int w = ((Number) pane.getClass().getMethod("getWidth").invoke(pane)).intValue();
            int h = ((Number) pane.getClass().getMethod("getHeight").invoke(pane)).intValue();
            double cx = abs[0] + Math.max(1, w) / 2.0;
            double cy = abs[1] + Math.max(1, h) / 2.0;
            float guiX = (float) ((cx * renderScale + originX) / mcScale);
            float guiY = (float) ((cy * renderScale + originY) / mcScale);
            return new TargetPoint(guiX, guiY, pane);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void collectBlockUiPanes(Object pane, String targetId, List<Object> out) throws Exception {
        if (pane == null) return;
        Boolean visible = (Boolean) pane.getClass().getMethod("isVisible").invoke(pane);
        if (visible != null && !visible) return;
        String id = (String) pane.getClass().getMethod("getID").invoke(pane);
        if (targetId.equals(id)) {
            out.add(pane);
        }
        try {
            Object childrenObj = pane.getClass().getMethod("getChildren").invoke(pane);
            if (childrenObj instanceof List<?> children) {
                for (Object child : children) {
                    collectBlockUiPanes(child, targetId, out);
                }
            }
        } catch (NoSuchMethodException ignored) {
            // Leaf pane
        }
    }

    private static double[] computeBlockUiAbsoluteOrigin(Object pane, Object window) throws Exception {
        double ax = 0;
        double ay = 0;
        Object cur = pane;
        int guard = 0;
        while (cur != null && cur != window && guard++ < 32) {
            ax += ((Number) cur.getClass().getMethod("getX").invoke(cur)).intValue();
            ay += ((Number) cur.getClass().getMethod("getY").invoke(cur)).intValue();
            try {
                cur = cur.getClass().getMethod("getParent").invoke(cur);
            } catch (NoSuchMethodException e) {
                cur = readField(cur, "parent");
            }
        }
        return new double[]{ax, ay};
    }

    private static TargetPoint resolveBlockUiRel(Screen screen, Double xRel, Double yRel) {
        if (screen == null || xRel == null || yRel == null) return null;
        if (!"com.ldtteam.blockui.BOScreen".equals(screen.getClass().getName())) return null;
        try {
            double renderScale = ((Number) readField(screen, "renderScale")).doubleValue();
            double mcScale = ((Number) readField(screen, "mcScale")).doubleValue();
            double originX = ((Number) readField(screen, "x")).doubleValue();
            double originY = ((Number) readField(screen, "y")).doubleValue();
            if (renderScale <= 0 || mcScale <= 0) return null;
            float guiX = (float) ((xRel * renderScale + originX) / mcScale);
            float guiY = (float) ((yRel * renderScale + originY) / mcScale);
            return new TargetPoint(guiX, guiY, null);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Object readField(Object obj, String fieldName) throws Exception {
        for (Class<?> cls = obj.getClass(); cls != null && cls != Object.class; cls = cls.getSuperclass()) {
            try {
                Field f = cls.getDeclaredField(fieldName);
                f.setAccessible(true);
                return f.get(obj);
            } catch (NoSuchFieldException ignored) {
            }
        }
        return null;
    }

    public static String dumpTreeJson(Screen screen) {
        JsonObject root = new JsonObject();
        if (screen == null) {
            root.addProperty("screen", "null");
            return GSON.toJson(root);
        }
        root.addProperty("screenClass", screen.getClass().getName());
        root.addProperty("title", screen.getTitle().getString());
        root.addProperty("width", screen.width);
        root.addProperty("height", screen.height);

        JsonArray renderedWidgetsArr = new JsonArray();
        for (RenderedUiCapture.RenderedWidget rw : RenderedUiCapture.lastWidgets()) {
            AbstractWidget w = rw.widget();
            JsonObject obj = new JsonObject();
            obj.addProperty("class", w.getClass().getName());
            obj.addProperty("x", rw.x());
            obj.addProperty("y", rw.y());
            obj.addProperty("rx", screen.width > 0 ? Math.round((rw.x() / screen.width) * 1000.0) / 1000.0 : 0.0);
            obj.addProperty("ry", screen.height > 0 ? Math.round((rw.y() / screen.height) * 1000.0) / 1000.0 : 0.0);
            obj.addProperty("width", rw.width());
            obj.addProperty("height", rw.height());
            obj.addProperty("focused", w.isFocused());
            obj.addProperty("message", w.getMessage() != null ? w.getMessage().getString() : "");
            if (w instanceof EditBox box) {
                obj.addProperty("editBoxValue", box.getValue());
            }
            renderedWidgetsArr.add(obj);
        }
        root.add("renderedWidgets", renderedWidgetsArr);

        List<RenderedUiCapture.RenderedItem> items = RenderedUiCapture.lastItems();
        root.addProperty("renderedItemsCount", items.size());
        JsonArray itemsSample = new JsonArray();
        for (int i = 0; i < Math.min(items.size(), 40); i++) {
            RenderedUiCapture.RenderedItem it = items.get(i);
            JsonObject io = new JsonObject();
            io.addProperty("name", it.name());
            io.addProperty("id", it.itemId());
            io.addProperty("rx", screen.width > 0 ? Math.round((it.x() / screen.width) * 1000.0) / 1000.0 : 0.0);
            io.addProperty("ry", screen.height > 0 ? Math.round((it.y() / screen.height) * 1000.0) / 1000.0 : 0.0);
            itemsSample.add(io);
        }
        root.add("renderedItemsSample", itemsSample);

        List<RenderedUiCapture.RenderedText> texts = RenderedUiCapture.lastTexts();
        root.addProperty("renderedTextsCount", texts.size());
        JsonArray textsSample = new JsonArray();
        for (int i = 0; i < Math.min(texts.size(), 40); i++) {
            RenderedUiCapture.RenderedText rt = texts.get(i);
            JsonObject to = new JsonObject();
            to.addProperty("text", rt.text());
            to.addProperty("rx", screen.width > 0 ? Math.round((rt.x() / screen.width) * 1000.0) / 1000.0 : 0.0);
            to.addProperty("ry", screen.height > 0 ? Math.round((rt.y() / screen.height) * 1000.0) / 1000.0 : 0.0);
            textsSample.add(to);
        }
        root.add("renderedTextsSample", textsSample);

        if (screen instanceof AbstractContainerScreen<?> containerScreen) {
            JsonArray slotsArr = new JsonArray();
            for (Slot s : containerScreen.getMenu().slots) {
                if (!s.getItem().isEmpty()) {
                    JsonObject so = new JsonObject();
                    so.addProperty("index", s.index);
                    so.addProperty("item", s.getItem().getHoverName().getString());
                    so.addProperty("count", s.getItem().getCount());
                    slotsArr.add(so);
                }
            }
            root.add("nonEmptySlots", slotsArr);
        }
        return GSON.toJson(root);
    }
}
