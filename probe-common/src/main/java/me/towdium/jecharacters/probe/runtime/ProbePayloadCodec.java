package me.towdium.jecharacters.probe.runtime;

import me.towdium.jecharacters.probe.model.ProbeReport;
import me.towdium.jecharacters.probe.model.ProbeReport.CandidateRuntimeResult;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Encodes and decodes {@link ProbeReport} payloads in a corruption-proof gzip+Base64 envelope
 * so paste hosts with aggressive IP/secret redactors (such as mclo.gs) cannot mangle JSON fields
 * or Minecraft version strings.
 */
public final class ProbePayloadCodec {

    public static final String B64_START_MARKER = "JECH_PROBE_B64_START";
    public static final String B64_END_MARKER = "JECH_PROBE_B64_END";

    private ProbePayloadCodec() {
    }

    public static String encodeForPaste(ProbeReport fullReport) {
        ProbeReport compact = trimForUpload(fullReport);
        String compactJson = compact.toCompactJson();
        String b64 = gzipBase64(compactJson);

        StringBuilder sb = new StringBuilder();
        sb.append("=== JECh Compat Probe Report ===\n");
        sb.append("ProbeId: ").append(safe(compact.probeId)).append("\n");
        sb.append("Mod: ").append(safe(compact.targetMod.name))
                .append(" (").append(safe(compact.targetMod.version)).append(")\n");
        sb.append("Loader: ").append(safe(compact.loader)).append(" / MC ").append(safe(compact.mcVersion)).append("\n");
        sb.append("UserConfirmed: ").append(compact.userFeedback.confirmedWorked == null ? "unspecified" : compact.userFeedback.confirmedWorked).append("\n");
        sb.append("PinyinHitCandidates: ").append(compact.summary.candidatesWithPinyinDelta)
                .append(" / Transformed: ").append(compact.summary.transformedMethods).append("\n");
        for (CandidateRuntimeResult r : compact.results) {
            if (r.pinyinDeltaHits > 0) {
                sb.append("  HIT [").append(r.type).append("] hits=").append(r.pinyinDeltaHits)
                        .append(" ui=").append(r.uiStackObserved)
                        .append(" target=").append(r.target).append("\n");
            }
        }
        sb.append("\n");
        sb.append(B64_START_MARKER).append("\n");
        // Wrap at 100 chars per line for clean rendering on paste sites
        for (int i = 0; i < b64.length(); i += 100) {
            sb.append(b64, i, Math.min(b64.length(), i + 100)).append("\n");
        }
        sb.append(B64_END_MARKER).append("\n");
        return sb.toString();
    }

    public static String decodeToJson(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            throw new IllegalArgumentException("Empty probe report input");
        }
        int b64Start = rawText.indexOf(B64_START_MARKER);
        int b64End = rawText.indexOf(B64_END_MARKER);
        if (b64Start >= 0 && b64End > b64Start) {
            String encoded = rawText.substring(b64Start + B64_START_MARKER.length(), b64End)
                    .replaceAll("\\s+", "");
            return gunzipBase64(encoded);
        }

        String trimmed = rawText.trim();
        if (trimmed.startsWith("{")) {
            return trimmed;
        }

        int mdStart = rawText.indexOf(ProbeReport.REPORT_START_MARKER);
        int mdEnd = rawText.indexOf(ProbeReport.REPORT_END_MARKER);
        if (mdStart >= 0 && mdEnd > mdStart) {
            String between = rawText.substring(mdStart + ProbeReport.REPORT_START_MARKER.length(), mdEnd).trim();
            if (between.startsWith("```")) {
                int firstNl = between.indexOf('\n');
                if (firstNl > 0) between = between.substring(firstNl + 1);
                int closeFence = between.lastIndexOf("```");
                if (closeFence >= 0) between = between.substring(0, closeFence);
            }
            return between.trim();
        }

        throw new IllegalArgumentException("Could not find valid JECh probe JSON or encoded payload");
    }

    public static ProbeReport trimForUpload(ProbeReport full) {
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
        c.advisories = full.advisories;
        c.recommendedYamlLines = full.recommendedYamlLines;

        int nonDeltaKept = 0;
        for (CandidateRuntimeResult r : full.results) {
            if (r.pinyinDeltaHits > 0 || r.alreadyConfigured) {
                c.results.add(r);
            } else if ((r.cjkCalls > 0 || r.totalCalls > 0) && nonDeltaKept < 12) {
                c.results.add(r);
                nonDeltaKept++;
            }
        }
        return c;
    }

    private static String gzipBase64(String text) {
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            try (GZIPOutputStream gz = new GZIPOutputStream(baos)) {
                gz.write(text.getBytes(StandardCharsets.UTF_8));
            }
            return Base64.getEncoder().encodeToString(baos.toByteArray());
        } catch (IOException e) {
            throw new IllegalStateException("Failed to compress probe payload", e);
        }
    }

    private static String gunzipBase64(String b64) {
        try {
            byte[] compressed = Base64.getDecoder().decode(b64);
            try (GZIPInputStream gz = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
                return new String(gz.readAllBytes(), StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("Failed to decode gzip+Base64 probe payload", e);
        }
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
