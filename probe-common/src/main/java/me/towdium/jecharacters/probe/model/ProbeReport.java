package me.towdium.jecharacters.probe.model;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.util.ArrayList;
import java.util.List;

/**
 * Runtime report exported from the client after user in-game testing,
 * designed for easy GitHub Issue upload and automated settlement.
 */
public class ProbeReport {

    public static final int CURRENT_SCHEMA_VERSION = 1;
    public static final String REPORT_START_MARKER = "<!-- JECH_PROBE_REPORT_START -->";
    public static final String REPORT_END_MARKER = "<!-- JECH_PROBE_REPORT_END -->";

    private static final Gson PRETTY_GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    private static final Gson COMPACT_GSON = new GsonBuilder()
            .disableHtmlEscaping()
            .create();

    public int schemaVersion = CURRENT_SCHEMA_VERSION;
    public String probeId = "";
    public String generatedAt = "";
    public String loader = "";
    public String mcVersion = "";
    public String jechVersion = "";
    public String languageCode = "";
    public ProbeManifest.TargetModInfo targetMod = new ProbeManifest.TargetModInfo();
    public UserFeedback userFeedback = new UserFeedback();
    public RuntimeSummary summary = new RuntimeSummary();
    public List<CandidateRuntimeResult> results = new ArrayList<>();
    public List<ProbeManifest.ExistingTargetInfo> existingTargets = new ArrayList<>();
    public List<ProbeManifest.AdvisorySite> advisories = new ArrayList<>();
    public List<String> recommendedYamlLines = new ArrayList<>();

    public String toPrettyJson() {
        return PRETTY_GSON.toJson(this);
    }

    public String toCompactJson() {
        return COMPACT_GSON.toJson(this);
    }

    public static ProbeReport fromJson(String json) {
        ProbeReport report = PRETTY_GSON.fromJson(json, ProbeReport.class);
        if (report == null) {
            throw new IllegalArgumentException("Empty probe report JSON");
        }
        if (report.results == null) report.results = new ArrayList<>();
        if (report.existingTargets == null) report.existingTargets = new ArrayList<>();
        if (report.advisories == null) report.advisories = new ArrayList<>();
        if (report.recommendedYamlLines == null) report.recommendedYamlLines = new ArrayList<>();
        if (report.userFeedback == null) report.userFeedback = new UserFeedback();
        if (report.summary == null) report.summary = new RuntimeSummary();
        if (report.targetMod == null) report.targetMod = new ProbeManifest.TargetModInfo();
        return report;
    }

    public static class UserFeedback {
        public Boolean confirmedWorked = null;
        public String note = "";
        public List<SessionWindow> sessions = new ArrayList<>();
    }

    public static class SessionWindow {
        public String label = "";
        public String startedAt = "";
        public String endedAt = "";
        public long pinyinDeltaHits = 0;
    }

    public static class RuntimeSummary {
        public int totalCandidates = 0;
        public int transformedClasses = 0;
        public int transformedMethods = 0;
        public int candidatesInvoked = 0;
        public int candidatesWithCjkCalls = 0;
        public int candidatesWithPinyinDelta = 0;
        public String globalMode = "active";
        public boolean jechDetected = false;
    }

    public static class CandidateRuntimeResult {
        public int id;
        public String type = "";
        public String target = "";
        public String tier = "";
        public String mode = "";
        public boolean alreadyConfigured = false;
        public int staticScore = 0;
        public boolean transformed = false;
        public long totalCalls = 0;
        public long cjkCalls = 0;
        public long vanillaHits = 0;
        public long jechHits = 0;
        public long pinyinDeltaHits = 0;
        public long sessionPinyinDeltaHits = 0;
        public long errors = 0;
        public boolean uiStackObserved = false;
        public List<String> screens = new ArrayList<>();
        public List<String> callerMethods = new ArrayList<>();
        public List<SampleMatch> sampleMatches = new ArrayList<>();
        public List<StackSample> stackSamples = new ArrayList<>();
    }

    public static class SampleMatch {
        public String haystack = "";
        public String query = "";
        public boolean vanillaResult;
        public boolean jechResult;
        public String screen = "";
        public boolean inSession;
    }

    public static class StackSample {
        public boolean uiFramePresent;
        public String screen = "";
        public List<String> frames = new ArrayList<>();
    }
}
