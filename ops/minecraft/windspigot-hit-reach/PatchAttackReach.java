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
        boolean reachAlreadyPatched = Boolean.parseBoolean(args[2]);
        int[] reachChecks = {0};
        int[] teleportResets = {0};
        reader.accept(new ClassVisitor(Opcodes.ASM7, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor,
                    String signature, String[] exceptions) {
                MethodVisitor visitor = super.visitMethod(access, name, descriptor, signature, exceptions);
                if (name.equals("internalTeleport") && descriptor.equals("(DDDFFLjava/util/Set;)V")) {
                    return resetHistoryAfterTeleport(visitor, teleportResets);
                }
                if (reachAlreadyPatched || !name.equals("a") || !descriptor.equals("(L" + NMS + "PacketPlayInUseEntity;)V")) {
                    return visitor;
                }

                return new MethodVisitor(Opcodes.ASM7, visitor) {
                    @Override
                    public void visitMethodInsn(int opcode, String owner, String method, String type, boolean iface) {
                        if (opcode == Opcodes.INVOKEVIRTUAL && owner.equals(NMS + "EntityPlayer")
                                && method.equals("distanceSqrdAccurate") && type.equals("(L" + NMS + "Entity;)D")) {
                            reachChecks[0]++;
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

        int expectedReachChecks = reachAlreadyPatched ? 0 : 1;
        if (reachChecks[0] != expectedReachChecks || teleportResets[0] != 1) {
            throw new IllegalStateException("Unexpected update sites: reach=" + reachChecks[0] + ", teleport=" + teleportResets[0]);
        }
        Path destination = Path.of(args[1], NMS + "PlayerConnection.class");
        Files.createDirectories(destination.getParent());
        Files.write(destination, writer.toByteArray());
    }

    private static MethodVisitor resetHistoryAfterTeleport(MethodVisitor visitor, int[] resets) {
        return new MethodVisitor(Opcodes.ASM7, visitor) {
            @Override
            public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean iface) {
                super.visitMethodInsn(opcode, owner, name, descriptor, iface);
                if (opcode == Opcodes.INVOKEVIRTUAL && owner.equals(NMS + "EntityPlayer")
                        && name.equals("setLocation") && descriptor.equals("(DDDFF)V")) {
                    resets[0]++;
                    super.visitVarInsn(Opcodes.ALOAD, 0);
                    super.visitFieldInsn(Opcodes.GETFIELD, NMS + "PlayerConnection", "player", "L" + NMS + "EntityPlayer;");
                    super.visitMethodInsn(Opcodes.INVOKESTATIC, NMS + "ApexAttackReach", "resetPositionHistory",
                            "(L" + NMS + "EntityPlayer;)V", false);
                }
            }
        };
    }
}
