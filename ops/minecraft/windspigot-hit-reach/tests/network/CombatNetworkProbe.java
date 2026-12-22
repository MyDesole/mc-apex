import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.command.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import com.windpvp.windspigot.config.WindSpigotConfig;
public class CombatNetworkProbe extends JavaPlugin implements Listener {
 public void onEnable(){
  WindSpigotConfig.improvedHitDetection=true;
  WindSpigotConfig.maxReachSqrd=12.25;
  Bukkit.getPluginManager().registerEvents(this,this);
 }
 public boolean onCommand(CommandSender s,Command c,String label,String[] args){
  World w=Bukkit.getWorlds().get(0);
  for(int x=98;x<=103;x++)for(int z=98;z<=150;z++)for(int y=64;y<=68;y++)
   w.getBlockAt(x,y,z).setType(y==64||(args[2].equals("wall")&&x==102)?Material.STONE:Material.AIR);
  Player a=Bukkit.getPlayerExact("NetAttacker"),v=Bukkit.getPlayerExact("NetTarget");
  for(Player p:new Player[]{a,v}){p.setGameMode(GameMode.SURVIVAL);p.getInventory().clear();p.getInventory().setArmorContents(null);p.setHealth(20);p.setFoodLevel(20);}
  a.teleport(new Location(w,100.5,65,100.5,0,0));v.teleport(new Location(w,100.5,65,102.95,0,0));
  ((CraftPlayer)a).getHandle().ping=Integer.parseInt(args[0]);
  ((CraftPlayer)v).getHandle().ping=Integer.parseInt(args[1]);
  getLogger().info("NETWORK_READY "+args[0]+"/"+args[1]+" "+args[2]);return true;
 }
 @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void hit(EntityDamageByEntityEvent e){
  if(e.getDamager() instanceof Player&&e.getEntity() instanceof Player)
   getLogger().info("NETWORK_DAMAGE "+e.getDamager().getName()+" "+e.getFinalDamage());
 }
}
