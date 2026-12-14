package dev.vfyjxf.jechcompat.runtime;

import dev.vfyjxf.jechcompat.runtime.engine.CompatRunner;
import dev.vfyjxf.jechcompat.runtime.ui.RenderedUiCapture;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Client-side Fabric 1.21.1 harness mod entrypoint activated only when -Djech.compat.suite is set. */
public final class JechCompatMod implements ClientModInitializer {

    public static final String MOD_ID = "jechcompat";
    private static final Logger LOG = LoggerFactory.getLogger("jech-compat");

    private static volatile CompatRunner runner;

    @Override
    public void onInitializeClient() {
        String suitePath = System.getProperty("jech.compat.suite");
        String outDir = System.getProperty("jech.compat.out");
        boolean headless = Boolean.parseBoolean(System.getProperty("jech.compat.headless", "true"));

        if (suitePath != null && !suitePath.isBlank()) {
            LOG.info("JECh Compat Harness (Fabric) enabled (suite={}, headless={})", suitePath, headless);
            RenderedUiCapture.setEnabled(true);
            runner = new CompatRunner(suitePath, outDir, headless);
            ClientTickEvents.END_CLIENT_TICK.register(client -> {
                CompatRunner r = runner;
                if (r != null) {
                    r.onTick();
                }
            });
        }
    }

    public static void onRenderFramePre() {
        // RenderedUiCapture frame boundaries are managed by GameRendererCaptureFrameMixin
        // (GameRenderer.render on 1.21.9-26.1.2, GameRenderer.extract on 26.2+).
    }

    public static void onRenderFramePost() {
        CompatRunner r = runner;
        if (r != null) {
            r.onFrame();
        }
    }
}
