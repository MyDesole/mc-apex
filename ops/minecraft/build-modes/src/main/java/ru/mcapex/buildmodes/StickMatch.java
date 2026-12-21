package ru.mcapex.buildmodes;

import dev.revere.alley.feature.arena.Arena;
import dev.revere.alley.feature.arena.internal.types.StandAloneArena;
import dev.revere.alley.feature.kit.Kit;
import dev.revere.alley.feature.match.MatchState;
import dev.revere.alley.feature.match.model.GameParticipant;
import dev.revere.alley.feature.match.model.internal.MatchGamePlayer;
import dev.revere.alley.feature.queue.Queue;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import java.util.ArrayList;
import java.util.List;

public final class StickMatch extends RespawningRoundsMatch {
    public StickMatch(Queue queue, Kit kit, Arena arena, boolean ranked,
            GameParticipant<MatchGamePlayer> a, GameParticipant<MatchGamePlayer> b, Plugin owner) {
        super(queue, kit, arena, ranked, a, b, 3, owner);
    }
    public void breakBed(Player player, Block block) {
        if (getState() != MatchState.RUNNING || getGamePlayer(player) == null || getGamePlayer(player).isDead()
                || block.getType() != Material.BED_BLOCK) return;
        GameParticipant<MatchGamePlayer> team = getParticipant(player);
        org.bukkit.Location own=team==getParticipantA()?getArena().getPos1():getArena().getPos2();
        org.bukkit.Location enemy=team==getParticipantA()?getArena().getPos2():getArena().getPos1();
        if (block.getLocation().distanceSquared(enemy)>=block.getLocation().distanceSquared(own)) {
            player.sendMessage("§cНельзя ломать свою кровать."); return;
        }
        List<BlockState> halves = new ArrayList<>();
        halves.add(block.getState());
        for (BlockFace face : new BlockFace[]{BlockFace.NORTH,BlockFace.SOUTH,BlockFace.EAST,BlockFace.WEST}) {
            Block adjacent = block.getRelative(face);
            if (adjacent.getType() == Material.BED_BLOCK) halves.add(adjacent.getState());
        }
        for (BlockState half : halves) addBlockToBrokenBlocksMap(half, half.getLocation());
        for (BlockState half : halves) half.getBlock().setType(Material.AIR, false);
        sendMessage(getTeamColor(team) + player.getName() + " §7разрушил кровать соперника!");
        Player victim = (team == getParticipantA() ? getParticipantB() : getParticipantA()).getLeader().getTeamPlayer();
        scoreBed(victim, player);
    }
}
