package dev.vfyjxf.jechcompat.runtime.mixin;

import dev.vfyjxf.jechcompat.runtime.probe.JechProbeRegistry;
import me.towdium.jecharacters.JechSearchStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Collection;
import java.util.function.Consumer;

/** Optional L2 telemetry probe capturing JechSearchStorage.getSearchResults (JEI search storage). */
@Mixin(value = JechSearchStorage.class, remap = false)
public abstract class JechSearchStorageProbeMixin {

    @Inject(
            method = "getSearchResults(Ljava/lang/String;Ljava/util/function/Consumer;)V",
            at = @At("HEAD"),
            require = 0
    )
    private void jechcompatProbeSearchStorage(String token, Consumer<Collection<?>> consumer, CallbackInfo ci) {
        JechProbeRegistry.record("JechSearchStorage.getSearchResults", "token=" + token, true);
    }
}
