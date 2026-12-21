package ru.mcapex.rift;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.EntityType;
import org.bukkit.plugin.Plugin;

final class RiftLobbyDisplays {
    private static final String LABEL = "§0§r§0§r";
    private static final String NPC_OWNER = "apex-gemrush-pedestal";
    private final ApexRift plugin;
    private final World world;
    private final File file;
    private final YamlConfiguration stats;
    private final List<ArmorStand> labels = new ArrayList<>();
    private final List<Object> npcs = new ArrayList<>();
    private Class<?> npcClass;

    RiftLobbyDisplays(ApexRift plugin, World world) {
        this.plugin = plugin;
        this.world = world;
        file = new File(plugin.getDataFolder(), "lobby-records.yml");
        stats = YamlConfiguration.loadConfiguration(file);
    }

    void start() {
        // The isolated test world does not necessarily contain the custom lobby.
        if (world.getBlockAt(106, 55, 99).getType() != Material.STEP) return;
        for (ArmorStand stand : world.getEntitiesByClass(ArmorStand.class)) {
            if (stand.getCustomName() != null && stand.getCustomName().startsWith(LABEL)) stand.remove();
        }
        try { spawnQueueNpcs(); }
        catch (ReflectiveOperationException | LinkageError failure) {
            plugin.getLogger().warning("GemRush queue NPCs: " + failure);
        }
        updateLabels();
    }

    private void spawnQueueNpcs() throws ReflectiveOperationException {
        Plugin citizens = Bukkit.getPluginManager().getPlugin("Citizens");
        if (citizens == null || !citizens.isEnabled()) return;
        ClassLoader loader = citizens.getClass().getClassLoader();
        Class<?> api = Class.forName("net.citizensnpcs.api.CitizensAPI", false, loader);
        Class<?> registryType = Class.forName("net.citizensnpcs.api.npc.NPCRegistry", false, loader);
        Class<?> metadata = Class.forName("net.citizensnpcs.api.npc.MetadataStore", false, loader);
        npcClass = Class.forName("net.citizensnpcs.api.npc.NPC", false, loader);
        Object registry = api.getMethod("getNPCRegistry").invoke(null);
        Method create = registryType.getMethod("createNPC", EntityType.class, String.class);
        Method data = npcClass.getMethod("data");
        Method get = metadata.getMethod("get", String.class);
        Method set = metadata.getMethod("setPersistent", String.class, Object.class);
        List<Object> stale = new ArrayList<>();
        for (Object npc : (Iterable<?>) registry) if (Boolean.TRUE.equals(get.invoke(data.invoke(npc), NPC_OWNER))) stale.add(npc);
        for (Object npc : stale) npcClass.getMethod("destroy").invoke(npc);

        int[][] pedestals = {{96,98},{106,99},{116,98}};
        String[] skins = {"drillmode", "bedwarspatrol", "mydesole"};
        for (int i = 0; i < pedestals.length; i++) {
            int x = pedestals[i][0], z = pedestals[i][1];
            if (world.getBlockAt(x, 55, z).getType() != Material.STEP
                    || !world.getBlockAt(x, 56, z).isEmpty()
                    || !world.getBlockAt(x, 57, z).isEmpty()) continue;
            int size = i + 2;
            Object npc = create.invoke(registry, EntityType.PLAYER, "GemRush " + size + "x" + size);
            npcs.add(npc);
            Object store = data.invoke(npc);
            set.invoke(store, NPC_OWNER, true);
            set.invoke(store, "should-save", false);
            set.invoke(store, "player-skin-name", skins[i]);
            set.invoke(store, "player-skin-use-latest", false);
            for (Object source : (Iterable<?>) registry) {
                if (source == npc) continue;
                Object sourceStore = data.invoke(source);
                if (!skins[i].equals(get.invoke(sourceStore, "player-skin-name"))) continue;
                for (String key : new String[]{"player-skin-textures", "player-skin-signature", "cached-skin-uuid", "cached-skin-uuid-name"}) {
                    Object value = get.invoke(sourceStore, key);
                    if (value != null) set.invoke(store, key, value);
                }
                break;
            }
            npcClass.getMethod("setProtected", boolean.class).invoke(npc, true);
            float yaw = i == 0 ? -25f : i == 2 ? 25f : 0f;
            // Faces the stairs to the north.
            npcClass.getMethod("spawn", Location.class).invoke(npc, new Location(world, x + .5, 55.5, z + .5, 180f + yaw, 0));
        }
    }

    void record(ApexRift.Match match, int winner) {
        if (!match.started || winner < 0) return;
        for (ApexRift.Fighter fighter : match.players) {
            String key = "players." + fighter.p.getUniqueId();
            stats.set(key + ".name", fighter.p.getName());
            stats.set(key + ".kills", stats.getInt(key + ".kills") + fighter.kills);
            if (fighter.team == winner) stats.set(key + ".wins", stats.getInt(key + ".wins") + 1);
        }
        try { stats.save(file); }
        catch (IOException failure) { plugin.getLogger().warning("GemRush records: " + failure.getMessage()); }
        if (!labels.isEmpty()) updateLabels();
    }

    private void updateLabels() {
        for (ArmorStand stand : labels) stand.remove();
        labels.clear();
        render(100.5, 96.5, "§d§lТОП ПОБЕД", "wins");
        render(112.5, 96.5, "§d§lТОП УБИЙСТВ", "kills");
    }

    private void render(double x, double z, String title, String metric) {
        List<String> names = new ArrayList<>();
        ConfigurationSection players = stats.getConfigurationSection("players");
        if (players != null) {
            names.addAll(players.getKeys(false));
            names.removeIf(id -> players.getInt(id + "." + metric) <= 0);
            names.sort(Comparator.comparingInt((String id) -> players.getInt(id + "." + metric)).reversed()
                    .thenComparing(id -> players.getString(id + ".name", ""), String.CASE_INSENSITIVE_ORDER));
        }
        label(x, 58.2, z, title);
        if (names.isEmpty()) label(x, 57.87, z, "§7Пока нет результатов");
        for (int i = 0; i < Math.min(3, names.size()); i++) {
            String id = names.get(i);
            label(x, 57.87 - i * .29, z, "§d" + (i + 1) + ". §f" + players.getString(id + ".name", "?")
                    + " §7— §f" + players.getInt(id + "." + metric));
        }
    }

    private void label(double x, double y, double z, String text) {
        ArmorStand stand = world.spawn(new Location(world, x, y, z), ArmorStand.class);
        stand.setVisible(false);
        stand.setGravity(false);
        stand.setMarker(true);
        stand.setCustomName(LABEL + text);
        stand.setCustomNameVisible(true);
        labels.add(stand);
    }

    void close() {
        for (ArmorStand stand : labels) stand.remove();
        labels.clear();
        for (Object npc : npcs) try { npcClass.getMethod("destroy").invoke(npc); }
        catch (ReflectiveOperationException failure) { plugin.getLogger().warning("GemRush NPC cleanup: " + failure); }
        npcs.clear();
    }
}
