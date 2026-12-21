package ru.mcapex.diagnostics;
import java.lang.instrument.Instrumentation;
import java.io.*;
import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemStack;
/** One-shot read-only check on the server thread; no event handlers or gameplay changes. */
public final class ModesHealth {
 static Object call(Object object,String method)throws Exception{return object.getClass().getMethod(method).invoke(object);}
 static Object service(String name)throws Exception{
  Object alley=Bukkit.getPluginManager().getPlugin("Alley");
  Class<?> type=Class.forName("dev.revere.alley.feature."+name,true,alley.getClass().getClassLoader());
  return alley.getClass().getMethod("getService",Class.class).invoke(alley,type);
 }
 public static void agentmain(String output,Instrumentation instrumentation){
  Bukkit.getScheduler().runTask(Bukkit.getPluginManager().getPlugin("Alley"),()->{
   try(PrintWriter out=new PrintWriter(new OutputStreamWriter(new FileOutputStream(output),"UTF-8"),true)){
    org.bukkit.plugin.Plugin modes=Bukkit.getPluginManager().getPlugin("ApexBuildModes");
    out.println("PLUGIN version="+modes.getDescription().getVersion()+" enabled="+modes.isEnabled());
    Object kits=service("kit.KitService");Object soup=kits.getClass().getMethod("getKit",String.class).invoke(kits,"Soup");
    long soups=java.util.Arrays.stream((ItemStack[])call(soup,"getItems")).filter(i->i!=null && i.getType()==org.bukkit.Material.MUSHROOM_SOUP).mapToInt(i->i.getAmount()).sum();
    int queues=0;for(Object queue:(java.util.Collection<?>)call(service("queue.QueueService"),"getQueues"))if(call(queue,"getKit")==soup)queues++;
    out.println("SOUP enabled="+call(soup,"isEnabled")+" soups="+soups+" queues="+queues);
    Object arenas=service("arena.ArenaService");
    for(String name:new String[]{"Waves","Autumn"}){Object arena=arenas.getClass().getMethod("getArenaByName",String.class).invoke(arenas,name);out.println("ARENA "+name+" enabled="+call(arena,"isEnabled")+" soup="+((java.util.Collection<?>)call(arena,"getKits")).contains("Soup"));}
    java.lang.reflect.Field field=modes.getClass().getDeclaredField("boxingCounter");field.setAccessible(true);Object counter=field.get(modes);
    java.lang.reflect.Field replaced=counter.getClass().getDeclaredField("replaced");replaced.setAccessible(true);
    out.println("BOXING nativeHandlersReplaced="+((java.util.List<?>)replaced.get(counter)).size());
    if(!modes.isEnabled() || !Boolean.TRUE.equals(call(soup,"isEnabled")) || soups!=35 || queues==0)throw new IllegalStateException("Modes health failed");
    out.println("MODES_HEALTH_PASS");
   }catch(Throwable failure){failure.printStackTrace();}
  });
 }
}
