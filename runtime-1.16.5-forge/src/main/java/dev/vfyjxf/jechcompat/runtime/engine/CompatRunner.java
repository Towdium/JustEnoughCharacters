package dev.vfyjxf.jechcompat.runtime.engine;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.vfyjxf.jechcompat.api.report.CompatReport;
import dev.vfyjxf.jechcompat.api.spec.CompatSuiteSpec;
import dev.vfyjxf.jechcompat.api.spec.SceneSpec;
import dev.vfyjxf.jechcompat.api.spec.StepSpec;
import dev.vfyjxf.jechcompat.runtime.input.RawInputGate;
import dev.vfyjxf.jechcompat.runtime.input.SyntheticInputDriver;
import dev.vfyjxf.jechcompat.runtime.probe.JechProbeRegistry;
import dev.vfyjxf.jechcompat.runtime.probe.TransformAuditor;
import dev.vfyjxf.jechcompat.runtime.ui.FramebufferCapture;
import dev.vfyjxf.jechcompat.runtime.ui.ResultExtractor;
import dev.vfyjxf.jechcompat.runtime.ui.ScreenInspector;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.IGuiEventListener;
import net.minecraft.client.gui.screen.MainMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.inventory.ContainerScreen;
import net.minecraft.client.gui.screen.inventory.CreativeScreen;
import net.minecraft.client.gui.screen.inventory.InventoryScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.client.util.InputMappings;
import net.minecraft.command.CommandSource;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.inventory.container.ClickType;
import net.minecraft.inventory.container.Container;
import net.minecraft.inventory.container.Slot;
import net.minecraft.item.ItemGroup;
import net.minecraft.network.play.client.CEntityActionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Direction;
import net.minecraft.util.Hand;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.BlockRayTraceResult;
import net.minecraft.util.math.vector.Vector3d;
import net.minecraftforge.registries.ForgeRegistries;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/** Non-blocking frame-pumped compatibility runner for MC 1.16.5 Forge (Java 8). */
public final class CompatRunner {

    private static final Logger LOG = LogManager.getLogger("jech-compat");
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

    private static final class StepOutcome {
        final CompatReport.CompatStatus status;
        final String detail;
        final Map<String, Object> metrics;

        StepOutcome(CompatReport.CompatStatus status, String detail, Map<String, Object> metrics) {
            this.status = status;
            this.detail = detail;
            this.metrics = metrics;
        }

        static StepOutcome pass(String detail) {
            return new StepOutcome(CompatReport.CompatStatus.PASS, detail, Collections.<String, Object>emptyMap());
        }

        static StepOutcome pass(String detail, Map<String, Object> metrics) {
            return new StepOutcome(CompatReport.CompatStatus.PASS, detail, metrics);
        }

        static StepOutcome fail(String detail) {
            return new StepOutcome(CompatReport.CompatStatus.FAIL, detail, Collections.<String, Object>emptyMap());
        }
    }

    private final Path suiteFile;
    private final Path outDir;
    private final boolean headless;
    private final SyntheticInputDriver input = new SyntheticInputDriver();
    private final CompatReport report = new CompatReport();
    private final Map<String, Integer> savedCounts = new HashMap<String, Integer>();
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
        this.suiteFile = Paths.get(suitePath).toAbsolutePath().normalize();
        this.outDir = outDirPath != null && !outDirPath.trim().isEmpty()
                ? Paths.get(outDirPath).toAbsolutePath().normalize()
                : suiteFile.getParent().resolve("compat-out");
        this.headless = headless;
        this.report.startedAtMs = System.currentTimeMillis();
        this.report.headless = headless;
    }

    public void onTick() {
        clientTickCounter++;
    }

    public void onFrame() {
        if (inFrame || phase == Phase.DONE) return;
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
            case INIT: {
                String raw = new String(Files.readAllBytes(suiteFile), StandardCharsets.UTF_8);
                spec = GSON.fromJson(raw, CompatSuiteSpec.class);
                report.suiteId = spec.id;
                report.mcVersion = spec.mcVersion;
                report.loader = spec.loader;
                report.environment.put("language", spec.environment.language);
                report.environment.put("headless", String.valueOf(headless));
                input.install();
                startWatchdog(Math.max(60, spec.environment.watchdogSec));
                transition(Phase.WAIT_TITLE);
                break;
            }
            case WAIT_TITLE: {
                if (now - phaseStartMs > 180_000L) {
                    failFatal("Timed out waiting for MainMenuScreen");
                    return;
                }
                if (mc.level != null && mc.player != null) {
                    transition(Phase.BUILD_SCENE);
                    return;
                }
                if (mc.screen != null) {
                    String screenName = mc.screen.getClass().getName();
                    if (screenName.contains("ErrorScreen") || screenName.contains("ErrorLoadingScreen") || screenName.contains("ModMismatch")) {
                        failFatal("Client entered error screen: " + screenName);
                        return;
                    }
                }
                if (mc.screen instanceof MainMenuScreen && mc.getOverlay() == null) {
                    String worldName = WorldBootstrap.worldName(spec.id + "_" + (System.currentTimeMillis() % 10000));
                    WorldBootstrap.deleteStaleWorlds(mc.getLevelSource(), worldName);
                    transition(Phase.WAIT_WORLD);
                    WorldBootstrap.createFreshFlatWorld(mc, worldName);
                }
                break;
            }
            case WAIT_WORLD: {
                if (now - phaseStartMs > 180_000L) {
                    failFatal("Timed out creating/loading flat test world");
                    return;
                }
                if (mc.level != null && mc.player != null && mc.getSingleplayerServer() != null && mc.screen == null) {
                    transition(Phase.BUILD_SCENE);
                }
                break;
            }
            case BUILD_SCENE: {
                if (now - phaseStartMs > 60_000L) {
                    failFatal("Timed out building in-game scene");
                    return;
                }
                if (spec.scenarios == null || scenarioIndex >= spec.scenarios.size()) {
                    transition(Phase.TEARDOWN);
                    return;
                }
                final MinecraftServer server = mc.getSingleplayerServer();
                if (server == null) {
                    failFatal("Integrated server unavailable during BUILD_SCENE");
                    return;
                }
                CompatSuiteSpec.ScenarioSpec curScenario = spec.scenarios.get(scenarioIndex);
                final SceneSpec activeScene = currentActiveScene();
                boolean needsBuild = (scenarioIndex == 0) || (curScenario.scene != null) || curScenario.resetScene;
                if (!needsBuild) {
                    mc.setScreen(null);
                    savedCounts.clear();
                    stepIndex = 0;
                    transition(Phase.RUN_SCENARIOS);
                    return;
                }
                if (sceneBuildFuture == null) {
                    mc.setScreen(null);
                    savedCounts.clear();
                    final Path runDir = suiteFile.getParent();
                    final boolean pinRules = (scenarioIndex == 0);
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
                break;
            }
            case WAIT_SCENE_READY: {
                if (now - phaseStartMs > 60_000L) {
                    failFatal("Timed out waiting for scene readyChecks");
                    return;
                }
                if (clientTickCounter < sceneSettleTargetTick) return;
                final MinecraftServer server = mc.getSingleplayerServer();
                final SceneSpec activeScene = currentActiveScene();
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
                    boolean ready = readyCheckFuture.join().booleanValue();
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
                break;
            }
            case RUN_SCENARIOS:
                stepScenarios(mc, now);
                break;
            case TEARDOWN: {
                mc.setScreen(null);
                report.transformAudits = TransformAuditor.audit(spec.audit);
                for (CompatReport.TransformAuditRecord rec : report.transformAudits) {
                    if (!rec.passed) {
                        updateWorstStatus(CompatReport.CompatStatus.FAIL);
                    }
                }
                transition(Phase.FINISH);
                break;
            }
            case FINISH:
                finishRun(mc, false);
                break;
            case DONE:
                break;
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
            boolean isNegativeCheck = (step.maxCount != null && step.maxCount.intValue() == 0)
                    || (step.label != null && step.label.toLowerCase().contains("neg"));
            if ("assert_results".equalsIgnoreCase(step.action) && !isNegativeCheck) {
                String tag = (step.label != null && !step.label.trim().isEmpty()) ? step.label : step.action;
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

    private SceneSpec currentActiveScene() {
        if (spec != null && spec.scenarios != null && scenarioIndex >= 0 && scenarioIndex < spec.scenarios.size()) {
            CompatSuiteSpec.ScenarioSpec sc = spec.scenarios.get(scenarioIndex);
            if (sc.scene != null) return sc.scene;
        }
        return spec != null ? spec.scene : null;
    }

    private void finalizeCurrentScenario(Minecraft mc, long now) {
        mc.setScreen(null);
        savedCounts.clear();
        currentScenarioReport.durationMs = now - scenarioStartMs;
        report.scenarios.add(currentScenarioReport);
        CompatReport.CompatStatus st = CompatReport.CompatStatus.valueOf(currentScenarioReport.status);
        if (st == CompatReport.CompatStatus.PASS) report.totals.scenariosPassed++;
        else if (st == CompatReport.CompatStatus.FAIL) report.totals.scenariosFailed++;
        else report.totals.scenariosError++;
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

    private StepOutcome executeStep(Minecraft mc, StepSpec step, long now) throws Exception {
        String action = step.action == null ? "" : step.action.toLowerCase();
        if ("wait_ms".equals(action)) {
            int target = step.ms != null ? step.ms.intValue() : 250;
            return (now - stepStartMs >= target) ? StepOutcome.pass("waited " + target + "ms") : null;
        }
        if ("wait_ticks".equals(action)) {
            int ticks = step.ticks != null ? step.ticks.intValue() : 5;
            if (stepTargetTick < 0) stepTargetTick = clientTickCounter + ticks;
            return (clientTickCounter >= stepTargetTick) ? StepOutcome.pass("waited " + ticks + " ticks") : null;
        }
        if ("wait_frames".equals(action)) {
            if (stepRemainingFrames < 0) stepRemainingFrames = step.frames != null ? step.frames.intValue() : 2;
            stepRemainingFrames--;
            return stepRemainingFrames <= 0 ? StepOutcome.pass("waited frames") : null;
        }
        if ("run_command".equals(action)) return runServerCommand(mc, step.command);
        if ("set_jech_keyboard".equals(action)) return runServerCommand(mc, "jech keyboard " + step.keyboard);
        if ("hotbar_select".equals(action)) {
            int s = step.slot != null ? Math.max(0, Math.min(8, step.slot.intValue())) : 0;
            if (mc.player != null) mc.player.inventory.selected = s;
            return StepOutcome.pass("selected slot " + s);
        }
        if ("use_item".equals(action)) {
            if (mc.player == null || mc.gameMode == null || mc.level == null) return StepOutcome.fail("Player not in world");
            if (step.sneak) {
                mc.player.setShiftKeyDown(true);
                mc.player.connection.send(new CEntityActionPacket(mc.player, CEntityActionPacket.Action.PRESS_SHIFT_KEY));
            }
            try {
                mc.gameMode.useItem(mc.player, mc.level, Hand.MAIN_HAND);
            } finally {
                if (step.sneak) {
                    mc.player.setShiftKeyDown(false);
                    mc.player.connection.send(new CEntityActionPacket(mc.player, CEntityActionPacket.Action.RELEASE_SHIFT_KEY));
                }
            }
            return StepOutcome.pass("used main-hand item");
        }
        if ("interact_block".equals(action)) {
            if (mc.player == null || mc.gameMode == null || mc.level == null) return StepOutcome.fail("Player not in world");
            BlockPos origin = SceneBuilder.originOf(currentActiveScene());
            BlockPos target = SceneBuilder.offset(origin, step.pos);
            Direction face = Direction.byName(step.face != null ? step.face.toLowerCase() : "north");
            if (face == null) face = Direction.NORTH;
            Vector3d hitLoc = Vector3d.atCenterOf(target).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
            BlockRayTraceResult hit = new BlockRayTraceResult(hitLoc, face, target, false);
            mc.gameMode.useItemOn(mc.player, mc.level, Hand.MAIN_HAND, hit);
            return StepOutcome.pass("interacted with block at " + target);
        }
        if ("open_inventory".equals(action)) {
            if (mc.player == null) return StepOutcome.fail("Player not in world");
            if (mc.player.isCreative()) {
                mc.setScreen(new CreativeScreen(mc.player));
            } else {
                mc.setScreen(new InventoryScreen(mc.player));
            }
            return StepOutcome.pass("opened inventory");
        }
        if ("open_creative_search".equals(action)) {
            if (mc.player == null) return StepOutcome.fail("Player not in world");
            CreativeScreen screen = new CreativeScreen(mc.player);
            mc.setScreen(screen);
            selectCreativeSearchTab(screen);
            return StepOutcome.pass("opened creative search tab");
        }
        if ("await_screen".equals(action)) {
            Screen sc = mc.screen;
            if (sc == null) return null;
            if (step.classContains == null || step.classContains.trim().isEmpty()
                    || sc.getClass().getName().toLowerCase().contains(step.classContains.toLowerCase())) {
                return StepOutcome.pass("screen=" + sc.getClass().getName());
            }
            return null;
        }
        if ("close_screen".equals(action)) {
            mc.setScreen(null);
            return StepOutcome.pass("closed screen");
        }
        if ("dump_ui_tree".equals(action)) {
            String json = ScreenInspector.dumpTreeJson(mc.screen);
            Path dumpsDir = outDir.resolve("ui-dumps");
            Files.createDirectories(dumpsDir);
            String name = step.saveAs != null && !step.saveAs.trim().isEmpty() ? step.saveAs : ("step_" + stepIndex + ".json");
            Files.write(dumpsDir.resolve(name), json.getBytes(StandardCharsets.UTF_8));
            return StepOutcome.pass("dumped UI tree to " + name);
        }
        if ("click_widget".equals(action)) {
            ScreenInspector.TargetPoint pt = ScreenInspector.resolveLocator(mc.screen, step.locator);
            if (pt == null) return StepOutcome.fail("Locator did not match any widget");
            int btn = step.button != null ? step.button.intValue() : 0;
            input.clickAt(mc.screen, pt.xGui(), pt.yGui(), btn);
            return StepOutcome.pass("clicked at (" + pt.xGui() + "," + pt.yGui() + ")");
        }
        if ("hover_widget".equals(action)) {
            ScreenInspector.TargetPoint pt = ScreenInspector.resolveLocator(mc.screen, step.locator);
            if (pt == null) return StepOutcome.fail("Locator did not match any widget");
            input.moveTo(mc.screen, pt.xGui(), pt.yGui());
            return StepOutcome.pass("hovered");
        }
        if ("focus_widget".equals(action)) {
            ScreenInspector.TargetPoint pt = ScreenInspector.resolveLocator(mc.screen, step.locator);
            if (pt == null) return StepOutcome.fail("Locator did not match any widget");
            input.clickAt(mc.screen, pt.xGui(), pt.yGui(), 0);
            if (pt.widget() instanceof TextFieldWidget) {
                ((TextFieldWidget) pt.widget()).setFocus(true);
            }
            return StepOutcome.pass("focused widget");
        }
        if ("type_into".equals(action)) {
            Screen sc = mc.screen;
            if (sc == null) return StepOutcome.fail("No active screen for type_into");
            ScreenInspector.TargetPoint pt = ScreenInspector.resolveLocator(sc, step.locator);
            if (pt == null) return StepOutcome.fail("Could not locate input field for type_into");
            String text = step.text != null ? step.text : "";
            boolean alreadyFocused = (pt.widget() instanceof TextFieldWidget && ((TextFieldWidget) pt.widget()).isFocused());
            if (!alreadyFocused) {
                input.clickAt(sc, pt.xGui(), pt.yGui(), 0);
            }
            if (pt.widget() instanceof IGuiEventListener) {
                sc.setFocused((IGuiEventListener) pt.widget());
            }
            if (pt.widget() instanceof TextFieldWidget) {
                ((TextFieldWidget) pt.widget()).setFocus(true);
            }
            boolean alreadyEmpty = (pt.widget() instanceof TextFieldWidget && ((TextFieldWidget) pt.widget()).getValue().isEmpty());
            if (!alreadyEmpty) {
                input.selectAllAndClear(sc);
            }
            input.typeText(sc, text);
            if (pt.widget() instanceof TextFieldWidget) {
                TextFieldWidget box = (TextFieldWidget) pt.widget();
                if (!text.equals(box.getValue())) {
                    box.setFocus(true);
                    box.setValue("");
                    for (int i = 0; i < text.length(); i++) {
                        box.charTyped(text.charAt(i), 0);
                    }
                    if (!text.equals(box.getValue())) {
                        box.setValue(text);
                    }
                }
            }
            return StepOutcome.pass("typed '" + text + "'");
        }
        if ("quick_move_item".equals(action)) {
            if (!(mc.screen instanceof ContainerScreen<?>) || mc.player == null || mc.gameMode == null) {
                return StepOutcome.fail("quick_move_item requires ContainerScreen");
            }
            Container menu = ((ContainerScreen<?>) mc.screen).getMenu();
            Slot targetSlot = null;
            if (step.item != null && !step.item.trim().isEmpty()) {
                for (Slot s : menu.slots) {
                    if (!s.getItem().isEmpty()) {
                        ResourceLocation key = ForgeRegistries.ITEMS.getKey(s.getItem().getItem());
                        String id = key != null ? key.toString() : "";
                        String name = s.getItem().getHoverName().getString();
                        if (id.equals(step.item) || id.contains(step.item) || name.contains(step.item)) {
                            targetSlot = s;
                            break;
                        }
                    }
                }
            } else if (step.slot != null && step.slot.intValue() >= 0 && step.slot.intValue() < menu.slots.size()) {
                targetSlot = menu.slots.get(step.slot.intValue());
            }
            if (targetSlot == null) return StepOutcome.fail("Could not find slot");
            mc.gameMode.handleInventoryMouseClick(menu.containerId, targetSlot.index, 0, ClickType.QUICK_MOVE, mc.player);
            return StepOutcome.pass("quick-moved slot " + targetSlot.index);
        }
        if ("press_key".equals(action)) {
            if ("escape".equalsIgnoreCase(step.key) && mc.screen == null) {
                mc.pauseGame(false);
                return StepOutcome.pass("opened pause menu");
            }
            int code = SyntheticInputDriver.resolveKeyCode(step.key);
            input.pressKey(mc.screen, code);
            return StepOutcome.pass("pressed key " + step.key);
        }
        if ("press_keybind".equals(action)) {
            if (step.keybind == null || step.keybind.trim().isEmpty()) return StepOutcome.fail("press_keybind requires keybind");
            KeyBinding found = null;
            for (KeyBinding km : mc.options.keyMappings) {
                if (km.getName().equals(step.keybind) || km.getName().contains(step.keybind)) {
                    found = km;
                    break;
                }
            }
            if (found == null) return StepOutcome.fail("KeyBinding not found: " + step.keybind);
            final InputMappings.Input boundKey = InputMappings.getKey(found.saveString());
            final int keyCode = boundKey.getValue();
            if (mc.screen != null) {
                input.pressKey(mc.screen, keyCode);
            } else {
                RawInputGate.runSynthetic(() -> {
                    KeyBinding.set(boundKey, true);
                    KeyBinding.click(boundKey);
                    mc.keyboardHandler.keyPress(mc.getWindow().getWindow(), keyCode, 0, GLFW.GLFW_PRESS, 0);
                    mc.keyboardHandler.keyPress(mc.getWindow().getWindow(), keyCode, 0, GLFW.GLFW_RELEASE, 0);
                    KeyBinding.set(boundKey, false);
                });
            }
            return StepOutcome.pass("triggered keybind " + found.getName());
        }
        if ("screenshot".equals(action)) {
            String name = step.saveAs != null ? step.saveAs : ("step_" + stepIndex);
            String saved = FramebufferCapture.capturePng(outDir.resolve("screenshots").resolve(currentScenarioReport.name), name);
            return StepOutcome.pass("captured " + saved);
        }
        if ("probe_window_start".equals(action)) {
            String wid = step.windowId != null ? step.windowId : "default";
            JechProbeRegistry.startWindow(wid);
            return StepOutcome.pass("started probe window '" + wid + "'");
        }
        if ("assert_jech_triggered".equals(action)) {
            String wid = step.windowId != null ? step.windowId : "default";
            int minCalls = step.minCalls != null ? step.minCalls.intValue() : 1;
            int actual = JechProbeRegistry.countMatching(wid, step.hooks, step.callerPrefix);
            Map<String, Object> metrics = new HashMap<String, Object>();
            metrics.put("window", wid);
            metrics.put("matchedHookCalls", Integer.valueOf(actual));
            metrics.put("minCalls", Integer.valueOf(minCalls));
            if (actual < minCalls) {
                List<String> seen = JechProbeRegistry.eventsInWindow(wid).stream()
                        .map(e -> e.hookName() + "@" + e.callerClass())
                        .distinct()
                        .limit(10)
                        .collect(Collectors.toList());
                metrics.put("seenSample", seen);
                return new StepOutcome(CompatReport.CompatStatus.FAIL,
                        "Expected >= " + minCalls + " JECh hook call(s) in window '" + wid + "', got " + actual + ", seen=" + seen,
                        metrics);
            }
            return StepOutcome.pass("JECh triggered " + actual + " time(s)", metrics);
        }
        if ("assert_results".equals(action)) return assertResults(mc.screen, step);
        if ("assert_screen".equals(action)) {
            Screen sc = mc.screen;
            if (sc == null) return StepOutcome.fail("Expected screen, got null");
            if (step.classContains != null && !sc.getClass().getName().contains(step.classContains)) {
                return StepOutcome.fail("Expected screen containing '" + step.classContains + "', got " + sc.getClass().getName());
            }
            return StepOutcome.pass("active screen=" + sc.getClass().getName());
        }
        return StepOutcome.fail("Unknown action: " + step.action);
    }

    private StepOutcome runServerCommand(Minecraft mc, final String cmd) {
        final MinecraftServer server = mc.getSingleplayerServer();
        if (server == null) return StepOutcome.fail("No integrated server");
        if (stepServerFuture == null) {
            stepServerFuture = CompletableFuture.runAsync(() -> {
                List<ServerPlayerEntity> players = server.getPlayerList().getPlayers();
                CommandSource source = !players.isEmpty()
                        ? players.get(0).createCommandSourceStack().withPermission(4).withSuppressedOutput()
                        : server.createCommandSourceStack().withSuppressedOutput();
                server.getCommands().performCommand(source, cmd);
            }, server);
            return null;
        }
        if (!stepServerFuture.isDone()) return null;
        stepServerFuture.join();
        return StepOutcome.pass("executed /" + cmd);
    }

    private StepOutcome assertResults(Screen screen, StepSpec step) {
        ResultExtractor.ExtractedResults res = ResultExtractor.extract(screen, step.extractor);
        if (step.saveCountAs != null && !step.saveCountAs.trim().isEmpty()) {
            savedCounts.put(step.saveCountAs, Integer.valueOf(res.count()));
        }
        Map<String, Object> metrics = new HashMap<String, Object>();
        metrics.put("count", Integer.valueOf(res.count()));
        metrics.put("sample", res.entries().stream().limit(10).collect(Collectors.toList()));

        if (step.minCount != null && res.count() < step.minCount.intValue()) {
            return new StepOutcome(CompatReport.CompatStatus.FAIL, "Expected count >= " + step.minCount + ", got " + res.count(), metrics);
        }
        if (step.maxCount != null && res.count() > step.maxCount.intValue()) {
            return new StepOutcome(CompatReport.CompatStatus.FAIL, "Expected count <= " + step.maxCount + ", got " + res.count(), metrics);
        }
        for (String expected : step.expectContains) {
            boolean found = res.entries().stream().anyMatch(e -> e.contains(expected));
            if (!found) {
                return new StepOutcome(CompatReport.CompatStatus.FAIL, "Expected results to contain '" + expected + "', sample=" + metrics.get("sample"), metrics);
            }
        }
        for (String forbidden : step.expectNotContains) {
            boolean found = res.entries().stream().anyMatch(e -> e.contains(forbidden));
            if (found) {
                return new StepOutcome(CompatReport.CompatStatus.FAIL, "Expected results NOT to contain '" + forbidden + "'", metrics);
            }
        }
        return StepOutcome.pass("results count=" + res.count(), metrics);
    }

    private static void selectCreativeSearchTab(CreativeScreen screen) {
        try {
            for (Method m : CreativeScreen.class.getDeclaredMethods()) {
                if (m.getParameterCount() == 1
                        && m.getParameterTypes()[0] == ItemGroup.class
                        && m.getReturnType() == void.class) {
                    m.setAccessible(true);
                    m.invoke(screen, ItemGroup.TAB_SEARCH);
                    return;
                }
            }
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

    private void startWatchdog(final int watchdogSec) {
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
        if (!finished.compareAndSet(false, true) && !fromWatchdog) return;
        phase = Phase.DONE;
        input.uninstall();
        report.finishedAtMs = System.currentTimeMillis();
        report.durationMs = report.finishedAtMs - report.startedAtMs;
        writeReportQuietly();

        final int exitCode = CompatReport.CompatStatus.PASS.name().equals(report.status) ? 0 : 1;
        Runtime.getRuntime().addShutdownHook(new Thread(() -> Runtime.getRuntime().halt(exitCode)));
        Thread exitGuard = new Thread(() -> {
            try {
                Thread.sleep(5_000L);
            } catch (InterruptedException ignored) {
                return;
            }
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
            Files.write(tmp, GSON.toJson(report).getBytes(StandardCharsets.UTF_8));
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            LOG.error("Failed to write compat report.json", e);
        }
    }

    private void writeHangDumpQuietly() {
        try {
            Files.createDirectories(outDir);
            StringBuilder sb = new StringBuilder("Watchdog hang dump (phase=").append(phase).append(")\n\n");
            for (Map.Entry<Thread, StackTraceElement[]> entry : Thread.getAllStackTraces().entrySet()) {
                sb.append(entry.getKey().getName()).append(" [").append(entry.getKey().getState()).append("]\n");
                for (StackTraceElement ste : entry.getValue()) {
                    sb.append("  at ").append(ste).append('\n');
                }
                sb.append('\n');
            }
            Files.write(outDir.resolve("hang.txt"), sb.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
        }
    }
}
