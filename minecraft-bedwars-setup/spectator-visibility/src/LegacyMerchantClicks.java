package local.bedwarsfix;

import com.andrei1058.bedwars.api.BedWars;
import com.andrei1058.bedwars.api.arena.GameState;
import com.andrei1058.bedwars.api.arena.IArena;
import com.andrei1058.bedwars.api.arena.team.ITeam;
import com.viaversion.viaversion.api.Via;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.util.Vector;

final class LegacyMerchantClicks implements Listener {
    private final BedWars bedWars;

    LegacyMerchantClicks(BedWars bedWars) {
        this.bedWars = bedWars;
    }

    // BedWars cancels plain entity clicks at NORMAL to suppress vanilla trading.
    // 1.7 has no interact-at packet, which is what its menu listeners consume.
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void interact(PlayerInteractEntityEvent event) {
        if (event instanceof PlayerInteractAtEntityEvent || !(event.getRightClicked() instanceof Villager)) {
            return;
        }

        Player player = event.getPlayer();
        IArena arena = bedWars.getArenaUtil().getArenaByPlayer(player);
        if (arena == null || arena.getStatus() != GameState.playing || player.isDead()
                || !arena.isPlayer(player) || arena.isSpectator(player) || arena.isReSpawning(player)) {
            return;
        }

        int protocol = Via.getAPI().getPlayerVersion(player.getUniqueId());
        if (protocol != 4 && protocol != 5) {
            return;
        }

        Location clicked = event.getRightClicked().getLocation();
        for (ITeam team : arena.getTeams()) {
            if (sameBlock(clicked, team.getShop()) || sameBlock(clicked, team.getTeamUpgrades())) {
                PlayerInteractAtEntityEvent menuClick =
                        new PlayerInteractAtEntityEvent(player, event.getRightClicked(), new Vector());
                Bukkit.getPluginManager().callEvent(menuClick);
                if (menuClick.isCancelled()) event.setCancelled(true);
                return;
            }
        }
    }

    private boolean sameBlock(Location clicked, Location merchant) {
        return merchant != null && clicked.getWorld().equals(merchant.getWorld())
                && clicked.getBlockX() == merchant.getBlockX()
                && clicked.getBlockY() == merchant.getBlockY()
                && clicked.getBlockZ() == merchant.getBlockZ();
    }
}
