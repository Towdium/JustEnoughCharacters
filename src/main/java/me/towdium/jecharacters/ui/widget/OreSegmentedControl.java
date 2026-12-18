package me.towdium.jecharacters.ui.widget;

import me.towdium.jecharacters.ui.core.OreWidget;
import me.towdium.jecharacters.ui.core.Rect;
import me.towdium.jecharacters.ui.core.UiContext;
import me.towdium.jecharacters.ui.core.UiSound;
import me.towdium.jecharacters.ui.render.DrawList;
import me.towdium.jecharacters.ui.render.RenderLayer;
import me.towdium.jecharacters.ui.theme.OreBrickPalette;
import me.towdium.jecharacters.ui.theme.OreMotion;
import me.towdium.jecharacters.ui.theme.OreTheme;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * L2 Atomic Control: OreSegmentedControl.
 *
 * <p>Implements OreWidget Rules #2, #3, #5, and OreJoined:</p>
 * <ul>
 *   <li>Adjacent segments share a -2px border (no 4px double borders).</li>
 *   <li>Selected segment sits depressed flush to bottom with active theme color and centered bottom short bar.</li>
 *   <li>Unselected segments remain raised on {@link RenderLayer#CONTROL_RAISED} with neutral tone.</li>
 * </ul>
 */
public final class OreSegmentedControl<T> extends OreWidget {

    public static final class Option<T> {
        public final T value;
        public final String label;
        @Nullable
        public final String description;

        public Option(T value, String label, @Nullable String description) {
            this.value = value;
            this.label = label;
            this.description = description;
        }
    }

    private final List<Option<T>> options = new ArrayList<Option<T>>();
    private final List<Float> hoverProgress = new ArrayList<Float>();
    private final List<Float> pressProgress = new ArrayList<Float>();
    private int selectedIndex = 0;
    private int pressedIndex = -1;
    private OreTheme.BrickTone activeTone = OreTheme.BrickTone.PRIMARY;
    @Nullable
    private Consumer<T> onChange;

    public OreSegmentedControl(List<Option<T>> options, T initialValue, @Nullable Consumer<T> onChange) {
        this.options.addAll(options);
        this.onChange = onChange;
        for (int i = 0; i < options.size(); i++) {
            boolean sel = options.get(i).value.equals(initialValue);
            if (sel) {
                selectedIndex = i;
            }
            hoverProgress.add(0f);
            pressProgress.add(0f);
        }
    }

    public OreSegmentedControl<T> activeTone(OreTheme.BrickTone tone) {
        this.activeTone = tone;
        return this;
    }

    public void setSelectedValue(T value) {
        for (int i = 0; i < options.size(); i++) {
            if (options.get(i).value.equals(value)) {
                selectedIndex = i;
                return;
            }
        }
    }

    public T selectedValue() {
        return options.get(selectedIndex).value;
    }

    @Nullable
    public String selectedDescription() {
        return options.isEmpty() ? null : options.get(selectedIndex).description;
    }

    private Rect segmentRect(int idx) {
        int count = options.size();
        if (count == 0 || bounds.isEmpty()) {
            return Rect.EMPTY;
        }
        // Share 1px border between adjacent segments (OreJoined overlap = 1px)
        int overlap = 1;
        int effectiveW = bounds.w + overlap * (count - 1);
        int baseW = effectiveW / count;
        int rem = effectiveW % count;
        int sx = bounds.x;
        for (int i = 0; i < idx; i++) {
            sx += (baseW + (i < rem ? 1 : 0)) - overlap;
        }
        int sw = baseW + (idx < rem ? 1 : 0);
        return new Rect(sx, bounds.y, sw, bounds.h);
    }

    @Override
    public void tick(UiContext ctx, float dtSeconds) {
        for (int i = 0; i < options.size(); i++) {
            Rect r = segmentRect(i);
            boolean hov = enabled && r.contains(ctx.mouseX(), ctx.mouseY());
            float hp = OreMotion.approach(hoverProgress.get(i), hov ? 1f : 0f, dtSeconds, 18f, ctx.reducedMotion());
            float pp = OreMotion.approach(pressProgress.get(i), i == pressedIndex ? 1f : 0f, dtSeconds, 24f, ctx.reducedMotion());
            hoverProgress.set(i, hp);
            pressProgress.set(i, pp);
        }
    }

    @Override
    public void render(UiContext ctx, DrawList draw, double mouseX, double mouseY) {
        if (!visible || options.isEmpty() || bounds.isEmpty()) {
            return;
        }
        OreTheme theme = ctx.theme();

        // Render unselected segments first, then selected segment on CONTROL_RAISED so the active
        // brick keeps its full crisp 3D base and shared border cleanly in front.
        for (int i = 0; i < options.size(); i++) {
            if (i != selectedIndex) {
                renderSegment(draw, theme, i, false);
            }
        }
        draw.pushLayer(RenderLayer.CONTROL_RAISED);
        for (int i = 0; i < options.size(); i++) {
            if (i == selectedIndex) {
                renderSegment(draw, theme, i, true);
            }
        }
        draw.popLayer();
    }

    private void renderSegment(DrawList draw, OreTheme theme, int idx, boolean isSelected) {
        Rect seg = segmentRect(idx);
        OreTheme.BrickTone tone = isSelected ? activeTone : OreTheme.BrickTone.NEUTRAL;
        Rect cap = OreBrick.draw(
                draw, theme, seg, tone, OreBrick.LipSize.SM,
                hoverProgress.get(idx), pressProgress.get(idx),
                isSelected, !enabled,
                isSelected, theme.tabIndicator,
                false, 0,
                false
        );
        OreBrickPalette p = theme.palette(tone);
        String text = draw.font().trimToWidth(options.get(idx).label, Math.max(0, cap.w - 8));
        draw.drawCenteredText(text, cap.x, cap.y + (isSelected ? -1 : 0), cap.w, cap.h, enabled ? p.text : theme.muted, p.textShadow && enabled);
    }

    @Override
    public boolean mouseDown(UiContext ctx, double mouseX, double mouseY, int button, int mods) {
        if (!visible || !enabled || button != 0 || !bounds.contains(mouseX, mouseY)) {
            return false;
        }
        for (int i = 0; i < options.size(); i++) {
            if (segmentRect(i).contains(mouseX, mouseY)) {
                pressedIndex = i;
                if (i != selectedIndex) {
                    selectedIndex = i;
                    ctx.playSound(UiSound.TAB_SWITCH);
                    if (onChange != null) {
                        onChange.accept(options.get(i).value);
                    }
                } else {
                    ctx.playSound(UiSound.CLICK);
                }
                ctx.setFocused(this);
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseUp(UiContext ctx, double mouseX, double mouseY, int button, int mods) {
        if (pressedIndex >= 0 && button == 0) {
            pressedIndex = -1;
            return true;
        }
        return false;
    }
}
