package me.towdium.jecharacters.probe.runtime;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Abstraction over JECh's {@code Match} class so {@link ProbeRuntimeEngine} can run both inside
 * Minecraft (backed by real JECh PinIn) and inside standalone unit/integration tests.
 */
public interface PinyinMatcher {

    boolean isAvailable();

    boolean contains(String haystack, CharSequence query);

    default boolean contains(CharSequence a, CharSequence b) {
        return contains(a.toString(), b);
    }

    default boolean contains(CharSequence a, CharSequence b, boolean ignoreCase) {
        if (ignoreCase) {
            return contains(a.toString().toLowerCase(), b.toString().toLowerCase());
        }
        return contains(a, b);
    }

    boolean startsWith(String haystack, String prefix);

    boolean startsWith(String haystack, String prefix, int offset);

    boolean matches(String haystack, String regex);

    Matcher matcher(Pattern pattern, CharSequence haystack);

    boolean equalsMatch(String haystack, Object other);

    /**
     * Fallback no-op matcher when JECh is not loaded (behaves like vanilla Java).
     */
    PinyinMatcher VANILLA_FALLBACK = new PinyinMatcher() {
        @Override
        public boolean isAvailable() {
            return false;
        }

        @Override
        public boolean contains(String haystack, CharSequence query) {
            return haystack.contains(query);
        }

        @Override
        public boolean startsWith(String haystack, String prefix) {
            return haystack.startsWith(prefix);
        }

        @Override
        public boolean startsWith(String haystack, String prefix, int offset) {
            return haystack.startsWith(prefix, offset);
        }

        @Override
        public boolean matches(String haystack, String regex) {
            return haystack.matches(regex);
        }

        @Override
        public Matcher matcher(Pattern pattern, CharSequence haystack) {
            return pattern.matcher(haystack);
        }

        @Override
        public boolean equalsMatch(String haystack, Object other) {
            return haystack.equals(other);
        }
    };
}
