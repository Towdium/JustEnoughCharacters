package dev.vfyjxf.jechcompat.runtime.probe;

import dev.vfyjxf.jechcompat.api.report.CompatReport;
import dev.vfyjxf.jechcompat.api.spec.CompatSuiteSpec;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Performs L1 verification confirming JECh transforms and target classes are active (Java 8 compatible). */
public final class TransformAuditor {

    private TransformAuditor() {}

    public static List<CompatReport.TransformAuditRecord> audit(CompatSuiteSpec.AuditSpec auditSpec) {
        List<CompatReport.TransformAuditRecord> results = new ArrayList<CompatReport.TransformAuditRecord>();
        if (auditSpec == null || auditSpec.expectTransforms == null) {
            return results;
        }
        Map<?, ?> luceneBridges = inspectShadowLuceneBridges();
        List<JechProbeRegistry.HookEvent> sessionEvents = JechProbeRegistry.eventsInWindow("session");

        for (CompatSuiteSpec.TransformExpectation exp : auditSpec.expectTransforms) {
            CompatReport.TransformAuditRecord rec = new CompatReport.TransformAuditRecord();
            rec.transformer = exp.transformer;
            rec.target = exp.targetClass != null ? exp.targetClass : exp.targetClassPrefix;

            int matched = 0;
            StringBuilder detail = new StringBuilder();

            if ("ShadowLuceneTransformer".equalsIgnoreCase(exp.transformer)) {
                for (Object key : luceneBridges.keySet()) {
                    String s = String.valueOf(key);
                    if (exp.targetClassPrefix == null || s.contains(exp.targetClassPrefix) || !luceneBridges.isEmpty()) {
                        matched++;
                    }
                }
                for (JechProbeRegistry.HookEvent e : sessionEvents) {
                    if (e.hookName().startsWith("ShadowLuceneHooks.")) {
                        matched++;
                    }
                }
                detail.append("bridges=").append(luceneBridges.size())
                        .append(", sessionLuceneEvents=").append(matched);
            } else {
                if (exp.targetClass != null && !exp.targetClass.trim().isEmpty()) {
                    try {
                        Class.forName(exp.targetClass, false, TransformAuditor.class.getClassLoader());
                        matched++;
                        detail.append("classLoaded=").append(exp.targetClass);
                    } catch (ClassNotFoundException e) {
                        detail.append("classNotFound=").append(exp.targetClass);
                    }
                }
                int callerHits = JechProbeRegistry.countMatching("session", Collections.<String>emptyList(), exp.targetClassPrefix);
                matched += callerHits;
                if (detail.length() > 0) detail.append(", ");
                detail.append("sessionHookHits=").append(callerHits);
            }

            rec.matchedCount = matched;
            rec.passed = matched >= Math.max(1, exp.minCount);
            rec.detail = detail.toString();
            results.add(rec);
        }
        return results;
    }

    private static Map<?, ?> inspectShadowLuceneBridges() {
        try {
            Class<?> cls = Class.forName("me.towdium.jecharacters.utils.ShadowLuceneHooks");
            Field f = cls.getDeclaredField("BRIDGES");
            f.setAccessible(true);
            Object val = f.get(null);
            if (val instanceof Map) {
                return (Map<?, ?>) val;
            }
        } catch (Throwable ignored) {
        }
        return Collections.emptyMap();
    }
}
