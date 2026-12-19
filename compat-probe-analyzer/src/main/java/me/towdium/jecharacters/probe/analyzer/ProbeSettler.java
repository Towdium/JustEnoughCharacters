package me.towdium.jecharacters.probe.analyzer;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import me.towdium.jecharacters.probe.analyzer.GenerateYamlHelper.InsertedTarget;
import me.towdium.jecharacters.probe.model.ProbeManifest;
import me.towdium.jecharacters.probe.model.ProbeReport;
import me.towdium.jecharacters.probe.model.ProbeReport.CandidateRuntimeResult;
import me.towdium.jecharacters.probe.runtime.ProbePayloadCodec;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Settles a user-uploaded {@link ProbeReport} (JSON or Markdown/GitHub comment containing the
 * embedded payload) into verified {@code generate.yaml} additions and a reviewable settlement summary.
 */
public class ProbeSettler {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public static final class SettleOptions {
        public Path reportPath;
        public Path generateYamlPath;
        public Path mappingYamlPath;
        public String reportSourceUrl = "";
        public boolean applyChanges = false;
        public boolean includeObserveEquals = false;
    }

    public static final class SettlementResult {
        public String probeId = "";
        public String modName = "";
        public String modVersion = "";
        public String loader = "";
        public String mcVersion = "";
        public Boolean userConfirmedWorked;
        public String userNote = "";
        public String reportSourceUrl = "";
        public List<SettledEntry> approved = new ArrayList<>();
        public List<SettledEntry> needsReview = new ArrayList<>();
        public List<SettledEntry> alreadyPresent = new ArrayList<>();
        public List<ProbeManifest.ExistingTargetInfo> brokenExisting = new ArrayList<>();
        public List<InsertedTarget> appliedToYaml = new ArrayList<>();
        public String markdownSummary = "";

        public String toJson() {
            return GSON.toJson(this);
        }
    }

    public static final class SettledEntry {
        public String type;
        public String target;
        public String normalizedTarget;
        public long pinyinDeltaHits;
        public long totalCalls;
        public boolean uiStackObserved;
        public List<String> screens = new ArrayList<>();
        public List<String> callerMethods = new ArrayList<>();
        public String reason = "";
    }

    public SettlementResult settle(SettleOptions options) throws IOException {
        String raw = Files.readString(options.reportPath, StandardCharsets.UTF_8);
        String jsonPayload = extractJsonPayload(raw);
        ProbeReport report = ProbeReport.fromJson(jsonPayload);

        Map<String, List<String>> existingYaml = GenerateYamlHelper.readGenerateYaml(options.generateYamlPath);
        Map<String, String> mappings = GenerateYamlHelper.readMappingYaml(options.mappingYamlPath);
        boolean isFabric = "fabric".equalsIgnoreCase(report.loader);

        Set<String> existingKeys = new LinkedHashSet<>();
        for (Map.Entry<String, List<String>> e : existingYaml.entrySet()) {
            for (String t : e.getValue()) {
                existingKeys.add(e.getKey() + "|" + t);
                if (isFabric) {
                    existingKeys.add(e.getKey() + "|" + GenerateYamlHelper.applyFabricMapping(t, mappings));
                }
            }
        }

        SettlementResult result = new SettlementResult();
        result.probeId = report.probeId;
        result.modName = (report.targetMod.name != null && !report.targetMod.name.isBlank())
                ? report.targetMod.name
                : String.join(", ", report.targetMod.modIds);
        result.modVersion = report.targetMod.version != null ? report.targetMod.version : "";
        result.loader = report.loader;
        result.mcVersion = report.mcVersion;
        result.userConfirmedWorked = report.userFeedback.confirmedWorked;
        result.userNote = report.userFeedback.note != null ? report.userFeedback.note : "";
        result.reportSourceUrl = options.reportSourceUrl != null ? options.reportSourceUrl : "";

        for (ProbeManifest.ExistingTargetInfo info : report.existingTargets) {
            if (!"PRESENT".equals(info.status)) {
                result.brokenExisting.add(info);
            }
        }

        for (CandidateRuntimeResult r : report.results) {
            if (r.pinyinDeltaHits <= 0) {
                continue;
            }
            if (!GenerateYamlHelper.isValidTargetFormat(r.target)) {
                continue;
            }
            String normalized = isFabric ? GenerateYamlHelper.reverseFabricMapping(r.target, mappings) : r.target;
            SettledEntry entry = new SettledEntry();
            entry.type = r.type;
            entry.target = r.target;
            entry.normalizedTarget = normalized;
            entry.pinyinDeltaHits = r.pinyinDeltaHits;
            entry.totalCalls = r.totalCalls;
            entry.uiStackObserved = r.uiStackObserved;
            entry.screens = r.screens != null ? new ArrayList<>(r.screens) : new ArrayList<>();
            entry.callerMethods = r.callerMethods != null ? new ArrayList<>(r.callerMethods) : new ArrayList<>();

            if (r.alreadyConfigured
                    || existingKeys.contains(r.type + "|" + r.target)
                    || existingKeys.contains(r.type + "|" + normalized)) {
                entry.reason = "Already present in generate.yaml";
                result.alreadyPresent.add(entry);
                continue;
            }

            if (r.errors > 0) {
                entry.reason = "Runtime errors observed (" + r.errors + ")";
                result.needsReview.add(entry);
                continue;
            }

            if ("equals".equals(r.type) && !options.includeObserveEquals) {
                entry.reason = "`equals` target requires maintainer review to avoid false positives";
                result.needsReview.add(entry);
                continue;
            }

            boolean strongSignal = r.uiStackObserved
                    || r.sessionPinyinDeltaHits > 0
                    || r.pinyinDeltaHits >= 2
                    || r.staticScore >= 35
                    || "suffix".equals(r.type);

            if (strongSignal) {
                entry.reason = buildApprovalReason(r);
                result.approved.add(entry);
            } else {
                entry.reason = "Single non-UI hit with low static score; review before adding";
                result.needsReview.add(entry);
            }
        }

        if (options.applyChanges && options.generateYamlPath != null && !result.approved.isEmpty()) {
            String comment = buildYamlComment(result);
            List<InsertedTarget> toInsert = new ArrayList<>();
            for (SettledEntry e : result.approved) {
                toInsert.add(new InsertedTarget(e.type, e.normalizedTarget, comment));
            }
            result.appliedToYaml = GenerateYamlHelper.appendTargetsToYaml(options.generateYamlPath, toInsert);
        }

        result.markdownSummary = renderSettlementMarkdown(result);
        return result;
    }

    public static String extractJsonPayload(String text) {
        return ProbePayloadCodec.decodeToJson(text);
    }

    private static String buildApprovalReason(CandidateRuntimeResult r) {
        List<String> parts = new ArrayList<>();
        parts.add(r.pinyinDeltaHits + " pinyin delta hit(s)");
        if (r.uiStackObserved) parts.add("UI stack verified");
        if (r.sessionPinyinDeltaHits > 0) parts.add("in-session hit");
        if (r.screens != null && !r.screens.isEmpty()) parts.add("screen=" + r.screens.get(0));
        return String.join(", ", parts);
    }

    private static String buildYamlComment(SettlementResult r) {
        StringBuilder sb = new StringBuilder();
        sb.append(r.modName.isBlank() ? r.probeId : r.modName);
        if (!r.modVersion.isBlank()) {
            sb.append(" (verified via compat-probe on ").append(r.mcVersion).append("-").append(r.loader)
                    .append(" ").append(r.modVersion).append(")");
        } else {
            sb.append(" (verified via compat-probe on ").append(r.mcVersion).append("-").append(r.loader).append(")");
        }
        return sb.toString();
    }

    private static String renderSettlementMarkdown(SettlementResult r) {
        StringBuilder sb = new StringBuilder();
        sb.append("## JECh Compat Probe Settlement (`").append(r.probeId).append("`)\n\n");
        sb.append("- **Mod**: `").append(r.modName).append("` (`").append(r.modVersion).append("`, `")
                .append(r.mcVersion).append("` / `").append(r.loader).append("`)\n");
        if (r.reportSourceUrl != null && !r.reportSourceUrl.isBlank()) {
            sb.append("- **Raw Probe Upload**: ").append(r.reportSourceUrl).append("\n");
        }
        if (r.userConfirmedWorked != null) {
            sb.append("- **User In-Game Verification**: ")
                    .append(r.userConfirmedWorked ? "Confirmed working" : "Reported NOT working");
            if (!r.userNote.isBlank()) sb.append(" — ").append(r.userNote);
            sb.append("\n");
        }
        sb.append("- **Auto-approved targets**: `").append(r.approved.size()).append("`\n");
        sb.append("- **Needs maintainer review**: `").append(r.needsReview.size()).append("`\n");
        sb.append("- **Applied to `generate.yaml`**: `").append(r.appliedToYaml.size()).append("`\n\n");

        if (!r.approved.isEmpty()) {
            sb.append("### Approved Targets\n\n");
            sb.append("| Type | Target (`generate.yaml`) | Pinyin Hits | UI Stack | Screens | Reason |\n");
            sb.append("| :-: | :--- | --: | :-: | :--- | :--- |\n");
            for (SettledEntry e : r.approved) {
                sb.append("| `").append(e.type).append("` | `").append(e.normalizedTarget.replace("|", "\\|"))
                        .append("` | **").append(e.pinyinDeltaHits).append("** | ")
                        .append(e.uiStackObserved ? "yes" : "no").append(" | ")
                        .append(e.screens.isEmpty() ? "-" : String.join(", ", e.screens))
                        .append(" | ").append(e.reason).append(" |\n");
            }
            sb.append("\n");
        }

        if (!r.needsReview.isEmpty()) {
            sb.append("### Needs Maintainer Review\n\n");
            for (SettledEntry e : r.needsReview) {
                sb.append("- `").append(e.type).append("`: `").append(e.normalizedTarget)
                        .append("` (hits=").append(e.pinyinDeltaHits).append(") — ").append(e.reason).append("\n");
            }
            sb.append("\n");
        }

        if (!r.brokenExisting.isEmpty()) {
            sb.append("### Broken Existing Targets Flagged\n\n");
            for (ProbeManifest.ExistingTargetInfo info : r.brokenExisting) {
                sb.append("- **[").append(info.status).append("]** `").append(info.type).append("`: `")
                        .append(info.target).append("` — ").append(info.detail).append("\n");
            }
            sb.append("\n");
        }
        return sb.toString();
    }
}
