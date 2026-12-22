package ru.mcapex.tab;

import com.andrei1058.bedwars.api.BedWars;
import com.andrei1058.bedwars.api.arena.GameState;
import com.andrei1058.bedwars.api.arena.IArena;
import com.andrei1058.bedwars.api.arena.team.ITeam;
import com.andrei1058.bedwars.teams.TeamSelectionService;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Samples BedWars state on the server thread for TAB's asynchronous placeholders. */
final class BedWarsTab {
    private BedWars api;

    static final class Entry {
        final String colour;
        final boolean spectator;

        Entry(String colour, boolean spectator) {
            this.colour = colour;
            this.spectator = spectator;
        }
    }

    Map<UUID, Entry> snapshot() {
        if (api == null) api = Bukkit.getServicesManager().load(BedWars.class);
        Map<UUID, Entry> entries = new HashMap<>();
        if (api == null) return entries;

        TeamSelectionService selection = TeamSelectionService.get();
        for (IArena arena : api.getArenaUtil().getArenas()) {
            boolean waiting = arena.getStatus() == GameState.waiting || arena.getStatus() == GameState.starting;
            for (Player player : arena.getPlayers()) {
                ITeam team = waiting && selection != null ? selection.chosen(arena, player) : arena.getTeam(player);
                if (team != null) entries.put(player.getUniqueId(), new Entry(colour(team), false));
            }
            for (Player player : arena.getSpectators()) {
                ITeam previousTeam = arena.getExTeam(player.getUniqueId());
                entries.put(player.getUniqueId(), new Entry(previousTeam == null ? "&8" : colour(previousTeam),
                        !arena.isReSpawning(player)));
            }
        }
        return entries;
    }

    private String colour(ITeam team) {
        return "&" + team.getColor().chat().getChar();
    }
}
