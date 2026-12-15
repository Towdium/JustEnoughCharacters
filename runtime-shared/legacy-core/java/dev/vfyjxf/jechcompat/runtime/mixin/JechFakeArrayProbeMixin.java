package dev.vfyjxf.jechcompat.runtime.mixin;

import dev.vfyjxf.jechcompat.runtime.probe.JechProbeRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** Optional L2 telemetry probe capturing FakeArray.search across Mojang, Intermediary, and SRG (1.16.5-1.20.1). */
@Pseudo
@Mixin(targets = "me.towdium.jecharacters.utils.FakeArray", remap = false)
public abstract class JechFakeArrayProbeMixin {

    @Inject(
            method = {
                    "search(Ljava/lang/String;)Ljava/util/List;",
                    "method_4804(Ljava/lang/String;)Ljava/util/List;",
                    "m_119973_(Ljava/lang/String;)Ljava/util/List;",
                    "func_194055_a(Ljava/lang/String;)Ljava/util/List;"
            },
            at = @At("RETURN"),
            require = 0
    )
    private void jechcompatProbeFakeArraySearch(String query, CallbackInfoReturnable<List<?>> cir) {
        List<?> result = cir.getReturnValue();
        JechProbeRegistry.record(
                "FakeArray.search",
                "q=" + query + " hits=" + (result != null ? result.size() : 0),
                result != null && !result.isEmpty()
        );
    }
}
