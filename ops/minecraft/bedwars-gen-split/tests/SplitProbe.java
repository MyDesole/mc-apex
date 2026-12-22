package ru.mcapex.splitprobe;

import com.andrei1058.bedwars.BedWars;
import com.andrei1058.bedwars.api.arena.GameState;
import com.andrei1058.bedwars.api.arena.IArena;
import com.andrei1058.bedwars.api.arena.generator.GeneratorType;
import com.andrei1058.bedwars.api.arena.generator.IGenerator;
import com.andrei1058.bedwars.api.arena.team.ITeam;
import com.andrei1058.bedwars.arena.GeneratorSplit;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.server.v1_8_R3.EntityPlayer;
import net.minecraft.server.v1_8_R3.PlayerInteractManager;
import net.minecraft.server.v1_8_R3.WorldServer;
import org.bukkit.craftbukkit.v1_8_R3.CraftServer;
import org.bukkit.craftbukkit.v1_8_R3.CraftWorld;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftItem;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerPickupItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.RegisteredListener;
import org.bukkit.plugin.java.JavaPlugin;

public final class SplitProbe extends JavaPlugin {
    @Override public void onEnable() {
        getServer().getScheduler().runTask(this, () -> {
            try {
                verifySplit();
                getLogger().info("SPLIT_PROBE_PASS 6+4 gave both players 10");
            } catch (Exception | AssertionError failure) {
                getLogger().log(java.util.logging.Level.SEVERE, "SPLIT_PROBE_FAIL", failure);
            }
        });
    }

    private void verifySplit() throws ReflectiveOperationException {
        BedWars.plugin.getConfig().set("enable-gen-split", true);
        World world = getServer().getWorlds().get(0);
        Location origin = world.getSpawnLocation().clone().add(0.5, 1, 0.5);
        List<Player> players = new ArrayList<>();
        players.add(player("SplitFirst", origin));
        players.add(player("SplitSecond", origin.clone().add(2, 0, 0)));
        players.add(player("SplitDistant", origin.clone().add(5, 0, 0)));
        Player first = players.get(0);
        Player second = players.get(1);
        Player distant = players.get(2);
        ITeam team = stub(ITeam.class, (proxy, method, args) -> players);
        IArena arena = stub(IArena.class, (proxy, method, args) -> {
            switch (method.getName()) {
                case "getStatus": return GameState.playing;
                case "isPlayer": return true;
                case "getTeam": return team;
                default: return false;
            }
        });
        IGenerator generator = stub(IGenerator.class, (proxy, method, args) -> {
            switch (method.getName()) {
                case "getBwt": return team;
                case "getArena": return arena;
                case "getLocation": return origin;
                case "getType": return GeneratorType.IRON;
                default: throw new AssertionError(method.getName());
            }
        });

        Field field = GeneratorSplit.class.getDeclaredField("SOURCES");
        field.setAccessible(true);
        Map<?, ?> sources = (Map<?, ?>) field.get(null);
        Item six = markedDrop(world, origin, generator, sources, 6);
        Item four = markedDrop(world, origin, generator, sources, 4);
        GeneratorSplit listener = (GeneratorSplit) Arrays.stream(PlayerPickupItemEvent.getHandlerList().getRegisteredListeners())
                .map(RegisteredListener::getListener)
                .filter(GeneratorSplit.class::isInstance)
                .findFirst().orElseThrow(AssertionError::new);

        first.getInventory().addItem(new ItemStack(Material.IRON_INGOT, 6));
        listener.onPickup(new PlayerPickupItemEvent(first, six, 0));
        second.getInventory().addItem(new ItemStack(Material.IRON_INGOT, 4));
        listener.onPickup(new PlayerPickupItemEvent(second, four, 0));
        if (iron(first) != 10 || iron(second) != 10 || iron(distant) != 0) {
            throw new AssertionError("Unexpected totals " + iron(first) + "/" + iron(second) + "/" + iron(distant));
        }
        Item ordinary = world.dropItem(origin, new ItemStack(Material.IRON_INGOT, 10));
        listener.onPickup(new PlayerPickupItemEvent(first, ordinary, 0));
        if (iron(second) != 10) throw new AssertionError("Ordinary drop was copied");
        six.remove();
        four.remove();
        ordinary.remove();
    }

    private static Item markedDrop(World world, Location origin, IGenerator generator, Map<?, ?> sources, int amount) {
        Item spawned = world.dropItem(origin, new ItemStack(Material.IRON_INGOT, amount));
        GeneratorSplit.mark(spawned, generator);
        Item pickup = (Item) ((CraftItem) spawned).getHandle().getBukkitEntity();
        if (pickup == spawned || sources.keySet().stream().noneMatch(key -> key == pickup)) {
            throw new AssertionError("Generator mark is not anchored to the live entity");
        }
        return pickup;
    }

    private Player player(String name, Location position) {
        WorldServer world = ((CraftWorld) position.getWorld()).getHandle();
        CraftServer server = (CraftServer) getServer();
        EntityPlayer handle = new EntityPlayer(server.getServer(), world,
                new GameProfile(UUID.randomUUID(), name), new PlayerInteractManager(world));
        handle.setPosition(position.getX(), position.getY(), position.getZ());
        return new CraftPlayer(server, handle) {
            @Override public boolean isOnline() { return true; }
        };
    }

    private static int iron(Player player) {
        return Arrays.stream(player.getInventory().getContents())
                .filter(item -> item != null && item.getType() == Material.IRON_INGOT)
                .mapToInt(ItemStack::getAmount).sum();
    }

    private static <T> T stub(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }
}
