package me.towdium.jecharacters.probe.coremod;

import cpw.mods.modlauncher.api.ITransformer;
import cpw.mods.modlauncher.api.ITransformerVotingContext;
import cpw.mods.modlauncher.api.TargetType;
import cpw.mods.modlauncher.api.TransformerVoteResult;
import me.towdium.jecharacters.probe.asm.ProbeClassTransformer;
import me.towdium.jecharacters.probe.model.ProbeManifest;
import net.neoforged.fml.loading.FMLPaths;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.tree.ClassNode;

import java.util.Set;
import java.util.stream.Collectors;

public class ProbeWrapperTransformer implements ITransformer<ClassNode> {

    private final ProbeClassTransformer delegate;

    public ProbeWrapperTransformer() {
        ProbeManifest manifest = ProbeClassTransformer.loadManifest(
                ProbeWrapperTransformer.class.getClassLoader(),
                FMLPaths.CONFIGDIR.get()
        );
        this.delegate = new ProbeClassTransformer(manifest);
    }

    @Override
    public @NotNull ClassNode transform(ClassNode input, ITransformerVotingContext context) {
        delegate.transform(input);
        return input;
    }

    @Override
    public @NotNull TransformerVoteResult castVote(ITransformerVotingContext context) {
        return TransformerVoteResult.YES;
    }

    @Override
    public @NotNull Set<Target<ClassNode>> targets() {
        return delegate.targetClasses()
                .stream()
                .map(Target::targetClass)
                .collect(Collectors.toSet());
    }

    @Override
    public @NotNull TargetType<ClassNode> getTargetType() {
        return TargetType.CLASS;
    }
}
