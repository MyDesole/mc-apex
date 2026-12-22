package dev.revere.alley.feature.arena.schematic.internal;

import com.boydti.fawe.FaweAPI;
import com.boydti.fawe.object.FaweQueue;
import com.sk89q.worldedit.bukkit.BukkitUtil;
import com.sk89q.worldedit.bukkit.BukkitWorld;
import com.sk89q.worldedit.regions.CuboidRegion;
import dev.revere.alley.AlleyPlugin;
import dev.revere.alley.feature.arena.internal.types.StandAloneArena;
import dev.revere.alley.feature.arena.schematic.ArenaSchematicService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

final class TemporaryArenaCleanup {
    private static final String TEMPORARY_WORLD = "temporary_arena_world";
    private static final ThreadLocal<Boolean> FALLBACK = new ThreadLocal<>();
    private TemporaryArenaCleanup() {}

    static boolean enqueue(StandAloneArena arena) {
        AlleyPlugin plugin = AlleyPlugin.getInstance();
        if (!arena.isTemporaryCopy() || !Bukkit.isPrimaryThread() || !plugin.isEnabled()
                || Boolean.TRUE.equals(FALLBACK.get())) return false;

        Location min = arena.getMinimum();
        Location max = arena.getMaximum();
        World world = Bukkit.getWorld(TEMPORARY_WORLD);
        if (world == null || min == null || max == null || min.getWorld() != world || max.getWorld() != world) {
            return false;
        }

        try {
            CuboidRegion region = new CuboidRegion(BukkitUtil.toVector(min), BukkitUtil.toVector(max));
            FaweQueue queue = FaweAPI.createQueue(new BukkitWorld(world), false);
            // Alley allocates a new location for each copy. Preparing its retired chunks can run off-thread.
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> prepare(plugin, arena, world, region, queue));
            return true;
        } catch (RuntimeException | LinkageError failure) {
            logFallback(plugin, failure);
            return false;
        }
    }

    private static void prepare(AlleyPlugin plugin, StandAloneArena arena, World world, CuboidRegion region,
            FaweQueue queue) {
        try {
            queue.setBlocks(region, 0, 0);
        } catch (RuntimeException | LinkageError failure) {
            if (plugin.isEnabled()) {
                Bukkit.getScheduler().runTask(plugin, () -> fallback(plugin, arena, world, failure));
            }
            return;
        }
        if (!plugin.isEnabled()) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (Bukkit.getWorld(TEMPORARY_WORLD) != world) return;
            try {
                if (queue.enqueue()) return;
            } catch (RuntimeException | LinkageError failure) {
                fallback(plugin, arena, world, failure);
                return;
            }
            fallback(plugin, arena, world, new IllegalStateException("FAWE rejected the arena queue"));
        });
    }

    private static void fallback(AlleyPlugin plugin, StandAloneArena arena, World world, Throwable failure) {
        if (Bukkit.getWorld(TEMPORARY_WORLD) != world) return;
        logFallback(plugin, failure);
        FALLBACK.set(true);
        try {
            plugin.getService(ArenaSchematicService.class).delete(arena);
        } finally {
            FALLBACK.remove();
        }
    }

    private static void logFallback(AlleyPlugin plugin, Throwable failure) {
        plugin.getLogger().log(java.util.logging.Level.WARNING,
                "Could not queue temporary arena cleanup. Using the original cleanup.", failure);
    }

}
