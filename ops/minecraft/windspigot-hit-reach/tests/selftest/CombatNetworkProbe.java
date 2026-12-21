import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.command.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import com.windpvp.windspigot.config.WindSpigotConfig;
public class CombatNetworkProbe extends JavaPlugin implements Listener {
 int epoch; long lastTick;
 public void onEnable(){
  WindSpigotConfig.improvedHitDetection=true;
  WindSpigotConfig.maxReachSqrd=12.25;
  Bukkit.getPluginManager().registerEvents(this,this);
  Bukkit.getScheduler().runTaskTimer(this,()->{
   long now=System.nanoTime();
   if(lastTick!=0 && now-lastTick>75000000L)getLogger().info("TEST_TICK_GAP ms="+((now-lastTick)/1000000.0));
   lastTick=now;
  },1,1);
 }
 public boolean onCommand(CommandSender s,Command c,String label,String[] args){
  final int run=++epoch;
  if(args[2].equals("tickstall")){
   for(long delay:new long[]{65,85,105})Bukkit.getScheduler().runTaskLater(this,()->{
    if(epoch!=run)return;
    getLogger().info("SCRIPTED_TICK_STALL 110ms");
    try{Thread.sleep(110);}catch(InterruptedException e){Thread.currentThread().interrupt();}
   },delay);
  }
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
   {
    Player a=(Player)e.getDamager(),v=(Player)e.getEntity();
    getLogger().info("NETWORK_DAMAGE "+a.getName()+" damage="+e.getFinalDamage()+" attackerZ="+a.getLocation().getZ()+" targetServerZ="+v.getLocation().getZ()+" noDamageTicks="+v.getNoDamageTicks());
   }
 }
}
