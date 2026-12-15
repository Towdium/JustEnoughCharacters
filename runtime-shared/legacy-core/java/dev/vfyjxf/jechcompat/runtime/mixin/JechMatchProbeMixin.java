package dev.vfyjxf.jechcompat.runtime.mixin;

import dev.vfyjxf.jechcompat.runtime.probe.JechProbeRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Optional L2 telemetry probe capturing Match.* invocations when JECh 5.0+ is loaded. */
@Pseudo
@Mixin(targets = "me.towdium.jecharacters.utils.Match", remap = false)
public abstract class JechMatchProbeMixin {

    @Inject(method = "contains(Ljava/lang/String;Ljava/lang/CharSequence;)Z", at = @At("RETURN"), require = 0)
    private static void jechcompatProbeContains(String s, CharSequence cs, CallbackInfoReturnable<Boolean> cir) {
        JechProbeRegistry.record("Match.contains", s + " ~ " + cs, Boolean.TRUE.equals(cir.getReturnValue()));
    }

    @Inject(method = "contains(Ljava/lang/CharSequence;Ljava/lang/CharSequence;)Z", at = @At("RETURN"), require = 0)
    private static void jechcompatProbeContainsCs(CharSequence a, CharSequence b, CallbackInfoReturnable<Boolean> cir) {
        JechProbeRegistry.record("Match.contains", a + " ~ " + b, Boolean.TRUE.equals(cir.getReturnValue()));
    }

    @Inject(method = "contains(Ljava/lang/CharSequence;Ljava/lang/CharSequence;Z)Z", at = @At("RETURN"), require = 0)
    private static void jechcompatProbeContainsIgnoreCase(CharSequence a, CharSequence b, boolean ignoreCase, CallbackInfoReturnable<Boolean> cir) {
        JechProbeRegistry.record("Match.contains", a + " ~ " + b, Boolean.TRUE.equals(cir.getReturnValue()));
    }

    @Inject(method = "containsDefault(Ljava/lang/CharSequence;Ljava/lang/CharSequence;ZILjava/lang/Object;)Z", at = @At("RETURN"), require = 0)
    private static void jechcompatProbeContainsDefault(CharSequence a, CharSequence b, boolean ignoreCase, int mask, Object marker, CallbackInfoReturnable<Boolean> cir) {
        JechProbeRegistry.record("Match.containsDefault", a + " ~ " + b, Boolean.TRUE.equals(cir.getReturnValue()));
    }

    @Inject(method = "equals(Ljava/lang/String;Ljava/lang/Object;)Z", at = @At("RETURN"), require = 0)
    private static void jechcompatProbeEquals(String s, Object o, CallbackInfoReturnable<Boolean> cir) {
        JechProbeRegistry.record("Match.equals", s + " == " + o, Boolean.TRUE.equals(cir.getReturnValue()));
    }

    @Inject(method = "startsWith(Ljava/lang/String;Ljava/lang/String;)Z", at = @At("RETURN"), require = 0)
    private static void jechcompatProbeStartsWith(String s, String prefix, CallbackInfoReturnable<Boolean> cir) {
        JechProbeRegistry.record("Match.startsWith", s + " ^ " + prefix, Boolean.TRUE.equals(cir.getReturnValue()));
    }

    @Inject(method = "startsWith(Ljava/lang/String;Ljava/lang/String;I)Z", at = @At("RETURN"), require = 0)
    private static void jechcompatProbeStartsWithOffset(String s, String prefix, int offset, CallbackInfoReturnable<Boolean> cir) {
        JechProbeRegistry.record("Match.startsWith", s + "[" + offset + "] ^ " + prefix, Boolean.TRUE.equals(cir.getReturnValue()));
    }

    @Inject(method = "matches(Ljava/lang/String;Ljava/lang/String;)Z", at = @At("RETURN"), require = 0)
    private static void jechcompatProbeMatches(String s1, String s2, CallbackInfoReturnable<Boolean> cir) {
        JechProbeRegistry.record("Match.matches", s1 + " =~ " + s2, Boolean.TRUE.equals(cir.getReturnValue()));
    }

    @Inject(method = "matcher(Ljava/util/regex/Pattern;Ljava/lang/CharSequence;)Ljava/util/regex/Matcher;", at = @At("RETURN"), require = 0)
    private static void jechcompatProbeMatcher(Pattern test, CharSequence name, CallbackInfoReturnable<Matcher> cir) {
        JechProbeRegistry.record("Match.matcher", name + " =~ /" + test + "/", cir.getReturnValue() != null);
    }

    @Inject(method = "searcher()Ldev/vfyjxf/phonin/search/TreeSearcher;", at = @At("RETURN"), require = 0)
    private static void jechcompatProbeSearcher(CallbackInfoReturnable<?> cir) {
        JechProbeRegistry.record("Match.searcher", "newTreeSearcher", cir.getReturnValue() != null);
    }
}
