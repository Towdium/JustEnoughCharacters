package me.towdium.jecharacters.ui.screen;

import me.towdium.jecharacters.ui.core.OreWidget;
import me.towdium.jecharacters.ui.core.Rect;
import me.towdium.jecharacters.ui.core.UiContext;
import me.towdium.jecharacters.ui.core.UiSound;
import me.towdium.jecharacters.ui.model.JechConfigSnapshot;
import me.towdium.jecharacters.ui.render.DrawList;
import me.towdium.jecharacters.ui.render.SpriteId;
import me.towdium.jecharacters.ui.theme.OreTheme;
import me.towdium.jecharacters.ui.util.PasteUploader;
import me.towdium.jecharacters.ui.widget.OreBrick;
import me.towdium.jecharacters.ui.widget.OreButton;
import me.towdium.jecharacters.ui.widget.OreScrollView;
import me.towdium.jecharacters.ui.widget.OreSegmentedControl;
import me.towdium.jecharacters.ui.widget.OreSurface;
import me.towdium.jecharacters.ui.widget.OreSwitch;
import me.towdium.jecharacters.ui.widget.OreToastHost;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * Page 5: General JECH toggles, OreUI appearance/motion/sound preferences, and in-UI Mod Profiler
 * viewer with clipboard copy and selectable Pastebin upload (mclo.gs / dpaste.org / paste.rs).
 */
public final class GeneralUtilitiesPage implements ConfigPage {

    private static final int REPORT_LINE_HEIGHT = 11;
    private static final int REPORT_VIEWER_HEIGHT = 116;

    private static volatile String cachedReportContent = "";
    private static volatile String cachedUploadUrl = "";
    private static volatile PasteUploader.PasteService cachedPasteService = PasteUploader.PasteService.MCLOGS;

    private final Supplier<JechConfigSnapshot> draftSupplier;
    private final Runnable onDraftMutated;

    private final OreScrollView scrollView = new OreScrollView();
    private final OreScrollView reportScroll = new OreScrollView();
    private final OreSwitch quoteSwitch;
    private final OreSwitch chatSwitch;
    private final OreSwitch verboseSwitch;
    private final OreSwitch reducedMotionSwitch;
    private final OreSwitch soundSwitch;
    private OreSegmentedControl<String> themeControl;
    private OreSegmentedControl<PasteUploader.PasteService> pasteServiceControl;
    private final OreButton profilerBtn;
    private final OreButton openFolderBtn;
    private final OreButton copyReportBtn;
    private final OreButton uploadReportBtn;
    private final OreButton copyUrlBtn;

    private boolean profilerRunning = false;
    private boolean uploadingReport = false;
    private volatile PasteUploader.UploadResult pendingUploadResult = null;
    private List<String> reportLines = new ArrayList<String>();
    private String lastSplitReport = null;

    private Rect pageArea = Rect.EMPTY;
    private Rect generalCard = Rect.EMPTY;
    private Rect uiCard = Rect.EMPTY;
    private Rect toolsCard = Rect.EMPTY;
    private Rect uploadUrlBox = Rect.EMPTY;
    private Rect reportViewerBox = Rect.EMPTY;

    public GeneralUtilitiesPage(Supplier<JechConfigSnapshot> draftSupplier, Runnable onDraftMutated) {
        this.draftSupplier = draftSupplier;
        this.onDraftMutated = onDraftMutated;

        this.quoteSwitch = new OreSwitch(false, v -> {
            draftSupplier.get().enableQuote = v;
            onDraftMutated.run();
        });
        this.chatSwitch = new OreSwitch(true, v -> {
            draftSupplier.get().enableChat = v;
            onDraftMutated.run();
        });
        this.verboseSwitch = new OreSwitch(false, v -> {
            draftSupplier.get().enableVerbose = v;
            onDraftMutated.run();
        });
        this.reducedMotionSwitch = new OreSwitch(false, v -> {
            draftSupplier.get().reducedMotion = v;
            onDraftMutated.run();
        });
        this.soundSwitch = new OreSwitch(true, v -> {
            draftSupplier.get().uiSoundEnabled = v;
            onDraftMutated.run();
        });
        this.profilerBtn = new OreButton("运行模组分析", null).icon(SpriteId.ICON_PROFILER).tone(OreTheme.BrickTone.ACCENT).lip(OreBrick.LipSize.SM);
        this.openFolderBtn = new OreButton("打开配置目录", null).icon(SpriteId.ICON_FOLDER).lip(OreBrick.LipSize.SM);
        this.copyReportBtn = new OreButton("复制报告", null).icon(SpriteId.ICON_COPY).lip(OreBrick.LipSize.SM);
        this.uploadReportBtn = new OreButton("上传报告", null).icon(SpriteId.ICON_EXPORT).tone(OreTheme.BrickTone.PRIMARY).lip(OreBrick.LipSize.SM);
        this.copyUrlBtn = new OreButton("复制链接", null).icon(SpriteId.ICON_COPY).tone(OreTheme.BrickTone.ACCENT).lip(OreBrick.LipSize.SM);
    }

    @Override
    public String id() {
        return "general";
    }

    @Override
    public String title(UiContext ctx) {
        return ctx.tr("jecharacters.gui.nav.general", "常规与工具");
    }

    @Override
    public SpriteId icon() {
        return SpriteId.NAV_GENERAL;
    }

    @Override
    public void onEnter(UiContext ctx) {
        if (themeControl == null) {
            List<OreSegmentedControl.Option<String>> themeOpts = Arrays.asList(
                    new OreSegmentedControl.Option<String>("ore-dark", "OreUI Dark (暗色)", null),
                    new OreSegmentedControl.Option<String>("ore-light", "OreUI Light (亮色)", null)
            );
            themeControl = new OreSegmentedControl<String>(themeOpts, draftSupplier.get().themeId, id -> {
                draftSupplier.get().themeId = id;
                ctx.setTheme(OreTheme.byId(id));
                onDraftMutated.run();
            });
        }
        if (pasteServiceControl == null) {
            List<OreSegmentedControl.Option<PasteUploader.PasteService>> pasteOpts = Arrays.asList(
                    new OreSegmentedControl.Option<PasteUploader.PasteService>(
                            PasteUploader.PasteService.MCLOGS,
                            PasteUploader.PasteService.MCLOGS.label(),
                            PasteUploader.PasteService.MCLOGS.description()
                    ),
                    new OreSegmentedControl.Option<PasteUploader.PasteService>(
                            PasteUploader.PasteService.DPASTE,
                            PasteUploader.PasteService.DPASTE.label(),
                            PasteUploader.PasteService.DPASTE.description()
                    ),
                    new OreSegmentedControl.Option<PasteUploader.PasteService>(
                            PasteUploader.PasteService.PASTE_RS,
                            PasteUploader.PasteService.PASTE_RS.label(),
                            PasteUploader.PasteService.PASTE_RS.description()
                    )
            );
            pasteServiceControl = new OreSegmentedControl<PasteUploader.PasteService>(
                    pasteOpts, cachedPasteService, service -> {
                cachedPasteService = service;
                updateUploadButtonLabel();
            });
            pasteServiceControl.activeTone(OreTheme.BrickTone.ACCENT);
        }

        profilerBtn.setOnClick(() -> {
            if (profilerRunning) return;
            profilerRunning = true;
            profilerBtn.setEnabled(false);
            profilerBtn.setLabel("分析中...");
            ctx.pushToast(OreToastHost.Tone.INFO, "开始分析模组文件，请稍候...");
            ctx.configBridge().runProfilerAsync(result -> {
                profilerRunning = false;
                profilerBtn.setEnabled(true);
                profilerBtn.setLabel("运行模组分析");
                if (result.success() && !result.reportContent().isEmpty()) {
                    cachedReportContent = result.reportContent();
                    cachedUploadUrl = "";
                    rebuildReportLines();
                    reportScroll.scrollToTop();
                    if (!pageArea.isEmpty()) {
                        layout(ctx, pageArea);
                    }
                }
                ctx.pushToast(result.success() ? OreToastHost.Tone.SUCCESS : OreToastHost.Tone.DANGER, result.message());
            });
        });

        openFolderBtn.setOnClick(() -> {
            if (ctx.resources().openConfigFolder()) {
                ctx.pushToast(OreToastHost.Tone.INFO, "已打开配置目录");
            } else {
                ctx.playSound(UiSound.ERROR);
                ctx.pushToast(OreToastHost.Tone.WARNING, "无法打开系统目录，请手动查看 config/ 文件夹");
            }
        });

        copyReportBtn.setOnClick(() -> {
            if (cachedReportContent.isEmpty()) {
                ctx.playSound(UiSound.ERROR);
                ctx.pushToast(OreToastHost.Tone.WARNING, "请先运行模组分析");
                return;
            }
            ctx.host().setClipboard(cachedReportContent);
            ctx.playSound(UiSound.SAVE);
            ctx.pushToast(OreToastHost.Tone.SUCCESS, "已复制完整分析报告到剪贴板 (" + reportLines.size() + " 行)");
        });

        uploadReportBtn.setOnClick(() -> {
            if (uploadingReport || cachedReportContent.isEmpty()) {
                return;
            }
            uploadingReport = true;
            PasteUploader.PasteService svc = cachedPasteService;
            updateUploadButtonLabel();
            ctx.pushToast(OreToastHost.Tone.INFO, "正在上传分析报告至 " + svc.label() + " ...");
            PasteUploader.uploadAsync(svc, cachedReportContent, res -> pendingUploadResult = res);
        });

        copyUrlBtn.setOnClick(() -> {
            if (!cachedUploadUrl.isEmpty()) {
                ctx.host().setClipboard(cachedUploadUrl);
                ctx.playSound(UiSound.SAVE);
                ctx.pushToast(OreToastHost.Tone.SUCCESS, "已复制分享链接: " + cachedUploadUrl);
            }
        });

        copyReportBtn.withTooltip("复制完整模组分析报告 JSON 到剪贴板");
        uploadReportBtn.withTooltip("将分析报告一键上传到所选 Pastebin 服务并自动复制分享链接");

        rebuildReportLines();
        updateUploadButtonLabel();
        syncFromDraft(ctx);
        scrollView.scrollToTop();
    }

    private void rebuildReportLines() {
        String content = cachedReportContent;
        if (content.equals(lastSplitReport)) {
            return;
        }
        lastSplitReport = content;
        reportLines = new ArrayList<String>();
        if (!content.isEmpty()) {
            String[] split = content.split("\\r?\\n");
            for (String line : split) {
                reportLines.add(line.replace("\t", "  "));
            }
        }
    }

    private void updateUploadButtonLabel() {
        boolean hasReport = !cachedReportContent.isEmpty();
        copyReportBtn.setEnabled(hasReport);
        uploadReportBtn.setEnabled(hasReport && !uploadingReport);
        uploadReportBtn.setLabel(uploadingReport ? "上传中..." : ("上传 " + cachedPasteService.label()));
    }

    private void syncFromDraft(UiContext ctx) {
        JechConfigSnapshot d = draftSupplier.get();
        quoteSwitch.setChecked(d.enableQuote);
        chatSwitch.setChecked(d.enableChat);
        verboseSwitch.setChecked(d.enableVerbose);
        reducedMotionSwitch.setChecked(d.reducedMotion);
        soundSwitch.setChecked(d.uiSoundEnabled);
        ctx.setReducedMotion(d.reducedMotion);
        ctx.setSoundEnabled(d.uiSoundEnabled);
        if (themeControl != null) {
            themeControl.setSelectedValue(d.themeId);
        }
        if (pasteServiceControl != null) {
            pasteServiceControl.setSelectedValue(cachedPasteService);
        }
    }

    @Override
    public void layout(UiContext ctx, Rect contentArea) {
        this.pageArea = contentArea;
        if (themeControl == null) {
            onEnter(ctx);
        }
        int cw = contentArea.w - OreScrollView.SCROLLBAR_WIDTH - 4;
        int x = contentArea.x + 1;
        int y = contentArea.y + 2;

        // Card 1: General JECH settings (3 rows x 28px)
        generalCard = new Rect(x, y, cw, 18 + 3 * 28);
        int swX = x + cw - OreSwitch.DEFAULT_WIDTH - 10;
        quoteSwitch.setBounds(swX, y + 18 + 6, OreSwitch.DEFAULT_WIDTH, OreSwitch.DEFAULT_HEIGHT);
        chatSwitch.setBounds(swX, y + 18 + 28 + 6, OreSwitch.DEFAULT_WIDTH, OreSwitch.DEFAULT_HEIGHT);
        verboseSwitch.setBounds(swX, y + 18 + 56 + 6, OreSwitch.DEFAULT_WIDTH, OreSwitch.DEFAULT_HEIGHT);
        y += generalCard.h + 6;

        // Card 2: OreUI Appearance & Motion
        uiCard = new Rect(x, y, cw, 18 + 30 + 2 * 28);
        themeControl.setBounds(x + 8, y + 22, cw - 16, 22);
        reducedMotionSwitch.setBounds(swX, y + 18 + 30 + 6, OreSwitch.DEFAULT_WIDTH, OreSwitch.DEFAULT_HEIGHT);
        soundSwitch.setBounds(swX, y + 18 + 30 + 28 + 6, OreSwitch.DEFAULT_WIDTH, OreSwitch.DEFAULT_HEIGHT);
        y += uiCard.h + 6;

        // Card 3: Mod Profiler, Report Viewer & Pastebin Uploader
        boolean hasUrl = !cachedUploadUrl.isEmpty();
        int card3Top = y;
        int row1Y = card3Top + 22;
        int btnGap = 5;
        int bx = x + 8;
        profilerBtn.setBounds(bx, row1Y, 92, 20);
        bx += 92 + btnGap;
        openFolderBtn.setBounds(bx, row1Y, 92, 20);
        bx += 92 + btnGap;
        copyReportBtn.setBounds(bx, row1Y, 72, 20);
        bx += 72 + btnGap;
        int uploadW = Math.max(84, (x + cw - 8) - bx);
        uploadReportBtn.setBounds(bx, row1Y, Math.min(116, uploadW), 20);

        int row2Y = row1Y + 25;
        int pasteLabelW = 54;
        pasteServiceControl.setBounds(x + 8 + pasteLabelW, row2Y, Math.max(150, cw - 16 - pasteLabelW), 20);

        int curY = row2Y + 25;
        if (hasUrl) {
            uploadUrlBox = new Rect(x + 8, curY, cw - 16, 22);
            copyUrlBtn.setBounds(uploadUrlBox.right() - 72, uploadUrlBox.y + 2, 70, 18);
            curY += 26;
        } else {
            uploadUrlBox = Rect.EMPTY;
            copyUrlBtn.setBounds(0, 0, 0, 0);
        }

        // Report viewer header + scrollable text box
        reportViewerBox = new Rect(x + 8, curY + 13, cw - 16, REPORT_VIEWER_HEIGHT);
        curY = reportViewerBox.bottom() + 8;

        toolsCard = new Rect(x, card3Top, cw, curY - card3Top);
        y = toolsCard.bottom() + 6;

        scrollView.setViewport(contentArea, Math.max(contentArea.h, y - contentArea.y));
        int reportContentH = Math.max(REPORT_VIEWER_HEIGHT - 4, reportLines.size() * REPORT_LINE_HEIGHT + 8);
        reportScroll.setViewport(reportViewerBox.inset(2), reportContentH);
    }

    @Override
    public void tick(UiContext ctx, float dtSeconds) {
        PasteUploader.UploadResult uploadRes = pendingUploadResult;
        if (uploadRes != null) {
            pendingUploadResult = null;
            uploadingReport = false;
            if (uploadRes.success()) {
                cachedUploadUrl = uploadRes.url();
                ctx.host().setClipboard(uploadRes.url());
                ctx.playSound(UiSound.SAVE);
                ctx.pushToast(OreToastHost.Tone.SUCCESS, uploadRes.message());
                if (!pageArea.isEmpty()) {
                    layout(ctx, pageArea);
                }
            } else {
                ctx.playSound(UiSound.ERROR);
                ctx.pushToast(OreToastHost.Tone.DANGER, uploadRes.message());
            }
            updateUploadButtonLabel();
        }

        rebuildReportLines();
        updateUploadButtonLabel();

        scrollView.tick(dtSeconds, ctx.reducedMotion());
        reportScroll.tick(dtSeconds, ctx.reducedMotion());
        syncFromDraft(ctx);

        int sy = scrollView.scrollOffsetInt();
        tickShifted(quoteSwitch, ctx, dtSeconds, sy);
        tickShifted(chatSwitch, ctx, dtSeconds, sy);
        tickShifted(verboseSwitch, ctx, dtSeconds, sy);
        tickShifted(themeControl, ctx, dtSeconds, sy);
        tickShifted(reducedMotionSwitch, ctx, dtSeconds, sy);
        tickShifted(soundSwitch, ctx, dtSeconds, sy);
        tickShifted(profilerBtn, ctx, dtSeconds, sy);
        tickShifted(openFolderBtn, ctx, dtSeconds, sy);
        tickShifted(copyReportBtn, ctx, dtSeconds, sy);
        tickShifted(uploadReportBtn, ctx, dtSeconds, sy);
        tickShifted(pasteServiceControl, ctx, dtSeconds, sy);
        if (!uploadUrlBox.isEmpty()) {
            tickShifted(copyUrlBtn, ctx, dtSeconds, sy);
        }
    }

    @Override
    public void render(UiContext ctx, DrawList draw, double mouseX, double mouseY) {
        OreTheme t = ctx.theme();
        int sy = scrollView.scrollOffsetInt();
        draw.pushScissor(scrollView.viewport());

        // Card 1: General
        Rect c1 = shifted(generalCard, sy);
        drawCardHeader(draw, t, c1, "JECH 通用选项");
        drawSwitchRow(draw, t, c1.x + 2, c1.y + 18, c1.w - 4, "强制引号包裹 (EnableQuote)", "禁用 JEI 按空格分词，避免双拼输入被截断", false);
        drawSwitchRow(draw, t, c1.x + 2, c1.y + 46, c1.w - 4, "进服提示消息 (EnableChat)", "进入世界时按语言环境给出对应提示", true);
        drawSwitchRow(draw, t, c1.x + 2, c1.y + 74, c1.w - 4, "详细匹配日志 (EnableVerbose)", "输出每次拼音/双拼匹配调用详情到日志（调试用）", true);
        renderShifted(quoteSwitch, ctx, draw, mouseX, mouseY, sy);
        renderShifted(chatSwitch, ctx, draw, mouseX, mouseY, sy);
        renderShifted(verboseSwitch, ctx, draw, mouseX, mouseY, sy);

        // Card 2: UI Prefs
        Rect c2 = shifted(uiCard, sy);
        drawCardHeader(draw, t, c2, "OreUI 外观与动效");
        renderShifted(themeControl, ctx, draw, mouseX, mouseY, sy);
        drawSwitchRow(draw, t, c2.x + 2, c2.y + 48, c2.w - 4, "减弱动效 (Reduced Motion)", "关闭平滑过渡动画，即刻响应所有状态切换", true);
        drawSwitchRow(draw, t, c2.x + 2, c2.y + 76, c2.w - 4, "界面交互音效 (UI Sound)", "点击砖块、切换开关或保存配置时播放反馈音效", true);
        renderShifted(reducedMotionSwitch, ctx, draw, mouseX, mouseY, sy);
        renderShifted(soundSwitch, ctx, draw, mouseX, mouseY, sy);

        // Card 3: Diagnostics & Mod Profiler Report Viewer + Pastebin Uploader
        Rect c3 = shifted(toolsCard, sy);
        drawCardHeader(draw, t, c3, "诊断工具与模组分析");
        renderShifted(profilerBtn, ctx, draw, mouseX, mouseY, sy);
        renderShifted(openFolderBtn, ctx, draw, mouseX, mouseY, sy);
        renderShifted(copyReportBtn, ctx, draw, mouseX, mouseY, sy);
        renderShifted(uploadReportBtn, ctx, draw, mouseX, mouseY, sy);

        draw.drawText("上传服务:", c3.x + 8, c3.y + 53, t.muted, false);
        renderShifted(pasteServiceControl, ctx, draw, mouseX, mouseY, sy);

        if (!uploadUrlBox.isEmpty()) {
            Rect ub = shifted(uploadUrlBox, sy);
            OreSurface.draw(draw, t, ub, OreSurface.Variant.WELL);
            draw.fillRect(ub.x + 1, ub.y + 1, 3f, ub.h - 2, t.success);
            draw.drawTrimmedText("分享链接: " + cachedUploadUrl, ub.x + 8, ub.y + 7, Math.max(40, ub.w - 84), t.success, false);
            renderShifted(copyUrlBtn, ctx, draw, mouseX, mouseY, sy);
        }

        Rect rvb = shifted(reportViewerBox, sy);
        String summary;
        if (cachedReportContent.isEmpty()) {
            summary = "分析报告预览 (logs/jecharacters.txt)";
        } else {
            double kb = cachedReportContent.getBytes(StandardCharsets.UTF_8).length / 1024.0;
            summary = String.format(Locale.ROOT, "分析报告预览 · %d 行 · %.1f KB · 已同步写入 logs/jecharacters.txt", reportLines.size(), kb);
        }
        draw.drawTrimmedText(summary, rvb.x, rvb.y - 11, rvb.w, t.muted, false);
        OreSurface.draw(draw, t, rvb, OreSurface.Variant.WELL);

        Rect reportClip = rvb.inset(2);
        int reportContentH = Math.max(reportClip.h, reportLines.size() * REPORT_LINE_HEIGHT + 6);
        reportScroll.setViewport(reportClip, reportContentH);

        draw.pushScissor(reportClip);
        if (reportLines.isEmpty()) {
            draw.drawCenteredText(
                    "点击“运行模组分析”扫描模组并在此查看、复制或上传分析报告",
                    reportClip.x, reportClip.y, reportClip.w, reportClip.h, t.muted, false
            );
        } else {
            int rsy = reportScroll.scrollOffsetInt();
            int gutterW = 28;
            int lineMaxW = Math.max(40, reportScroll.contentWidth() - gutterW - 8);
            draw.fillRect(reportClip.x + gutterW, reportClip.y, 1f, reportClip.h, t.ruleColor);
            for (int i = 0; i < reportLines.size(); i++) {
                int ly = reportClip.y + 3 + i * REPORT_LINE_HEIGHT - rsy;
                if (ly + REPORT_LINE_HEIGHT < reportClip.y || ly > reportClip.bottom()) {
                    continue;
                }
                String num = String.format(Locale.ROOT, "%3d", i + 1);
                draw.drawText(num, reportClip.x + 3, ly, t.muted, false);
                draw.drawTrimmedText(reportLines.get(i), reportClip.x + gutterW + 5, ly, lineMaxW, t.inkSecondary, false);
            }
        }
        draw.popScissor();
        reportScroll.renderScrollbar(ctx, draw, mouseX, mouseY);

        draw.popScissor();
        scrollView.renderScrollbar(ctx, draw, mouseX, mouseY);
    }

    private void drawCardHeader(DrawList draw, OreTheme t, Rect card, String title) {
        OreSurface.draw(draw, t, card, OreSurface.Variant.CARD);
        draw.fillRect(card.x + 1, card.y + 1, card.w - 2, 16, t.bgHeader);
        draw.drawText(title, card.x + 7, card.y + 5, t.ink, false);
    }

    private void drawSwitchRow(DrawList draw, OreTheme t, int x, int y, int w, String label, String desc, boolean topRule) {
        if (topRule) {
            draw.fillRect(x + 5, y, w - 10, 1f, t.ruleColor);
        }
        int maxW = Math.max(40, w - OreSwitch.DEFAULT_WIDTH - 20);
        draw.drawTrimmedText(label, x + 6, y + 3, maxW, t.ink, false);
        draw.drawTrimmedText(desc, x + 6, y + 14, maxW, t.muted, false);
    }

    private void tickShifted(OreWidget w, UiContext ctx, float dt, int sy) {
        Rect orig = w.bounds();
        w.setBounds(orig.x, orig.y - sy, orig.w, orig.h);
        w.tick(ctx, dt);
        w.setBounds(orig);
    }

    private void renderShifted(OreWidget w, UiContext ctx, DrawList draw, double mx, double my, int sy) {
        Rect orig = w.bounds();
        w.setBounds(orig.x, orig.y - sy, orig.w, orig.h);
        w.render(ctx, draw, mx, my);
        w.setBounds(orig);
    }

    private boolean downShifted(OreWidget w, UiContext ctx, double mx, double my, int btn, int mods, int sy) {
        Rect orig = w.bounds();
        w.setBounds(orig.x, orig.y - sy, orig.w, orig.h);
        boolean res = w.mouseDown(ctx, mx, my, btn, mods);
        w.setBounds(orig);
        return res;
    }

    private boolean upShifted(OreWidget w, UiContext ctx, double mx, double my, int btn, int mods, int sy) {
        Rect orig = w.bounds();
        w.setBounds(orig.x, orig.y - sy, orig.w, orig.h);
        boolean res = w.mouseUp(ctx, mx, my, btn, mods);
        w.setBounds(orig);
        return res;
    }

    private static Rect shifted(Rect r, int sy) {
        return new Rect(r.x, r.y - sy, r.w, r.h);
    }

    @Override
    public boolean mouseDown(UiContext ctx, double mouseX, double mouseY, int button, int mods) {
        if (scrollView.mouseDown(mouseX, mouseY, button)) return true;
        if (!scrollView.viewport().contains(mouseX, mouseY)) return false;
        int sy = scrollView.scrollOffsetInt();
        Rect rvb = shifted(reportViewerBox, sy);
        if (rvb.contains(mouseX, mouseY) && reportScroll.mouseDown(mouseX, mouseY, button)) {
            return true;
        }
        if (downShifted(quoteSwitch, ctx, mouseX, mouseY, button, mods, sy)) return true;
        if (downShifted(chatSwitch, ctx, mouseX, mouseY, button, mods, sy)) return true;
        if (downShifted(verboseSwitch, ctx, mouseX, mouseY, button, mods, sy)) return true;
        if (downShifted(themeControl, ctx, mouseX, mouseY, button, mods, sy)) return true;
        if (downShifted(reducedMotionSwitch, ctx, mouseX, mouseY, button, mods, sy)) return true;
        if (downShifted(soundSwitch, ctx, mouseX, mouseY, button, mods, sy)) return true;
        if (downShifted(profilerBtn, ctx, mouseX, mouseY, button, mods, sy)) return true;
        if (downShifted(openFolderBtn, ctx, mouseX, mouseY, button, mods, sy)) return true;
        if (downShifted(copyReportBtn, ctx, mouseX, mouseY, button, mods, sy)) return true;
        if (downShifted(uploadReportBtn, ctx, mouseX, mouseY, button, mods, sy)) return true;
        if (downShifted(pasteServiceControl, ctx, mouseX, mouseY, button, mods, sy)) return true;
        if (!uploadUrlBox.isEmpty() && downShifted(copyUrlBtn, ctx, mouseX, mouseY, button, mods, sy)) return true;
        return false;
    }

    @Override
    public boolean mouseUp(UiContext ctx, double mouseX, double mouseY, int button, int mods) {
        scrollView.mouseUp();
        reportScroll.mouseUp();
        int sy = scrollView.scrollOffsetInt();
        boolean any = false;
        if (themeControl != null) any |= upShifted(themeControl, ctx, mouseX, mouseY, button, mods, sy);
        if (pasteServiceControl != null) any |= upShifted(pasteServiceControl, ctx, mouseX, mouseY, button, mods, sy);
        any |= upShifted(profilerBtn, ctx, mouseX, mouseY, button, mods, sy);
        any |= upShifted(openFolderBtn, ctx, mouseX, mouseY, button, mods, sy);
        any |= upShifted(copyReportBtn, ctx, mouseX, mouseY, button, mods, sy);
        any |= upShifted(uploadReportBtn, ctx, mouseX, mouseY, button, mods, sy);
        if (!uploadUrlBox.isEmpty()) {
            any |= upShifted(copyUrlBtn, ctx, mouseX, mouseY, button, mods, sy);
        }
        return any;
    }

    @Override
    public boolean mouseDrag(UiContext ctx, double mouseX, double mouseY, int button, double dx, double dy) {
        if (reportScroll.mouseDrag(mouseY, button)) return true;
        return scrollView.mouseDrag(mouseY, button);
    }

    @Override
    public boolean mouseScroll(UiContext ctx, double mouseX, double mouseY, double deltaY) {
        int sy = scrollView.scrollOffsetInt();
        Rect rvb = shifted(reportViewerBox, sy);
        if (rvb.contains(mouseX, mouseY) && reportScroll.needsScrollbar()) {
            if (reportScroll.mouseScroll(mouseX, mouseY, deltaY)) {
                return true;
            }
        }
        return scrollView.mouseScroll(mouseX, mouseY, deltaY);
    }

    @Override
    public boolean keyDown(UiContext ctx, int keyCode, int mods) {
        return false;
    }

    @Override
    public boolean charTyped(UiContext ctx, char chr, int mods) {
        return false;
    }
}
