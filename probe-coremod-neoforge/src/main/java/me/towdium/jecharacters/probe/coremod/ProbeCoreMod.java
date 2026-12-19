package me.towdium.jecharacters.probe.coremod;

import com.google.auto.service.AutoService;
import me.towdium.jecharacters.probe.asm.ProbeClassTransformer;
import me.towdium.jecharacters.probe.model.ProbeManifest;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforgespi.transformation.ClassProcessor;
import net.neoforged.neoforgespi.transformation.ProcessorName;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Set;
import java.util.stream.Collectors;

/**
 * FML 10 {@link ClassProcessor} installing {@link ProbeClassTransformer} on NeoForge 1.21.9–26.3.
 */
@AutoService(ClassProcessor.class)
public class ProbeCoreMod implements ClassProcessor {

    private static final Logger LOGGER = LogManager.getLogger("JechProbeCoreMod");
    private final ProbeClassTransformer transformer;
    private final Set<String> targetClassNames;

    public ProbeCoreMod() {
        ProbeManifest manifest = ProbeClassTransformer.loadManifest(
                ProbeCoreMod.class.getClassLoader(),
                FMLPaths.CONFIGDIR.get()
        );
        this.transformer = new ProbeClassTransformer(manifest);
        this.targetClassNames = transformer.targetClasses().stream()
                .map(n -> n.replace('/', '.'))
                .collect(Collectors.toSet());
        LOGGER.info("JECh Probe FML 10 ClassProcessor ready (probeId={}, targetClasses={})",
                manifest.probeId, targetClassNames.size());
    }

    @Override
    public ProcessorName name() {
        return new ProcessorName("jech_probe", "coremod");
    }

    @Override
    public boolean handlesClass(SelectionContext context) {
        if (context.empty()) {
            return false;
        }
        return targetClassNames.contains(context.type().getClassName());
    }

    @Override
    public ComputeFlags processClass(TransformationContext context) {
        if (transformer.transform(context.node())) {
            context.audit("jech_probe", "applied");
            return ComputeFlags.COMPUTE_FRAMES;
        }
        return ComputeFlags.NO_REWRITE;
    }
}
