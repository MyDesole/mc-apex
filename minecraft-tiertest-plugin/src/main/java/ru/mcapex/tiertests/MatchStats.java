package ru.mcapex.tiertests;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Итоги боя: после дуэли игроку показываем точность ударов, нанесённый и полученный урон, лучшую серию,
 * CPS, криты, стрельбу из лука, съеденные яблоки и выпитые зелья.
 * Считаем только пока профиль игрока в Alley в состоянии PLAYING (идёт матч).
 */
final class MatchStats implements Listener {
    private static final class St {
        final long start = System.currentTimeMillis();
        int swings, hits, hitsTaken, combo, bestCombo, crits, bowShots, bowHits, apples, drinks, splashes, maxCps;
        double dealt, taken;
        String opponent = "";
        final ArrayDeque<Long> recent = new ArrayDeque<Long>();
    }

    private final JavaPlugin plugin;
    private final BotDuel bots;
    private final Map<UUID, St> stats = new java.util.concurrent.ConcurrentHashMap<UUID, St>();
    /** Номер сущности игрока -> игрок: пакеты ударов приходят из сетевого потока. */
    private final Map<Integer, UUID> idMap = new java.util.concurrent.ConcurrentHashMap<Integer, UUID>();
    private boolean packetHits;

    MatchStats(JavaPlugin plugin, BotDuel bots) {
        this.plugin = plugin;
        this.bots = bots;
    }

    /** Удар по пакету: засчитываем, если оба в матче. */
    void attackPacket(UUID attacker, int targetEntityId) {
        UUID target = idMap.get(targetEntityId);
        if (target == null) return;
        St a = stats.get(attacker);
        if (a == null || !stats.containsKey(target)) return;
        synchronized (a) {
            a.hits++;
        }
    }

    void start() {
        try {
            HitCounter.install(plugin, this);
            packetHits = true;
        } catch (Throwable t) {
            plugin.getLogger().warning("MatchStats: ProtocolLib недоступен, точность считается по урону: " + t);
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            public void run() {
                poll();
            }
        }, 20L, 5L);
    }

    private boolean playing(Player p) {
        if (bots != null && bots.active(p)) return false;
        try {
            dev.revere.alley.core.profile.Profile pr = dev.revere.alley.AlleyPlugin.getInstance()
                    .getService(dev.revere.alley.core.profile.ProfileService.class).getProfile(p.getUniqueId());
            return pr != null && pr.getState() == dev.revere.alley.core.profile.enums.ProfileState.PLAYING;
        } catch (Throwable t) {
            return false;
        }
    }

    private void poll() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            idMap.put(p.getEntityId(), p.getUniqueId());
            boolean pl = playing(p);
            St s = stats.get(p.getUniqueId());
            if (pl && s == null) stats.put(p.getUniqueId(), new St());
            else if (!pl && s != null) {
                stats.remove(p.getUniqueId());
                report(p, s);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        stats.remove(e.getPlayer().getUniqueId());
    }

    private St of(Entity e) {
        return e instanceof Player ? stats.get(e.getUniqueId()) : null;
    }

    private boolean melee(ItemStack it) {
        if (it == null || it.getType() == Material.AIR) return true;
        String n = it.getType().name();
        return n.endsWith("SWORD") || n.endsWith("_AXE") || n.endsWith("PICKAXE") || n.endsWith("SPADE") || n.endsWith("HOE")
                || it.getType() == Material.STICK;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSwing(PlayerAnimationEvent e) {
        St s = of(e.getPlayer());
        if (s == null || !melee(e.getPlayer().getItemInHand())) return;
        s.swings++;
        long now = System.currentTimeMillis();
        s.recent.addLast(now);
        while (!s.recent.isEmpty() && now - s.recent.peekFirst() > 1000) s.recent.pollFirst();
        s.maxCps = Math.max(s.maxCps, s.recent.size());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player victim = (Player) e.getEntity();
        St v = stats.get(victim.getUniqueId());
        if (v == null) return;
        Entity d = e.getDamager();
        if (d instanceof Arrow && ((Arrow) d).getShooter() instanceof Player) {
            Player a = (Player) ((Arrow) d).getShooter();
            St as = stats.get(a.getUniqueId());
            if (as != null) {
                as.bowHits++;
                as.dealt += e.getFinalDamage();
                as.opponent = victim.getName();
            }
            v.taken += e.getFinalDamage();
            v.hitsTaken++;
            v.combo = 0;
            return;
        }
        if (!(d instanceof Player)) return;
        Player a = (Player) d;
        St as = stats.get(a.getUniqueId());
        if (as == null) return;
        if (!packetHits) as.hits++;   // без ProtocolLib считаем по событию урона
        as.dealt += e.getFinalDamage();
        as.opponent = victim.getName();
        if (!a.isOnGround() && a.getFallDistance() > 0f) as.crits++;
        as.combo++;
        as.bestCombo = Math.max(as.bestCombo, as.combo);
        v.combo = 0;
        v.taken += e.getFinalDamage();
        v.hitsTaken++;
        if (v.opponent.isEmpty()) v.opponent = a.getName();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLaunch(ProjectileLaunchEvent e) {
        Projectile pr = e.getEntity();
        if (!(pr.getShooter() instanceof Player)) return;
        St s = of((Player) pr.getShooter());
        if (s == null) return;
        if (pr instanceof Arrow) s.bowShots++;
        else if (pr instanceof org.bukkit.entity.ThrownPotion) s.splashes++;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent e) {
        St s = of(e.getPlayer());
        if (s == null) return;
        Material m = e.getItem().getType();
        if (m == Material.GOLDEN_APPLE) s.apples++;
        else if (m == Material.POTION) s.drinks++;
    }

    private void report(Player p, St s) {
        if (!p.isOnline()) return;
        // слишком короткие и пустые «бои» (выход из очереди, ошибка) не показываем
        long sec = (System.currentTimeMillis() - s.start) / 1000;
        if (sec < 3 || (s.swings == 0 && s.hits == 0 && s.hitsTaken == 0 && s.bowShots == 0)) return;
        int acc = s.swings == 0 ? 0 : (int) Math.min(100, Math.round(100.0 * s.hits / s.swings));
        double cpsAvg = sec <= 0 ? 0 : (double) s.swings / sec;
        String line = "§8§m                                        ";
        p.sendMessage(line);
        p.sendMessage("§d§l  ИТОГИ БОЯ" + (s.opponent.isEmpty() ? "" : " §7против §f" + s.opponent) + " §8(§f" + fmtTime(sec) + "§8)");
        p.sendMessage("§7Точность ударов: " + accColor(acc) + acc + "% §8(§f" + s.hits + " §7из §f" + s.swings + " §7взмахов§8)");
        p.sendMessage("§7Нанесено: §a" + hearts(s.dealt) + " §c❤ §8│ §7Получено: §c" + hearts(s.taken) + " §c❤ §8│ §7Ударов получено: §f" + s.hitsTaken);
        p.sendMessage("§7Лучшая серия: §f" + s.bestCombo + " §8│ §7Макс. CPS: §f" + s.maxCps + " §8│ §7Ср. CPS: §f" + String.format("%.1f", cpsAvg).replace(',', '.'));
        StringBuilder extra = new StringBuilder();
        if (s.crits > 0) extra.append("§7Криты: §f").append(s.crits).append("  ");
        if (s.bowShots > 0) {
            int ba = (int) Math.round(100.0 * s.bowHits / s.bowShots);
            extra.append("§7Лук: §f").append(s.bowHits).append("§7/§f").append(s.bowShots).append(" §8(").append(ba).append("%)  ");
        }
        if (s.apples > 0) extra.append("§7Яблок: §f").append(s.apples).append("  ");
        if (s.drinks > 0) extra.append("§7Зелий выпито: §f").append(s.drinks).append("  ");
        if (s.splashes > 0) extra.append("§7Зелий брошено: §f").append(s.splashes).append("  ");
        if (extra.length() > 0) p.sendMessage(extra.toString().trim());
        p.sendMessage(line);
    }

    private String accColor(int acc) {
        return acc >= 70 ? "§a" : acc >= 45 ? "§f" : "§c";
    }

    private String hearts(double dmg) {
        return String.format("%.1f", dmg / 2.0).replace(',', '.');
    }

    private String fmtTime(long sec) {
        return (sec / 60) + ":" + (sec % 60 < 10 ? "0" : "") + (sec % 60);
    }
}
