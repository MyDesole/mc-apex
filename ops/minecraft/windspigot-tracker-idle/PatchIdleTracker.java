import static jdk.internal.org.objectweb.asm.Opcodes.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassVisitor;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.Label;
import jdk.internal.org.objectweb.asm.MethodVisitor;

public final class PatchIdleTracker {
    private static final String TRACKER = "com/windpvp/windspigot/async/entitytracker/MultithreadedEntityTracker";
    private static final String BASE = "net/minecraft/server/v1_8_R3/EntityTracker";

    public static void main(String[] args) throws Exception {
        byte[] source;
        try (ZipFile jar = new ZipFile(args[0])) {
            source = jar.getInputStream(jar.getEntry(TRACKER + ".class")).readAllBytes();
        }

        ClassReader reader = new ClassReader(source);
        if (!BASE.equals(reader.getSuperName())) throw new IllegalStateException("Unexpected tracker superclass");
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        int[] edits = {0, 0};

        reader.accept(new ClassVisitor(ASM7, writer) {
            @Override public MethodVisitor visitMethod(int access, String name, String descriptor,
                                                        String signature, String[] exceptions) {
                MethodVisitor method = super.visitMethod(access, name, descriptor, signature, exceptions);
                if (!name.equals("updatePlayers") || !descriptor.equals("()V")) return method;
                edits[0]++;
                return new MethodVisitor(ASM7, method) {
                    @Override public void visitCode() {
                        super.visitCode();
                        Label populated = new Label();
                        super.visitVarInsn(ALOAD, 0);
                        super.visitFieldInsn(GETFIELD, TRACKER, "c", "Ljava/util/Set;");
                        super.visitMethodInsn(INVOKEINTERFACE, "java/util/Set", "isEmpty", "()Z", true);
                        super.visitJumpInsn(IFEQ, populated);
                        // The parent still flushes queued packets, but submits no worker tasks.
                        super.visitVarInsn(ALOAD, 0);
                        super.visitMethodInsn(INVOKESPECIAL, BASE, "updatePlayers", "()V", false);
                        super.visitInsn(RETURN);
                        super.visitLabel(populated);
                        super.visitFrame(F_SAME, 0, null, 0, null);
                    }

                    @Override public void visitMethodInsn(int opcode, String owner, String name,
                                                          String descriptor, boolean isInterface) {
                        if (owner.equals(BASE) && name.equals("updatePlayers")) edits[1]++;
                        super.visitMethodInsn(opcode, owner, name, descriptor, isInterface);
                    }
                };
            }
        }, 0);

        if (edits[0] != 1 || edits[1] != 0) throw new IllegalStateException("Unexpected tracker baseline");
        Files.write(Path.of(args[1]), writer.toByteArray());
    }
}
