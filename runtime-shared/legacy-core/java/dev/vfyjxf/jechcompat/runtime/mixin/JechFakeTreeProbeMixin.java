package dev.vfyjxf.jechcompat.runtime.mixin;

import dev.vfyjxf.jechcompat.runtime.probe.JechProbeRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Collection;
import java.util.Set;
import java.util.function.Consumer;

/** Optional L2 telemetry probe capturing FakeTree.getSearchResults (JEI 1.16.5-1.20.1). */
@Pseudo
@Mixin(targets = "me.towdium.jecharacters.utils.FakeTree", remap = false)
public abstract class JechFakeTreeProbeMixin {

    @Inject(method = "getSearchResults(Ljava/lang/String;Ljava/util/Set;)V", at = @At("RETURN"), require = 0)
    private void jechcompatProbeFakeTreeSet(String word, Set<?> results, CallbackInfo ci) {
        JechProbeRegistry.record(
                "FakeTree.getSearchResults",
                "q=" + word + " hits=" + (results != null ? results.size() : 0),
                results != null && !results.isEmpty()
        );
    }

    @Inject(method = "getSearchResults(Ljava/lang/String;Ljava/util/function/Consumer;)V", at = @At("RETURN"), require = 0)
    private void jechcompatProbeFakeTreeConsumer(String word, Consumer<Collection<?>> resultsConsumer, CallbackInfo ci) {
        JechProbeRegistry.record("FakeTree.getSearchResults", "q=" + word, true);
    }
}
