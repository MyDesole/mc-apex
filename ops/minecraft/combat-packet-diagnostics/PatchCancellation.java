import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;
import jdk.internal.org.objectweb.asm.*;

public final class PatchCancellation {
    private static final String EVENT = "ac/grim/grimac/shaded/com/github/retrooper/packetevents/event/ProtocolPacketEvent";

    public static void main(String[] args) throws Exception {
        try (ZipFile source = new ZipFile(args[0])) {
            var reader = new ClassReader(source.getInputStream(source.getEntry(EVENT + ".class")));
            var writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            int[] changes = {0};
            reader.accept(new ClassVisitor(Opcodes.ASM8, writer) {
                @Override public MethodVisitor visitMethod(int access, String name, String descriptor,
                        String signature, String[] exceptions) {
                    var original = super.visitMethod(access, name, descriptor, signature, exceptions);
                    if (!name.equals("setCancelled") || !descriptor.equals("(Z)V")) return original;
                    changes[0]++;
                    return new MethodVisitor(Opcodes.ASM8, original) {
                        @Override public void visitCode() {
                            super.visitCode();
                            visitVarInsn(Opcodes.ALOAD, 0);
                            visitVarInsn(Opcodes.ILOAD, 1);
                            visitMethodInsn(Opcodes.INVOKESTATIC, "AttackCancellation", "record", "(L" + EVENT + ";Z)V", false);
                        }
                    };
                }
            }, 0);
            if (changes[0] != 1) throw new IllegalStateException("Expected exactly one cancellation setter");
            Path out = Path.of(args[1], EVENT + ".class");
            Files.createDirectories(out.getParent());
            Files.write(out, writer.toByteArray());
        }
    }
}
