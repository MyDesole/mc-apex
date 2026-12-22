package ru.mcapex.tiertests;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;

/**
 * Карта Waves всегда должна быть пустой.
 *
 * Alley не всегда убирает блоки и выпавшие предметы после матчей на общей арене (остаются песчаник, паутина и подобное).
 * Здесь мы, когда на арене нет ни одного матча, вычищаем всё лишнее внутри барьерной клетки выше пола:
 * на старте, после окончания последнего матча и раз в несколько минут. Барьеры клетки и пол (y &lt;= 69) не трогаем.
 */
final class ArenaCleaner implements org.bukkit.event.Listener {
    private static final String WORLD = "pr_waves";
    /** Всё, что игроки построили и вылили в арене дуэлей: мир -> клетка "x,y,z" -> кто поставил (null: растеклось само). */
    private final java.util.Map<String, java.util.Map<String, java.util.UUID>> dirty = new java.util.HashMap<String, java.util.Map<String, java.util.UUID>>();
    /** Кто на прошлой проверке был в матче на арене (после выхода из матча его постройки убираем сразу). */
    private java.util.Set<java.util.UUID> inMatch = new java.util.HashSet<java.util.UUID>();

    private static boolean duelWorld(String name) {
        return name.startsWith("pr_") && !name.equals("pr_lobby");
    }

    private void mark(org.bukkit.block.Block b, java.util.UUID owner) {
        String w = b.getWorld().getName();
        if (!duelWorld(w)) return;
        java.util.Map<String, java.util.UUID> m = dirty.get(w);
        if (m == null) {
            m = new java.util.HashMap<String, java.util.UUID>();
            dirty.put(w, m);
        }
        m.put(b.getX() + "," + b.getY() + "," + b.getZ(), owner);
    }

    @org.bukkit.event.EventHandler(priority = org.bukkit.event.EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(org.bukkit.event.block.BlockPlaceEvent e) {
        mark(e.getBlock(), e.getPlayer().getUniqueId());
    }

    @org.bukkit.event.EventHandler(priority = org.bukkit.event.EventPriority.MONITOR, ignoreCancelled = true)
    public void onBucket(org.bukkit.event.player.PlayerBucketEmptyEvent e) {
        mark(e.getBlockClicked().getRelative(e.getBlockFace()), e.getPlayer().getUniqueId());
    }

    @org.bukkit.event.EventHandler(priority = org.bukkit.event.EventPriority.MONITOR, ignoreCancelled = true)
    public void onFlow(org.bukkit.event.block.BlockFromToEvent e) {
        org.bukkit.block.Block f = e.getBlock();
        if (!duelWorld(f.getWorld().getName())) return;
        java.util.Map<String, java.util.UUID> m = dirty.get(f.getWorld().getName());
        java.util.UUID owner = m == null ? null : m.get(f.getX() + "," + f.getY() + "," + f.getZ());
        mark(e.getToBlock(), owner);
    }

    /** Убрать указанные клетки (кроме барьеров). */
    private int wipe(World w, java.util.Collection<String> keys) {
        int n = 0;
        for (String key : keys) {
            String[] c = key.split(",");
            int x = Integer.parseInt(c[0]), y = Integer.parseInt(c[1]), z = Integer.parseInt(c[2]);
            if (!w.isChunkLoaded(x >> 4, z >> 4)) continue;
            int id = w.getBlockTypeIdAt(x, y, z);
            if (id == 0 || id == BARRIER) continue;
            w.getBlockAt(x, y, z).setTypeIdAndData(0, (byte) 0, false);
            n++;
        }
        return n;
    }

    /** Раз в полсекунды: кто вышел из матча - убираем его постройки; на арене никого - убираем всё. Так арена пуста при любых дуэлях. */
    private void tickDirty() {
        java.util.Set<java.util.UUID> now = new java.util.HashSet<java.util.UUID>();
        java.util.Map<String, Integer> busyBy = new java.util.HashMap<String, Integer>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            String w = p.getWorld().getName();
            if (!duelWorld(w) || (bots != null && bots.active(p))) continue;
            boolean busy;
            try {
                dev.revere.alley.core.profile.Profile pr = dev.revere.alley.AlleyPlugin.getInstance()
                        .getService(dev.revere.alley.core.profile.ProfileService.class).getProfile(p.getUniqueId());
                busy = pr != null && pr.getState() != dev.revere.alley.core.profile.enums.ProfileState.LOBBY;
            } catch (Throwable t) {
                busy = true;
            }
            if (busy) {
                now.add(p.getUniqueId());
                Integer c = busyBy.get(w);
                busyBy.put(w, c == null ? 1 : c + 1);
            }
        }
        for (java.util.UUID id : inMatch) {
            if (now.contains(id)) continue;
            for (java.util.Map.Entry<String, java.util.Map<String, java.util.UUID>> en : dirty.entrySet()) {
                World w = Bukkit.getWorld(en.getKey());
                if (w == null) continue;
                java.util.List<String> mine = new ArrayList<String>();
                for (java.util.Map.Entry<String, java.util.UUID> b : en.getValue().entrySet()) if (id.equals(b.getValue())) mine.add(b.getKey());
                wipe(w, mine);
                en.getValue().keySet().removeAll(mine);
            }
        }
        inMatch = now;
        for (java.util.Map.Entry<String, java.util.Map<String, java.util.UUID>> en : dirty.entrySet()) {
            if (en.getValue().isEmpty() || busyBy.containsKey(en.getKey())) continue;
            World w = Bukkit.getWorld(en.getKey());
            if (w == null) continue;
            int n = wipe(w, new ArrayList<String>(en.getValue().keySet()));
            en.getValue().clear();
            for (Entity e : new ArrayList<Entity>(w.getEntities())) if (e instanceof Item) e.remove();
            if (n > 0) plugin.getLogger().info("ArenaCleaner: " + en.getKey() + " очищена после матча, блоков " + n);
        }
    }
    /** Внутренность клетки: стены из барьеров стоят на x 155370/155468 и z 155444/155542. */
    private static final int X0 = 155372, X1 = 155466, Z0 = 155446, Z1 = 155540;
    private static final int Y0 = 70, Y1 = 125;
    private static final int BARRIER = 166;
    private static final int LAYERS_PER_TICK = 5;

    private final JavaPlugin plugin;
    private final BotDuel bots;
    private boolean wasBusy;
    private boolean sweeping;
    private int sinceLast;

    ArenaCleaner(JavaPlugin plugin, BotDuel bots) {
        this.plugin = plugin;
        this.bots = bots;
    }

    void start() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            public void run() {
                try {
                    tickDirty();
                } catch (Throwable t) {
                    plugin.getLogger().warning("ArenaCleaner: " + t);
                }
            }
        }, 40L, 10L);
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            public void run() {
                sweep("старт");
            }
        }, 200L);
        Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            public void run() {
                check();
            }
        }, 100L, 100L);
    }

    /** На арене идёт матч, наблюдение или FFA (кроме нашего боя с ботом, он ничего не строит). */
    private boolean busy() {
        World w = Bukkit.getWorld(WORLD);
        if (w == null) return false;
        for (Player p : w.getPlayers()) {
            if (bots != null && bots.active(p)) continue;
            try {
                dev.revere.alley.core.profile.Profile pr = dev.revere.alley.AlleyPlugin.getInstance()
                        .getService(dev.revere.alley.core.profile.ProfileService.class).getProfile(p.getUniqueId());
                if (pr != null && pr.getState() != dev.revere.alley.core.profile.enums.ProfileState.LOBBY) return true;
            } catch (Throwable t) {
                return true;
            }
        }
        return false;
    }

    private void check() {
        boolean busy = busy();
        if (busy) {
            wasBusy = true;
            sinceLast = 0;
            return;
        }
        sinceLast++;
        if (wasBusy) {
            wasBusy = false;
            Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
                public void run() {
                    sweep("после матча");
                }
            }, 60L);
        } else if (sinceLast >= 36) {   // раз в ~3 минуты
            sinceLast = 0;
            sweep("плановая");
        }
    }

    private void sweep(final String why) {
        final World w = Bukkit.getWorld(WORLD);
        if (w == null || sweeping || busy()) return;
        sweeping = true;
        final int[] cleared = {0};
        final int[] y = {Y0};
        new org.bukkit.scheduler.BukkitRunnable() {
            public void run() {
                if (busy()) {
                    sweeping = false;
                    cancel();
                    return;
                }
                // пустую арену сервер выгружает: подгружаем клетку на время очистки
                for (int cx = X0 >> 4; cx <= X1 >> 4; cx++) {
                    for (int cz = Z0 >> 4; cz <= Z1 >> 4; cz++) w.loadChunk(cx, cz, true);
                }
                int end = Math.min(Y1, y[0] + LAYERS_PER_TICK - 1);
                for (int yy = y[0]; yy <= end; yy++) {
                    for (int x = X0; x <= X1; x++) {
                        for (int z = Z0; z <= Z1; z++) {
                            if (!w.isChunkLoaded(x >> 4, z >> 4)) continue;
                            int id = w.getBlockTypeIdAt(x, yy, z);
                            if (id == 0 || id == BARRIER) continue;
                            w.getBlockAt(x, yy, z).setTypeIdAndData(0, (byte) 0, false);
                            cleared[0]++;
                        }
                    }
                }
                y[0] = end + 1;
                if (y[0] > Y1) {
                    int items = 0;
                    List<Entity> list = new ArrayList<Entity>(w.getEntities());
                    for (Entity e : list) {
                        if (!(e instanceof Item)) continue;
                        double ex = e.getLocation().getX(), ez = e.getLocation().getZ();
                        if (ex >= X0 - 1 && ex <= X1 + 2 && ez >= Z0 - 1 && ez <= Z1 + 2 && e.getLocation().getY() >= Y0 - 1) {
                            e.remove();
                            items++;
                        }
                    }
                    if (cleared[0] > 0 || items > 0) {
                        plugin.getLogger().info("ArenaCleaner (" + why + "): Waves очищена, блоков " + cleared[0] + ", предметов " + items);
                    }
                    sweeping = false;
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }
}
