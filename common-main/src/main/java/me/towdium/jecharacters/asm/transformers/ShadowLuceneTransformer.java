package me.towdium.jecharacters.asm.transformers;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import me.towdium.jecharacters.asm.ITransformer;
import me.towdium.jecharacters.asm.TransformTarget;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;

/**
 * Data-driven ASM transformer for mods that shade Apache Lucene (e.g. GuideME, Ars Nouveau).
 * Configured via the {@code lucene} (or {@code shadowLucene}) section in {@code targets.json}.
 */
public final class ShadowLuceneTransformer implements ITransformer {

    private static final String CONFIG_KEY = "lucene";
    private static final String LEGACY_CONFIG_KEY = "shadowLucene";
    private static final String DEFAULT_LUCENE_PKG = "org.apache.lucene";
    private static final String HOOKS_OWNER = "me/towdium/jecharacters/utils/ShadowLuceneHooks";

    private final Map<String, List<AnalyzerRule>> analyzerRules = new HashMap<>();
    private final Map<String, List<QueryRule>> queryRules = new HashMap<>();

    @Override
    public void init(JsonObject config, Set<String> removal) {
        initSection(config, CONFIG_KEY, removal);
        initSection(config, LEGACY_CONFIG_KEY, removal);
    }

    private void initSection(JsonObject config, String key, Set<String> removal) {
        if (!config.has(key)) {
            return;
        }
        JsonObject section = config.getAsJsonObject(key);
        loadEntries(section.getAsJsonArray("default"), removal);
        if (section.has("additional")) {
            loadEntries(section.getAsJsonArray("additional"), removal);
        }
    }

    private void loadEntries(JsonArray entries, Set<String> removal) {
        if (entries == null) {
            return;
        }
        for (JsonElement element : entries) {
            if (!element.isJsonObject()) continue;
            JsonObject obj = element.getAsJsonObject();
            String id = getString(obj, "id", "");
            if (!id.isEmpty() && removal.contains(id)) continue;

            String lucenePackage = getString(obj, "lucenePackage", DEFAULT_LUCENE_PKG);
            if (lucenePackage.isEmpty()) {
                lucenePackage = DEFAULT_LUCENE_PKG;
            }

            if (obj.has("analyzers")) {
                for (JsonElement ae : obj.getAsJsonArray("analyzers")) {
                    JsonObject a = ae.getAsJsonObject();
                    String targetStr = getString(a, "target", "");
                    if (targetStr.isEmpty() || removal.contains(targetStr)) continue;
                    TransformTarget target = TransformTarget.of(targetStr);
                    String mode = getString(a, "mode", "wrapReturn");
                    int fieldArgIndex = getInt(a, "fieldArgIndex", -1);
                    String filterSpec = buildFilterSpec(a);
                    String fieldOwner = getString(a, "fieldOwner", "").replace('.', '/');
                    String fieldName = getString(a, "fieldName", "");
                    String fieldDesc = getString(a, "fieldDesc", "");
                    analyzerRules
                            .computeIfAbsent(target.getOwner(), k -> new ArrayList<>())
                            .add(
                                    new AnalyzerRule(
                                            target,
                                            lucenePackage,
                                            mode,
                                            fieldArgIndex,
                                            filterSpec,
                                            fieldOwner,
                                            fieldName,
                                            fieldDesc));
                }
            }

            if (obj.has("queries")) {
                for (JsonElement qe : obj.getAsJsonArray("queries")) {
                    JsonObject q = qe.getAsJsonObject();
                    String targetStr = getString(q, "target", "");
                    if (targetStr.isEmpty() || removal.contains(targetStr)) continue;
                    TransformTarget target = TransformTarget.of(targetStr);
                    String mode = getString(q, "mode", "wrapReturn");
                    String callOwner = getString(q, "callOwner", "").replace('.', '/');
                    String callName = getString(q, "callName", "");
                    String callDesc = getString(q, "callDesc", "");
                    int queryArgIndex = getInt(q, "queryArgIndex", 0);
                    int analyzerArgIndex = getInt(q, "analyzerArgIndex", -1);
                    int languagesArgIndex = getInt(q, "languagesArgIndex", -1);
                    boolean allowPrefix = !q.has("allowPrefix") || q.get("allowPrefix").getAsBoolean();
                    String fieldsSpec = buildFieldsSpec(q.getAsJsonArray("fields"));
                    queryRules
                            .computeIfAbsent(target.getOwner(), k -> new ArrayList<>())
                            .add(
                                    new QueryRule(
                                            target,
                                            lucenePackage,
                                            mode,
                                            callOwner,
                                            callName,
                                            callDesc,
                                            queryArgIndex,
                                            analyzerArgIndex,
                                            languagesArgIndex,
                                            fieldsSpec,
                                            allowPrefix));
                }
            }
        }
    }

    @Override
    public Set<String> targetClasses() {
        Map<String, Boolean> all = new HashMap<>();
        for (String owner : analyzerRules.keySet()) all.put(owner, Boolean.TRUE);
        for (String owner : queryRules.keySet()) all.put(owner, Boolean.TRUE);
        return Collections.unmodifiableSet(all.keySet());
    }

    @Override
    public boolean accept(String className) {
        return analyzerRules.containsKey(className) || queryRules.containsKey(className);
    }

    @Override
    public ClassNode transform(ClassNode node) {
        List<AnalyzerRule> aRules = analyzerRules.get(node.name);
        if (aRules != null) {
            for (AnalyzerRule rule : aRules) {
                ITransformer.findMethod(node, rule.target.getMethodName(), rule.target.getMethodDesc())
                        .ifPresent(method -> applyAnalyzerRule(node, method, rule));
            }
        }
        List<QueryRule> qRules = queryRules.get(node.name);
        if (qRules != null) {
            for (QueryRule rule : qRules) {
                ITransformer.findMethod(node, rule.target.getMethodName(), rule.target.getMethodDesc())
                        .ifPresent(method -> applyQueryRule(node, method, rule));
            }
        }
        return node;
    }

    private static void applyAnalyzerRule(ClassNode node, MethodNode original, AnalyzerRule rule) {
        if ("wrapReturn".equals(rule.mode)) {
            wrapAnalyzerReturn(node, original, rule);
        } else if ("setStaticField".equals(rule.mode)) {
            wrapSetStaticField(node, original, rule);
        }
    }

    private static void wrapAnalyzerReturn(ClassNode node, MethodNode original, AnalyzerRule rule) {
        String origName = "jech$orig$" + original.name;
        boolean isStatic = (original.access & Opcodes.ACC_STATIC) != 0;
        MethodNode wrapper = detachAndCreateWrapper(original, origName);

        int locals = pushAllArgs(wrapper.instructions, isStatic, original.desc);
        wrapper.instructions.add(
                new MethodInsnNode(
                        isStatic ? Opcodes.INVOKESTATIC : Opcodes.INVOKESPECIAL,
                        node.name,
                        origName,
                        original.desc,
                        false));
        if (rule.fieldArgIndex >= 0) {
            wrapper.instructions.add(new VarInsnNode(Opcodes.ALOAD, rule.fieldArgIndex));
        } else {
            wrapper.instructions.add(new InsnNode(Opcodes.ACONST_NULL));
        }
        wrapper.instructions.add(new LdcInsnNode(rule.lucenePackage));
        wrapper.instructions.add(new LdcInsnNode(rule.filterSpec));
        wrapper.instructions.add(
                new MethodInsnNode(
                        Opcodes.INVOKESTATIC,
                        HOOKS_OWNER,
                        "wrapAnalyzer",
                        "(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object;",
                        false));
        wrapper.instructions.add(
                new TypeInsnNode(Opcodes.CHECKCAST, Type.getReturnType(original.desc).getInternalName()));
        wrapper.instructions.add(new InsnNode(Opcodes.ARETURN));
        wrapper.maxStack = Math.max(locals, 4);
        wrapper.maxLocals = locals;

        node.methods.add(wrapper);
    }

    private static void wrapSetStaticField(ClassNode node, MethodNode original, AnalyzerRule rule) {
        String origName = "jech$orig$" + original.name;
        boolean isStatic = (original.access & Opcodes.ACC_STATIC) != 0;
        MethodNode wrapper = detachAndCreateWrapper(original, origName);

        wrapper.instructions.add(
                new FieldInsnNode(Opcodes.GETSTATIC, rule.fieldOwner, rule.fieldName, rule.fieldDesc));
        wrapper.instructions.add(new LdcInsnNode(rule.lucenePackage));
        wrapper.instructions.add(
                new MethodInsnNode(
                        Opcodes.INVOKESTATIC,
                        HOOKS_OWNER,
                        "replaceAnalyzer",
                        "(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;",
                        false));
        wrapper.instructions.add(
                new TypeInsnNode(Opcodes.CHECKCAST, Type.getType(rule.fieldDesc).getInternalName()));
        wrapper.instructions.add(
                new FieldInsnNode(Opcodes.PUTSTATIC, rule.fieldOwner, rule.fieldName, rule.fieldDesc));

        int locals = pushAllArgs(wrapper.instructions, isStatic, original.desc);
        wrapper.instructions.add(
                new MethodInsnNode(
                        isStatic ? Opcodes.INVOKESTATIC : Opcodes.INVOKESPECIAL,
                        node.name,
                        origName,
                        original.desc,
                        false));
        Type returnType = Type.getReturnType(original.desc);
        wrapper.instructions.add(new InsnNode(returnType.getOpcode(Opcodes.IRETURN)));
        wrapper.maxStack = Math.max(locals, 2);
        wrapper.maxLocals = locals;

        node.methods.add(wrapper);
    }

    private static void applyQueryRule(ClassNode node, MethodNode original, QueryRule rule) {
        if ("wrapReturn".equals(rule.mode)) {
            wrapQueryReturn(node, original, rule);
        } else if ("wrapCall".equals(rule.mode)) {
            wrapQueryCall(original, rule);
        }
    }

    private static void wrapQueryReturn(ClassNode node, MethodNode original, QueryRule rule) {
        String origName = "jech$orig$" + original.name;
        boolean isStatic = (original.access & Opcodes.ACC_STATIC) != 0;
        MethodNode wrapper = detachAndCreateWrapper(original, origName);

        int locals = pushAllArgs(wrapper.instructions, isStatic, original.desc);
        wrapper.instructions.add(
                new MethodInsnNode(
                        isStatic ? Opcodes.INVOKESTATIC : Opcodes.INVOKESPECIAL,
                        node.name,
                        origName,
                        original.desc,
                        false));
        appendEnhanceQueryCall(
                wrapper.instructions,
                rule,
                Type.getReturnType(original.desc).getInternalName());
        wrapper.instructions.add(new InsnNode(Opcodes.ARETURN));
        wrapper.maxStack = Math.max(locals, 7);
        wrapper.maxLocals = locals;

        node.methods.add(wrapper);
    }

    private static void wrapQueryCall(MethodNode method, QueryRule rule) {
        boolean modified = false;
        String queryInternal = Type.getReturnType(rule.callDesc).getInternalName();
        for (AbstractInsnNode insn = method.instructions.getFirst();
                insn != null;
                insn = insn.getNext()) {
            if (insn instanceof MethodInsnNode) {
                MethodInsnNode call = (MethodInsnNode) insn;
                if (call.owner.equals(rule.callOwner)
                        && call.name.equals(rule.callName)
                        && call.desc.equals(rule.callDesc)) {
                    InsnList patch = new InsnList();
                    appendEnhanceQueryCall(patch, rule, queryInternal);
                    AbstractInsnNode lastInserted = patch.getLast();
                    method.instructions.insert(call, patch);
                    insn = lastInserted;
                    modified = true;
                }
            }
        }
        if (modified) {
            method.maxStack = Math.max(method.maxStack + 6, 8);
        }
    }

    private static void appendEnhanceQueryCall(
            InsnList list, QueryRule rule, String queryInternalName) {
        list.add(new VarInsnNode(Opcodes.ALOAD, rule.queryArgIndex));
        if (rule.analyzerArgIndex >= 0) {
            list.add(new VarInsnNode(Opcodes.ALOAD, rule.analyzerArgIndex));
        } else {
            list.add(new InsnNode(Opcodes.ACONST_NULL));
        }
        if (rule.languagesArgIndex >= 0) {
            list.add(new VarInsnNode(Opcodes.ALOAD, rule.languagesArgIndex));
        } else {
            list.add(new InsnNode(Opcodes.ACONST_NULL));
        }
        list.add(new LdcInsnNode(rule.lucenePackage));
        list.add(new LdcInsnNode(rule.fieldsSpec));
        list.add(new InsnNode(rule.allowPrefix ? Opcodes.ICONST_1 : Opcodes.ICONST_0));
        list.add(
                new MethodInsnNode(
                        Opcodes.INVOKESTATIC,
                        HOOKS_OWNER,
                        "enhanceQuery",
                        "(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/Object;Ljava/util/Collection;Ljava/lang/String;Ljava/lang/String;Z)Ljava/lang/Object;",
                        false));
        list.add(new TypeInsnNode(Opcodes.CHECKCAST, queryInternalName));
    }

    private static MethodNode detachAndCreateWrapper(MethodNode original, String origName) {
        int wrapperAccess = original.access;
        String wrapperName = original.name;
        String wrapperSignature = original.signature;
        String[] wrapperExceptions =
                original.exceptions == null
                        ? null
                        : original.exceptions.toArray(new String[0]);

        original.name = origName;
        original.access =
                (original.access & ~(Opcodes.ACC_PUBLIC | Opcodes.ACC_PROTECTED))
                        | Opcodes.ACC_PRIVATE;

        return new MethodNode(
                wrapperAccess, wrapperName, original.desc, wrapperSignature, wrapperExceptions);
    }

    private static int pushAllArgs(InsnList list, boolean isStatic, String desc) {
        int slot = 0;
        if (!isStatic) {
            list.add(new VarInsnNode(Opcodes.ALOAD, 0));
            slot = 1;
        }
        for (Type argType : Type.getArgumentTypes(desc)) {
            list.add(new VarInsnNode(argType.getOpcode(Opcodes.ILOAD), slot));
            slot += argType.getSize();
        }
        return slot;
    }

    private static String buildFilterSpec(JsonObject a) {
        if (a.has("fieldSuffixes")) {
            return "suffix:" + joinStrings(a.getAsJsonArray("fieldSuffixes"));
        }
        if (a.has("fieldNames")) {
            return "exact:" + joinStrings(a.getAsJsonArray("fieldNames"));
        }
        return "";
    }

    private static String joinStrings(JsonArray array) {
        StringJoiner joiner = new StringJoiner(",");
        for (JsonElement e : array) {
            joiner.add(e.getAsString());
        }
        return joiner.toString();
    }

    private static String buildFieldsSpec(JsonArray fields) {
        if (fields == null) return "";
        StringJoiner joiner = new StringJoiner(",");
        for (JsonElement e : fields) {
            JsonObject f = e.getAsJsonObject();
            String name = getString(f, "name", "");
            float boost = f.has("boost") ? f.get("boost").getAsFloat() : 1.0f;
            if (!name.isEmpty()) {
                joiner.add(name + ":" + boost);
            }
        }
        return joiner.toString();
    }

    private static String getString(JsonObject obj, String key, String def) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsString() : def;
    }

    private static int getInt(JsonObject obj, String key, int def) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsInt() : def;
    }

    private static final class AnalyzerRule {
        final TransformTarget target;
        final String lucenePackage;
        final String mode;
        final int fieldArgIndex;
        final String filterSpec;
        final String fieldOwner;
        final String fieldName;
        final String fieldDesc;

        AnalyzerRule(
                TransformTarget target,
                String lucenePackage,
                String mode,
                int fieldArgIndex,
                String filterSpec,
                String fieldOwner,
                String fieldName,
                String fieldDesc) {
            this.target = target;
            this.lucenePackage = lucenePackage;
            this.mode = mode;
            this.fieldArgIndex = fieldArgIndex;
            this.filterSpec = filterSpec;
            this.fieldOwner = fieldOwner;
            this.fieldName = fieldName;
            this.fieldDesc = fieldDesc;
        }
    }

    private static final class QueryRule {
        final TransformTarget target;
        final String lucenePackage;
        final String mode;
        final String callOwner;
        final String callName;
        final String callDesc;
        final int queryArgIndex;
        final int analyzerArgIndex;
        final int languagesArgIndex;
        final String fieldsSpec;
        final boolean allowPrefix;

        QueryRule(
                TransformTarget target,
                String lucenePackage,
                String mode,
                String callOwner,
                String callName,
                String callDesc,
                int queryArgIndex,
                int analyzerArgIndex,
                int languagesArgIndex,
                String fieldsSpec,
                boolean allowPrefix) {
            this.target = target;
            this.lucenePackage = lucenePackage;
            this.mode = mode;
            this.callOwner = callOwner;
            this.callName = callName;
            this.callDesc = callDesc;
            this.queryArgIndex = queryArgIndex;
            this.analyzerArgIndex = analyzerArgIndex;
            this.languagesArgIndex = languagesArgIndex;
            this.fieldsSpec = fieldsSpec;
            this.allowPrefix = allowPrefix;
        }
    }
}
