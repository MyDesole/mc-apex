import java.lang.instrument.Instrumentation;
import java.lang.reflect.*;
import java.io.*;
import java.util.*;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
public class RecoveryProbe {
 static Object field(Object p,String name)throws Exception{Field f=p.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(p);}
 public static void agentmain(String path,Instrumentation inst){Plugin p=Bukkit.getPluginManager().getPlugin("ApexRift");Bukkit.getScheduler().runTask(p,()->{
 try(PrintWriter out=new PrintWriter(path,"UTF-8")){
 if(path.endsWith("recover.txt")){Map<?,?> builders=(Map<?,?>)field(p,"builders");Method off=p.getClass().getDeclaredMethod("buildOff",org.bukkit.entity.Player.class);off.setAccessible(true);for(Object id:new ArrayList<Object>(builders.keySet())){org.bukkit.entity.Player player=Bukkit.getPlayer((UUID)id);if(player!=null){off.invoke(p,player);player.sendMessage("§dGemRush §8» §fСтроительство выключено для запуска матчей. Карта сохранена.");}}Bukkit.getWorld("apex_rift").save();out.println("BUILD_MODE_DISABLED_AND_WORLD_SAVED");}
 for(String name:new String[]{"builders","queues","selectedQueues","teamChoices","confirmedClasses","matches"})out.println(name+"="+field(p,name));
 for(org.bukkit.entity.Player player:Bukkit.getOnlinePlayers())out.println(player.getUniqueId()+" "+player.getName()+" world="+player.getWorld().getName());
 }catch(Exception e){e.printStackTrace();}
 });}
}
