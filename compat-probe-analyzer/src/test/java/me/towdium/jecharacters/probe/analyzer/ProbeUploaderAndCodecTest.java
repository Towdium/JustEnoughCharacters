package me.towdium.jecharacters.probe.analyzer;

import com.sun.net.httpserver.HttpServer;
import me.towdium.jecharacters.probe.model.ProbeManifest;
import me.towdium.jecharacters.probe.model.ProbeManifest.ProbeCandidate;
import me.towdium.jecharacters.probe.model.ProbeReport;
import me.towdium.jecharacters.probe.runtime.JechExtraConfigAppender;
import me.towdium.jecharacters.probe.runtime.PinyinMatcher;
import me.towdium.jecharacters.probe.runtime.ProbePayloadCodec;
import me.towdium.jecharacters.probe.runtime.ProbeRuntimeEngine;
import me.towdium.jecharacters.probe.runtime.ProbeUploader;
import me.towdium.jecharacters.probe.runtime.ProbeUploader.Protocol;
import me.towdium.jecharacters.probe.runtime.ProbeUploader.UploadEndpoint;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class ProbeUploaderAndCodecTest {

    @TempDir
    Path tempDir;

    @Test
    void codecRoundTripSurvivesSurroundingRedactionNoise() throws Exception {
        ProbeReport report = new ProbeReport();
        report.probeId = "issue-2-searchstats";
        report.loader = "neoforge";
        report.mcVersion = "1.21.1";
        report.targetMod.name = "Search Stats";
        report.targetMod.version = "1.0.0+1.21";

        ProbeReport.CandidateRuntimeResult r = new ProbeReport.CandidateRuntimeResult();
        r.id = 1;
        r.type = "contains";
        r.target = "net.minecraft.client.gui.screens.achievement.StatsScreen$GeneralStatisticsList$Entry:searchstats$matchesSelection(Ljava/lang/String;)Z";
        r.pinyinDeltaHits = 5;
        r.totalCalls = 42;
        r.uiStackObserved = true;
        r.staticScore = 130;
        report.results.add(r);
        report.summary.candidatesWithPinyinDelta = 1;

        String encoded = ProbePayloadCodec.encodeForPaste(report);
        assertTrue(encoded.contains(ProbePayloadCodec.B64_START_MARKER));
        assertTrue(encoded.contains(ProbePayloadCodec.B64_END_MARKER));

        // Simulate mclo.gs redacting dotted version numbers in the human-readable header
        String mangledHeader = encoded.replace("1.21.1", "**.**.**").replace("1.0.0", "**.**.**");
        String decodedJson = ProbePayloadCodec.decodeToJson(mangledHeader);
        ProbeReport restored = ProbeReport.fromJson(decodedJson);

        assertEquals("issue-2-searchstats", restored.probeId);
        assertEquals("1.21.1", restored.mcVersion, "Base64 payload must survive header redaction intact");
        assertEquals(1, restored.results.size());
        assertEquals(5, restored.results.get(0).pinyinDeltaHits);

        // Verify ProbeSettler accepts the encoded paste directly
        Path pasteFile = tempDir.resolve("paste.txt");
        Files.writeString(pasteFile, mangledHeader, StandardCharsets.UTF_8);
        ProbeSettler.SettleOptions opts = new ProbeSettler.SettleOptions();
        opts.reportPath = pasteFile;
        opts.reportSourceUrl = "https://paste.rs/abc123";
        ProbeSettler.SettlementResult settled = new ProbeSettler().settle(opts);

        assertEquals(1, settled.approved.size());
        assertTrue(settled.markdownSummary.contains("https://paste.rs/abc123"));
    }

    @Test
    void multiEndpointUploaderFailsOverToWorkingHost() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        int port = server.getAddress().getPort();

        // Primary returns 503
        server.createContext("/paste-fail", ex -> {
            ex.sendResponseHeaders(503, -1);
            ex.close();
        });
        // Secondary returns 500
        server.createContext("/dpaste-fail", ex -> {
            ex.sendResponseHeaders(500, -1);
            ex.close();
        });
        // Tertiary (mclo.gs protocol) succeeds with JSON
        server.createContext("/mclogs-ok", ex -> {
            byte[] body = "{\"success\":true,\"url\":\"https://mclo.gs/test999\"}".getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(200, body.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(body);
            }
        });
        // Working dpaste endpoint
        server.createContext("/dpaste-ok", ex -> {
            byte[] body = "https://dpaste.org/xyz789\n".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, body.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(body);
            }
        });
        server.start();
        try {
            String base = "http://127.0.0.1:" + port;

            // Failover 1 -> 2 -> 3 (mclo.gs succeeds)
            ProbeUploader u1 = new ProbeUploader(List.of(
                    new UploadEndpoint("paste.rs", base + "/paste-fail", Protocol.PASTE_RS),
                    new UploadEndpoint("dpaste.org", base + "/dpaste-fail", Protocol.DPASTE_ORG),
                    new UploadEndpoint("mclo.gs", base + "/mclogs-ok", Protocol.MCLO_GS)
            ));
            ProbeUploader.UploadResult r1 = u1.upload("hello world");
            assertTrue(r1.ok());
            assertEquals("mclo.gs", r1.provider());
            assertEquals("https://mclo.gs/test999", r1.url());

            // Failover 1 -> 2 (dpaste.org succeeds)
            ProbeUploader u2 = new ProbeUploader(List.of(
                    new UploadEndpoint("paste.rs", base + "/paste-fail", Protocol.PASTE_RS),
                    new UploadEndpoint("dpaste.org", base + "/dpaste-ok", Protocol.DPASTE_ORG)
            ));
            ProbeUploader.UploadResult r2 = u2.upload("hello world");
            assertTrue(r2.ok());
            assertEquals("dpaste.org", r2.provider());
            assertEquals("https://dpaste.org/xyz789", r2.url());

            // All fail -> graceful failure
            ProbeUploader u3 = new ProbeUploader(List.of(
                    new UploadEndpoint("paste.rs", base + "/paste-fail", Protocol.PASTE_RS),
                    new UploadEndpoint("dpaste.org", base + "/dpaste-fail", Protocol.DPASTE_ORG)
            ));
            ProbeUploader.UploadResult r3 = u3.upload("hello world");
            assertFalse(r3.ok());
            assertTrue(r3.error().contains("paste.rs"));
            assertTrue(r3.error().contains("dpaste.org"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void runtimeEngineAutoDemotesThrowingCandidateToObserveMode() {
        ProbeManifest manifest = new ProbeManifest();
        ProbeCandidate cand = new ProbeCandidate();
        cand.id = 1;
        cand.type = "contains";
        cand.target = "com.demo.Search:matches(Ljava/lang/String;)Z";
        cand.mode = "active";
        cand.normalize();
        manifest.candidates.add(cand);

        ProbeRuntimeEngine engine = new ProbeRuntimeEngine(manifest);
        engine.setPinyinMatcher(new PinyinMatcher() {
            @Override
            public boolean isAvailable() {
                return true;
            }

            @Override
            public boolean contains(String haystack, CharSequence query) {
                throw new RuntimeException("boom");
            }

            @Override
            public boolean startsWith(String haystack, String prefix) {
                return false;
            }

            @Override
            public boolean startsWith(String haystack, String prefix, int offset) {
                return false;
            }

            @Override
            public boolean matches(String haystack, String regex) {
                return false;
            }

            @Override
            public Matcher matcher(Pattern pattern, CharSequence haystack) {
                return pattern.matcher(haystack);
            }

            @Override
            public boolean equalsMatch(String haystack, Object other) {
                return false;
            }
        });

        assertTrue(engine.isCandidateActiveEnabled(1));
        assertFalse(engine.evalContains("铁锭", "tie", 1), "Should safely fall back to vanilla false on exception");
        assertFalse(engine.isCandidateActiveEnabled(1), "Throwing candidate must auto-demote to observe mode");
    }

    @Test
    void extraConfigAppenderAppendsDeduplicatedWithoutOverwritingExisting() throws Exception {
        Path configDir = tempDir.resolve("config");
        Files.createDirectories(configDir);
        Path extraFile = configDir.resolve(JechExtraConfigAppender.EXTRA_CONFIG_FILE);
        Files.writeString(extraFile, """
                {
                  "removals": ["old.mod.Foo:bar()V"],
                  "contains": {
                    "additional": [
                      "existing.mod.Search:filter(Ljava/lang/String;)Z"
                    ]
                  },
                  "equals": { "additional": [] },
                  "suffix": { "additional": [] },
                  "regExp": { "additional": [] }
                }
                """, StandardCharsets.UTF_8);

        ProbeReport report = new ProbeReport();
        ProbeReport.CandidateRuntimeResult hitContains = new ProbeReport.CandidateRuntimeResult();
        hitContains.type = "contains";
        hitContains.target = "dev.nick.invsearch.storage.StorageSearchText:stackMatches(Lnet/minecraft/world/item/ItemStack;Ljava/lang/String;)Z";
        hitContains.pinyinDeltaHits = 3;

        ProbeReport.CandidateRuntimeResult dupContains = new ProbeReport.CandidateRuntimeResult();
        dupContains.type = "contains";
        dupContains.target = "existing.mod.Search:filter(Ljava/lang/String;)Z";
        dupContains.pinyinDeltaHits = 2;

        ProbeReport.CandidateRuntimeResult hitEquals = new ProbeReport.CandidateRuntimeResult();
        hitEquals.type = "equals";
        hitEquals.target = "dev.nick.invsearch.storage.Other:eq(Ljava/lang/String;)Z";
        hitEquals.pinyinDeltaHits = 2;

        ProbeReport.CandidateRuntimeResult hitStartsWith = new ProbeReport.CandidateRuntimeResult();
        hitStartsWith.type = "startsWith";
        hitStartsWith.target = "dev.nick.invsearch.storage.Other:sw(Ljava/lang/String;)Z";
        hitStartsWith.pinyinDeltaHits = 1;

        report.results.addAll(List.of(hitContains, dupContains, hitEquals, hitStartsWith));

        // 1. Without startsWith support (older published JECh): only contains is appended, startsWith safely skipped
        JechExtraConfigAppender.AppendResult r1 = JechExtraConfigAppender.appendVerifiedHits(configDir, report, false);
        assertEquals(1, r1.addedTargets().size());
        assertEquals(1, r1.skippedUnsupportedTargets().size());
        String content1 = Files.readString(extraFile, StandardCharsets.UTF_8);
        assertTrue(content1.contains("old.mod.Foo:bar()V"), "removals must be preserved");
        assertTrue(content1.contains("existing.mod.Search:filter(Ljava/lang/String;)Z"), "existing additional must be preserved");
        assertTrue(content1.contains("StorageSearchText:stackMatches"), "new verified contains must be appended");
        assertFalse(content1.contains("Other:eq"), "equals must not be auto-appended");
        assertFalse(content1.contains("\"startsWith\""), "startsWith must not be added when unsupported");

        // 2. Idempotent rerun with startsWith enabled: adds startsWith, doesn't duplicate contains
        JechExtraConfigAppender.AppendResult r2 = JechExtraConfigAppender.appendVerifiedHits(configDir, report, true);
        assertEquals(1, r2.addedTargets().size());
        String content2 = Files.readString(extraFile, StandardCharsets.UTF_8);
        assertTrue(content2.contains("Other:sw"));
        assertEquals(content2.indexOf("StorageSearchText:stackMatches"), content2.lastIndexOf("StorageSearchText:stackMatches"));
    }
}
