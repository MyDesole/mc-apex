import java.nio.file.*;
import java.util.zip.ZipFile;
import jdk.internal.org.objectweb.asm.*;

public final class PatchPacketEvent {
    private static final String PKG = "ac/grim/grimac/shaded/com/github/retrooper/packetevents/event/";
    private static final String TYPE = PKG + "ProtocolPacketEvent";

    public static void main(String[] args) throws Exception {
        try (ZipFile jar = new ZipFile(args[0]); var in = jar.getInputStream(jar.getEntry(TYPE + ".class"))) {
            var reader = new ClassReader(in);
            var writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            int[] changed = {0};
            reader.accept(new ClassVisitor(Opcodes.ASM8, writer) {
                @Override public MethodVisitor visitMethod(int access, String name, String descriptor,
                        String signature, String[] errors) {
                    var original = super.visitMethod(access, name, descriptor, signature, errors);
                    if (!name.equals("setCancelled") || !descriptor.equals("(Z)V")) return original;
                    changed[0]++;
                    return new MethodVisitor(Opcodes.ASM8, original) {
                        @Override public void visitCode() {
                            super.visitCode();
                            visitVarInsn(Opcodes.ALOAD, 0);
                            visitVarInsn(Opcodes.ILOAD, 1);
                            visitMethodInsn(Opcodes.INVOKESTATIC, PKG + "CancelledInteraction", "observe",
                                    "(L" + TYPE + ";Z)V", false);
                        }
                    };
                }
            }, 0);
            if (changed[0] != 1) throw new IllegalStateException("Cancellation setter changed");
            Files.write(Path.of(args[1]), writer.toByteArray());
        }
    }
}
