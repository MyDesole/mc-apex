import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;

import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassVisitor;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.Label;
import jdk.internal.org.objectweb.asm.MethodVisitor;
import jdk.internal.org.objectweb.asm.Opcodes;

public final class PatchActiveLogin implements Opcodes {
    private static final String NMS = "net/minecraft/server/v1_8_R3/";
    private static final String PLAYER_LIST = NMS + "PlayerList";
    private static final String LOGIN = NMS + "LoginListener";
    private static final String PROFILE = "com/mojang/authlib/GameProfile";
    private static final String ATTEMPT = "(L" + LOGIN + ";L" + PROFILE + ";Ljava/lang/String;)L" + NMS + "EntityPlayer;";

    public static void main(String[] args) throws Exception {
        byte[] source;
        try (ZipFile jar = new ZipFile(args[0])) {
            source = jar.getInputStream(jar.getEntry(PLAYER_LIST + ".class")).readAllBytes();
        }

        ClassReader reader = new ClassReader(source);
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        int[] methods = {0};
        reader.accept(new ClassVisitor(ASM7, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
                MethodVisitor method = super.visitMethod(access, name, desc, signature, exceptions);
                if (!"attemptLogin".equals(name) || !ATTEMPT.equals(desc)) return method;
                methods[0]++;
                return new MethodVisitor(ASM7, method) {
                    @Override
                    public void visitCode() {
                        super.visitCode();
                        Label occupied = new Label();
                        Label available = new Label();

                        visitVarInsn(ALOAD, 0);
                        visitFieldInsn(GETFIELD, PLAYER_LIST, "playersByName", "Ljava/util/Map;");
                        visitVarInsn(ALOAD, 2);
                        visitMethodInsn(INVOKEVIRTUAL, PROFILE, "getName", "()Ljava/lang/String;", false);
                        visitMethodInsn(INVOKEINTERFACE, "java/util/Map", "containsKey", "(Ljava/lang/Object;)Z", true);
                        visitJumpInsn(IFNE, occupied);

                        visitVarInsn(ALOAD, 0);
                        visitFieldInsn(GETFIELD, PLAYER_LIST, "uuidMap", "Ljava/util/Map;");
                        visitVarInsn(ALOAD, 2);
                        visitMethodInsn(INVOKESTATIC, NMS + "EntityHuman", "a", "(L" + PROFILE + ";)Ljava/util/UUID;", false);
                        visitMethodInsn(INVOKEINTERFACE, "java/util/Map", "containsKey", "(Ljava/lang/Object;)Z", true);
                        visitJumpInsn(IFEQ, available);

                        visitLabel(occupied);
                        Object[] locals = {PLAYER_LIST, LOGIN, PROFILE, "java/lang/String"};
                        visitFrame(F_NEW, locals.length, locals, 0, null);
                        visitVarInsn(ALOAD, 1);
                        visitLdcInsn("Этот аккаунт уже на сервере. Если соединение оборвалось, попробуй зайти чуть позже.");
                        visitMethodInsn(INVOKEVIRTUAL, LOGIN, "disconnect", "(Ljava/lang/String;)V", false);
                        visitInsn(ACONST_NULL);
                        visitInsn(ARETURN);

                        visitLabel(available);
                        visitFrame(F_NEW, locals.length, locals, 0, null);
                    }
                };
            }
        }, ClassReader.EXPAND_FRAMES);

        if (methods[0] != 1) throw new IllegalStateException("Expected one PlayerList.attemptLogin method");
        Files.write(Path.of(args[1]), writer.toByteArray());
    }
}
