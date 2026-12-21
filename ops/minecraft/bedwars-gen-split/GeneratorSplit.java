package com.andrei1058.bedwars.arena;

import com.andrei1058.bedwars.BedWars;
import com.andrei1058.bedwars.api.arena.GameState;
import com.andrei1058.bedwars.api.arena.IArena;
import com.andrei1058.bedwars.api.arena.generator.GeneratorType;
import com.andrei1058.bedwars.api.arena.generator.IGenerator;
import com.andrei1058.bedwars.api.arena.team.ITeam;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftItem;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ItemMergeEvent;
import org.bukkit.event.player.PlayerPickupItemEvent;
import org.bukkit.inventory.ItemStack;
import java.util.Map;
import java.util.WeakHashMap;

public final class GeneratorSplit implements Listener {
    private static final String ENABLED = "enable-gen-split";
    private static final Map<Item, IGenerator> SOURCES = new WeakHashMap<>();
    private static final double SPLIT_RADIUS_SQUARED = 3.0 * 3.0;
    private static boolean registered;

    private GeneratorSplit() {}

    public static void mark(Item drop, IGenerator generator) {
        if (generator.getBwt() == null || !supported(generator, drop.getItemStack().getType())
                || !BedWars.plugin.getConfig().getBoolean(ENABLED)) {
            return;
        }
        if (!registered) {
            BedWars.plugin.getServer().getPluginManager().registerEvents(new GeneratorSplit(), BedWars.plugin);
            registered = true;
        }
        // WindSpigot dropItem returns a fresh wrapper. The entity retains its canonical wrapper until despawn.
        Item pickupItem = (Item) ((CraftItem) drop).getHandle().getBukkitEntity();
        SOURCES.put(pickupItem, generator);
    }

    private static boolean supported(IGenerator generator, Material material) {
        return generator.getType() == GeneratorType.IRON && material == Material.IRON_INGOT
                || generator.getType() == GeneratorType.GOLD && material == Material.GOLD_INGOT;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMerge(ItemMergeEvent event) {
        if (SOURCES.get(event.getEntity()) != SOURCES.get(event.getTarget())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickup(PlayerPickupItemEvent event) {
        Item drop = event.getItem();
        IGenerator generator = SOURCES.get(drop);
        if (generator == null || !BedWars.plugin.getConfig().getBoolean(ENABLED)) {
            return;
        }

        Player collector = event.getPlayer();
        IArena arena = generator.getArena();
        Location origin = generator.getLocation();
        if (arena.getStatus() != GameState.playing || !eligible(arena, collector, origin)) {
            return;
        }
        ItemStack pickedUp = drop.getItemStack();
        if (!supported(generator, pickedUp.getType())) {
            return;
        }
        ITeam team = arena.getTeam(collector);
        if (team == null) {
            return;
        }
        // WindSpigot 1.8 exposes the actual pickup amount during this event.
        ItemStack share = new ItemStack(pickedUp.getType(), pickedUp.getAmount());
        for (Player teammate : team.getMembers()) {
            if (!teammate.equals(collector) && eligible(arena, teammate, origin)) {
                teammate.getInventory().addItem(share.clone());
            }
        }
    }

    private static boolean eligible(IArena arena, Player player, Location origin) {
        if (!player.isOnline() || player.isDead() || !arena.isPlayer(player)
                || arena.isSpectator(player) || arena.isReSpawning(player)) {
            return false;
        }
        Location position = player.getLocation();
        return position.getWorld() == origin.getWorld()
                && position.distanceSquared(origin) <= SPLIT_RADIUS_SQUARED;
    }
}
