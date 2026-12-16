import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassVisitor;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.MethodVisitor;
import jdk.internal.org.objectweb.asm.Opcodes;

public final class PatchAttackReach {
    private static final String NMS = "net/minecraft/server/v1_8_R3/";

    public static void main(String[] args) throws Exception {
        byte[] source;
        try (ZipFile jar = new ZipFile(args[0])) {
            source = jar.getInputStream(jar.getEntry(NMS + "PlayerConnection.class")).readAllBytes();
        }

        ClassReader reader = new ClassReader(source);
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        int[] replacements = {0};
        reader.accept(new ClassVisitor(Opcodes.ASM7, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor,
                    String signature, String[] exceptions) {
                MethodVisitor visitor = super.visitMethod(access, name, descriptor, signature, exceptions);
                if (!name.equals("a") || !descriptor.equals("(L" + NMS + "PacketPlayInUseEntity;)V")) {
                    return visitor;
                }

                return new MethodVisitor(Opcodes.ASM7, visitor) {
                    @Override
                    public void visitMethodInsn(int opcode, String owner, String method, String type, boolean iface) {
                        if (opcode == Opcodes.INVOKEVIRTUAL && owner.equals(NMS + "EntityPlayer")
                                && method.equals("distanceSqrdAccurate") && type.equals("(L" + NMS + "Entity;)D")) {
                            replacements[0]++;
                            super.visitVarInsn(Opcodes.ALOAD, 1);
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, NMS + "ApexAttackReach", "distanceSquared",
                                    "(L" + NMS + "EntityPlayer;L" + NMS + "Entity;L" + NMS + "PacketPlayInUseEntity;)D", false);
                            return;
                        }
                        super.visitMethodInsn(opcode, owner, method, type, iface);
                    }
                };
            }
        }, 0);

        if (replacements[0] != 1) {
            throw new IllegalStateException("Expected one reach check, found " + replacements[0]);
        }
        Path destination = Path.of(args[1], NMS + "PlayerConnection.class");
        Files.createDirectories(destination.getParent());
        Files.write(destination, writer.toByteArray());
    }
}
