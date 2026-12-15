package dev.vfyjxf.jechcompat.runtime.engine;

import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.codec.DatapackCodec;
import net.minecraft.util.registry.DynamicRegistries;
import net.minecraft.util.registry.Registry;
import net.minecraft.util.registry.SimpleRegistry;
import net.minecraft.world.Difficulty;
import net.minecraft.world.Dimension;
import net.minecraft.world.DimensionType;
import net.minecraft.world.GameRules;
import net.minecraft.world.GameType;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.gen.DimensionSettings;
import net.minecraft.world.gen.FlatChunkGenerator;
import net.minecraft.world.gen.FlatGenerationSettings;
import net.minecraft.world.gen.settings.DimensionGeneratorSettings;
import net.minecraft.world.storage.SaveFormat;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Creates deterministic throwaway superflat worlds for MC 1.16.5 Forge. */
public final class WorldBootstrap {

    public static final String WORLD_PREFIX = "jechcompat_";
    private static final long FIXED_SEED = 7_814_291_603L;
    private static final Logger LOG = LogManager.getLogger("jech-compat");

    private WorldBootstrap() {}

    public static String worldName(String runId) {
        return WORLD_PREFIX + runId;
    }

    public static void deleteStaleWorlds(SaveFormat source, String keepName) {
        Path base = source.getBaseDir();
        if (!Files.isDirectory(base)) return;
        try (Stream<Path> entries = Files.list(base)) {
            List<Path> stale = entries
                    .filter(Files::isDirectory)
                    .filter(p -> p.getFileName().toString().startsWith(WORLD_PREFIX))
                    .filter(p -> keepName == null || !p.getFileName().toString().equals(keepName))
                    .collect(Collectors.toList());
            for (Path dir : stale) {
                deleteRecursively(dir);
            }
        } catch (IOException e) {
            LOG.warn("Failed to sweep stale compat worlds: {}", e.getMessage());
        }
    }

    public static void createFreshFlatWorld(Minecraft mc, String worldName) {
        WorldSettings settings = new WorldSettings(
                worldName,
                GameType.CREATIVE,
                false,
                Difficulty.PEACEFUL,
                true,
                new GameRules(),
                DatapackCodec.DEFAULT
        );
        DynamicRegistries.Impl registries = DynamicRegistries.builtin();
        Registry<DimensionType> dimensionTypes = registries.registryOrThrow(Registry.DIMENSION_TYPE_REGISTRY);
        Registry<Biome> biomes = registries.registryOrThrow(Registry.BIOME_REGISTRY);
        Registry<DimensionSettings> noiseSettings = registries.registryOrThrow(Registry.NOISE_GENERATOR_SETTINGS_REGISTRY);
        FlatGenerationSettings flatSettings = FlatGenerationSettings.getDefault(biomes);
        FlatChunkGenerator flatSource = new FlatChunkGenerator(flatSettings);
        SimpleRegistry<Dimension> dimensions = DimensionGeneratorSettings.withOverworld(
                dimensionTypes,
                DimensionType.defaultDimensions(dimensionTypes, biomes, noiseSettings, FIXED_SEED),
                flatSource
        );
        DimensionGeneratorSettings worldGenSettings = new DimensionGeneratorSettings(FIXED_SEED, false, false, dimensions);
        mc.createLevel(worldName, settings, registries, worldGenSettings);
    }

    public static void pinWorldRules(MinecraftServer server) {
        GameRules rules = server.getGameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        rules.getRule(GameRules.RULE_DOFIRETICK).set(false, server);
        rules.getRule(GameRules.RULE_SENDCOMMANDFEEDBACK).set(false, server);
        server.overworld().setDayTime(6000L);
        server.overworld().setWeatherParameters(1_000_000, 0, false, false);
    }

    private static void deleteRecursively(Path root) throws IOException {
        Files.walkFileTree(root, new SimpleFileVisitor<Path>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.deleteIfExists(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                Files.deleteIfExists(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
