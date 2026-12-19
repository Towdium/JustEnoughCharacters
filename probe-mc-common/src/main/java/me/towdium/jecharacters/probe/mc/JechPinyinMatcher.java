package me.towdium.jecharacters.probe.mc;

import me.towdium.jecharacters.probe.runtime.PinyinMatcher;
import net.minecraft.client.Minecraft;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Method;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reflection-backed {@link PinyinMatcher} delegating to JECh's public {@code Match} static API.
 *
 * <p>Uses cached reflection with lazy retry rather than direct bytecode linkage to {@code PinIn}
 * or newer {@code Match.startsWith} overloads so it works seamlessly with every published 1.21.1
 * JECh release as well as dev builds, regardless of mod construction order or JPMS layering.
 */
public final class JechPinyinMatcher implements PinyinMatcher {

    private static final Logger LOGGER = LogManager.getLogger("JechProbeMatcher");
    private static final String MATCH_CLASS = "me.towdium.jecharacters.utils.Match";

    private volatile boolean bound = false;
    private volatile String lastFailureReason = "";

    private volatile Method containsStr;
    private volatile Method containsSeq;
    private volatile Method containsSeqCase;
    private volatile Method startsWith1;
    private volatile Method startsWith2;
    private volatile Method matchesStr;
    private volatile Method matcherPat;
    private volatile Method equalsObj;

    public JechPinyinMatcher() {
        tryBind();
    }

    public String getLastFailureReason() {
        return lastFailureReason;
    }

    public boolean hasStartsWithSupport() {
        return isAvailable() && startsWith1 != null;
    }

    private synchronized boolean tryBind() {
        if (bound) return true;
        Class<?> matchCls = findMatchClass();
        if (matchCls == null) {
            lastFailureReason = "ClassNotFound: " + MATCH_CLASS;
            return false;
        }
        try {
            Method mContainsStr = matchCls.getMethod("contains", String.class, CharSequence.class);
            Method mContainsSeq = findOptionalMethod(matchCls, "contains", CharSequence.class, CharSequence.class);
            Method mContainsSeqCase = findOptionalMethod(matchCls, "contains", CharSequence.class, CharSequence.class, boolean.class);
            Method mStartsWith1 = findOptionalMethod(matchCls, "startsWith", String.class, String.class);
            Method mStartsWith2 = findOptionalMethod(matchCls, "startsWith", String.class, String.class, int.class);
            Method mMatchesStr = findOptionalMethod(matchCls, "matches", String.class, String.class);
            Method mMatcherPat = findOptionalMethod(matchCls, "matcher", Pattern.class, CharSequence.class);
            Method mEqualsObj = findOptionalMethod(matchCls, "equals", String.class, Object.class);

            // Live smoke check to verify PinIn dictionary initialized cleanly
            Object ok = mContainsStr.invoke(null, "铁", "t");
            if (!Boolean.TRUE.equals(ok)) {
                lastFailureReason = "Match.contains(\"铁\", \"t\") returned " + ok;
                LOGGER.warn("JECh Match smoke check failed: {}", lastFailureReason);
                return false;
            }

            this.containsStr = mContainsStr;
            this.containsSeq = mContainsSeq;
            this.containsSeqCase = mContainsSeqCase;
            this.startsWith1 = mStartsWith1;
            this.startsWith2 = mStartsWith2;
            this.matchesStr = mMatchesStr;
            this.matcherPat = mMatcherPat;
            this.equalsObj = mEqualsObj;
            this.lastFailureReason = "";
            this.bound = true;
            LOGGER.info("Successfully bound JECh Match ({}, startsWith={})",
                    matchCls.getClassLoader(), mStartsWith1 != null);
            return true;
        } catch (Throwable t) {
            Throwable cause = t.getCause() != null ? t.getCause() : t;
            lastFailureReason = cause.getClass().getSimpleName() + ": " + cause.getMessage();
            LOGGER.warn("Failed to bind JECh Match: {}", lastFailureReason, t);
            return false;
        }
    }

    private static Class<?> findMatchClass() {
        ClassLoader[] loaders = new ClassLoader[]{
                JechPinyinMatcher.class.getClassLoader(),
                Minecraft.class.getClassLoader(),
                Thread.currentThread().getContextClassLoader()
        };
        for (ClassLoader cl : loaders) {
            if (cl == null) continue;
            try {
                return Class.forName(MATCH_CLASS, true, cl);
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static Method findOptionalMethod(Class<?> cls, String name, Class<?>... params) {
        try {
            return cls.getMethod(name, params);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    @Override
    public boolean isAvailable() {
        return bound || tryBind();
    }

    @Override
    public boolean contains(String haystack, CharSequence query) {
        if (!isAvailable()) return haystack.contains(query);
        try {
            return (Boolean) containsStr.invoke(null, haystack, query);
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    @Override
    public boolean contains(CharSequence a, CharSequence b) {
        if (!isAvailable()) return a.toString().contains(b);
        try {
            if (containsSeq != null) {
                return (Boolean) containsSeq.invoke(null, a, b);
            }
            return contains(a.toString(), b);
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    @Override
    public boolean contains(CharSequence a, CharSequence b, boolean ignoreCase) {
        if (!isAvailable()) {
            return ignoreCase
                    ? a.toString().toLowerCase(Locale.ROOT).contains(b.toString().toLowerCase(Locale.ROOT))
                    : a.toString().contains(b);
        }
        try {
            if (containsSeqCase != null) {
                return (Boolean) containsSeqCase.invoke(null, a, b, ignoreCase);
            }
            return ignoreCase
                    ? contains(a.toString().toLowerCase(Locale.ROOT), b.toString().toLowerCase(Locale.ROOT))
                    : contains(a.toString(), b);
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    @Override
    public boolean startsWith(String haystack, String prefix) {
        if (!isAvailable()) return haystack.startsWith(prefix);
        try {
            if (startsWith1 != null) {
                return (Boolean) startsWith1.invoke(null, haystack, prefix);
            }
            return contains(haystack, prefix);
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    @Override
    public boolean startsWith(String haystack, String prefix, int offset) {
        if (!isAvailable()) return haystack.startsWith(prefix, offset);
        try {
            if (startsWith2 != null) {
                return (Boolean) startsWith2.invoke(null, haystack, prefix, offset);
            }
            return offset >= 0 && offset <= haystack.length() && contains(haystack.substring(offset), prefix);
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    @Override
    public boolean matches(String haystack, String regex) {
        if (!isAvailable()) return haystack.matches(regex);
        try {
            if (matchesStr != null) {
                return (Boolean) matchesStr.invoke(null, haystack, regex);
            }
            return contains(haystack, regex);
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    @Override
    public Matcher matcher(Pattern pattern, CharSequence haystack) {
        if (!isAvailable()) return pattern.matcher(haystack);
        try {
            if (matcherPat != null) {
                return (Matcher) matcherPat.invoke(null, pattern, haystack);
            }
            return pattern.matcher(haystack);
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    @Override
    public boolean equalsMatch(String haystack, Object other) {
        if (!isAvailable()) return haystack.equals(other);
        try {
            if (equalsObj != null) {
                return (Boolean) equalsObj.invoke(null, haystack, other);
            }
            return other instanceof String s && contains(haystack, s);
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }
}
