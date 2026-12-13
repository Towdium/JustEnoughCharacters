package dev.vfyjxf.jechcompat.core;

import dev.vfyjxf.jechcompat.api.report.CompatReport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ReportVerifierTest {

    @Test
    void failsClosedWhenReportMissing(@TempDir Path outDir) throws Exception {
        assertFalse(ReportVerifier.verify(outDir));
    }

    @Test
    void passesAndWritesJUnitXml(@TempDir Path outDir) throws Exception {
        CompatReport report = new CompatReport();
        report.suiteId = "vanilla_creative";
        report.status = CompatReport.CompatStatus.PASS.name();
        report.durationMs = 1234;
        CompatReport.ScenarioReport sc = new CompatReport.ScenarioReport();
        sc.name = "creative_search";
        sc.status = CompatReport.CompatStatus.PASS.name();
        CompatReport.StepReport st = new CompatReport.StepReport();
        st.index = 0;
        st.action = "assert_jech_triggered";
        st.status = CompatReport.CompatStatus.PASS.name();
        sc.steps.add(st);
        report.scenarios.add(sc);
        report.totals.scenariosPassed = 1;
        report.totals.stepsPassed = 1;

        Files.writeString(outDir.resolve("report.json"), SpecLoader.GSON.toJson(report));
        assertTrue(ReportVerifier.verify(outDir));
        assertTrue(Files.isRegularFile(outDir.resolve("junit.xml")));
    }
}
