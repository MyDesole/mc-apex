import java.nio.file.*;
import java.util.zip.ZipFile;
import jdk.internal.org.objectweb.asm.*;

public final class PatchBudget implements Opcodes {
 static void patch(Path jar,Path output,String entry,boolean tracker)throws Exception{
  byte[] bytes;
  try(ZipFile zip=new ZipFile(jar.toFile())){bytes=zip.getInputStream(zip.getEntry(entry)).readAllBytes();}
  ClassReader reader=new ClassReader(bytes);
  ClassWriter writer=new ClassWriter(reader,ClassWriter.COMPUTE_MAXS);
  int[] calls={0},branches={0};
  reader.accept(new ClassVisitor(ASM7,writer){
   @Override public MethodVisitor visitMethod(int a,String n,String d,String s,String[] ex){
    MethodVisitor original=super.visitMethod(a,n,d,s,ex);
    if(tracker&&(!n.equals("updatePlayers")||!d.equals("()V")))return original;
    if(!tracker&&!n.equals("lambda$onEnable$1"))return original;
    return new MethodVisitor(ASM7,original){
     boolean compare;
     @Override public void visitMethodInsn(int op,String owner,String name,String desc,boolean iface){
      if(tracker&&op==INVOKEINTERFACE&&owner.equals("java/util/Set")&&name.equals("isEmpty")&&desc.equals("()Z")){
       super.visitMethodInsn(INVOKEINTERFACE,owner,"size","()I",true);
       super.visitIntInsn(BIPUSH,64);compare=true;calls[0]++;return;
      }
      if(!tracker&&op==INVOKEINTERFACE&&owner.equals("org/bukkit/World")&&name.equals("setKeepSpawnInMemory")&&desc.equals("(Z)V")){
       // Keep the world's configured setting; do not synchronously pin 25x25 chunks.
       super.visitInsn(POP2);calls[0]++;return;
      }
      super.visitMethodInsn(op,owner,name,desc,iface);
     }
     @Override public void visitJumpInsn(int op,Label target){
      if(compare){
       if(op!=IFEQ)throw new IllegalStateException("Unexpected tracker branch "+op);
       super.visitJumpInsn(IF_ICMPGT,target);compare=false;branches[0]++;return;
      }
      super.visitJumpInsn(op,target);
     }
    };
   }
  },0);
  if(calls[0]!=1||(tracker&&branches[0]!=1))throw new IllegalStateException("Unexpected patch hooks");
  Path target=output.resolve(entry);Files.createDirectories(target.getParent());Files.write(target,writer.toByteArray());
 }
 public static void main(String[] args)throws Exception{
  patch(Path.of(args[0]),Path.of(args[2]),"com/windpvp/windspigot/async/entitytracker/MultithreadedEntityTracker.class",true);
  patch(Path.of(args[1]),Path.of(args[2]),"com/andrei1058/bedwars/maprestore/internal/InternalAdapter.class",false);
 }
}
