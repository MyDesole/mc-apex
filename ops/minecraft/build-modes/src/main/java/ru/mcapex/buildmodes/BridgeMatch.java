package ru.mcapex.buildmodes;

import dev.revere.alley.feature.arena.Arena;
import dev.revere.alley.feature.arena.internal.types.StandAloneArena;
import dev.revere.alley.feature.kit.Kit;
import dev.revere.alley.feature.match.MatchState;
import dev.revere.alley.feature.match.model.GameParticipant;
import dev.revere.alley.feature.match.model.internal.MatchGamePlayer;
import dev.revere.alley.feature.queue.Queue;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/** Only entering an enemy portal scores. Falling or combat deaths immediately respawn. */
public final class BridgeMatch extends RespawningRoundsMatch {
    public BridgeMatch(Queue queue, Kit kit, Arena arena, boolean ranked,
                       GameParticipant<MatchGamePlayer> a, GameParticipant<MatchGamePlayer> b, Plugin owner) {
        super(queue, kit, arena, ranked, a, b, 5, owner);
    }

    public void enterPortal(Player player) {
        GameParticipant<MatchGamePlayer> team = getParticipant(player);
        if (team == null) return;
        org.bukkit.Location spawn = team == getParticipantA() ? getArena().getPos1() : getArena().getPos2();
        if (getState() != MatchState.RUNNING || getGamePlayer(player).isDead()
                || player.getGameMode() == GameMode.SPECTATOR || player.getGameMode() == GameMode.CREATIVE) {
            player.teleport(spawn);
            return;
        }
        boolean enemy = player.getLocation().getBlock().getType() == Material.ENDER_PORTAL
                && ((StandAloneArena)getArena()).isEnemyPortal(this, player.getLocation(), team);
        if (!enemy) {
            player.teleport(spawn);
            return;
        }
        GameParticipant<MatchGamePlayer> opponent = team == getParticipantA() ? getParticipantB() : getParticipantA();
        opponent.getPlayers().forEach(member -> member.setDead(true));
        setScorer(player.getName());
        handleRoundEnd();
        player.teleport(spawn);
        if (canEndMatch()) {
            setEndTime(System.currentTimeMillis());
            setState(MatchState.ENDING_MATCH);
            getRunnable().setStage(4);
        }
    }

}
