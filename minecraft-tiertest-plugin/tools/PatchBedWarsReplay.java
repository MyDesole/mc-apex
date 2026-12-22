import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;
import jdk.internal.org.objectweb.asm.*;
import static jdk.internal.org.objectweb.asm.Opcodes.*;

public final class PatchBedWarsReplay {
    private static final String PKG="ru/mcapex/tiertests/";

    public static void main(String[] args) throws Exception {
        try (ZipFile source=new ZipFile(args[0])) {
            patch(source,Path.of(args[1]),"ApexTierTests",true);
            patch(source,Path.of(args[1]),"FastBridge",false);
        }
    }

    private static void patch(ZipFile source,Path output,String type,boolean lifecycle) throws Exception {
        String entry=PKG+type+".class";
        ClassReader reader=new ClassReader(source.getInputStream(source.getEntry(entry)));
        ClassWriter writer=new ClassWriter(reader,ClassWriter.COMPUTE_MAXS);
        int[] edits={0};
        reader.accept(new ClassVisitor(ASM7,writer) {
            @Override
            public MethodVisitor visitMethod(int access,String name,String desc,String signature,String[] exceptions) {
                MethodVisitor next=super.visitMethod(access,name,desc,signature,exceptions);
                if (!desc.equals("()V")) return next;
                if (lifecycle && name.equals("onEnable")) {
                    return new MethodVisitor(ASM7,next) {
                        @Override public void visitInsn(int opcode) {
                            if (opcode==RETURN) {
                                super.visitVarInsn(ALOAD,0);
                                super.visitMethodInsn(INVOKESTATIC,PKG+"BwReplays","enable","(Lorg/bukkit/plugin/java/JavaPlugin;)V",false);
                                edits[0]++;
                            }
                            super.visitInsn(opcode);
                        }
                    };
                }
                if (lifecycle && name.equals("onDisable") || !lifecycle && name.equals("sample")) {
                    return new MethodVisitor(ASM7,next) {
                        @Override public void visitCode() {
                            super.visitCode();
                            if (lifecycle) {
                                super.visitMethodInsn(INVOKESTATIC,PKG+"BwReplays","disable","()V",false);
                            } else {
                                super.visitVarInsn(ALOAD,0);
                                super.visitFieldInsn(GETFIELD,PKG+"FastBridge","hud","L"+PKG+"FbHud;");
                                super.visitMethodInsn(INVOKESTATIC,PKG+"FbHud","repair","(L"+PKG+"FbHud;)V",false);
                            }
                            edits[0]++;
                        }
                    };
                }
                return next;
            }
        },0);
        if (edits[0]!=(lifecycle?2:1)) throw new IllegalStateException("Unexpected replay hook count in "+type+": "+edits[0]);
        Files.write(output.resolve(entry),writer.toByteArray());
    }
}
