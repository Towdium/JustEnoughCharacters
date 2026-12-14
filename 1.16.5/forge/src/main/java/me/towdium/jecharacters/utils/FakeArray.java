package me.towdium.jecharacters.utils;

import me.towdium.jecharacters.JechConfig;
import me.towdium.jecharacters.JustEnoughCharacters;
import dev.vfyjxf.phonin.search.TreeSearcher;
import net.minecraft.client.util.SuffixArray;
import org.jetbrains.annotations.NotNull;

import java.util.List;

import static me.towdium.jecharacters.utils.Match.searcher;

// The Forge twin of 1.16.5/fabric/.../utils/FakeArray.java. The two exist because a
// Minecraft class name is not spelled the same in the two namespaces: the vanilla suffix
// array is net.minecraft.client.searchtree.SuffixArray to fabric-loom (official mappings)
// and net.minecraft.client.util.SuffixArray to ForgeGradle's 1.16.5 development namespace
// (MCP class names, which is also what the archive's own `suffixClassName` records). The
// class name itself — me.towdium.jecharacters.utils.FakeArray — is what the transformer
// injects, so it must stay the same on both platforms.
@SuppressWarnings("unused")
public class FakeArray<T> extends SuffixArray<T> {
    TreeSearcher<T> tree = searcher();

    @Override
    public void add(T v, String k) {
        if (JechConfig.enableVerbose)
            JustEnoughCharacters.logger.info("FakeArray:put(" + v + ',' + k + ')');
        tree.put(k, v);
    }

    @Override
    public void generate() {
    }

    @Override
    public @NotNull List<T> search(String k) {
        if (JechConfig.enableVerbose)
            JustEnoughCharacters.logger.info("FakeArray:search(" + k + ')');
        return tree.search(k);
    }

}
