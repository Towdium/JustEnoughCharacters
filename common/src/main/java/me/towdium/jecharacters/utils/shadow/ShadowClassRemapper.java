package me.towdium.jecharacters.utils.shadow;

import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.ConstantDynamic;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.RecordComponentVisitor;
import org.objectweb.asm.Type;
import org.objectweb.asm.TypePath;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Pure ASM ({@code org.ow2.asm:asm}) bytecode remapper for relocating package prefixes inside
 * compiled {@code .class} files without requiring {@code asm-commons}.
 *
 * <p>Rewrites internal class names, descriptors, generic signatures, stack-map frames,
 * invokedynamic bootstrap arguments, constant-pool {@link Type}/{@link Handle}/{@link
 * ConstantDynamic} entries, annotations, and record components.
 */
public final class ShadowClassRemapper {

    private ShadowClassRemapper() {}

    /**
     * Remap a single class bytecode buffer according to {@code prefixMappings}.
     *
     * <p>Keys and values in {@code prefixMappings} are JVM internal name prefixes (slash-separated,
     * e.g. {@code "org/apache/lucene/"} -> {@code "guideme/internal/shaded/lucene/"}). Exact class
     * internal names are also supported.
     */
    public static byte[] remap(byte[] classBytes, Map<String, String> prefixMappings) {
        Objects.requireNonNull(classBytes, "classBytes");
        Objects.requireNonNull(prefixMappings, "prefixMappings");
        if (prefixMappings.isEmpty()) {
            return classBytes.clone();
        }
        Map<String, String> normalized = normalizeMappings(prefixMappings);
        ClassReader reader = new ClassReader(classBytes);
        ClassWriter writer = new ClassWriter(0);
        reader.accept(new RemappingClassVisitor(writer, normalized), 0);
        return writer.toByteArray();
    }

    /**
     * Wrap an existing {@link ClassVisitor} (such as a {@link ClassWriter} used for dynamic ASM
     * code generation) so that every emitted type, descriptor, and signature is remapped on the
     * fly.
     */
    public static ClassVisitor wrap(ClassVisitor delegate, Map<String, String> prefixMappings) {
        Objects.requireNonNull(delegate, "delegate");
        Objects.requireNonNull(prefixMappings, "prefixMappings");
        if (prefixMappings.isEmpty()) {
            return delegate;
        }
        return new RemappingClassVisitor(delegate, normalizeMappings(prefixMappings));
    }

    static Map<String, String> normalizeMappings(Map<String, String> raw) {
        Map<String, String> out = new LinkedHashMap<>(raw.size());
        for (Map.Entry<String, String> entry : raw.entrySet()) {
            String from = Objects.requireNonNull(entry.getKey(), "mapping key").replace('.', '/');
            String to = Objects.requireNonNull(entry.getValue(), "mapping value").replace('.', '/');
            out.put(from, to);
        }
        return out;
    }

    static String mapInternalName(String name, Map<String, String> mappings) {
        if (name == null || name.isEmpty()) {
            return name;
        }
        if (name.charAt(0) == '[') {
            return mapDescriptor(name, mappings);
        }
        for (Map.Entry<String, String> entry : mappings.entrySet()) {
            String from = entry.getKey();
            if (name.startsWith(from)) {
                return entry.getValue() + name.substring(from.length());
            }
        }
        return name;
    }

    static String[] mapInternalNames(String[] names, Map<String, String> mappings) {
        if (names == null || names.length == 0) {
            return names;
        }
        String[] mapped = new String[names.length];
        for (int i = 0; i < names.length; i++) {
            mapped[i] = mapInternalName(names[i], mappings);
        }
        return mapped;
    }

    static String mapDescriptor(String desc, Map<String, String> mappings) {
        if (desc == null || desc.indexOf('L') < 0) {
            return desc;
        }
        StringBuilder sb = new StringBuilder(desc.length() + 16);
        int i = 0;
        int len = desc.length();
        while (i < len) {
            char c = desc.charAt(i);
            if (c == 'L') {
                int semi = desc.indexOf(';', i + 1);
                if (semi < 0) {
                    sb.append(desc, i, len);
                    break;
                }
                String internal = desc.substring(i + 1, semi);
                sb.append('L').append(mapInternalName(internal, mappings)).append(';');
                i = semi + 1;
            } else {
                sb.append(c);
                i++;
            }
        }
        return sb.toString();
    }

    static String mapSignature(String sig, Map<String, String> mappings) {
        if (sig == null || sig.indexOf('L') < 0) {
            return sig;
        }
        StringBuilder sb = new StringBuilder(sig.length() + 16);
        int i = 0;
        int len = sig.length();
        while (i < len) {
            char c = sig.charAt(i);
            if (c == 'L') {
                int end = i + 1;
                while (end < len) {
                    char ch = sig.charAt(end);
                    if (ch == ';' || ch == '<') {
                        break;
                    }
                    end++;
                }
                String internal = sig.substring(i + 1, end);
                sb.append('L').append(mapInternalName(internal, mappings));
                i = end;
            } else {
                sb.append(c);
                i++;
            }
        }
        return sb.toString();
    }

    static Object mapValue(Object value, Map<String, String> mappings) {
        if (value instanceof Type type) {
            return mapType(type, mappings);
        }
        if (value instanceof Handle handle) {
            return mapHandle(handle, mappings);
        }
        if (value instanceof ConstantDynamic condy) {
            Object[] args = new Object[condy.getBootstrapMethodArgumentCount()];
            for (int i = 0; i < args.length; i++) {
                args[i] = mapValue(condy.getBootstrapMethodArgument(i), mappings);
            }
            return new ConstantDynamic(
                    condy.getName(),
                    mapDescriptor(condy.getDescriptor(), mappings),
                    mapHandle(condy.getBootstrapMethod(), mappings),
                    args);
        }
        return value;
    }

    private static Type mapType(Type type, Map<String, String> mappings) {
        return switch (type.getSort()) {
            case Type.OBJECT -> Type.getObjectType(mapInternalName(type.getInternalName(), mappings));
            case Type.ARRAY, Type.METHOD -> Type.getType(mapDescriptor(type.getDescriptor(), mappings));
            default -> type;
        };
    }

    private static Handle mapHandle(Handle handle, Map<String, String> mappings) {
        return new Handle(
                handle.getTag(),
                mapInternalName(handle.getOwner(), mappings),
                handle.getName(),
                mapDescriptor(handle.getDesc(), mappings),
                handle.isInterface());
    }

    private static Object[] mapFrameTypes(int count, Object[] types, Map<String, String> mappings) {
        if (types == null || count <= 0) {
            return types;
        }
        Object[] mapped = null;
        for (int i = 0; i < count && i < types.length; i++) {
            if (types[i] instanceof String s) {
                String remapped = mapInternalName(s, mappings);
                if (!remapped.equals(s)) {
                    if (mapped == null) {
                        mapped = types.clone();
                    }
                    mapped[i] = remapped;
                }
            }
        }
        return mapped != null ? mapped : types;
    }

    private static final class RemappingClassVisitor extends ClassVisitor {
        private final Map<String, String> mappings;

        RemappingClassVisitor(ClassVisitor cv, Map<String, String> mappings) {
            super(Opcodes.ASM9, cv);
            this.mappings = mappings;
        }

        @Override
        public void visit(
                int version,
                int access,
                String name,
                String signature,
                String superName,
                String[] interfaces) {
            super.visit(
                    version,
                    access,
                    mapInternalName(name, mappings),
                    mapSignature(signature, mappings),
                    mapInternalName(superName, mappings),
                    mapInternalNames(interfaces, mappings));
        }

        @Override
        public void visitOuterClass(String owner, String name, String descriptor) {
            super.visitOuterClass(
                    mapInternalName(owner, mappings),
                    name,
                    mapDescriptor(descriptor, mappings));
        }

        @Override
        public void visitInnerClass(String name, String outerName, String innerName, int access) {
            super.visitInnerClass(
                    mapInternalName(name, mappings),
                    mapInternalName(outerName, mappings),
                    innerName,
                    access);
        }

        @Override
        public void visitNestHost(String nestHost) {
            super.visitNestHost(mapInternalName(nestHost, mappings));
        }

        @Override
        public void visitNestMember(String nestMember) {
            super.visitNestMember(mapInternalName(nestMember, mappings));
        }

        @Override
        public void visitPermittedSubclass(String permittedSubclass) {
            super.visitPermittedSubclass(mapInternalName(permittedSubclass, mappings));
        }

        @Override
        public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
            AnnotationVisitor av = super.visitAnnotation(mapDescriptor(descriptor, mappings), visible);
            return av == null ? null : new RemappingAnnotationVisitor(av, mappings);
        }

        @Override
        public AnnotationVisitor visitTypeAnnotation(
                int typeRef, TypePath typePath, String descriptor, boolean visible) {
            AnnotationVisitor av =
                    super.visitTypeAnnotation(
                            typeRef, typePath, mapDescriptor(descriptor, mappings), visible);
            return av == null ? null : new RemappingAnnotationVisitor(av, mappings);
        }

        @Override
        public RecordComponentVisitor visitRecordComponent(
                String name, String descriptor, String signature) {
            RecordComponentVisitor rcv =
                    super.visitRecordComponent(
                            name,
                            mapDescriptor(descriptor, mappings),
                            mapSignature(signature, mappings));
            return rcv == null ? null : new RemappingRecordComponentVisitor(rcv, mappings);
        }

        @Override
        public FieldVisitor visitField(
                int access, String name, String descriptor, String signature, Object value) {
            FieldVisitor fv =
                    super.visitField(
                            access,
                            name,
                            mapDescriptor(descriptor, mappings),
                            mapSignature(signature, mappings),
                            mapValue(value, mappings));
            return fv == null ? null : new RemappingFieldVisitor(fv, mappings);
        }

        @Override
        public MethodVisitor visitMethod(
                int access,
                String name,
                String descriptor,
                String signature,
                String[] exceptions) {
            MethodVisitor mv =
                    super.visitMethod(
                            access,
                            name,
                            mapDescriptor(descriptor, mappings),
                            mapSignature(signature, mappings),
                            mapInternalNames(exceptions, mappings));
            return mv == null ? null : new RemappingMethodVisitor(mv, mappings);
        }
    }

    private static final class RemappingFieldVisitor extends FieldVisitor {
        private final Map<String, String> mappings;

        RemappingFieldVisitor(FieldVisitor fv, Map<String, String> mappings) {
            super(Opcodes.ASM9, fv);
            this.mappings = mappings;
        }

        @Override
        public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
            AnnotationVisitor av = super.visitAnnotation(mapDescriptor(descriptor, mappings), visible);
            return av == null ? null : new RemappingAnnotationVisitor(av, mappings);
        }

        @Override
        public AnnotationVisitor visitTypeAnnotation(
                int typeRef, TypePath typePath, String descriptor, boolean visible) {
            AnnotationVisitor av =
                    super.visitTypeAnnotation(
                            typeRef, typePath, mapDescriptor(descriptor, mappings), visible);
            return av == null ? null : new RemappingAnnotationVisitor(av, mappings);
        }
    }

    private static final class RemappingRecordComponentVisitor extends RecordComponentVisitor {
        private final Map<String, String> mappings;

        RemappingRecordComponentVisitor(RecordComponentVisitor rcv, Map<String, String> mappings) {
            super(Opcodes.ASM9, rcv);
            this.mappings = mappings;
        }

        @Override
        public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
            AnnotationVisitor av = super.visitAnnotation(mapDescriptor(descriptor, mappings), visible);
            return av == null ? null : new RemappingAnnotationVisitor(av, mappings);
        }

        @Override
        public AnnotationVisitor visitTypeAnnotation(
                int typeRef, TypePath typePath, String descriptor, boolean visible) {
            AnnotationVisitor av =
                    super.visitTypeAnnotation(
                            typeRef, typePath, mapDescriptor(descriptor, mappings), visible);
            return av == null ? null : new RemappingAnnotationVisitor(av, mappings);
        }
    }

    private static final class RemappingMethodVisitor extends MethodVisitor {
        private final Map<String, String> mappings;

        RemappingMethodVisitor(MethodVisitor mv, Map<String, String> mappings) {
            super(Opcodes.ASM9, mv);
            this.mappings = mappings;
        }

        @Override
        public AnnotationVisitor visitAnnotationDefault() {
            AnnotationVisitor av = super.visitAnnotationDefault();
            return av == null ? null : new RemappingAnnotationVisitor(av, mappings);
        }

        @Override
        public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
            AnnotationVisitor av = super.visitAnnotation(mapDescriptor(descriptor, mappings), visible);
            return av == null ? null : new RemappingAnnotationVisitor(av, mappings);
        }

        @Override
        public AnnotationVisitor visitTypeAnnotation(
                int typeRef, TypePath typePath, String descriptor, boolean visible) {
            AnnotationVisitor av =
                    super.visitTypeAnnotation(
                            typeRef, typePath, mapDescriptor(descriptor, mappings), visible);
            return av == null ? null : new RemappingAnnotationVisitor(av, mappings);
        }

        @Override
        public AnnotationVisitor visitParameterAnnotation(
                int parameter, String descriptor, boolean visible) {
            AnnotationVisitor av =
                    super.visitParameterAnnotation(
                            parameter, mapDescriptor(descriptor, mappings), visible);
            return av == null ? null : new RemappingAnnotationVisitor(av, mappings);
        }

        @Override
        public void visitFrame(
                int type, int numLocal, Object[] local, int numStack, Object[] stack) {
            super.visitFrame(
                    type,
                    numLocal,
                    mapFrameTypes(numLocal, local, mappings),
                    numStack,
                    mapFrameTypes(numStack, stack, mappings));
        }

        @Override
        public void visitTypeInsn(int opcode, String type) {
            super.visitTypeInsn(opcode, mapInternalName(type, mappings));
        }

        @Override
        public void visitFieldInsn(int opcode, String owner, String name, String descriptor) {
            super.visitFieldInsn(
                    opcode,
                    mapInternalName(owner, mappings),
                    name,
                    mapDescriptor(descriptor, mappings));
        }

        @Override
        public void visitMethodInsn(
                int opcode, String owner, String name, String descriptor, boolean isInterface) {
            super.visitMethodInsn(
                    opcode,
                    mapInternalName(owner, mappings),
                    name,
                    mapDescriptor(descriptor, mappings),
                    isInterface);
        }

        @Override
        public void visitInvokeDynamicInsn(
                String name,
                String descriptor,
                Handle bootstrapMethodHandle,
                Object... bootstrapMethodArguments) {
            Object[] mappedArgs = new Object[bootstrapMethodArguments.length];
            for (int i = 0; i < bootstrapMethodArguments.length; i++) {
                mappedArgs[i] = mapValue(bootstrapMethodArguments[i], mappings);
            }
            super.visitInvokeDynamicInsn(
                    name,
                    mapDescriptor(descriptor, mappings),
                    mapHandle(bootstrapMethodHandle, mappings),
                    mappedArgs);
        }

        @Override
        public void visitLdcInsn(Object value) {
            super.visitLdcInsn(mapValue(value, mappings));
        }

        @Override
        public void visitMultiANewArrayInsn(String descriptor, int numDimensions) {
            super.visitMultiANewArrayInsn(mapDescriptor(descriptor, mappings), numDimensions);
        }

        @Override
        public AnnotationVisitor visitInsnAnnotation(
                int typeRef, TypePath typePath, String descriptor, boolean visible) {
            AnnotationVisitor av =
                    super.visitInsnAnnotation(
                            typeRef, typePath, mapDescriptor(descriptor, mappings), visible);
            return av == null ? null : new RemappingAnnotationVisitor(av, mappings);
        }

        @Override
        public void visitTryCatchBlock(Label start, Label end, Label handler, String type) {
            super.visitTryCatchBlock(start, end, handler, mapInternalName(type, mappings));
        }

        @Override
        public AnnotationVisitor visitTryCatchAnnotation(
                int typeRef, TypePath typePath, String descriptor, boolean visible) {
            AnnotationVisitor av =
                    super.visitTryCatchAnnotation(
                            typeRef, typePath, mapDescriptor(descriptor, mappings), visible);
            return av == null ? null : new RemappingAnnotationVisitor(av, mappings);
        }

        @Override
        public void visitLocalVariable(
                String name,
                String descriptor,
                String signature,
                Label start,
                Label end,
                int index) {
            super.visitLocalVariable(
                    name,
                    mapDescriptor(descriptor, mappings),
                    mapSignature(signature, mappings),
                    start,
                    end,
                    index);
        }

        @Override
        public AnnotationVisitor visitLocalVariableAnnotation(
                int typeRef,
                TypePath typePath,
                Label[] start,
                Label[] end,
                int[] index,
                String descriptor,
                boolean visible) {
            AnnotationVisitor av =
                    super.visitLocalVariableAnnotation(
                            typeRef,
                            typePath,
                            start,
                            end,
                            index,
                            mapDescriptor(descriptor, mappings),
                            visible);
            return av == null ? null : new RemappingAnnotationVisitor(av, mappings);
        }
    }

    private static final class RemappingAnnotationVisitor extends AnnotationVisitor {
        private final Map<String, String> mappings;

        RemappingAnnotationVisitor(AnnotationVisitor av, Map<String, String> mappings) {
            super(Opcodes.ASM9, av);
            this.mappings = mappings;
        }

        @Override
        public void visit(String name, Object value) {
            super.visit(name, mapValue(value, mappings));
        }

        @Override
        public void visitEnum(String name, String descriptor, String value) {
            super.visitEnum(name, mapDescriptor(descriptor, mappings), value);
        }

        @Override
        public AnnotationVisitor visitAnnotation(String name, String descriptor) {
            AnnotationVisitor av =
                    super.visitAnnotation(name, mapDescriptor(descriptor, mappings));
            return av == null ? null : new RemappingAnnotationVisitor(av, mappings);
        }

        @Override
        public AnnotationVisitor visitArray(String name) {
            AnnotationVisitor av = super.visitArray(name);
            return av == null ? null : new RemappingAnnotationVisitor(av, mappings);
        }
    }
}
