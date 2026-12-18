package me.towdium.jecharacters.config;

import dev.vfyjxf.phonin.Keyboard;
import me.towdium.jecharacters.ui.model.ShuangpinScheme;

import java.util.Objects;

/**
 * PhonIn {@link Keyboard} implementation backed by a user-defined {@link ShuangpinScheme}.
 */
public final class CustomShuangpinKeyboard implements Keyboard {

    private final ShuangpinScheme scheme;

    public CustomShuangpinKeyboard(ShuangpinScheme scheme) {
        this.scheme = Objects.requireNonNull(scheme, "scheme");
    }

    public ShuangpinScheme scheme() {
        return scheme;
    }

    @Override
    public String id() {
        return "custom:" + scheme.id();
    }

    @Override
    public boolean isIdentity() {
        return false;
    }

    @Override
    public String encode(String syllable) {
        return scheme.encode(syllable);
    }

    @Override
    public String[] encodeAll(String syllable) {
        return scheme.encodeAll(syllable);
    }

    @Override
    public String normalizeQuery(String query) {
        return Keyboard.normalizeLatin(query);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof CustomShuangpinKeyboard)) return false;
        CustomShuangpinKeyboard other = (CustomShuangpinKeyboard) o;
        return scheme.equals(other.scheme);
    }

    @Override
    public int hashCode() {
        return scheme.hashCode();
    }
}
