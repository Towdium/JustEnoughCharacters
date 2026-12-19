package me.towdium.jecharacters.probe.client;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import me.towdium.jecharacters.probe.model.ProbeReport;
import me.towdium.jecharacters.probe.model.ProbeReport.CandidateRuntimeResult;
import me.towdium.jecharacters.probe.runtime.ProbeRuntime;
import me.towdium.jecharacters.probe.runtime.ProbeRuntimeEngine;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;

/**
 * Minimalist client command {@code /jechprobe}.
 *
 * <p>Normal players never need to type commands — running {@code /jechprobe} simply re-shows the
 * one-click upload buttons. Internal {@code _submit} subcommands back the clickable chat buttons,
 * while power-user controls live quietly under {@code /jechprobe debug ...}.
 */
public final class ProbeCommand {

    private ProbeCommand() {
    }

    @SuppressWarnings("unchecked")
    public static <T> LiteralArgumentBuilder<T> build() {
        LiteralArgumentBuilder<SharedSuggestionProvider> root = literal("jechprobe")
                .executes(ctx -> {
                    boolean hasHits = ProbeRuntime.getEngine().getTotalPinyinDeltaHits() > 0;
                    ProbeClientBridge.promptUploadButtons(hasHits);
                    return 1;
                })
                // Internal clickable chat button handlers
                .then(literal("_submit")
                        .then(literal("yes").executes(ctx -> {
                            ProbeClientBridge.submitAndUpload(true, "");
                            return 1;
                        }))
                        .then(literal("no").executes(ctx -> {
                            ProbeClientBridge.submitAndUpload(false, "");
                            return 1;
                        }))
                        .then(literal("unknown").executes(ctx -> {
                            ProbeClientBridge.submitAndUpload(null, "");
                            return 1;
                        })))
                // Friendly direct alias
                .then(literal("upload").executes(ctx -> {
                    boolean hasHits = ProbeRuntime.getEngine().getTotalPinyinDeltaHits() > 0;
                    ProbeClientBridge.submitAndUpload(hasHits ? true : null, "");
                    return 1;
                }))
                // Maintainer / advanced diagnostics tucked under `debug`
                .then(literal("debug")
                        .then(literal("status").executes(ctx -> printDebugStatus()))
                        .then(literal("export").executes(ctx -> {
                            ProbeClientBridge.exportLocalAndNotify();
                            return 1;
                        }))
                        .then(literal("start")
                                .executes(ctx -> startSession(""))
                                .then(argument("label", StringArgumentType.greedyString())
                                        .executes(ctx -> startSession(StringArgumentType.getString(ctx, "label")))))
                        .then(literal("stop").executes(ctx -> stopSession()))
                        .then(literal("mode")
                                .then(literal("active").executes(ctx -> setMode(true)))
                                .then(literal("observe").executes(ctx -> setMode(false))))
                        .then(literal("toggle")
                                .then(argument("id", IntegerArgumentType.integer(1))
                                        .executes(ctx -> toggleCandidate(IntegerArgumentType.getInteger(ctx, "id"))))));
        return (LiteralArgumentBuilder<T>) root;
    }

    private static LiteralArgumentBuilder<SharedSuggestionProvider> literal(String name) {
        return LiteralArgumentBuilder.literal(name);
    }

    private static <A> RequiredArgumentBuilder<SharedSuggestionProvider, A> argument(
            String name,
            com.mojang.brigadier.arguments.ArgumentType<A> type
    ) {
        return RequiredArgumentBuilder.argument(name, type);
    }

    private static int printDebugStatus() {
        ProbeRuntimeEngine engine = ProbeRuntime.getEngine();
        ProbeReport r = engine.buildReport();
        ProbeClientBridge.printChat(Component.literal("[JECh Probe Debug] " + r.probeId
                + " | mode=" + r.summary.globalMode
                + " | transformed=" + r.summary.transformedMethods + "/" + r.summary.totalCandidates
                + " | pinyinHits=" + r.summary.candidatesWithPinyinDelta)
                .withStyle(ChatFormatting.GRAY));
        int shown = 0;
        for (CandidateRuntimeResult c : r.results) {
            if (c.pinyinDeltaHits > 0 && shown < 6) {
                ProbeClientBridge.printChat(Component.literal("  #" + c.id + " [" + c.type + "] hits="
                        + c.pinyinDeltaHits + " " + c.target).withStyle(ChatFormatting.GREEN));
                shown++;
            }
        }
        return 1;
    }

    private static int startSession(String label) {
        ProbeRuntimeEngine engine = ProbeRuntime.getEngine();
        engine.startSession(label);
        ProbeClientBridge.printChat(Component.literal("[JECh Probe Debug] Session started: "
                + engine.getCurrentSessionLabel()).withStyle(ChatFormatting.AQUA));
        return 1;
    }

    private static int stopSession() {
        ProbeRuntime.getEngine().stopSession();
        ProbeClientBridge.exportLocalAndNotify();
        return 1;
    }

    private static int setMode(boolean active) {
        ProbeRuntime.getEngine().setGlobalActiveMode(active);
        ProbeClientBridge.printChat(Component.literal("[JECh Probe Debug] Mode: "
                + (active ? "active" : "observe")).withStyle(ChatFormatting.AQUA));
        return 1;
    }

    private static int toggleCandidate(int id) {
        ProbeRuntimeEngine engine = ProbeRuntime.getEngine();
        if (!engine.isCandidatePresent(id)) {
            ProbeClientBridge.printChat(Component.literal("[JECh Probe Debug] Unknown id #" + id)
                    .withStyle(ChatFormatting.RED));
            return 0;
        }
        boolean enabled = engine.toggleCandidate(id);
        ProbeClientBridge.printChat(Component.literal("[JECh Probe Debug] #" + id + " -> "
                + (enabled ? "ACTIVE" : "OBSERVE")).withStyle(ChatFormatting.AQUA));
        return 1;
    }
}
