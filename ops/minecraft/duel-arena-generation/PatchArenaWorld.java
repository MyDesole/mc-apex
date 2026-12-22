import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassVisitor;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.Label;
import jdk.internal.org.objectweb.asm.MethodVisitor;
import jdk.internal.org.objectweb.asm.Opcodes;

public final class PatchArenaWorld {
    private static final String CLASS = "dev/revere/alley/feature/arena/internal/ArenaServiceImpl.class";
    private static final String SCHEMATIC_CLASS =
            "dev/revere/alley/feature/arena/schematic/internal/ArenaSchematicServiceImpl.class";
    private static final String ARENA = "Ldev/revere/alley/feature/arena/internal/types/StandAloneArena;";
    private static final String WORLD_CREATOR = "org/bukkit/WorldCreator";

    public static void main(String[] args) throws Exception {
        try (ZipFile jar = new ZipFile(args[0])) {
            var reader = new ClassReader(jar.getInputStream(jar.getEntry(CLASS)));
            var writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            int[] changes = {0};
            reader.accept(new ClassVisitor(Opcodes.ASM8, writer) {
                @Override public MethodVisitor visitMethod(int access, String name, String descriptor,
                        String signature, String[] exceptions) {
                    var original = super.visitMethod(access, name, descriptor, signature, exceptions);
                    if (!name.equals("initializeTemporaryWorld") || !descriptor.equals("()V")) return original;
                    return new MethodVisitor(Opcodes.ASM8, original) {
                        @Override public void visitMethodInsn(int opcode, String owner, String method,
                                String signature, boolean iface) {
                            if (opcode == Opcodes.INVOKEVIRTUAL && owner.equals(WORLD_CREATOR)
                                    && method.equals("createWorld") && signature.equals("()Lorg/bukkit/World;")) {
                                super.visitFieldInsn(Opcodes.GETSTATIC, "org/bukkit/WorldType", "FLAT", "Lorg/bukkit/WorldType;");
                                super.visitMethodInsn(Opcodes.INVOKEVIRTUAL, WORLD_CREATOR, "type",
                                        "(Lorg/bukkit/WorldType;)Lorg/bukkit/WorldCreator;", false);
                                changes[0]++;
                            }
                            super.visitMethodInsn(opcode, owner, method, signature, iface);
                        }
                    };
                }
            }, 0);
            if (changes[0] != 1) throw new IllegalStateException("Expected exactly one temporary world creation");
            Path out = Path.of(args[1], CLASS);
            Files.createDirectories(out.getParent());
            Files.write(out, writer.toByteArray());
            patchCleanup(jar, Path.of(args[1]));
        }
    }

    private static void patchCleanup(ZipFile jar, Path classes) throws Exception {
        var reader = new ClassReader(jar.getInputStream(jar.getEntry(SCHEMATIC_CLASS)));
        var writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        int[] changes = {0};
        reader.accept(new ClassVisitor(Opcodes.ASM8, writer) {
            @Override public MethodVisitor visitMethod(int access, String name, String descriptor,
                    String signature, String[] exceptions) {
                var original = super.visitMethod(access, name, descriptor, signature, exceptions);
                if (!name.equals("delete") || !descriptor.equals("(" + ARENA + ")V")) return original;
                return new MethodVisitor(Opcodes.ASM8, original) {
                    @Override public void visitCode() {
                        super.visitCode();
                        var originalCleanup = new Label();
                        super.visitVarInsn(Opcodes.ALOAD, 1);
                        super.visitMethodInsn(Opcodes.INVOKESTATIC,
                                "dev/revere/alley/feature/arena/schematic/internal/TemporaryArenaCleanup",
                                "enqueue", "(" + ARENA + ")Z", false);
                        super.visitJumpInsn(Opcodes.IFEQ, originalCleanup);
                        super.visitInsn(Opcodes.RETURN);
                        super.visitLabel(originalCleanup);
                        super.visitFrame(Opcodes.F_SAME, 0, null, 0, null);
                        changes[0]++;
                    }
                };
            }
        }, 0);
        if (changes[0] != 1) throw new IllegalStateException("Expected exactly one schematic cleanup method");
        Path output = classes.resolve(SCHEMATIC_CLASS);
        Files.createDirectories(output.getParent());
        Files.write(output, writer.toByteArray());
    }

}
