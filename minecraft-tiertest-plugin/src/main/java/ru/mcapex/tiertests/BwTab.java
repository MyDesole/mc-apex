package ru.mcapex.tiertests;

import com.andrei1058.bedwars.api.BedWars;
import com.andrei1058.bedwars.api.arena.IArena;
import com.andrei1058.bedwars.api.arena.team.ITeam;
import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.ProtocolManager;
import com.comphenix.protocol.events.ListenerPriority;
import com.comphenix.protocol.events.PacketAdapter;
import com.comphenix.protocol.events.PacketContainer;
import com.comphenix.protocol.events.PacketEvent;
import com.comphenix.protocol.wrappers.EnumWrappers;
import com.comphenix.protocol.wrappers.PlayerInfoData;
import com.comphenix.protocol.wrappers.WrappedChatComponent;
import com.comphenix.protocol.wrappers.WrappedGameProfile;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Таб в BedWars: игроки видят в табе только тех, кто с ними на одной арене (в ожидании и в игре),
 * а имена окрашены цветом команды. Вне арены таб обычный (TAB), арены из него скрыты.
 *
 * Цвет ставится через TAB API (префикс таба), поэтому при выходе из арены TAB сам возвращает
 * обычное оформление. Скрытие делается фильтром пакетов PLAYER_INFO и досылкой ADD/REMOVE
 * при смене мира. TAB подключается через рефлексию: без него остаётся только список игроков.
 */
final class BwTab implements Listener {

    private final org.bukkit.plugin.Plugin plugin;
    private final ProtocolManager pm;
    /** Игрок в мире арены -> имя мира. Хватает чтения из сетевого потока. */
    private final Map<UUID, String> arenaOf = new ConcurrentHashMap<UUID, String>();
    /** Цвет, который уже выставлен игроку в TAB. */
    private final Map<UUID, String> applied = new HashMap<UUID, String>();
    /** Кому из зрителей что показано в табе. */
    private final Map<UUID, Set<UUID>> shown = new ConcurrentHashMap<UUID, Set<UUID>>();

    private boolean tabReady;
    private Object tabApi;
    private Object fmt;
    private Method getPlayer, setPrefix, setSuffix, origPrefix, origName, origSuffix;

    BwTab(org.bukkit.plugin.Plugin plugin) {
        this.plugin = plugin;
        this.pm = ProtocolLibrary.getProtocolManager();
    }

    static boolean arenaWorld(String w) {
        return w.startsWith("bw_") && !w.equals("bw_lobby");
    }

    void start() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        pm.addPacketListener(new PacketAdapter(plugin, ListenerPriority.HIGHEST, PacketType.Play.Server.PLAYER_INFO) {
            @Override
            public void onPacketSending(PacketEvent e) {
                try {
                    filter(e);
                } catch (Throwable t) {
                    // при сбое пакет идёт как есть
                }
            }
        });
        // запись в табе должна быть у клиента раньше модели игрока: иначе новые клиенты её не рисуют (невидимка)
        pm.addPacketListener(new PacketAdapter(plugin, ListenerPriority.LOWEST, PacketType.Play.Server.NAMED_ENTITY_SPAWN) {
            @Override
            public void onPacketSending(PacketEvent e) {
                try {
                    UUID id = e.getPacket().getUUIDs().read(0);
                    Player v = e.getPlayer();
                    Player p = id == null ? null : Bukkit.getPlayer(id);
                    if (p == null || p == v) return;
                    Set<UUID> s = shownOf(v.getUniqueId());
                    if (s.contains(id)) return;
                    send(v, p, true);
                } catch (Throwable t) {
                    // пакет идёт как есть
                }
            }
        });
        for (Player p : Bukkit.getOnlinePlayers()) track(p);
        Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            public void run() {
                tick();
            }
        }, 20L, 5L);
        plugin.getLogger().info("BwTab: таб BedWars (цвета команд, только своя арена) включён");
    }

    private void track(Player p) {
        String w = p.getWorld().getName();
        if (arenaWorld(w)) arenaOf.put(p.getUniqueId(), w);
        else arenaOf.remove(p.getUniqueId());
    }

    private Set<UUID> shownOf(UUID viewer) {
        Set<UUID> s = shown.get(viewer);
        if (s == null) {
            s = Collections.newSetFromMap(new ConcurrentHashMap<UUID, Boolean>());
            Set<UUID> old = ((ConcurrentHashMap<UUID, Set<UUID>>) shown).putIfAbsent(viewer, s);
            if (old != null) s = old;
        }
        return s;
    }

    /** Мир арены BedWars, в котором сейчас игрок (по живым данным), иначе null. */
    private String liveArena(UUID id) {
        Player p = Bukkit.getPlayer(id);
        if (p == null) return null;
        String w = p.getWorld().getName();
        return arenaWorld(w) ? w : null;
    }

    private boolean visible(UUID viewer, UUID target) {
        if (viewer.equals(target)) return true;
        String a = liveArena(viewer);
        String b = liveArena(target);
        if (a == null && b == null) return true;
        return a != null && a.equals(b);
    }

    private void filter(PacketEvent e) {
        PacketContainer pc = e.getPacket();
        UUID v = e.getPlayer().getUniqueId();
        Set<UUID> have = shownOf(v);
        List<PlayerInfoData> in = pc.getPlayerInfoDataLists().read(0);
        if (pc.getPlayerInfoAction().read(0) == EnumWrappers.PlayerInfoAction.REMOVE_PLAYER) {
            for (PlayerInfoData d : in) if (d.getProfile().getUUID() != null) have.remove(d.getProfile().getUUID());
            return;
        }
        boolean add = pc.getPlayerInfoAction().read(0) == EnumWrappers.PlayerInfoAction.ADD_PLAYER;
        List<PlayerInfoData> out = new ArrayList<PlayerInfoData>(in.size());
        for (PlayerInfoData d : in) {
            UUID t = d.getProfile().getUUID();
            if (t == null || visible(v, t)) {
                out.add(d);
                if (t != null && add) have.add(t);
            }
        }
        if (out.size() == in.size()) return;
        if (out.isEmpty()) e.setCancelled(true);
        else pc.getPlayerInfoDataLists().write(0, out);
    }

    // ----- TAB -----

    private boolean bindTab() {
        if (tabReady) return true;
        if (Bukkit.getPluginManager().getPlugin("TAB") == null) return false;
        try {
            Class<?> api = Class.forName("me.neznamy.tab.api.TabAPI");
            tabApi = api.getMethod("getInstance").invoke(null);
            fmt = api.getMethod("getTabListFormatManager").invoke(tabApi);
            if (fmt == null) return false;
            Class<?> tp = Class.forName("me.neznamy.tab.api.TabPlayer");
            Class<?> m = Class.forName("me.neznamy.tab.api.tablist.TabListFormatManager");
            getPlayer = api.getMethod("getPlayer", UUID.class);
            setPrefix = m.getMethod("setPrefix", tp, String.class);
            setSuffix = m.getMethod("setSuffix", tp, String.class);
            origPrefix = m.getMethod("getOriginalReplacedPrefix", tp);
            origName = m.getMethod("getOriginalReplacedName", tp);
            origSuffix = m.getMethod("getOriginalReplacedSuffix", tp);
            tabReady = true;
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private Object tabPlayer(UUID id) {
        try {
            return getPlayer.invoke(tabApi, id);
        } catch (Throwable t) {
            return null;
        }
    }

    private void paint(Player p, String color) {
        if (!bindTab()) return;
        UUID id = p.getUniqueId();
        String prev = applied.get(id);
        if (color == null ? prev == null : color.equals(prev)) return;
        try {
            Object tp = tabPlayer(id);
            if (tp == null) return;
            setPrefix.invoke(fmt, tp, color == null ? null : "&" + color);
            setSuffix.invoke(fmt, tp, color == null ? null : "");
            if (color == null) applied.remove(id);
            else applied.put(id, color);
        } catch (Throwable t) {
            plugin.getLogger().warning("BwTab: " + t);
        }
    }

    /** Код цвета (один символ, как в &c) команды игрока на арене BedWars; серый, если команды нет. */
    private String colorOf(Player p) {
        try {
            org.bukkit.plugin.RegisteredServiceProvider<BedWars> r =
                    Bukkit.getServicesManager().getRegistration(BedWars.class);
            if (r == null) return "7";
            IArena a = r.getProvider().getArenaUtil().getArenaByPlayer(p);
            if (a == null) return "7";
            ITeam t = a.getTeam(p);
            if (t == null) {
                String c = BwTeamSelect.CHOICE.get(p.getUniqueId());
                if (c != null) t = a.getTeam(c);
            }
            if (t == null) return "7";
            return String.valueOf(t.getColor().chat().getChar());
        } catch (Throwable x) {
            return "7";
        }
    }

    /** Подпись игрока в табе для досылки пакетов. */
    private String tabName(Player p) {
        if (arenaOf.containsKey(p.getUniqueId())) return "§" + colorOf(p) + p.getName();
        if (bindTab()) {
            try {
                Object tp = tabPlayer(p.getUniqueId());
                if (tp != null) return origPrefix.invoke(fmt, tp) + (String) origName.invoke(fmt, tp)
                        + origSuffix.invoke(fmt, tp);
            } catch (Throwable t) {
                // обычное имя
            }
        }
        return p.getName();
    }

    // ----- пакеты -----

    private void send(Player viewer, Player target, boolean add) {
        try {
            PacketContainer pc = pm.createPacket(PacketType.Play.Server.PLAYER_INFO);
            pc.getPlayerInfoAction().write(0, add ? EnumWrappers.PlayerInfoAction.ADD_PLAYER
                    : EnumWrappers.PlayerInfoAction.REMOVE_PLAYER);
            int ping = ((org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer) target).getHandle().ping;
            PlayerInfoData d = new PlayerInfoData(WrappedGameProfile.fromPlayer(target), ping,
                    EnumWrappers.NativeGameMode.fromBukkit(target.getGameMode()),
                    add ? WrappedChatComponent.fromText(tabName(target)) : null);
            pc.getPlayerInfoDataLists().write(0, Collections.singletonList(d));
            pm.sendServerPacket(viewer, pc);
        } catch (Throwable t) {
            plugin.getLogger().warning("BwTab send: " + t);
        }
    }

    /** Игрок -> с какого момента он в одном и том же «странном» состоянии BedWars (для журнала). */
    private final Map<UUID, Long> oddSince = new HashMap<UUID, Long>();
    private final Set<UUID> oddLogged = new HashSet<UUID>();
    private int ticks;

    /** Раз в секунду: кто в мире арены, но не игрок/респавн/наблюдатель по данным BedWars, или застрял в респавне. */
    private void diagnose(List<Player> all) {
        org.bukkit.plugin.RegisteredServiceProvider<BedWars> r = Bukkit.getServicesManager().getRegistration(BedWars.class);
        if (r == null) return;
        long now = System.currentTimeMillis();
        for (Player p : all) {
            UUID id = p.getUniqueId();
            String odd = null;
            if (arenaOf.containsKey(id)) {
                try {
                    IArena a = r.getProvider().getArenaUtil().getArenaByPlayer(p);
                    if (a == null) odd = "в мире арены, но BedWars не считает его участником";
                    else if (a.isReSpawning(p)) odd = "в респавне";
                    else if (a.isSpectator(p)) odd = "наблюдатель";
                    else if (a.getTeam(p) == null && a.getStatus() == com.andrei1058.bedwars.api.arena.GameState.playing)
                        odd = "в игре без команды";
                } catch (Throwable t) {
                    odd = null;
                }
            }
            if (odd == null) {
                oddSince.remove(id);
                oddLogged.remove(id);
                continue;
            }
            Long since = oddSince.get(id);
            if (since == null) {
                oddSince.put(id, now);
            } else if (now - since > 15000L && oddLogged.add(id)) {
                plugin.getLogger().warning("BwTab: " + p.getName() + " уже 15 с " + odd + " (мир " + p.getWorld().getName()
                        + ", режим " + p.getGameMode() + ", полёт " + p.getAllowFlight() + ")");
            }
        }
    }

    private void tick() {
        List<Player> all = new ArrayList<Player>(Bukkit.getOnlinePlayers());
        if (++ticks % 4 == 0) diagnose(all);
        for (Player p : all) track(p);
        for (Player p : all) paint(p, arenaOf.containsKey(p.getUniqueId()) ? colorOf(p) : null);
        for (Player v : all) {
            Set<UUID> have = shownOf(v.getUniqueId());
            for (Player p : all) {
                if (p == v) continue;
                UUID id = p.getUniqueId();
                boolean want = visible(v.getUniqueId(), id);
                boolean has = have.contains(id);
                if (want && !has) {
                    if (v.canSee(p)) send(v, p, true);   // скрытых самим BedWars (респавн, наблюдатели) не трогаем
                } else if (!want && has) {
                    send(v, p, false);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        track(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorld(PlayerChangedWorldEvent e) {
        track(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        arenaOf.remove(id);
        applied.remove(id);
        shown.remove(id);
    }
}
