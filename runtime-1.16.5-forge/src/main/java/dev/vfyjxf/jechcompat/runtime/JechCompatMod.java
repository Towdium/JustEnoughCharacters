package dev.vfyjxf.jechcompat.runtime;

import dev.vfyjxf.jechcompat.runtime.engine.CompatRunner;
import dev.vfyjxf.jechcompat.runtime.ui.RenderedUiCapture;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Forge 1.16.5 client entrypoint for compatibility harness runtime (Java 8). */
@Mod(JechCompatMod.MOD_ID)
public final class JechCompatMod {

    public static final String MOD_ID = "jechcompat";
    private static final Logger LOG = LogManager.getLogger("jech-compat");
    private static volatile CompatRunner runner;

    public JechCompatMod() {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        String suitePath = System.getProperty("jech.compat.suite");
        if (suitePath == null || suitePath.trim().isEmpty()) {
            LOG.debug("jech.compat.suite not set; compat runtime staying inert.");
            return;
        }
        String outDir = System.getProperty("jech.compat.out", "");
        boolean headless = Boolean.parseBoolean(System.getProperty("jech.compat.headless", "true"));
        LOG.info("Activating JECh Compat Runtime (Forge 1.16.5): suite={}, out={}, headless={}",
                suitePath, outDir, headless);
        runner = new CompatRunner(suitePath, outDir, headless);
        RenderedUiCapture.setEnabled(true);

        MinecraftForge.EVENT_BUS.addListener(this::onClientTick);
    }

    private void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        CompatRunner r = runner;
        if (r != null) {
            r.onTick();
        }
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
