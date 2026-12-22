package ru.mcapex.buildmodes;

import dev.revere.alley.AlleyPlugin;
import dev.revere.alley.feature.arena.Arena;
import dev.revere.alley.feature.combat.CombatService;
import dev.revere.alley.feature.kit.Kit;
import dev.revere.alley.feature.match.MatchState;
import dev.revere.alley.feature.match.internal.types.RoundsMatch;
import dev.revere.alley.feature.match.model.GameParticipant;
import dev.revere.alley.feature.match.model.MatchGamePlayerData;
import dev.revere.alley.feature.match.model.internal.MatchGamePlayer;
import dev.revere.alley.feature.queue.Queue;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Death is a respawn; objectives are the only source of round points. */
public class RespawningRoundsMatch extends RoundsMatch {
    private final Plugin owner;
    private final Set<UUID> respawning = new HashSet<>();
    private Map<MatchGamePlayerData, Integer> bedRoundDeaths;

    protected RespawningRoundsMatch(Queue queue, Kit kit, Arena arena, boolean ranked,
            GameParticipant<MatchGamePlayer> a, GameParticipant<MatchGamePlayer> b, int rounds, Plugin owner) {
        super(queue, kit, arena, ranked, a, b, rounds);
        this.owner = owner;
    }

    @Override public void giveLoadout(Player player, Kit kit) { ModeLoadout.give(this, player, kit); }

    @Override public void handleDisconnect(Player player) {
        MatchExitGuard.prepare(this,player);
        super.handleDisconnect(player);
    }

    @Override public void handleDeath(Player player, EntityDamageEvent.DamageCause cause) {
        // Alley removes a disconnected player from getPlayers() before invoking this method.
        MatchGamePlayer participant = getFromAllGamePlayers(player);
        if (participant == null) return;
        if (!player.isOnline() || participant.isDisconnected()) {
            participant.setDead(true);
            super.handleDeath(player, cause);
            return;
        }
        if (getState() != MatchState.RUNNING || !respawning.add(player.getUniqueId())) return;
        participant.getData().incrementDeaths();
        CombatService combat = AlleyPlugin.getInstance().getService(CombatService.class);
        Player killer = combat.getLastAttacker(player);
        if (killer != null && killer != player && !combat.isExpired(player)
                && getGamePlayer(killer) != null && !isInSameTeam(player, killer)) {
            getGamePlayer(killer).getData().incrementKills();
            sendMessage(name(player) + " §7" + (cause == EntityDamageEvent.DamageCause.VOID ? "был сброшен в пустоту игроком " : "был убит игроком ") + name(killer) + "§7.");
        } else {
            sendMessage(name(player) + (cause == EntityDamageEvent.DamageCause.VOID ? " §7упал в пустоту." : " §7погиб."));
        }
        combat.removeLastAttacker(player, false);
        player.setVelocity(new Vector());
        Bukkit.getScheduler().runTask(owner, () -> {
            respawning.remove(player.getUniqueId());
            if (!player.isOnline() || getState() != MatchState.RUNNING || participant.isDisconnected()) return;
            participant.setDead(false);
            handleRespawn(player);
            player.setGameMode(GameMode.SURVIVAL);
            player.setAllowFlight(false);
            player.setHealth(player.getMaxHealth());
            player.setFoodLevel(20);
            player.setFireTicks(0);
            player.setFallDistance(0);
        });
    }

    private String name(Player player) { return getTeamColor(getParticipant(player)) + player.getName(); }

    /** Reuse Alley's round lifecycle, but a broken bed is not a recorded player death. */
    protected void scoreBed(Player victim, Player breaker) {
        bedRoundDeaths = new HashMap<>();
        for (GameParticipant<MatchGamePlayer> team : getParticipants()) for (MatchGamePlayer p : team.getPlayers()) {
            bedRoundDeaths.put(p.getData(), p.getData().getDeaths());
        }
        CombatService combat = AlleyPlugin.getInstance().getService(CombatService.class);
        combat.setLastAttacker(victim, breaker);
        try { super.handleDeath(victim, EntityDamageEvent.DamageCause.CUSTOM); }
        finally { bedRoundDeaths = null; combat.removeLastAttacker(victim, false); }
    }

    @Override public void handleRoundEnd() {
        boolean bed = bedRoundDeaths != null;
        if (bed) {
            bedRoundDeaths.forEach(MatchGamePlayerData::setDeaths);
            resetBlockChanges();
        }
        super.handleRoundEnd();
        if (bed && !canEndMatch()) for (GameParticipant<MatchGamePlayer> team : getParticipants()) {
            for (MatchGamePlayer p : team.getPlayers()) if (p.getTeamPlayer() != null) {
                p.getTeamPlayer().teleport(team == getParticipantA() ? getArena().getPos1() : getArena().getPos2());
            }
        }
    }
}
