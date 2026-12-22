package ru.mcapex.rift;

import java.lang.reflect.Method;
import java.util.Locale;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventException;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

/** The 1.8 Citizens build exposes click events but lacks the command trait. */
public final class RiftQueueNpc {
    private RiftQueueNpc() {}

    public static boolean register(Plugin rift) throws ReflectiveOperationException {
        Plugin citizens = Bukkit.getPluginManager().getPlugin("Citizens");
        if (citizens == null || !citizens.isEnabled()) return false;
        ClassLoader loader = citizens.getClass().getClassLoader();
        Class<? extends Event> clickType = Class.forName(
                "net.citizensnpcs.api.event.NPCRightClickEvent", false, loader).asSubclass(Event.class);
        Class<?> npcType = Class.forName("net.citizensnpcs.api.npc.NPC", false, loader);
        Method getClicker = clickType.getMethod("getClicker");
        Method getNpc = clickType.getMethod("getNPC");
        Method getName = npcType.getMethod("getName");
        Listener listener = new Listener() {};
        Bukkit.getPluginManager().registerEvent(clickType, listener, EventPriority.NORMAL, (ignored, event) -> {
            try {
                Player player = (Player) getClicker.invoke(event);
                if (!RiftLobbyWorld.NAME.equals(player.getWorld().getName())) return;
                String name = ChatColor.stripColor((String) getName.invoke(getNpc.invoke(event)));
                if (name == null) return;
                String label = name.trim().toLowerCase(Locale.ROOT).replace('×', 'x');
                if (!label.matches("gemrush ([2-4])x\\1")) return;
                if (event instanceof Cancellable) ((Cancellable) event).setCancelled(true);
                Runnable open = () -> {
                    if (player.isOnline() && RiftLobbyWorld.NAME.equals(player.getWorld().getName())) {
                        player.performCommand("gemrush join " + label.charAt(8));
                    }
                };
                if (Bukkit.isPrimaryThread()) open.run();
                else Bukkit.getScheduler().runTask(rift, open);
            } catch (ReflectiveOperationException failure) {
                throw new EventException(failure);
            }
        }, rift, true);
        return true;
    }
}
