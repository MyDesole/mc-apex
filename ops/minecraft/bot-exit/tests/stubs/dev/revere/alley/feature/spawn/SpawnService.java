package dev.revere.alley.feature.spawn;
import org.bukkit.Location;
import org.bukkit.entity.Player;
public interface SpawnService extends dev.revere.alley.bootstrap.lifecycle.Service {
 void updateSpawnLocation(Location location);
 void teleportToSpawn(Player player);
}
