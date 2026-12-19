package me.towdium.jecharacters.probe.model;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Static-analysis output embedded into a customized JECh probe harness jar.
 */
public class ProbeManifest {

    public static final int CURRENT_SCHEMA_VERSION = 1;
    public static final String RESOURCE_PATH = "me/towdium/jecharacters/probe/probe-manifest.json";

    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    public int schemaVersion = CURRENT_SCHEMA_VERSION;
    public String probeId = "local";
    public String createdAt = "";
    public String loader = "neoforge";
    public String mcVersion = "1.21.1";
    public String issueType = "missing";
    public String issueNumber = "";
    public String repository = "";
    public String issueUrl = "";
    public String suffixClassName = "net/minecraft/client/searchtree/SuffixArray";
    public TargetModInfo targetMod = new TargetModInfo();
    public List<ExistingTargetInfo> existingTargets = new ArrayList<>();
    public List<ProbeCandidate> candidates = new ArrayList<>();
    public List<AdvisorySite> advisories = new ArrayList<>();

    public String toJson() {
        return GSON.toJson(this);
    }

    public static ProbeManifest fromJson(String json) {
        ProbeManifest manifest = GSON.fromJson(json, ProbeManifest.class);
        if (manifest == null) {
            throw new IllegalArgumentException("Empty probe manifest JSON");
        }
        manifest.normalize();
        return manifest;
    }

    public static ProbeManifest fromStream(InputStream is) {
        ProbeManifest manifest = GSON.fromJson(new InputStreamReader(is, StandardCharsets.UTF_8), ProbeManifest.class);
        if (manifest == null) {
            throw new IllegalArgumentException("Empty probe manifest stream");
        }
        manifest.normalize();
        return manifest;
    }

    public void normalize() {
        if (targetMod == null) targetMod = new TargetModInfo();
        if (targetMod.modIds == null) targetMod.modIds = new ArrayList<>();
        if (targetMod.packages == null) targetMod.packages = new ArrayList<>();
        if (existingTargets == null) existingTargets = new ArrayList<>();
        if (candidates == null) candidates = new ArrayList<>();
        if (advisories == null) advisories = new ArrayList<>();
        for (ProbeCandidate c : candidates) {
            c.normalize();
        }
    }

    public static class TargetModInfo {
        public List<String> modIds = new ArrayList<>();
        public String name = "";
        public String version = "";
        public String fileName = "";
        public String sha256 = "";
        public String sourceUrl = "";
        public List<String> packages = new ArrayList<>();
    }

    public static class ExistingTargetInfo {
        public String type = "";
        public String target = "";
        public String mappedTarget = "";
        public String status = "PRESENT"; // PRESENT | MISSING_IN_JAR | CLASS_NOT_IN_JAR
        public String detail = "";
    }

    public static class AdvisorySite {
        public String pattern = ""; // e.g. String.indexOf, String.equalsIgnoreCase, String.regionMatches
        public String target = "";
        public int score = 0;
        public List<String> signals = new ArrayList<>();
    }

    public static class ProbeCandidate {
        public int id;
        public String type = "contains"; // contains | startsWith | regExp | equals | suffix
        public String target = "";       // dot.class.Name:method(Desc)Ret
        public String owner = "";        // internal/class/Name
        public String methodName = "";
        public String methodDesc = "";
        public int score = 0;
        public String tier = "medium";   // high | medium | low
        public String mode = "active";   // active | observe | existing
        public boolean alreadyConfigured = false;
        public String sourceJar = "";
        public List<String> signals = new ArrayList<>();
        public List<String> callPatterns = new ArrayList<>();

        public void normalize() {
            if (signals == null) signals = new ArrayList<>();
            if (callPatterns == null) callPatterns = new ArrayList<>();
            if ((owner == null || owner.isEmpty() || methodName == null || methodName.isEmpty() || methodDesc == null || methodDesc.isEmpty())
                    && target != null && target.contains(":")) {
                int colon = target.indexOf(':');
                String cls = target.substring(0, colon);
                String rest = target.substring(colon + 1);
                int paren = rest.indexOf('(');
                if (paren > 0) {
                    this.owner = cls.replace('.', '/');
                    this.methodName = rest.substring(0, paren);
                    this.methodDesc = rest.substring(paren);
                }
            } else if (owner != null) {
                this.owner = owner.replace('.', '/');
            }
            if (mode == null || mode.isEmpty()) {
                this.mode = alreadyConfigured ? "existing" : ("equals".equals(type) ? "observe" : "active");
            }
        }
    }
}
