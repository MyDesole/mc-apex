package ru.mcapex.tiertests;

import java.io.*;
import java.util.*;
import org.bukkit.World;
import org.bukkit.Material;
import org.bukkit.Chunk;
import org.bukkit.craftbukkit.v1_8_R3.CraftChunk;
import net.minecraft.server.v1_8_R3.ChunkSection;
import org.bukkit.block.Block;
import org.bukkit.plugin.java.JavaPlugin;

/** Cropped/rotated Akina islands. No builder world, ground, entities or playerdata. */
final class FbIslands {
    static final String NEW = "new-world-v1";
    static final String AKINA = "akina-v1";
    static final String LEGACY = "legacy";
    private final List<int[]> start = new ArrayList<int[]>(), finish = new ArrayList<int[]>();
    private final List<int[]> newStart = new ArrayList<int[]>(), newFinish = new ArrayList<int[]>();
    private final JavaPlugin plugin;
    static final String LANIX = "lanix-v1";
    static final String WINTER = "island-winter-v1";
    static final String DESERT = "island-desert-v1";
    private static final String[] THEMES = {LANIX, WINTER, DESERT};
    private final List<int[]> lanixStart = new ArrayList<>(), lanixFinish = new ArrayList<>();
    private final Map<FbMap, List<int[]>> mapStarts = new EnumMap<>(FbMap.class);
    private final Map<FbMap, List<int[]>> mapFinishes = new EnumMap<>(FbMap.class);
    private final Map<FbMap, List<int[]>> parkours = new EnumMap<>(FbMap.class);
    private final FbMap[] installed = new FbMap[FastBridge.LANES];
    private final String[] layouts = new String[FastBridge.LANES];
    private final Set<Integer> initializedOrigins = new HashSet<>();
    private final int[] origins = new int[FastBridge.LANES];

    FbIslands(JavaPlugin plugin) {
        this.plugin = plugin;
        load("fastbridge/akina-v1.blocks", start, finish, 234, 254);
        load("fastbridge/new-world-v1.blocks", newStart, newFinish, 76, 188);
        load("fastbridge/lanix-start.blocks", lanixStart, new ArrayList<>(), 288, 0);
        load("fastbridge/lanix-finish.blocks", new ArrayList<>(), lanixFinish, 0, 277);
        loadIsland(FbMap.WINTER, 333, 315);
        loadIsland(FbMap.DESERT, 268, 254);
        int[] counts = {578, 593, 601, 607, 611, 634};
        int route = 0;
        for (FbMap map : FbMap.values()) {
            if (!map.parkour()) continue;
            List<int[]> course = new ArrayList<>();
            load("fastbridge/lanix-" + map.id + ".blocks", course, new ArrayList<>(), counts[route++], 0);
            parkours.put(map, course);
        }
    }

    private void loadIsland(FbMap map, int startSize, int finishSize) {
        List<int[]> first = new ArrayList<>(), last = new ArrayList<>();
        load("fastbridge/lanix-" + map.id + ".blocks", first, last, startSize, finishSize);
        mapStarts.put(map, first);
        mapFinishes.put(map, last);
    }

    private void load(String resource, List<int[]> start, List<int[]> finish, int startSize, int finishSize) {
        try (InputStream in = plugin.getResource(resource)) {
            if (in == null) throw new IOException("Missing Akina island resource");
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, "UTF-8"));
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] v = line.split(" ");
                int[] b = new int[5];
                for (int i = 0; i < b.length; i++) b[i] = Integer.parseInt(v[i + 1]);
                (v[0].equals("S") ? start : finish).add(b);
            }
            if (start.size() != startSize || finish.size() != finishSize) throw new IOException("Incomplete Akina template");
        } catch (IOException ex) { throw new IllegalStateException("FastBridge island resource cannot be loaded", ex); }
    }

    static String theme(FbMap island) {
        return island == FbMap.WINTER ? WINTER : island == FbMap.DESERT ? DESERT : LANIX;
    }

    private static FbMap island(FbMap map, String layout) {
        if (map.legacyIsland()) return map;
        if (WINTER.equals(layout)) return FbMap.WINTER;
        if (DESERT.equals(layout)) return FbMap.DESERT;
        return null;
    }

    // Align the purchased desert finish with every distance's original gold plates.
    private static int finishX(FbMap map, String layout) {
        return FastBridge.ISLAND + map.gap - (map != FbMap.DESERT && DESERT.equals(layout) ? 1 : 0);
    }

    private List<int[]> lanixStart(FbMap map, String layout) {
        return mapStarts.getOrDefault(island(map, layout), lanixStart);
    }

    private List<int[]> lanixFinish(FbMap map, String layout) {
        return mapFinishes.getOrDefault(island(map, layout), lanixFinish);
    }

    void build(World world, int lane, FbMap map) {
        build(world, lane, map, LANIX, FastBridge.laneZ(lane, map));
    }

    void build(World world, int lane, FbMap map, String layout, int origin) {
        if (map == installed[lane] && layout.equals(layouts[lane]) && origin == origins[lane]) return;
        if (installed[lane] != null) pasteLayout(world, installed[lane], layouts[lane], origins[lane], true);
        if (initializedOrigins.add(origin)) clearSavedLayouts(world, lane, origin);
        pasteLayout(world, map, layout, origin, false);
        installed[lane] = map;
        layouts[lane] = layout;
        origins[lane] = origin;
    }

    private void clearSavedLayouts(World world, int lane, int origin) {
        boolean replay = origin == FastBridge.replayZ(lane);
        Set<org.bukkit.util.BlockVector> footprint = new HashSet<>();
        for (FbMap map : FbMap.values()) {
            if (!replay && FastBridge.laneZ(lane, map) != origin) continue;
            if (map.parkour()) {
                mark(footprint, parkours.get(map), 0, 0, 0);
                continue;
            }
            for (String theme : THEMES) {
                mark(footprint, lanixStart(map, theme), 0, 0, 0);
                if (!map.endless()) mark(footprint, lanixFinish(map, theme), finishX(map, theme), map.rise, map.side);
            }
            if (replay) {
                mark(footprint, start, 0, 0, 0);
                mark(footprint, newStart, 0, 0, 0);
            }
            if (map.endless()) continue;
            int x = FastBridge.ISLAND + map.gap;
            if (replay) {
                mark(footprint, finish, x, map.rise, map.side);
                mark(footprint, newFinish, x, map.rise, map.side);
            }
        }
        for (org.bukkit.util.BlockVector block : footprint) {
            put(world, block.getBlockX(), FastBridge.FLOOR_Y + block.getBlockY(), origin + block.getBlockZ(), 0, 0);
        }
    }

    private static void mark(Set<org.bukkit.util.BlockVector> footprint, List<int[]> blocks, int x, int y, int z) {
        for (int[] block : blocks) {
            footprint.add(new org.bukkit.util.BlockVector(x + block[0], y + block[1], z + block[2]));
        }
    }

    private void pasteLayout(World world, FbMap map, String layout, int z, boolean clear) {
        if (map.parkour()) {
            paste(world, parkours.get(map), 0, 0, z, clear);
            return;
        }
        boolean current = island(map, layout) != null || LANIX.equals(layout);
        List<int[]> first = current ? lanixStart(map, layout) : NEW.equals(layout) ? newStart : start;
        List<int[]> last = current ? lanixFinish(map, layout) : NEW.equals(layout) ? newFinish : finish;
        paste(world, first, 0, 0, z, clear);
        if (!map.endless()) paste(world, last, finishX(map, layout), map.rise, z + map.side, clear);
    }

    /** Clear the exact starter/finish footprints saved under the former lane spacing. */
    void clearOldLanes(World world) {
        for (int lane = 0; lane < FastBridge.LANES; lane++) {
            int z = lane * 30;
            paste(world, start, 0, 0, z, true);
            paste(world, newStart, 0, 0, z, true);
            for (FbMap old : new FbMap[]{FbMap.B16, FbMap.B24, FbMap.B32, FbMap.B64}) {
                pasteFinish(world, finish, z, old, true);
                pasteFinish(world, newFinish, z, old, true);
            }
            for (int x = 0; x < 76; x++) for (int dz = -2; dz <= 2; dz++)
                put(world, x, FastBridge.FLOOR_Y, z + dz, 0, 0);
        }
    }

    private void pasteFinish(World world, List<int[]> cells, int laneZ, FbMap map, boolean clear) {
        paste(world, cells, FastBridge.ISLAND + map.gap, map.rise, laneZ + map.side, clear);
    }

    /** All saved chunks, including old platforms outside today's lane coordinates. */
    int removeLegacyPlatforms(World world) {
        Set<Long> chunks = new LinkedHashSet<Long>();
        for (Chunk c : world.getLoadedChunks()) chunks.add(chunkKey(c.getX(), c.getZ()));
        File[] files = new File(world.getWorldFolder(), "region").listFiles();
        if (files != null) for (File file : files) {
            String[] name = file.getName().split("\\.");
            if (name.length != 4 || !name[0].equals("r") || !name[3].equals("mca")) continue;
            int rx = Integer.parseInt(name[1]), rz = Integer.parseInt(name[2]);
            try (RandomAccessFile region = new RandomAccessFile(file, "r")) {
                if (region.length() < 4096) throw new IOException("Truncated region header: " + file);
                for (int i = 0; i < 1024; i++) if ((region.readInt() >>> 8) != 0)
                    chunks.add(chunkKey(rx * 32 + i % 32, rz * 32 + i / 32));
            } catch (IOException ex) { throw new IllegalStateException("Cannot inspect FastBridge region", ex); }
        }
        int removed = 0;
        for (long key : chunks) {
            int cx = (int) (key >> 32), cz = (int) key;
            Chunk c = world.getChunkAt(cx, cz);
            for (ChunkSection section : ((CraftChunk)c).getHandle().getSections()) {
                if (section == null) continue;
                char[] states = section.getIdArray();
                for (int i = 0; i < states.length; i++) {
                    if (states[i] == 0) continue;
                    int x = i & 15, y = i >> 8, z = (i >> 4) & 15;
                    int id = net.minecraft.server.v1_8_R3.Block.getId(section.getType(x, y, z).getBlock());
                    if (id == Material.QUARTZ_BLOCK.getId() || id == Material.EMERALD_BLOCK.getId() || id == Material.VINE.getId()) {
                        world.getBlockAt(cx * 16 + x, section.getYPosition() + y, cz * 16 + z).setType(Material.AIR, false);
                        removed++;
                    }
                }
            }
        }
        plugin.getLogger().info("FastBridge cleanup: removed " + removed + " legacy quartz/emerald blocks in " + chunks.size() + " chunks");
        return removed;
    }
    void removeVines(Chunk chunk) {
        // Work from the packed chunk sections so empty chunks need no block lookups.
        for (ChunkSection section : ((CraftChunk) chunk).getHandle().getSections()) {
            if (section == null) continue;
            char[] states = section.getIdArray();
            for (int i = 0; i < states.length; i++) {
                if ((states[i] >> 4) != Material.VINE.getId()) continue;
                put(chunk.getWorld(), (chunk.getX() << 4) + (i & 15), section.getYPosition() + (i >> 8),
                        (chunk.getZ() << 4) + ((i >> 4) & 15), 0, 0);
            }
        }
    }

    private long chunkKey(int x, int z) { return ((long)x << 32) | (z & 0xffffffffL); }

    org.bukkit.Location finishBoard(FbMap map, int laneZ, World world) {
        if (map.endless()) return null;
        List<int[]> cells = map.parkour() ? parkours.get(map) : lanixFinish(map, LANIX);
        int offsetX = map.parkour() ? 0 : FastBridge.ISLAND + map.gap;
        int count = 0;
        double x = 0, z = 0, y = 0;
        for (int[] cell : cells) {
            if (cell[3] != Material.GOLD_PLATE.getId()) continue;
            x += cell[0] + offsetX;
            y = Math.max(y, cell[1] + map.rise);
            z += cell[2] + map.side;
            count++;
        }
        return count == 0 ? null : new org.bukkit.Location(world, x / count + 0.5,
                FastBridge.FLOOR_Y + y + 2.1, laneZ + z / count - 2.5);
    }

    boolean finishPlate(FbMap map, int x, int y, int z) {
        return finishPlate(map, LANIX, x, y, z);
    }

    boolean finishPlate(FbMap map, String layout, int x, int y, int z) {
        if (map.endless()) return false;
        List<int[]> cells = map.parkour() ? parkours.get(map) : lanixFinish(map, layout);
        int offsetX = map.parkour() ? 0 : finishX(map, layout);
        for (int[] b : cells) if (b[3] == Material.GOLD_PLATE.getId()
                && b[0] + offsetX == x && b[1] + map.rise == y && b[2] + map.side == z) return true;
        return false;
    }

    boolean parkourFinishColumn(FbMap map, int x, int z) {
        // In the Lanix parkour templates, the front edge of the finish island is at gap + 2.
        if (!map.parkour() || x < map.gap + 2) return false;
        for (int[] cell : parkours.get(map)) if (cell[0] == x && cell[2] == z && cell[3] != Material.VINE.getId()) return true;
        return false;
    }

    boolean protectedBlock(FbMap map, int x, int y, int z) {
        return protectedBlock(map, LANIX, x, y, z);
    }

    boolean protectedBlock(FbMap map, String layout, int x, int y, int z) {
        if (map.parkour()) return contains(parkours.get(map), x, y, z);
        return contains(lanixStart(map, layout), x, y, z) || !map.endless()
                && contains(lanixFinish(map, layout), x - finishX(map, layout), y - map.rise, z - map.side);
    }
    private boolean contains(List<int[]> cells, int x, int y, int z) {
        for (int[] b : cells) if (b[0] == x && b[1] == y && b[2] == z && b[3] != Material.VINE.getId()) return true;
        return false;
    }
    private void paste(World world, List<int[]> cells, int x, int y, int z, boolean clear) {
        for (int[] b : cells) put(world, x + b[0], FastBridge.FLOOR_Y + y + b[1], z + b[2], clear || b[3] == Material.VINE.getId() ? 0 : b[3], clear ? 0 : b[4]);
    }
    private void put(World world, int x, int y, int z, int id, int data) {
        Block b = world.getBlockAt(x, y, z);
        if (b.getTypeId() != id || b.getData() != (byte) data) b.setTypeIdAndData(id, (byte) data, false);
    }
}
