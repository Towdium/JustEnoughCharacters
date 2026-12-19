package me.towdium.jecharacters.probe.client;

import me.towdium.jecharacters.probe.asm.ProbeClassTransformer;
import me.towdium.jecharacters.probe.mc.JechPinyinMatcher;
import me.towdium.jecharacters.probe.model.ProbeManifest;
import me.towdium.jecharacters.probe.model.ProbeReport;
import me.towdium.jecharacters.probe.runtime.JechExtraConfigAppender;
import me.towdium.jecharacters.probe.runtime.ProbePayloadCodec;
import me.towdium.jecharacters.probe.runtime.ProbeRuntime;
import me.towdium.jecharacters.probe.runtime.ProbeRuntimeEngine;
import me.towdium.jecharacters.probe.runtime.ProbeUploader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Zero-command client lifecycle bridge for the JECh probe harness.
 *
 * <p>Records silently in the background, watches for the player closing a GUI screen after testing
 * pinyin search, pops up clean clickable chat buttons, uploads automatically via multi-endpoint
 * failover ({@code paste.rs -> dpaste.org -> mclo.gs}), copies the short URL to clipboard, and
 * gives a one-click button straight to the GitHub Issue comment box.
 */
public final class ProbeClientBridge {

    public static final String MOD_ID = "jech_probe";
    private static final Logger LOGGER = LogManager.getLogger("JechProbeClient");
    private static final long PROMPT_COOLDOWN_MS = 4000L;

    private static final AtomicBoolean INITIALIZED = new AtomicBoolean(false);
    private static final AtomicBoolean WELCOME_SENT = new AtomicBoolean(false);
    private static final AtomicBoolean SHUTDOWN_EXPORTED = new AtomicBoolean(false);
    private static final AtomicBoolean UPLOADING = new AtomicBoolean(false);

    private static volatile Path exportDirectory = Path.of("jech-probe");
    private static volatile Path configDirectory = Path.of("config");
    private static volatile JechPinyinMatcher matcherInstance = null;
    private static volatile Screen lastNonTrivialScreen = null;
    private static volatile long lastPromptedDeltaHits = 0;
    private static volatile long lastPromptTimeMs = 0;
    private static volatile boolean promptedNoHitOnce = false;
    private static volatile boolean uploadedSuccessfully = false;

    private ProbeClientBridge() {
    }

    public static void init(Path gameDir, Path configDir, String jechVersion) {
        if (!INITIALIZED.compareAndSet(false, true)) {
            return;
        }
        exportDirectory = (gameDir != null ? gameDir : Path.of(".")).resolve("jech-probe");
        configDirectory = configDir != null ? configDir : (gameDir != null ? gameDir : Path.of(".")).resolve("config");
        ProbeRuntimeEngine engine = ProbeRuntime.initDefault(ProbeClassTransformer.class.getClassLoader(), configDir);
        JechPinyinMatcher matcher = new JechPinyinMatcher();
        matcherInstance = matcher;
        engine.setPinyinMatcher(matcher);
        engine.setJechVersion(jechVersion);
        engine.setScreenNameSupplier(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null) return "";
            Screen screen = mc.screen;
            return screen == null ? "" : screen.getClass().getName();
        });
        engine.setLanguageCodeSupplier(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.options == null) return "";
            return mc.options.languageCode;
        });

        Runtime.getRuntime().addShutdownHook(new Thread(ProbeClientBridge::exportOnShutdown, "jech-probe-shutdown-export"));
        LOGGER.info("JECh Compat Probe Harness initialized (probeId={}, candidates={})",
                engine.getManifest().probeId, engine.getManifest().candidates.size());
    }

    public static Path getExportDirectory() {
        return exportDirectory;
    }

    public static void printChat(Component component) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.gui != null) {
            mc.execute(() -> mc.gui.getChat().addMessage(component));
        }
    }

    public static void sendWelcomeBannerOnce() {
        if (!WELCOME_SENT.compareAndSet(false, true)) {
            return;
        }
        ProbeRuntimeEngine engine = ProbeRuntime.getEngine();
        ProbeManifest m = engine.getManifest();
        String modDisplay = displayModName(m);

        printChat(Component.literal("[JECh 自测] ")
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
                .append(Component.literal("已就绪（" + modDisplay + "），直接打开模组搜索框输入拼音测试即可。")
                        .withStyle(ChatFormatting.WHITE)));

        if (!engine.buildReport().summary.jechDetected) {
            String detail = matcherInstance != null && !matcherInstance.getLastFailureReason().isEmpty()
                    ? (" (" + matcherInstance.getLastFailureReason() + ")")
                    : "";
            printChat(Component.literal("[JECh 自测] 未检测到 JECh，请确认已同时安装 Just Enough Characters！" + detail)
                    .withStyle(ChatFormatting.RED));
        }
    }

    /**
     * Called once per client tick. Detects when the player finishes interacting with a GUI screen
     * and closes it, then surfaces one-click upload buttons without requiring any typed command.
     */
    public static void onClientTick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null) {
            return;
        }
        Screen current = mc.screen;
        if (current != null) {
            if (!isTrivialScreen(current)) {
                lastNonTrivialScreen = current;
            }
            return;
        }

        // Screen just returned to null after being in a real GUI screen
        if (lastNonTrivialScreen == null) {
            return;
        }
        lastNonTrivialScreen = null;

        if (UPLOADING.get()) {
            return;
        }

        long now = System.currentTimeMillis();
        if (now - lastPromptTimeMs < PROMPT_COOLDOWN_MS) {
            return;
        }

        ProbeRuntimeEngine engine = ProbeRuntime.getEngine();
        if (engine.getManifest().candidates.isEmpty()) {
            return;
        }

        long deltaHits = engine.getTotalPinyinDeltaHits();
        if (deltaHits > lastPromptedDeltaHits) {
            lastPromptedDeltaHits = deltaHits;
            lastPromptTimeMs = now;
            promptUploadButtons(true);
        } else if (!uploadedSuccessfully && !promptedNoHitOnce
                && (engine.getTotalCjkCalls() > 0 || engine.getTotalInvokedCandidates() > 0)) {
            promptedNoHitOnce = true;
            lastPromptTimeMs = now;
            promptUploadButtons(false);
        }
    }

    public static void promptUploadButtons(boolean hasPinyinHits) {
        ProbeManifest m = ProbeRuntime.getEngine().getManifest();
        String modDisplay = displayModName(m);

        if (hasPinyinHits) {
            printChat(Component.literal("[JECh 自测] ")
                    .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
                    .append(Component.literal("已检测到「" + modDisplay + "」拼音搜索命中！请点击按钮一键上传：")
                            .withStyle(ChatFormatting.GREEN)));

            MutableComponent yesBtn = Component.literal(" [✔ 拼音有效 · 一键上传] ")
                    .withStyle(s -> s.withColor(ChatFormatting.GREEN)
                            .withBold(true)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/jechprobe _submit yes"))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                    Component.literal("仅上传本次搜索匹配报告（不含账号/存档/隐私），自动复制链接"))));

            MutableComponent noBtn = Component.literal(" [✖ 仍未生效 · 上传排查] ")
                    .withStyle(s -> s.withColor(ChatFormatting.YELLOW)
                            .withBold(true)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/jechprobe _submit no"))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                    Component.literal("上传诊断数据供作者排查，不含任何隐私信息"))));

            printChat(Component.literal("  ").append(yesBtn).append(Component.literal("  ")).append(noBtn));
        } else {
            printChat(Component.literal("[JECh 自测] ")
                    .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
                    .append(Component.literal("暂未检测到「" + modDisplay + "」拼音生效，可一键上传排查数据：")
                            .withStyle(ChatFormatting.YELLOW)));

            MutableComponent uploadBtn = Component.literal(" [📤 一键上传排查报告] ")
                    .withStyle(s -> s.withColor(ChatFormatting.AQUA)
                            .withBold(true)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/jechprobe _submit no"))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                    Component.literal("自动上传至公共剪贴板并复制链接，不含任何隐私信息"))));

            printChat(Component.literal("  ").append(uploadBtn));
        }
    }

    public static void submitAndUpload(Boolean worked, String note) {
        if (!UPLOADING.compareAndSet(false, true)) {
            printChat(Component.literal("[JECh 自测] 正在上传中，请稍候...").withStyle(ChatFormatting.GRAY));
            return;
        }
        ProbeRuntimeEngine engine = ProbeRuntime.getEngine();
        if (worked != null) {
            engine.setUserConfirmation(worked, note);
        }

        printChat(Component.literal("[JECh 自测] 正在上传报告，请稍候...").withStyle(ChatFormatting.GRAY));

        Thread worker = new Thread(() -> {
            try {
                ProbeRuntimeEngine.ExportedFiles localBackup = null;
                try {
                    localBackup = engine.exportToDirectory(exportDirectory);
                } catch (Exception e) {
                    LOGGER.warn("Local backup export failed, continuing with upload", e);
                }

                ProbeReport report = localBackup != null ? localBackup.report() : engine.buildReport();

                // If user confirmed pinyin search worked, immediately append verified targets to
                // config/jecharacters-extra.json so they don't have to wait for an upstream JECh release.
                JechExtraConfigAppender.AppendResult extraResult = null;
                if (Boolean.TRUE.equals(worked) && report.summary.candidatesWithPinyinDelta > 0) {
                    try {
                        boolean allowStartsWith = matcherInstance != null && matcherInstance.hasStartsWithSupport();
                        extraResult = JechExtraConfigAppender.appendVerifiedHits(configDirectory, report, allowStartsWith);
                    } catch (Exception e) {
                        LOGGER.warn("Failed to append verified hits to jecharacters-extra.json", e);
                    }
                }

                String pastePayload = ProbePayloadCodec.encodeForPaste(report);
                ProbeUploader uploader = new ProbeUploader();
                ProbeUploader.UploadResult res = uploader.upload(pastePayload);

                if (extraResult != null && !extraResult.addedTargets().isEmpty()) {
                    printChat(Component.literal("[JECh 自测] ")
                            .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
                            .append(Component.literal("已自动追加 " + extraResult.addedTargets().size()
                                    + " 条兼容配置到 config/jecharacters-extra.json，删掉探针后重进游戏即可直接生效，无需等更新！")
                                    .withStyle(ChatFormatting.GREEN)));
                }

                if (res.ok()) {
                    uploadedSuccessfully = true;
                    String url = res.url();
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null) {
                        mc.execute(() -> mc.keyboardHandler.setClipboard(url));
                    }

                    printChat(Component.literal("[JECh 自测] ")
                            .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
                            .append(Component.literal("上传成功！链接已自动复制到剪贴板：")
                                    .withStyle(ChatFormatting.GREEN))
                            .append(Component.literal(url).withStyle(ChatFormatting.AQUA)));

                    String issueTargetUrl = resolveIssueCommentUrl(engine.getManifest());
                    MutableComponent buttons = Component.literal("  ");
                    if (!issueTargetUrl.isEmpty()) {
                        buttons.append(Component.literal("[🔗 打开 Issue 粘贴回复]")
                                .withStyle(s -> s.withColor(ChatFormatting.GREEN)
                                        .withBold(true)
                                        .withUnderlined(true)
                                        .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, issueTargetUrl))
                                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                                Component.literal("打开 GitHub Issue 页面，按 Ctrl+V 粘贴链接回复即可自动开 PR")))));
                        buttons.append(Component.literal("   "));
                    }
                    buttons.append(Component.literal("[📋 再复制一次链接]")
                            .withStyle(s -> s.withColor(ChatFormatting.AQUA)
                                    .withUnderlined(true)
                                    .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, url))));
                    printChat(buttons);

                    printChat(Component.literal("  提示：回复 Issue 后，即可从 mods/ 中安全删除本探针 Mod。")
                            .withStyle(ChatFormatting.GRAY));
                } else {
                    LOGGER.warn("All paste upload endpoints failed: {}", res.error());
                    notifyLocalFallback(localBackup);
                }
            } catch (Throwable t) {
                LOGGER.error("Unexpected error while uploading JECh probe report", t);
                printChat(Component.literal("[JECh 自测] 上传异常：" + t.getMessage()).withStyle(ChatFormatting.RED));
            } finally {
                UPLOADING.set(false);
            }
        }, "jech-probe-uploader");
        worker.setDaemon(true);
        worker.start();
    }

    private static void notifyLocalFallback(ProbeRuntimeEngine.ExportedFiles localBackup) {
        printChat(Component.literal("[JECh 自测] ")
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
                .append(Component.literal("网络上传失败，已保存到本地文件：")
                        .withStyle(ChatFormatting.YELLOW)));

        if (localBackup != null) {
            MutableComponent openFile = Component.literal("  [📂 点击打开本地报告（全选复制贴到 Issue 即可）]")
                    .withStyle(s -> s.withColor(ChatFormatting.AQUA)
                            .withUnderlined(true)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_FILE,
                                    localBackup.markdownFile().toAbsolutePath().toString())));
            printChat(openFile);
        } else {
            printChat(Component.literal("  请查看游戏目录下的 jech-probe/latest-summary.md")
                    .withStyle(ChatFormatting.GRAY));
        }
    }

    public static void exportLocalAndNotify() {
        try {
            ProbeRuntimeEngine.ExportedFiles files = ProbeRuntime.getEngine().exportToDirectory(exportDirectory);
            MutableComponent link = Component.literal("[JECh 自测] 已导出本地报告：[打开摘要文件]")
                    .withStyle(s -> s.withColor(ChatFormatting.AQUA)
                            .withUnderlined(true)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_FILE,
                                    files.markdownFile().toAbsolutePath().toString())));
            printChat(link);
        } catch (Exception e) {
            printChat(Component.literal("[JECh 自测] 本地导出失败：" + e.getMessage()).withStyle(ChatFormatting.RED));
        }
    }

    public static void exportOnShutdown() {
        if (!SHUTDOWN_EXPORTED.compareAndSet(false, true)) {
            return;
        }
        try {
            ProbeRuntimeEngine engine = ProbeRuntime.getEngine();
            if (engine.getManifest().candidates.isEmpty()) {
                return;
            }
            engine.exportToDirectory(exportDirectory);
        } catch (Exception e) {
            LOGGER.error("Failed to auto-export probe report on shutdown", e);
        }
    }

    private static boolean isTrivialScreen(Screen screen) {
        return screen instanceof ChatScreen
                || screen instanceof PauseScreen
                || screen instanceof TitleScreen;
    }

    private static String displayModName(ProbeManifest m) {
        if (m.targetMod != null && m.targetMod.name != null && !m.targetMod.name.isBlank()) {
            return m.targetMod.name;
        }
        return m.probeId != null && !m.probeId.isBlank() ? m.probeId : "目标模组";
    }

    private static String resolveIssueCommentUrl(ProbeManifest m) {
        if (m.issueUrl != null && !m.issueUrl.isBlank()) {
            return m.issueUrl.contains("#") ? m.issueUrl : (m.issueUrl + "#new_comment_field");
        }
        if (m.repository != null && !m.repository.isBlank() && m.issueNumber != null && !m.issueNumber.isBlank()) {
            return "https://github.com/" + m.repository + "/issues/" + m.issueNumber + "#new_comment_field";
        }
        if (m.repository != null && !m.repository.isBlank()) {
            return "https://github.com/" + m.repository + "/issues";
        }
        return "";
    }
}
