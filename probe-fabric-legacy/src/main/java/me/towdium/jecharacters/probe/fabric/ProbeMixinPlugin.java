package me.towdium.jecharacters.probe.fabric;

import me.towdium.jecharacters.probe.asm.ProbeClassTransformer;
import me.towdium.jecharacters.probe.model.ProbeManifest;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;
import org.spongepowered.asm.mixin.transformer.ext.IExtensionRegistry;
import org.spongepowered.asm.transformers.TreeTransformer;

import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Set;

/**
 * Installs {@link ProbeClassTransformer} into Fabric Knot's {@code mixinTransformer} chain,
 * delegating cleanly so it coexists with JECh's own {@code JechMixinPlugin}.
 */
public class ProbeMixinPlugin implements IMixinConfigPlugin {

    private static final Logger LOGGER = LoggerFactory.getLogger(ProbeMixinPlugin.class);

    static {
        try {
            hook();
        } catch (Throwable t) {
            LOGGER.error("Failed to install JECh probe transformer hook on Fabric", t);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T extends TreeTransformer & IMixinTransformer> void hook() throws Exception {
        ClassLoader knotClassLoader = ProbeMixinPlugin.class.getClassLoader();
        Field knotClassDelegateField = knotClassLoader.getClass().getDeclaredField("delegate");
        knotClassDelegateField.setAccessible(true);
        Object knotClassDelegate = knotClassDelegateField.get(knotClassLoader);
        Field mixinTransformerField = knotClassDelegate.getClass().getDeclaredField("mixinTransformer");
        mixinTransformerField.setAccessible(true);

        ProbeManifest manifest = ProbeClassTransformer.loadManifest(
                ProbeMixinPlugin.class.getClassLoader(),
                FabricLoader.getInstance().getConfigDir()
        );
        ProbeClassTransformer transformer = new ProbeClassTransformer(manifest);
        T current = (T) mixinTransformerField.get(knotClassDelegate);
        mixinTransformerField.set(knotClassDelegate, new ProbeMixinTransformerHook<>(current, transformer));
    }

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    static class ProbeMixinTransformerHook<T extends TreeTransformer & IMixinTransformer>
            extends TreeTransformer implements IMixinTransformer {

        private final T delegate;
        private final ProbeClassTransformer transformer;
        private final ThreadLocal<Deque<String>> stack = ThreadLocal.withInitial(ArrayDeque::new);

        ProbeMixinTransformerHook(T delegate, ProbeClassTransformer transformer) {
            this.delegate = delegate;
            this.transformer = transformer;
        }

        @Override
        public byte[] transformClassBytes(String name, String transformedName, byte[] basicClass) {
            Deque<String> active = stack.get();
            if (basicClass == null || active.contains(name)) {
                return delegate.transformClassBytes(name, transformedName, basicClass);
            }
            active.push(name);
            try {
                basicClass = delegate.transformClassBytes(name, transformedName, basicClass);
                if (basicClass == null) return null;
                String internalName = name.replace('.', '/');
                if (!transformer.accept(internalName)) {
                    return basicClass;
                }
                ClassNode classNode = new ClassNode();
                ClassReader cr = new ClassReader(basicClass);
                cr.accept(classNode, 0);
                if (!transformer.transform(classNode)) {
                    return basicClass;
                }
                ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
                classNode.accept(cw);
                return cw.toByteArray();
            } finally {
                active.pop();
            }
        }

        @Override
        public boolean couldTransformClass(MixinEnvironment environment, String name) {
            return delegate.couldTransformClass(environment, name)
                    || (name != null && transformer.accept(name.replace('.', '/')));
        }

        @Override
        public void audit(MixinEnvironment environment) {
            delegate.audit(environment);
        }

        @Override
        public List<String> reload(String mixinClass, ClassNode classNode) {
            return delegate.reload(mixinClass, classNode);
        }

        @Override
        public boolean computeFramesForClass(MixinEnvironment environment, String name, ClassNode classNode) {
            return delegate.computeFramesForClass(environment, name, classNode);
        }

        @Override
        public byte[] transformClass(MixinEnvironment environment, String name, byte[] classBytes) {
            return delegate.transformClass(environment, name, classBytes);
        }

        @Override
        public boolean transformClass(MixinEnvironment environment, String name, ClassNode classNode) {
            return delegate.transformClass(environment, name, classNode);
        }

        @Override
        public byte[] generateClass(MixinEnvironment environment, String name) {
            return delegate.generateClass(environment, name);
        }

        @Override
        public boolean generateClass(MixinEnvironment environment, String name, ClassNode classNode) {
            return delegate.generateClass(environment, name, classNode);
        }

        @Override
        public IExtensionRegistry getExtensions() {
            return delegate.getExtensions();
        }

        @Override
        public String getName() {
            return delegate.getName();
        }

        @Override
        public boolean isDelegationExcluded() {
            return delegate.isDelegationExcluded();
        }
    }
}
