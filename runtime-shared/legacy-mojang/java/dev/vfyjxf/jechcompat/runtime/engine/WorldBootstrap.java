package dev.vfyjxf.jechcompat.runtime.engine;

import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.stream.Stream;

/** Creates deterministic throwaway superflat worlds and pins world rules for MC 1.18.2 - 1.20.1. */
public final class WorldBootstrap {

    public static final String WORLD_PREFIX = "jechcompat_";
    public static final long FIXED_SEED = 7_814_291_603L;
    private static final Logger LOG = LoggerFactory.getLogger("jech-compat");

    private WorldBootstrap() {}

    public static String worldName(String runId) {
        return WORLD_PREFIX + runId;
    }

    public static void deleteStaleWorlds(LevelStorageSource source, String keepName) {
        Path base = source.getBaseDir();
        if (!Files.isDirectory(base)) return;
        try (Stream<Path> entries = Files.list(base)) {
            List<Path> stale = entries
                    .filter(Files::isDirectory)
                    .filter(p -> p.getFileName().toString().startsWith(WORLD_PREFIX))
                    .filter(p -> keepName == null || !p.getFileName().toString().equals(keepName))
                    .toList();
            for (Path dir : stale) {
                deleteRecursively(dir);
            }
        } catch (IOException e) {
            LOG.warn("Failed to sweep stale compat worlds: {}", e.getMessage());
        }
    }

    public static void createFreshFlatWorld(Minecraft mc, String worldName) {
        LegacyMcCompat.createFreshFlatWorld(mc, worldName, FIXED_SEED);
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
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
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
