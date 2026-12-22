import java.nio.file.*;
import java.util.zip.ZipFile;
import jdk.internal.org.objectweb.asm.*;

public final class PatchVoidBiomes implements Opcodes {
    public static void main(String[] args) throws Exception {
        String entry="dev/revere/alley/feature/arena/internal/ArenaServiceImpl.class";
        byte[] source;
        try(ZipFile jar=new ZipFile(args[0])){
            source=jar.getInputStream(jar.getEntry(entry)).readAllBytes();
        }
        ClassReader reader=new ClassReader(source);
        ClassWriter writer=new ClassWriter(reader,ClassWriter.COMPUTE_MAXS);
        int[] hooks={0};
        reader.accept(new ClassVisitor(ASM7,writer){
            @Override public MethodVisitor visitMethod(int access,String name,String desc,String sig,String[] ex){
                MethodVisitor original=super.visitMethod(access,name,desc,sig,ex);
                if(!name.equals("initializeTemporaryWorld")||!desc.equals("()V"))return original;
                return new MethodVisitor(ASM7,original){
                    @Override public void visitMethodInsn(int op,String owner,String name,String desc,boolean iface){
                        if(op==INVOKEVIRTUAL&&owner.equals("org/bukkit/WorldCreator")&&name.equals("createWorld")&&desc.equals("()Lorg/bukkit/World;")){
                            super.visitFieldInsn(GETSTATIC,"org/bukkit/WorldType","FLAT","Lorg/bukkit/WorldType;");
                            super.visitMethodInsn(INVOKEVIRTUAL,owner,"type","(Lorg/bukkit/WorldType;)Lorg/bukkit/WorldCreator;",false);
                            super.visitLdcInsn("3;0;1;");
                            super.visitMethodInsn(INVOKEVIRTUAL,owner,"generatorSettings","(Ljava/lang/String;)Lorg/bukkit/WorldCreator;",false);
                            hooks[0]++;
                        }
                        super.visitMethodInsn(op,owner,name,desc,iface);
                    }
                };
            }
        },0);
        if(hooks[0]!=1)throw new IllegalStateException("Unexpected world creation hook count: "+hooks[0]);
        Path target=Path.of(args[1]).resolve(entry);Files.createDirectories(target.getParent());Files.write(target,writer.toByteArray());
    }
}
