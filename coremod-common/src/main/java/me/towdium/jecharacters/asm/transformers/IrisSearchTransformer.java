package me.towdium.jecharacters.asm.transformers;

import com.google.auto.service.AutoService;
import me.towdium.jecharacters.asm.Transformer;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.Set;

@AutoService(Transformer.class)
public final class IrisSearchTransformer implements Transformer {

    private static final String PACK_ENGINE = "com/spaceagle17/irissearch/engine/ShaderPackSearchEngine";
    private static final String OPTIONS_ENGINE = "com/spaceagle17/irissearch/engine/ShaderOptionsSearchEngine";
    private static final Set<String> TARGETS = Set.of(PACK_ENGINE, OPTIONS_ENGINE);

    @Override
    public ClassNode transform(ClassNode node) {
        if (PACK_ENGINE.equals(node.name)) {
            Transformer.findMethod(
                    node,
                    "scanQueryStringTier",
                    "(Ljava/lang/String;Ljava/lang/String;)I"
            ).ifPresent(method -> injectMergeHook(method, "mergePackTier"));
        } else if (OPTIONS_ENGINE.equals(node.name)) {
            Transformer.findMethod(
                    node,
                    "matchFlags",
                    "(Ljava/lang/String;Ljava/lang/String;)I"
            ).ifPresent(method -> injectMergeHook(method, "mergeOptionFlags"));
        }
        return node;
    }

    private static void injectMergeHook(MethodNode method, String hookName) {
        for (AbstractInsnNode instruction : method.instructions.toArray()) {
            if (instruction.getOpcode() != Opcodes.IRETURN) {
                continue;
            }
            InsnList injected = new InsnList();
            injected.add(new VarInsnNode(Opcodes.ALOAD, 0));
            injected.add(new VarInsnNode(Opcodes.ALOAD, 1));
            injected.add(new MethodInsnNode(
                    Opcodes.INVOKESTATIC,
                    "me/towdium/jecharacters/utils/IrisSearchHooks",
                    hookName,
                    "(ILjava/lang/String;Ljava/lang/String;)I",
                    false
            ));
            method.instructions.insertBefore(instruction, injected);
        }
    }

    @Override
    public boolean accept(String className) {
        return TARGETS.contains(className);
    }

    @Override
    public Set<String> targetClasses() {
        return TARGETS;
    }
}
