package local.bwmenu;

import eu.decentsoftware.holograms.api.DHAPI;
import eu.decentsoftware.holograms.api.holograms.Hologram;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.api.npc.NPCRegistry;
import net.citizensnpcs.api.trait.trait.Spawned;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.EntityType;

final class FormatNpcs {
    private static final String[] FORMATS = {"8x1", "8x2", "2x4", "4x3", "4x4", "4x8"};
    private static final String[] SKINS = {"drillmode", "mydesole", "bedwarspatrol", "drillmode", "mydesole", "bedwarspatrol"};
    private static final int[][] POSITIONS = {
            {26213, 129}, {26220, 135}, {26223, 141}, {26223, 147}, {26220, 153}, {26213, 159}
    };
    private static final int FLOOR = 66;
    private static final int OLD_X = 26220;
    private static final String[] OLD_LABELS = {"bw_doubles", "bw_quadro", "bw_eightTeams"};
    private final BedWarsLobbyMenu plugin;
    private final Map<String, NPC> managed = new LinkedHashMap<>();
    private World world;

    FormatNpcs(BedWarsLobbyMenu plugin) { this.plugin = plugin; }

    String scope(NPC npc) {
        for (Map.Entry<String, NPC> entry : managed.entrySet()) {
            if (npc.equals(entry.getValue())) return entry.getKey();
        }
        return null;
    }

    void start() {
        world = Bukkit.getWorld(plugin.getConfig().getString("lobby-world"));
        if (world == null) {
            plugin.getLogger().warning("BedWars lobby world not loaded");
            return;
        }
        if (!plugin.getConfig().getBoolean("semicircle-installed") && !buildPedestals()) return;
        for (int i = 0; i < FORMATS.length; i++) {
            String format = FORMATS[i];
            Location location = savedLocation(format, defaultLocation(i));
            NPC npc = spawn(format, location, skin(i));
            if (npc == null) continue;
            managed.put(format, npc);
            showLabel(format, location);
        }
        if (managed.size() != FORMATS.length) return;
        for (String name : OLD_LABELS) {
            Hologram old = DHAPI.getHologram(name);
            if (old != null && world.equals(old.getLocation().getWorld())) {
                old.setDefaultVisibleState(false);
                old.hideAll();
            }
        }
        NPCRegistry registry = CitizensAPI.getNPCRegistry();
        for (String id : new String[]{"10", "11", "12"}) {
            String uuid = plugin.getConfig().getString("npcs." + id + ".uuid");
            if (uuid == null) continue;
            NPC old = registry.getByUniqueId(UUID.fromString(uuid));
            if (old == null || old.getStoredLocation() == null || !world.equals(old.getStoredLocation().getWorld())) continue;
            if (old.isSpawned()) old.despawn();
            old.getTrait(Spawned.class).setSpawned(false);
        }
    }

    private boolean buildPedestals() {
        for (int[] position : POSITIONS) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    int x = position[0] + dx, z = position[1] + dz;
                    Block base = world.getBlockAt(x, FLOOR + 1, z);
                    boolean centre = dx == 0 && dz == 0;
                    boolean matching = centre ? base.getType() == Material.SMOOTH_BRICK
                            : base.getType() == Material.STEP && base.getData() == 5;
                    if (!world.getBlockAt(x, FLOOR, z).getType().isSolid()
                            || (!base.isEmpty() && !matching)
                            || !world.getBlockAt(x, FLOOR + 2, z).isEmpty()
                            || !world.getBlockAt(x, FLOOR + 3, z).isEmpty()) {
                        plugin.getLogger().warning("Blocked BedWars pedestal site at " + x + ", " + z);
                        return false;
                    }
                }
            }
        }
        for (int[] position : POSITIONS) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    Block top = world.getBlockAt(position[0] + dx, FLOOR + 1, position[1] + dz);
                    if (dx == 0 && dz == 0) top.setType(Material.SMOOTH_BRICK, false);
                    else top.setTypeIdAndData(Material.STEP.getId(), (byte) 5, false);
                }
            }
        }
        boolean previousLayout = plugin.getConfig().getBoolean("pedestals-installed");
        for (int z = 132; z <= 162; z += 6) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    Block block = world.getBlockAt(OLD_X + dx, FLOOR + 1, z + dz);
                    if (previousLayout ? oldPedestalBlock(block, dx, dz) : oldCarpetBlock(block, z)) {
                        block.setType(Material.AIR, false);
                    }
                }
            }
        }
        Block oldEdge = world.getBlockAt(OLD_X + 2, FLOOR + 1, 144);
        if (oldEdge.getType() == Material.CARPET) oldEdge.setType(Material.AIR, false);
        world.save();
        plugin.getConfig().set("semicircle-installed", true);
        plugin.saveConfig();
        return true;
    }

    private static boolean oldPedestalBlock(Block block, int dx, int dz) {
        if (dx == 0 && dz == 0) return block.getType() == Material.SEA_LANTERN;
        if (dx != 0 && dz != 0) return block.getType() == Material.QUARTZ_BLOCK;
        return block.getType() == Material.STAINED_CLAY && block.getData() == 10;
    }

    private static boolean oldCarpetBlock(Block block, int centreZ) {
        if (centreZ != 138 && centreZ != 144 && centreZ != 150) return false;
        int originalX = centreZ == 144 ? OLD_X + 1 : OLD_X;
        int offset = Math.abs(block.getX() - originalX) + Math.abs(block.getZ() - centreZ);
        return (offset == 0 && block.getType() == Material.STONE)
                || (offset == 1 && block.getType() == Material.CARPET);
    }

    private Location defaultLocation(int index) {
        Location point = new Location(world, POSITIONS[index][0] + .5, FLOOR + 2, POSITIONS[index][1] + .5);
        point.setDirection(new Location(world, 26209.5, FLOOR + 2, 144.5).subtract(point).toVector());
        return point;
    }

    private Location savedLocation(String format, Location fallback) {
        org.bukkit.configuration.ConfigurationSection saved = plugin.getConfig().getConfigurationSection("format-positions." + format);
        if (saved == null) return fallback;
        return new Location(world, saved.getDouble("x"), saved.getDouble("y"), saved.getDouble("z"),
                (float) saved.getDouble("yaw"), 0);
    }

    private String skin(int index) {
        return plugin.getConfig().getString("format-skins." + FORMATS[index], SKINS[index]);
    }

    private NPC spawn(String format, Location location, String skin) {
        if (world == null || !world.equals(location.getWorld())) return null;
        Block feet = location.getBlock();
        boolean slab = feet.getType() == Material.STEP && feet.getData() < 8
                && location.getY() - feet.getY() >= .5;
        if ((!slab && (!feet.isEmpty() || !feet.getRelative(0, -1, 0).getType().isSolid()))
                || !feet.getRelative(0, 1, 0).isEmpty()
                || !feet.getRelative(0, 2, 0).isEmpty()) return null;
        NPC npc = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER, "§d§l" + format.replace('x', '×'));
        npc.data().setPersistent("should-save", false);
        npc.data().setPersistent(NPC.NAMEPLATE_VISIBLE_METADATA, false);
        npc.data().setPersistent("player-skin-name", skin);
        npc.data().setPersistent("player-skin-use-latest", false);
        npc.setProtected(true);
        if (npc.spawn(location)) return npc;
        npc.getOwningRegistry().deregister(npc);
        return null;
    }

    private void showLabel(String format, Location location) {
        String name = "apex_bw_format_" + format;
        Location label = location.clone().add(0, 2.85, 0);
        if (DHAPI.getHologram(name) == null) {
            DHAPI.createHologram(name, label, false, Arrays.asList(
                    "&d&l" + format.replace('x', '×'), "&fНажми, чтобы играть"));
        } else {
            DHAPI.moveHologram(name, label);
        }
    }

    boolean setSkin(String format, String skin) {
        NPC old = managed.get(format);
        if (old == null || !replace(format, old.getStoredLocation(), skin)) return false;
        plugin.getConfig().set("format-skins." + format, skin);
        plugin.saveConfig();
        return true;
    }

    boolean move(String format, Location location) {
        int index = Arrays.asList(FORMATS).indexOf(format);
        if (index < 0 || !managed.containsKey(format)) return false;
        location.setPitch(0);
        if (!replace(format, location, skin(index))) return false;
        showLabel(format, location);
        String key = "format-positions." + format;
        plugin.getConfig().set(key + ".x", location.getX());
        plugin.getConfig().set(key + ".y", location.getY());
        plugin.getConfig().set(key + ".z", location.getZ());
        plugin.getConfig().set(key + ".yaw", location.getYaw());
        plugin.saveConfig();
        return true;
    }

    private boolean replace(String format, Location location, String skin) {
        NPC replacement = spawn(format, location, skin);
        if (replacement == null) return false;
        NPC old = managed.put(format, replacement);
        old.getOwningRegistry().deregister(old);
        return true;
    }

    void stop() {
        for (Map.Entry<String, NPC> entry : managed.entrySet()) {
            entry.getValue().getOwningRegistry().deregister(entry.getValue());
            DHAPI.removeHologram("apex_bw_format_" + entry.getKey());
        }
        managed.clear();
    }
}
