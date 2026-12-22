package ru.mcapex.tiertests;

import me.neznamy.tab.api.TabAPI;
import me.neznamy.tab.api.TabPlayer;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.node.types.InheritanceNode;
import net.luckperms.api.node.types.PrefixNode;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

/** Isolated-server fixture; never packaged in production ApexTab.jar. */
public class ApexTierTests extends JavaPlugin implements Listener {
    Object api() { return new TestApi(); }
    private final class TestApi {
        com.google.gson.JsonObject get(String path) {
            com.google.gson.JsonObject response = new com.google.gson.JsonObject();
            com.google.gson.JsonArray rows = new com.google.gson.JsonArray();
            for (org.bukkit.entity.Player p : Bukkit.getOnlinePlayers()) {
                com.google.gson.JsonObject row = new com.google.gson.JsonObject();
                String name = p.getName();
                row.addProperty("nick", name);
                row.addProperty("clan_tag", name.equals("TabHigh") ? (changed ? "NEW" : "APX") : "");
                row.addProperty("clan_color", "#ff5555");
                if (name.equals("TabAdmin")) row.addProperty("tab_prefix", "&c&lᴀᴅᴍɪɴ &r");
                else if (name.equals("TabLegend")) row.addProperty("tab_prefix", "&5&lʟᴇɢ&d&lᴇɴᴅ &r");
                else if (name.equals("TabMvp")) row.addProperty("tab_prefix", "&3&lᴍ&b&lᴠᴘ &r");
                else if (name.equals("TabVip")) row.addProperty("tab_prefix", "&a&lᴠɪᴘ &r");
                else row.addProperty("tab_prefix", "");
                row.addProperty("tab_tier", tierOf(name).isEmpty() ? "" : "&b&l" + tierOf(name) + "&r");
                rows.add(row);
            }
            response.add("tiers", rows); return response;
        }
    }
    private boolean changed;
    @Override public void onEnable() {
        LuckPermsProvider.get().getGroupManager().createAndLoadGroup("vip").join();
        LuckPermsProvider.get().getGroupManager().createAndLoadGroup("admin").join();
        LuckPermsProvider.get().getGroupManager().createAndLoadGroup("curator").join();
        Bukkit.getPluginManager().registerEvents(this, this);
    }
    String tierOf(String name) {
        if (name.equals("TabHigh")) return changed ? "D" : "S+";
        if (name.equals("TabLow")) return changed ? "S+" : "A";
        if (name.equals("TabMvp")) return "A";
        if (name.equals("TabVip") || name.equals("TabLegend")) return "E";
        return "";
    }
    String[] siteOf(String name) { return new String[]{"Clan", name.equals("TabHigh") ? (changed ? "NEW" : "APX") : "", "0"}; }
    @org.bukkit.event.EventHandler public void join(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        String group = p.getName().equals("TabAdmin") ? "admin" : p.getName().equals("TabVip") ? "vip" : p.getName().equals("TabLow") ? "curator" : "default";
        net.luckperms.api.model.user.User user = LuckPermsProvider.get().getUserManager().getUser(p.getUniqueId());
        user.transientData().add(InheritanceNode.builder(group).build());
        if (p.getName().equals("TabAdmin")) user.transientData().add(PrefixNode.builder("&c&lᴀᴅᴍɪɴ &b&lC &r", 1000).build());
        if (p.getName().equals("TabVip")) user.transientData().add(PrefixNode.builder("&a&lᴠɪᴘ &r", 1000).build());
    }
    private void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
    @Override public boolean onCommand(CommandSender sender, Command c, String label, String[] args) {
        if (args.length > 0 && args[0].equals("change")) { changed = true; Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "apextab refresh"); return true; }
        try {
            TabAPI api = TabAPI.getInstance();
            String[] order = changed
                    ? new String[]{"TabAdmin","TabLegend","TabMvp","TabVip","TabLow","TabHigh"}
                    : new String[]{"TabAdmin","TabLegend","TabMvp","TabVip","TabHigh","TabLow"};
            String previous = null;
            for (String name : order) {
                TabPlayer p = api.getPlayer(name);
                check(p != null && p.isLoaded(), "loaded: " + name);
                String team = api.getSortingManager().getOriginalTeamName(p);
                check(team != null, "sorting active: " + name);

                check(previous == null || previous.compareTo(team) < 0, "unexpected team sorting for " + name + ": " + previous + " >= " + team);
                previous = team;
                String prefix = api.getTabListFormatManager().getOriginalReplacedPrefix(p);
                getLogger().info("TAB_PREFIX " + name + " raw=" + api.getTabListFormatManager().getOriginalRawPrefix(p) + " replaced=" + prefix);
                check(!prefix.contains("%"), "unresolved placeholder: " + name);
                // TAB 6.2.1 getOriginalReplacedPrefix returns only the last placeholder.
                // The clan + prefix combination is asserted on actual outgoing packets by Python.
                if (name.equals("TabHigh") || name.equals("TabLow")) check(prefix.endsWith("§7") || prefix.endsWith("&7"), "ordinary nickname is grey");
                if (name.equals("TabVip")) check(prefix.contains("ᴠɪᴘ"), "inherited VIP with default primary group");
                if (name.equals("TabAdmin")) {
                    check(prefix.contains("ᴀᴅᴍɪɴ"), "original admin prefix");
                    check(prefix.contains("§l") || prefix.contains("&l"), "original bold style");
                }
                String suffix = api.getTabListFormatManager().getOriginalReplacedSuffix(p);
                check(suffix.contains(tierOf(name)), "tier after nickname: " + name);
            }
            check(api.getLayoutManager() == null, "wide layout disabled");
            getLogger().info("TAB_SERVER_PASS " + (changed ? "changed" : "initial"));
        } catch (Throwable error) { error.printStackTrace(); getLogger().severe("TAB_SERVER_FAIL " + error); }
        return true;
    }
}
