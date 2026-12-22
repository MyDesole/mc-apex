import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;

import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassVisitor;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.Label;
import jdk.internal.org.objectweb.asm.MethodVisitor;
import jdk.internal.org.objectweb.asm.Opcodes;

public final class PatchRejoinTab implements Opcodes {
    private static final String OWNER = "com/andrei1058/bedwars/sidebar/BwTabList";
    private static final String TEAM = "com/andrei1058/bedwars/api/arena/team/ITeam";
    private static final String DESC = "(L" + TEAM + ";Ljava/lang/String;)Ljava/lang/String;";

    public static void main(String[] args) throws Exception {
        byte[] source;
        try (ZipFile jar = new ZipFile(args[0])) {
            source = jar.getInputStream(jar.getEntry(OWNER + ".class")).readAllBytes();
        }

        ClassReader reader = new ClassReader(source);
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        int[] methods = {0};
        reader.accept(new ClassVisitor(ASM7, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                MethodVisitor method = super.visitMethod(access, name, descriptor, signature, exceptions);
                if (!DESC.equals(descriptor) || !("getPlayerTabIdentifierAliveInTeam".equals(name)
                        || "getPlayerTabIdentifierEliminatedInTeam".equals(name))) {
                    return method;
                }
                methods[0]++;
                return new MethodVisitor(ASM7, method) {
                    @Override
                    public void visitCode() {
                        super.visitCode();
                        Label hasTeam = new Label();
                        visitVarInsn(ALOAD, 1);
                        visitJumpInsn(IFNONNULL, hasTeam);
                        visitVarInsn(ALOAD, 0);
                        visitInsn(ACONST_NULL);
                        visitVarInsn(ALOAD, 2);
                        visitMethodInsn(INVOKESPECIAL, OWNER, "getPlayerTabIdentifierSpectator", DESC, false);
                        visitInsn(ARETURN);
                        visitLabel(hasTeam);
                        visitFrame(F_NEW, 3, new Object[]{OWNER, TEAM, "java/lang/String"}, 0, null);
                    }
                };
            }
        }, ClassReader.EXPAND_FRAMES);
        if (methods[0] != 2) throw new IllegalStateException("Expected two team TAB formatters");
        Files.write(Path.of(args[1]), writer.toByteArray());
    }
}
