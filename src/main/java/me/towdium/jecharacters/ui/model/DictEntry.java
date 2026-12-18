package me.towdium.jecharacters.ui.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Single-character dictionary entry (char -> list of pinyin readings, e.g. 钅麦 -> ["mai4"]).
 */
public final class DictEntry {

    private final String character;
    private final List<String> readings;
    private final boolean builtin;

    public DictEntry(String character, List<String> readings, boolean builtin) {
        this.character = Objects.requireNonNull(character, "character");
        this.readings = Collections.unmodifiableList(new ArrayList<String>(readings));
        this.builtin = builtin;
    }

    public String character() {
        return character;
    }

    public List<String> readings() {
        return readings;
    }

    public boolean builtin() {
        return builtin;
    }

    public String readingsJoined() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < readings.size(); i++) {
            if (i > 0) sb.append(' ');
            sb.append(readings.get(i));
        }
        return sb.toString();
    }

    public DictEntry withReadings(List<String> newReadings, boolean newBuiltin) {
        return new DictEntry(character, newReadings, newBuiltin);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof DictEntry)) return false;
        DictEntry other = (DictEntry) o;
        return builtin == other.builtin
                && character.equals(other.character)
                && readings.equals(other.readings);
    }

    @Override
    public int hashCode() {
        return Objects.hash(character, readings, builtin);
    }
}
