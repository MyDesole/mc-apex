import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import jdk.internal.org.objectweb.asm.*;
public final class PatchTrace {
 public static void main(String[] args)throws Exception {
  int[] count={0};
  try(ZipFile z=new ZipFile(args[0]);ZipOutputStream out=new ZipOutputStream(Files.newOutputStream(Path.of(args[1])))){
   for(ZipEntry e:Collections.list(z.entries())){
    byte[] b=z.getInputStream(e).readAllBytes();
    if(e.getName().equals("net/minecraft/server/v1_8_R3/PlayerConnection.class")){
     ClassReader r=new ClassReader(b);ClassWriter w=new ClassWriter(r,0);
     r.accept(new ClassVisitor(Opcodes.ASM8,w){
      public MethodVisitor visitMethod(int a,String n,String d,String s,String[] x){
       return new MethodVisitor(Opcodes.ASM8,super.visitMethod(a,n,d,s,x)){
        public void visitMethodInsn(int op,String owner,String name,String desc,boolean itf){
         if(owner.equals("net/minecraft/server/v1_8_R3/EntityPlayer")&&name.equals("attack")&&desc.equals("(Lnet/minecraft/server/v1_8_R3/Entity;)V")){
          super.visitMethodInsn(Opcodes.INVOKESTATIC,"net/minecraft/server/v1_8_R3/CombatAttemptTrace","attack","(Lnet/minecraft/server/v1_8_R3/EntityPlayer;Lnet/minecraft/server/v1_8_R3/Entity;)V",false);count[0]++;
         } else super.visitMethodInsn(op,owner,name,desc,itf);
        }
       };
      }
     },0);b=w.toByteArray();
    }
    out.putNextEntry(new ZipEntry(e.getName()));out.write(b);out.closeEntry();
   }
   String p="net/minecraft/server/v1_8_R3/CombatAttemptTrace.class";
   out.putNextEntry(new ZipEntry(p));out.write(Files.readAllBytes(Path.of(args[2],p)));out.closeEntry();
  }
  if(count[0]!=1)throw new AssertionError("Unexpected attack sites "+count[0]);
 }
}
