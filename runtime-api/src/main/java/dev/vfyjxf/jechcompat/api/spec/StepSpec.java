package dev.vfyjxf.jechcompat.api.spec;

import java.util.ArrayList;
import java.util.List;

/** Single declarative scenario step for UI automation, world interaction, and JECh trigger verification. */
public final class StepSpec {
    public String action;
    public String label;
    public int timeoutMs = 15_000;

    // Timing / hotbar / commands / world interaction
    public Integer ms;
    public Integer ticks;
    public Integer frames;
    public Integer slot;
    public String command;
    public int[] pos;
    public String face = "north";
    public boolean sneak;
    public String block;
    public String item;
    public String nbt;

    // Screen / keyboard / input
    public String classContains;
    public String keybind;
    public String key;
    public String text;
    public String keyboard;
    public LocatorSpec locator;
    public Integer button;
    public boolean optional;
    public String saveAs;

    // L2 JECh Hook Probe
    public String windowId;
    public List<String> hooks = new ArrayList<>();
    public String callerPrefix;
    public Integer minCalls;

    // L3 UI Results Assertion
    public ExtractorSpec extractor;
    public Integer minCount;
    public Integer maxCount;
    public List<String> expectContains = new ArrayList<>();
    public List<String> expectNotContains = new ArrayList<>();
    public String saveCountAs;
    public String compareCountWith;

    public static final class LocatorSpec {
        /** editbox | widget_class | widget_text | blockui_pane | blockui_rel | field | coord */
        public String type = "editbox";
        /** first | last | rightmost | leftmost | index | focused */
        public String strategy = "first";
        public int index = 0;
        public String value;
        public Double xPercent;
        public Double yPercent;
        /** Optional normalized screen region [minX, minY, maxX, maxY] in 0.0..1.0. */
        public double[] region;
    }

    public static final class ExtractorSpec {
        /** rendered_items | rendered_texts | container_slots | widget_texts | editbox_value | field_collection */
        public String type = "rendered_items";
        public String field;
        public boolean excludeEditbox = true;
        public boolean nonEmptyOnly = true;
        public String itemNameFilter;
        /** Optional normalized screen region [minX, minY, maxX, maxY] in 0.0..1.0. */
        public double[] region;
    }
}
