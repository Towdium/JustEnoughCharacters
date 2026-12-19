package me.towdium.jecharacters.probe.mc;

import me.towdium.jecharacters.probe.runtime.ProbeRuntime;
import me.towdium.jecharacters.probe.runtime.ProbeRuntimeEngine;
import net.minecraft.client.Minecraft;
import net.minecraft.client.searchtree.SuffixArray;
import org.jetbrains.annotations.NotNull;

import java.lang.reflect.Method;
import java.util.List;

/**
 * Instrumented drop-in replacement for Minecraft's {@link SuffixArray} constructed by
 * {@code ProbeClassTransformer} for {@code suffix} candidates.
 *
 * <p>Uses reflection to construct JECh's {@code TreeSearcher} so it never depends on direct JPMS
 * linkage to {@code PinIn}.
 */
public class ProbedSuffixArray<T> extends SuffixArray<T> {

    private final int probeId;
    private final Object tree;
    private final Method putMethod;
    private final Method searchMethod;
    private volatile String sampleCjkKey = "";

    public ProbedSuffixArray(int probeId) {
        this.probeId = probeId;
        Object searcher = null;
        Method put = null;
        Method search = null;
        try {
            ClassLoader cl = Minecraft.class.getClassLoader();
            Class<?> matchCls = Class.forName("me.towdium.jecharacters.utils.Match", true, cl);
            Method searcherFactory = matchCls.getMethod("searcher");
            searcher = searcherFactory.invoke(null);
            if (searcher != null) {
                put = searcher.getClass().getMethod("put", String.class, Object.class);
                search = searcher.getClass().getMethod("search", String.class);
            }
        } catch (Throwable ignored) {
        }
        this.tree = searcher;
        this.putMethod = put;
        this.searchMethod = search;
    }

    @Override
    public void add(@NotNull T value, @NotNull String key) {
        super.add(value, key);
        if (tree != null && putMethod != null) {
            try {
                putMethod.invoke(tree, key, value);
            } catch (Throwable ignored) {
            }
        }
        if (sampleCjkKey.isEmpty() && ProbeRuntimeEngine.containsCjk(key)) {
            sampleCjkKey = key;
        }
    }

    @Override
    public void generate() {
        super.generate();
    }

    @Override
    @SuppressWarnings("unchecked")
    public @NotNull List<T> search(String query) {
        List<T> vanilla = super.search(query);
        List<T> jech = vanilla;
        if (tree != null && searchMethod != null && query != null) {
            try {
                Object res = searchMethod.invoke(tree, query);
                if (res instanceof List<?> list) {
                    jech = (List<T>) list;
                }
            } catch (Throwable ignored) {
            }
        }
        ProbeRuntimeEngine engine = ProbeRuntime.getEngine();
        engine.recordSuffixSearch(probeId, query, vanilla.size(), jech.size(), sampleCjkKey);
        return engine.shouldReturnJech(probeId) ? jech : vanilla;
    }
}
