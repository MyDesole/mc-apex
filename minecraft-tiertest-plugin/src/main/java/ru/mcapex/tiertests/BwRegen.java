package ru.mcapex.tiertests;

import com.andrei1058.bedwars.api.BedWars;
import com.andrei1058.bedwars.api.arena.GameState;
import com.andrei1058.bedwars.api.arena.IArena;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Регенерация здоровья в BedWars (в том числе на арене клановых войн).
 *
 * Без неё после драки у игрока остаётся половина здоровья и нечем лечиться. Если игрок на арене в игре, жив и не наблюдатель,
 * и ему несколько секунд никто не наносил урон, он получает по половине сердца каждые ~1,5 секунды до полного здоровья.
 * Лечение ставится прямо в здоровье, поэтому не зависит от голода и от чужих запретов естественной регенерации.
 */
final class BwRegen implements Listener {
    /** Тишина после последнего урона до начала лечения (тики) и период лечения (тики). */
    private static final long QUIET_MS = 4000L, PERIOD_TICKS = 30L;

    private final Plugin plugin;
    private final Map<UUID, Long> lastHurt = new HashMap<UUID, Long>();

    BwRegen(Plugin plugin) {
        this.plugin = plugin;
    }

    void start() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            public void run() {
                tick();
            }
        }, 40L, PERIOD_TICKS);
        plugin.getLogger().info("BwRegen: лечение в BedWars включено (полсердца раз в 1,5 с после 4 с без урона)");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player) lastHurt.put(e.getEntity().getUniqueId(), System.currentTimeMillis());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        lastHurt.remove(e.getPlayer().getUniqueId());
    }

    private void tick() {
        RegisteredServiceProvider<BedWars> r = Bukkit.getServicesManager().getRegistration(BedWars.class);
        if (r == null) return;
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!BwTab.arenaWorld(p.getWorld().getName()) || p.isDead() || p.getHealth() >= p.getMaxHealth()) continue;
            try {
                IArena a = r.getProvider().getArenaUtil().getArenaByPlayer(p);
                if (a == null || a.getStatus() != GameState.playing || !a.isPlayer(p) || a.isReSpawning(p)) continue;
            } catch (Throwable t) {
                continue;
            }
            Long h = lastHurt.get(p.getUniqueId());
            if (h != null && now - h < QUIET_MS) continue;
            p.setHealth(Math.min(p.getMaxHealth(), p.getHealth() + 1.0));
        }
    }
}
