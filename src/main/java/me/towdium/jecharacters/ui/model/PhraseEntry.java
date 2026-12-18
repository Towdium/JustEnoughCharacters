package me.towdium.jecharacters.ui.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Multi-character phrase / polyphone word entry (e.g. "重庆" -> ["chong2", "qing4"]).
 * Maps cleanly onto PhonIn's {@code PolyphoneTable}.
 */
public final class PhraseEntry {

    private final String phrase;
    private final List<String> readings;
    private final boolean builtin;

    public PhraseEntry(String phrase, List<String> readings, boolean builtin) {
        this.phrase = Objects.requireNonNull(phrase, "phrase");
        this.readings = Collections.unmodifiableList(new ArrayList<String>(readings));
        this.builtin = builtin;
    }

    public String phrase() {
        return phrase;
    }

    public List<String> readings() {
        return readings;
    }

    public boolean builtin() {
        return builtin;
    }

    public int charCount() {
        return phrase.codePointCount(0, phrase.length());
    }

    public String readingsJoined() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < readings.size(); i++) {
            if (i > 0) sb.append(' ');
            sb.append(readings.get(i));
        }
        return sb.toString();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof PhraseEntry)) return false;
        PhraseEntry other = (PhraseEntry) o;
        return builtin == other.builtin
                && phrase.equals(other.phrase)
                && readings.equals(other.readings);
    }

    @Override
    public int hashCode() {
        return Objects.hash(phrase, readings, builtin);
    }
}
