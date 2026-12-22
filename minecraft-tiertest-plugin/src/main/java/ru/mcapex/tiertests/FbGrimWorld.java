package ru.mcapex.tiertests;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.plugin.Plugin;

final class FbGrimWorld implements Listener {
    private final Map<UUID, PermissionAttachment> attachments = new HashMap<>();
    private final Plugin plugin;
    private final World world;

    FbGrimWorld(Plugin plugin, World world) {
        this.plugin = plugin;
        this.world = world;
        Bukkit.getPluginManager().registerEvents(this, plugin);
        for (Player player : world.getPlayers()) sync(player);
    }

    @EventHandler public void changed(PlayerChangedWorldEvent event) { sync(event.getPlayer()); }
    @EventHandler public void joined(PlayerJoinEvent event) { sync(event.getPlayer()); }
    @EventHandler public void quit(PlayerQuitEvent event) { clear(event.getPlayer()); }

    private void sync(Player player) {
        if (player.getWorld() == world) {
            if (attachments.containsKey(player.getUniqueId())) return;
            PermissionAttachment attachment = player.addAttachment(plugin);
            attachment.setPermission("grim.disabled", true);
            attachment.setPermission("grim.nomodifypacket", true);
            attachment.setPermission("grim.nosetback", true);
            attachments.put(player.getUniqueId(), attachment);
            updateGrim(player);
        } else clear(player);
    }

    private void clear(Player player) {
        PermissionAttachment prior = attachments.remove(player.getUniqueId());
        if (prior == null) return;
        player.removeAttachment(prior);
        updateGrim(player);
    }

    private void updateGrim(Player player) {
        Plugin grim = Bukkit.getPluginManager().getPlugin("GrimAC");
        if (grim == null || !grim.isEnabled()) return;
        try {
            Class<?> api = Class.forName("ac.grim.grimac.GrimAPI", false, grim.getClass().getClassLoader());
            Object manager = api.getMethod("getPlayerDataManager").invoke(api.getField("INSTANCE").get(null));
            Method find = manager.getClass().getMethod("getPlayer", UUID.class);
            Object data = find.invoke(manager, player.getUniqueId());
            if (data != null) data.getClass().getMethod("updatePermissions").invoke(data);
        } catch (ReflectiveOperationException | LinkageError failure) {
            plugin.getLogger().warning("FastBridge Grim permission refresh: " + failure);
        }
    }

    void close() {
        for (Player player : Bukkit.getOnlinePlayers()) clear(player);
    }
}
