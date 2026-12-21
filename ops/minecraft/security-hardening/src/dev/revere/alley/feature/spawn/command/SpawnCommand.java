package dev.revere.alley.feature.spawn.command;

import dev.revere.alley.common.PlayerUtil;
import dev.revere.alley.core.locale.internal.impl.message.GlobalMessagesLocaleImpl;
import dev.revere.alley.core.profile.Profile;
import dev.revere.alley.core.profile.ProfileService;
import dev.revere.alley.feature.ffa.FFAMatch;
import dev.revere.alley.feature.ffa.FFAState;
import dev.revere.alley.feature.hotbar.HotbarService;
import dev.revere.alley.feature.spawn.SpawnService;
import dev.revere.alley.library.command.BaseCommand;
import dev.revere.alley.library.command.CommandArgs;
import dev.revere.alley.library.command.annotation.CommandData;
import org.bukkit.entity.Player;

public final class SpawnCommand extends BaseCommand {
    @CommandData(name = "spawn", usage = "/spawn", description = "Вернуться в лобби.")
    @Override public void onCommand(CommandArgs args) {
        Player player = args.getPlayer();
        Profile profile = plugin.getService(ProfileService.class).getProfile(player.getUniqueId());
        if (profile == null) return;
        switch (profile.getState()) {
            case FFA:
                FFAMatch match = profile.getFfaMatch();
                if (match == null || match.getGameFFAPlayer(player) == null) return;
                if (match.getGameFFAPlayer(player).getState() == FFAState.FIGHTING) {
                    match.teleportToSafeZone(player);
                } else {
                    match.leave(player);
                }
                return;
            case SPECTATING:
                if (profile.getMatch() != null) profile.getMatch().removeSpectator(player, false);
                return;
            case LOBBY:
                PlayerUtil.reset(player, false, true);
                plugin.getService(SpawnService.class).teleportToSpawn(player);
                plugin.getService(HotbarService.class).applyHotbarItems(player);
                player.sendMessage(getString(GlobalMessagesLocaleImpl.SPAWN_TELEPORTED));
                return;
            default:
                // Do not let a public /spawn bypass queues, active games, tournaments or editors.
                player.sendMessage(getString(GlobalMessagesLocaleImpl.ERROR_YOU_MUST_BE_IN_LOBBY));
        }
    }
}
