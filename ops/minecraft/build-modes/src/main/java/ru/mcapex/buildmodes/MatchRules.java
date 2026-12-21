package ru.mcapex.buildmodes;

import com.andrei1058.bedwars.BedWars;
import dev.revere.alley.AlleyPlugin;
import dev.revere.alley.core.profile.Profile;
import dev.revere.alley.core.profile.ProfileService;
import dev.revere.alley.feature.match.Match;
import dev.revere.alley.feature.match.internal.types.BedMatch;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

final class MatchRules implements Listener {
    private static final float[] FLIGHT_SPEEDS = {0.05f, 0.1f, 0.2f, 0.35f, 0.5f};
    private final Map<UUID, Float> originalSpeeds = new HashMap<>();

    private Match match(Player player) {
        Profile profile = AlleyPlugin.getInstance().getService(ProfileService.class).getProfile(player.getUniqueId());
        return profile == null ? null : profile.getMatch();
    }

    private boolean spectating(Player player) {
        Match match = match(player);
        if (match != null && match.getSpectators().contains(player.getUniqueId())) return true;
        return Bukkit.getPluginManager().isPluginEnabled("BedWars1058") && BedWars.getAPI() != null
                && BedWars.getAPI().getArenaUtil().isSpectating(player);
    }

    boolean speed(CommandSender sender, String[] args) {
        if (!(sender instanceof Player) || !spectating((Player) sender)) {
            sender.sendMessage("§cСкорость полёта доступна во время наблюдения за матчем.");
            return true;
        }
        Player player = (Player) sender;
        if (args.length != 1 || !args[0].matches("[1-5]")) {
            TextComponent menu = new TextComponent("§dСкорость полёта §7· ");
            for (int level = 1; level <= FLIGHT_SPEEDS.length; level++) {
                TextComponent option = new TextComponent("§f[" + level + "] ");
                option.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/specspeed " + level));
                menu.addExtra(option);
            }
            player.spigot().sendMessage(menu);
            return true;
        }


        int level = Integer.parseInt(args[0]);
        originalSpeeds.putIfAbsent(player.getUniqueId(), player.getFlySpeed());
        player.setFlySpeed(FLIGHT_SPEEDS[level - 1]);
        player.sendMessage("§dСкорость наблюдения §f" + level + "/5");
        return true;
    }

    void resetSpeeds(boolean force) {
        Iterator<Map.Entry<UUID, Float>> iterator = originalSpeeds.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, Float> entry = iterator.next();
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null || force || !spectating(player)) {
                if (player != null) player.setFlySpeed(entry.getValue());
                iterator.remove();
            }
        }
    }

    @EventHandler
    public void quit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        Float speed = originalSpeeds.remove(player.getUniqueId());
        if (speed != null) player.setFlySpeed(speed);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void plugins(PlayerCommandPreprocessEvent event) {
        if (event.getPlayer().isOp()) return;
        String command = event.getMessage().substring(1).trim().split("\\s+", 2)[0].toLowerCase(Locale.ROOT);
        String label = command.substring(command.lastIndexOf(':') + 1);
        if (label.equals("pl") || label.equals("plugins")) {
            event.setCancelled(true);
            event.getPlayer().sendMessage("§cЭта команда доступна только операторам.");
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void protectWool(BlockBreakEvent event) {
        if (event.getBlock().getType() != Material.WOOL) return;
        Match match = match(event.getPlayer());
        if (match instanceof BedMatch && !match.getPlacedBlocks().containsValue(event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void drop(PlayerDropItemEvent event) {
        if (match(event.getPlayer()) != null) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void inventoryDrop(InventoryClickEvent event) {
        if (!event.getAction().name().startsWith("DROP_")) return;
        if (event.getWhoClicked() instanceof Player && match((Player) event.getWhoClicked()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void deathDrops(PlayerDeathEvent event) {
        if (match(event.getEntity()) != null) event.getDrops().clear();
    }
}
