package dev.vfyjxf.jechcompat.api.report;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Structured machine-readable compatibility run report written atomically to report.json. */
public final class CompatReport {
    public String suiteId;
    public String mcVersion;
    public String loader;
    public boolean headless;
    public String status = CompatStatus.PASS.name();
    public long startedAtMs;
    public long finishedAtMs;
    public long durationMs;
    public String fatalError;
    public Map<String, String> environment = new LinkedHashMap<>();
    public List<TransformAuditRecord> transformAudits = new ArrayList<>();
    public List<ScenarioReport> scenarios = new ArrayList<>();
    public Totals totals = new Totals();

    public enum CompatStatus {
        PASS,
        SKIPPED,
        FAIL,
        ERROR,
        HUNG;

        public static CompatStatus worst(CompatStatus a, CompatStatus b) {
            return rank(a) >= rank(b) ? a : b;
        }

        private static int rank(CompatStatus s) {
            switch (s) {
                case PASS:
                    return 0;
                case SKIPPED:
                    return 1;
                case FAIL:
                    return 2;
                case ERROR:
                    return 3;
                case HUNG:
                    return 4;
                default:
                    return 4;
            }
        }
    }

    public static final class TransformAuditRecord {
        public String transformer;
        public String target;
        public boolean passed;
        public int matchedCount;
        public String detail;
    }

    public static final class ScenarioReport {
        public String name;
        public String status = CompatStatus.PASS.name();
        public long durationMs;
        public List<StepReport> steps = new ArrayList<>();
    }

    public static final class StepReport {
        public int index;
        public String action;
        public String label;
        public String status = CompatStatus.PASS.name();
        public long durationMs;
        public String detail;
        public String screenshot;
        public Map<String, Object> metrics = new LinkedHashMap<>();
    }

    public static final class Totals {
        public int scenariosPassed;
        public int scenariosFailed;
        public int scenariosError;
        public int stepsPassed;
        public int stepsFailed;
    }
}
