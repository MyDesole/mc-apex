import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
public class PatchVisibility {
 public static void main(String[] args)throws Exception{
  final String entry="ru/mcapex/tiertests/AlleyGate.class";
  try(ZipFile src=new ZipFile(args[0]);ZipOutputStream dst=new ZipOutputStream(Files.newOutputStream(Paths.get(args[1])))){
   Enumeration<? extends ZipEntry> it=src.entries();
   while(it.hasMoreElements()){
    ZipEntry e=it.nextElement();byte[] bytes=src.getInputStream(e).readAllBytes();
    if(e.getName().equals(entry)){
     ClassReader reader=new ClassReader(bytes);ClassWriter writer=new ClassWriter(reader,ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS);
     final int[] changes={0};
     reader.accept(new ClassVisitor(Opcodes.ASM9,writer){
      public MethodVisitor visitMethod(int access,String name,String desc,String sig,String[] exceptions){
       MethodVisitor method=super.visitMethod(access,name,desc,sig,exceptions);
       if(!name.equals("syncVisibility"))return method;
       return new MethodVisitor(Opcodes.ASM9,method){
        public void visitMethodInsn(int opcode,String owner,String name,String descriptor,boolean iface){
         if(owner.equals("org/bukkit/entity/Player")&&name.equals("showPlayer")){
          changes[0]++;Label skip=new Label(),done=new Label();
          super.visitInsn(Opcodes.DUP2);super.visitInsn(Opcodes.POP);
          super.visitMethodInsn(Opcodes.INVOKEINTERFACE,"org/bukkit/entity/Player","getWorld","()Lorg/bukkit/World;",true);
          super.visitMethodInsn(Opcodes.INVOKEINTERFACE,"org/bukkit/World","getName","()Ljava/lang/String;",true);
          super.visitLdcInsn("apex_rift");super.visitMethodInsn(Opcodes.INVOKEVIRTUAL,"java/lang/String","equals","(Ljava/lang/Object;)Z",false);
          super.visitJumpInsn(Opcodes.IFNE,skip);
          super.visitMethodInsn(opcode,owner,name,descriptor,iface);super.visitJumpInsn(Opcodes.GOTO,done);
          super.visitLabel(skip);super.visitInsn(Opcodes.POP2);super.visitLabel(done);
         }else super.visitMethodInsn(opcode,owner,name,descriptor,iface);
        }
       };
      }
     },0);
     if(changes[0]!=1)throw new IllegalStateException("Expected exactly one visibility restoration, got "+changes[0]);
     bytes=writer.toByteArray();Files.write(Paths.get(args[2]),bytes);
    }
    dst.putNextEntry(new ZipEntry(e.getName()));dst.write(bytes);dst.closeEntry();
   }
  }
 }
}
