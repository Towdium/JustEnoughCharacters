package dev.vfyjxf.jechcompat.runtime.engine;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.vfyjxf.jechcompat.api.report.CompatReport;
import dev.vfyjxf.jechcompat.api.spec.CompatSuiteSpec;
import dev.vfyjxf.jechcompat.api.spec.StepSpec;
import dev.vfyjxf.jechcompat.runtime.input.SyntheticInputDriver;
import dev.vfyjxf.jechcompat.runtime.probe.JechProbeRegistry;
import dev.vfyjxf.jechcompat.runtime.probe.TransformAuditor;
import dev.vfyjxf.jechcompat.runtime.ui.FramebufferCapture;
import dev.vfyjxf.jechcompat.runtime.ui.ResultExtractor;
import dev.vfyjxf.jechcompat.runtime.ui.ScreenInspector;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

/** Non-blocking frame-pumped compatibility runner modeled on CloudLib uitest's UITestRunner. */
public final class CompatRunner {

    private static final Logger LOG = LoggerFactory.getLogger("jech-compat");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private enum Phase {
        INIT,
        WAIT_TITLE,
        WAIT_WORLD,
        BUILD_SCENE,
        WAIT_SCENE_READY,
        RUN_SCENARIOS,
        TEARDOWN,
        FINISH,
        DONE
    }

    private final Path suiteFile;
    private final Path outDir;
    private final boolean headless;
    private final SyntheticInputDriver input = new SyntheticInputDriver();
    private final CompatReport report = new CompatReport();
    private final Map<String, Integer> savedCounts = new HashMap<>();
    private final AtomicBoolean finished = new AtomicBoolean(false);

    private CompatSuiteSpec spec;
    private Phase phase = Phase.INIT;
    private boolean inFrame;
    private long phaseStartMs;
    private long clientTickCounter;

    private CompletableFuture<Void> sceneBuildFuture;
    private CompletableFuture<Boolean> readyCheckFuture;
    private long sceneSettleTargetTick;
    private boolean postFillPending;

    private int scenarioIndex;
    private int stepIndex;
    private CompatReport.ScenarioReport currentScenarioReport;
    private long scenarioStartMs;
    private long stepStartMs;
    private long stepTargetTick = -1;
    private int stepRemainingFrames = -1;
    private CompletableFuture<Void> stepServerFuture;

    public CompatRunner(String suitePath, String outDirPath, boolean headless) {
        this.suiteFile = Path.of(suitePath).toAbsolutePath().normalize();
        this.outDir = outDirPath != null && !outDirPath.isBlank()
                ? Path.of(outDirPath).toAbsolutePath().normalize()
                : suiteFile.getParent().resolve("compat-out");
        this.headless = headless;
        this.report.startedAtMs = System.currentTimeMillis();
        this.report.headless = headless;
    }

    public void onTick() {
        clientTickCounter++;
    }

    public void onFrame() {
        if (inFrame || phase == Phase.DONE) {
            return;
        }
        inFrame = true;
        try {
            tickStateMachine();
        } catch (Throwable t) {
            LOG.error("Fatal error in CompatRunner phase {}", phase, t);
            failFatal("Unhandled error in phase " + phase + ": " + t.getMessage());
        } finally {
            inFrame = false;
        }
    }

    private void tickStateMachine() throws Exception {
        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();

        switch (phase) {
            case INIT -> {
                String raw = Files.readString(suiteFile, StandardCharsets.UTF_8);
                spec = GSON.fromJson(raw, CompatSuiteSpec.class);
                report.suiteId = spec.id;
                report.mcVersion = spec.mcVersion;
                report.loader = spec.loader;
                report.environment.put("language", spec.environment.language);
                report.environment.put("headless", String.valueOf(headless));
                if (headless && mc.getWindow() != null && mc.getWindow().handle() != 0L) {
                    HeadlessWindowHelper.hideWindowHandle(mc.getWindow().handle());
                }
                input.install();
                startWatchdog(Math.max(60, spec.environment.watchdogSec));
                transition(Phase.WAIT_TITLE);
            }
            case WAIT_TITLE -> {
                if (now - phaseStartMs > 180_000L) {
                    failFatal("Timed out waiting for TitleScreen");
                    return;
                }
                if (mc.level != null && mc.player != null) {
                    transition(Phase.BUILD_SCENE);
                    return;
                }
                if (McVersionCompat.hasOverlay(mc)) {
                    return;
                }
                Screen curScreen = McVersionCompat.currentScreen(mc);
                if (curScreen != null) {
                    String screenName = curScreen.getClass().getName();
                    if (screenName.contains("LoadingErrorScreen")) {
                        // NeoForge 26.2+ shows LoadingErrorScreen even for non-fatal deprecation warnings
                        // (e.g. deprecated logoFile) with a "Proceed to Main Menu" button.
                        for (var child : curScreen.children()) {
                            if (child instanceof net.minecraft.client.gui.components.AbstractWidget w && w.active && w.visible) {
                                String msg = w.getMessage().getString();
                                if (msg.contains("Proceed") || msg.contains("主菜单") || msg.contains("继续")) {
                                    LOG.info("Dismissing warning-only LoadingErrorScreen via button '{}'", msg);
                                    input.clickAt(curScreen, w.getX() + w.getWidth() / 2f, w.getY() + w.getHeight() / 2f, 0);
                                    return;
                                }
                            }
                        }
                        failFatal("Client entered error screen: " + screenName);
                        return;
                    }
                    if (screenName.contains("ErrorScreen")
                            || screenName.contains("ErrorLoadingScreen")
                            || screenName.contains("ModMismatch")) {
                        failFatal("Client entered error screen: " + screenName);
                        return;
                    }
                }
                if (curScreen instanceof TitleScreen) {
                    String worldName = WorldBootstrap.worldName(spec.id + "_" + (System.currentTimeMillis() % 10000));
                    WorldBootstrap.deleteStaleWorlds(mc.getLevelSource(), worldName);
                    transition(Phase.WAIT_WORLD);
                    mc.execute(() -> WorldBootstrap.createFreshFlatWorld(mc, worldName));
                }
            }
            case WAIT_WORLD -> {
                if (now - phaseStartMs > 180_000L) {
                    failFatal("Timed out creating/loading flat test world");
                    return;
                }
                if (mc.level != null && mc.player != null && mc.getSingleplayerServer() != null && McVersionCompat.currentScreen(mc) == null) {
                    transition(Phase.BUILD_SCENE);
                }
            }
            case BUILD_SCENE -> {
                if (now - phaseStartMs > 60_000L) {
                    failFatal("Timed out building in-game scene");
                    return;
                }
                if (spec.scenarios == null || scenarioIndex >= spec.scenarios.size()) {
                    transition(Phase.TEARDOWN);
                    return;
                }
                MinecraftServer server = mc.getSingleplayerServer();
                if (server == null) {
                    failFatal("Integrated server unavailable during BUILD_SCENE");
                    return;
                }
                CompatSuiteSpec.ScenarioSpec curScenario = spec.scenarios.get(scenarioIndex);
                dev.vfyjxf.jechcompat.api.spec.SceneSpec activeScene = currentActiveScene();
                boolean needsBuild = (scenarioIndex == 0) || (curScenario.scene != null) || curScenario.resetScene;
                if (!needsBuild) {
                    McVersionCompat.setScreen(mc, null);
                    savedCounts.clear();
                    stepIndex = 0;
                    transition(Phase.RUN_SCENARIOS);
                    return;
                }
                if (sceneBuildFuture == null) {
                    McVersionCompat.setScreen(mc, null);
                    savedCounts.clear();
                    Path runDir = suiteFile.getParent();
                    final boolean pinRules = (scenarioIndex == 0);
                    LOG.info("Building isolated scene for scenario [{}/{}]: {}",
                            scenarioIndex + 1, spec.scenarios.size(), curScenario.name);
                    sceneBuildFuture = CompletableFuture.runAsync(() -> {
                        try {
                            if (pinRules) {
                                WorldBootstrap.pinWorldRules(server);
                            }
                            SceneBuilder.buildScene(server, activeScene, runDir);
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                    }, server);
                } else if (sceneBuildFuture.isDone()) {
                    sceneBuildFuture.join();
                    sceneBuildFuture = null;
                    int settle = activeScene != null ? Math.max(0, activeScene.settleTicks) : 10;
                    sceneSettleTargetTick = clientTickCounter + settle;
                    transition(Phase.WAIT_SCENE_READY);
                }
            }
            case WAIT_SCENE_READY -> {
                if (now - phaseStartMs > 60_000L) {
                    failFatal("Timed out waiting for scene readyChecks");
                    return;
                }
                if (clientTickCounter < sceneSettleTargetTick) {
                    return;
                }
                MinecraftServer server = mc.getSingleplayerServer();
                dev.vfyjxf.jechcompat.api.spec.SceneSpec activeScene = currentActiveScene();
                if (postFillPending) {
                    postFillPending = false;
                    stepIndex = 0;
                    transition(Phase.RUN_SCENARIOS);
                    return;
                }
                if (readyCheckFuture == null) {
                    readyCheckFuture = CompletableFuture.supplyAsync(() -> {
                        boolean ok = SceneBuilder.evaluateReadyChecks(server, activeScene);
                        if (ok) {
                            try {
                                SceneBuilder.fillPostSettleContainers(server, activeScene);
                            } catch (Exception e) {
                                throw new RuntimeException(e);
                            }
                        }
                        return ok;
                    }, server);
                } else if (readyCheckFuture.isDone()) {
                    boolean ready = readyCheckFuture.join();
                    readyCheckFuture = null;
                    if (ready) {
                        boolean hasPostFill = activeScene != null
                                && ((activeScene.containers != null && activeScene.containers.stream().anyMatch(c -> c.afterSettle))
                                || (activeScene.postSettleCommands != null && !activeScene.postSettleCommands.isEmpty()));
                        if (hasPostFill) {
                            postFillPending = true;
                            sceneSettleTargetTick = clientTickCounter + 10;
                        } else {
                            stepIndex = 0;
                            transition(Phase.RUN_SCENARIOS);
                        }
                    }
                }
            }
            case RUN_SCENARIOS -> stepScenarios(mc, now);
            case TEARDOWN -> {
                McVersionCompat.setScreen(mc, null);
                report.transformAudits = TransformAuditor.audit(spec.audit);
                for (CompatReport.TransformAuditRecord rec : report.transformAudits) {
                    if (!rec.passed) {
                        updateWorstStatus(CompatReport.CompatStatus.FAIL);
                    }
                }
                transition(Phase.FINISH);
            }
            case FINISH -> finishRun(mc, false);
            case DONE -> {
                // Inert
            }
        }
    }

    private void stepScenarios(Minecraft mc, long now) throws Exception {
        if (spec.scenarios == null || scenarioIndex >= spec.scenarios.size()) {
            transition(Phase.TEARDOWN);
            return;
        }
        CompatSuiteSpec.ScenarioSpec scenario = spec.scenarios.get(scenarioIndex);
        if (currentScenarioReport == null) {
            currentScenarioReport = new CompatReport.ScenarioReport();
            currentScenarioReport.name = scenario.name;
            scenarioStartMs = now;
            stepIndex = 0;
            stepStartMs = now;
            resetStepState();
        }
        if (stepIndex >= scenario.steps.size()) {
            finalizeCurrentScenario(mc, now);
            return;
        }

        StepSpec step = scenario.steps.get(stepIndex);
        int budget = step.timeoutMs > 0 ? step.timeoutMs : 15_000;
        StepOutcome outcome = executeStep(mc, step, now);
        if (outcome == null) {
            if (now - stepStartMs > budget) {
                outcome = StepOutcome.fail("Step timed out after " + budget + "ms");
            } else {
                return;
            }
        }

        CompatReport.StepReport stReport = new CompatReport.StepReport();
        stReport.index = stepIndex;
        stReport.action = step.action;
        stReport.label = step.label;
        stReport.status = outcome.status.name();
        stReport.durationMs = now - stepStartMs;
        stReport.detail = outcome.detail;
        stReport.metrics.putAll(outcome.metrics);
        if (outcome.status != CompatReport.CompatStatus.PASS) {
            stReport.screenshot = FramebufferCapture.capturePng(
                    outDir.resolve("screenshots").resolve(scenario.name),
                    "fail_step_" + stepIndex + "_" + step.action);
            report.totals.stepsFailed++;
        } else {
            boolean isNegativeCheck = (step.maxCount != null && step.maxCount == 0)
                    || (step.label != null && step.label.toLowerCase().contains("neg"));
            if ("assert_results".equalsIgnoreCase(step.action) && !isNegativeCheck) {
                String tag = (step.label != null && !step.label.isBlank()) ? step.label : step.action;
                stReport.screenshot = FramebufferCapture.capturePng(
                        outDir.resolve("screenshots").resolve(scenario.name),
                        "pass_step_" + stepIndex + "_" + tag);
            }
            report.totals.stepsPassed++;
        }
        currentScenarioReport.steps.add(stReport);
        currentScenarioReport.status = CompatReport.CompatStatus.worst(
                CompatReport.CompatStatus.valueOf(currentScenarioReport.status), outcome.status).name();

        if (outcome.status != CompatReport.CompatStatus.PASS) {
            finalizeCurrentScenario(mc, now);
            return;
        }

        stepIndex++;
        stepStartMs = now;
        resetStepState();
    }

    private dev.vfyjxf.jechcompat.api.spec.SceneSpec currentActiveScene() {
        if (spec != null && spec.scenarios != null && scenarioIndex >= 0 && scenarioIndex < spec.scenarios.size()) {
            CompatSuiteSpec.ScenarioSpec sc = spec.scenarios.get(scenarioIndex);
            if (sc.scene != null) {
                return sc.scene;
            }
        }
        return spec != null ? spec.scene : null;
    }

    private void finalizeCurrentScenario(Minecraft mc, long now) {
        // Strict isolation: always close any lingering screen and clear per-scenario state before next scenario
        McVersionCompat.setScreen(mc, null);
        savedCounts.clear();
        currentScenarioReport.durationMs = now - scenarioStartMs;
        report.scenarios.add(currentScenarioReport);
        CompatReport.CompatStatus st = CompatReport.CompatStatus.valueOf(currentScenarioReport.status);
        switch (st) {
            case PASS -> report.totals.scenariosPassed++;
            case FAIL -> report.totals.scenariosFailed++;
            default -> report.totals.scenariosError++;
        }
        updateWorstStatus(st);
        currentScenarioReport = null;
        scenarioIndex++;
        stepIndex = 0;
        sceneBuildFuture = null;
        readyCheckFuture = null;
        postFillPending = false;
        resetStepState();
        if (spec.scenarios != null && scenarioIndex < spec.scenarios.size()) {
            transition(Phase.BUILD_SCENE);
        } else {
            transition(Phase.TEARDOWN);
        }
    }

    private void resetStepState() {
        stepTargetTick = -1;
        stepRemainingFrames = -1;
        stepServerFuture = null;
    }

    private record StepOutcome(CompatReport.CompatStatus status, String detail, Map<String, Object> metrics) {
        static StepOutcome pass(String detail) {
            return new StepOutcome(CompatReport.CompatStatus.PASS, detail, Map.of());
        }

        static StepOutcome pass(String detail, Map<String, Object> metrics) {
            return new StepOutcome(CompatReport.CompatStatus.PASS, detail, metrics);
        }

        static StepOutcome fail(String detail) {
            return new StepOutcome(CompatReport.CompatStatus.FAIL, detail, Map.of());
        }
    }

    private StepOutcome executeStep(Minecraft mc, StepSpec step, long now) throws Exception {
        String action = step.action == null ? "" : step.action.toLowerCase();
        return switch (action) {
            case "wait_ms" -> {
                int target = step.ms != null ? step.ms : 250;
                yield (now - stepStartMs >= target) ? StepOutcome.pass("waited " + target + "ms") : null;
            }
            case "wait_ticks" -> {
                int ticks = step.ticks != null ? step.ticks : 5;
                if (stepTargetTick < 0) stepTargetTick = clientTickCounter + ticks;
                yield (clientTickCounter >= stepTargetTick) ? StepOutcome.pass("waited " + ticks + " ticks") : null;
            }
            case "wait_frames" -> {
                if (stepRemainingFrames < 0) stepRemainingFrames = step.frames != null ? step.frames : 2;
                stepRemainingFrames--;
                yield stepRemainingFrames <= 0 ? StepOutcome.pass("waited frames") : null;
            }
            case "run_command" -> runServerCommand(mc, step.command);
            case "set_jech_keyboard" -> runServerCommand(mc, "jech keyboard " + step.keyboard);
            case "hotbar_select" -> {
                int s = step.slot != null ? Math.max(0, Math.min(8, step.slot)) : 0;
                if (mc.player != null) mc.player.getInventory().setSelectedSlot(s);
                yield StepOutcome.pass("selected slot " + s);
            }
            case "use_item" -> {
                if (mc.player == null || mc.gameMode == null) yield StepOutcome.fail("Player not in world");
                if (step.sneak) {
                    mc.player.setShiftKeyDown(true);
                    mc.player.connection.send(new net.minecraft.network.protocol.game.ServerboundPlayerInputPacket(
                            new net.minecraft.world.entity.player.Input(false, false, false, false, false, true, false)));
                }
                try {
                    mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
                } finally {
                    if (step.sneak) {
                        mc.player.setShiftKeyDown(false);
                        mc.player.connection.send(new net.minecraft.network.protocol.game.ServerboundPlayerInputPacket(
                                net.minecraft.world.entity.player.Input.EMPTY));
                    }
                }
                yield StepOutcome.pass("used main-hand item" + (step.sneak ? " (sneak)" : ""));
            }
            case "interact_block" -> {
                if (mc.player == null || mc.gameMode == null) yield StepOutcome.fail("Player not in world");
                BlockPos origin = SceneBuilder.originOf(currentActiveScene());
                BlockPos target = SceneBuilder.offset(origin, step.pos);
                Direction face = Direction.byName(step.face != null ? step.face.toLowerCase() : "north");
                if (face == null) face = Direction.NORTH;
                Vec3 hitLoc = Vec3.atCenterOf(target).relative(face, 0.5);
                BlockHitResult hit = new BlockHitResult(hitLoc, face, target, false);
                if (step.sneak) {
                    mc.player.setShiftKeyDown(true);
                    mc.player.connection.send(new net.minecraft.network.protocol.game.ServerboundPlayerInputPacket(
                            new net.minecraft.world.entity.player.Input(false, false, false, false, false, true, false)));
                }
                try {
                    mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
                } finally {
                    if (step.sneak) {
                        mc.player.setShiftKeyDown(false);
                        mc.player.connection.send(new net.minecraft.network.protocol.game.ServerboundPlayerInputPacket(
                                net.minecraft.world.entity.player.Input.EMPTY));
                    }
                }
                yield StepOutcome.pass("interacted with block at " + target + (step.sneak ? " (sneak)" : ""));
            }
            case "open_inventory" -> {
                if (mc.player == null) yield StepOutcome.fail("Player not in world");
                if (mc.player.isCreative()) {
                    McVersionCompat.setScreen(mc, new CreativeModeInventoryScreen(
                            mc.player, mc.player.connection.enabledFeatures(), mc.options.operatorItemsTab().get()));
                } else {
                    McVersionCompat.setScreen(mc, new InventoryScreen(mc.player));
                }
                yield StepOutcome.pass("opened inventory");
            }
            case "open_creative_search" -> {
                if (mc.player == null) yield StepOutcome.fail("Player not in world");
                CreativeModeInventoryScreen screen = new CreativeModeInventoryScreen(
                        mc.player, mc.player.connection.enabledFeatures(), mc.options.operatorItemsTab().get());
                McVersionCompat.setScreen(mc, screen);
                selectCreativeSearchTab(screen);
                yield StepOutcome.pass("opened creative search tab");
            }
            case "await_screen" -> {
                Screen sc = McVersionCompat.currentScreen(mc);
                if (sc == null) yield null;
                if (step.classContains == null || step.classContains.isBlank()
                        || sc.getClass().getName().toLowerCase().contains(step.classContains.toLowerCase())) {
                    yield StepOutcome.pass("screen=" + sc.getClass().getName());
                }
                yield null;
            }
            case "close_screen" -> {
                McVersionCompat.setScreen(mc, null);
                yield StepOutcome.pass("closed screen");
            }
            case "dump_ui_tree" -> {
                String json = ScreenInspector.dumpTreeJson(McVersionCompat.currentScreen(mc));
                Path dumpsDir = outDir.resolve("ui-dumps");
                Files.createDirectories(dumpsDir);
                String name = step.saveAs != null && !step.saveAs.isBlank() ? step.saveAs : ("step_" + stepIndex + ".json");
                Files.writeString(dumpsDir.resolve(name), json, StandardCharsets.UTF_8);
                yield StepOutcome.pass("dumped UI tree to " + name);
            }
            case "click_widget" -> {
                ScreenInspector.TargetPoint pt = ScreenInspector.resolveLocator(McVersionCompat.currentScreen(mc), step.locator);
                if (pt == null) yield StepOutcome.fail("Locator did not match any widget");
                int btn = step.button != null ? step.button : 0;
                input.clickAt(McVersionCompat.currentScreen(mc), pt.xGui(), pt.yGui(), btn);
                yield StepOutcome.pass("clicked at (" + pt.xGui() + "," + pt.yGui() + ") button=" + btn);
            }
            case "hover_widget" -> {
                ScreenInspector.TargetPoint pt = ScreenInspector.resolveLocator(McVersionCompat.currentScreen(mc), step.locator);
                if (pt == null) yield StepOutcome.fail("Locator did not match any widget");
                input.moveTo(McVersionCompat.currentScreen(mc), pt.xGui(), pt.yGui());
                yield StepOutcome.pass("hovered at (" + pt.xGui() + "," + pt.yGui() + ")");
            }
            case "focus_widget" -> {
                ScreenInspector.TargetPoint pt = ScreenInspector.resolveLocator(McVersionCompat.currentScreen(mc), step.locator);
                if (pt == null) yield StepOutcome.fail("Locator did not match any widget");
                input.clickAt(McVersionCompat.currentScreen(mc), pt.xGui(), pt.yGui(), 0);
                if (pt.widget() instanceof EditBox box) {
                    box.setFocused(true);
                }
                yield StepOutcome.pass("focused widget");
            }
            case "type_into" -> {
                Screen sc = McVersionCompat.currentScreen(mc);
                if (sc == null) yield StepOutcome.fail("No active screen for type_into");
                ScreenInspector.TargetPoint pt = ScreenInspector.resolveLocator(sc, step.locator);
                if (pt == null) yield StepOutcome.fail("Could not locate input field for type_into");
                String text = step.text != null ? step.text : "";
                boolean alreadyFocused = (pt.widget() instanceof EditBox b && b.isFocused());
                if (!alreadyFocused) {
                    input.clickAt(sc, pt.xGui(), pt.yGui(), 0);
                }
                if (pt.widget() instanceof net.minecraft.client.gui.components.events.GuiEventListener listener) {
                    sc.setFocused(listener);
                }
                if (pt.widget() instanceof EditBox box) {
                    box.setFocused(true);
                }
                boolean alreadyEmpty = (pt.widget() instanceof EditBox b && b.getValue().isEmpty());
                if (!alreadyEmpty) {
                    input.selectAllAndClear(sc);
                }
                input.typeText(sc, text);
                if (pt.widget() instanceof EditBox box && !text.equals(box.getValue())) {
                    // Overlay EditBoxes (e.g. EMI) or screens that ignore Screen.charTyped:
                    // deliver directly to the vanilla EditBox so its responder still fires.
                    box.setFocused(true);
                    box.setValue("");
                    for (int i = 0; i < text.length(); i++) {
                        box.charTyped(McVersionCompat.charEvent(text.charAt(i), 0));
                    }
                    if (!text.equals(box.getValue())) {
                        box.setValue(text);
                    }
                }
                yield StepOutcome.pass("typed '" + text + "'");
            }
            case "quick_move_item" -> {
                if (!(McVersionCompat.currentScreen(mc) instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> containerScreen)
                        || mc.player == null || mc.gameMode == null) {
                    yield StepOutcome.fail("quick_move_item requires an open AbstractContainerScreen");
                }
                net.minecraft.world.inventory.AbstractContainerMenu menu = containerScreen.getMenu();
                net.minecraft.world.inventory.Slot targetSlot = null;
                if (step.item != null && !step.item.isBlank()) {
                    for (net.minecraft.world.inventory.Slot s : menu.slots) {
                        if (!s.getItem().isEmpty()) {
                            String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem().getItem()).toString();
                            String name = s.getItem().getHoverName().getString();
                            if (id.equals(step.item) || id.contains(step.item) || name.contains(step.item)) {
                                targetSlot = s;
                                break;
                            }
                        }
                    }
                } else if (step.slot != null && step.slot >= 0 && step.slot < menu.slots.size()) {
                    targetSlot = menu.slots.get(step.slot);
                }
                if (targetSlot == null) {
                    yield StepOutcome.fail("Could not find slot matching item=" + step.item + " slot=" + step.slot);
                }
                String movedName = targetSlot.getItem().getHoverName().getString();
                McVersionCompat.quickMoveSlot(mc, menu.containerId, targetSlot.index);
                yield StepOutcome.pass("quick-moved slot " + targetSlot.index + " (" + movedName + ")");
            }
            case "press_key" -> {
                if ("escape".equalsIgnoreCase(step.key) && McVersionCompat.currentScreen(mc) == null) {
                    mc.pauseGame(false);
                    yield StepOutcome.pass("opened pause menu via escape");
                }
                int code = SyntheticInputDriver.resolveKeyCode(step.key);
                input.pressKey(McVersionCompat.currentScreen(mc), code);
                yield StepOutcome.pass("pressed key " + step.key);
            }
            case "press_keybind" -> {
                if (step.keybind == null || step.keybind.isBlank()) {
                    yield StepOutcome.fail("press_keybind requires keybind name");
                }
                net.minecraft.client.KeyMapping found = null;
                for (net.minecraft.client.KeyMapping km : mc.options.keyMappings) {
                    if (km.getName().equals(step.keybind) || km.getName().contains(step.keybind)) {
                        found = km;
                        break;
                    }
                }
                if (found == null) {
                    yield StepOutcome.fail("KeyMapping not found: " + step.keybind);
                }
                final net.minecraft.client.KeyMapping targetKey = found;
                final com.mojang.blaze3d.platform.InputConstants.Key boundKey =
                        com.mojang.blaze3d.platform.InputConstants.getKey(targetKey.saveString());
                int keyCode = boundKey.getValue();
                if (McVersionCompat.currentScreen(mc) != null) {
                    input.pressKey(McVersionCompat.currentScreen(mc), keyCode);
                } else {
                    dev.vfyjxf.jechcompat.runtime.input.RawInputGate.runSynthetic(() -> {
                        net.minecraft.client.KeyMapping.set(boundKey, true);
                        net.minecraft.client.KeyMapping.click(boundKey);
                        net.minecraft.client.input.KeyEvent kev = new net.minecraft.client.input.KeyEvent(keyCode, 0, 0);
                        dev.vfyjxf.jechcompat.runtime.mixin.KeyboardHandlerInvoker inv =
                                (dev.vfyjxf.jechcompat.runtime.mixin.KeyboardHandlerInvoker) mc.keyboardHandler;
                        inv.jechcompat$keyPress(mc.getWindow().handle(), com.mojang.blaze3d.platform.InputConstants.PRESS, kev);
                        inv.jechcompat$keyPress(mc.getWindow().handle(), com.mojang.blaze3d.platform.InputConstants.RELEASE, kev);
                        net.minecraft.client.KeyMapping.set(boundKey, false);
                    });
                }
                yield StepOutcome.pass("triggered keybind " + found.getName() + " (key=" + keyCode + ")");
            }
            case "screenshot" -> {
                String name = step.saveAs != null ? step.saveAs : ("step_" + stepIndex);
                String saved = FramebufferCapture.capturePng(
                        outDir.resolve("screenshots").resolve(currentScenarioReport.name), name);
                yield StepOutcome.pass("captured " + saved);
            }
            case "probe_window_start" -> {
                String wid = step.windowId != null ? step.windowId : "default";
                JechProbeRegistry.startWindow(wid);
                yield StepOutcome.pass("started probe window '" + wid + "'");
            }
            case "assert_jech_triggered" -> {
                String wid = step.windowId != null ? step.windowId : "default";
                int minCalls = step.minCalls != null ? step.minCalls : 1;
                int actual = JechProbeRegistry.countMatching(wid, step.hooks, step.callerPrefix);
                Map<String, Object> metrics = new HashMap<>();
                metrics.put("window", wid);
                metrics.put("matchedHookCalls", actual);
                metrics.put("minCalls", minCalls);
                if (actual < minCalls) {
                    var seen = JechProbeRegistry.eventsInWindow(wid).stream()
                            .map(e -> e.hookName() + "@" + e.callerClass())
                            .distinct()
                            .limit(10)
                            .toList();
                    metrics.put("seenSample", seen);
                    yield new StepOutcome(CompatReport.CompatStatus.FAIL,
                            "Expected >= " + minCalls + " JECh hook call(s) in window '" + wid
                                    + "' (hooks=" + step.hooks + ", callerPrefix=" + step.callerPrefix
                                    + "), got " + actual + ", seen=" + seen,
                            metrics);
                }
                yield StepOutcome.pass("JECh triggered " + actual + " time(s)", metrics);
            }
            case "assert_results" -> assertResults(McVersionCompat.currentScreen(mc), step);
            case "assert_screen" -> {
                Screen sc = McVersionCompat.currentScreen(mc);
                if (sc == null) yield StepOutcome.fail("Expected screen, but active screen is null");
                if (step.classContains != null && !sc.getClass().getName().contains(step.classContains)) {
                    yield StepOutcome.fail("Expected screen containing '" + step.classContains
                            + "', got " + sc.getClass().getName());
                }
                yield StepOutcome.pass("active screen=" + sc.getClass().getName());
            }
            default -> StepOutcome.fail("Unknown action: " + step.action);
        };
    }

    private StepOutcome runServerCommand(Minecraft mc, String cmd) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null) return StepOutcome.fail("No integrated server");
        if (stepServerFuture == null) {
            stepServerFuture = CompletableFuture.runAsync(() -> {
                var players = server.getPlayerList().getPlayers();
                var source = !players.isEmpty()
                        ? McVersionCompat.withOpPermission(players.get(0).createCommandSourceStack()).withSuppressedOutput()
                        : server.createCommandSourceStack().withSuppressedOutput();
                server.getCommands().performPrefixedCommand(source, cmd);
            }, server);
            return null;
        }
        if (!stepServerFuture.isDone()) return null;
        stepServerFuture.join();
        return StepOutcome.pass("executed /" + cmd);
    }

    private StepOutcome assertResults(Screen screen, StepSpec step) {
        ResultExtractor.ExtractedResults res = ResultExtractor.extract(screen, step.extractor);
        if (step.saveCountAs != null && !step.saveCountAs.isBlank()) {
            savedCounts.put(step.saveCountAs, res.count());
        }
        Map<String, Object> metrics = new HashMap<>();
        metrics.put("count", res.count());
        metrics.put("sample", res.entries().stream().limit(10).toList());

        if (step.minCount != null && res.count() < step.minCount) {
            return new StepOutcome(CompatReport.CompatStatus.FAIL,
                    "Expected count >= " + step.minCount + ", got " + res.count(), metrics);
        }
        if (step.maxCount != null && res.count() > step.maxCount) {
            return new StepOutcome(CompatReport.CompatStatus.FAIL,
                    "Expected count <= " + step.maxCount + ", got " + res.count(), metrics);
        }
        for (String expected : step.expectContains) {
            boolean found = res.entries().stream().anyMatch(e -> e.contains(expected));
            if (!found) {
                return new StepOutcome(CompatReport.CompatStatus.FAIL,
                        "Expected results to contain '" + expected + "', sample=" + metrics.get("sample"), metrics);
            }
        }
        for (String forbidden : step.expectNotContains) {
            boolean found = res.entries().stream().anyMatch(e -> e.contains(forbidden));
            if (found) {
                return new StepOutcome(CompatReport.CompatStatus.FAIL,
                        "Expected results NOT to contain '" + forbidden + "'", metrics);
            }
        }
        return StepOutcome.pass("results count=" + res.count(), metrics);
    }

    private static void selectCreativeSearchTab(CreativeModeInventoryScreen screen) {
        try {
            for (Method m : CreativeModeInventoryScreen.class.getDeclaredMethods()) {
                if (m.getParameterCount() == 1
                        && m.getParameterTypes()[0] == net.minecraft.world.item.CreativeModeTab.class
                        && m.getReturnType() == void.class) {
                    m.setAccessible(true);
                    m.invoke(screen, CreativeModeTabs.searchTab());
                    return;
                }
            }
            LOG.warn("Could not find selectTab(CreativeModeTab) method on CreativeModeInventoryScreen");
        } catch (Throwable t) {
            LOG.warn("Could not invoke selectTab reflectively: {}", t.getMessage());
        }
    }

    private void transition(Phase next) {
        this.phase = next;
        this.phaseStartMs = System.currentTimeMillis();
        LOG.info("CompatRunner phase -> {}", next);
    }

    private void updateWorstStatus(CompatReport.CompatStatus st) {
        CompatReport.CompatStatus current = CompatReport.CompatStatus.valueOf(report.status);
        report.status = CompatReport.CompatStatus.worst(current, st).name();
    }

    private void failFatal(String message) {
        report.fatalError = message;
        updateWorstStatus(CompatReport.CompatStatus.ERROR);
        finishRun(Minecraft.getInstance(), false);
    }

    private void startWatchdog(int watchdogSec) {
        Thread watchdog = new Thread(() -> {
            try {
                Thread.sleep(watchdogSec * 1000L);
            } catch (InterruptedException ignored) {
                return;
            }
            if (finished.compareAndSet(false, true)) {
                report.fatalError = "Watchdog timeout after " + watchdogSec + "s in phase " + phase;
                report.status = CompatReport.CompatStatus.HUNG.name();
                report.finishedAtMs = System.currentTimeMillis();
                report.durationMs = report.finishedAtMs - report.startedAtMs;
                writeReportQuietly();
                writeHangDumpQuietly();
                Runtime.getRuntime().halt(3);
            }
        }, "jech-compat-watchdog");
        watchdog.setDaemon(true);
        watchdog.start();
    }

    private void finishRun(Minecraft mc, boolean fromWatchdog) {
        if (!finished.compareAndSet(false, true) && !fromWatchdog) {
            return;
        }
        phase = Phase.DONE;
        input.uninstall();
        report.finishedAtMs = System.currentTimeMillis();
        report.durationMs = report.finishedAtMs - report.startedAtMs;
        writeReportQuietly();

        int exitCode = CompatReport.CompatStatus.PASS.name().equals(report.status) ? 0 : 1;
        Runtime.getRuntime().addShutdownHook(new Thread(() -> Runtime.getRuntime().halt(exitCode)));
        Thread exitGuard = new Thread(() -> {
            try {
                Thread.sleep(5_000L);
            } catch (InterruptedException ignored) {
                return;
            }
            LOG.warn("Client shutdown did not complete within 5s after writing report.json; forcing halt({})", exitCode);
            Runtime.getRuntime().halt(exitCode);
        }, "jech-compat-exit-guard");
        exitGuard.setDaemon(true);
        exitGuard.start();
        mc.stop();
    }

    private void writeReportQuietly() {
        try {
            Files.createDirectories(outDir);
            Path target = outDir.resolve("report.json");
            Path tmp = outDir.resolve("report.json.tmp");
            Files.writeString(tmp, GSON.toJson(report), StandardCharsets.UTF_8);
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            LOG.error("Failed to write compat report.json", e);
        }
    }

    private void writeHangDumpQuietly() {
        try {
            Files.createDirectories(outDir);
            StringBuilder sb = new StringBuilder("Watchdog hang dump (phase=").append(phase).append(")\n\n");
            for (var entry : Thread.getAllStackTraces().entrySet()) {
                sb.append(entry.getKey().getName()).append(" [").append(entry.getKey().getState()).append("]\n");
                for (StackTraceElement ste : entry.getValue()) {
                    sb.append("  at ").append(ste).append('\n');
                }
                sb.append('\n');
            }
            Files.writeString(outDir.resolve("hang.txt"), sb.toString(), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // best effort
        }
    }
}
