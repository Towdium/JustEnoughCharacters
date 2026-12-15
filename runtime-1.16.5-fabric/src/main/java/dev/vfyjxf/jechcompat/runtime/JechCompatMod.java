package dev.vfyjxf.jechcompat.runtime;

import dev.vfyjxf.jechcompat.runtime.engine.CompatRunner;
import dev.vfyjxf.jechcompat.runtime.ui.RenderedUiCapture;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Fabric 1.16.5 client entrypoint for compatibility harness runtime (Java 8). */
public final class JechCompatMod implements ClientModInitializer {

    private static final Logger LOG = LogManager.getLogger("jech-compat");
    private static volatile CompatRunner runner;

    @Override
    public void onInitializeClient() {
        String suitePath = System.getProperty("jech.compat.suite");
        if (suitePath == null || suitePath.trim().isEmpty()) {
            LOG.debug("jech.compat.suite not set; compat runtime staying inert.");
            return;
        }
        String outDir = System.getProperty("jech.compat.out", "");
        boolean headless = Boolean.parseBoolean(System.getProperty("jech.compat.headless", "true"));
        LOG.info("Activating JECh Compat Runtime (Fabric 1.16.5): suite={}, out={}, headless={}",
                suitePath, outDir, headless);
        runner = new CompatRunner(suitePath, outDir, headless);
        RenderedUiCapture.setEnabled(true);

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            CompatRunner r = runner;
            if (r != null) {
                r.onTick();
            }
        });
    }

    public static void onRenderFramePre() {
        if (runner != null) {
            RenderedUiCapture.beginFrame();
        }
    }

    public static void onRenderFramePost() {
        CompatRunner r = runner;
        if (r != null) {
            RenderedUiCapture.endFrame();
            r.onFrame();
        }
    }
}
