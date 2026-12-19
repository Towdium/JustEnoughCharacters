package me.towdium.jecharacters.probe.runtime;

import me.towdium.jecharacters.probe.asm.ProbeClassTransformer;
import me.towdium.jecharacters.probe.model.ProbeManifest;

import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Static bytecode target entrypoints invoked by ASM-instrumented mod classes.
 * All methods must remain binary-compatible with {@link ProbeClassTransformer}.
 */
public final class ProbeRuntime {

    private static volatile ProbeRuntimeEngine engine;

    private ProbeRuntime() {
    }

    public static synchronized ProbeRuntimeEngine init(ProbeManifest manifest) {
        engine = new ProbeRuntimeEngine(manifest);
        return engine;
    }

    public static synchronized ProbeRuntimeEngine initDefault(ClassLoader loader, Path configDir) {
        if (engine == null) {
            ProbeManifest manifest = ProbeClassTransformer.loadManifest(loader, configDir);
            engine = new ProbeRuntimeEngine(manifest);
        }
        return engine;
    }

    public static ProbeRuntimeEngine getEngine() {
        ProbeRuntimeEngine current = engine;
        if (current == null) {
            current = initDefault(ProbeRuntime.class.getClassLoader(), null);
        }
        return current;
    }

    public static synchronized void resetForTests(ProbeRuntimeEngine testEngine) {
        engine = testEngine;
    }

    // ---- Direct probeId entrypoints ----

    public static boolean contains(String s, CharSequence cs, int probeId) {
        return getEngine().evalContains(s, cs, probeId);
    }

    public static boolean containsKotlin(CharSequence a, CharSequence b, int probeId) {
        return getEngine().evalContainsKotlin(a, b, false, probeId);
    }

    public static boolean containsKotlinIgnoreCase(CharSequence a, CharSequence b, boolean ignoreCase, int probeId) {
        return getEngine().evalContainsKotlin(a, b, ignoreCase, probeId);
    }

    public static boolean containsApacheIgnoreCase(CharSequence a, CharSequence b, int probeId) {
        return getEngine().evalContainsKotlin(a, b, true, probeId);
    }

    public static boolean startsWith(String s, String prefix, int probeId) {
        return getEngine().evalStartsWith(s, prefix, probeId);
    }

    public static boolean startsWithOffset(String s, String prefix, int offset, int probeId) {
        return getEngine().evalStartsWithOffset(s, prefix, offset, probeId);
    }

    public static boolean matches(String s, String regex, int probeId) {
        return getEngine().evalMatches(s, regex, probeId);
    }

    public static Matcher matcher(Pattern p, CharSequence cs, int probeId) {
        return getEngine().evalMatcher(p, cs, probeId);
    }

    public static boolean equals(String s, Object o, int probeId) {
        return getEngine().evalEquals(s, o, probeId);
    }

    // ---- INVOKEDYNAMIC method-reference fallbacks (attribute via StackWalker) ----

    public static boolean containsDynamic(String s, CharSequence cs) {
        ProbeRuntimeEngine e = getEngine();
        return e.evalContains(s, cs, e.resolveDynamicProbeId("contains"));
    }

    public static boolean containsKotlinDynamic(CharSequence a, CharSequence b) {
        ProbeRuntimeEngine e = getEngine();
        return e.evalContainsKotlin(a, b, false, e.resolveDynamicProbeId("contains"));
    }

    public static boolean containsKotlinIgnoreCaseDynamic(CharSequence a, CharSequence b, boolean ignoreCase) {
        ProbeRuntimeEngine e = getEngine();
        return e.evalContainsKotlin(a, b, ignoreCase, e.resolveDynamicProbeId("contains"));
    }

    public static boolean containsApacheIgnoreCaseDynamic(CharSequence a, CharSequence b) {
        ProbeRuntimeEngine e = getEngine();
        return e.evalContainsKotlin(a, b, true, e.resolveDynamicProbeId("contains"));
    }

    public static boolean startsWithDynamic(String s, String prefix) {
        ProbeRuntimeEngine e = getEngine();
        return e.evalStartsWith(s, prefix, e.resolveDynamicProbeId("startsWith"));
    }

    public static boolean startsWithOffsetDynamic(String s, String prefix, int offset) {
        ProbeRuntimeEngine e = getEngine();
        return e.evalStartsWithOffset(s, prefix, offset, e.resolveDynamicProbeId("startsWith"));
    }

    public static boolean matchesDynamic(String s, String regex) {
        ProbeRuntimeEngine e = getEngine();
        return e.evalMatches(s, regex, e.resolveDynamicProbeId("regExp"));
    }

    public static Matcher matcherDynamic(Pattern p, CharSequence cs) {
        ProbeRuntimeEngine e = getEngine();
        return e.evalMatcher(p, cs, e.resolveDynamicProbeId("regExp"));
    }

    public static boolean equalsDynamic(String s, Object o) {
        ProbeRuntimeEngine e = getEngine();
        return e.evalEquals(s, o, e.resolveDynamicProbeId("equals"));
    }
}
