package dev.vfyjxf.jechcompat.core;

import dev.vfyjxf.jechcompat.api.report.CompatReport;
import dev.vfyjxf.jechcompat.api.spec.CompatSuiteSpec;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Orchestrates multiple compatibility suites in SERIAL or PARALLEL mode with ErrorLoadingScreen fast-fail & watchdog. */
public final class SuiteMatrixRunner {

    private static final List<String> FATAL_BOOT_MARKERS = List.of(
            "Missing or unsupported mandatory dependencies",
            "ModLoadingException",
            "Failed to load mod",
            "Failed to create mod instance",
            "Loading errors encountered:",
            "ErrorLoadingScreen",
            "requires neoforge",
            "requires forge",
            "Mod loading failed",
            "Incompatible mods found!",
            "ModResolutionException",
            "net.fabricmc.loader.impl.FormattedException",
            "Mixin apply for mod",
            "Uncaught exception in thread \"main\""
    );

    public enum ExecutionMode {
        SERIAL,
        PARALLEL;

        public static ExecutionMode parse(String raw) {
            if ("parallel".equalsIgnoreCase(raw)) {
                return PARALLEL;
            }
            return SERIAL;
        }
    }

    public static final class LaunchSpec {
        public String loader;
        public String javaExecutable;
        public String mainClass;
        public List<String> classpath = new ArrayList<>();
        public List<String> jvmArgs = new ArrayList<>();
        public List<String> programArgs = new ArrayList<>();
        public String defaultFabricApiJar;
        public List<String> defaultFabricApiJars = new ArrayList<>();
        public String harnessModJar;
    }

    public static final class SuiteExecutionResult {
        public String suiteId;
        public String mode;
        public boolean passed;
        public boolean skipped;
        public String status;
        public int exitCode;
        public long durationMs;
        public String error;
    }

    public static final class MatrixReport {
        public String mode;
        public int concurrency;
        public boolean headless;
        public String neoVersion;
        public long durationMs;
        public int passed;
        public int skipped;
        public int failed;
        public List<SuiteExecutionResult> suites = new ArrayList<>();
    }

    private SuiteMatrixRunner() {}

    public static boolean runMatrix(
            List<Path> suiteFiles,
            Path suitesDir,
            Path runsDir,
            Path launchSpecFile,
            String jechJar,
            String activeNeoVersion,
            String scenariosFilter,
            ExecutionMode mode,
            int concurrency,
            boolean headless,
            boolean offline
    ) throws Exception {
        LaunchSpec launchSpec = SpecLoader.GSON.fromJson(
                Files.readString(launchSpecFile, StandardCharsets.UTF_8), LaunchSpec.class);

        Path projectRoot = suitesDir.getParent();
        String cfApiKey = EnvLoader.resolve("CF_API_KEY", projectRoot);
        Path cacheDir = Path.of(System.getProperty("user.home"), ".jech-compat", "cache");
        ModResolver resolver = new ModResolver(cacheDir, cfApiKey, offline);

        Map<String, String> vars = new HashMap<>();
        if (jechJar != null && !jechJar.isBlank()) {
            vars.put("JECH_JAR", jechJar);
        }

        long matrixStart = System.currentTimeMillis();
        int effectiveConcurrency = mode == ExecutionMode.PARALLEL ? Math.max(1, concurrency) : 1;
        System.out.printf("[jech-compat] Starting matrix: mode=%s concurrency=%d headless=%s neo=%s suites=%d%s%n",
                mode, effectiveConcurrency, headless, activeNeoVersion, suiteFiles.size(),
                (scenariosFilter != null && !scenariosFilter.isBlank()) ? (" scenarios=" + scenariosFilter) : "");

        // Phase 1: Prepare all suites sequentially; record pre-flight failures per suite instead of aborting others
        List<PreparedSuite> prepared = new ArrayList<>();
        List<SuiteExecutionResult> results = new ArrayList<>();
        List<String> availableScenarios = new ArrayList<>();
        for (Path suiteFile : suiteFiles) {
            CompatSuiteSpec spec = SpecLoader.load(suiteFile, suitesDir, vars);
            if (spec.status != null && !spec.status.isBlank() && !"active".equalsIgnoreCase(spec.status)) {
                SuiteExecutionResult skippedRes = new SuiteExecutionResult();
                skippedRes.suiteId = spec.id;
                skippedRes.mode = mode.name();
                skippedRes.passed = true;
                skippedRes.skipped = true;
                skippedRes.status = spec.status.toUpperCase();
                skippedRes.exitCode = 0;
                skippedRes.error = (spec.skipReason != null && !spec.skipReason.isBlank())
                        ? spec.skipReason : spec.status;
                results.add(skippedRes);
                System.out.printf("[jech-compat] Skipped [%s] (%s): %s%n",
                        spec.id, spec.status, skippedRes.error);
                continue;
            }
            for (var sc : spec.scenarios) {
                availableScenarios.add(spec.id + ":" + sc.name);
            }
            if (!SpecLoader.filterScenarios(spec, scenariosFilter)) {
                continue;
            }
            try {
                List<ModResolver.ResolvedMod> mods = resolver.resolveAll(spec);
                List<Path> fabricApiJars = new ArrayList<>();
                if (launchSpec.defaultFabricApiJars != null && !launchSpec.defaultFabricApiJars.isEmpty()) {
                    for (String p : launchSpec.defaultFabricApiJars) {
                        if (p != null && !p.isBlank()) fabricApiJars.add(Path.of(p));
                    }
                } else if (launchSpec.defaultFabricApiJar != null && !launchSpec.defaultFabricApiJar.isBlank()) {
                    fabricApiJars.add(Path.of(launchSpec.defaultFabricApiJar));
                }
                Path harnessJar = (launchSpec.harnessModJar != null && !launchSpec.harnessModJar.isBlank())
                        ? Path.of(launchSpec.harnessModJar) : null;
                Path runDir = RunWorkspacePreparer.prepare(spec, runsDir, harnessJar, mods, headless, activeNeoVersion, fabricApiJars);
                prepared.add(new PreparedSuite(spec, runDir));
                System.out.printf("[jech-compat] Prepared [%s] -> %s (%d mod(s), %d scenario(s))%n",
                        spec.id, runDir, mods.size(), spec.scenarios.size());
            } catch (Throwable t) {
                SuiteExecutionResult failedPrep = new SuiteExecutionResult();
                failedPrep.suiteId = spec.id;
                failedPrep.mode = mode.name();
                failedPrep.passed = false;
                failedPrep.exitCode = -2;
                failedPrep.error = t.getMessage();
                results.add(failedPrep);
                System.err.printf("[jech-compat][%s] Pre-flight FAILED: %s%n", spec.id, t.getMessage());
            }
        }
        if (prepared.isEmpty() && results.isEmpty() && scenariosFilter != null && !scenariosFilter.isBlank()) {
            throw new IllegalArgumentException("No scenarios matched filter '" + scenariosFilter
                    + "'. Available: " + availableScenarios);
        }

        // Phase 2: Execute prepared suites in SERIAL or PARALLEL mode
        if (mode == ExecutionMode.SERIAL) {
            for (PreparedSuite ps : prepared) {
                results.add(executeOne(ps, launchSpec, mode, headless));
            }
        } else if (!prepared.isEmpty()) {
            ExecutorService pool = Executors.newFixedThreadPool(effectiveConcurrency);
            try {
                List<Callable<SuiteExecutionResult>> tasks = new ArrayList<>();
                for (PreparedSuite ps : prepared) {
                    tasks.add(() -> executeOne(ps, launchSpec, mode, headless));
                }
                List<Future<SuiteExecutionResult>> futures = pool.invokeAll(tasks);
                for (Future<SuiteExecutionResult> f : futures) {
                    results.add(f.get());
                }
            } finally {
                pool.shutdownNow();
            }
        }

        MatrixReport matrix = new MatrixReport();
        matrix.mode = mode.name();
        matrix.concurrency = effectiveConcurrency;
        matrix.headless = headless;
        matrix.neoVersion = activeNeoVersion;
        matrix.durationMs = System.currentTimeMillis() - matrixStart;
        matrix.suites = results;
        for (SuiteExecutionResult r : results) {
            if (r.skipped) matrix.skipped++;
            else if (r.passed) matrix.passed++;
            else matrix.failed++;
        }

        Files.createDirectories(runsDir);
        Path reportPath = runsDir.resolve("matrix-report.json");
        Files.writeString(reportPath, SpecLoader.GSON.toJson(matrix), StandardCharsets.UTF_8);

        printSummary(matrix, reportPath);
        return matrix.failed == 0;
    }

    private record PreparedSuite(CompatSuiteSpec spec, Path runDir) {}

    private static SuiteExecutionResult executeOne(
            PreparedSuite ps,
            LaunchSpec launchSpec,
            ExecutionMode mode,
            boolean headless
    ) {
        RunAttempt first = executeAttempt(ps, launchSpec, mode, headless, null);
        if (!first.result.passed
                && !first.hadRealReport
                && supportsGraphicsBackendFlag(ps.spec.mcVersion)
                && !hasExplicitGraphicsBackend(launchSpec)) {
            String fallback = chooseFallbackGraphicsBackend(first.recentLines, first.result.error);
            if (fallback != null) {
                System.err.printf("[jech-compat][%s] Default graphics backend failed/stalled; auto-retrying with --graphicsBackend %s%n",
                        ps.spec.id, fallback);
                try {
                    Files.deleteIfExists(ps.runDir.resolve("compat-out").resolve("report.json"));
                } catch (IOException ignored) {
                }
                return executeAttempt(ps, launchSpec, mode, headless, fallback).result;
            }
        }
        return first.result;
    }

    private record RunAttempt(SuiteExecutionResult result, List<String> recentLines, boolean hadRealReport) {}

    private static RunAttempt executeAttempt(
            PreparedSuite ps,
            LaunchSpec launchSpec,
            ExecutionMode mode,
            boolean headless,
            String graphicsBackendOverride
    ) {
        SuiteExecutionResult res = new SuiteExecutionResult();
        res.suiteId = ps.spec.id;
        res.mode = mode.name();
        long start = System.currentTimeMillis();
        ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();
        List<String> recentLines = new ArrayList<>();
        boolean hadRealReport = false;
        try {
            List<String> cmd = buildCommand(launchSpec, ps.runDir, headless, graphicsBackendOverride);
            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.directory(ps.runDir.toFile());
            pb.redirectErrorStream(true);
            if (headless && System.getProperty("os.name", "").toLowerCase().contains("linux")) {
                Map<String, String> env = pb.environment();
                env.putIfAbsent("SDL_OPENGL_FORCE_SRGB_FRAMEBUFFER", "skip");
                env.putIfAbsent("SDL_AUDIODRIVER", "dummy");
                env.putIfAbsent("ALSOFT_DRIVERS", "null");
            }

            System.out.printf("[jech-compat][%s] Launching client (%s, headless=%s%s)...%n",
                    ps.spec.id, mode, headless,
                    graphicsBackendOverride != null ? (", graphicsBackend=" + graphicsBackendOverride) : "");
            Process proc = pb.start();

            AtomicBoolean killedByMonitor = new AtomicBoolean(false);
            AtomicReference<String> fatalReason = new AtomicReference<>();

            // Hard external process timeout watchdog so ErrorLoadingScreen or GL deadlock can NEVER hang CI
            int hardTimeoutSec = Math.max(90, ps.spec.environment.watchdogSec + 30);
            ScheduledFuture<?> timeoutTask = timer.schedule(() -> {
                if (proc.isAlive() && killedByMonitor.compareAndSet(false, true)) {
                    fatalReason.set("External process watchdog timeout after " + hardTimeoutSec + "s");
                    System.err.printf("[jech-compat][%s] %s; terminating process%n", ps.spec.id, fatalReason.get());
                    proc.destroyForcibly();
                }
            }, hardTimeoutSec, TimeUnit.SECONDS);

            AtomicBoolean fastFailScheduled = new AtomicBoolean(false);
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (recentLines.size() >= 40) {
                        recentLines.remove(0);
                    }
                    recentLines.add(line);
                    if (line.contains("[jech-compat") || line.contains("CompatRunner") || line.contains("ERROR")) {
                        System.out.printf("[%s] %s%n", ps.spec.id, line);
                    }
                    // Detect FML ErrorLoadingScreen / missing dependency and terminate within 1.5s instead of hanging
                    if (!fastFailScheduled.get() && matchesFatalBootMarker(line)) {
                        fastFailScheduled.set(true);
                        String captured = line.trim();
                        timer.schedule(() -> {
                            if (proc.isAlive() && killedByMonitor.compareAndSet(false, true)) {
                                fatalReason.set("Client stalled on mod-loading error screen: " + captured);
                                System.err.printf("[jech-compat][%s] Fast-failing ErrorLoadingScreen -> %s%n",
                                        ps.spec.id, captured);
                                proc.destroyForcibly();
                            }
                        }, 1500, TimeUnit.MILLISECONDS);
                    }
                }
            }

            res.exitCode = proc.waitFor();
            timeoutTask.cancel(false);

            Path outDir = ps.runDir.resolve("compat-out");
            hadRealReport = Files.isRegularFile(outDir.resolve("report.json"));
            if (killedByMonitor.get() && !hadRealReport) {
                writeSyntheticErrorReport(ps.spec, outDir, headless, start, fatalReason.get());
                res.error = fatalReason.get();
            }

            if (res.exitCode != 0) {
                System.err.printf("[jech-compat][%s] Process exited with %d; last output:%n", ps.spec.id, res.exitCode);
                for (String l : recentLines) {
                    System.err.printf("  [%s] %s%n", ps.spec.id, l);
                }
            }
            res.passed = ReportVerifier.verify(outDir) && res.exitCode == 0;
        } catch (Throwable t) {
            res.exitCode = -1;
            res.passed = false;
            res.error = t.getMessage();
            System.err.printf("[jech-compat][%s] Execution error: %s%n", ps.spec.id, t.getMessage());
        } finally {
            timer.shutdownNow();
            res.durationMs = System.currentTimeMillis() - start;
        }
        return new RunAttempt(res, recentLines, hadRealReport);
    }

    private static boolean supportsGraphicsBackendFlag(String mcVersion) {
        if (mcVersion == null || mcVersion.isBlank()) return false;
        String[] parts = mcVersion.trim().split("\\.");
        try {
            int major = Integer.parseInt(parts[0]);
            int minor = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
            return major > 26 || (major == 26 && minor >= 3);
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private static boolean hasExplicitGraphicsBackend(LaunchSpec spec) {
        if (spec == null || spec.programArgs == null) return false;
        for (String arg : spec.programArgs) {
            if ("--graphicsBackend".equals(arg)) return true;
        }
        return false;
    }

    private static String chooseFallbackGraphicsBackend(List<String> recentLines, String error) {
        boolean sawVulkan = false;
        boolean sawOpenGl = false;
        boolean sawBackendIssue = (error != null && error.contains("watchdog timeout"));
        for (String line : recentLines) {
            if (line == null) continue;
            if (line.contains("Using graphics backend Vulkan") || line.contains("VulkanBackend") || line.contains("VulkanDevice")) {
                sawVulkan = true;
            }
            if (line.contains("Using graphics backend OpenGL") || line.contains("GlBackend") || line.contains("GlDevice")) {
                sawOpenGl = true;
            }
            if (line.contains("BackendCreationException")
                    || line.contains("Failed to create window")
                    || line.contains("SDL_CreateWindow")
                    || line.contains("No suitable Vulkan")
                    || line.contains("OPENGL_MISSING")
                    || line.contains("VULKAN_LOADER_MISSING")) {
                sawBackendIssue = true;
            }
        }
        if (!sawBackendIssue) return null;
        if (sawVulkan && !sawOpenGl) return "OPENGL";
        if (sawOpenGl && !sawVulkan) return "VULKAN";
        return "OPENGL";
    }

    private static boolean matchesFatalBootMarker(String line) {
        if (line == null) return false;
        for (String marker : FATAL_BOOT_MARKERS) {
            if (line.contains(marker)) {
                return true;
            }
        }
        return false;
    }

    private static void writeSyntheticErrorReport(
            CompatSuiteSpec spec,
            Path outDir,
            boolean headless,
            long startMs,
            String reason
    ) throws IOException {
        Files.createDirectories(outDir);
        CompatReport report = new CompatReport();
        report.suiteId = spec.id;
        report.mcVersion = spec.mcVersion;
        report.loader = spec.loader;
        report.headless = headless;
        report.status = CompatReport.CompatStatus.ERROR.name();
        report.startedAtMs = startMs;
        report.finishedAtMs = System.currentTimeMillis();
        report.durationMs = report.finishedAtMs - startMs;
        report.fatalError = reason;
        Files.writeString(outDir.resolve("report.json"), SpecLoader.GSON.toJson(report), StandardCharsets.UTF_8);
    }

    private static List<String> buildCommand(
            LaunchSpec spec,
            Path runDir,
            boolean headless,
            String graphicsBackendOverride
    ) {
        List<String> cmd = new ArrayList<>();
        String javaExec = (spec.javaExecutable != null && !spec.javaExecutable.isBlank())
                ? spec.javaExecutable
                : Path.of(System.getProperty("java.home"), "bin", "java").toString();
        cmd.add(javaExec);

        Path suiteJson = runDir.resolve("jech-compat-suite.json").toAbsolutePath().normalize();
        Path outDir = runDir.resolve("compat-out").toAbsolutePath().normalize();

        for (String arg : spec.jvmArgs) {
            if (arg.startsWith("-Djech.compat.") || arg.startsWith("-Djava.awt.headless=")) {
                continue;
            }
            cmd.add(arg);
        }
        cmd.add("-Djech.compat.suite=" + suiteJson);
        cmd.add("-Djech.compat.out=" + outDir);
        cmd.add("-Djech.compat.headless=" + headless);
        cmd.add("-Djava.awt.headless=" + headless);
        cmd.add("-Dsodium.checks.issue2561=false");
        if (headless) {
            cmd.add("-Dapple.awt.UIElement=true");
        }

        if (spec.classpath != null && !spec.classpath.isEmpty()) {
            cmd.add("-cp");
            cmd.add(String.join(System.getProperty("path.separator"), spec.classpath));
        }
        if (spec.mainClass != null && !spec.mainClass.isBlank()) {
            cmd.add(spec.mainClass);
        }
        if (spec.programArgs != null) {
            cmd.addAll(spec.programArgs);
        }
        if (graphicsBackendOverride != null && !graphicsBackendOverride.isBlank()) {
            cmd.add("--graphicsBackend");
            cmd.add(graphicsBackendOverride);
        }
        if (("fabric".equalsIgnoreCase(spec.loader) || "forge".equalsIgnoreCase(spec.loader))
                && (spec.programArgs == null || !spec.programArgs.contains("--gameDir"))) {
            cmd.add("--gameDir");
            cmd.add(runDir.toAbsolutePath().normalize().toString());
        }
        return cmd;
    }

    private static void printSummary(MatrixReport report, Path reportPath) {
        System.out.println("\n================ JECh Compat Matrix Summary ================");
        System.out.printf("Mode: %s | Concurrency: %d | Headless: %s | NeoForge: %s | Total: %dms%n",
                report.mode, report.concurrency, report.headless, report.neoVersion, report.durationMs);
        for (SuiteExecutionResult r : report.suites) {
            String label = r.skipped
                    ? (r.status != null && !r.status.isBlank() ? r.status : "SKIP")
                    : (r.passed ? "PASS" : "FAIL");
            System.out.printf("  %-20s %-12s exit=%-3d time=%dms%s%n",
                    r.suiteId,
                    label,
                    r.exitCode,
                    r.durationMs,
                    r.error != null ? " (" + r.error + ")" : "");
        }
        System.out.printf("Passed: %d | Skipped: %d | Failed: %d | Report: %s%n",
                report.passed, report.skipped, report.failed, reportPath);
        System.out.println("============================================================\n");
    }
}
