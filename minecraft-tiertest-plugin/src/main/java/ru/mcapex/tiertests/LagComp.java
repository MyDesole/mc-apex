package ru.mcapex.tiertests;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Компенсация лагов для ударов.
 *
 * Жёсткий лимит дальности WindSpigot (max-reach) сравнивает позиции «сейчас», но клиент бьёт по картинке,
 * которая устарела на пинг. Поэтому честные удары на дистанции 3 блока при пинге 80-150 мс режутся.
 * Здесь лимит WindSpigot ослаблен до ванильного, а удар проверяем по истории позиций цели за время пинга:
 * достаточно, чтобы цель была в пределах досягаемости хотя бы в одной из недавних позиций.
 */
final class LagComp implements Listener, CommandExecutor {
    /** Сколько последних тиков позиций храним (1,5 секунды). */
    private static final int HISTORY = 30;
    /** Базовая досягаемость клиента 1.8 до границы хитбокса плюс запас на округления. */
    private static final double BASE_REACH = 3.35;
    /** Предел, выше которого удар не пропускаем никогда. */
    private static final double HARD_CAP = 4.6;

    private final JavaPlugin plugin;
    private final Map<UUID, ArrayDeque<double[]>> history = new HashMap<UUID, ArrayDeque<double[]>>();
    private long accepted, rescued, rejected;

    LagComp(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    void start() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        plugin.getCommand("pvpstat").setExecutor(this);
        Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            public void run() {
                record();
            }
        }, 1L, 1L);
    }

    private void record() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            ArrayDeque<double[]> h = history.get(p.getUniqueId());
            if (h == null) {
                h = new ArrayDeque<double[]>();
                history.put(p.getUniqueId(), h);
            }
            org.bukkit.Location l = p.getLocation();
            double[] cur = new double[]{l.getX(), l.getY(), l.getZ(), l.getWorld().hashCode()};
            h.addFirst(cur);
            while (h.size() > HISTORY) h.removeLast();
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        history.remove(e.getPlayer().getUniqueId());
    }

    static int ping(Player p) {
        return ((CraftPlayer) p).getHandle().ping;
    }

    /** Расстояние от точки до хитбокса игрока (0,6 x 1,8) с центром основания в (x, y, z). */
    static double distToBox(double ex, double ey, double ez, double x, double y, double z) {
        double dx = Math.max(Math.max(x - 0.3 - ex, 0), ex - (x + 0.3));
        double dy = Math.max(Math.max(y - ey, 0), ey - (y + 1.8));
        double dz = Math.max(Math.max(z - 0.3 - ez, 0), ez - (z + 0.3));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player)) return;
        Entity victim = e.getEntity();
        if (!(victim instanceof Player)) return;
        Player a = (Player) e.getDamager();
        Player v = (Player) victim;
        if (!a.getWorld().equals(v.getWorld())) return;

        org.bukkit.Location el = a.getEyeLocation();
        double now = distToBox(el.getX(), el.getY(), el.getZ(), v.getLocation().getX(), v.getLocation().getY(), v.getLocation().getZ());
        int ticks = Math.min(HISTORY - 1, ping(a) / 50 + 2);
        // клиент ещё и сам двигался: даём запас пропорционально задержке
        double allowed = Math.min(HARD_CAP, BASE_REACH + Math.min(1.0, ticks * 0.1));
        if (now <= allowed) {
            accepted++;
            return;
        }
        double best = now;
        ArrayDeque<double[]> h = history.get(v.getUniqueId());
        if (h != null) {
            int i = 0;
            for (double[] pos : h) {
                if (i++ > ticks) break;
                double d = distToBox(el.getX(), el.getY(), el.getZ(), pos[0], pos[1], pos[2]);
                if (d < best) best = d;
            }
        }
        if (best <= allowed) {
            rescued++;
            return;
        }
        rejected++;
        e.setCancelled(true);
    }

    public boolean onCommand(CommandSender s, Command c, String l, String[] a) {
        if (!s.isOp()) {
            s.sendMessage("§cТолько для операторов.");
            return true;
        }
        s.sendMessage("§dPvP: §7принято напрямую §f" + accepted + "§7, спасено компенсацией §a" + rescued + "§7, отклонено §c" + rejected);
        if (s instanceof Player) s.sendMessage("§7Ваш пинг: §f" + ping((Player) s) + " мс");
        return true;
    }
}
