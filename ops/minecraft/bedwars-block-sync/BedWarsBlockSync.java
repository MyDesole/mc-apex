package ru.mcapex.bedwars;

import com.andrei1058.bedwars.api.arena.GameState;
import com.andrei1058.bedwars.api.arena.IArena;
import com.andrei1058.bedwars.arena.Arena;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.server.v1_8_R3.BlockPosition;
import net.minecraft.server.v1_8_R3.PacketPlayOutBlockChange;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.craftbukkit.v1_8_R3.CraftWorld;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.plugin.java.JavaPlugin;

public final class BedWarsBlockSync extends JavaPlugin implements Listener {
    private static final int MAX_BLOCKS_PER_PLAYER_PER_TICK = 32;
    private final Map<Player, PendingBlocks> pending = new HashMap<>();

    @Override public void onEnable() {
        getServer().getPluginManager().registerEvents(this, this);
    }

    @Override public void onDisable() {
        pending.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlace(BlockPlaceEvent event) {
        queue(event.getPlayer(), event.getBlockPlaced());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onBreak(BlockBreakEvent event) {
        queue(event.getPlayer(), event.getBlock());
    }

    private void queue(Player player, Block block) {
        IArena arena = Arena.getArenaByPlayer(player);
        if (arena == null || arena.getStatus() != GameState.playing || arena.getWorld() != block.getWorld()
                || arena.isSpectator(player)) return;

        if (pending.isEmpty()) getServer().getScheduler().runTask(this, this::sendUpdates);
        PendingBlocks updates = pending.get(player);
        if (updates == null || updates.arena != arena) {
            updates = new PendingBlocks(arena);
            pending.put(player, updates);
        }
        if (updates.blocks.size() < MAX_BLOCKS_PER_PLAYER_PER_TICK) updates.blocks.add(block);
    }

    private void sendUpdates() {
        try {
            for (Map.Entry<Player, PendingBlocks> entry : pending.entrySet()) {
                Player player = entry.getKey();
                PendingBlocks updates = entry.getValue();
                IArena arena = updates.arena;
                if (!player.isOnline() || Arena.getArenaByPlayer(player) != arena
                        || arena.getStatus() != GameState.playing || arena.isSpectator(player)) continue;
                World world = player.getWorld();
                for (Block block : updates.blocks) {
                    if (block.getWorld() != world || !world.isChunkLoaded(block.getX() >> 4, block.getZ() >> 4)) continue;
                    BlockPosition position = new BlockPosition(block.getX(), block.getY(), block.getZ());
                    PacketPlayOutBlockChange packet = new PacketPlayOutBlockChange(((CraftWorld) world).getHandle(), position);
                    ((CraftPlayer) player).getHandle().playerConnection.sendPacket(packet);
                }
            }
        } finally {
            pending.clear();
        }
    }

    private static final class PendingBlocks {
        final IArena arena;
        final Set<Block> blocks = new LinkedHashSet<>();

        PendingBlocks(IArena arena) {
            this.arena = arena;
        }
    }
}
