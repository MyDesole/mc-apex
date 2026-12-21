package ru.mcapex.buildmodes;

import dev.revere.alley.core.profile.ProfileService;
import dev.revere.alley.feature.arena.Arena;
import dev.revere.alley.feature.arena.ArenaService;
import dev.revere.alley.feature.kit.Kit;
import dev.revere.alley.feature.kit.KitService;
import dev.revere.alley.feature.match.MatchService;
import dev.revere.alley.feature.match.MatchState;
import dev.revere.alley.feature.match.internal.types.DefaultMatch;
import dev.revere.alley.feature.match.model.GameParticipant;
import dev.revere.alley.feature.match.model.internal.MatchGamePlayer;
import org.bukkit.Bukkit;

/** Use the real /leave command; include native Alley modes as regression coverage. */
public final class LeaveServerTest extends ModesServerTest {
    final String[] modes={"TheBridge","StickFight","FireballFight","Boxing","Sumo","BedFight",
            "TheBridge","StickFight","FireballFight","BedFight","TheBridge"};
    final String[] phases={"running","running","running","running","running","running",
            "starting","round","respawn","respawn","quit"};
    int index;
    int failures;
    @Override public void onEnable() {
        until(() -> Bukkit.getPlayerExact("ModesTestA")!=null && Bukkit.getPlayerExact("ModesTestB")!=null, () -> {
            a=Bukkit.getPlayerExact("ModesTestA");b=Bukkit.getPlayerExact("ModesTestB");next();
        },1000);
    }
    void next() {
        if (index==modes.length) {
            check(failures==0,"leave failures: "+failures);
            getLogger().info("LEAVE_TEST_PASS all managed and native matches returned opponent and removed arena");
            Bukkit.shutdown();return;
        }
        String mode=modes[index],phase=phases[index++];
        Kit kit=service(KitService.class).getKit(mode);
        Arena arena=service(ArenaService.class).selectArenaWithPotentialTemporaryCopy(
                service(ArenaService.class).getArenaByName("ApexFireballFight"));
        service(MatchService.class).createAndStartMatch(kit,arena,
                new GameParticipant<>(new MatchGamePlayer(a.getUniqueId(),a.getName())),
                new GameParticipant<>(new MatchGamePlayer(b.getUniqueId(),b.getName())),false,false,false);
        match=service(ProfileService.class).getProfile(a.getUniqueId()).getMatch();match.setAffectStatistics(false);
        Runnable leave=() -> {
            if (phase.equals("quit")) a.kickPlayer("Validation of disconnect cleanup");
            else {
                org.bukkit.event.player.PlayerCommandPreprocessEvent command=new org.bukkit.event.player.PlayerCommandPreprocessEvent(a,"/leave");
                Bukkit.getPluginManager().callEvent(command);
                check(!command.isCancelled() && a.performCommand(command.getMessage().substring(1)),"leave command not dispatched");
            }
            after(160, () -> {
                boolean left=!a.isOnline() || service(ProfileService.class).getProfile(a.getUniqueId()).getMatch()==null;
                boolean opponent=service(ProfileService.class).getProfile(b.getUniqueId()).getMatch()==null;
                boolean removed=!service(MatchService.class).getMatches().contains(match)
                        && !service(ArenaService.class).getTemporaryArenas().contains(arena);
                boolean winner=((DefaultMatch)match).getWinner()!=null
                        && ((DefaultMatch)match).getWinner().containsPlayer(b.getUniqueId());
                boolean lobby=b.getWorld().getName().equals("test-world") && (!a.isOnline() || a.getWorld().getName().equals("test-world"));
                getLogger().info("LEAVE_CASE "+mode+"/"+phase+" left="+left+" opponent="+opponent+" removed="+removed+" correctWinner="+winner+" lobby="+lobby);
                if (!left || !opponent || !removed || !winner || !lobby) failures++;
                if (!removed) match.endMatch();
                after(10,this::next);
            });
        };
        if (phase.equals("starting")) { leave.run();return; }
        until(() -> match.getState()==MatchState.RUNNING, () -> {
            if (phase.equals("respawn")) {
                match.handleDeath(a,org.bukkit.event.entity.EntityDamageEvent.DamageCause.VOID);
                after(5, () -> { check(match.getFromAllGamePlayers(a).isDead(),"respawn case must be pending");leave.run(); });
            } else if (phase.equals("round")) {
                Bukkit.getPluginManager().callEvent(new org.bukkit.event.block.BlockBreakEvent(findBedNear(match.getArena().getPos2()),a));
                check(match.getState()==MatchState.ENDING_ROUND,"round case must be ending");leave.run();
            } else leave.run();
        },400);
    }
}
