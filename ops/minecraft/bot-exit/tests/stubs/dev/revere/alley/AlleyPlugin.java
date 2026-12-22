package dev.revere.alley;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import dev.revere.alley.bootstrap.lifecycle.Service;
import dev.revere.alley.feature.spawn.SpawnService;
import dev.revere.alley.feature.hotbar.HotbarService;
public final class AlleyPlugin {
 private static final AlleyPlugin INSTANCE=new AlleyPlugin();
 private Location spawn;
 public static AlleyPlugin getInstance(){return INSTANCE;}
 public Service getService(Class<?> type){
  if(type==SpawnService.class)return new SpawnService(){
   public void updateSpawnLocation(Location l){spawn=l;}
   public void teleportToSpawn(Player p){if(!p.teleport(spawn))throw new AssertionError("teleport cancelled");}
  };
  if(type==HotbarService.class)return new HotbarService(){
   public void applyHotbarItems(Player p){p.getInventory().setItem(0,new ItemStack(Material.COMPASS));}
  };
  throw new IllegalArgumentException(type.getName());
 }
}
