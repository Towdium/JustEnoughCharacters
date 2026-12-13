package dev.vfyjxf.jechcompat.api.spec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Root declarative specification for a JECh mod compatibility test suite. */
public final class CompatSuiteSpec {
    public String id;
    public String mcVersion = "1.21.1";
    public String loader = "neoforge";
    public String jechBaseline = "5.0.0";
    /** Suite status: active (default) | incompatible | skipped */
    public String status = "active";
    /** Human-readable reason when status is incompatible or skipped. */
    public String skipReason = "";
    public String description = "";
    public EnvironmentSpec environment = new EnvironmentSpec();
    public SceneSpec scene = new SceneSpec();
    public AuditSpec audit = new AuditSpec();
    public List<ScenarioSpec> scenarios = new ArrayList<>();
    public List<StepSpec> teardown = new ArrayList<>();

    public static final class EnvironmentSpec {
        public String language = "zh_cn";
        public int guiScale = 2;
        public int windowWidth = 1280;
        public int windowHeight = 720;
        public boolean headless = true;
        public int watchdogSec = 240;
        public Map<String, Object> jechConfig = new LinkedHashMap<>();
        public Map<String, String> files = new LinkedHashMap<>();
        public List<ModDependencySpec> mods = new ArrayList<>();
    }

    public static final class ModDependencySpec {
        public String source; // curseforge | modrinth | maven | local
        public String name;
        public Long projectId;
        public Long fileId;
        public String slug;
        public String version;
        public String versionStrategy = "latest_release"; // latest_release | latest_beta | exact
        public boolean resolveDependencies = true;
        public String path;
        public String coordinates;
        public String repositoryUrl;
        public boolean optional = false;
    }

    public static final class AuditSpec {
        public List<TransformExpectation> expectTransforms = new ArrayList<>();
    }

    public static final class TransformExpectation {
        public String transformer;
        public String targetClassPrefix;
        public String targetClass;
        public int minCount = 1;
    }

    public static final class ScenarioSpec {
        public String name;
        public int timeoutMs = 90_000;
        public boolean requireWorld = true;
        /** Optional per-scenario isolated scene (supports preset: ...); if null, inherits suite scene. */
        public SceneSpec scene;
        /** If true and scene is null, rebuilds the suite base scene before running this scenario. */
        public boolean resetScene = false;
        public List<StepSpec> steps = new ArrayList<>();
    }
}
