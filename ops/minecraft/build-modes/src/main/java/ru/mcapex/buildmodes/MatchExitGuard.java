package ru.mcapex.buildmodes;

import dev.revere.alley.AlleyPlugin;
import dev.revere.alley.core.profile.Profile;
import dev.revere.alley.core.profile.ProfileService;
import dev.revere.alley.core.profile.enums.ProfileState;
import dev.revere.alley.feature.match.Match;
import dev.revere.alley.feature.match.MatchState;
import dev.revere.alley.feature.match.internal.types.DefaultMatch;
import dev.revere.alley.feature.match.model.internal.MatchGamePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** A temporarily dead player is still a participant and must forfeit on exit. */
final class MatchExitGuard implements Listener {
    static void prepare(Match match,Player player) {
        MatchState state=match.getState();
        if (state==MatchState.ENDING_MATCH) return;
        MatchGamePlayer participant=match.getFromAllGamePlayers(player);
        if (participant==null || participant.isDisconnected()) return;
        // DefaultMatch otherwise skips handleDeath for a player waiting to respawn.
        participant.setDead(false);
        // Alley's disconnect method only accepts STARTING/RUNNING, including a forfeit
        // requested while a round is finishing or its next countdown is in progress.
        if (state==MatchState.ENDING_ROUND || state==MatchState.RESTARTING_ROUND) match.setState(MatchState.RUNNING);
    }
    private void prepare(Player player) {
        Profile profile=AlleyPlugin.getInstance().getService(ProfileService.class).getProfile(player.getUniqueId());
        if (profile!=null && profile.getState()==ProfileState.PLAYING && profile.getMatch() instanceof DefaultMatch) prepare(profile.getMatch(),player);
    }
    @EventHandler(priority=EventPriority.LOWEST,ignoreCancelled=true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        String command=event.getMessage().substring(1).trim().split("\\s+",2)[0].toLowerCase(java.util.Locale.ROOT);
        if (command.equals("leave") || command.equals("l") || command.equals("alley:leave")) prepare(event.getPlayer());
    }
    @EventHandler(priority=EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) { prepare(event.getPlayer()); }
}
