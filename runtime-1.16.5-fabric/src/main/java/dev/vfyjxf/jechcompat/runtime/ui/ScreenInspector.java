package dev.vfyjxf.jechcompat.runtime.ui;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.vfyjxf.jechcompat.api.spec.StepSpec;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

public final class ScreenInspector {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static final class TargetPoint {
        private final float xGui;
        private final float yGui;
        private final Object widget;

        public TargetPoint(float xGui, float yGui, Object widget) {
            this.xGui = xGui;
            this.yGui = yGui;
            this.widget = widget;
        }

        public float xGui() { return xGui; }
        public float yGui() { return yGui; }
        public Object widget() { return widget; }
    }

    private ScreenInspector() {}

    public static List<AbstractWidget> collectAllWidgets(Screen screen) {
        List<AbstractWidget> out = new ArrayList<AbstractWidget>();
        if (screen == null) return out;
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());

        for (RenderedUiCapture.RenderedWidget rw : RenderedUiCapture.lastWidgets()) {
            if (rw.widget() != null && seen.add(rw.widget())) {
                out.add(rw.widget());
            }
        }
        for (GuiEventListener child : screen.children()) {
            if (child instanceof AbstractWidget && seen.add(child)) {
                out.add((AbstractWidget) child);
            }
        }
        for (Class<?> cls = screen.getClass(); cls != null && cls != Object.class; cls = cls.getSuperclass()) {
            for (Field f : cls.getDeclaredFields()) {
                if (AbstractWidget.class.isAssignableFrom(f.getType())) {
                    try {
                        f.setAccessible(true);
                        Object val = f.get(screen);
                        if (val instanceof AbstractWidget && seen.add(val)) {
                            out.add((AbstractWidget) val);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        return out;
    }

    public static List<EditBox> collectEditBoxes(Screen screen) {
        List<EditBox> boxes = new ArrayList<EditBox>();
        for (AbstractWidget w : collectAllWidgets(screen)) {
            if (w instanceof EditBox) {
                boxes.add((EditBox) w);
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
        if ("editbox".equals(type)) return resolveEditBox(screen, locator.strategy, locator.index, locator.region);
        if ("widget_class".equals(type)) return resolveByClass(screen, locator.value, locator.index);
        if ("widget_text".equals(type)) return resolveByText(screen, locator.value, locator.index);
        if ("field".equals(type)) return resolveByField(screen, locator.value);
        if ("coord".equals(type)) {
            double xp = locator.xPercent != null ? locator.xPercent.doubleValue() : 0.5;
            double yp = locator.yPercent != null ? locator.yPercent.doubleValue() : 0.5;
            return new TargetPoint((float) (screen.width * xp), (float) (screen.height * yp), null);
        }
        return null;
    }

    private static TargetPoint resolveEditBox(Screen screen, String strategy, int index, double[] region) {
        List<RenderedUiCapture.RenderedWidget> renderedBoxes = new ArrayList<RenderedUiCapture.RenderedWidget>();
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

        List<EditBox> boxes = new ArrayList<EditBox>();
        for (EditBox b : collectEditBoxes(screen)) {
            float cx = b.x + Math.max(1, b.getWidth()) / 2.0f;
            float cy = b.y + Math.max(1, b.getHeight()) / 2.0f;
            if (inRegion(screen, cx, cy, region)) {
                boxes.add(b);
            }
        }
        if (!boxes.isEmpty()) {
            String strat = strategy == null ? "first" : strategy.toLowerCase();
            EditBox chosen;
            if ("last".equals(strat)) {
                chosen = boxes.get(boxes.size() - 1);
            } else if ("rightmost".equals(strat)) {
                chosen = Collections.max(boxes, Comparator.comparingInt(b -> b.x));
            } else if ("leftmost".equals(strat)) {
                chosen = Collections.min(boxes, Comparator.comparingInt(b -> b.x));
            } else if ("focused".equals(strat)) {
                chosen = boxes.stream().filter(AbstractWidget::isFocused).findFirst().orElse(boxes.get(0));
            } else if ("index".equals(strat)) {
                chosen = (index >= 0 && index < boxes.size()) ? boxes.get(index) : null;
            } else {
                chosen = boxes.stream().filter(w -> w.visible).findFirst().orElse(boxes.get(0));
            }
            return chosen != null ? centerOf(chosen) : null;
        }

        List<RenderedUiCapture.RenderedWidget> customBoxes = new ArrayList<RenderedUiCapture.RenderedWidget>();
        for (RenderedUiCapture.RenderedWidget rw : RenderedUiCapture.lastWidgets()) {
            if (rw.widget() instanceof AbstractButton) continue;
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
        if ("last".equals(strat)) return list.get(list.size() - 1);
        if ("rightmost".equals(strat)) return Collections.max(list, Comparator.comparingDouble(RenderedUiCapture.RenderedWidget::x));
        if ("leftmost".equals(strat)) return Collections.min(list, Comparator.comparingDouble(RenderedUiCapture.RenderedWidget::x));
        if ("focused".equals(strat)) return list.stream().filter(rw -> rw.widget().isFocused()).findFirst().orElse(list.get(0));
        if ("index".equals(strat)) return (index >= 0 && index < list.size()) ? list.get(index) : null;
        return list.get(0);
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
        if (classSubstr == null || classSubstr.trim().isEmpty()) return null;
        List<AbstractWidget> matches = new ArrayList<AbstractWidget>();
        for (AbstractWidget w : collectAllWidgets(screen)) {
            if (w.getClass().getName().contains(classSubstr) || w.getClass().getSimpleName().contains(classSubstr)) {
                matches.add(w);
            }
        }
        if (index < 0 || index >= matches.size()) return null;
        return centerOf(matches.get(index));
    }

    private static TargetPoint resolveByText(Screen screen, String textSubstr, int index) {
        if (textSubstr == null || textSubstr.trim().isEmpty()) return null;
        List<AbstractWidget> matches = new ArrayList<AbstractWidget>();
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
        if (fieldName == null || fieldName.trim().isEmpty()) return null;
        for (Class<?> cls = screen.getClass(); cls != null && cls != Object.class; cls = cls.getSuperclass()) {
            try {
                Field f = cls.getDeclaredField(fieldName);
                f.setAccessible(true);
                Object val = f.get(screen);
                if (val instanceof AbstractWidget) {
                    return centerOf((AbstractWidget) val);
                }
            } catch (NoSuchFieldException ignored) {
            } catch (Throwable ignored) {
                return null;
            }
        }
        return null;
    }

    private static TargetPoint centerOf(AbstractWidget w) {
        float cx = w.x + Math.max(1, w.getWidth()) / 2.0f;
        float cy = w.y + Math.max(1, w.getHeight()) / 2.0f;
        return new TargetPoint(cx, cy, w);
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
            if (w instanceof EditBox) {
                obj.addProperty("editBoxValue", ((EditBox) w).getValue());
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

        if (screen instanceof AbstractContainerScreen<?>) {
            AbstractContainerScreen<?> containerScreen = (AbstractContainerScreen<?>) screen;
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
