import java.io.*;
import java.nio.file.*;
import java.lang.instrument.*;
import java.security.MessageDigest;
import java.util.*;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

public final class ActivateBudget {
 static final String[] NAMES={
  "com.windpvp.windspigot.async.entitytracker.MultithreadedEntityTracker",
  "com.andrei1058.bedwars.maprestore.internal.InternalAdapter"
 };
 public static void agentmain(String directory,Instrumentation instrumentation) {
  Path root=Path.of(directory);
  Plugin owner=Bukkit.getPluginManager().getPlugin("ApexTierTests");
  if(owner==null)owner=Bukkit.getPluginManager().getPlugin("BudgetProbe");
  if(owner==null)throw new IllegalStateException("No scheduler owner");
  Bukkit.getScheduler().runTask(owner,()->activate(root,instrumentation));
 }
 static String hash(byte[] bytes)throws Exception{
  return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
 }
 static void activate(Path root,Instrumentation inst) {
  boolean applied=false;
  Plugin helper=null;
  ClassDefinition[] originals=null;
  try {
   String mode=Files.readString(root.resolve("mode")).trim();
   if(!Set.of("apply","rollback").contains(mode))throw new IllegalArgumentException(mode);
   if(!inst.isRedefineClassesSupported())throw new IllegalStateException("Class redefinition unavailable");
   var config=Class.forName("com.windpvp.windspigot.config.WindSpigotConfig");
   if(config.getField("fullAsyncTracking").getBoolean(null))throw new IllegalStateException("Full async tracking requires a separate review");
   ClassDefinition[] candidates=new ClassDefinition[NAMES.length];
   originals=new ClassDefinition[NAMES.length];
   for(int i=0;i<NAMES.length;i++){
    Class<?> target=null;
    for(Class<?> type:inst.getAllLoadedClasses())if(type.getName().equals(NAMES[i])){
     if(target!=null)throw new IllegalStateException("Multiple class loaders: "+NAMES[i]);
     target=type;
    }
    if(target==null||!inst.isModifiableClass(target))throw new IllegalStateException("Unmodifiable target "+NAMES[i]);
    String entry=NAMES[i].replace('.','/')+".class";
    byte[] before=Files.readAllBytes(root.resolve("original").resolve(entry));
    if(mode.equals("apply")){
     try(InputStream input=target.getClassLoader().getResourceAsStream(entry)){
      if(input==null||!hash(input.readAllBytes()).equals(hash(before)))throw new IllegalStateException("Runtime resource changed: "+entry);
     }
    }
    originals[i]=new ClassDefinition(target,before);
    candidates[i]=new ClassDefinition(target,Files.readAllBytes(root.resolve(mode.equals("apply")?"classes":"original").resolve(entry)));
   }
   long start=System.nanoTime();
   inst.redefineClasses(candidates);
   applied=true;
   long redefineMillis=(System.nanoTime()-start)/1_000_000;
   if(mode.equals("apply")){
    if(Bukkit.getPluginManager().getPlugin("ApexBwChunkBudget")!=null)throw new IllegalStateException("Helper already loaded");
    helper=Bukkit.getPluginManager().loadPlugin(root.resolve("ApexBwChunkBudget.jar").toFile());
    if(helper==null)throw new IllegalStateException("Helper did not load");
    Bukkit.getPluginManager().enablePlugin(helper);
    if(!helper.isEnabled())throw new IllegalStateException("Helper did not enable");
   }else{
    helper=Bukkit.getPluginManager().getPlugin("ApexBwChunkBudget");
    if(helper!=null)Bukkit.getPluginManager().disablePlugin(helper);
   }
   Files.writeString(root.resolve("result.txt"),"BUDGET_"+mode.toUpperCase()+"_PASS\nredefine_ms="+redefineMillis+"\n");
  }catch(Throwable failure){
   if(applied&&originals!=null){
    try{inst.redefineClasses(originals);}catch(Throwable rollback){failure.addSuppressed(rollback);}
   }
   if(helper!=null&&helper.isEnabled())Bukkit.getPluginManager().disablePlugin(helper);
   try(StringWriter s=new StringWriter();PrintWriter out=new PrintWriter(s)){
    failure.printStackTrace(out);out.flush();Files.writeString(root.resolve("result.txt"),"BUDGET_FAIL\n"+s);
   }catch(IOException ignored){}
  }
 }
}
