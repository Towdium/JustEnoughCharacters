package dev.vfyjxf.jechcompat.runtime.mixin;

import dev.vfyjxf.jechcompat.runtime.probe.JechProbeRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collection;

/** Optional L2 telemetry probe capturing ShadowLuceneHooks analyzer and query bridging. */
@Pseudo
@Mixin(targets = "me.towdium.jecharacters.utils.ShadowLuceneHooks", remap = false)
public abstract class JechLuceneProbeMixin {

    @Inject(
            method = "wrapAnalyzer(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object;",
            at = @At("RETURN"),
            require = 0
    )
    private static void jechcompatProbeWrapAnalyzer(
            Object originalAnalyzer,
            String fieldName,
            String lucenePackage,
            String filterSpec,
            CallbackInfoReturnable<Object> cir
    ) {
        boolean replaced = cir.getReturnValue() != null && cir.getReturnValue() != originalAnalyzer;
        JechProbeRegistry.record(
                "ShadowLuceneHooks.wrapAnalyzer",
                lucenePackage + ":" + fieldName,
                replaced
        );
    }

    @Inject(
            method = "enhanceQuery(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/Object;Ljava/util/Collection;Ljava/lang/String;Ljava/lang/String;Z)Ljava/lang/Object;",
            at = @At("RETURN"),
            require = 0
    )
    private static void jechcompatProbeEnhanceQuery(
            Object originalQuery,
            String queryText,
            Object analyzerOrNull,
            Collection<?> languagesOrNull,
            String lucenePackage,
            String fieldsSpec,
            boolean allowPrefix,
            CallbackInfoReturnable<Object> cir
    ) {
        boolean enhanced = cir.getReturnValue() != null && cir.getReturnValue() != originalQuery;
        JechProbeRegistry.record(
                "ShadowLuceneHooks.enhanceQuery",
                lucenePackage + " q=" + queryText,
                enhanced
        );
    }
}
