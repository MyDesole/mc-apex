package ru.mcapex.clanwars;

import com.andrei1058.bedwars.api.BedWars;
import com.andrei1058.bedwars.api.arena.GameState;
import com.andrei1058.bedwars.api.arena.IArena;
import com.andrei1058.bedwars.api.arena.team.ITeam;
import com.andrei1058.bedwars.api.arena.team.ITeamAssigner;
import com.andrei1058.bedwars.api.arena.team.TeamColor;
import com.andrei1058.bedwars.api.configuration.ConfigPath;
import com.andrei1058.bedwars.api.events.gameplay.GameEndEvent;
import com.andrei1058.bedwars.api.events.gameplay.GameStateChangeEvent;
import com.andrei1058.bedwars.api.events.player.PlayerJoinArenaEvent;
import com.andrei1058.bedwars.api.events.server.ArenaRestartEvent;
import com.andrei1058.bedwars.api.language.Language;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** BedWars1058 owns spawning, health, elimination, rejoining and map restoration. */
final class Bw implements Listener {
    private final ApexClanWars plugin;
    private final Set<String> roundWorlds = new HashSet<>();
    private final Map<String, List<Runnable>> teamNameRestores = new HashMap<>();
    private IArena current;
    private ITeamAssigner previousAssigner;
    private ITeamAssigner roundAssigner;
    private UUID admitting;

    Bw(ApexClanWars plugin) {
        this.plugin = plugin;
    }

    private BedWars api() {
        RegisteredServiceProvider<BedWars> registration = Bukkit.getServicesManager().getRegistration(BedWars.class);
        return registration == null ? null : registration.getProvider();
    }

    IArena arena(String name) {
        BedWars api = api();
        return api == null ? null : api.getArenaUtil().getArenaByName(name);
    }

    List<IArena> arenas() {
        BedWars api = api();
        return api == null ? new ArrayList<>() : new ArrayList<>(api.getArenaUtil().getArenas());
    }

    private boolean reserved(IArena arena) {
        return "ClanWar".equalsIgnoreCase(arena.getGroup()) || "bw_cw".equalsIgnoreCase(arena.getArenaName());
    }

    private ITeam team(IArena arena, TeamColor color) {
        for (ITeam team : arena.getTeams()) if (team.getColor() == color) return team;
        return null;
    }

    String validate(String name) {
        IArena arena = arena(name);
        if (arena == null) return "Арена " + name + " ещё не загружена в BedWars.";
        if (!com.andrei1058.bedwars.BedWars.config.getBoolean(
                ConfigPath.GENERAL_CONFIGURATION_EXPERIMENTAL_TEAM_ASSIGNER)) {
            return "Для закрепления команд КВ включите use-experimental-team-assigner в BedWars.";
        }
        if (arena.getTeams().size() != 2 || team(arena, TeamColor.RED) == null || team(arena, TeamColor.BLUE) == null) {
            return "Для КВ нужны две команды: красная и синяя.";
        }
        if (!arena.isAllowSpectate() || arena.getSpectatorLocation() == null) return "Включите зрителей и задайте их точку входа.";
        return null;
    }

    String findMap(String requested, int perTeam) {
        List<String> approved = plugin.getConfig().getStringList("war.approved-maps");
        approved.sort(Comparator.comparing(s -> s.toLowerCase(Locale.ROOT)));
        for (String name : approved) {
            if (requested != null && !name.equalsIgnoreCase(requested)) continue;
            if (validate(name) != null) continue;
            IArena arena = arena(name);
            if (arena.getStatus() == GameState.waiting && arena.getPlayers().isEmpty()
                    && perTeam <= arena.getMaxInTeam() && perTeam * 2 <= arena.getMaxPlayers()) {
                return arena.getArenaName();
            }
        }
        return null;
    }

    boolean available(Player player) {
        BedWars api = api();
        return api != null && api.getArenaUtil().getArenaByPlayer(player) == null && !Duels.busy(player);
    }

    boolean start(String name, List<Player> red, List<Player> blue, String redTag, String blueTag) {
        IArena arena = arena(name);
        if (arena == null || current != null || arena.getStatus() != GameState.waiting || !arena.getPlayers().isEmpty()
                || red.isEmpty() || red.size() != blue.size() || red.size() > arena.getMaxInTeam()
                || red.size() * 2 > arena.getMaxPlayers()) return false;
        List<Player> players = new ArrayList<>(red);
        players.addAll(blue);
        for (Player player : players) if (!plugin.clearParty(player)) return false;
        current = arena;
        for (Player player : players) {
            admitting = player.getUniqueId();
            try {
                if (!arena.addPlayer(player, true)) {
                    abortStart();
                    return false;
                }
            } finally {
                admitting = null;
            }
        }
        if (arena.getStatus() == GameState.waiting) arena.changeStatus(GameState.starting);
        if (arena.getStartingTask() == null) {
            abortStart();
            return false;
        }
        try {
            assignTeams(arena, red, blue);
        } catch (ReflectiveOperationException e) {
            plugin.getLogger().warning("BedWars team selection for " + name + " failed: " + e);
            abortStart();
            return false;
        }
        setTeamName(arena, TeamColor.RED, redTag);
        setTeamName(arena, TeamColor.BLUE, blueTag);
        roundWorlds.add(arena.getWorldName());
        arena.getStartingTask().setCountdown(5);
        return true;
    }

    private void setTeamName(IArena arena, TeamColor color, String tag) {
        ITeam team = team(arena, color);
        if (tag.isEmpty() || team == null) return;
        String key = ConfigPath.TEAM_NAME_PATH.replace("{arena}", arena.getArenaName()).replace("{team}", team.getName());
        List<Runnable> restores = teamNameRestores.computeIfAbsent(arena.getWorldName(), world -> new ArrayList<>());
        for (Language language : Language.getLanguages()) {
            YamlConfiguration messages = language.getYml();
            Object original = messages.get(key);
            messages.set(key, tag);
            restores.add(() -> {
                if (Objects.equals(messages.get(key), tag)) messages.set(key, original);
            });
        }
    }

    private void restoreTeamNames(String world) {
        List<Runnable> restores = teamNameRestores.remove(world);
        if (restores != null) restores.forEach(Runnable::run);
    }

    void restoreTeamNames() {
        for (String world : new ArrayList<>(teamNameRestores.keySet())) restoreTeamNames(world);
    }

    private void assignTeams(IArena arena, List<Player> red, List<Player> blue) throws ReflectiveOperationException {
        ITeam redTeam = team(arena, TeamColor.RED);
        ITeam blueTeam = team(arena, TeamColor.BLUE);
        // The APEX BedWars fork periodically reinstalls its own assigner.
        Class<?> selector;
        try {
            selector = Class.forName("com.andrei1058.bedwars.teams.TeamSelectionService", false,
                    com.andrei1058.bedwars.BedWars.class.getClassLoader());
        } catch (ClassNotFoundException e) {
            selector = null;
        }
        if (selector != null) {
            Object service = selector.getMethod("get").invoke(null);
            if (service != null) {
                Method select = selector.getMethod("select", Player.class, ITeam.class);
                for (Player player : red) select.invoke(service, player, redTeam);
                for (Player player : blue) select.invoke(service, player, blueTeam);
                return;
            }
        }

        previousAssigner = arena.getTeamAssigner();
        roundAssigner = active -> {
            for (Player player : red) if (active.isPlayer(player) && !redTeam.isMember(player)) redTeam.addPlayers(player);
            for (Player player : blue) if (active.isPlayer(player) && !blueTeam.isMember(player)) blueTeam.addPlayers(player);
        };
        arena.setTeamAssigner(roundAssigner);
    }

    boolean present(Player player) {
        return player != null && player.isOnline() && current != null && current.isPlayer(player);
    }

    void abortStart() {
        if (current == null || current.getStatus() == GameState.playing) return;
        IArena arena = current;
        restoreTeamNames(arena.getWorldName());
        release();
        for (Player player : new ArrayList<>(arena.getPlayers())) arena.removePlayer(player, false);
        if (arena.getStatus() == GameState.starting) arena.changeStatus(GameState.waiting);
    }

    void release() {
        if (current == null) return;
        if (roundAssigner != null && current.getTeamAssigner() == roundAssigner) {
            current.setTeamAssigner(previousAssigner);
        }
        roundAssigner = null;
        current = null;
        previousAssigner = null;
    }

    boolean spectate(Player player) {
        if (current == null || current.getStatus() != GameState.playing) return false;
        return current.isSpectator(player) || (available(player) && current.addSpectator(player, false, null));
    }

    boolean roundRunning() {
        return current != null && current.getStatus() == GameState.playing;
    }

    List<Player> viewers() {
        List<Player> players = new ArrayList<>();
        if (current != null) {
            players.addAll(current.getPlayers());
            players.addAll(current.getSpectators());
        }
        return players;
    }

    boolean inArena(Player player) {
        BedWars api = api();
        return api != null && api.getArenaUtil().getArenaByPlayer(player) != null;
    }

    void leaveSpectator(Player player) {
        if (current != null && current.isSpectator(player)) current.removeSpectator(player, false);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onJoin(PlayerJoinArenaEvent event) {
        if (!reserved(event.getArena()) && !plugin.bwReserved(event.getArena().getArenaName())) return;
        Player player = event.getPlayer();
        if (current == event.getArena() && player != null) {
            if (event.isSpectator() && current.getStatus() == GameState.playing && !plugin.bwFighter(player.getUniqueId())) return;
            if (!event.isSpectator() && player.getUniqueId().equals(admitting)) return;
        }
        event.setCancelled(true);
        if (player != null) player.sendMessage("§cАрена КВ. Список активных серий: §f/cw watch");
    }

    @EventHandler
    public void onArenaRestart(ArenaRestartEvent event) {
        restoreTeamNames(event.getWorldName());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onRoundWorldUnload(WorldUnloadEvent event) {
        restoreTeamNames(event.getWorld().getName());
        if (!roundWorlds.remove(event.getWorld().getName()) || !plugin.isEnabled()) return;
        // WindSpigot caches worlds before processing scheduled unloads in the same tick.
        // A zero-delay task runs after the unload and before WindSpigot ticks the cached worlds.
        Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                Class<?> manager = Class.forName("com.windpvp.windspigot.world.WorldTickManager");
                Object instance = manager.getMethod("getInstance").invoke(null);
                Method refresh = manager.getDeclaredMethod("cacheWorlds");
                refresh.setAccessible(true);
                if (instance != null) refresh.invoke(instance);
            } catch (ClassNotFoundException ignored) {
                // Spigot does not have a WindSpigot world cache.
            } catch (ReflectiveOperationException e) {
                plugin.getLogger().warning("WindSpigot world cache refresh failed: " + e);
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTeamMenu(InventoryOpenEvent event) {
        if (current == null || current.getStatus() != GameState.starting
                || !plugin.bwFighter(event.getPlayer().getUniqueId())) return;
        Object holder = event.getInventory().getHolder();
        if (holder != null && holder.getClass().getName().equals("com.andrei1058.bedwars.teams.TeamSelectionService$Menu")) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpectator(PlayerJoinArenaEvent event) {
        if (current == event.getArena() && event.isSpectator()) plugin.bwWatching(event.getPlayer());
    }

    @EventHandler
    public void onState(GameStateChangeEvent event) {
        if (current == event.getArena() && event.getNewState() == GameState.playing) plugin.bwStarted();
    }

    @EventHandler
    public void onEnd(GameEndEvent event) {
        if (current != event.getArena()) return;
        ITeam winner = event.getTeamWinner();
        plugin.bwFinished(winner == null ? null : winner.getColor().name());
    }
}
