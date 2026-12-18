import static jdk.internal.org.objectweb.asm.Opcodes.*;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.*;
import java.util.zip.ZipFile;
import jdk.internal.org.objectweb.asm.*;

public final class PatchIdleTicks {
    private static final String NMS="net/minecraft/server/v1_8_R3/";
    private static final String BOX="L"+NMS+"AxisAlignedBB;";
    private static final String LIST="Ljava/util/List;";
    private static final String TICK_LIST="gnu/trove/map/hash/TLongShortHashMap";

    public static void main(String[] args) throws Exception {
        Path input=Path.of(args[0]), output=Path.of(args[1]);
        try (ZipFile source=new ZipFile(input.toFile());
             URLClassLoader types=new URLClassLoader(new URL[]{input.toUri().toURL()})) {
            patch(source,output,types,"WorldServer","h",true);
            patch(source,output,types,"EntityArmorStand","bL",false);
        }
    }

    private static void patch(ZipFile source,Path output,ClassLoader types,String type,String method,boolean chunks) throws Exception {
        String entry=NMS+type+".class";
        ClassReader reader=new ClassReader(source.getInputStream(source.getEntry(entry)));
        ClassWriter writer=new ClassWriter(reader,ClassWriter.COMPUTE_FRAMES) {
            @Override protected ClassLoader getClassLoader(){return types;}
        };
        int[] hooks={0};
        reader.accept(new ClassVisitor(ASM7,writer) {
            @Override public MethodVisitor visitMethod(int access,String name,String desc,String sig,String[] exceptions) {
                MethodVisitor visitor=super.visitMethod(access,name,desc,sig,exceptions);
                if (!name.equals(method)||!desc.equals("()V"))return visitor;
                return new MethodVisitor(ASM7,visitor) {
                    private boolean loadArmorStand;

                    @Override public void visitVarInsn(int opcode,int index) {
                        if (!chunks && opcode==ALOAD && index==0 && loadArmorStand) {
                            super.visitLdcInsn(Type.getObjectType(NMS+"EntityMinecartAbstract"));
                            loadArmorStand=false;
                        } else super.visitVarInsn(opcode,index);
                    }

                    @Override public void visitFieldInsn(int opcode,String owner,String name,String desc) {
                        super.visitFieldInsn(opcode,owner,name,desc);
                        if (!chunks && opcode==GETFIELD && name.equals("world") && desc.equals("L"+NMS+"World;")) loadArmorStand=true;
                    }

                    @Override public void visitMethodInsn(int opcode,String owner,String name,String desc,boolean iface) {
                        if (!chunks && opcode==INVOKEVIRTUAL && owner.equals(NMS+"World") && name.equals("getEntities")
                                && desc.equals("(L"+NMS+"Entity;"+BOX+")"+LIST)) {
                            super.visitMethodInsn(INVOKEVIRTUAL,owner,"a","(Ljava/lang/Class;"+BOX+")"+LIST,false);
                            hooks[0]++;
                            return;
                        }
                        super.visitMethodInsn(opcode,owner,name,desc,iface);
                        if (chunks && opcode==INVOKESPECIAL && owner.equals(NMS+"World") && name.equals("h") && desc.equals("()V")) {
                            Label nonEmpty=new Label();
                            super.visitVarInsn(ALOAD,0);
                            super.visitFieldInsn(GETFIELD,NMS+"WorldServer","chunkTickList","L"+TICK_LIST+";");
                            super.visitMethodInsn(INVOKEVIRTUAL,TICK_LIST,"isEmpty","()Z",false);
                            super.visitJumpInsn(IFEQ,nonEmpty);
                            super.visitInsn(RETURN);
                            super.visitLabel(nonEmpty);
                            hooks[0]++;
                        }
                    }
                };
            }
        },0);
        if(hooks[0]!=1)throw new IllegalStateException("Unexpected patch count in "+type+": "+hooks[0]);
        Path file=output.resolve(entry);
        Files.createDirectories(file.getParent());
        Files.write(file,writer.toByteArray());
    }
}
