package dev.vfyjxf.jechcompat.core;

import dev.vfyjxf.jechcompat.api.report.CompatReport;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Fail-closed CI report verifier that parses report.json, emits junit.xml, and reports non-zero on any failure. */
public final class ReportVerifier {

    private ReportVerifier() {}

    public static boolean verify(Path outDir) throws IOException {
        Path reportFile = outDir.resolve("report.json");
        if (!Files.isRegularFile(reportFile)) {
            System.err.println("[jech-compat] FAIL: Missing report.json at " + reportFile
                    + " (client likely crashed before writing report)");
            return false;
        }
        String raw = Files.readString(reportFile, StandardCharsets.UTF_8);
        CompatReport report = SpecLoader.GSON.fromJson(raw, CompatReport.class);
        if (report == null) {
            System.err.println("[jech-compat] FAIL: Empty or invalid report.json");
            return false;
        }

        Path junitFile = outDir.resolve("junit.xml");
        Files.writeString(junitFile, toJUnitXml(report), StandardCharsets.UTF_8);

        System.out.printf("[jech-compat] Suite=%s status=%s duration=%dms (scenarios pass=%d fail=%d err=%d)%n",
                report.suiteId,
                report.status,
                report.durationMs,
                report.totals.scenariosPassed,
                report.totals.scenariosFailed,
                report.totals.scenariosError);

        if (report.fatalError != null && !report.fatalError.isBlank()) {
            System.err.println("[jech-compat] Fatal error: " + report.fatalError);
        }
        for (CompatReport.TransformAuditRecord audit : report.transformAudits) {
            if (!audit.passed) {
                System.err.printf("[jech-compat] L1 Audit FAIL: %s -> %s (%s)%n",
                        audit.transformer, audit.target, audit.detail);
            }
        }
        for (CompatReport.ScenarioReport sc : report.scenarios) {
            if (!CompatReport.CompatStatus.PASS.name().equals(sc.status)) {
                System.err.printf("[jech-compat] Scenario %s -> %s%n", sc.name, sc.status);
                for (CompatReport.StepReport st : sc.steps) {
                    if (!CompatReport.CompatStatus.PASS.name().equals(st.status)) {
                        System.err.printf("  Step #%d [%s] %s: %s%n", st.index, st.action, st.status, st.detail);
                    }
                }
            }
        }

        return CompatReport.CompatStatus.PASS.name().equals(report.status);
    }

    public static String toJUnitXml(CompatReport report) {
        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        xml.append("<testsuites name=\"").append(escape(report.suiteId)).append("\">\n");
        for (CompatReport.ScenarioReport sc : report.scenarios) {
            long failures = sc.steps.stream()
                    .filter(s -> CompatReport.CompatStatus.FAIL.name().equals(s.status))
                    .count();
            long errors = sc.steps.stream()
                    .filter(s -> CompatReport.CompatStatus.ERROR.name().equals(s.status)
                            || CompatReport.CompatStatus.HUNG.name().equals(s.status))
                    .count();
            xml.append("  <testsuite name=\"").append(escape(sc.name))
                    .append("\" tests=\"").append(sc.steps.size())
                    .append("\" failures=\"").append(failures)
                    .append("\" errors=\"").append(errors)
                    .append("\" time=\"").append(sc.durationMs / 1000.0).append("\">\n");
            for (CompatReport.StepReport st : sc.steps) {
                String name = st.label != null && !st.label.isBlank() ? st.label : ("step_" + st.index + "_" + st.action);
                xml.append("    <testcase classname=\"").append(escape(sc.name))
                        .append("\" name=\"").append(escape(name))
                        .append("\" time=\"").append(st.durationMs / 1000.0).append("\"");
                if (CompatReport.CompatStatus.PASS.name().equals(st.status)) {
                    xml.append("/>\n");
                } else {
                    xml.append(">\n");
                    String tag = CompatReport.CompatStatus.FAIL.name().equals(st.status) ? "failure" : "error";
                    xml.append("      <").append(tag).append(" message=\"")
                            .append(escape(st.detail == null ? st.status : st.detail))
                            .append("\"/>\n");
                    xml.append("    </testcase>\n");
                }
            }
            xml.append("  </testsuite>\n");
        }
        xml.append("</testsuites>\n");
        return xml.toString();
    }

    private static String escape(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }
}
