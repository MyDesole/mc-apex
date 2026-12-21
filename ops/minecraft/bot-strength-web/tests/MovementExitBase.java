package ru.mcapex.tiertests;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.plugin.java.JavaPlugin;
import java.lang.reflect.*;
import java.util.*;
import java.util.function.Consumer;
public class MovementExitBase extends JavaPlugin {
 void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 Object field(Object o,String n)throws Exception{Field f=o.getClass().getDeclaredField(n);f.setAccessible(true);return f.get(o);}
 void set(Object o,String n,Object v)throws Exception{Field f=o.getClass().getDeclaredField(n);f.setAccessible(true);f.set(o,v);}
 public boolean onCommand(CommandSender sender,Command cmd,String label,String[] args){
  try{
   Player p=Bukkit.getPlayerExact("SocialViewer");check(p!=null,"missing player");
   Class<?> unsafeClass=Class.forName("sun.misc.Unsafe");Field uf=unsafeClass.getDeclaredField("theUnsafe");uf.setAccessible(true);Object unsafe=uf.get(null);
   ApexTierTests outer=(ApexTierTests)unsafeClass.getMethod("allocateInstance",Class.class).invoke(unsafe,ApexTierTests.class);
   Hub hub=new Hub(outer);set(outer,"hub",hub);
   Location lobby=new Location(p.getWorld(),50,10,50);
   set(hub,"duels",lobby);
   Class<?> callback=Class.forName("ru.mcapex.tiertests.ApexTierTests$3");Constructor<?> cc=callback.getDeclaredConstructors()[0];cc.setAccessible(true);
   Consumer<Player> returnToLobby=(Consumer<Player>)cc.newInstance(outer);
   BotDuel duel=new BotDuel(this,returnToLobby);set(duel,"social",new BotSocial(this));
   Class<?> sess=Class.forName("ru.mcapex.tiertests.BotDuel$Sess"),lv=Class.forName("ru.mcapex.tiertests.BotDuel$Level"),kit=Class.forName("ru.mcapex.tiertests.BotDuel$Kit");
   Field level=lv.getDeclaredField("T5");level.setAccessible(true);Constructor<?> ctor=sess.getDeclaredConstructors()[0];ctor.setAccessible(true);
   for(String command:new String[]{"/l","/leave","/hub","/lobby","/spawnhub","/bot leave","/bot exit"}){
    p.teleport(new Location(p.getWorld(),0,10,0));p.getInventory().setItem(0,new org.bukkit.inventory.ItemStack(Material.DIAMOND_SWORD));
    Object session=ctor.newInstance(duel,p,level.get(null),kit.getEnumConstants()[0],p.getWorld());
    Map<UUID,Object> sessions=(Map<UUID,Object>)field(duel,"sessions");sessions.put(p.getUniqueId(),session);
    PlayerCommandPreprocessEvent event=new PlayerCommandPreprocessEvent(p,command);
    duel.onCommand(event);
    check(event.isCancelled(),"command must be consumed "+command);
    check(!duel.active(p),"bot session left "+command);
    check(p.getLocation().distanceSquared(lobby)<0.01,"not teleported "+command);
    check(p.getInventory().getItem(0).getType()==Material.COMPASS,"lobby hotbar "+command);
   }
   getLogger().info("BOT_EXIT_PASS seven commands, actual production callback, native teleport, inventory reset and session cleanup");
  }catch(Throwable e){e.printStackTrace();getLogger().severe("BOT_EXIT_FAIL "+e);}
  return true;
 }
}
