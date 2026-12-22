package dev.revere.alley.feature.hotbar;
import org.bukkit.entity.Player;
public interface HotbarService extends dev.revere.alley.bootstrap.lifecycle.Service {
 void applyHotbarItems(Player player);
}
