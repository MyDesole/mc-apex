package ru.mcapex.tiertests;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.event.NPCRightClickEvent;
import net.citizensnpcs.api.npc.NPC;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

final class FbSelectorNpcs implements Listener {
    private static final String MARKER = "apex-fastbridge-selector";
    private final Plugin plugin;
    private final Map<Integer, NPC> selectors = new HashMap<>();
    private final BiConsumer<Player, Integer> click;

    FbSelectorNpcs(Plugin plugin, BiConsumer<Player, Integer> click) {
        this.plugin = plugin;
        this.click = click;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    NPC at(int lane) { return selectors.get(lane); }

    void show(int lane, FbMap map, Location at) {
        String skin = map.parkour() ? "bedwarspatrol" : "drillmode";
        NPC current = selectors.get(lane);
        if (current != null && current.isSpawned() && current.getEntity().getWorld() == at.getWorld()
                && current.getEntity().getLocation().distanceSquared(at) < 0.1
                && skin.equals(current.data().get(NPC.PLAYER_SKIN_UUID_METADATA))) return;
        remove(lane);

        NPC npc = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER, "§dДистанции");
        npc.data().setPersistent(MARKER, lane);
        npc.data().setPersistent(NPC.SHOULD_SAVE_METADATA, false);
        npc.setProtected(true);
        for (NPC source : CitizensAPI.getNPCRegistry()) {
            if (source == npc || !skin.equalsIgnoreCase(source.data().get(NPC.PLAYER_SKIN_UUID_METADATA, ""))) continue;
            for (String key : new String[]{NPC.PLAYER_SKIN_TEXTURE_PROPERTIES_METADATA, NPC.PLAYER_SKIN_TEXTURE_PROPERTIES_SIGN_METADATA,
                    "cached-skin-uuid", "cached-skin-uuid-name"}) {
                Object value = source.data().get(key);
                if (value != null) npc.data().setPersistent(key, value);
            }
            break;
        }
        npc.data().setPersistent(NPC.PLAYER_SKIN_UUID_METADATA, skin);
        npc.data().setPersistent(NPC.PLAYER_SKIN_USE_LATEST, false);
        if (npc.spawn(at)) selectors.put(lane, npc);
        else npc.getOwningRegistry().deregister(npc);
    }

    void remove(int lane) {
        NPC npc = selectors.remove(lane);
        if (npc != null) npc.getOwningRegistry().deregister(npc);
    }

    @EventHandler
    public void onClick(NPCRightClickEvent event) {
        Integer lane = event.getNPC().data().get(MARKER);
        if (lane == null) return;
        event.setCancelled(true);
        Player player = event.getClicker();
        NPC npc = event.getNPC();
        Runnable open = () -> {
            if (player.isOnline() && selectors.get(lane) == npc) click.accept(player, lane);
        };
        if (Bukkit.isPrimaryThread()) open.run();
        else Bukkit.getScheduler().runTask(plugin, open);
    }
}
