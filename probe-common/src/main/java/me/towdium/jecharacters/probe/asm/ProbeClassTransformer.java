package me.towdium.jecharacters.probe.asm;

import me.towdium.jecharacters.probe.model.ProbeManifest;
import me.towdium.jecharacters.probe.model.ProbeManifest.ProbeCandidate;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * ASM transformer that instruments candidate search methods described in {@link ProbeManifest}
 * so every string/regex/suffix comparison routes through {@code ProbeRuntime} with its exact
 * candidate probe ID.
 */
public class ProbeClassTransformer {

    public static final Logger LOGGER = LogManager.getLogger("JechProbeTransformer");

    public static final String RUNTIME_OWNER = "me/towdium/jecharacters/probe/runtime/ProbeRuntime";
    public static final String PROBED_SUFFIX_OWNER = "me/towdium/jecharacters/probe/mc/ProbedSuffixArray";
    public static final String JECH_MATCH_OWNER = "me/towdium/jecharacters/utils/Match";
    public static final String JECH_FAKE_ARRAY_OWNER = "me/towdium/jecharacters/utils/FakeArray";

    public static final String MANIFEST_PROP = "jech.probe.manifest";
    public static final String CONFIG_OVERRIDE_FILE = "jech-probe-manifest.json";

    private final ProbeManifest manifest;
    private final Map<String, List<ProbeCandidate>> candidatesByOwner;
    private final String suffixClassName;

    public ProbeClassTransformer(ProbeManifest manifest) {
        this.manifest = manifest;
        this.manifest.normalize();
        this.suffixClassName = manifest.suffixClassName != null && !manifest.suffixClassName.isEmpty()
                ? manifest.suffixClassName.replace('.', '/')
                : "net/minecraft/client/searchtree/SuffixArray";
        Map<String, List<ProbeCandidate>> map = new HashMap<>();
        for (ProbeCandidate c : manifest.candidates) {
            if (c.owner != null && !c.owner.isEmpty()) {
                map.computeIfAbsent(c.owner, k -> new ArrayList<>()).add(c);
            }
        }
        this.candidatesByOwner = map;
    }

    public static ProbeManifest loadManifest(ClassLoader loader, Path configDir) {
        String propPath = System.getProperty(MANIFEST_PROP);
        if (propPath != null && !propPath.isBlank()) {
            Path p = Path.of(propPath);
            if (Files.isRegularFile(p)) {
                try {
                    LOGGER.info("Loading JECh probe manifest from system property: {}", p);
                    return ProbeManifest.fromJson(Files.readString(p));
                } catch (IOException e) {
                    LOGGER.error("Failed to read manifest from {}", p, e);
                }
            }
        }

        if (configDir != null) {
            Path override = configDir.resolve(CONFIG_OVERRIDE_FILE);
            if (Files.isRegularFile(override)) {
                try {
                    LOGGER.info("Loading JECh probe manifest from config override: {}", override);
                    return ProbeManifest.fromJson(Files.readString(override));
                } catch (IOException e) {
                    LOGGER.error("Failed to read config override manifest from {}", override, e);
                }
            }
        }

        try (InputStream is = ProbeClassTransformer.class.getResourceAsStream("/" + ProbeManifest.RESOURCE_PATH)) {
            if (is != null) {
                LOGGER.info("Loading embedded JECh probe manifest from module resource {}", ProbeManifest.RESOURCE_PATH);
                return ProbeManifest.fromStream(is);
            }
        } catch (IOException e) {
            LOGGER.error("Failed to read embedded probe manifest", e);
        }

        ClassLoader cl = loader != null ? loader : ProbeClassTransformer.class.getClassLoader();
        try (InputStream is = cl.getResourceAsStream(ProbeManifest.RESOURCE_PATH)) {
            if (is != null) {
                LOGGER.info("Loading embedded JECh probe manifest from classpath resource {}", ProbeManifest.RESOURCE_PATH);
                return ProbeManifest.fromStream(is);
            }
        } catch (IOException e) {
            LOGGER.error("Failed to read embedded probe manifest", e);
        }

        LOGGER.warn("No JECh probe manifest found; probe transformer will remain idle.");
        return new ProbeManifest();
    }

    public ProbeManifest getManifest() {
        return manifest;
    }

    public Set<String> targetClasses() {
        return Collections.unmodifiableSet(candidatesByOwner.keySet());
    }

    public boolean accept(String internalClassName) {
        return candidatesByOwner.containsKey(internalClassName);
    }

    public boolean transform(ClassNode classNode) {
        List<ProbeCandidate> candidates = candidatesByOwner.get(classNode.name);
        if (candidates == null || candidates.isEmpty()) {
            return false;
        }

        boolean classTransformed = false;
        for (MethodNode method : classNode.methods) {
            boolean methodTransformed = false;
            for (ProbeCandidate candidate : candidates) {
                if (method.name.equals(candidate.methodName) && method.desc.equals(candidate.methodDesc)) {
                    if (instrumentMethod(method, candidate)) {
                        methodTransformed = true;
                        classTransformed = true;
                        ProbeTransformLog.recordTransformed(classNode.name, candidate.id);
                    }
                }
            }
            if (methodTransformed && method.maxStack > 0) {
                // Pushing one int probeId increases peak stack depth by at most 1; add headroom of 2.
                method.maxStack += 2;
            }
        }

        if (classTransformed) {
            LOGGER.info("Instrumented probe targets in class {}", classNode.name);
        }
        return classTransformed;
    }

    private boolean instrumentMethod(MethodNode method, ProbeCandidate candidate) {
        return switch (candidate.type) {
            case "contains" -> instrumentContains(method, candidate);
            case "startsWith" -> instrumentStartsWith(method, candidate);
            case "regExp" -> instrumentRegExp(method, candidate);
            case "equals" -> instrumentEquals(method, candidate);
            case "suffix" -> instrumentSuffix(method, candidate);
            default -> false;
        };
    }

    private boolean instrumentContains(MethodNode method, ProbeCandidate c) {
        boolean changed = false;
        changed |= rewriteInvoke(method,
                "java/lang/String", "contains", "(Ljava/lang/CharSequence;)Z",
                RUNTIME_OWNER, "contains", "(Ljava/lang/String;Ljava/lang/CharSequence;I)Z",
                "containsDynamic", "(Ljava/lang/String;Ljava/lang/CharSequence;)Z",
                c.id);
        changed |= rewriteInvoke(method,
                "kotlin/text/StringsKt", "contains", "(Ljava/lang/CharSequence;Ljava/lang/CharSequence;Z)Z",
                RUNTIME_OWNER, "containsKotlinIgnoreCase", "(Ljava/lang/CharSequence;Ljava/lang/CharSequence;ZI)Z",
                "containsKotlinIgnoreCaseDynamic", "(Ljava/lang/CharSequence;Ljava/lang/CharSequence;Z)Z",
                c.id);
        changed |= rewriteInvoke(method,
                "kotlin/text/StringsKt", "contains", "(Ljava/lang/CharSequence;Ljava/lang/CharSequence;)Z",
                RUNTIME_OWNER, "containsKotlin", "(Ljava/lang/CharSequence;Ljava/lang/CharSequence;I)Z",
                "containsKotlinDynamic", "(Ljava/lang/CharSequence;Ljava/lang/CharSequence;)Z",
                c.id);
        changed |= rewriteInvoke(method,
                "org/apache/commons/lang3/StringUtils", "containsIgnoreCase", "(Ljava/lang/CharSequence;Ljava/lang/CharSequence;)Z",
                RUNTIME_OWNER, "containsApacheIgnoreCase", "(Ljava/lang/CharSequence;Ljava/lang/CharSequence;I)Z",
                "containsApacheIgnoreCaseDynamic", "(Ljava/lang/CharSequence;Ljava/lang/CharSequence;)Z",
                c.id);
        if (c.alreadyConfigured) {
            changed |= rewriteInvoke(method,
                    JECH_MATCH_OWNER, "contains", "(Ljava/lang/String;Ljava/lang/CharSequence;)Z",
                    RUNTIME_OWNER, "contains", "(Ljava/lang/String;Ljava/lang/CharSequence;I)Z",
                    "containsDynamic", "(Ljava/lang/String;Ljava/lang/CharSequence;)Z",
                    c.id);
            changed |= rewriteInvoke(method,
                    JECH_MATCH_OWNER, "contains", "(Ljava/lang/CharSequence;Ljava/lang/CharSequence;Z)Z",
                    RUNTIME_OWNER, "containsKotlinIgnoreCase", "(Ljava/lang/CharSequence;Ljava/lang/CharSequence;ZI)Z",
                    "containsKotlinIgnoreCaseDynamic", "(Ljava/lang/CharSequence;Ljava/lang/CharSequence;Z)Z",
                    c.id);
            changed |= rewriteInvoke(method,
                    JECH_MATCH_OWNER, "contains", "(Ljava/lang/CharSequence;Ljava/lang/CharSequence;)Z",
                    RUNTIME_OWNER, "containsKotlin", "(Ljava/lang/CharSequence;Ljava/lang/CharSequence;I)Z",
                    "containsKotlinDynamic", "(Ljava/lang/CharSequence;Ljava/lang/CharSequence;)Z",
                    c.id);
        }
        return changed;
    }

    private boolean instrumentStartsWith(MethodNode method, ProbeCandidate c) {
        boolean changed = false;
        changed |= rewriteInvoke(method,
                "java/lang/String", "startsWith", "(Ljava/lang/String;)Z",
                RUNTIME_OWNER, "startsWith", "(Ljava/lang/String;Ljava/lang/String;I)Z",
                "startsWithDynamic", "(Ljava/lang/String;Ljava/lang/String;)Z",
                c.id);
        changed |= rewriteInvoke(method,
                "java/lang/String", "startsWith", "(Ljava/lang/String;I)Z",
                RUNTIME_OWNER, "startsWithOffset", "(Ljava/lang/String;Ljava/lang/String;II)Z",
                "startsWithOffsetDynamic", "(Ljava/lang/String;Ljava/lang/String;I)Z",
                c.id);
        if (c.alreadyConfigured) {
            changed |= rewriteInvoke(method,
                    JECH_MATCH_OWNER, "startsWith", "(Ljava/lang/String;Ljava/lang/String;)Z",
                    RUNTIME_OWNER, "startsWith", "(Ljava/lang/String;Ljava/lang/String;I)Z",
                    "startsWithDynamic", "(Ljava/lang/String;Ljava/lang/String;)Z",
                    c.id);
            changed |= rewriteInvoke(method,
                    JECH_MATCH_OWNER, "startsWith", "(Ljava/lang/String;Ljava/lang/String;I)Z",
                    RUNTIME_OWNER, "startsWithOffset", "(Ljava/lang/String;Ljava/lang/String;II)Z",
                    "startsWithOffsetDynamic", "(Ljava/lang/String;Ljava/lang/String;I)Z",
                    c.id);
        }
        return changed;
    }

    private boolean instrumentRegExp(MethodNode method, ProbeCandidate c) {
        boolean changed = false;
        changed |= rewriteInvoke(method,
                "java/util/regex/Pattern", "matcher", "(Ljava/lang/CharSequence;)Ljava/util/regex/Matcher;",
                RUNTIME_OWNER, "matcher", "(Ljava/util/regex/Pattern;Ljava/lang/CharSequence;I)Ljava/util/regex/Matcher;",
                "matcherDynamic", "(Ljava/util/regex/Pattern;Ljava/lang/CharSequence;)Ljava/util/regex/Matcher;",
                c.id);
        changed |= rewriteInvoke(method,
                "java/lang/String", "matches", "(Ljava/lang/String;)Z",
                RUNTIME_OWNER, "matches", "(Ljava/lang/String;Ljava/lang/String;I)Z",
                "matchesDynamic", "(Ljava/lang/String;Ljava/lang/String;)Z",
                c.id);
        if (c.alreadyConfigured) {
            changed |= rewriteInvoke(method,
                    JECH_MATCH_OWNER, "matcher", "(Ljava/util/regex/Pattern;Ljava/lang/CharSequence;)Ljava/util/regex/Matcher;",
                    RUNTIME_OWNER, "matcher", "(Ljava/util/regex/Pattern;Ljava/lang/CharSequence;I)Ljava/util/regex/Matcher;",
                    "matcherDynamic", "(Ljava/util/regex/Pattern;Ljava/lang/CharSequence;)Ljava/util/regex/Matcher;",
                    c.id);
            changed |= rewriteInvoke(method,
                    JECH_MATCH_OWNER, "matches", "(Ljava/lang/String;Ljava/lang/String;)Z",
                    RUNTIME_OWNER, "matches", "(Ljava/lang/String;Ljava/lang/String;I)Z",
                    "matchesDynamic", "(Ljava/lang/String;Ljava/lang/String;)Z",
                    c.id);
        }
        return changed;
    }

    private boolean instrumentEquals(MethodNode method, ProbeCandidate c) {
        boolean changed = false;
        changed |= rewriteInvoke(method,
                "java/lang/String", "equals", "(Ljava/lang/Object;)Z",
                RUNTIME_OWNER, "equals", "(Ljava/lang/String;Ljava/lang/Object;I)Z",
                "equalsDynamic", "(Ljava/lang/String;Ljava/lang/Object;)Z",
                c.id);
        if (c.alreadyConfigured) {
            changed |= rewriteInvoke(method,
                    JECH_MATCH_OWNER, "equals", "(Ljava/lang/String;Ljava/lang/Object;)Z",
                    RUNTIME_OWNER, "equals", "(Ljava/lang/String;Ljava/lang/Object;I)Z",
                    "equalsDynamic", "(Ljava/lang/String;Ljava/lang/Object;)Z",
                    c.id);
        }
        return changed;
    }

    private boolean instrumentSuffix(MethodNode method, ProbeCandidate c) {
        boolean changed = false;
        InsnList insns = method.instructions;
        AbstractInsnNode cursor = insns.getFirst();
        while (cursor != null) {
            AbstractInsnNode next = cursor.getNext();
            if (cursor.getOpcode() == Opcodes.NEW && cursor instanceof TypeInsnNode tin) {
                if (tin.desc.equals(suffixClassName) || (c.alreadyConfigured && tin.desc.equals(JECH_FAKE_ARRAY_OWNER))) {
                    tin.desc = PROBED_SUFFIX_OWNER;
                    changed = true;
                }
            } else if (cursor.getOpcode() == Opcodes.INVOKESPECIAL && cursor instanceof MethodInsnNode min) {
                if ("<init>".equals(min.name) && "()V".equals(min.desc)
                        && (min.owner.equals(suffixClassName) || (c.alreadyConfigured && min.owner.equals(JECH_FAKE_ARRAY_OWNER)))) {
                    insns.insertBefore(min, pushInt(c.id));
                    min.owner = PROBED_SUFFIX_OWNER;
                    min.desc = "(I)V";
                    changed = true;
                }
            }
            cursor = next;
        }
        return changed;
    }

    private boolean rewriteInvoke(
            MethodNode method,
            String srcOwner, String srcName, String srcDesc,
            String dstOwner, String dstName, String dstDesc,
            String dynamicDstName, String dynamicDstDesc,
            int probeId
    ) {
        boolean changed = false;
        InsnList insns = method.instructions;
        AbstractInsnNode cursor = insns.getFirst();
        while (cursor != null) {
            AbstractInsnNode next = cursor.getNext();
            if (cursor instanceof MethodInsnNode min && (
                    cursor.getOpcode() == Opcodes.INVOKEVIRTUAL
                            || cursor.getOpcode() == Opcodes.INVOKESPECIAL
                            || cursor.getOpcode() == Opcodes.INVOKESTATIC
            )) {
                if (min.owner.equals(srcOwner) && min.name.equals(srcName) && min.desc.equals(srcDesc)) {
                    insns.insertBefore(min, pushInt(probeId));
                    min.setOpcode(Opcodes.INVOKESTATIC);
                    min.owner = dstOwner;
                    min.name = dstName;
                    min.desc = dstDesc;
                    min.itf = false;
                    changed = true;
                }
            } else if (cursor instanceof InvokeDynamicInsnNode indy && cursor.getOpcode() == Opcodes.INVOKEDYNAMIC) {
                Object[] bsmArgs = indy.bsmArgs;
                if (bsmArgs != null && bsmArgs.length >= 2 && bsmArgs[1] instanceof Handle h) {
                    if (srcOwner.equals(h.getOwner()) && srcName.equals(h.getName()) && srcDesc.equals(h.getDesc())) {
                        bsmArgs[1] = new Handle(Opcodes.H_INVOKESTATIC, dstOwner, dynamicDstName, dynamicDstDesc, false);
                        changed = true;
                    }
                }
            }
            cursor = next;
        }
        return changed;
    }

    public static AbstractInsnNode pushInt(int value) {
        if (value >= -1 && value <= 5) {
            return new InsnNode(Opcodes.ICONST_0 + value);
        }
        if (value >= Byte.MIN_VALUE && value <= Byte.MAX_VALUE) {
            return new IntInsnNode(Opcodes.BIPUSH, value);
        }
        if (value >= Short.MIN_VALUE && value <= Short.MAX_VALUE) {
            return new IntInsnNode(Opcodes.SIPUSH, value);
        }
        return new LdcInsnNode(value);
    }
}
