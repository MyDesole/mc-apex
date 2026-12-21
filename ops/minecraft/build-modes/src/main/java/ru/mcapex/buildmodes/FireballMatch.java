package ru.mcapex.buildmodes;

import dev.revere.alley.feature.arena.Arena;
import dev.revere.alley.feature.kit.Kit;
import dev.revere.alley.feature.match.internal.types.BedMatch;
import dev.revere.alley.feature.match.model.GameParticipant;
import dev.revere.alley.feature.match.model.internal.MatchGamePlayer;
import dev.revere.alley.feature.queue.Queue;
import org.bukkit.entity.Player;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.block.Block;
import dev.revere.alley.feature.match.MatchState;

public final class FireballMatch extends BedMatch {
    public FireballMatch(Queue queue, Kit kit, Arena arena, boolean ranked,
            GameParticipant<MatchGamePlayer> a, GameParticipant<MatchGamePlayer> b) {
        super(queue, kit, arena, ranked, a, b);
    }
    @Override public void giveLoadout(Player player, Kit kit) { ModeLoadout.give(this, player, kit); }
    @Override public void handleDisconnect(Player player) {
        MatchExitGuard.prepare(this,player);
        super.handleDisconnect(player);
    }

    public boolean allowGlassBreak(Player player, Block block) {
        if (getState()!=MatchState.RUNNING || player.getGameMode()!=GameMode.SURVIVAL
                || getGamePlayer(player)==null || getGamePlayer(player).isDead() || getGamePlayer(player).isEliminated()) return false;
        Location at=block.getLocation(),min=getArena().getMinimum(),max=getArena().getMaximum();
        if (at.getWorld()!=min.getWorld() || at.getX()<min.getX() || at.getX()>max.getX()
                || at.getY()<min.getY() || at.getY()>max.getY() || at.getZ()<min.getZ() || at.getZ()>max.getZ()) return false;
        if (!DefenceGlass.isGlass(block.getType())) return false;
        addBlockToBrokenBlocksMap(block.getState(),at);
        return true;
    }
}
