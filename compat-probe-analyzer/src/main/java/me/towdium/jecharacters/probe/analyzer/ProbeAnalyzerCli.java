package me.towdium.jecharacters.probe.analyzer;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * CLI entry point for JECh self-service compat probe static scanning and report settlement.
 *
 * <p>Usage:
 * <ul>
 *   <li>{@code scan --jar <jar> [--jar <jar2>] --loader <neoforge|fabric> --out-manifest <json> ...}</li>
 *   <li>{@code settle --report <json|md> --generate-yaml <yaml> [--apply] [--out-summary <md>] [--out-json <json>]}</li>
 * </ul>
 */
public final class ProbeAnalyzerCli {

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            printUsage();
            System.exit(2);
        }
        String cmd = args[0];
        String[] rest = Arrays.copyOfRange(args, 1, args.length);
        switch (cmd) {
            case "scan" -> runScan(rest);
            case "settle" -> runSettle(rest);
            default -> {
                System.err.println("Unknown subcommand: " + cmd);
                printUsage();
                System.exit(2);
            }
        }
    }

    private static void runScan(String[] args) throws Exception {
        ModJarScanner.ScanOptions opts = new ModJarScanner.ScanOptions();
        Path outManifest = null;
        Path outReport = null;

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--jar" -> opts.jars.add(Path.of(nextArg(args, ++i, "--jar")));
                case "--loader" -> opts.loader = nextArg(args, ++i, "--loader");
                case "--mc-version" -> opts.mcVersion = nextArg(args, ++i, "--mc-version");
                case "--probe-id" -> opts.probeId = nextArg(args, ++i, "--probe-id");
                case "--issue-type" -> opts.issueType = nextArg(args, ++i, "--issue-type");
                case "--issue-number" -> opts.issueNumber = nextArg(args, ++i, "--issue-number");
                case "--repo" -> opts.repository = nextArg(args, ++i, "--repo");
                case "--issue-url" -> opts.issueUrl = nextArg(args, ++i, "--issue-url");
                case "--mod-name" -> opts.modNameOverride = nextArg(args, ++i, "--mod-name");
                case "--mod-version" -> opts.modVersionOverride = nextArg(args, ++i, "--mod-version");
                case "--source-url" -> opts.sourceUrl = nextArg(args, ++i, "--source-url");
                case "--generate-yaml" -> opts.generateYamlPath = Path.of(nextArg(args, ++i, "--generate-yaml"));
                case "--mapping-yaml" -> opts.mappingYamlPath = Path.of(nextArg(args, ++i, "--mapping-yaml"));
                case "--extra-packages" -> {
                    String raw = nextArg(args, ++i, "--extra-packages");
                    for (String p : raw.split("[,;\\s]+")) {
                        if (!p.isBlank()) opts.extraPackages.add(p.trim());
                    }
                }
                case "--max-candidates" -> opts.maxCandidates = Integer.parseInt(nextArg(args, ++i, "--max-candidates"));
                case "--out-manifest" -> outManifest = Path.of(nextArg(args, ++i, "--out-manifest"));
                case "--out-report" -> outReport = Path.of(nextArg(args, ++i, "--out-report"));
                default -> throw new IllegalArgumentException("Unknown scan option: " + args[i]);
            }
        }

        ModJarScanner scanner = new ModJarScanner();
        ModJarScanner.ScanResult res = scanner.scan(opts);

        if (outManifest != null) {
            if (outManifest.getParent() != null) Files.createDirectories(outManifest.getParent());
            Files.writeString(outManifest, res.manifest.toJson(), StandardCharsets.UTF_8);
            System.out.println("Wrote probe manifest: " + outManifest + " (" + res.manifest.candidates.size() + " candidates)");
        } else {
            System.out.println(res.manifest.toJson());
        }

        if (outReport != null) {
            if (outReport.getParent() != null) Files.createDirectories(outReport.getParent());
            Files.writeString(outReport, res.markdownReport, StandardCharsets.UTF_8);
            System.out.println("Wrote static analysis report: " + outReport);
        }
    }

    private static void runSettle(String[] args) throws Exception {
        ProbeSettler.SettleOptions opts = new ProbeSettler.SettleOptions();
        Path outSummary = null;
        Path outJson = null;

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--report" -> opts.reportPath = Path.of(nextArg(args, ++i, "--report"));
                case "--report-url" -> opts.reportSourceUrl = nextArg(args, ++i, "--report-url");
                case "--generate-yaml" -> opts.generateYamlPath = Path.of(nextArg(args, ++i, "--generate-yaml"));
                case "--mapping-yaml" -> opts.mappingYamlPath = Path.of(nextArg(args, ++i, "--mapping-yaml"));
                case "--apply" -> opts.applyChanges = true;
                case "--include-equals" -> opts.includeObserveEquals = true;
                case "--out-summary" -> outSummary = Path.of(nextArg(args, ++i, "--out-summary"));
                case "--out-json" -> outJson = Path.of(nextArg(args, ++i, "--out-json"));
                default -> throw new IllegalArgumentException("Unknown settle option: " + args[i]);
            }
        }

        if (opts.reportPath == null) {
            throw new IllegalArgumentException("--report is required");
        }

        ProbeSettler settler = new ProbeSettler();
        ProbeSettler.SettlementResult res = settler.settle(opts);

        if (outSummary != null) {
            if (outSummary.getParent() != null) Files.createDirectories(outSummary.getParent());
            Files.writeString(outSummary, res.markdownSummary, StandardCharsets.UTF_8);
            System.out.println("Wrote settlement summary: " + outSummary);
        } else {
            System.out.println(res.markdownSummary);
        }

        if (outJson != null) {
            if (outJson.getParent() != null) Files.createDirectories(outJson.getParent());
            Files.writeString(outJson, res.toJson(), StandardCharsets.UTF_8);
            System.out.println("Wrote settlement result JSON: " + outJson);
        }
    }

    private static String nextArg(String[] args, int idx, String flag) {
        if (idx >= args.length) {
            throw new IllegalArgumentException("Missing value for " + flag);
        }
        return args[idx];
    }

    private static void printUsage() {
        System.err.println("Usage:");
        System.err.println("  ProbeAnalyzerCli scan --jar <path> [--loader neoforge|fabric] [--generate-yaml <path>] [--mapping-yaml <path>] --out-manifest <path> [--out-report <path>]");
        System.err.println("  ProbeAnalyzerCli settle --report <path> --generate-yaml <path> [--mapping-yaml <path>] [--apply] [--out-summary <path>] [--out-json <path>]");
    }
}
