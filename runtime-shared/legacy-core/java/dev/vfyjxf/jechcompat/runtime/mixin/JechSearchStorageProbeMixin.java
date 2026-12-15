package dev.vfyjxf.jechcompat.runtime.mixin;

import dev.vfyjxf.jechcompat.runtime.probe.JechProbeRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Consumer;

/** Optional L2 telemetry probe capturing JEI JechSearchStorage (1.19.2-1.20.1). */
@Pseudo
@Mixin(targets = "me.towdium.jecharacters.JechSearchStorage", remap = false)
public abstract class JechSearchStorageProbeMixin {

    @Inject(method = "getSearchResults(Ljava/lang/String;Ljava/util/function/Consumer;)V", at = @At("RETURN"), require = 0)
    private void jechcompatProbeSearchStorage(String word, Consumer<?> resultsConsumer, CallbackInfo ci) {
        JechProbeRegistry.record("JechSearchStorage.getSearchResults", "q=" + word, true);
    }
}
