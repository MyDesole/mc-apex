package ru.mcapex.tiertests;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.Team;
import java.util.*;

public final class UiProbe extends JavaPlugin {
 public boolean onCommand(CommandSender sender,Command command,String label,String[] args) {
  try {
   Player p=Bukkit.getPlayerExact("TabHigh");if(p==null)throw new IllegalStateException("missing client");
   FbHud.Sidebar board=new FbHud.Sidebar(p);
   List<String> rows=Arrays.asList(UiStyle.RULE,"§d§lПРОФИЛЬ","§7Ник: §fUiPlayer12345678","§7Клан: §f"+UiStyle.value("[EXAMPLE] Long Clan Name",18),"","§d§lЗАБЕГ","§7Время: §f§l123.45","§7Блоки: §f12345","§7Скорость: §f12.3 §7б/с","","§d§lРЕКОРДЫ","§7Лучший: §f12.34 с","§7За сутки: §f12.34 с","§7Попытки: §f12345",UiStyle.FOOTER);
   board.show(UiStyle.title("FASTBRIDGE"),rows);
   for(int i=0;i<rows.size();i++) {
    Team team=p.getScoreboard().getTeam("l"+i);
    if(team.getPrefix().length()>16||team.getSuffix().length()>16||team.getPrefix().endsWith("§")||team.getSuffix().endsWith("§"))throw new AssertionError("1.8 fields "+i);
    String shown=ChatColor.stripColor(team.getPrefix()+team.getSuffix());
    if(!shown.equals(ChatColor.stripColor(rows.get(i))))throw new AssertionError("truncated "+i+": "+shown);
   }
   board.show(UiStyle.title("REPLAY"),Arrays.asList(UiStyle.RULE,"§7Игрок: §fUiPlayer12345678",UiStyle.FOOTER));
   if(p.getScoreboard().getObjective("fb").getDisplayName().length()>32)throw new AssertionError("title");
   if(p.getScoreboard().getEntries().size()!=3)throw new AssertionError("stale lines");
   getLogger().info("UI_PROTOCOL_PASS 15 rows, full nickname and values, legacy team limits, title, stale-row cleanup");
  }catch(Throwable e){getLogger().severe("UI_PROTOCOL_FAIL "+e);}
  return true;
 }
}
