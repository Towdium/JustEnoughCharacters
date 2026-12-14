package dev.vfyjxf.jechcompat.core;

import dev.vfyjxf.jechcompat.api.spec.CompatSuiteSpec;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** CLI entrypoint used by Gradle and CI workflows to validate specs, prepare runs, verify reports, and run matrices. */
public final class CompatCli {

    private CompatCli() {}

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            System.err.println("Usage: CompatCli <validate-specs|prepare|verify|matrix> [options]");
            System.exit(2);
        }
        String command = args[0];
        Map<String, String> flags = parseFlags(args, 1);

        switch (command) {
            case "validate-specs" -> runValidateSpecs(flags);
            case "prepare" -> runPrepare(flags);
            case "verify" -> runVerify(flags);
            case "matrix" -> runMatrix(flags);
            default -> {
                System.err.println("Unknown command: " + command);
                System.exit(2);
            }
        }
    }

    private static void runValidateSpecs(Map<String, String> flags) throws Exception {
        Path suitesDir = Path.of(requireFlag(flags, "--suites-dir")).toAbsolutePath().normalize();
        String mcVersion = flags.getOrDefault("--mc-version", "");
        String loader = flags.getOrDefault("--loader", "");
        List<Path> yamls = (!mcVersion.isBlank() && !loader.isBlank())
                ? listSuiteYamls(suitesDir, mcVersion, loader)
                : listAllSuiteYamls(suitesDir);
        Map<String, String> dummyVars = Map.of("JECH_JAR", "/tmp/jecharacters-5.0.1.jar");
        for (Path yaml : yamls) {
            CompatSuiteSpec spec = SpecLoader.load(yaml, suitesDir, dummyVars);
            System.out.printf("[jech-compat] Validated spec: %s [%s/%s] (%d scenarios, scene=%s)%n",
                    spec.id,
                    spec.mcVersion,
                    spec.loader,
                    spec.scenarios.size(),
                    spec.scene.preset != null ? spec.scene.preset : "inline");
        }
        System.out.println("[jech-compat] Validated " + yamls.size() + " suite spec(s) successfully.");
    }

    private static void runPrepare(Map<String, String> flags) throws Exception {
        Path suiteFile = Path.of(requireFlag(flags, "--suite")).toAbsolutePath().normalize();
        Path suitesDir = Path.of(requireFlag(flags, "--suites-dir")).toAbsolutePath().normalize();
        Path runsDir = Path.of(requireFlag(flags, "--runs-dir")).toAbsolutePath().normalize();
        Path harnessJar = flags.containsKey("--harness-jar")
                ? Path.of(flags.get("--harness-jar")).toAbsolutePath().normalize()
                : null;
        String jechJar = flags.getOrDefault("--jech-jar", "");
        String neoVersion = flags.getOrDefault("--neo-version", "");
        String scenariosFilter = flags.getOrDefault("--scenarios", "");
        boolean headless = Boolean.parseBoolean(flags.getOrDefault("--headless", "true"));
        boolean offline = flags.containsKey("--offline");

        Path projectRoot = suitesDir.getParent();
        String cfApiKey = EnvLoader.resolve("CF_API_KEY", projectRoot);
        Path cacheDir = Path.of(System.getProperty("user.home"), ".jech-compat", "cache");

        Map<String, String> vars = new HashMap<>();
        if (!jechJar.isBlank()) {
            vars.put("JECH_JAR", jechJar);
        }
        CompatSuiteSpec spec = SpecLoader.load(suiteFile, suitesDir, vars);
        if (!SpecLoader.filterScenarios(spec, scenariosFilter)) {
            throw new IllegalArgumentException("No scenarios in suite '" + spec.id + "' matched --scenarios=" + scenariosFilter);
        }
        ModResolver resolver = new ModResolver(cacheDir, cfApiKey, offline);
        List<ModResolver.ResolvedMod> resolved = resolver.resolveAll(spec);

        Path runDir = RunWorkspacePreparer.prepare(spec, runsDir, harnessJar, resolved, headless, neoVersion);
        System.out.printf("[jech-compat] Prepared run dir %s (%d mod(s), %d scenario(s), headless=%s)%n",
                runDir, resolved.size(), spec.scenarios.size(), spec.environment.headless);
    }

    private static void runVerify(Map<String, String> flags) throws Exception {
        Path suiteFile = Path.of(requireFlag(flags, "--suite")).toAbsolutePath().normalize();
        Path suitesDir = Path.of(requireFlag(flags, "--suites-dir")).toAbsolutePath().normalize();
        Path runsDir = Path.of(requireFlag(flags, "--runs-dir")).toAbsolutePath().normalize();
        CompatSuiteSpec spec = SpecLoader.load(suiteFile, suitesDir, Map.of("JECH_JAR", ""));
        Path outDir = runsDir.resolve(spec.id).resolve("compat-out");
        boolean ok = ReportVerifier.verify(outDir);
        if (!ok) {
            System.exit(1);
        }
    }

    private static void runMatrix(Map<String, String> flags) throws Exception {
        Path suitesDir = Path.of(requireFlag(flags, "--suites-dir")).toAbsolutePath().normalize();
        Path runsDir = Path.of(requireFlag(flags, "--runs-dir")).toAbsolutePath().normalize();
        Path launchSpec = Path.of(requireFlag(flags, "--launch-spec")).toAbsolutePath().normalize();
        String mcVersion = flags.getOrDefault("--mc-version", "1.21.1");
        String loader = flags.getOrDefault("--loader", "neoforge");
        String suitesArg = flags.getOrDefault("--suites", "all");
        String scenariosFilter = flags.getOrDefault("--scenarios", "");
        String modeArg = flags.getOrDefault("--mode", "serial");
        int concurrency = Integer.parseInt(flags.getOrDefault("--concurrency", "2"));
        String jechJar = flags.getOrDefault("--jech-jar", "");
        String neoVersion = flags.getOrDefault("--neo-version", "");
        boolean headless = Boolean.parseBoolean(flags.getOrDefault("--headless", "true"));
        boolean offline = flags.containsKey("--offline");

        List<Path> selected = resolveSelectedSuites(suitesDir, mcVersion, loader, suitesArg);
        if (selected.isEmpty()) {
            throw new IllegalArgumentException("No suites matched selector: " + suitesArg
                    + " (mc=" + mcVersion + ", loader=" + loader + ")");
        }
        SuiteMatrixRunner.ExecutionMode mode = SuiteMatrixRunner.ExecutionMode.parse(modeArg);
        boolean ok = SuiteMatrixRunner.runMatrix(
                selected, suitesDir, runsDir, launchSpec, jechJar, neoVersion,
                scenariosFilter, mode, concurrency, headless, offline);
        if (!ok) {
            System.exit(1);
        }
    }

    private static List<Path> resolveSelectedSuites(
            Path suitesDir,
            String mcVersion,
            String loader,
            String suitesArg
    ) throws Exception {
        if ("all".equalsIgnoreCase(suitesArg) || "*".equals(suitesArg)) {
            return listSuiteYamls(suitesDir, mcVersion, loader);
        }
        List<Path> out = new ArrayList<>();
        for (String token : suitesArg.split(",")) {
            String name = token.trim();
            if (name.isEmpty()) continue;
            Path direct = Path.of(name);
            if (Files.isRegularFile(direct)) {
                out.add(direct.toAbsolutePath().normalize());
                continue;
            }
            Path underRoot = suitesDir.getParent().resolve(name);
            if (Files.isRegularFile(underRoot)) {
                out.add(underRoot.toAbsolutePath().normalize());
                continue;
            }
            String fileName = name.endsWith(".yaml") ? name : name + ".yaml";
            Path byVersionLoader = suitesDir.resolve(mcVersion).resolve(loader).resolve(fileName);
            if (Files.isRegularFile(byVersionLoader)) {
                out.add(byVersionLoader.toAbsolutePath().normalize());
                continue;
            }
            throw new IllegalArgumentException("Suite not found: " + name + " (checked " + byVersionLoader + ")");
        }
        return out;
    }

    private static List<Path> listSuiteYamls(Path suitesDir, String mcVersion, String loader) throws Exception {
        Path targetDir = suitesDir.resolve(mcVersion).resolve(loader);
        if (!Files.isDirectory(targetDir)) {
            throw new IllegalStateException("Suites directory not found: " + targetDir);
        }
        try (var stream = Files.list(targetDir)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(p -> {
                        String n = p.getFileName().toString();
                        return n.endsWith(".yaml") || n.endsWith(".yml");
                    })
                    .sorted()
                    .toList();
        }
    }

    private static List<Path> listAllSuiteYamls(Path suitesDir) throws Exception {
        if (!Files.isDirectory(suitesDir)) {
            throw new IllegalStateException("Suites root directory not found: " + suitesDir);
        }
        try (var stream = Files.walk(suitesDir)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(p -> {
                        Path rel = suitesDir.relativize(p);
                        for (Path part : rel) {
                            if ("scenes".equals(part.toString())) {
                                return false;
                            }
                        }
                        String n = p.getFileName().toString();
                        return n.endsWith(".yaml") || n.endsWith(".yml");
                    })
                    .sorted()
                    .toList();
        }
    }

    private static Map<String, String> parseFlags(String[] args, int start) {
        Map<String, String> flags = new HashMap<>();
        for (int i = start; i < args.length; i++) {
            String token = args[i];
            if (token.startsWith("--")) {
                if (i + 1 < args.length && !args[i + 1].startsWith("--")) {
                    flags.put(token, args[++i]);
                } else {
                    flags.put(token, "true");
                }
            }
        }
        return flags;
    }

    private static String requireFlag(Map<String, String> flags, String key) {
        String value = flags.get(key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing required option: " + key);
        }
        return value;
    }
}
