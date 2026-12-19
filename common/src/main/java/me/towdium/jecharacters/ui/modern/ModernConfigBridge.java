package me.towdium.jecharacters.ui.modern;

import com.google.auto.service.AutoService;
import com.google.gson.GsonBuilder;
import dev.vfyjxf.phonin.PhonInEngine;
import me.towdium.jecharacters.config.JechConfigManager;
import me.towdium.jecharacters.ui.model.JechConfigSnapshot;
import me.towdium.jecharacters.ui.spi.JechConfigBridge;
import me.towdium.jecharacters.utils.Match;
import me.towdium.jecharacters.utils.Profiler;
import net.minecraft.client.Minecraft;

import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Shared Minecraft 1.21.10+ / 26.x PhonIn domain SPI implementation of {@link JechConfigBridge}.
 */
@AutoService(JechConfigBridge.class)
public final class ModernConfigBridge implements JechConfigBridge {

    private static final Pattern VALID_READING = Pattern.compile("^[a-zvü]+[1-5]?$");

    private int cachedDraftHash = 0;
    private PhonInEngine cachedPreviewEngine = null;

    @Override
    public Capabilities capabilities() {
        return Capabilities.fullPhonin();
    }

    @Override
    public JechConfigSnapshot loadSnapshot() {
        return JechConfigManager.toSnapshot();
    }

    @Override
    public void applyAndSave(JechConfigSnapshot s) {
        JechConfigManager.applySnapshot(s);
        cachedPreviewEngine = null;
    }

    @Override
    public JechConfigSnapshot defaultSnapshot() {
        JechConfigSnapshot def = new JechConfigSnapshot();
        def.charEntries.addAll(Match.builtinOverlayEntries());
        return def;
    }

    @Override
    public boolean testMatch(JechConfigSnapshot draft, String candidateText, String query) {
        if (query == null || query.isEmpty()) {
            return false;
        }
        return previewEngine(draft).contains(candidateText, query);
    }

    @Override
    public String encodePreview(JechConfigSnapshot draft, String candidateText) {
        return Match.encodePreview(previewEngine(draft), candidateText);
    }

    @Override
    public boolean isValidReading(String reading) {
        if (reading == null) {
            return false;
        }
        String norm = reading.trim().toLowerCase(Locale.ROOT);
        return VALID_READING.matcher(norm).matches();
    }

    @Override
    public void runProfilerAsync(Consumer<ProfilerResult> onComplete) {
        Thread t = new Thread(() -> {
            ProfilerResult result;
            try {
                Profiler.Report report = Profiler.getInstance().run();
                String json = new GsonBuilder().setPrettyPrinting().create().toJson(report);
                try (OutputStreamWriter osw = new OutputStreamWriter(new FileOutputStream("logs/jecharacters.txt"), StandardCharsets.UTF_8)) {
                    osw.write(json);
                    osw.flush();
                }
                result = new ProfilerResult(true, "分析完成！已导出至 logs/jecharacters.txt，可在下方预览或上传", json);
            } catch (IOException | RuntimeException e) {
                result = new ProfilerResult(false, "导出分析报告失败: " + e.getMessage());
            }
            ProfilerResult finalRes = result;
            Minecraft mc = Minecraft.getInstance();
            if (mc != null) {
                mc.execute(() -> onComplete.accept(finalRes));
            } else {
                onComplete.accept(finalRes);
            }
        }, "JECH-Profiler");
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    private PhonInEngine previewEngine(JechConfigSnapshot draft) {
        int hash = draft.hashCode();
        if (cachedPreviewEngine == null || cachedDraftHash != hash) {
            cachedPreviewEngine = Match.createPreviewEngine(draft);
            cachedDraftHash = hash;
        }
        return cachedPreviewEngine;
    }
}
