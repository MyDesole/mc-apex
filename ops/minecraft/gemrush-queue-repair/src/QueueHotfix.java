import java.lang.instrument.*;
import java.nio.file.*;
import java.util.jar.*;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
public class QueueHotfix {
 public static void agentmain(String directory,Instrumentation inst)throws Exception{
  Plugin plugin=Bukkit.getPluginManager().getPlugin("ApexRift");
  Class<?> type=plugin.getClass();
  if(!type.getName().equals("ru.mcapex.rift.ApexRift")||!plugin.isEnabled())throw new IllegalStateException("Unexpected plugin");
  byte[] bytes;
  try(JarFile jar=new JarFile(directory+"/ApexRift.jar")){try(java.io.InputStream in=jar.getInputStream(jar.getJarEntry("ru/mcapex/rift/ApexRift.class"))){java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1)out.write(buffer,0,n);bytes=out.toByteArray();}}
  inst.redefineClasses(new ClassDefinition(type,bytes));
  Bukkit.getScheduler().runTask(plugin,()->{
   try{Bukkit.dispatchCommand(Bukkit.getConsoleSender(),"gemrush admin status");Files.write(Paths.get(directory,"applied.txt"),"QUEUE_HOTFIX_APPLIED_NO_RESTART\n".getBytes("UTF-8"));}
   catch(Exception failure){failure.printStackTrace();}
  });
 }
}
