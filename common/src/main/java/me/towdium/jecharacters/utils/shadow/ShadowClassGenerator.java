package me.towdium.jecharacters.utils.shadow;

import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * ASM-based runtime class generator for mods that shade/relocate third-party libraries into
 * private packages (for example, AE2/GuideME relocating {@code org.apache.lucene} to {@code
 * guideme.internal.shaded.lucene}).
 *
 * <p>Supports two complementary workflows inside a single isolated child {@link ClassLoader}:
 *
 * <ol>
 *   <li><b>Template remapping</b>: read compiled template {@code .class} files written against the
 *       standard upstream package and remap them via {@link ShadowClassRemapper} to the target
 *       mod's shadowed package.
 *   <li><b>Dynamic ASM emission</b>: emit custom adapter/subclass bytecode directly via an ASM
 *       {@link ClassVisitor}, optionally remapped through the same package prefix table.
 * </ol>
 *
 * <p>Generated classes delegate shadowed library lookups to {@code hostClassLoader} and JECh /
 * PhonIn lookups to JECh's classloader, so every generated instance is a genuine subclass of the
 * host mod's shadowed types with zero per-call reflection overhead.
 */
public final class ShadowClassGenerator {

    private static final ConcurrentHashMap<CacheKey, GeneratedBundle> CACHE =
            new ConcurrentHashMap<>();

    private ShadowClassGenerator() {}

    public static Builder builder(ClassLoader hostClassLoader) {
        return new Builder(hostClassLoader);
    }

    /**
     * Obtain or generate and cache a {@link GeneratedBundle} keyed by {@code (cacheId,
     * hostClassLoader)}.
     */
    public static GeneratedBundle getOrCreate(
            String cacheId, ClassLoader hostClassLoader, Supplier<GeneratedBundle> factory) {
        Objects.requireNonNull(cacheId, "cacheId");
        Objects.requireNonNull(hostClassLoader, "hostClassLoader");
        Objects.requireNonNull(factory, "factory");
        return CACHE.computeIfAbsent(new CacheKey(cacheId, hostClassLoader), k -> factory.get());
    }

    public static final class Builder {
        private final ClassLoader hostClassLoader;
        private ClassLoader bridgeDelegateLoader = ShadowClassGenerator.class.getClassLoader();
        private final Map<String, String> packageMappings = new LinkedHashMap<>();
        private final Set<String> delegatePrefixes = new LinkedHashSet<>();
        private final List<TemplateSpec> templates = new ArrayList<>();
        private final List<EmittedSpec> emitted = new ArrayList<>();

        private Builder(ClassLoader hostClassLoader) {
            this.hostClassLoader = Objects.requireNonNull(hostClassLoader, "hostClassLoader");
            this.delegatePrefixes.add("me.towdium.jecharacters.");
            this.delegatePrefixes.add("dev.vfyjxf.phonin.");
        }

        /**
         * Override the classloader used for delegated prefixes (defaults to JECh's classloader).
         */
        public Builder bridgeDelegateLoader(ClassLoader loader) {
            this.bridgeDelegateLoader = Objects.requireNonNull(loader, "loader");
            return this;
        }

        /**
         * Map a dot- or slash-separated package prefix to a shadowed package prefix.
         *
         * <p>Example: {@code remapPackage("org.apache.lucene", "guideme.internal.shaded.lucene")}
         */
        public Builder remapPackage(String fromPackage, String toPackage) {
            String from = ensureTrailingSlash(fromPackage.trim().replace('.', '/'));
            String to = ensureTrailingSlash(toPackage.trim().replace('.', '/'));
            packageMappings.put(from, to);
            return this;
        }

        /**
         * Map an exact class binary or internal name to another class name.
         */
        public Builder remapClass(String fromClass, String toClass) {
            String from = fromClass.trim().replace('.', '/');
            String to = toClass.trim().replace('.', '/');
            packageMappings.put(from, to);
            return this;
        }

        /**
         * Add a package prefix (dot-separated, e.g. {@code "dev.vfyjxf.phonin."}) that should be
         * resolved from {@link #bridgeDelegateLoader} rather than {@code hostClassLoader}.
         */
        public Builder delegatePrefix(String packagePrefixDot) {
            String clean = Objects.requireNonNull(packagePrefixDot, "packagePrefixDot").trim();
            if (!clean.endsWith(".")) {
                clean = clean + ".";
            }
            delegatePrefixes.add(clean);
            return this;
        }

        /**
         * Add a compiled template class to be read from {@code sourceClassLoader} and remapped.
         *
         * @param sourceClassLoader classloader containing the template {@code .class} resource
         * @param templateBinaryName binary name of the template class (e.g. {@code
         *     "dev.vfyjxf.phonin.lucene.PhonInAnalyzer"})
         */
        public Builder addTemplateClass(ClassLoader sourceClassLoader, String templateBinaryName) {
            Objects.requireNonNull(sourceClassLoader, "sourceClassLoader");
            Objects.requireNonNull(templateBinaryName, "templateBinaryName");
            templates.add(new TemplateSpec(sourceClassLoader, templateBinaryName, null));
            return this;
        }

        /**
         * Add multiple compiled template classes from {@code sourceClassLoader}.
         */
        public Builder addTemplateClasses(
                ClassLoader sourceClassLoader, String templatePackage, String... simpleNames) {
            String base = stripTrailingDot(templatePackage.trim());
            for (String simpleName : simpleNames) {
                addTemplateClass(sourceClassLoader, base + "." + simpleName);
            }
            return this;
        }

        /**
         * Add raw template class bytecode to be remapped and defined.
         */
        public Builder addTemplateClassBytes(String templateBinaryName, byte[] bytecode) {
            Objects.requireNonNull(templateBinaryName, "templateBinaryName");
            Objects.requireNonNull(bytecode, "bytecode");
            templates.add(new TemplateSpec(null, templateBinaryName, bytecode.clone()));
            return this;
        }

        /**
         * Dynamically emit a class via ASM {@link ClassVisitor}. The emitted bytecode is
         * automatically passed through {@link ShadowClassRemapper} using the configured package
         * mappings.
         *
         * @param targetBinaryName binary name of the class after remapping (e.g. {@code
         *     "me.towdium.jecharacters.generated.shadow.MyAdapter"})
         * @param writerFlags {@link ClassWriter} flags (e.g. {@link ClassWriter#COMPUTE_FRAMES} |
         *     {@link ClassWriter#COMPUTE_MAXS}, or {@code 0})
         * @param emitter callback receiving the {@link ClassVisitor} to emit class bytecode into
         */
        public Builder generateClass(
                String targetBinaryName, int writerFlags, Consumer<ClassVisitor> emitter) {
            Objects.requireNonNull(targetBinaryName, "targetBinaryName");
            Objects.requireNonNull(emitter, "emitter");
            emitted.add(new EmittedSpec(targetBinaryName, writerFlags, emitter));
            return this;
        }

        public GeneratedBundle build() {
            Map<String, String> normalizedMappings =
                    ShadowClassRemapper.normalizeMappings(packageMappings);
            Map<String, byte[]> definedBytecode = new LinkedHashMap<>();

            for (TemplateSpec spec : templates) {
                byte[] original =
                        spec.rawBytes != null
                                ? spec.rawBytes
                                : readClassBytes(spec.sourceLoader, spec.binaryName);
                byte[] remapped = ShadowClassRemapper.remap(original, normalizedMappings);
                String mappedInternal =
                        ShadowClassRemapper.mapInternalName(
                                spec.binaryName.replace('.', '/'), normalizedMappings);
                definedBytecode.put(mappedInternal.replace('/', '.'), remapped);
            }

            for (EmittedSpec spec : emitted) {
                ClassWriter writer =
                        new ShadowClassWriter(spec.writerFlags, hostClassLoader, bridgeDelegateLoader);
                ClassVisitor visitor =
                        normalizedMappings.isEmpty()
                                ? writer
                                : ShadowClassRemapper.wrap(writer, normalizedMappings);
                spec.emitter.accept(visitor);
                String mappedInternal =
                        ShadowClassRemapper.mapInternalName(
                                spec.binaryName.replace('.', '/'), normalizedMappings);
                definedBytecode.put(mappedInternal.replace('/', '.'), writer.toByteArray());
            }

            ShadowBridgeClassLoader loader =
                    new ShadowBridgeClassLoader(
                            hostClassLoader,
                            bridgeDelegateLoader,
                            new ArrayList<>(delegatePrefixes),
                            definedBytecode);
            return new GeneratedBundle(loader, Collections.unmodifiableMap(definedBytecode));
        }
    }

    /**
     * An isolated, cached bundle of ASM-generated / remapped classes bound to a specific host mod
     * {@link ClassLoader}.
     */
    public static final class GeneratedBundle {
        private final ClassLoader classLoader;
        private final Map<String, byte[]> bytecodeByName;

        GeneratedBundle(ClassLoader classLoader, Map<String, byte[]> bytecodeByName) {
            this.classLoader = classLoader;
            this.bytecodeByName = bytecodeByName;
        }

        public ClassLoader classLoader() {
            return classLoader;
        }

        public Set<String> generatedClassNames() {
            return bytecodeByName.keySet();
        }

        public byte[] bytecode(String binaryName) {
            byte[] bytes = bytecodeByName.get(binaryName);
            return bytes == null ? null : bytes.clone();
        }

        public Class<?> loadClass(String binaryName) {
            try {
                return classLoader.loadClass(binaryName);
            } catch (ClassNotFoundException e) {
                throw new IllegalStateException("Failed to load generated shadow class: " + binaryName, e);
            }
        }
    }

    private static byte[] readClassBytes(ClassLoader loader, String binaryName) {
        String resource = binaryName.replace('.', '/') + ".class";
        byte[] bytes = tryReadResource(loader, resource);
        if (bytes != null) {
            return bytes;
        }
        bytes = tryReadResource(ShadowClassGenerator.class.getClassLoader(), resource);
        if (bytes != null) {
            return bytes;
        }
        bytes = tryReadResource(Thread.currentThread().getContextClassLoader(), resource);
        if (bytes != null) {
            return bytes;
        }
        bytes = tryReadFromModuleLayer(binaryName, resource);
        if (bytes != null) {
            return bytes;
        }
        throw new IllegalStateException("Missing template class resource: " + resource);
    }

    private static byte[] tryReadResource(ClassLoader loader, String resource) {
        if (loader == null) {
            return null;
        }
        try (InputStream in = loader.getResourceAsStream(resource)) {
            return in == null ? null : in.readAllBytes();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read template class resource: " + resource, e);
        }
    }

    private static byte[] tryReadFromModuleLayer(String binaryName, String resource) {
        ModuleLayer layer = ShadowClassGenerator.class.getModule().getLayer();
        if (layer == null) {
            return null;
        }
        int lastDot = binaryName.lastIndexOf('.');
        String pkg = lastDot > 0 ? binaryName.substring(0, lastDot) : "";
        for (Module module : layer.modules()) {
            if (!pkg.isEmpty() && !module.getPackages().contains(pkg)) {
                continue;
            }
            try (InputStream in = module.getResourceAsStream(resource)) {
                if (in != null) {
                    return in.readAllBytes();
                }
            } catch (IOException e) {
                throw new IllegalStateException(
                        "Failed to read template class resource from module "
                                + module.getName()
                                + ": "
                                + resource,
                        e);
            }
        }
        return null;
    }

    private static String ensureTrailingSlash(String s) {
        return s.endsWith("/") ? s : s + "/";
    }

    private static String stripTrailingDot(String s) {
        while (s.endsWith(".")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    private record TemplateSpec(ClassLoader sourceLoader, String binaryName, byte[] rawBytes) {}

    private record EmittedSpec(String binaryName, int writerFlags, Consumer<ClassVisitor> emitter) {}

    private static final class ShadowBridgeClassLoader extends ClassLoader {
        private final ClassLoader delegateLoader;
        private final List<String> delegatePrefixes;
        private final Map<String, byte[]> generatedClasses;

        ShadowBridgeClassLoader(
                ClassLoader hostClassLoader,
                ClassLoader delegateLoader,
                List<String> delegatePrefixes,
                Map<String, byte[]> generatedClasses) {
            super(hostClassLoader);
            this.delegateLoader = delegateLoader;
            this.delegatePrefixes = delegatePrefixes;
            this.generatedClasses = generatedClasses;
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            synchronized (getClassLoadingLock(name)) {
                Class<?> loaded = findLoadedClass(name);
                if (loaded != null) {
                    if (resolve) {
                        resolveClass(loaded);
                    }
                    return loaded;
                }
                if (generatedClasses.containsKey(name)) {
                    byte[] bytes = generatedClasses.get(name);
                    Class<?> defined = defineClass(name, bytes, 0, bytes.length);
                    if (resolve) {
                        resolveClass(defined);
                    }
                    return defined;
                }
                return super.loadClass(name, resolve);
            }
        }

        @Override
        protected Class<?> findClass(String name) throws ClassNotFoundException {
            byte[] bytes = generatedClasses.get(name);
            if (bytes != null) {
                return defineClass(name, bytes, 0, bytes.length);
            }
            for (String prefix : delegatePrefixes) {
                if (name.startsWith(prefix)) {
                    return delegateLoader.loadClass(name);
                }
            }
            throw new ClassNotFoundException(name);
        }
    }

    /**
     * {@link ClassWriter} subclass that resolves common superclasses from both the host mod
     * classloader and JECh's delegate classloader when {@code COMPUTE_FRAMES} is requested.
     */
    private static final class ShadowClassWriter extends ClassWriter {
        private final ClassLoader hostLoader;
        private final ClassLoader delegateLoader;

        ShadowClassWriter(int flags, ClassLoader hostLoader, ClassLoader delegateLoader) {
            super(flags);
            this.hostLoader = hostLoader;
            this.delegateLoader = delegateLoader;
        }

        @Override
        protected String getCommonSuperClass(String type1, String type2) {
            Class<?> c1 = loadQuietly(type1);
            Class<?> c2 = loadQuietly(type2);
            if (c1 == null || c2 == null) {
                return "java/lang/Object";
            }
            if (c1.isAssignableFrom(c2)) {
                return type1;
            }
            if (c2.isAssignableFrom(c1)) {
                return type2;
            }
            if (c1.isInterface() || c2.isInterface()) {
                return "java/lang/Object";
            }
            do {
                c1 = c1.getSuperclass();
            } while (c1 != null && !c1.isAssignableFrom(c2));
            return c1 == null ? "java/lang/Object" : c1.getName().replace('.', '/');
        }

        private Class<?> loadQuietly(String internalName) {
            String binary = internalName.replace('/', '.');
            try {
                return Class.forName(binary, false, hostLoader);
            } catch (ClassNotFoundException ignored) {
                try {
                    return Class.forName(binary, false, delegateLoader);
                } catch (ClassNotFoundException ignored2) {
                    return null;
                }
            }
        }
    }

    private static final class CacheKey {
        final String id;
        final ClassLoader hostClassLoader;

        CacheKey(String id, ClassLoader hostClassLoader) {
            this.id = id;
            this.hostClassLoader = hostClassLoader;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof CacheKey that)) return false;
            return id.equals(that.id) && hostClassLoader == that.hostClassLoader;
        }

        @Override
        public int hashCode() {
            return 31 * id.hashCode() + System.identityHashCode(hostClassLoader);
        }
    }
}
