package me.towdium.jecharacters.probe.runtime;

import me.towdium.jecharacters.probe.asm.ProbeTransformLog;
import me.towdium.jecharacters.probe.model.ProbeManifest;
import me.towdium.jecharacters.probe.model.ProbeManifest.ProbeCandidate;
import me.towdium.jecharacters.probe.model.ProbeReport;
import me.towdium.jecharacters.probe.model.ProbeReport.CandidateRuntimeResult;
import me.towdium.jecharacters.probe.model.ProbeReport.SampleMatch;
import me.towdium.jecharacters.probe.model.ProbeReport.SessionWindow;
import me.towdium.jecharacters.probe.model.ProbeReport.StackSample;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Core telemetry and dual-mode (active / observe) evaluation engine for the JECh probe harness.
 *
 * <p>Key safety property: when the candidate text contains NO CJK/Bopomofo characters, vanilla
 * Java semantics run directly so internal mod logic (NBT keys, resource locations, protocol checks,
 * English regexes) is never disturbed. When CJK text is tested against a Latin/pinyin query, both
 * vanilla and JECh results are evaluated: any {@code !vanilla && jech} hit is recorded as a
 * high-signal {@code pinyinDelta}, along with active Screen name, redacted sample pair, and
 * deduplicated {@link StackWalker} frames.
 */
public class ProbeRuntimeEngine {

    private static final Logger LOGGER = LogManager.getLogger("JechProbeEngine");
    private static final StackWalker STACK_WALKER = StackWalker.getInstance();
    private static final DateTimeFormatter FILE_TS = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC);

    private static final int MAX_SAMPLES_PER_CANDIDATE = 6;
    private static final int MAX_STACKS_PER_CANDIDATE = 4;
    private static final int MAX_STACK_FRAMES = 18;
    private static final int MAX_TEXT_PREVIEW = 72;

    private final ProbeManifest manifest;
    private final Map<Integer, CandidateStats> statsById = new ConcurrentHashMap<>();
    private final Map<String, List<CandidateStats>> statsByOwnerMethod = new HashMap<>();
    private final Set<String> targetPackages = new LinkedHashSet<>();

    private volatile PinyinMatcher pinyinMatcher = PinyinMatcher.VANILLA_FALLBACK;
    private volatile Supplier<String> screenNameSupplier = () -> "";
    private volatile Supplier<String> languageCodeSupplier = () -> "";
    private volatile String jechVersion = "";
    private volatile boolean globalActiveMode = true;

    private final AtomicBoolean sessionActive = new AtomicBoolean(false);
    private volatile ActiveSession currentSession = null;
    private final List<SessionWindow> completedSessions = new ArrayList<>();

    private volatile Boolean userConfirmedWorked = null;
    private volatile String userNote = "";

    public ProbeRuntimeEngine(ProbeManifest manifest) {
        this.manifest = manifest != null ? manifest : new ProbeManifest();
        this.manifest.normalize();
        if (this.manifest.targetMod != null && this.manifest.targetMod.packages != null) {
            targetPackages.addAll(this.manifest.targetMod.packages);
        }
        for (ProbeCandidate c : this.manifest.candidates) {
            CandidateStats stats = new CandidateStats(c);
            statsById.put(c.id, stats);
            String key = c.owner.replace('/', '.') + "#" + c.methodName;
            statsByOwnerMethod.computeIfAbsent(key, k -> new ArrayList<>()).add(stats);
        }
    }

    public ProbeManifest getManifest() {
        return manifest;
    }

    public void setPinyinMatcher(PinyinMatcher matcher) {
        this.pinyinMatcher = matcher != null ? matcher : PinyinMatcher.VANILLA_FALLBACK;
    }

    public void setScreenNameSupplier(Supplier<String> supplier) {
        this.screenNameSupplier = supplier != null ? supplier : () -> "";
    }

    public void setLanguageCodeSupplier(Supplier<String> supplier) {
        this.languageCodeSupplier = supplier != null ? supplier : () -> "";
    }

    public void setJechVersion(String version) {
        this.jechVersion = version != null ? version : "";
    }

    public boolean isGlobalActiveMode() {
        return globalActiveMode;
    }

    public void setGlobalActiveMode(boolean active) {
        this.globalActiveMode = active;
    }

    public boolean toggleCandidate(int id) {
        CandidateStats stats = statsById.get(id);
        if (stats == null) return false;
        boolean next = !stats.activeEnabled.get();
        stats.activeEnabled.set(next);
        return next;
    }

    public boolean isCandidatePresent(int id) {
        return statsById.containsKey(id);
    }

    public synchronized void startSession(String label) {
        if (currentSession != null) {
            stopSession();
        }
        ActiveSession s = new ActiveSession();
        s.label = (label == null || label.isBlank()) ? ("session-" + (completedSessions.size() + 1)) : label.trim();
        s.startedAt = Instant.now().toString();
        currentSession = s;
        sessionActive.set(true);
    }

    public synchronized SessionWindow stopSession() {
        sessionActive.set(false);
        ActiveSession s = currentSession;
        currentSession = null;
        if (s == null) return null;
        SessionWindow w = new SessionWindow();
        w.label = s.label;
        w.startedAt = s.startedAt;
        w.endedAt = Instant.now().toString();
        w.pinyinDeltaHits = s.pinyinDeltaHits.get();
        completedSessions.add(w);
        return w;
    }

    public boolean isSessionActive() {
        return sessionActive.get();
    }

    public String getCurrentSessionLabel() {
        ActiveSession s = currentSession;
        return s != null ? s.label : "";
    }

    public void setUserConfirmation(boolean worked, String note) {
        this.userConfirmedWorked = worked;
        if (note != null && !note.isBlank()) {
            this.userNote = note.trim();
        }
    }

    // ---- Evaluation entry points ----

    public boolean evalContains(String haystack, CharSequence query, int probeId) {
        if (haystack == null || query == null) {
            return haystack != null && haystack.contains(query);
        }
        CandidateStats stats = statsById.get(probeId);
        if (stats == null) {
            return haystack.contains(query);
        }
        stats.totalCalls.incrementAndGet();
        boolean vanilla = haystack.contains(query);
        if (!shouldEvaluatePinyin(haystack, query, stats)) {
            if (vanilla) stats.vanillaHits.incrementAndGet();
            return vanilla;
        }
        return finishBooleanEval(stats, haystack, query.toString(), vanilla,
                () -> pinyinMatcher.contains(haystack, query));
    }

    public boolean evalContainsKotlin(CharSequence a, CharSequence b, boolean ignoreCase, int probeId) {
        if (a == null || b == null) return false;
        String sa = a.toString();
        String sb = b.toString();
        CandidateStats stats = statsById.get(probeId);
        boolean vanilla = ignoreCase
                ? sa.toLowerCase(Locale.ROOT).contains(sb.toLowerCase(Locale.ROOT))
                : sa.contains(sb);
        if (stats == null) return vanilla;
        stats.totalCalls.incrementAndGet();
        if (!shouldEvaluatePinyin(sa, sb, stats)) {
            if (vanilla) stats.vanillaHits.incrementAndGet();
            return vanilla;
        }
        return finishBooleanEval(stats, sa, sb, vanilla,
                () -> pinyinMatcher.contains(a, b, ignoreCase));
    }

    public boolean evalStartsWith(String haystack, String prefix, int probeId) {
        if (haystack == null || prefix == null) {
            return haystack != null && haystack.startsWith(prefix);
        }
        CandidateStats stats = statsById.get(probeId);
        if (stats == null) return haystack.startsWith(prefix);
        stats.totalCalls.incrementAndGet();
        boolean vanilla = haystack.startsWith(prefix);
        if (!shouldEvaluatePinyin(haystack, prefix, stats)) {
            if (vanilla) stats.vanillaHits.incrementAndGet();
            return vanilla;
        }
        return finishBooleanEval(stats, haystack, prefix, vanilla,
                () -> pinyinMatcher.startsWith(haystack, prefix));
    }

    public boolean evalStartsWithOffset(String haystack, String prefix, int offset, int probeId) {
        if (haystack == null || prefix == null) {
            return haystack != null && haystack.startsWith(prefix, offset);
        }
        CandidateStats stats = statsById.get(probeId);
        if (stats == null) return haystack.startsWith(prefix, offset);
        stats.totalCalls.incrementAndGet();
        boolean vanilla = haystack.startsWith(prefix, offset);
        if (!shouldEvaluatePinyin(haystack, prefix, stats)) {
            if (vanilla) stats.vanillaHits.incrementAndGet();
            return vanilla;
        }
        return finishBooleanEval(stats, haystack, prefix, vanilla,
                () -> pinyinMatcher.startsWith(haystack, prefix, offset));
    }

    public boolean evalMatches(String haystack, String regex, int probeId) {
        if (haystack == null || regex == null) {
            return haystack != null && haystack.matches(regex);
        }
        CandidateStats stats = statsById.get(probeId);
        if (stats == null) return haystack.matches(regex);
        stats.totalCalls.incrementAndGet();
        boolean vanilla = haystack.matches(regex);
        if (!shouldEvaluatePinyin(haystack, regex, stats)) {
            if (vanilla) stats.vanillaHits.incrementAndGet();
            return vanilla;
        }
        return finishBooleanEval(stats, haystack, regex, vanilla,
                () -> pinyinMatcher.matches(haystack, regex));
    }

    public Matcher evalMatcher(Pattern pattern, CharSequence haystack, int probeId) {
        if (pattern == null || haystack == null) {
            return pattern != null ? pattern.matcher(haystack) : null;
        }
        CandidateStats stats = statsById.get(probeId);
        if (stats == null) return pattern.matcher(haystack);
        stats.totalCalls.incrementAndGet();
        String hs = haystack.toString();
        String pat = pattern.pattern();
        if (!shouldEvaluatePinyin(hs, pat, stats)) {
            return pattern.matcher(haystack);
        }
        stats.cjkCalls.incrementAndGet();
        try {
            Matcher vanillaProbe = pattern.matcher(haystack);
            boolean vanillaFound = vanillaProbe.find();
            if (vanillaFound) stats.vanillaHits.incrementAndGet();

            Matcher jechMatcher = pinyinMatcher.matcher(pattern, haystack);
            boolean jechMatched = jechMatcher != null && jechMatcher.regionEnd() > jechMatcher.regionStart();
            if (jechMatched) stats.jechHits.incrementAndGet();

            recordTelemetry(stats, hs, pat, vanillaFound, jechMatched);

            if (shouldReturnJech(stats)) {
                return jechMatcher != null ? jechMatcher : pattern.matcher(haystack);
            }
            return pattern.matcher(haystack);
        } catch (Throwable t) {
            onCandidateError(stats, t);
            return pattern.matcher(haystack);
        }
    }

    public boolean evalEquals(String haystack, Object other, int probeId) {
        if (haystack == null) return false;
        CandidateStats stats = statsById.get(probeId);
        boolean vanilla = haystack.equals(other);
        if (stats == null) return vanilla;
        stats.totalCalls.incrementAndGet();
        if (!(other instanceof String query) || !shouldEvaluatePinyin(haystack, query, stats)) {
            if (vanilla) stats.vanillaHits.incrementAndGet();
            return vanilla;
        }
        return finishBooleanEval(stats, haystack, query, vanilla,
                () -> pinyinMatcher.equalsMatch(haystack, other));
    }

    public void recordSuffixSearch(int probeId, String query, int vanillaResultCount, int jechResultCount, String sampleHit) {
        CandidateStats stats = statsById.get(probeId);
        if (stats == null) return;
        stats.totalCalls.incrementAndGet();
        if (query == null || query.isEmpty()) return;
        boolean hasPinyinDelta = jechResultCount > vanillaResultCount;
        if (hasPinyinDelta || containsCjk(sampleHit) || isPotentialPinyinQuery(query)) {
            stats.cjkCalls.incrementAndGet();
        }
        if (vanillaResultCount > 0) stats.vanillaHits.incrementAndGet();
        if (jechResultCount > 0) stats.jechHits.incrementAndGet();
        if (hasPinyinDelta) {
            recordTelemetry(stats, sampleHit != null ? sampleHit : ("<suffix:" + jechResultCount + " hits>"), query, false, true);
        }
    }

    public int resolveDynamicProbeId(String expectedType) {
        return STACK_WALKER.walk(stream -> stream
                .filter(f -> !f.getClassName().startsWith("me.towdium.jecharacters.probe."))
                .limit(12)
                .map(f -> {
                    List<CandidateStats> list = statsByOwnerMethod.get(f.getClassName() + "#" + f.getMethodName());
                    if (list == null) return -1;
                    for (CandidateStats s : list) {
                        if (expectedType.equals(s.candidate.type)) {
                            return s.candidate.id;
                        }
                    }
                    return -1;
                })
                .filter(id -> id > 0)
                .findFirst()
                .orElse(-1));
    }

    public boolean shouldReturnJech(int probeId) {
        CandidateStats stats = statsById.get(probeId);
        return stats != null && shouldReturnJech(stats);
    }

    private boolean shouldReturnJech(CandidateStats stats) {
        if (!pinyinMatcher.isAvailable()) return false;
        if (stats.candidate.alreadyConfigured) return true;
        return globalActiveMode && stats.activeEnabled.get();
    }

    private boolean shouldEvaluatePinyin(CharSequence haystack, CharSequence query, CandidateStats stats) {
        if (query == null || query.length() == 0 || query.length() > 96) {
            return false;
        }
        if (!containsCjk(haystack)) {
            return false;
        }
        return isPotentialPinyinQuery(query) || stats.candidate.alreadyConfigured;
    }

    private boolean finishBooleanEval(
            CandidateStats stats,
            String haystack,
            String query,
            boolean vanilla,
            Supplier<Boolean> jechEval
    ) {
        stats.cjkCalls.incrementAndGet();
        if (vanilla) stats.vanillaHits.incrementAndGet();
        boolean jech = vanilla;
        try {
            if (pinyinMatcher.isAvailable()) {
                jech = Boolean.TRUE.equals(jechEval.get());
            }
        } catch (Throwable t) {
            onCandidateError(stats, t);
            return vanilla;
        }
        if (jech) stats.jechHits.incrementAndGet();
        recordTelemetry(stats, haystack, query, vanilla, jech);
        return shouldReturnJech(stats) ? jech : vanilla;
    }

    private void onCandidateError(CandidateStats stats, Throwable t) {
        long count = stats.errors.incrementAndGet();
        if (stats.activeEnabled.compareAndSet(true, false)) {
            LOGGER.warn("JECh probe candidate #{} ({}) threw {}; auto-demoted to observe mode for safety.",
                    stats.candidate.id, stats.candidate.target, t.toString());
        } else if (count == 1) {
            LOGGER.warn("JECh probe candidate #{} ({}) threw {}.",
                    stats.candidate.id, stats.candidate.target, t.toString());
        }
    }

    private void recordTelemetry(
            CandidateStats stats,
            String haystack,
            String query,
            boolean vanilla,
            boolean jech
    ) {
        boolean pinyinDelta = !vanilla && jech;
        boolean inSession = sessionActive.get();
        if (pinyinDelta) {
            stats.pinyinDeltaHits.incrementAndGet();
            if (inSession) {
                stats.sessionPinyinDeltaHits.incrementAndGet();
                ActiveSession s = currentSession;
                if (s != null) {
                    s.pinyinDeltaHits.incrementAndGet();
                }
            }
        }

        // Only capture expensive Screen + StackWalker snapshots on pinyinDelta or first couple CJK hits in session
        if (!pinyinDelta && !(inSession && stats.sampleMatches.size() < 2)) {
            return;
        }

        String screen = safeScreenName();
        synchronized (stats) {
            if (!screen.isEmpty() && stats.screens.size() < 8) {
                stats.screens.add(screen);
            }
            if (stats.sampleMatches.size() < MAX_SAMPLES_PER_CANDIDATE) {
                String hsPreview = truncate(haystack, MAX_TEXT_PREVIEW);
                String qPreview = truncate(query, MAX_TEXT_PREVIEW);
                boolean dup = stats.sampleMatches.stream()
                        .anyMatch(m -> m.haystack.equals(hsPreview) && m.query.equals(qPreview));
                if (!dup) {
                    SampleMatch sm = new SampleMatch();
                    sm.haystack = hsPreview;
                    sm.query = qPreview;
                    sm.vanillaResult = vanilla;
                    sm.jechResult = jech;
                    sm.screen = screen;
                    sm.inSession = inSession;
                    stats.sampleMatches.add(sm);
                }
            }
            if (stats.stackSamples.size() < MAX_STACKS_PER_CANDIDATE) {
                StackSample stack = captureStack(screen);
                if (stack.uiFramePresent) {
                    stats.uiStackObserved = true;
                }
                for (String frame : stack.frames) {
                    if (isTargetModFrame(frame) && stats.callerMethods.size() < 10) {
                        stats.callerMethods.add(stripLineNumber(frame));
                    }
                }
                String sig = String.join("|", stack.frames);
                if (stats.seenStackSignatures.add(sig)) {
                    stats.stackSamples.add(stack);
                }
            }
        }
    }

    private StackSample captureStack(String screen) {
        List<String> frames = STACK_WALKER.walk(stream -> stream
                .filter(f -> {
                    String cn = f.getClassName();
                    return !cn.startsWith("me.towdium.jecharacters.probe.")
                            && !cn.startsWith("java.lang.Thread")
                            && !cn.startsWith("jdk.internal.");
                })
                .limit(MAX_STACK_FRAMES)
                .map(f -> f.getClassName() + "#" + f.getMethodName() + (f.getLineNumber() > 0 ? ":" + f.getLineNumber() : ""))
                .toList());

        StackSample sample = new StackSample();
        sample.screen = screen;
        sample.frames = new ArrayList<>(frames);
        sample.uiFramePresent = !screen.isEmpty() || frames.stream().anyMatch(ProbeRuntimeEngine::looksLikeUiFrame);
        return sample;
    }

    private boolean isTargetModFrame(String frame) {
        for (String pkg : targetPackages) {
            if (!pkg.isEmpty() && frame.startsWith(pkg)) {
                return true;
            }
        }
        return false;
    }

    private static String stripLineNumber(String frame) {
        int colon = frame.lastIndexOf(':');
        return colon > 0 ? frame.substring(0, colon) : frame;
    }

    public static boolean looksLikeUiFrame(String frame) {
        String lower = frame.toLowerCase(Locale.ROOT);
        return lower.contains("screen")
                || lower.contains("gui")
                || lower.contains("widget")
                || lower.contains("editbox")
                || lower.contains("keypressed")
                || lower.contains("chartyped")
                || lower.contains("mouseclicked")
                || lower.contains("search")
                || lower.contains("filter")
                || lower.contains("terminal")
                || lower.contains("menu")
                || lower.contains("book")
                || lower.contains("manual");
    }

    private String safeScreenName() {
        try {
            String s = screenNameSupplier.get();
            return s != null ? s : "";
        } catch (Throwable t) {
            return "";
        }
    }

    public static boolean containsCjk(CharSequence cs) {
        if (cs == null) return false;
        int len = cs.length();
        for (int i = 0; i < len; i++) {
            char ch = cs.charAt(i);
            if ((ch >= '\u4E00' && ch <= '\u9FFF')
                    || (ch >= '\u3400' && ch <= '\u4DBF')
                    || (ch >= '\uF900' && ch <= '\uFAFF')
                    || (ch >= '\u3100' && ch <= '\u312F')) {
                return true;
            }
        }
        return false;
    }

    public static boolean isPotentialPinyinQuery(CharSequence cs) {
        if (cs == null || cs.length() == 0) return false;
        boolean hasAsciiLetter = false;
        for (int i = 0; i < cs.length(); i++) {
            char ch = cs.charAt(i);
            if ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z')) {
                hasAsciiLetter = true;
                break;
            }
        }
        return hasAsciiLetter;
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        String clean = s.replace('\n', ' ').replace('\r', ' ');
        return clean.length() <= max ? clean : clean.substring(0, max) + "...";
    }

    // ---- Reporting & Export ----

    public long getTotalPinyinDeltaCandidates() {
        return statsById.values().stream().filter(s -> s.pinyinDeltaHits.get() > 0).count();
    }

    public long getTotalPinyinDeltaHits() {
        return statsById.values().stream().mapToLong(s -> s.pinyinDeltaHits.get()).sum();
    }

    public long getTotalCjkCalls() {
        return statsById.values().stream().mapToLong(s -> s.cjkCalls.get()).sum();
    }

    public long getTotalInvokedCandidates() {
        return statsById.values().stream().filter(s -> s.totalCalls.get() > 0).count();
    }

    public boolean isCandidateActiveEnabled(int id) {
        CandidateStats stats = statsById.get(id);
        return stats != null && stats.activeEnabled.get();
    }

    public ProbeReport buildReport() {
        ProbeReport report = new ProbeReport();
        report.probeId = manifest.probeId;
        report.generatedAt = Instant.now().toString();
        report.loader = manifest.loader;
        report.mcVersion = manifest.mcVersion;
        report.jechVersion = jechVersion;
        try {
            report.languageCode = languageCodeSupplier.get();
        } catch (Throwable ignored) {
        }
        report.targetMod = manifest.targetMod;
        report.existingTargets = new ArrayList<>(manifest.existingTargets);
        report.advisories = new ArrayList<>(manifest.advisories);

        report.userFeedback.confirmedWorked = userConfirmedWorked;
        report.userFeedback.note = userNote;
        synchronized (this) {
            report.userFeedback.sessions = new ArrayList<>(completedSessions);
            if (currentSession != null) {
                SessionWindow live = new SessionWindow();
                live.label = currentSession.label;
                live.startedAt = currentSession.startedAt;
                live.endedAt = Instant.now().toString() + " (active)";
                live.pinyinDeltaHits = currentSession.pinyinDeltaHits.get();
                report.userFeedback.sessions.add(live);
            }
        }

        Set<String> transformedClasses = ProbeTransformLog.getTransformedClasses();
        Set<Integer> transformedIds = ProbeTransformLog.getTransformedCandidateIds();

        int invoked = 0;
        int withCjk = 0;
        int withDelta = 0;
        List<CandidateRuntimeResult> results = new ArrayList<>();

        for (CandidateStats stats : statsById.values()) {
            long calls = stats.totalCalls.get();
            long cjk = stats.cjkCalls.get();
            long delta = stats.pinyinDeltaHits.get();
            boolean transformed = transformedIds.contains(stats.candidate.id) || calls > 0;
            if (calls > 0) invoked++;
            if (cjk > 0) withCjk++;
            if (delta > 0) withDelta++;

            // Include all candidates with any runtime activity (or top high-tier transformed ones)
            if (calls > 0 || delta > 0 || stats.candidate.alreadyConfigured) {
                CandidateRuntimeResult r = new CandidateRuntimeResult();
                r.id = stats.candidate.id;
                r.type = stats.candidate.type;
                r.target = stats.candidate.target;
                r.tier = stats.candidate.tier;
                r.mode = stats.candidate.mode;
                r.alreadyConfigured = stats.candidate.alreadyConfigured;
                r.staticScore = stats.candidate.score;
                r.transformed = transformed;
                r.totalCalls = calls;
                r.cjkCalls = cjk;
                r.vanillaHits = stats.vanillaHits.get();
                r.jechHits = stats.jechHits.get();
                r.pinyinDeltaHits = delta;
                r.sessionPinyinDeltaHits = stats.sessionPinyinDeltaHits.get();
                r.errors = stats.errors.get();
                synchronized (stats) {
                    r.uiStackObserved = stats.uiStackObserved;
                    r.screens = new ArrayList<>(stats.screens);
                    r.callerMethods = new ArrayList<>(stats.callerMethods);
                    r.sampleMatches = new ArrayList<>(stats.sampleMatches);
                    r.stackSamples = new ArrayList<>(stats.stackSamples);
                }
                results.add(r);
            }
        }

        results.sort(Comparator
                .comparingLong((CandidateRuntimeResult r) -> r.pinyinDeltaHits).reversed()
                .thenComparingLong(r -> r.sessionPinyinDeltaHits).reversed()
                .thenComparing(r -> r.uiStackObserved, Comparator.reverseOrder())
                .thenComparingLong(r -> r.cjkCalls).reversed()
                .thenComparingInt(r -> r.staticScore).reversed());

        report.results = results;
        report.summary.totalCandidates = manifest.candidates.size();
        report.summary.transformedClasses = transformedClasses.size();
        report.summary.transformedMethods = transformedIds.size();
        report.summary.candidatesInvoked = invoked;
        report.summary.candidatesWithCjkCalls = withCjk;
        report.summary.candidatesWithPinyinDelta = withDelta;
        report.summary.globalMode = globalActiveMode ? "active" : "observe";
        report.summary.jechDetected = pinyinMatcher.isAvailable();

        String modLabel = (manifest.targetMod.name != null && !manifest.targetMod.name.isBlank())
                ? manifest.targetMod.name
                : String.join(",", manifest.targetMod.modIds);
        String verLabel = (manifest.targetMod.version != null && !manifest.targetMod.version.isBlank())
                ? (" (verified via probe on " + manifest.targetMod.version + ")")
                : " (verified via probe)";
        for (CandidateRuntimeResult r : results) {
            if (r.pinyinDeltaHits > 0 && !r.alreadyConfigured) {
                report.recommendedYamlLines.add(r.type + ": \"" + r.target + "\", # " + modLabel + verLabel);
            }
        }

        return report;
    }

    public ExportedFiles exportToDirectory(Path dir) throws IOException {
        Files.createDirectories(dir);
        ProbeReport report = buildReport();
        String safeId = (manifest.probeId == null || manifest.probeId.isBlank() ? "probe" : manifest.probeId)
                .replaceAll("[^a-zA-Z0-9._-]", "_");
        String ts = FILE_TS.format(Instant.now());

        Path jsonFile = dir.resolve("report-" + safeId + "-" + ts + ".json");
        Path mdFile = dir.resolve("summary-" + safeId + "-" + ts + ".md");
        Path latestJson = dir.resolve("latest-report.json");
        Path latestMd = dir.resolve("latest-summary.md");

        String jsonText = report.toPrettyJson();
        String mdText = ProbeReportRenderer.renderMarkdown(report);

        Files.writeString(jsonFile, jsonText, StandardCharsets.UTF_8);
        Files.writeString(mdFile, mdText, StandardCharsets.UTF_8);
        Files.writeString(latestJson, jsonText, StandardCharsets.UTF_8);
        Files.writeString(latestMd, mdText, StandardCharsets.UTF_8);

        LOGGER.info("Exported JECh probe report to {} and {}", jsonFile, mdFile);
        return new ExportedFiles(report, jsonFile, mdFile, latestJson, latestMd);
    }

    public record ExportedFiles(
            ProbeReport report,
            Path jsonFile,
            Path markdownFile,
            Path latestJsonFile,
            Path latestMarkdownFile
    ) {
    }

    private static final class ActiveSession {
        String label;
        String startedAt;
        final AtomicLong pinyinDeltaHits = new AtomicLong();
    }

    private static final class CandidateStats {
        final ProbeCandidate candidate;
        final AtomicBoolean activeEnabled;
        final AtomicLong totalCalls = new AtomicLong();
        final AtomicLong cjkCalls = new AtomicLong();
        final AtomicLong vanillaHits = new AtomicLong();
        final AtomicLong jechHits = new AtomicLong();
        final AtomicLong pinyinDeltaHits = new AtomicLong();
        final AtomicLong sessionPinyinDeltaHits = new AtomicLong();
        final AtomicLong errors = new AtomicLong();
        boolean uiStackObserved = false;
        final Set<String> screens = new LinkedHashSet<>();
        final Set<String> callerMethods = new LinkedHashSet<>();
        final List<SampleMatch> sampleMatches = new ArrayList<>();
        final List<StackSample> stackSamples = new ArrayList<>();
        final Set<String> seenStackSignatures = new LinkedHashSet<>();

        CandidateStats(ProbeCandidate candidate) {
            this.candidate = candidate;
            this.activeEnabled = new AtomicBoolean(!"observe".equalsIgnoreCase(candidate.mode));
        }
    }
}
