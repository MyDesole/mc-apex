import static jdk.internal.org.objectweb.asm.Opcodes.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassVisitor;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.MethodVisitor;

public final class PatchGenerator {
    static final String ORE = "com/andrei1058/bedwars/arena/OreGenerator";
    private static final String HOOK = "com/andrei1058/bedwars/arena/GeneratorSplit";

    public static void main(String[] args) throws Exception {
        byte[] source;
        try (ZipFile jar = new ZipFile(args[0])) {
            source = jar.getInputStream(jar.getEntry(ORE + ".class")).readAllBytes();
        }

        ClassReader reader = new ClassReader(source);
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        int[] edits = new int[2];
        reader.accept(new ClassVisitor(ASM7, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor,
                                             String signature, String[] exceptions) {
                MethodVisitor method = super.visitMethod(access, name, descriptor, signature, exceptions);
                if (name.equals("spawn") && descriptor.equals("()V")) {
                    return new MethodVisitor(ASM7, method) {
                        private boolean builtInSplit;

                        @Override
                        public void visitLdcInsn(Object value) {
                            builtInSplit = "enable-gen-split".equals(value);
                            super.visitLdcInsn(value);
                        }

                        @Override
                        public void visitMethodInsn(int opcode, String owner, String methodName,
                                                    String desc, boolean isInterface) {
                            if (builtInSplit && owner.equals("org/bukkit/configuration/file/FileConfiguration")
                                    && methodName.equals("getBoolean") && desc.equals("(Ljava/lang/String;)Z")) {
                                super.visitInsn(POP2);
                                super.visitInsn(ICONST_0);
                                edits[0]++;
                            } else {
                                super.visitMethodInsn(opcode, owner, methodName, desc, isInterface);
                            }
                            builtInSplit = false;
                        }
                    };
                }
                if (!name.equals("dropItem") || !descriptor.equals("(Lorg/bukkit/Location;I)V")) {
                    return method;
                }
                return new MethodVisitor(ASM7, method) {
                    @Override
                    public void visitMethodInsn(int opcode, String owner, String methodName,
                                                String desc, boolean isInterface) {
                        super.visitMethodInsn(opcode, owner, methodName, desc, isInterface);
                        if (owner.equals("org/bukkit/World") && methodName.equals("dropItem")
                                && desc.equals("(Lorg/bukkit/Location;Lorg/bukkit/inventory/ItemStack;)Lorg/bukkit/entity/Item;")) {
                            super.visitInsn(DUP);
                            super.visitVarInsn(ALOAD, 0);
                            super.visitMethodInsn(INVOKESTATIC, HOOK, "mark",
                                    "(Lorg/bukkit/entity/Item;Lcom/andrei1058/bedwars/api/arena/generator/IGenerator;)V", false);
                            edits[1]++;
                        }
                    }
                };
            }
        }, 0);
        if (edits[0] != 1 || edits[1] != 1) {
            throw new IllegalStateException("Expected exactly one spawn and one drop hook");
        }
        Files.write(Path.of(args[1]).resolve(ORE + ".class"), writer.toByteArray());
    }
}
