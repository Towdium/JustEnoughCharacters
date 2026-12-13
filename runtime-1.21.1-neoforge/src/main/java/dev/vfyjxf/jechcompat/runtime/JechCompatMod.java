package dev.vfyjxf.jechcompat.runtime;

import dev.vfyjxf.jechcompat.runtime.engine.CompatRunner;
import dev.vfyjxf.jechcompat.runtime.ui.RenderedUiCapture;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Client-side NeoForge 1.21.1 harness mod entrypoint activated only when -Djech.compat.suite is set. */
@Mod(value = JechCompatMod.MOD_ID, dist = Dist.CLIENT)
public final class JechCompatMod {

    public static final String MOD_ID = "jechcompat";
    private static final Logger LOG = LoggerFactory.getLogger("jech-compat");

    private final CompatRunner runner;

    public JechCompatMod() {
        String suitePath = System.getProperty("jech.compat.suite");
        String outDir = System.getProperty("jech.compat.out");
        boolean headless = Boolean.parseBoolean(System.getProperty("jech.compat.headless", "true"));

        if (suitePath != null && !suitePath.isBlank()) {
            LOG.info("JECh Compat Harness enabled (suite={}, headless={})", suitePath, headless);
            RenderedUiCapture.setEnabled(true);
            this.runner = new CompatRunner(suitePath, outDir, headless);
            NeoForge.EVENT_BUS.addListener(this::onRenderFramePre);
            NeoForge.EVENT_BUS.addListener(this::onRenderFramePost);
            NeoForge.EVENT_BUS.addListener(this::onClientTickPost);
        } else {
            this.runner = null;
        }
    }

    private void onRenderFramePre(RenderFrameEvent.Pre event) {
        RenderedUiCapture.beginFrame();
    }

    private void onRenderFramePost(RenderFrameEvent.Post event) {
        RenderedUiCapture.endFrame();
        if (runner != null) {
            runner.onFrame();
        }
    }

    private void onClientTickPost(ClientTickEvent.Post event) {
        if (runner != null) {
            runner.onTick();
        }
    }
}
