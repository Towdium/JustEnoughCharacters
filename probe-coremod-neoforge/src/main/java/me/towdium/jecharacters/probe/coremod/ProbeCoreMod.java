package me.towdium.jecharacters.probe.coremod;

import com.google.auto.service.AutoService;
import cpw.mods.modlauncher.api.ITransformer;
import net.neoforged.neoforgespi.coremod.ICoreMod;

import java.util.Collections;

@AutoService(ICoreMod.class)
public class ProbeCoreMod implements ICoreMod {

    private final ProbeWrapperTransformer transformer = new ProbeWrapperTransformer();

    @Override
    public Iterable<? extends ITransformer<?>> getTransformers() {
        return Collections.singleton(transformer);
    }
}
