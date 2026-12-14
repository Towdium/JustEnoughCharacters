package dev.vfyjxf.gradle;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;

/**
 * Lightweight Java agent attached exclusively to ForgeGradle 7's forked {@code minecraft-mavenizer}
 * JVM by {@link ForgeGradleProxyPlugin}.
 *
 * <p>{@code net.minecraftforge.util.download.DownloadUtilsImpl} (Java 11+ multi-release entry)
 * creates its {@code java.net.http.HttpClient} with a hardcoded 5-second timeout and without
 * explicitly calling {@code .proxy(ProxySelector.getDefault())}. Over high-latency or proxied
 * connections, TLS handshakes regularly exceed 5 seconds and fail with
 * {@code HttpConnectTimeoutException}. This agent raises that timeout (default 60s, configurable
 * via {@code -Dfg7.download.timeoutSeconds}) and ensures {@code ProxySelector.getDefault()} is
 * wired into the client builder.
 */
public final class MavenizerProxyAgent {

    private static final String TARGET_INTERNAL_NAME = "net/minecraftforge/util/download/DownloadUtilsImpl";
    private static final long DEFAULT_TIMEOUT_SECONDS = 60L;

    private MavenizerProxyAgent() {}

    public static void premain(String agentArgs, Instrumentation inst) {
        long timeoutSeconds = parseTimeoutSeconds();
        inst.addTransformer(new ClassFileTransformer() {
            @Override
            public byte[] transform(
                    ClassLoader loader,
                    String className,
                    Class<?> classBeingRedefined,
                    ProtectionDomain protectionDomain,
                    byte[] classfileBuffer
            ) {
                if (!TARGET_INTERNAL_NAME.equals(className)) {
                    return null;
                }
                return patchDownloadUtilsImpl(classfileBuffer, timeoutSeconds);
            }
        });
    }

    private static long parseTimeoutSeconds() {
        String raw = System.getProperty("fg7.download.timeoutSeconds");
        if (raw != null && !raw.isEmpty()) {
            try {
                long parsed = Long.parseLong(raw.trim());
                if (parsed > 0L) return parsed;
            } catch (NumberFormatException ignored) {
            }
        }
        return DEFAULT_TIMEOUT_SECONDS;
    }

    private static byte[] patchDownloadUtilsImpl(byte[] bytecode, long timeoutSeconds) {
        ClassReader reader = new ClassReader(bytecode);
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        ClassVisitor visitor = new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                MethodVisitor mv = super.visitMethod(access, name, descriptor, signature, exceptions);
                if ("<clinit>".equals(name)) {
                    return new ClinitPatcher(mv, timeoutSeconds);
                }
                return mv;
            }
        };
        reader.accept(visitor, 0);
        return writer.toByteArray();
    }

    private static final class ClinitPatcher extends MethodVisitor {

        private final long timeoutSeconds;
        private boolean sawFiveLong;

        ClinitPatcher(MethodVisitor mv, long timeoutSeconds) {
            super(Opcodes.ASM9, mv);
            this.timeoutSeconds = timeoutSeconds;
        }

        @Override
        public void visitLdcInsn(Object value) {
            if (Long.valueOf(5L).equals(value)) {
                sawFiveLong = true;
                return;
            }
            flushPendingFive();
            super.visitLdcInsn(value);
        }

        @Override
        public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean isInterface) {
            if (sawFiveLong
                    && opcode == Opcodes.INVOKESTATIC
                    && "java/time/Duration".equals(owner)
                    && "ofSeconds".equals(name)
                    && "(J)Ljava/time/Duration;".equals(descriptor)) {
                sawFiveLong = false;
                super.visitLdcInsn(timeoutSeconds);
                super.visitMethodInsn(opcode, owner, name, descriptor, isInterface);
                return;
            }
            flushPendingFive();
            super.visitMethodInsn(opcode, owner, name, descriptor, isInterface);
            if (opcode == Opcodes.INVOKESTATIC
                    && "java/net/http/HttpClient".equals(owner)
                    && "newBuilder".equals(name)
                    && "()Ljava/net/http/HttpClient$Builder;".equals(descriptor)) {
                super.visitMethodInsn(
                        Opcodes.INVOKESTATIC,
                        "java/net/ProxySelector",
                        "getDefault",
                        "()Ljava/net/ProxySelector;",
                        false
                );
                super.visitMethodInsn(
                        Opcodes.INVOKEINTERFACE,
                        "java/net/http/HttpClient$Builder",
                        "proxy",
                        "(Ljava/net/ProxySelector;)Ljava/net/http/HttpClient$Builder;",
                        true
                );
            }
        }

        @Override
        public void visitInsn(int opcode) {
            flushPendingFive();
            super.visitInsn(opcode);
        }

        @Override
        public void visitIntInsn(int opcode, int operand) {
            flushPendingFive();
            super.visitIntInsn(opcode, operand);
        }

        @Override
        public void visitVarInsn(int opcode, int varIndex) {
            flushPendingFive();
            super.visitVarInsn(opcode, varIndex);
        }

        @Override
        public void visitTypeInsn(int opcode, String type) {
            flushPendingFive();
            super.visitTypeInsn(opcode, type);
        }

        @Override
        public void visitFieldInsn(int opcode, String owner, String name, String descriptor) {
            flushPendingFive();
            super.visitFieldInsn(opcode, owner, name, descriptor);
        }

        @Override
        public void visitJumpInsn(int opcode, Label label) {
            flushPendingFive();
            super.visitJumpInsn(opcode, label);
        }

        @Override
        public void visitEnd() {
            flushPendingFive();
            super.visitEnd();
        }

        private void flushPendingFive() {
            if (sawFiveLong) {
                sawFiveLong = false;
                super.visitLdcInsn(5L);
            }
        }
    }
}
