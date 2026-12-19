package me.towdium.jecharacters.probe.runtime;

import me.towdium.jecharacters.probe.model.ProbeManifest;
import me.towdium.jecharacters.probe.model.ProbeReport;
import me.towdium.jecharacters.probe.model.ProbeReport.CandidateRuntimeResult;
import me.towdium.jecharacters.probe.model.ProbeReport.SampleMatch;
import me.towdium.jecharacters.probe.model.ProbeReport.StackSample;

import java.util.List;

/**
 * Renders a concise, GitHub-Issue-ready Markdown settlement summary containing both human-readable
 * evidence and an embedded machine-readable JSON payload for automated CI settlement.
 */
public final class ProbeReportRenderer {

    private ProbeReportRenderer() {
    }

    public static String renderMarkdown(ProbeReport report) {
        StringBuilder sb = new StringBuilder();
        sb.append("## JECh Compat Probe Report (`").append(safe(report.probeId)).append("`)\n\n");

        sb.append("- **Target Mod**: `").append(safe(report.targetMod.name)).append("`")
                .append(" (modIds: `").append(String.join(", ", report.targetMod.modIds)).append("`")
                .append(", version: `").append(safe(report.targetMod.version)).append("`)\n");
        sb.append("- **Environment**: Minecraft `").append(safe(report.mcVersion))
                .append("` / `").append(safe(report.loader))
                .append("` / JECh `").append(safe(report.jechVersion))
                .append("` / lang `").append(safe(report.languageCode)).append("`\n");
        sb.append("- **Runtime Summary**: transformed `").append(report.summary.transformedMethods)
                .append("` methods across `").append(report.summary.transformedClasses)
                .append("` classes; invoked `").append(report.summary.candidatesInvoked)
                .append("`, CJK calls `").append(report.summary.candidatesWithCjkCalls)
                .append("`, **pinyin-matched candidates: `").append(report.summary.candidatesWithPinyinDelta).append("`**\n");

        if (report.userFeedback.confirmedWorked != null) {
            sb.append("- **User Confirmation**: ")
                    .append(report.userFeedback.confirmedWorked ? "YES (worked in-game)" : "NO (did not work in-game)");
            if (report.userFeedback.note != null && !report.userFeedback.note.isBlank()) {
                sb.append(" — ").append(report.userFeedback.note);
            }
            sb.append("\n");
        }
        sb.append("\n");

        List<CandidateRuntimeResult> hits = report.results.stream()
                .filter(r -> r.pinyinDeltaHits > 0)
                .toList();

        if (!hits.isEmpty()) {
            sb.append("### Meaningful Targets (Pinyin Delta Confirmed)\n\n");
            sb.append("| # | Type | Target | Pinyin Hits | Total Calls | UI Stack | Screens | Sample Match |\n");
            sb.append("| :-: | :-: | :--- | --: | --: | :-: | :--- | :--- |\n");
            for (CandidateRuntimeResult r : hits) {
                String sampleStr = "";
                if (!r.sampleMatches.isEmpty()) {
                    SampleMatch m = r.sampleMatches.get(0);
                    sampleStr = "`" + escCell(m.query) + "` -> `" + escCell(m.haystack) + "`";
                }
                String screensStr = r.screens.isEmpty() ? "-" : String.join(", ", r.screens);
                sb.append("| ").append(r.id)
                        .append(" | `").append(r.type).append("`")
                        .append(" | `").append(escCell(r.target)).append("`")
                        .append(r.alreadyConfigured ? " *(existing)*" : "")
                        .append(" | **").append(r.pinyinDeltaHits).append("**")
                        .append(" | ").append(r.totalCalls)
                        .append(" | ").append(r.uiStackObserved ? "yes" : "no")
                        .append(" | ").append(escCell(screensStr))
                        .append(" | ").append(sampleStr)
                        .append(" |\n");
            }
            sb.append("\n");

            sb.append("<details>\n<summary>Captured Call Stacks</summary>\n\n");
            for (CandidateRuntimeResult r : hits) {
                sb.append("#### #").append(r.id).append(" `").append(r.type).append("` `").append(r.target).append("`\n");
                if (!r.callerMethods.isEmpty()) {
                    sb.append("- Target-mod stack frames: `").append(String.join("`, `", r.callerMethods)).append("`\n");
                }
                for (StackSample s : r.stackSamples) {
                    sb.append("```text\n");
                    if (s.screen != null && !s.screen.isEmpty()) {
                        sb.append("[Screen: ").append(s.screen).append("]\n");
                    }
                    for (String f : s.frames) {
                        sb.append("  at ").append(f).append("\n");
                    }
                    sb.append("```\n");
                }
            }
            sb.append("</details>\n\n");
        } else {
            sb.append("### No Pinyin-Delta Hits Recorded\n\n");
            sb.append("No instrumented candidate observed a Chinese text matching a pinyin query yet.\n");
            sb.append("Make sure the game language is Chinese (`zh_cn`/`zh_tw`), open the mod's search box, type pinyin (e.g. `tie`, `zuan`, `shi`), then run `/jechprobe export`.\n\n");
        }

        if (!report.recommendedYamlLines.isEmpty()) {
            sb.append("### Suggested `generate.yaml` Additions\n\n```yaml\n");
            for (String line : report.recommendedYamlLines) {
                sb.append(line).append("\n");
            }
            sb.append("```\n\n");
        }

        List<ProbeManifest.ExistingTargetInfo> broken = report.existingTargets.stream()
                .filter(e -> "MISSING_IN_JAR".equals(e.status))
                .toList();
        if (!broken.isEmpty()) {
            sb.append("### Broken Existing Targets Detected in Static Scan\n\n");
            for (ProbeManifest.ExistingTargetInfo e : broken) {
                sb.append("- `").append(e.type).append("`: `").append(e.target).append("` — ").append(e.detail).append("\n");
            }
            sb.append("\n");
        }

        // Embed compact JSON payload inside HTML comments + collapsed details so users can paste
        // this entire file directly into a GitHub Issue comment to trigger automated CI settlement.
        ProbeReport compact = createCompactCopy(report);
        sb.append("<details>\n<summary>Machine-Readable Settlement Payload (do not edit)</summary>\n\n");
        sb.append(ProbeReport.REPORT_START_MARKER).append("\n");
        sb.append("```json\n");
        sb.append(compact.toCompactJson()).append("\n");
        sb.append("```\n");
        sb.append(ProbeReport.REPORT_END_MARKER).append("\n");
        sb.append("</details>\n");

        return sb.toString();
    }

    private static ProbeReport createCompactCopy(ProbeReport full) {
        ProbeReport c = new ProbeReport();
        c.schemaVersion = full.schemaVersion;
        c.probeId = full.probeId;
        c.generatedAt = full.generatedAt;
        c.loader = full.loader;
        c.mcVersion = full.mcVersion;
        c.jechVersion = full.jechVersion;
        c.languageCode = full.languageCode;
        c.targetMod = full.targetMod;
        c.userFeedback = full.userFeedback;
        c.summary = full.summary;
        c.existingTargets = full.existingTargets;
        c.recommendedYamlLines = full.recommendedYamlLines;
        // Keep only pinyin-delta hits + top 10 active CJK candidates to stay well under GitHub comment size limits.
        int nonDeltaKept = 0;
        for (CandidateRuntimeResult r : full.results) {
            if (r.pinyinDeltaHits > 0 || r.alreadyConfigured) {
                c.results.add(r);
            } else if (r.cjkCalls > 0 && nonDeltaKept < 10) {
                c.results.add(r);
                nonDeltaKept++;
            }
        }
        return c;
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    private static String escCell(String s) {
        if (s == null) return "";
        return s.replace("|", "\\|").replace("\n", " ");
    }
}
