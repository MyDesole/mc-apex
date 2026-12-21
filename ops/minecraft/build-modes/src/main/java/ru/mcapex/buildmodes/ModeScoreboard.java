package ru.mcapex.buildmodes;

import dev.revere.alley.AlleyPlugin;
import dev.revere.alley.core.profile.Profile;
import dev.revere.alley.core.profile.ProfileService;
import dev.revere.alley.library.assemble.AssembleAdapter;
import dev.revere.alley.visual.scoreboard.utility.ScoreboardUtil;
import org.bukkit.entity.Player;
import java.util.ArrayList;
import java.util.List;

/** Alley's stock StickFight renderer hardcodes five goal indicators. */
final class ModeScoreboard implements AssembleAdapter {
    private final AssembleAdapter delegate;
    ModeScoreboard(AssembleAdapter delegate) { this.delegate=delegate; }
    @Override public String getTitle(Player player) { return delegate.getTitle(player); }
    @Override public List<String> getLines(Player player) {
        List<String> lines=delegate.getLines(player);
        Profile profile=AlleyPlugin.getInstance().getService(ProfileService.class).getProfile(player.getUniqueId());
        if (lines==null || profile==null || !(profile.getMatch() instanceof StickMatch)) return lines;
        List<String> result=new ArrayList<>(lines.size());
        for (String line:lines) {
            for (int score=0;score<=5;score++) line=line.replace(ScoreboardUtil.visualizeGoals(score,5),ScoreboardUtil.visualizeGoals(score,3));
            result.add(line);
        }
        return result;
    }
}
