package ru.mcapex.tab;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import me.neznamy.tab.api.TabAPI;
import me.neznamy.tab.api.event.EventHandler;
import me.neznamy.tab.api.event.plugin.TabLoadEvent;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import java.lang.reflect.Method;
import java.net.URLEncoder;
import java.util.*;

/** Keeps the ordinary TAB; the site supplies separate rank, tier and clan colour fields. */
public final class ApexTab extends JavaPlugin implements Listener {
    private Object api;
    private Method get;
    private volatile Map<UUID, Entry> entries = Collections.emptyMap();
    private volatile Map<UUID, BedWarsTab.Entry> bedWarsEntries = Collections.emptyMap();
    private boolean dirty = true, loading;
    private long nextRefresh, lastAttempt;
    private final EventHandler<TabLoadEvent> reload = event -> registerPlaceholders();
    private static final class Entry {
        final String clan, rank, tier;
        Entry(JsonObject row) {
            String tag = TabFormat.clean(value(row, "clan_tag"), 10);
            clan = tag.isEmpty() ? "" : "&8[" + TabFormat.colour(value(row, "clan_color")) + tag + "&8]&r ";
            String prefix = value(row, "tab_prefix");
            rank = prefix.trim().isEmpty() ? "&7" : prefix;
            String suffix = value(row, "tab_tier");
            tier = suffix.isEmpty() ? "" : " " + suffix;
        }
        private static String value(JsonObject row, String name) {
            return row.has(name) && !row.get(name).isJsonNull() ? row.get(name).getAsString() : "";
        }
    }
    @Override public void onEnable() {
        try {
            Plugin owner = Bukkit.getPluginManager().getPlugin("ApexTierTests");
            Method method = owner.getClass().getDeclaredMethod("api"); method.setAccessible(true);
            api = method.invoke(owner);
            get = api.getClass().getDeclaredMethod("get", String.class); get.setAccessible(true);
            registerPlaceholders();
            TabAPI.getInstance().getEventBus().register(TabLoadEvent.class, reload);
            Bukkit.getPluginManager().registerEvents(this, this);
            Bukkit.getScheduler().runTaskTimer(this, () -> tick(), 20L, 20L);
            if (Bukkit.getPluginManager().isPluginEnabled("BedWars1058")) {
                BedWarsTab bedWars = new BedWarsTab();
                Bukkit.getScheduler().runTaskTimer(this, () -> bedWarsEntries = bedWars.snapshot(), 1L, 10L);
            }
            getLogger().info("TAB integration ready: site-coloured clan, original rank, nickname, tier suffix.");
        } catch (Exception error) {
            getLogger().severe("Cannot bind TAB integration: " + error);
            Bukkit.getPluginManager().disablePlugin(this);
        }
    }
    @org.bukkit.event.EventHandler public void join(PlayerJoinEvent event) { dirty = true; }
    private void tick() {
        long now = System.currentTimeMillis();
        if (loading || now - lastAttempt < 5000 || (!dirty && now < nextRefresh)) return;
        final Map<String, UUID> online = new LinkedHashMap<String, UUID>();
        for (Player p : Bukkit.getOnlinePlayers()) online.put(p.getName().toLowerCase(Locale.ROOT), p.getUniqueId());
        dirty = false; nextRefresh = now + 60000;
        if (online.isEmpty()) { entries = Collections.emptyMap(); return; }
        loading = true; lastAttempt = now;
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            try {
                Map<UUID, Entry> next = new HashMap<UUID, Entry>();
                List<String> names = new ArrayList<String>(online.keySet());
                for (int offset = 0; offset < names.size(); offset += 50) {
                    String nicks = String.join(",", names.subList(offset, Math.min(names.size(), offset + 50)));
                    JsonObject response = (JsonObject) get.invoke(api, "/tiers?nicks=" + URLEncoder.encode(nicks, "UTF-8"));
                    for (JsonElement element : response.getAsJsonArray("tiers")) {
                        JsonObject row = element.getAsJsonObject();
                        UUID id = online.get(row.get("nick").getAsString().toLowerCase(Locale.ROOT));
                        if (id != null) next.put(id, new Entry(row));
                    }
                }
                if (isEnabled()) entries = Collections.unmodifiableMap(next);
            } catch (Exception error) { getLogger().warning("Keeping last TAB state: " + error); }
            finally { if (isEnabled()) Bukkit.getScheduler().runTask(this, () -> loading = false); }
        });
    }
    private void registerPlaceholders() {
        me.neznamy.tab.api.placeholder.PlaceholderManager manager = TabAPI.getInstance().getPlaceholderManager();
        manager.registerPlayerPlaceholder("%apextab_clan%", 1000, p -> field(p.getUniqueId(), 0));
        manager.registerPlayerPlaceholder("%apextab_rank%", 1000, p -> field(p.getUniqueId(), 1));
        manager.registerPlayerPlaceholder("%apextab_tier%", 1000, p -> field(p.getUniqueId(), 2));
        manager.registerPlayerPlaceholder("%apextab_team%", 500, p -> {
            BedWarsTab.Entry entry = bedWarsEntries.get(p.getUniqueId());
            return entry == null ? "" : entry.colour;
        });
        manager.registerPlayerPlaceholder("%apextab_spectator%", 500, p -> {
            BedWarsTab.Entry entry = bedWarsEntries.get(p.getUniqueId());
            return entry != null && entry.spectator ? "spectator" : "player";
        });
        manager.registerPlayerPlaceholder("%apextab_order%", 1000, p -> order(p.getUniqueId()));
    }
    private String field(UUID id, int field) {
        Entry entry = entries.get(id);
        return entry == null ? (field == 1 ? "&7" : "") : field == 0 ? entry.clan : field == 1 ? entry.rank : entry.tier;
    }

    private String order(UUID id) {
        Entry entry = entries.get(id);
        return entry == null ? TabOrder.key("", "") : TabOrder.key(entry.rank, entry.tier);
    }

    @Override public void onDisable() {
        try {
            TabAPI.getInstance().getEventBus().unregister(reload);
            for (String id : new String[]{"clan", "rank", "tier", "team", "spectator", "order"}) TabAPI.getInstance().getPlaceholderManager().unregisterPlaceholder("%apextab_" + id + "%");
        } catch (Exception ignored) { }
        entries = Collections.emptyMap();
    }
    @Override public boolean onCommand(CommandSender sender, Command c, String label, String[] args) {
        if (!sender.hasPermission("apextab.admin")) return true;
        if (args.length > 0 && args[0].equalsIgnoreCase("refresh")) dirty = true;
        sender.sendMessage("ApexTab: ordinary layout, cached=" + entries.size());
        for (Player p : Bukkit.getOnlinePlayers()) {
            Entry e = entries.get(p.getUniqueId());
            if (e != null) sender.sendMessage(p.getName() + " text=" + e.clan + e.rank + p.getName() + e.tier);
        }
        return true;
    }
}
