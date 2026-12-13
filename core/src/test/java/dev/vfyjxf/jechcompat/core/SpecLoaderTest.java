package dev.vfyjxf.jechcompat.core;

import dev.vfyjxf.jechcompat.api.spec.CompatSuiteSpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SpecLoaderTest {

    @Test
    void loadsYamlAndMergesScenePreset(@TempDir Path tmp) throws Exception {
        Path scenes = tmp.resolve("scenes");
        Path mods = tmp.resolve("mods");
        Files.createDirectories(scenes);
        Files.createDirectories(mods);

        Files.writeString(scenes.resolve("ae2_net.yaml"), """
                origin: [0, 4, 0]
                blocks:
                  - pos: [0, 0, 0]
                    block: "ae2:creative_energy_cell"
                settle_ticks: 30
                player:
                  pos: [0.5, 0.0, 2.5]
                  look_at: [0.5, 0.5, 0.5]
                """);

        Path suiteFile = mods.resolve("ae2.yaml");
        Files.writeString(suiteFile, """
                id: ae2_test
                mc_version: "1.21.1"
                loader: neoforge
                environment:
                  headless: true
                  mods:
                    - source: local
                      path: "${JECH_JAR}"
                scene:
                  preset: ae2_net
                  commands:
                    - "say ready"
                scenarios:
                  - name: search_terminal
                    steps:
                      - action: wait_ticks
                        ticks: 5
                """);

        CompatSuiteSpec spec = SpecLoader.load(suiteFile, tmp, Map.of("JECH_JAR", "/abs/jech.jar"));
        assertEquals("ae2_test", spec.id);
        assertTrue(spec.environment.headless);
        assertEquals("/abs/jech.jar", spec.environment.mods.get(0).path);
        assertEquals(1, spec.scene.blocks.size());
        assertEquals("ae2:creative_energy_cell", spec.scene.blocks.get(0).block);
        assertEquals(1, spec.scene.commands.size());
        assertNotNull(spec.scene.player.lookAt);
        assertFalse(SpecLoader.toJson(spec).isBlank());
    }
}
