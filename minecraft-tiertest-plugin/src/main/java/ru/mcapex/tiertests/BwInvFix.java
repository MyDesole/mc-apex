package ru.mcapex.tiertests;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.plugin.RegisteredListener;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Предметы в BedWars: когда установка блока отменена, клиент уже уменьшил стак у себя и узнаёт правду
 * только при открытии любого меню. После отмены принудительно пересылаем инвентарь, а в лог пишем,
 * кто отменил (первые записи), чтобы найти виновника.
 */
final class BwInvFix implements Listener {
    private final JavaPlugin plugin;
    private int logLeft = 15;

    BwInvFix(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    void start() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    private static boolean bw(Player p) {
        return p.getWorld().getName().startsWith("bw_");
    }

    private void resend(final Player p) {
        Bukkit.getScheduler().runTask(plugin, new Runnable() {
            public void run() {
                if (p.isOnline()) p.updateInventory();
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlace(BlockPlaceEvent e) {
        Player p = e.getPlayer();
        if (!bw(p) || !e.isCancelled()) return;
        resend(p);
        if (logLeft > 0) {
            logLeft--;
            StringBuilder sb = new StringBuilder();
            for (RegisteredListener rl : BlockPlaceEvent.getHandlerList().getRegisteredListeners()) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(rl.getPlugin().getName()).append(':').append(rl.getPriority());
            }
            plugin.getLogger().info("BwInvFix: установка блока отменена у " + p.getName() + " в " + p.getWorld().getName()
                    + " (" + e.getBlock().getX() + "," + e.getBlock().getY() + "," + e.getBlock().getZ() + "); слушатели: " + sb);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (!bw(p) || !e.isCancelled() || e.getItem() == null) return;
        if (e.getItem().getType().isBlock()) resend(p);
    }
}
