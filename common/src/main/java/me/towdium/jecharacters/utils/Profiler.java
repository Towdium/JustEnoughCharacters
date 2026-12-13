package me.towdium.jecharacters.utils;

import com.google.gson.GsonBuilder;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * Author: Towdium
 * Date:   14/06/17
 */
public class Profiler {

    protected static Logger LOGGER = LogManager.getLogger();

    protected static final List<Analyzer> ANALYZERS = new ArrayList<>(Arrays.asList(
            new Analyzer.Invoke(
                    Type.CONTAINS, false, "java/lang/String", "contains",
                    "(Ljava/lang/CharSequence;)Z"
            ),
            new Analyzer.Invoke(
                    Type.CONTAINS, true, "kotlin/text/StringsKt", "contains",
                    "(Ljava/lang/CharSequence;Ljava/lang/CharSequence;Z)Z"
            ),
            new Analyzer.Invoke(
                    Type.CONTAINS, true, "kotlin/text/StringsKt", "contains",
                    "(Ljava/lang/CharSequence;Ljava/lang/CharSequence)Z"
            ),
            new Analyzer.Invoke(
                    Type.CONTAINS, true, "kotlin/text/StringsKt", "contains$default",
                    "(Ljava/lang/CharSequence;Ljava/lang/CharSequence;ZILjava/lang/Object;)Z"
            ),
            new Analyzer.Invoke(
                    Type.CONTAINS, true,
                    "org/apache/commons/lang3/StringUtils", "containsIgnoreCase",
                    "(Ljava/lang/CharSequence;Ljava/lang/CharSequence;)Z"
            ),
            new Analyzer.Invoke(
                    Type.EQUALS, false, "java/lang/String", "equals",
                    "(Ljava/lang/Object;)Z"
            ),
            new Analyzer.Invoke(
                    Type.REGEXP, false, "java/lang/String", "matches",
                    "(Ljava/lang/String;)Z"
            ),
            new Analyzer.Invoke(
                    Type.REGEXP, false, "java/util/regex/Pattern", "matcher",
                    "(Ljava/lang/CharSequence;)Ljava/util/regex/Matcher;"
            ),
            new Analyzer.Invoke(
                    Type.STARTS_WITH, false,
                    "java/lang/String", "startsWith",
                    "(Ljava/lang/String;)Z"
            ),
            new Analyzer.Invoke(
                    Type.STARTS_WITH, false,
                    "java/lang/String", "startsWith",
                    "(Ljava/lang/String;I)Z"
            )
    ));

    private static final Map<Platform, String> infoFiles = new HashMap<>();

    static {
        infoFiles.put(Platform.FABRIC, "fabric.mod.json");
        infoFiles.put(Platform.NEOFORGE, "META-INF/neoforge.mods.toml");
    }

    @Nullable
    private static Profiler instance;

    private final InfoReader infoReader;

    @NotNull
    public static Profiler getInstance() {
        if (instance == null)
            throw new IllegalStateException("Profiler has not been initialized.");
        return instance;
    }

    public static Profiler init(String suffixArray) {
        if (instance == null) instance = new Profiler(suffixArray);
        return instance;
    }

    private Profiler(String suffixArray) {
        ANALYZERS.add(new Analyzer.Construct(Type.SUFFIX, suffixArray.replace('.', '/')));
        infoReader = ServiceLoader.load(InfoReader.class).findFirst().orElseThrow();
        instance = this;
    }

    public static String runAsJson() {
        return instance == null ? "" :
                new GsonBuilder()
                        .setPrettyPrinting()
                        .create()
                        .toJson(instance.run());
    }

    public Report run() {
        File modDirectory = new File("mods");
        Report r = new Report();
        r.jars = scanDirectory(modDirectory);
        return r;
    }

    private ArrayList<JarContainer> scanDirectory(File f) {
        File[] files = f.listFiles();
        ArrayList<JarContainer> jcs = new ArrayList<>();
        Consumer<JarContainer> callback = jcs::add;
        if (files != null) {
            for (File file : files) {
                if (file.isFile() && file.getName().endsWith(".jar")) {
                    try (ZipFile mod = new ZipFile(file)) {
                        scanJar(mod, callback);
                    } catch (IOException e) {
                        LOGGER.info("Fail to read jar file {}, skip.", file.getName());
                    }
                } else if (file.isDirectory()) {
                    jcs.addAll(scanDirectory(file));
                }
            }
        }
        return jcs;
    }

    private void scanJar(ZipFile f, Consumer<JarContainer> cbkJar) {
        EnumMap<Type, Set<String>> methods = new EnumMap<>(Type.class);
        for (Type t : Type.values()) methods.put(t, new TreeSet<>());
        Map<String, LuceneAccumulator> lucene = new TreeMap<>();

        JarContainer ret = new JarContainer();
        f.stream().forEach(entry -> {
            try (InputStream is = f.getInputStream(entry)) {
                if (infoReader != null && entry.getName().equals(infoFiles.get(infoReader.getPlatform())))
                    ret.mods = infoReader.readInfo(is);
                else if (entry.getName().endsWith(".class")) {
                    long size = entry.getSize() + 4;
                    if (size > Integer.MAX_VALUE) {
                        LOGGER.info("Class file {} in jar file {} is too large, skip.", entry.getName(), f.getName());
                    } else scanClass(is, methods, lucene);
                } else if (entry.getName().endsWith(".jar")) {
                    scanJarInJar(is, methods, lucene);
                }
            } catch (IOException e) {
                LOGGER.info("Fail to read file {} in jar file {}, skip.", entry.getName(), f.getName());
            }
        });

        List<LuceneEntry> luceneEntries = buildLuceneEntries(lucene);
        if (methods.values().stream().anyMatch(i -> !i.isEmpty()) || !luceneEntries.isEmpty()) {
            ret.contains = new ArrayList<>(methods.get(Type.CONTAINS));
            ret.regExp = new ArrayList<>(methods.get(Type.REGEXP));
            ret.suffix = new ArrayList<>(methods.get(Type.SUFFIX));
            ret.equals = new ArrayList<>(methods.get(Type.EQUALS));
            ret.startsWith = new ArrayList<>(methods.get(Type.STARTS_WITH));
            if (!luceneEntries.isEmpty()) {
                ret.lucene = luceneEntries;
            }
            cbkJar.accept(ret);
        }
    }

    /** Scans a single jar file for Lucene analyzer and query locators. */
    public static List<LuceneEntry> scanLuceneInJar(ZipFile f) {
        Map<String, LuceneAccumulator> lucene = new TreeMap<>();
        f.stream().forEach(entry -> {
            try (InputStream is = f.getInputStream(entry)) {
                if (entry.getName().endsWith(".class")) {
                    long size = entry.getSize() + 4;
                    if (size <= Integer.MAX_VALUE) {
                        scanLuceneClassStream(is, lucene);
                    }
                } else if (entry.getName().endsWith(".jar")) {
                    scanLuceneJarInJar(is, lucene);
                }
            } catch (IOException e) {
                LOGGER.info("Fail to read file {} in jar file {}, skip.", entry.getName(), f.getName());
            }
        });
        return buildLuceneEntries(lucene);
    }

    /** Scans a single ASM ClassNode for Lucene analyzer and query locators. */
    public static List<LuceneEntry> scanLuceneInClass(ClassNode classNode) {
        Map<String, LuceneAccumulator> lucene = new TreeMap<>();
        scanLuceneClass(classNode, lucene);
        return buildLuceneEntries(lucene);
    }

    private static void scanLuceneClassStream(InputStream is, Map<String, LuceneAccumulator> lucene)
            throws IOException {
        ClassNode classNode = new ClassNode();
        ClassReader classReader = new ClassReader(is);
        try {
            classReader.accept(classNode, 0);
        } catch (Exception e) {
            if (classNode.name == null) throw new IOException(e);
        }
        scanLuceneClass(classNode, lucene);
    }

    private static void scanLuceneJarInJar(InputStream is, Map<String, LuceneAccumulator> lucene)
            throws IOException {
        ZipInputStream stream = new ZipInputStream(is);
        ZipEntry entry;
        while ((entry = stream.getNextEntry()) != null) {
            if (entry.getName().endsWith(".class")) {
                scanLuceneClassStream(stream, lucene);
            } else if (entry.getName().endsWith(".jar")) {
                scanLuceneJarInJar(new ZipInputStream(stream), lucene);
            }
        }
    }

    private void scanClass(
            InputStream is,
            EnumMap<Type, Set<String>> methods,
            Map<String, LuceneAccumulator> lucene)
            throws IOException {
        ClassNode classNode = new ClassNode();
        ClassReader classReader = new ClassReader(is);
        try {
            classReader.accept(classNode, 0);
        } catch (Exception e) {
            if (classNode.name != null) {
                LOGGER.info("File decoding of class {} failed. Try to continue.", classNode.name);
            } else throw new IOException(e);
        }
        classNode.methods.forEach(methodNode -> {
            for (AbstractInsnNode node : methodNode.instructions) {
                ANALYZERS.forEach(i -> i.analyze(node, classNode, methodNode, methods));
            }
        });
        scanLuceneClass(classNode, lucene);
    }

    private void scanJarInJar(
            InputStream is,
            EnumMap<Type, Set<String>> methods,
            Map<String, LuceneAccumulator> lucene)
            throws IOException {
        ZipInputStream stream = new ZipInputStream(is);
        ZipEntry entry;
        while ((entry = stream.getNextEntry()) != null) {
            if (entry.getName().endsWith(".class")) {
                scanClass(stream, methods, lucene);
            } else if (entry.getName().endsWith(".jar")) {
                scanJarInJar(new ZipInputStream(stream), methods, lucene);
            }
        }
    }

    private static void scanLuceneClass(ClassNode classNode, Map<String, LuceneAccumulator> lucene) {
        if (classNode.name == null) return;
        String classDot = classNode.name.replace('/', '.');

        Map<String, List<FieldNode>> staticAnalyzerFields = new HashMap<>();
        if (classNode.fields != null) {
            for (FieldNode field : classNode.fields) {
                if ((field.access & Opcodes.ACC_STATIC) == 0) continue;
                org.objectweb.asm.Type fieldType = org.objectweb.asm.Type.getType(field.desc);
                if (fieldType.getSort() != org.objectweb.asm.Type.OBJECT) continue;
                String pkg = extractLuceneAnalyzerPackage(fieldType.getInternalName());
                if (pkg != null && !isLuceneInternalClass(classNode.name, pkg)) {
                    staticAnalyzerFields.computeIfAbsent(pkg, k -> new ArrayList<>()).add(field);
                }
            }
        }

        for (MethodNode methodNode : classNode.methods) {
            if ((methodNode.access & (Opcodes.ACC_SYNTHETIC | Opcodes.ACC_BRIDGE)) != 0) continue;
            String locator = classDot + ":" + methodNode.name + methodNode.desc;
            org.objectweb.asm.Type returnType = org.objectweb.asm.Type.getReturnType(methodNode.desc);

            if (returnType.getSort() == org.objectweb.asm.Type.OBJECT) {
                String retInternal = returnType.getInternalName();
                String analyzerPkg = extractLuceneAnalyzerPackage(retInternal);
                if (analyzerPkg != null && !isLuceneInternalClass(classNode.name, analyzerPkg)) {
                    lucene.computeIfAbsent(analyzerPkg, LuceneAccumulator::new)
                            .analyzers
                            .add(new LuceneAnalyzerCandidate("wrapReturn", locator, null, null, null));
                }
                String queryPkg = extractLuceneQueryPackage(retInternal);
                if (queryPkg != null && !isLuceneInternalClass(classNode.name, queryPkg)) {
                    lucene.computeIfAbsent(queryPkg, LuceneAccumulator::new)
                            .queries
                            .add(new LuceneQueryCandidate("wrapReturn", locator, null, null, null));
                }
            }

            boolean isClinit = "<clinit>".equals(methodNode.name);
            Set<String> triggeredStaticFieldPkgs = null;
            for (AbstractInsnNode insn : methodNode.instructions) {
                if (insn instanceof MethodInsnNode call) {
                    String parserPkg = extractLuceneQueryParserPackage(call.owner);
                    if (parserPkg != null
                            && "parse".equals(call.name)
                            && !isLuceneInternalClass(classNode.name, parserPkg)) {
                        org.objectweb.asm.Type callRet = org.objectweb.asm.Type.getReturnType(call.desc);
                        if (callRet.getSort() == org.objectweb.asm.Type.OBJECT
                                && parserPkg.equals(extractLuceneQueryPackage(callRet.getInternalName()))) {
                            lucene.computeIfAbsent(parserPkg, LuceneAccumulator::new)
                                    .queries
                                    .add(
                                            new LuceneQueryCandidate(
                                                    "wrapCall",
                                                    locator,
                                                    call.owner.replace('/', '.'),
                                                    call.name,
                                                    call.desc));
                        }
                    }
                    if (!isClinit && !staticAnalyzerFields.isEmpty()) {
                        String idxPkg = extractLuceneIndexSetupPackage(call.owner);
                        if (idxPkg != null && staticAnalyzerFields.containsKey(idxPkg)) {
                            if (triggeredStaticFieldPkgs == null) triggeredStaticFieldPkgs = new LinkedHashSet<>();
                            triggeredStaticFieldPkgs.add(idxPkg);
                        }
                    }
                } else if (!isClinit
                        && !staticAnalyzerFields.isEmpty()
                        && insn instanceof FieldInsnNode fi
                        && fi.getOpcode() == Opcodes.GETSTATIC
                        && fi.owner.equals(classNode.name)) {
                    org.objectweb.asm.Type ft = org.objectweb.asm.Type.getType(fi.desc);
                    if (ft.getSort() == org.objectweb.asm.Type.OBJECT) {
                        String pkg = extractLuceneAnalyzerPackage(ft.getInternalName());
                        if (pkg != null && staticAnalyzerFields.containsKey(pkg)) {
                            if (triggeredStaticFieldPkgs == null) triggeredStaticFieldPkgs = new LinkedHashSet<>();
                            triggeredStaticFieldPkgs.add(pkg);
                        }
                    }
                }
            }

            if (triggeredStaticFieldPkgs != null) {
                for (String pkg : triggeredStaticFieldPkgs) {
                    LuceneAccumulator acc = lucene.computeIfAbsent(pkg, LuceneAccumulator::new);
                    for (FieldNode field : staticAnalyzerFields.get(pkg)) {
                        acc.analyzers.add(
                                new LuceneAnalyzerCandidate(
                                        "setStaticField", locator, classDot, field.name, field.desc));
                    }
                }
            }
        }
    }

    private static boolean isLuceneInternalClass(String classInternal, String pkgInternal) {
        return classInternal.startsWith(pkgInternal + "/");
    }

    private static @Nullable String extractLuceneAnalyzerPackage(String internalName) {
        if (internalName.endsWith("/analysis/Analyzer")) {
            return internalName.substring(0, internalName.length() - "/analysis/Analyzer".length());
        }
        return null;
    }

    private static @Nullable String extractLuceneQueryPackage(String internalName) {
        if (internalName.endsWith("/search/Query")) {
            return internalName.substring(0, internalName.length() - "/search/Query".length());
        }
        return null;
    }

    private static @Nullable String extractLuceneQueryParserPackage(String internalName) {
        String[] suffixes = {
            "/queryparser/classic/MultiFieldQueryParser",
            "/queryparser/classic/QueryParser",
            "/queryparser/classic/QueryParserBase"
        };
        for (String suffix : suffixes) {
            if (internalName.endsWith(suffix)) {
                return internalName.substring(0, internalName.length() - suffix.length());
            }
        }
        return null;
    }

    private static @Nullable String extractLuceneIndexSetupPackage(String internalName) {
        String[] suffixes = {
            "/index/IndexWriterConfig",
            "/analysis/miscellaneous/PerFieldAnalyzerWrapper"
        };
        for (String suffix : suffixes) {
            if (internalName.endsWith(suffix)) {
                return internalName.substring(0, internalName.length() - suffix.length());
            }
        }
        return null;
    }

    private static List<LuceneEntry> buildLuceneEntries(Map<String, LuceneAccumulator> lucene) {
        List<LuceneEntry> entries = new ArrayList<>();
        for (LuceneAccumulator acc : lucene.values()) {
            if (acc.analyzers.isEmpty() && acc.queries.isEmpty()) continue;
            String pkgDot = acc.pkgInternal.replace('/', '.');
            entries.add(
                    new LuceneEntry(
                            pkgDot,
                            !"org.apache.lucene".equals(pkgDot),
                            new ArrayList<>(acc.analyzers),
                            new ArrayList<>(acc.queries)));
        }
        return entries;
    }

    private static class LuceneAccumulator {
        final String pkgInternal;
        final Set<LuceneAnalyzerCandidate> analyzers = new LinkedHashSet<>();
        final Set<LuceneQueryCandidate> queries = new LinkedHashSet<>();

        LuceneAccumulator(String pkgInternal) {
            this.pkgInternal = pkgInternal;
        }
    }

    public static class LuceneEntry {
        public final String lucenePackage;
        public final boolean shadowed;
        public final List<LuceneAnalyzerCandidate> analyzers;
        public final List<LuceneQueryCandidate> queries;

        public LuceneEntry(
                String lucenePackage,
                boolean shadowed,
                List<LuceneAnalyzerCandidate> analyzers,
                List<LuceneQueryCandidate> queries) {
            this.lucenePackage = lucenePackage;
            this.shadowed = shadowed;
            this.analyzers = analyzers;
            this.queries = queries;
        }
    }

    public static class LuceneAnalyzerCandidate {
        public final String mode;
        public final String target;
        public final @Nullable String fieldOwner;
        public final @Nullable String fieldName;
        public final @Nullable String fieldDesc;

        public LuceneAnalyzerCandidate(
                String mode,
                String target,
                @Nullable String fieldOwner,
                @Nullable String fieldName,
                @Nullable String fieldDesc) {
            this.mode = mode;
            this.target = target;
            this.fieldOwner = fieldOwner;
            this.fieldName = fieldName;
            this.fieldDesc = fieldDesc;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof LuceneAnalyzerCandidate that)) return false;
            return Objects.equals(mode, that.mode)
                    && Objects.equals(target, that.target)
                    && Objects.equals(fieldOwner, that.fieldOwner)
                    && Objects.equals(fieldName, that.fieldName)
                    && Objects.equals(fieldDesc, that.fieldDesc);
        }

        @Override
        public int hashCode() {
            return Objects.hash(mode, target, fieldOwner, fieldName, fieldDesc);
        }
    }

    public static class LuceneQueryCandidate {
        public final String mode;
        public final String target;
        public final @Nullable String callOwner;
        public final @Nullable String callName;
        public final @Nullable String callDesc;

        public LuceneQueryCandidate(
                String mode,
                String target,
                @Nullable String callOwner,
                @Nullable String callName,
                @Nullable String callDesc) {
            this.mode = mode;
            this.target = target;
            this.callOwner = callOwner;
            this.callName = callName;
            this.callDesc = callDesc;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof LuceneQueryCandidate that)) return false;
            return Objects.equals(mode, that.mode)
                    && Objects.equals(target, that.target)
                    && Objects.equals(callOwner, that.callOwner)
                    && Objects.equals(callName, that.callName)
                    && Objects.equals(callDesc, that.callDesc);
        }

        @Override
        public int hashCode() {
            return Objects.hash(mode, target, callOwner, callName, callDesc);
        }
    }

    public static class Report {
        List<JarContainer> jars;
    }

    @SuppressWarnings("MismatchedQueryAndUpdateOfCollection")
    private static class JarContainer {
        ModContainer[] mods;
        List<String> contains;
        List<String> regExp;
        List<String> suffix;
        List<String> equals;
        List<String> startsWith;
        List<LuceneEntry> lucene;
    }

    @SuppressWarnings("unused")
    public static class ModContainer {
        String modid;
        String name;
        String version;

        public ModContainer(String modid, String name, String version) {
            this.modid = modid;
            this.name = name;
            this.version = version;
        }
    }

    public interface InfoReader {

        Platform getPlatform();

        ModContainer[] readInfo(InputStream is);
    }

    private static abstract class Analyzer {
        Type type;

        public Analyzer(Type type) {
            this.type = type;
        }

        public void analyze(AbstractInsnNode insn, ClassNode clazz, MethodNode method,
                            EnumMap<Type, Set<String>> methods) {
            if (match(insn)) {
                methods.get(type).add(clazz.name.replace('/', '.') + ":" + method.name + method.desc);
            }
        }

        abstract boolean match(AbstractInsnNode insn);

        private static class Invoke extends Analyzer {
            String owner;
            String name;
            String desc;
            int op;
            int tag;

            public Invoke(Type type, boolean isStatic, String owner, String name, String desc) {
                super(type);
                op = isStatic ? Opcodes.INVOKESTATIC : Opcodes.INVOKEVIRTUAL;
                tag = isStatic ? Opcodes.H_INVOKESTATIC : Opcodes.H_INVOKEVIRTUAL;
                this.owner = owner;
                this.name = name;
                this.desc = desc;
            }

            @Override
            boolean match(AbstractInsnNode insn) {
                if (insn instanceof MethodInsnNode node) {
                    return node.getOpcode() == op && node.owner.equals(owner) &&
                            node.name.equals(name) && node.desc.equals(desc);
                } else if (insn instanceof InvokeDynamicInsnNode din) {
                    if (din.bsmArgs.length != 3) return false;
                    Object arg = din.bsmArgs[1];
                    if (arg instanceof Handle handle) {
                        return handle.getTag() == tag && handle.getOwner().equals(owner) &&
                                handle.getName().equals(name) && handle.getDesc().equals(desc);
                    }
                }
                return false;
            }
        }

        private static class Construct extends Analyzer {
            String clazz;

            public Construct(Type type, String clazz) {
                super(type);
                this.clazz = clazz;
            }

            @Override
            boolean match(AbstractInsnNode insn) {
                if (insn instanceof TypeInsnNode tin) {
                    return tin.getOpcode() == Opcodes.NEW && tin.desc.equals(clazz);
                } else return false;
            }
        }
    }

    enum Type {
        CONTAINS,
        EQUALS,
        REGEXP,
        STARTS_WITH,
        SUFFIX
    }

    public enum Platform {
        FABRIC,
        NEOFORGE
    }
}
