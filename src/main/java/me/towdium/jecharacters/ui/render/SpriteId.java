package me.towdium.jecharacters.ui.render;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Logical identifier for an individual standalone UI sprite asset packed into the runtime atlas.
 * Supports separate dark-surface and light-surface variants (matching CalculatorCirrus icon/ & icon_dark/).
 */
public final class SpriteId {

    public static final String DEFAULT_NAMESPACE = "jecharacters";

    /** Built-in solid white pixel slot automatically packed into the runtime atlas for unified quad batching. */
    public static final SpriteId WHITE = new SpriteId(DEFAULT_NAMESPACE, "__builtin__/white", "__builtin__/white");

    public static final SpriteId NAV_KEYBOARD = icon("nav_keyboard");
    public static final SpriteId NAV_SHUANGPIN = icon("nav_shuangpin");
    public static final SpriteId NAV_DICTIONARY = icon("nav_dictionary");
    public static final SpriteId NAV_FUZZY = icon("nav_fuzzy");
    public static final SpriteId NAV_GENERAL = icon("nav_general");

    public static final SpriteId ICON_SEARCH = icon("icon_search");
    public static final SpriteId ICON_PLUS = icon("icon_plus");
    public static final SpriteId ICON_TRASH = icon("icon_trash");
    public static final SpriteId ICON_EDIT = icon("icon_edit");
    public static final SpriteId ICON_COPY = icon("icon_copy");
    public static final SpriteId ICON_IMPORT = icon("icon_import");
    public static final SpriteId ICON_EXPORT = icon("icon_export");
    public static final SpriteId ICON_RESET = icon("icon_reset");
    public static final SpriteId ICON_SAVE = icon("icon_save");
    public static final SpriteId ICON_CLOSE = icon("icon_close");
    public static final SpriteId ICON_CHECK = icon("icon_check");
    public static final SpriteId ICON_WARNING = icon("icon_warning");
    public static final SpriteId ICON_INFO = icon("icon_info");
    public static final SpriteId ICON_LOCK = icon("icon_lock");
    public static final SpriteId ICON_SPARK = icon("icon_spark");
    public static final SpriteId ICON_SUN = icon("icon_sun");
    public static final SpriteId ICON_MOON = icon("icon_moon");
    public static final SpriteId ICON_SOUND_ON = icon("icon_sound_on");
    public static final SpriteId ICON_SOUND_OFF = icon("icon_sound_off");
    public static final SpriteId ICON_PROFILER = icon("icon_profiler");
    public static final SpriteId ICON_FOLDER = icon("icon_folder");

    private static final SpriteId[] LOGICAL_ICONS = new SpriteId[]{
            NAV_KEYBOARD, NAV_SHUANGPIN, NAV_DICTIONARY, NAV_FUZZY, NAV_GENERAL,
            ICON_SEARCH, ICON_PLUS, ICON_TRASH, ICON_EDIT, ICON_COPY,
            ICON_IMPORT, ICON_EXPORT, ICON_RESET, ICON_SAVE, ICON_CLOSE,
            ICON_CHECK, ICON_WARNING, ICON_INFO, ICON_LOCK, ICON_SPARK,
            ICON_SUN, ICON_MOON, ICON_SOUND_ON, ICON_SOUND_OFF, ICON_PROFILER, ICON_FOLDER
    };

    private final String namespace;
    private final String name;
    private final String path;

    public SpriteId(String namespace, String path) {
        this(namespace, path, path);
    }

    private SpriteId(String namespace, String name, String path) {
        this.namespace = Objects.requireNonNull(namespace, "namespace");
        this.name = Objects.requireNonNull(name, "name");
        this.path = Objects.requireNonNull(path, "path");
    }

    public static SpriteId icon(String name) {
        return new SpriteId(DEFAULT_NAMESPACE, name, "textures/gui/icons/dark/" + name + ".png");
    }

    public SpriteId darkVariant() {
        if (WHITE.equals(this) || path.contains("/dark/")) {
            return this;
        }
        return new SpriteId(namespace, name, "textures/gui/icons/dark/" + name + ".png");
    }

    public SpriteId lightVariant() {
        if (WHITE.equals(this) || path.contains("/light/")) {
            return this;
        }
        return new SpriteId(namespace, name, "textures/gui/icons/light/" + name + ".png");
    }

    public SpriteId forSurface(boolean darkSurface) {
        return darkSurface ? darkVariant() : lightVariant();
    }

    public static SpriteId[] allBuiltinIcons() {
        List<SpriteId> list = new ArrayList<SpriteId>(LOGICAL_ICONS.length * 2);
        for (SpriteId id : LOGICAL_ICONS) {
            list.add(id.darkVariant());
            list.add(id.lightVariant());
        }
        return list.toArray(new SpriteId[0]);
    }

    public String namespace() {
        return namespace;
    }

    public String path() {
        return path;
    }

    public String classpathPath() {
        return "assets/" + namespace + "/" + path;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof SpriteId)) return false;
        SpriteId other = (SpriteId) o;
        return namespace.equals(other.namespace) && path.equals(other.path);
    }

    @Override
    public int hashCode() {
        return 31 * namespace.hashCode() + path.hashCode();
    }

    @Override
    public String toString() {
        return namespace + ":" + path;
    }
}
