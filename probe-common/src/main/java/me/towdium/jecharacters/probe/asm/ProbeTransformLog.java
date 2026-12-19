package me.towdium.jecharacters.probe.asm;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Shared thread-safe record of classes and candidate IDs transformed at class-load time.
 * Synchronizes via String-only JVM system properties so NeoForge's coremod layer and game layer
 * see the same transformed class/candidate sets without leaking non-String objects into Properties.
 */
public final class ProbeTransformLog {

    private static final String PROP_CLASSES = "jech.probe.transformed.classes";
    private static final String PROP_IDS = "jech.probe.transformed.ids";

    private static final Set<String> TRANSFORMED_CLASSES = ConcurrentHashMap.newKeySet();
    private static final Set<Integer> TRANSFORMED_CANDIDATE_IDS = ConcurrentHashMap.newKeySet();

    private ProbeTransformLog() {
    }

    public static void recordTransformed(String internalClassName, int candidateId) {
        boolean cAdded = TRANSFORMED_CLASSES.add(internalClassName);
        boolean iAdded = TRANSFORMED_CANDIDATE_IDS.add(candidateId);
        if (cAdded || iAdded) {
            syncToSystemProperties();
        }
    }

    private static synchronized void syncToSystemProperties() {
        Set<String> classes = new HashSet<>(readClassesFromProp());
        classes.addAll(TRANSFORMED_CLASSES);
        System.setProperty(PROP_CLASSES, String.join(",", classes));

        Set<Integer> ids = new HashSet<>(readIdsFromProp());
        ids.addAll(TRANSFORMED_CANDIDATE_IDS);
        System.setProperty(PROP_IDS, ids.stream().map(String::valueOf).collect(Collectors.joining(",")));
    }

    public static Set<String> getTransformedClasses() {
        Set<String> all = new HashSet<>(TRANSFORMED_CLASSES);
        all.addAll(readClassesFromProp());
        return Collections.unmodifiableSet(all);
    }

    public static Set<Integer> getTransformedCandidateIds() {
        Set<Integer> all = new HashSet<>(TRANSFORMED_CANDIDATE_IDS);
        all.addAll(readIdsFromProp());
        return Collections.unmodifiableSet(all);
    }

    public static boolean isCandidateTransformed(int candidateId) {
        return TRANSFORMED_CANDIDATE_IDS.contains(candidateId) || readIdsFromProp().contains(candidateId);
    }

    public static synchronized void reset() {
        TRANSFORMED_CLASSES.clear();
        TRANSFORMED_CANDIDATE_IDS.clear();
        System.clearProperty(PROP_CLASSES);
        System.clearProperty(PROP_IDS);
    }

    private static Set<String> readClassesFromProp() {
        String raw = System.getProperty(PROP_CLASSES, "");
        if (raw.isEmpty()) return Collections.emptySet();
        Set<String> out = new HashSet<>();
        for (String part : raw.split(",")) {
            if (!part.isEmpty()) out.add(part);
        }
        return out;
    }

    private static Set<Integer> readIdsFromProp() {
        String raw = System.getProperty(PROP_IDS, "");
        if (raw.isEmpty()) return Collections.emptySet();
        Set<Integer> out = new HashSet<>();
        for (String part : raw.split(",")) {
            if (!part.isEmpty()) {
                try {
                    out.add(Integer.parseInt(part));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return out;
    }
}
