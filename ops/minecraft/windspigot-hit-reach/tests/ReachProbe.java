import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import com.windpvp.windspigot.config.WindSpigotConfig;
import java.util.UUID;
import com.google.common.collect.ListMultimap;
import com.windpvp.windspigot.WindSpigot;
import java.lang.reflect.Field;
import org.apache.commons.lang3.tuple.Pair;
import org.bukkit.Location;
import net.minecraft.server.v1_8_R3.EnumProtocolDirection;
import net.minecraft.server.v1_8_R3.NetworkManager;
import net.minecraft.server.v1_8_R3.PlayerConnection;
import net.minecraft.server.v1_8_R3.ApexAttackReach;
import net.minecraft.server.v1_8_R3.EntityPlayer;
import net.minecraft.server.v1_8_R3.PacketDataSerializer;
import net.minecraft.server.v1_8_R3.PacketPlayInUseEntity;
import net.minecraft.server.v1_8_R3.PlayerInteractManager;
import net.minecraft.server.v1_8_R3.WorldServer;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.craftbukkit.v1_8_R3.CraftServer;
import org.bukkit.craftbukkit.v1_8_R3.CraftWorld;
import org.bukkit.plugin.java.JavaPlugin;

public final class ReachProbe extends JavaPlugin {
    private static final double REACH_SQUARED = 3.5 * 3.5;

    @Override public void onEnable() {
        getServer().getScheduler().runTask(this, () -> {
            try {
                checkReach();
                checkChase();
                getLogger().info("REACH_PROBE_PASS previous look, unchanged distance cap, walls and 9 chase latency pairs");
            } catch (Exception | AssertionError failure) {
                getLogger().log(java.util.logging.Level.SEVERE, "REACH_PROBE_FAIL", failure);
            }
        });
    }

    private void checkReach() throws IOException {
        WindSpigotConfig.improvedHitDetection = false;
        WindSpigotConfig.creativeBypass = false;
        WindSpigotConfig.maxReachSqrd = REACH_SQUARED;
        World world = getServer().getWorlds().get(0);
        for (int x = 99; x <= 103; x++) {
            for (int y = 65; y <= 68; y++) {
                for (int z = 100; z <= 107; z++) {
                    world.getBlockAt(x, y, z).setType(Material.AIR);
                }
            }
        }

        EntityPlayer attacker = player(world, "ReachAttacker", 100.5, 65, 100.5);
        EntityPlayer victim = player(world, "ReachVictim", 101.2, 65, 104.3);
        PacketPlayInUseEntity attack = new PacketPlayInUseEntity();
        PacketDataSerializer payload = new PacketDataSerializer(Unpooled.buffer());
        try {
            payload.b(victim.getId());
            payload.a(PacketPlayInUseEntity.EnumEntityUseAction.ATTACK);
            attack.a(payload);
        } finally {
            payload.release();
        }
        attacker.yaw = attacker.lastYaw = -17;
        requireRejected(attacker, victim, attack, "grazing look beyond 3.5");

        attacker.lastYaw = -9;
        double squared = ApexAttackReach.distanceSquared(attacker, victim, attack);
        if (!Double.isFinite(squared) || squared > REACH_SQUARED || squared < 3.35 * 3.35) {
            throw new AssertionError("Previous in-range look must succeed: " + squared);
        }

        victim.setPosition(101.2, 65, 104.7);
        requireRejected(attacker, victim, attack, "both looks beyond 3.5");

        victim.setPosition(101.2, 65, 104.3);
        for (int x = 100; x <= 101; x++) {
            world.getBlockAt(x, 66, 102).setType(Material.STONE);
        }
        requireRejected(attacker, victim, attack, "blocked by wall");
    }

    @SuppressWarnings("unchecked")
    private void checkChase() throws Exception {
        World world = getServer().getWorlds().get(0);
        EntityPlayer attacker = player(world, "ChaseAttacker", 100.5, 65, 100.5);
        EntityPlayer victim = player(world, "ChaseVictim", 101.2, 65, 105);
        attacker.playerConnection = new PlayerConnection(((CraftServer) getServer()).getServer(),
                new NetworkManager(EnumProtocolDirection.SERVERBOUND), attacker);
        victim.playerConnection = new PlayerConnection(((CraftServer) getServer()).getServer(),
                new NetworkManager(EnumProtocolDirection.SERVERBOUND), victim);
        WindSpigotConfig.improvedHitDetection = true;
        Object compensator = WindSpigot.getInstance().getLagCompensator();
        Field field = compensator.getClass().getDeclaredField("locationTimes");
        field.setAccessible(true);
        ListMultimap<UUID, Pair<Location, Long>> history =
                (ListMultimap<UUID, Pair<Location, Long>>) field.get(compensator);
        PacketPlayInUseEntity attack = new PacketPlayInUseEntity();
        PacketDataSerializer payload = new PacketDataSerializer(Unpooled.buffer());
        payload.b(victim.getId());
        payload.a(PacketPlayInUseEntity.EnumEntityUseAction.ATTACK);
        attack.a(payload);
        payload.release();

        for (int attackerPing : new int[]{20, 60, 150}) {
            for (int victimPing : new int[]{20, 60, 150}) {
                attacker.ping = attackerPing;
                victim.ping = victimPing;
                attacker.yaw = attacker.lastYaw = -9;
                for (int x = 97; x <= 104; x++) {
                    for (int z = 100; z <= 107; z++) {
                        world.getBlockAt(x, 66, z).setType(Material.AIR);
                    }
                }
                history.removeAll(victim.getUniqueID());
                long now = System.currentTimeMillis();
                // Deterministic target history at 20 TPS, covering all tested RTTs.
                for (int age = 1000; age >= 0; age -= 50) {
                    history.put(victim.getUniqueID(), Pair.of(new Location(world, 99, 65, 102.9), now - age));
                }
                String label = attackerPing + "/" + victimPing;
                requireAccepted(attacker, victim, attack, "chase " + label);
                world.getBlockAt(100, 66, 102).setType(Material.STONE);
                requireAccepted(attacker, victim, attack, "chase next to block " + label);
                for (int x = 97; x <= 104; x++) {
                    world.getBlockAt(x, 66, 102).setType(Material.STONE);
                }
                requireRejected(attacker, victim, attack, "closed wall " + label);
                history.removeAll(victim.getUniqueID());
                for (int x = 97; x <= 104; x++) world.getBlockAt(x, 66, 102).setType(Material.AIR);
                requireRejected(attacker, victim, attack, "no in-range history " + label);
            }
        }
        WindSpigotConfig.improvedHitDetection = false;
    }

    private static void requireAccepted(EntityPlayer attacker, EntityPlayer victim,
                                        PacketPlayInUseEntity attack, String scenario) {
        double squared = ApexAttackReach.distanceSquared(attacker, victim, attack);
        if (!Double.isFinite(squared) || squared > REACH_SQUARED) {
            throw new AssertionError("Rejected " + scenario + ": " + squared);
        }
    }

    private EntityPlayer player(World world, String name, double x, double y, double z) {
        WorldServer handle = ((CraftWorld) world).getHandle();
        EntityPlayer player = new EntityPlayer(((CraftServer) getServer()).getServer(), handle,
                new GameProfile(UUID.randomUUID(), name), new PlayerInteractManager(handle));
        player.setPosition(x, y, z);
        return player;
    }

    private static void requireRejected(EntityPlayer attacker, EntityPlayer victim,
                                        PacketPlayInUseEntity attack, String scenario) {
        double squared = ApexAttackReach.distanceSquared(attacker, victim, attack);
        if (squared <= REACH_SQUARED) throw new AssertionError("Accepted " + scenario + ": " + squared);
    }
}
