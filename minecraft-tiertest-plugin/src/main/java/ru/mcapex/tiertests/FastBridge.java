package ru.mcapex.tiertests;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.model.user.User;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockCanBuildEvent;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.event.weather.WeatherChangeEvent;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.EulerAngle;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Locale;
import java.util.TreeMap;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.LinkedHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.bukkit.Effect;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Тренировка быстрого строительства (fastbridge).
 *
 * Отдельный пустой мир, у каждого игрока своя дорожка: стартовый островок, пропасть
 * выбранной длины и дальний островок. Нужно как можно быстрее построить мост. Таймер идёт
 * с первого блока, упал - дорожка очищается и всё заново. Есть прямые трассы, подъёмы, диагонали и бесконечная дорожка.
 *
 * Каждая попытка пишется (позиции игрока и все блоки) и проигрывается как реплей: «призрак»
 * повторяет движения, блоки появляются в те же моменты. Рекорды, рекорд за 24 часа и число
 * попыток видны в скорборде, скорость - над инвентарём.
 */
final class FastBridge implements Listener, CommandExecutor, FbHud.Source {
    static final String WORLD = "fastbridge";
    private static final String REPLAY_CURATOR_GROUP = "bridge_curator";

    static final int LANES = 20;
    static final int PUBLIC_LANES = 16;
    static final int SPACING = 15; // Nine-wide islands with six empty blocks between them.
    static int laneZ(int lane, FbMap map) { return map.side == 0 ? 1536 + lane * SPACING : 2048 + lane * 64; }
    static int replayZ(int lane) { return 4096 + lane * 64; }
    private static long gameMillis() { return Integer.toUnsignedLong(net.minecraft.server.v1_8_R3.MinecraftServer.currentTick) * 50L; }
    static final int FLOOR_Y = 70;
    static final int ISLAND = 5;       // сторона островка; пропасть начинается с x = ISLAND
    private static final int HALF_WIDTH = 7;
    private static final int SAMPLE_TICKS = 1;
    private static final int MAX_FRAMES = 12000;      // 10 минут записи
    private static final double[] SPEEDS = {0.25, 0.5, 1, 2, 4};

    /** Зачёркнутые пробелы: пустая линия постоянной ширины. Две разные, потому что строки доски не повторяются. */
    static final String SEP_TOP = UiStyle.RULE;
    static final String SEP_BOTTOM = UiStyle.RULE;

    private static final String T_MAP = "§8Fastbridge: карта";
    private static final String T_PARKOUR = "§8Movement паркур";
    private static final String SELECTOR_NAME = "§dВыбрать дистанцию";
    private static final String T_CONTROLS = "§8Управление реплеем";
    private static final String T_REPLAYS = "§8Fastbridge: реплеи";

    private static final String I_MAP = "§bКарта §7(ПКМ)";
    private static final String I_REPLAYS = "§dМои реплеи §7(ПКМ)";
    private static final String I_RESTART = "§fЗаново §7(ПКМ)";
    private static final String I_EXIT = "§cВыход §7(ПКМ)";
    private static final String W_SLOW = "§fМедленнее §7(ПКМ)";
    private static final String W_PAUSE = "§aПауза / дальше §7(ПКМ)";
    private static final String W_FAST = "§fБыстрее §7(ПКМ)";
    private static final String W_AGAIN = "§bСначала §7(ПКМ)";
    private static final String W_CAMERA = "§bКамера: первое лицо / свободная §7(ПКМ)";
    private static final String W_BACK = "§cНазад к тренировке §7(ПКМ)";

    private final JavaPlugin plugin;
    private final Consumer<Player> toHub;
    private World world;
    private FbStats stats;
    private FbStats previousWorldStats;
    private FbStats legacyStats;
    private FbStats islandStats;
    private FbStats akinaPlateStats;
    private FbIslands islands;
    private FbHud hud;
    private File replayDir;
    private final Map<String, TreeMap<String, ReplayEntry>> replayIndex = new HashMap<>();
    private final Map<UUID, ReplayOrder> replayOrders = new HashMap<>();
    private static final String T_DELETE_REPLAY = "§8Удалить реплей?";

    private enum ReplayOrder {
        NEWEST("Сначала новые"), OLDEST("Сначала старые"), MAP_RESULT("Карта и результат");

        final String label;

        ReplayOrder(String label) { this.label = label; }

        ReplayOrder next() { return values()[(ordinal() + 1) % values().length]; }
    }

    private static final class ReplayEntry {
        final File file;
        final String id;
        final String stamp;
        final FbMap map;
        final long value;

        ReplayEntry(File file, String[] metadata) {
            this.file = file;
            id = file.getName().substring(0, file.getName().length() - 5);
            stamp = metadata[0];
            map = FbMap.of(metadata[2]);
            value = Long.parseLong(metadata[3]);
        }
    }
    private FbPerks perks;
    private final FbShop shop;
    private BattleStyle battleStyle;
    private final ExecutorService replayWriter = Executors.newSingleThreadExecutor();
    private final Map<UUID, Set<UUID>> hidden = new HashMap<UUID, Set<UUID>>();
    private final Map<UUID, Long> replayRequests = new HashMap<UUID, Long>();
    private long nextReplayRequest;
    private static final String T_SHOP = "§8Fastbridge: магазин";
    private static final String T_BUY = "§8Fastbridge: покупка";
    private static final String T_PERKS = "§8Fastbridge: настройки";
    private static final String T_HISTORY = "§8Fastbridge: история";
    private static final String I_PERKS = "§dНастройки §7(ПКМ)";
    private static final String W_FAVORITE = "§fВ избранное / убрать §7(ПКМ)";

    private final Map<UUID, Sess> sessions = new ConcurrentHashMap<UUID, Sess>();
    private final Map<UUID, Watch> watches = new ConcurrentHashMap<UUID, Watch>();
    private final Object[] laneOwner = new Object[LANES];
    private final Map<UUID, String> lastReplay = new HashMap<UUID, String>();
    private final Map<UUID, Map<Integer, String>> menuRefs = new HashMap<UUID, Map<Integer, String>>();
    private boolean ghostSpawn;
    private final Map<FbMap, String[]> dailyLeaders = new java.util.EnumMap<>(FbMap.class);
    private long nextDailyLeaders;
    private FbGrimWorld grimWorld;
    private FbSelectorNpcs selectorNpcs;
    private final FbLeaderboards leaderboards = new FbLeaderboards();
    private final FbMap[] boardMaps = new FbMap[LANES];
    private int tickCounter;
    private BukkitTask sampler;
    private BukkitTask flusher;
    private java.util.concurrent.Future<?> pendingFlush;

    FastBridge(JavaPlugin plugin, Consumer<Player> toHub) {
        this.plugin = plugin;
        this.toHub = toHub;
        this.shop = new FbShop(plugin);
    }

    /* ============================== запуск ============================== */

    void start() {
        replayDir = new File(plugin.getDataFolder(), "replays");
        replayDir.mkdirs();
        File[] storedReplays = replayDir.listFiles();
        if (storedReplays != null) {
            for (File file : storedReplays) indexReplay(file);
        }
        perks = new FbPerks(plugin.getDataFolder(), plugin.getLogger());
        legacyStats = new FbStats(new File(plugin.getDataFolder(), "fastbridge-stats.yml"), plugin.getLogger());
        islandStats = new FbStats(new File(plugin.getDataFolder(), "fastbridge-akina-v1-stats.yml"), plugin.getLogger());
        akinaPlateStats = new FbStats(new File(plugin.getDataFolder(), "fastbridge-akina-plates-v1-stats.yml"), plugin.getLogger());
        previousWorldStats = new FbStats(new File(plugin.getDataFolder(), "fastbridge-new-world-v1-stats.yml"), plugin.getLogger());
        stats = new FbStats(new File(plugin.getDataFolder(), "fastbridge-lanix-ticks-v1-stats.yml"), plugin.getLogger());
        islands = new FbIslands(plugin);

        world = Bukkit.getWorld(WORLD);
        if (world == null) {
            world = new WorldCreator(WORLD).generator(new VoidGen()).generateStructures(false).createWorld();
        }
        if (world == null) {
            plugin.getLogger().warning("FastBridge: мир не создан - режим выключен");
            return;
        }
        world.setTime(6000);
        world.setStorm(false);
        world.setGameRuleValue("doDaylightCycle", "false");
        world.setGameRuleValue("doMobSpawning", "false");
        world.setSpawnFlags(false, false);
        // The Lanix layout uses a separate set of coordinates in the same world.
        for (org.bukkit.entity.Villager selector : world.getEntitiesByClass(org.bukkit.entity.Villager.class))
            if (SELECTOR_NAME.equals(selector.getCustomName())) selector.remove();
        for (ArmorStand stand : world.getEntitiesByClass(ArmorStand.class)) if (FbLeaderboards.owned(stand)) stand.remove();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        for (org.bukkit.Chunk chunk : world.getLoadedChunks()) islands.removeVines(chunk);
        grimWorld = new FbGrimWorld(plugin, world);
        if (Bukkit.getPluginManager().isPluginEnabled("Citizens")) {
            selectorNpcs = new FbSelectorNpcs(plugin, (player, lane) -> {
                Sess session = sessions.get(player.getUniqueId());
                if (session != null && session.lane == lane) openMapMenu(session);
            });
        }
        for (int i = 0; i < LANES; i++) build(i, FbMap.DEFAULT);
        hud = new FbHud(plugin.getLogger(), this);
        plugin.getCommand("fastbridge").setExecutor(this);
        battleStyle = new BattleStyle(plugin);
        battleStyle.start();
        sampler = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            public void run() {
                sample();
            }
        }, SAMPLE_TICKS, SAMPLE_TICKS);
        flusher = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            public void run() {
                if (pendingFlush == null || pendingFlush.isDone()) {
                    pendingFlush = replayWriter.submit(FastBridge.this::flushProgress);
                }
            }
        }, 600L, 600L);
        plugin.getLogger().info("FastBridge включён: " + LANES + " дорожек, мир " + WORLD);
    }

    void stop() {
        if (world == null) return;
        if (grimWorld != null) grimWorld.close();
        if (battleStyle != null) battleStyle.stop();
        for (Sess s : new ArrayList<Sess>(sessions.values())) detach(s, false);
        for (Watch w : new ArrayList<Watch>(watches.values())) w.cleanup(false);
        for (int i = 0; i < LANES; i++) leaderboards.remove(i);
        if (sampler != null) sampler.cancel();
        if (flusher != null) flusher.cancel();
        replayWriter.submit(this::flushProgress);
        replayWriter.shutdown();
        try {
            if (!replayWriter.awaitTermination(15, TimeUnit.SECONDS)) plugin.getLogger().warning("FastBridge: replay writer is still finishing saves");
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        restoreVisibility();
    }

    private void flushProgress() {
        stats.flush();
        perks.flush();
    }

    boolean enabled() {
        return world != null;
    }

    /** Мир без земли: пропасть под островками. */
    static final class VoidGen extends ChunkGenerator {
        @Override
        public byte[][] generateBlockSections(World w, Random random, int x, int z, BiomeGrid biomes) {
            return new byte[w.getMaxHeight() / 16][];
        }

        @Override
        public Location getFixedSpawnLocation(World w, Random random) {
            return new Location(w, 2.5, FLOOR_Y + 1, 0.5);
        }
    }

    /* ============================== дорожки ============================== */

    private void build(int lane, FbMap map) {
        build(lane, map, FbIslands.LANIX);
    }

    private void build(int lane, FbMap map, String layout) {
        islands.build(world, lane, map, layout, laneZ(lane, map));
        if (boardMaps[lane] != map) {
            boardMaps[lane] = map;
            refreshLaneBoard(lane, map);
        }
    }

    private void refreshLaneBoard(int lane, FbMap map) {
        List<String[]> top = stats.top(map, 3);
        List<String> rows = new ArrayList<>();
        for (int i = 0; i < top.size(); i++) rows.add(leaderboardLine(map, i + 1, top.get(i)));
        if (rows.isEmpty()) rows.add("§7Пока нет результатов");

        Location start = new Location(world, 1.5, FLOOR_Y + 2.7, laneZ(lane, map) - 2.5);
        ghostSpawn = true;
        try {
            leaderboards.show(lane, start, null, map.title, rows);
        } finally {
            ghostSpawn = false;
        }
    }

    private int endX(FbMap map) {
        return map.endless() ? ISLAND + FbMap.INF_LIMIT : ISLAND + map.gap;
    }

    private Location spawn(int lane, FbMap map) {
        return new Location(world, 1.5, FLOOR_Y + 1, laneZ(lane, map) + 0.5, map.side > 0 ? -45f : -90f, 0f);
    }

    private int freeLane(boolean personal) {
        for (int i = personal ? PUBLIC_LANES : 0; i < (personal ? LANES : PUBLIC_LANES); i++) if (laneOwner[i] == null) return i;
        return -1;
    }

    private static String key(Block b) {
        return b.getX() + "," + b.getY() + "," + b.getZ();
    }

    /* ============================== сеанс игрока ============================== */

    /** Попытка: запись и состояние текущего прохода. */
    static final class Run {
        long recStart = gameMillis();
        long timerStart = -1;
        boolean finished;
        boolean historyRecorded;
        int count;
        int maxX = -1;
        final List<double[]> frames = new ArrayList<double[]>();
        final List<int[]> blocks = new ArrayList<int[]>();
        final List<int[]> clicks = new ArrayList<int[]>();
        final Set<String> placed = new HashSet<String>();
        final Set<String> practicePlaced = new HashSet<String>();
    }

    /** Игрок в режиме тренировки. */
    static final class Sess {
        FbShop.Block buildBlock = FbShop.Block.SANDSTONE;
        String layout = FbIslands.LANIX;
        final Player p;
        final int lane;
        FbMap map;
        boolean personal;
        Run run = new Run();
        double speed;
        long finishedMs;
        volatile List<String> hud = Collections.emptyList();

        Sess(Player p, int lane, FbMap map) {
            this.p = p;
            this.lane = lane;
            this.map = map;
        }
    }

    void join(Player p) { join(p, false); }

    private void join(Player p, boolean personal) {
        replayRequests.remove(p.getUniqueId());
        if (personal && !perks.privateAllowed(rank(p))) {
            p.sendMessage("§cПриватная тренировка доступна от APEX.");
            return;
        }
        if (!enabled()) {
            p.sendMessage("§cFastBridge сейчас недоступен.");
            return;
        }
        Sess ex = sessions.get(p.getUniqueId());
        if (ex != null && ex.personal == personal) {
            restart(ex, null);
            return;
        }
        Watch w = watches.get(p.getUniqueId());
        int lane = freeLane(personal);
        if (lane < 0 && w != null && (w.lane >= PUBLIC_LANES) == personal) lane = w.lane;
        if (lane < 0) {
            p.sendMessage("§cВсе дорожки заняты, зайди чуть позже.");
            return;
        }
        if (ex != null) detach(ex, false);
        if (w != null) w.cleanup(false);
        UUID playerId = p.getUniqueId();
        FbMap previousMap = stats.lastMap(playerId);
        if (previousMap != null && previousMap.legacyIsland()) {
            if (perks.setting(playerId, "island", "").isEmpty()) perks.putSetting(playerId, "island", previousMap.id);
            stats.setLastMap(playerId, p.getName(), FbMap.DEFAULT);
        }
        Sess s = new Sess(p, lane, FbMap.trainingMap(previousMap));
        s.layout = trainingLayout(p, s.map);
        s.personal = personal;
        sessions.put(p.getUniqueId(), s);
        laneOwner[lane] = s;
        p.setGameMode(GameMode.SURVIVAL);
        p.setAllowFlight(false);
        p.setFlying(false);
        build(lane, s.map, s.layout);
        kit(s);
        placeSelector(s);
        p.teleport(sessionSpawn(s));
        refreshHud(s);
        refreshVisibility();
        Run initialRun = s.run;
        shop.request(p, null, 0, true, catalog -> {
            if (catalog == null || sessions.get(p.getUniqueId()) != s || s.run != initialRun
                    || initialRun.timerStart >= 0) return;
            if (!s.layout.equals(trainingLayout(p, s.map))) restart(s, null);
            else if (s.buildBlock != chosenBlock(p)) kit(s);
        });
        if (personal) p.sendMessage("§dПриватная дорожка: без зрителей и общего рейтинга. Реплеи доступны только тебе.");
        p.sendMessage("§dFastbridge: §7карта §f" + s.map.title + (s.map.endless()
                ? "§7. Дальность засчитывается при падении или на пределе дорожки."
                : "§7. Финиш на золотой плите. Таймер — с первого блока или выхода со старта на паркуре."));
        p.sendMessage("§7Старые рекорды: §f/fb oldtop");
        p.sendMessage("§7Предметы: §bкарта§7, §dреплеи§7, §fзаново§7, §cвыход§7. Команды: §f/fb help");
    }

    private void kit(Sess s) {
        Player p = s.p;
        p.getInventory().clear();
        p.getInventory().setArmorContents(null);
        FbShop.Block chosen = s.buildBlock = chosenBlock(p);
        Material normal = chosen.material;
        p.getInventory().setItem(0, chosen.stack());
        p.getInventory().setItem(1, secondStack(s));
        if (normal == Material.WOOL) p.getInventory().setItem(2, new ItemStack(Material.SHEARS));
        else if (normal == Material.WOOD) p.getInventory().setItem(2, new ItemStack(Material.IRON_AXE));
        p.getInventory().setItem(3, item(Material.INK_SACK, 1, I_RESTART, "§7Сбросить попытку"));
        p.getInventory().setItem(4, item(Material.COMPASS, 0, I_MAP, "§7Дистанции и Movement паркур"));
        p.getInventory().setItem(6, item(Material.BOOK, 0, I_REPLAYS, "§7Записи твоих попыток"));
        p.getInventory().setItem(7, item(Material.NETHER_STAR, 0, I_PERKS, "§7Блоки, косметика, практика и спавн"));
        p.getInventory().setItem(8, item(Material.BARRIER, 0, I_EXIT, "§7Вернуться в хаб"));
        p.getInventory().setHeldItemSlot(0);
        p.setHealth(p.getMaxHealth());
        p.setFoodLevel(20);
        p.setFireTicks(0);
        p.setFallDistance(0);
        p.updateInventory();
    }

    private void placeSelector(Sess s) {
        if (selectorNpcs == null) return;
        Location at = spawn(s.lane, s.map).add(0, 0, 2);
        at.setYaw(180);
        selectorNpcs.show(s.lane, s.map, at);
    }

    private boolean practice(Player player) {
        return "on".equals(perks.setting(player.getUniqueId(), "practice", "off"));
    }

    private FbShop.Block practiceBlock(Player player) {
        FbShop.Block block = materialChoice(perks.setting(player.getUniqueId(), "practice-block", "wool"));
        return block.free() ? block : FbShop.Block.WOOL;
    }

    private ItemStack secondStack(Sess session) {
        if (!practice(session.p)) return session.buildBlock.stack();
        FbShop.Block block = practiceBlock(session.p);
        ItemStack stack = item(block.material, block.data, "§dПрактис-блоки", "§7Тренировка вне рейтинга");
        stack.setAmount(64);
        return stack;
    }

    private boolean togglePractice(Player player) {
        Sess session = sessions.get(player.getUniqueId());
        if (session == null) {
            player.sendMessage("§7Сначала зайди в FastBridge: §f/fb");
            return false;
        }
        boolean enabled = !practice(player);
        perks.putSetting(player.getUniqueId(), "practice", enabled ? "on" : "off");
        restart(session, "§dПрактика " + (enabled ? "включена · блоки во втором слоте, результат вне рейтинга." : "выключена."));
        return true;
    }

    private Location sessionSpawn(Sess s) {
        Location standard = spawn(s.lane, s.map);
        String saved = perks.setting(s.p.getUniqueId(), "spawn-" + s.map.id, "");
        if (saved.isEmpty()) return standard;
        try {
            String[] parts = saved.split(",");
            Location at = new Location(world, Double.parseDouble(parts[0]), Double.parseDouble(parts[1]),
                    Double.parseDouble(parts[2]) + laneZ(s.lane, s.map), Float.parseFloat(parts[3]), Float.parseFloat(parts[4]));
            return safeSpawn(s, at) ? at : standard;
        } catch (RuntimeException invalid) { return standard; }
    }

    private boolean safeSpawn(Sess s, Location at) {
        if (!world.equals(at.getWorld()) || !Double.isFinite(at.getX()) || !Double.isFinite(at.getY())
                || !Double.isFinite(at.getZ()) || at.getX() < -3 || at.getX() >= ISLAND
                || Math.abs(at.getZ() - laneZ(s.lane, s.map)) > 4.5) return false;
        Block below = at.clone().subtract(0, 0.05, 0).getBlock();
        return below.getType().isSolid() && !s.run.placed.contains(key(below))
                && at.getBlock().isEmpty() && at.clone().add(0, 1, 0).getBlock().isEmpty();
    }

    private boolean ranked(Sess s) {
        return !s.personal && !practice(s.p) && !s.buildBlock.shaped() && perks.setting(s.p.getUniqueId(), "spawn-" + s.map.id, "").isEmpty();
    }

    private ItemStack item(Material m, int data, String name, String... lore) {
        ItemStack it = new ItemStack(m, 1, (short) data);
        ItemMeta im = it.getItemMeta();
        im.setDisplayName(name);
        if (lore.length > 0) im.setLore(Arrays.asList(lore));
        it.setItemMeta(im);
        return it;
    }

    /** Убрать построенное и вернуть островки. */
    private Block placedBlock(String key) {
        String[] coords = key.split(",");
        return world.getBlockAt(Integer.parseInt(coords[0]), Integer.parseInt(coords[1]), Integer.parseInt(coords[2]));
    }

    private void cleanLane(Sess s, Set<String> keep) {
        for (String key : s.run.placed) {
            if (!keep.contains(key)) placedBlock(key).setType(Material.AIR);
        }
        build(s.lane, s.map, s.layout);
    }

    private void restart(Sess s, String why) {
        restart(s, why, false);
    }

    private void restart(Sess s, String why, boolean keepPracticeBlocks) {
        logAttempt(s, why != null && why.contains("Упал") ? "падение" : why != null && why.contains("долго") ? "лимит времени" : "сброс", -1, "");
        String layout = trainingLayout(s.p, s.map);
        Set<String> keep = keepPracticeBlocks && practice(s.p) && layout.equals(s.layout)
                ? s.run.practicePlaced : Collections.emptySet();
        s.layout = layout;
        cleanLane(s, keep);
        s.run = new Run();
        for (String key : keep) {
            Block block = placedBlock(key);
            if (block.isEmpty()) continue;
            s.run.practicePlaced.add(key);
            s.run.placed.add(key);
            recordBlock(s, block, 0);
        }
        s.speed = 0;
        kit(s);
        placeSelector(s);
        s.p.teleport(sessionSpawn(s));
        refreshHud(s);
        if (why != null) s.p.sendMessage(why);
    }

    private String trainingLayout(Player player, FbMap map) {
        if (map.parkour()) return FbIslands.LANIX;
        FbMap island = FbMap.of(perks.setting(player.getUniqueId(), "island", ""));
        return island != null && island.legacyIsland() && shop.owns(player, "map-" + island.id)
                ? FbIslands.theme(island) : FbIslands.LANIX;
    }

    private void selectIsland(Player player, FbMap island) {
        if (island != null && (!island.legacyIsland() || !shop.owns(player, "map-" + island.id))) {
            openShop(player);
            return;
        }
        perks.putSetting(player.getUniqueId(), "island", island == null ? "classic" : island.id);
        String message = "§aОформление островов: " + (island == null ? "Стандартное" : island.title);
        Sess session = sessions.get(player.getUniqueId());
        if (session != null && !session.map.parkour() && !session.layout.equals(trainingLayout(player, session.map))) {
            logAttempt(session, "смена оформления островов", -1, "");
            restart(session, message);
        } else player.sendMessage(message);
    }

    private void selectMap(Sess s, FbMap map) {
        replayRequests.remove(s.p.getUniqueId());
        logAttempt(s, "смена карты", -1, "");
        s.map = map;
        stats.setLastMap(s.p.getUniqueId(), s.p.getName(), map);
        restart(s, "§dFastbridge: §7карта §f" + map.title);
    }

    /** Выйти из режима. toHub - ещё и перенести игрока в хаб. */
    private void detach(Sess s, boolean sendToHub) {
        logAttempt(s, "выход", -1, "");
        cleanLane(s, Collections.emptySet());
        if (selectorNpcs != null) selectorNpcs.remove(s.lane);
        sessions.remove(s.p.getUniqueId());
        laneOwner[s.lane] = null;
        if (hud != null) hud.release(s.p);
        refreshVisibility();
        if (sendToHub && s.p.isOnline()) toHub.accept(s.p);
    }

    void leave(Player p) {
        replayRequests.remove(p.getUniqueId());
        Sess s = sessions.get(p.getUniqueId());
        if (s != null) {
            detach(s, true);
            return;
        }
        Watch w = watches.get(p.getUniqueId());
        if (w != null) w.cleanup(true);
    }

    /* ============================== запись и HUD ============================== */

    private void sample() {
        FbHud.repair(hud);
        tickCounter++;
        boolean slow = tickCounter % 6 == 0;
        for (Sess s : sessions.values()) {
            if (s.personal && !perks.privateAllowed(rank(s.p))) {
                s.p.sendMessage("§cСрок доступа к приватной тренировке закончился.");
                detach(s, true);
                continue;
            }
            Run r = s.run;
            if (s.p.getGameMode() != GameMode.SURVIVAL && s.p.getGameMode() != GameMode.CREATIVE) {
                s.p.setGameMode(GameMode.SURVIVAL);
            }
            if (r.finished) continue;
            if (r.frames.size() >= MAX_FRAMES) {
                restart(s, "§cСлишком долго - попытка сброшена.");
                continue;
            }
            Location l = s.p.getLocation();
            int flags = (s.p.isSneaking() ? Replay.SNEAK : 0) | (s.p.isSprinting() ? Replay.SPRINT : 0)
                    | (s.p.isOnGround() ? 0 : Replay.AIR);
            double nowT = gameMillis() - r.recStart;
            // клавиши движения выводим из смещения относительно взгляда
            if (!r.frames.isEmpty()) {
                double[] pv = r.frames.get(r.frames.size() - 1);
                double dt = nowT - pv[0];
                if (dt > 0) {
                    double dx = l.getX() - pv[1], dz = (l.getZ() - laneZ(s.lane, s.map)) - pv[3];
                    double dist = Math.sqrt(dx * dx + dz * dz);
                    if (dist / dt * 1000 > 0.4) {
                        double yaw = Math.toRadians(l.getYaw());
                        double fwd = (-Math.sin(yaw) * dx + Math.cos(yaw) * dz) / dist;
                        double right = (-Math.cos(yaw) * dx - Math.sin(yaw) * dz) / dist;
                        if (fwd > 0.35) flags |= Replay.KEY_W;
                        if (fwd < -0.35) flags |= Replay.KEY_S;
                        if (right > 0.35) flags |= Replay.KEY_D;
                        if (right < -0.35) flags |= Replay.KEY_A;
                    }
                }
            }
            r.frames.add(new double[]{nowT,
                    l.getX(), l.getY() - FLOOR_Y, l.getZ() - laneZ(s.lane, s.map), l.getYaw(), l.getPitch(), flags});
            s.speed = s.speed * 0.5 + speedOf(r) * 0.5;
            long elapsed = r.timerStart >= 0 ? gameMillis() - r.timerStart : 0;
            FbHud.actionBar(s.p, "§b" + String.format("%.1f", s.speed).replace(',', '.') + " §7б/с   §8|   §f" + r.count
                    + " §7бл.   §8|   §a" + (s.map.endless() ? endlessDistance(r) + " §7бл. вперёд" : fmt(elapsed)));
            if (slow) refreshHud(s);
        }
        if (slow) {
            for (Watch w : watches.values()) w.refreshHud();
        }
    }

    /** Горизонтальная скорость за последние ~0,6 с, блоков в секунду. */
    private double speedOf(Run r) {
        int n = r.frames.size();
        if (n < 2) return 0;
        double[] a = r.frames.get(n - 1);
        double[] b = r.frames.get(Math.max(0, n - 4));
        double dt = a[0] - b[0];
        if (dt <= 0) return 0;
        double dx = a[1] - b[1], dz = a[3] - b[3];
        return Math.sqrt(dx * dx + dz * dz) / dt * 1000;
    }

    static String fmt(long ms) {
        return String.format("%d.%02d", ms / 1000, (ms % 1000) / 10);
    }

    private String fmtVal(FbMap m, long v) {
        if (v < 0) return "-";
        return m.endless() ? v + " бл." : fmt(v) + " с";
    }

    private void refreshHud(Sess s) {
        UUID u = s.p.getUniqueId();
        Run r = s.run;
        List<String> l = new ArrayList<String>();
        l.add(SEP_TOP);
        l.add((s.personal ? "§7Личная: §f" : "§7Карта: §f") + UiStyle.value(s.map.title, 17));
        l.add("");
        l.add("§d§lЗАБЕГ");
        if (s.map.endless()) {
            l.add("§7Дальность: §f" + endlessDistance(r) + " бл.");
        } else {
            l.add("§7Время: §f§l" + fmt(r.timerStart >= 0 && !r.finished ? gameMillis() - r.timerStart : lastShown(s)));
        }
        l.add("§7Блоки: §f" + r.count);
        l.add("§7Скорость: §f" + String.format("%.1f", s.speed).replace(',', '.') + " §7б/с");
        l.add("");
        l.add("§d§lРЕКОРДЫ");
        l.add("§7Лучший: §f" + fmtVal(s.map, stats.best(u, s.map)));
        long now = gameMillis();
        if (now >= nextDailyLeaders) {
            dailyLeaders.clear();
            nextDailyLeaders = now + 5_000;
        }
        String[] leaders = dailyLeaders.computeIfAbsent(s.map, map ->
                new String[]{stats.dailyLeaders(map, false), stats.dailyLeaders(map, true)});
        l.add("§7За сутки: §f" + fmtVal(s.map, stats.best24h(u, s.map)));
        l.add("§7Рекорд 24ч: §f" + leaders[0]);
        l.add("§7Топ попыток: §f" + leaders[1]);
        l.add("");
        l.add(UiStyle.FOOTER);
        s.hud = Collections.unmodifiableList(l);
        if (hud != null) hud.refresh(s.p);
    }

    private long lastShown(Sess s) {
        return s.run.finished && s.run.timerStart >= 0 ? s.finishedMs : 0;
    }

    // FbHud.Source (вызывается и из потока Alley, поэтому только читаем готовые строки)
    public String title(Player p) {
        return watches.containsKey(p.getUniqueId()) ? UiStyle.title("REPLAY") : sessions.containsKey(p.getUniqueId()) ? UiStyle.title("FASTBRIDGE") : null;
    }

    public List<String> lines(Player p) {
        Sess s = sessions.get(p.getUniqueId());
        if (s != null) return s.hud;
        Watch w = watches.get(p.getUniqueId());
        return w != null ? w.hud : null;
    }

    /* ============================== установка блоков ============================== */

    /** Сколько слоёв можно строить над островками: без ограничения, пока не упрёмся в потолок мира (fastbridge.max-height). */
    private int maxHeight() {
        return Math.max(0, plugin.getConfig().getInt("fastbridge.max-height", 250 - FLOOR_Y));
    }

    private boolean inLane(Sess s, Block b) {
        int lz = laneZ(s.lane, s.map);
        return b.getWorld().equals(world) && !islands.protectedBlock(s.map, s.layout, b.getX(), b.getY() - FLOOR_Y, b.getZ() - lz)
                && b.getZ() - lz >= -HALF_WIDTH && b.getZ() - lz <= s.map.side + HALF_WIDTH
                && b.getX() >= -2 && b.getX() <= endX(s.map) + ISLAND + 3
                && b.getY() >= FLOOR_Y - (s.map == FbMap.PARKOUR_6 ? 4 : 2) && b.getY() <= FLOOR_Y + maxHeight();
    }

    /** Блок пересекается с телом игрока (0,6 x 1,8): ставить его нельзя, как и в обычной игре. */
    private boolean intersectsPlayer(Player p, Block b) {
        Location l = p.getLocation();
        double h = p.isSneaking() ? 1.65 : 1.8;
        return l.getX() - 0.3 < b.getX() + 1 && l.getX() + 0.3 > b.getX()
                && l.getY() < b.getY() + 1 && l.getY() + h > b.getY()
                && l.getZ() - 0.3 < b.getZ() + 1 && l.getZ() + 0.3 > b.getZ();
    }

    private void limitHint(Player p, Block b) {
        if (b.getY() > FLOOR_Y + maxHeight()) FbHud.actionBar(p, "§cВыше строить нельзя: максимум " + maxHeight() + " бл. над островком");
    }

    private boolean holdingBlocks(Player p) {
        ItemStack it = p.getItemInHand();
        return it != null && it.getType() == Material.SANDSTONE;
    }

    /**
     * Клики: только кнопки в хотбаре; блоки ставятся и ломаются штатно.
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent e) {
        final Player p = e.getPlayer();
        if (!p.getWorld().equals(world)) return;
        final Sess s = sessions.get(p.getUniqueId());
        Watch w = watches.get(p.getUniqueId());
        Action a = e.getAction();
        if (a == Action.PHYSICAL && s != null && !s.run.finished && s.run.timerStart >= 0) {
            Block plate = e.getClickedBlock();
            if (plate != null && plate.getWorld().equals(world) && plate.getType() == Material.GOLD_PLATE
                    && islands.finishPlate(s.map, s.layout, plate.getX(), plate.getY() - FLOOR_Y, plate.getZ() - laneZ(s.lane, s.map))) {
                e.setCancelled(false);
                Location at = p.getLocation();
                int flags = (p.isSneaking() ? Replay.SNEAK : 0) | (p.isSprinting() ? Replay.SPRINT : 0) | (p.isOnGround() ? 0 : Replay.AIR);
                s.run.frames.add(new double[]{gameMillis() - s.run.recStart, at.getX(), at.getY() - FLOOR_Y,
                        at.getZ() - laneZ(s.lane, s.map), at.getYaw(), at.getPitch(), flags});
                finishRun(s, gameMillis() - s.run.timerStart, false);
            }
            return;
        }
        boolean right = a == Action.RIGHT_CLICK_AIR || a == Action.RIGHT_CLICK_BLOCK;
        ItemStack it = e.getItem();
        String name = it != null && it.hasItemMeta() && it.getItemMeta().hasDisplayName() ? it.getItemMeta().getDisplayName() : null;

        if (right && name != null) {
            if (s != null && buttonSess(s, name)) {
                e.setCancelled(true);
                return;
            }
            if (w != null && buttonWatch(w, name)) {
                e.setCancelled(true);
                return;
            }
        }
        if (s == null || s.run.finished) return;
        if (right) {
            int t = (int) (gameMillis() - s.run.recStart);
            // клиент машет рукой и при постановке блока: этот взмах не считаем ЛКМ
            List<int[]> cl = s.run.clicks;
            if (!cl.isEmpty()) {
                int[] last = cl.get(cl.size() - 1);
                if (last[1] == 1 && t - last[0] <= 80) cl.remove(cl.size() - 1);
            }
            cl.add(new int[]{t, 2});
            lastRight.put(p.getUniqueId(), System.currentTimeMillis());
        }
    }

    private final Map<UUID, Long> lastRight = new HashMap<UUID, Long>();

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSwing(org.bukkit.event.player.PlayerAnimationEvent e) {
        Player p = e.getPlayer();
        if (!p.getWorld().equals(world)) return;
        Sess s = sessions.get(p.getUniqueId());
        if (s == null || s.run.finished) return;
        Long r = lastRight.get(p.getUniqueId());
        if (r != null && System.currentTimeMillis() - r <= 80) return;
        s.run.clicks.add(new int[]{(int) (gameMillis() - s.run.recStart), 1});
    }

    /** Установка блока - обычная, ванильная; мы только запрещаем лишнее (вне дорожки, выше лимита, в себя). */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlace(BlockPlaceEvent e) {
        if (!e.getBlock().getWorld().equals(world)) return;
        Sess s = sessions.get(e.getPlayer().getUniqueId());
        if (s == null) {
            if (e.getPlayer().getGameMode() != GameMode.CREATIVE) e.setCancelled(true);
            return;
        }
        Player player = e.getPlayer();
        int slot = player.getInventory().getHeldItemSlot();
        boolean practiceStack = slot == 1 && practice(player);
        FbShop.Block active = practiceStack ? practiceBlock(player) : s.buildBlock;
        Block placed = e.getBlock();
        boolean merged = active.slab() && placed.getType() == active.doubleSlab()
                && s.run.placed.contains(key(placed)) && e.getBlockReplacedState().getType() == active.material;
        boolean matches = (merged || placed.getType() == active.material)
                && (active.shaped() ? !active.slab() || (placed.getData() & 7) == active.data : placed.getData() == active.data);
        Block anchor = e.getBlockAgainst();
        int anchorZ = anchor.getZ() - laneZ(s.lane, s.map);
        boolean ownPracticeAnchor = practiceStack && s.map.containsZ(anchorZ, HALF_WIDTH)
                && (s.run.placed.contains(key(anchor)) || islands.protectedBlock(s.map, s.layout,
                anchor.getX(), anchor.getY() - FLOOR_Y, anchorZ));
        boolean validAnchor = merged || !s.map.parkour() || ownPracticeAnchor || parkourAnchor(s, anchor, placed);
        boolean ok = (!s.run.finished || s.map.parkour()) && inLane(s, placed) && matches
                && slot <= 1 && validAnchor
                && ((active.shaped() && !merged) || !intersectsPlayer(player, placed));
        if (!ok) {
            if (!validAnchor) FbHud.actionBar(player, "§cНа трассе ставь блоки на железо или на свои блоки.");
            else limitHint(player, e.getBlock());
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onChunkLoad(org.bukkit.event.world.ChunkLoadEvent event) {
        if (event.getWorld() == world) islands.removeVines(event.getChunk());
    }

    private boolean parkourAnchor(Sess s, Block anchor, Block target) {
        int lane = laneZ(s.lane, s.map);
        boolean original = islands.protectedBlock(s.map, anchor.getX(), anchor.getY() - FLOOR_Y, anchor.getZ() - lane);
        if (!s.run.finished) {
            if (s.run.placed.contains(key(anchor)) || (original && anchor.getType() == Material.IRON_BLOCK)) return true;
            if (!original) return false;
        }
        if (original ? !islands.parkourFinishColumn(s.map, anchor.getX(), anchor.getZ() - lane)
                : !s.run.placed.contains(key(anchor))) return false;
        int x = target.getX();
        int z = target.getZ() - lane;
        // Allow the outer faces of the island too, while keeping builds one block off its outline.
        return islands.parkourFinishColumn(s.map, x, z)
                || islands.parkourFinishColumn(s.map, x - 1, z)
                || islands.parkourFinishColumn(s.map, x + 1, z)
                || islands.parkourFinishColumn(s.map, x, z - 1)
                || islands.parkourFinishColumn(s.map, x, z + 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlaced(BlockPlaceEvent e) {
        if (!e.getBlock().getWorld().equals(world)) return;
        Sess s = sessions.get(e.getPlayer().getUniqueId());
        if (s != null) record(s, e.getBlock());
    }

    /** Учёт поставленного блока и пополнение стака. */
    private void record(final Sess s, Block b) {
        Run r = s.run;
        String position = key(b);
        boolean newBlock = r.placed.add(position);
        if (s.p.getInventory().getHeldItemSlot() == 1 && practice(s.p)) {
            r.practicePlaced.add(position);
        } else {
            r.practicePlaced.remove(position);
        }
        if (!r.finished) {
            long now = gameMillis();
            if (r.timerStart < 0) {
                r.timerStart = now;
                StatsBridge.start(this,s);
                if (ranked(s)) stats.attempt(s.p.getUniqueId(), s.map);
            }
            if (newBlock) r.count++;
            r.maxX = Math.max(r.maxX, b.getX());
            recordBlock(s, b, (int) (now - r.recStart));
        }
        Bukkit.getScheduler().runTask(plugin, new Runnable() {
            public void run() {
                Player p = s.p;
                if (sessions.get(p.getUniqueId()) != s || s.run != r) return;
                for (int i = 0; i < 2; i++) {
                    ItemStack stack = p.getInventory().getItem(i);
                    if (stack == null) {
                        stack = i == 1 ? secondStack(s) : s.buildBlock.stack();
                        p.getInventory().setItem(i, stack);
                    } else if (stack.getAmount() < 64) stack.setAmount(64);
                }
            }
        });
    }

    private void recordBlock(Sess s, Block block, int time) {
        s.run.blocks.add(new int[]{time, block.getX(), block.getY() - FLOOR_Y,
                block.getZ() - laneZ(s.lane, s.map), block.getTypeId(), block.getData(), 1});
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamageBlock(BlockDamageEvent e) {
        if (!e.getBlock().getWorld().equals(world)) return;
        Sess s = sessions.get(e.getPlayer().getUniqueId());
        if (s != null && s.run.placed.contains(key(e.getBlock()))) {
            e.setCancelled(false);
            e.setInstaBreak(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBreak(BlockBreakEvent e) {
        if (!e.getBlock().getWorld().equals(world)) return;
        Sess s = sessions.get(e.getPlayer().getUniqueId());
        if (s == null && e.getPlayer().getGameMode() == GameMode.CREATIVE) return;
        e.setCancelled(true);
        if (s != null && s.run.placed.contains(key(e.getBlock()))) removeBlock(s, e.getBlock());
    }

    /** Ломаем свой блок без выпадения предмета. */
    private void removeBlock(Sess s, Block b) {
        String position = key(b);
        s.run.placed.remove(position);
        s.run.practicePlaced.remove(position);
        b.setType(Material.AIR);
        if (!s.run.finished) s.run.blocks.add(new int[]{(int) (gameMillis() - s.run.recStart), b.getX(), b.getY() - FLOOR_Y,
                b.getZ() - laneZ(s.lane, s.map), 0, 0, 0});
    }

    /* ============================== движение, финиш ============================== */

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        if (e.getTo() == null) return;
        Sess training = sessions.get(e.getPlayer().getUniqueId());
        if (training != null && world.equals(e.getTo().getWorld())) {
            double z = e.getTo().getZ() - laneZ(training.lane, training.map);
            if (z < -7.0 || z >= 8.0 + training.map.side) {
                restart(training, "§dТы вышел за пределы дорожки.");
                e.setTo(sessionSpawn(training));
                return;
            }
        }
        if (!guardPrivate(e)) return;
        Watch watch = watches.get(e.getPlayer().getUniqueId());
        if (watch != null && !(e instanceof PlayerTeleportEvent)) {
            Location to = e.getTo();
            if (to == null || !to.getWorld().equals(world)) return;
            if (watch.firstPerson || !watch.map.containsZ(to.getZ() - replayZ(watch.lane), 13)
                    || to.getY() < FLOOR_Y - 10) e.setTo(e.getFrom());
            return;
        }
        Sess s = sessions.get(e.getPlayer().getUniqueId());
        if (s == null || s.run.finished) return;
        Location to = e.getTo();
        if (!to.getWorld().equals(world)) return;
        if (to.getY() < FLOOR_Y - 12) {
            fell(s);
            e.setTo(sessionSpawn(s));
            return;
        }
        if (s.map.parkour() && s.run.timerStart < 0 && to.getX() >= ISLAND) {
            s.run.timerStart = gameMillis();
            StatsBridge.start(this,s);
            if (ranked(s)) stats.attempt(s.p.getUniqueId(), s.map);
        }
        if (s.run.timerStart < 0) return;
        if (s.map.endless()) {
            if (to.getX() >= endX(s.map)) finishRun(s, endlessDistance(s.run), true);
        }
        // Finite maps finish only on their own gold pressure plates (Action.PHYSICAL).
    }

    private int endlessDistance(Run run) {
        return Math.min(FbMap.INF_LIMIT, Math.max(0, run.maxX - ISLAND + 1));
    }

    private void fell(Sess s) {
        Run r = s.run;
        if (s.map.endless() && r.timerStart >= 0 && endlessDistance(r) >= 5) {
            finishRun(s, endlessDistance(r), false);
            if (practice(s.p)) restart(s, null, true);
            return;
        }
        restart(s, "§cУпал. Ещё раз!", true);
    }

    private void finishRun(final Sess s, long value, boolean limit) {
        final Run r = s.run;
        r.finished = true;
        s.finishedMs = gameMillis() - (r.timerStart >= 0 ? r.timerStart : gameMillis());
        final Player p = s.p;
        UUID u = p.getUniqueId();
        long prevBest = stats.best(u, s.map);
        long prevDay = stats.best24h(u, s.map);
        String id = saveReplay(s, value);
        lastReplay.put(u, id);
        boolean countsForRanking = ranked(s);
        boolean record = countsForRanking && stats.finish(u, p.getName(), s.map, value, id);
        if (record) {
            for (int lane = 0; lane < LANES; lane++) {
                if (boardMaps[lane] == s.map) refreshLaneBoard(lane, s.map);
            }
        }
        logAttempt(s, "финиш", value, id);
        finishEffect(p);
        String headline = s.map.endless() ? "§a§lЗАБЕГ ЗАВЕРШЁН" : "§a§lВЫ ПРОШЛИ!";
        String result = s.map.endless() ? fmtVal(s.map, value) + " §8• §f" + fmt(s.finishedMs) + " с" : fmtVal(s.map, value);
        String status = record ? " §6• НОВЫЙ РЕКОРД" : !countsForRanking ? " §7• Вне рейтинга" : "";
        PracticeMenu.title(p, headline, "§f" + result + status, 5, 35, 10);
        if (s.map.endless()) {
            p.sendMessage("§dFastbridge: §aдальность " + value + " бл." + (limit ? " §7(предел дорожки)" : "")
                    + (record ? " §f- новый рекорд!" : " §7(рекорд " + fmtVal(s.map, prevBest) + ")"));
        } else {
            p.sendMessage("§dFastbridge: §a" + fmt(value) + " с" + (record ? " §f- новый рекорд!" : " §7(рекорд " + fmtVal(s.map, prevBest) + ")"));
            if (countsForRanking && !record && (prevDay < 0 || s.map.better(value, prevDay))) p.sendMessage("§dЭто лучший результат за 24 часа!");
        }
        p.playSound(p.getLocation(), record ? Sound.LEVEL_UP : Sound.NOTE_PLING, 1f, 1f);
        p.sendMessage("§7Запись сохранена: §f/fb replay last §7или предмет «Мои реплеи».");
        if ("on".equals(perks.setting(u, "auto", "on"))) {
            Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
                public void run() {
                    if (sessions.get(p.getUniqueId()) == s && s.run == r && p.isOnline()) restart(s, null);
                }
            }, 50L);
        }
    }

    /* ============================== реплеи: сохранение ============================== */

    private String saveReplay(Sess s, long value) {
        Run r = s.run;
        final Replay rep = new Replay();
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmssSSS").format(new Date());
        rep.id = stamp + "_" + s.p.getName() + "_" + s.map.id + "_" + value;
        rep.player = s.p.getName();
        rep.uuid = s.p.getUniqueId().toString();
        rep.map = s.map.id;
        rep.value = value;
        rep.created = System.currentTimeMillis();
        rep.personal = s.personal;
        FbShop.Block block = s.buildBlock;
        rep.material = block.material.name() + (block.data == 0 ? "" : ":" + block.data);
        rep.layout = s.layout;
        rep.finishRule = "gold-plate";
        if (s.personal) perks.markPrivate(rep.id, s.p.getUniqueId());
        rep.timerStartMs = r.timerStart >= 0 ? r.timerStart - r.recStart : 0;
        rep.frames = r.frames.toArray(new double[r.frames.size()][]);
        rep.blocks = r.blocks.toArray(new int[r.blocks.size()][]);
        rep.clicks = r.clicks.toArray(new int[r.clicks.size()][]);
        final String nick = s.p.getName();
        final Set<String> keep = recordReplayIds();
        keep.add(rep.id);
        final int retentionRank = rank(s.p);
        replayWriter.submit(new Runnable() {
            public void run() {
                try {
                    if (rep.personal && !perks.flush()) {
                        plugin.getLogger().warning("FastBridge: private replay not saved: " + rep.id);
                        return;
                    }
                    File file = new File(replayDir, rep.id + ".json");
                    rep.write(file);
                    indexReplay(file);
                } catch (Exception ex) {
                    plugin.getLogger().warning("FastBridge: запись не сохранена: " + ex);
                    return;
                }
                prune(nick, keep, retentionRank);
            }
        });
        return rep.id;
    }

    private Set<String> recordReplayIds() {
        Set<String> ids = new HashSet<>(stats.recordReplays());
        for (FbStats archive : Arrays.asList(previousWorldStats, akinaPlateStats, islandStats, legacyStats)) {
            ids.addAll(archive.recordReplays());
        }
        return ids;
    }

    private synchronized void indexReplay(File file) {
        String[] metadata = Replay.parseName(file.getName());
        if (metadata == null) return;
        ReplayEntry entry = new ReplayEntry(file, metadata);
        if (entry.map == null) return;
        replayIndex.computeIfAbsent(metadata[1].toLowerCase(Locale.ROOT), key -> new TreeMap<>())
                .put(entry.id, entry);
    }

    private synchronized void unindexReplay(File file) {
        String[] metadata = Replay.parseName(file.getName());
        if (metadata == null) return;
        String nick = metadata[1].toLowerCase(Locale.ROOT);
        TreeMap<String, ReplayEntry> entries = replayIndex.get(nick);
        if (entries == null) return;
        entries.remove(file.getName().substring(0, file.getName().length() - 5));
        if (entries.isEmpty()) replayIndex.remove(nick);
    }

    private synchronized List<ReplayEntry> replaysOf(String nick) {
        TreeMap<String, ReplayEntry> entries = replayIndex.get(nick.toLowerCase(Locale.ROOT));
        return entries == null ? new ArrayList<>() : new ArrayList<>(entries.descendingMap().values());
    }

    private List<File> filesOf(String nick) {
        List<File> files = new ArrayList<>();
        for (ReplayEntry entry : replaysOf(nick)) files.add(entry.file);
        return files;
    }

    private void prune(String nick, Set<String> keep, int rank) {
        int ordinary = 0;
        long now = System.currentTimeMillis();
        for (ReplayEntry entry : replaysOf(nick)) {
            if (!perks.protectedReplay(entry.file, keep) && perks.deleteReplay(entry.file, keep, ordinary++, rank, now)) {
                unindexReplay(entry.file);
            }
        }
    }

    private Comparator<ReplayEntry> replayComparator(ReplayOrder order) {
        Comparator<ReplayEntry> newest = Comparator.comparing((ReplayEntry entry) -> entry.id).reversed();
        if (order == ReplayOrder.OLDEST) return newest.reversed();
        if (order == ReplayOrder.MAP_RESULT) {
            return Comparator.comparing((ReplayEntry entry) -> entry.map)
                    .thenComparingLong(entry -> entry.map.endless() ? -entry.value : entry.value)
                    .thenComparing(newest);
        }
        return newest;
    }

    /* ============================== реплеи: проигрывание ============================== */

    final class Watch {
        final Player viewer;
        final int lane;
        final Replay rep;
        final FbMap map;
        int speedIdx;
        boolean paused;
        boolean ended;
        boolean firstPerson;
        Location freePosition;
        Inventory controls;
        int nextAnchorTick;
        boolean ghostPoseDirty = true;
        boolean previousCollision;
        boolean collisionAdjusted;
        double t;
        int blockIdx;
        Ghost ghost;
        int clickIdx;
        BukkitTask task;
        final List<int[]> shown = new ArrayList<int[]>();
        volatile List<String> hud = Collections.emptyList();
        int ticks;

        Watch(Player viewer, int lane, Replay rep, double speed) {
            this.viewer = viewer;
            this.lane = lane;
            this.rep = rep;
            FbMap m = FbMap.of(rep.map);
            this.map = m != null ? m : FbMap.B32;
            int idx = 2;
            for (int i = 0; i < SPEEDS.length; i++) if (Math.abs(SPEEDS[i] - speed) < 0.01) idx = i;
            this.speedIdx = idx;
        }

        double speed() {
            return SPEEDS[speedIdx];
        }

        boolean begin() {
            int lz = replayZ(lane);
            buildReplayIsland();
            if (!viewer.teleport(new Location(world, -3.5, FLOOR_Y + 4, lz + 0.5, -90f, 25f))) return false;
            viewer.setGameMode(GameMode.ADVENTURE);
            previousCollision = ((org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer) viewer).getHandle().collidesWithEntities;
            ((org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer) viewer).getHandle().collidesWithEntities = false;
            collisionAdjusted = true;
            viewer.getInventory().clear();
            viewer.getInventory().setArmorContents(null);
            viewer.getInventory().setItem(0, item(Material.STICK, 0, W_SLOW, "§7Скорость меньше"));
            viewer.getInventory().setItem(1, item(Material.REDSTONE_TORCH_ON, 0, W_PAUSE, "§7Пауза и продолжить"));
            viewer.getInventory().setItem(2, item(Material.BLAZE_ROD, 0, W_FAST, "§7Скорость больше"));
            viewer.getInventory().setItem(3, item(Material.COMPASS, 0, W_CAMERA, "§7Или /fb camera [first|free]"));
            viewer.getInventory().setItem(4, item(Material.EYE_OF_ENDER, 0, W_AGAIN, "§7Проиграть заново"));
            viewer.getInventory().setItem(6, item(Material.NETHER_STAR, 0, W_FAVORITE, "§7Закрепить свою запись от удаления"));
            viewer.getInventory().setItem(8, item(Material.BARRIER, 0, W_BACK, "§7Закрыть запись и вернуться на дорожку"));
            viewer.getInventory().setHeldItemSlot(4);
            keepFlight();
            viewer.updateInventory();
            if (!spawnStand()) return false;
            viewer.sendMessage("§dFastbridge: §7запись игрока §f" + rep.player + " §7на карте §f" + map.title + "§7, результат §a" + fmtVal(map, rep.value));
            viewer.sendMessage("§7Предметы: скорость, пауза, сначала. §cБарьер §7- назад на дорожку, §f/fb leave §7- в хаб.");
            task = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
                public void run() {
                    tick();
                }
            }, 1L, 1L);
            return true;
        }

        void buildReplayIsland() {
            leaderboards.remove(lane);
            boardMaps[lane] = null;
            islands.build(world, lane, map, rep.layout, replayZ(lane));
        }

        void keepFlight() {
            if (!viewer.getAllowFlight()) viewer.setAllowFlight(true);
            if (!viewer.isFlying()) viewer.setFlying(true);
        }

        boolean spawnStand() {
            double[] pose = rep.poseAt(t);
            Location at = new Location(world, pose[0], FLOOR_Y + pose[1], replayZ(lane) + pose[2],
                    (float) pose[3], (float) pose[4]);
            at.getChunk().load();
            try {
                ghost = new Ghost(plugin, viewer, world, rep.player, rep.uuid);
                ghost.spawn(at.getX(), at.getY(), at.getZ(), at.getYaw(), replayStack(rep));
            } catch (Throwable ex) {
                plugin.getLogger().warning("FastBridge: бот-игрок не создан: " + ex);
                ghost = null;
                return false;
            }
            ghostPoseDirty = true;
            if (firstPerson) FbCamera.attach(viewer, ghost.id());
            return true;
        }

        void setFirstPerson(boolean on) {
            if (on == firstPerson) return;
            if (on && ended) {
                viewer.sendMessage("§7Запись закончилась. Нажми «Сначала», затем включи камеру.");
                return;
            }
            if (on) {
                if (ghost == null || !ghost.alive()) return;
                freePosition = viewer.getLocation().clone();
                firstPerson = true;
                nextAnchorTick = ticks;
                double[] pose = rep.poseAt(t);
                if (!updateCameraAnchor(pose)) {
                    setFirstPerson(false);
                    return;
                }
                moveGhost(pose);
                FbCamera.attach(viewer, ghost.id());
                viewer.sendMessage("§bВид от первого лица §8· §fShift §7или §f/fb controls §7— управление");
            } else {
                firstPerson = false;
                FbCamera.reset(viewer);
                if (viewer.getWorld() == world && freePosition != null
                        && viewer.getLocation().distanceSquared(freePosition) > 0.01) {
                    viewer.teleport(freePosition);
                }
                freePosition = null;
                keepFlight();
                viewer.sendMessage("§bКамера: свободный вид.");
            }
        }

        boolean updateCameraAnchor(double[] pose) {
            Location current = viewer.getLocation();
            double z = replayZ(lane) + pose[2];
            if (Math.abs(current.getX() - pose[0]) <= 32 && Math.abs(current.getZ() - z) <= 10
                    && current.getY() >= FLOOR_Y - 10) return true;
            if (ticks < nextAnchorTick) return true;
            // Keep chunks loaded on long runs. Only the ghost follows individual frames.
            nextAnchorTick = ticks + 20;
            viewer.setFallDistance(0f);
            return viewer.teleport(new Location(world, pose[0], FLOOR_Y + 4, z,
                    current.getYaw(), current.getPitch()));
        }

        void moveGhost(double[] pose) {
            int flags = (int) pose[5];
            ghost.move(pose[0], FLOOR_Y + pose[1], replayZ(lane) + pose[2], (float) pose[3], (float) pose[4],
                    (flags & Replay.SNEAK) != 0, (flags & Replay.SPRINT) != 0);
        }

        void again() {
            for (int[] c : shown) world.getBlockAt(c[0], c[1], c[2]).setType(Material.AIR);
            shown.clear();
            buildReplayIsland();
            blockIdx = 0;
            clickIdx = 0;
            t = 0;
            ended = false;
            paused = false;
            ghostPoseDirty = true;
        }

        void tick() {
            ticks++;
            if (!viewer.isOnline()) {
                cleanup(false);
                return;
            }
            if (!viewer.getWorld().equals(world)) { cleanup(false); return; }
            if (ticks % 20 == 0 && !mayWatchReplay(viewer, rep)) {
                viewer.sendMessage("§cДоступ к записи закрыт.");
                cleanup(true);
                return;
            }
            keepFlight();
            if (ghost == null || !ghost.alive()) {
                if (!spawnStand()) {
                    viewer.sendMessage("§cНе удалось показать призрака, запись закрыта.");
                    cleanup(true);
                    return;
                }
            }
            if (!paused && !ended) t += 50 * speed();
            int lz = replayZ(lane);
            Location soundAt = null;
            // Group block sounds by frame when playback advances several operations at once.
            while (blockIdx < rep.blocks.length && rep.blocks[blockIdx][0] <= t) {
                int[] b = rep.blocks[blockIdx++];
                Block blk = world.getBlockAt(b[1], FLOOR_Y + b[2], lz + b[3]);
                if (b[6] == 1) {
                    blk.setTypeIdAndData(b[4], (byte) b[5], false);
                    shown.add(new int[]{blk.getX(), blk.getY(), blk.getZ()});
                    if (ticks % 2 == 0) soundAt = blk.getLocation();
                } else {
                    blk.setType(Material.AIR);
                }
            }
            if (soundAt != null) viewer.playSound(soundAt, Sound.DIG_STONE, 0.4f, 1f);
            double[] pose = rep.poseAt(t);
            int fl = (int) pose[5];
            if (firstPerson && !updateCameraAnchor(pose)) setFirstPerson(false);
            if ((!paused && !ended) || ghostPoseDirty) moveGhost(pose);
            ghostPoseDirty = false;
            while (clickIdx < rep.clicks.length && rep.clicks[clickIdx][0] <= t) {
                if (!paused && !ended && ghost != null) ghost.swing();
                clickIdx++;
            }
            if (!ended && t >= rep.duration() + 1200) {
                ended = true;
                setFirstPerson(false);
                viewer.sendMessage("§dFastbridge: §7запись закончилась. «Сначала» - ещё раз, барьер - назад на дорожку.");
            }
            if (ticks % 2 == 0) {
                long shownT = (long) Math.min(t, rep.duration());
                FbHud.actionBar(viewer, (firstPerson ? "§bShift §7· меню §8| " : "") + keysLine(fl) + " §8| §fЛКМ §f" + rep.cps(t, 1) + " §8| §fПКМ §f" + rep.cps(t, 2)
                        + " §8| §f" + fmt(shownT) + "/" + fmt(rep.duration()) + " §8| §bx" + trim(speed()) + (paused ? " §c(пауза)" : ""));
            }
        }

        private String key(boolean on, String name) {
            return (on ? "§a§l" : "§8") + name;
        }

        /** Нажатые клавиши: W A S D, Shift, бег, прыжок (по смещению игрока; клавиши выводятся приблизительно). */
        String keysLine(int fl) {
            return key((fl & Replay.KEY_W) != 0, "W") + " " + key((fl & Replay.KEY_A) != 0, "A") + " "
                    + key((fl & Replay.KEY_S) != 0, "S") + " " + key((fl & Replay.KEY_D) != 0, "D") + " §8| "
                    + key((fl & Replay.SNEAK) != 0, "SHIFT") + " " + key((fl & Replay.SPRINT) != 0, "БЕГ") + " "
                    + key((fl & Replay.AIR) != 0, "ПРЫЖОК");
        }

        void refreshHud() {
            List<String> l = new ArrayList<String>();
            l.add(SEP_TOP);
            l.add("§d§lПОВТОР");
            l.add("§7Игрок: §f" + rep.player);
            l.add("§7Карта: §f" + UiStyle.value(map.title, 17));
            l.add("");
            l.add("§7Рекорд: §f" + fmtVal(map, rep.value));
            l.add("§7Время: §f" + fmt((long) Math.min(t, rep.duration())) + "/" + fmt(rep.duration()));
            l.add("§7Скорость: §fx" + trim(speed()) + (paused ? " §d||" : ""));
            l.add("");
            l.add("§7ЛКМ: §f" + rep.cps(t, 1) + " §7(макс " + rep.maxCps(1) + ")");
            l.add("§7ПКМ: §f" + rep.cps(t, 2) + " §7(макс " + rep.maxCps(2) + ")");
            l.add("§7Ср. КПС: §f" + String.format("%.1f", rep.avgCps(1)).replace(',', '.') + " §7/ §f"
                    + String.format("%.1f", rep.avgCps(2)).replace(',', '.'));
            l.add("§7Кликов: §f" + rep.total(1) + " §7/ §f" + rep.total(2));
            l.add("§7Блоки: §f" + rep.blocks.length);
            l.add(UiStyle.FOOTER);
            hud = Collections.unmodifiableList(l);
            if (FastBridge.this.hud != null) FastBridge.this.hud.refresh(viewer);
        }

        void cleanup(boolean sendToHub) {
            if (viewer.isOnline() && firstPerson) FbCamera.reset(viewer);
            if (viewer.isOnline() && controls != null && viewer.getOpenInventory().getTopInventory() == controls) {
                viewer.closeInventory();
            }
            controls = null;
            firstPerson = false;
            freePosition = null;
            if (task != null) task.cancel();
            task = null;
            if (ghost != null) ghost.remove();
            ghost = null;
            for (int[] c : shown) world.getBlockAt(c[0], c[1], c[2]).setType(Material.AIR);
            shown.clear();
            build(lane, map);
            watches.remove(viewer.getUniqueId());
            refreshVisibility();
            if (laneOwner[lane] == this) laneOwner[lane] = null;
            if (FastBridge.this.hud != null) FastBridge.this.hud.release(viewer);
            if (collisionAdjusted) {
                ((org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer) viewer).getHandle().collidesWithEntities = previousCollision;
            }
            if (viewer.isOnline()) {
                if (viewer.getWorld().equals(world)) {
                    viewer.setFlying(false);
                    viewer.setAllowFlight(false);
                }
                if (sendToHub) toHub.accept(viewer);
            }
        }
    }

    private static String trim(double v) {
        return v == Math.floor(v) ? String.valueOf((int) v) : String.valueOf(v);
    }

    private boolean mayOpenReplay(Player viewer) {
        return viewer.getWorld() == world && (sessions.containsKey(viewer.getUniqueId())
                || watches.containsKey(viewer.getUniqueId()));
    }

    private boolean requireReplayContext(Player viewer) {
        if (mayOpenReplay(viewer)) return true;
        viewer.sendMessage("§fСначала зайди в FastBridge: §f/fb §fи открой реплей на дорожке.");
        return false;
    }

    private boolean isReplayCurator(Player viewer) {
        if (!Bukkit.getPluginManager().isPluginEnabled("LuckPerms")) return false;
        LuckPerms luckPerms = Bukkit.getServicesManager().load(LuckPerms.class);
        if (luckPerms == null) return false;
        User user = luckPerms.getUserManager().getUser(viewer.getUniqueId());
        return user != null && user.getInheritedGroups(user.getQueryOptions()).stream()
                .anyMatch(group -> REPLAY_CURATOR_GROUP.equals(group.getName()));
    }

    private boolean mayWatchReplay(Player viewer, Replay rep) {
        UUID viewerId = viewer.getUniqueId();
        return viewerId.toString().equals(rep.uuid) && perks.mayWatch(rep.id, viewerId)
                || isReplayCurator(viewer);
    }

    private void startWatch(Player viewer, Replay rep, double speed) {
        if (!requireReplayContext(viewer)) return;
        if (!mayWatchReplay(viewer, rep)) {
            viewer.sendMessage("§cЧужие записи доступны только B.Curator.");
            return;
        }
        Sess mine = sessions.get(viewer.getUniqueId());
        Watch old = watches.get(viewer.getUniqueId());
        int lane = freeLane(rep.personal);
        if (lane < 0 && mine != null && mine.personal == rep.personal) lane = mine.lane;
        if (lane < 0 && old != null && (old.lane >= PUBLIC_LANES) == rep.personal) lane = old.lane;
        if (lane < 0) {
            viewer.sendMessage("§cВсе дорожки заняты, зайди чуть позже.");
            return;
        }
        if (mine != null) detach(mine, false);
        if (old != null) old.cleanup(false);
        Watch w = new Watch(viewer, lane, rep, speed);
        watches.put(viewer.getUniqueId(), w);
        laneOwner[lane] = w;
        if (!w.begin()) {
            viewer.sendMessage("§cНе удалось запустить запись.");
            w.cleanup(true);
            return;
        }
        w.refreshHud();
        refreshVisibility();
    }

    /** Читаем файл не в основном потоке, показываем в основном. */
    private void startWatchFile(final Player viewer, final File f, final double speed) {
        if (!requireReplayContext(viewer)) return;
        final long request = ++nextReplayRequest;
        replayRequests.put(viewer.getUniqueId(), request);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, new Runnable() {
            public void run() {
                Replay r;
                try {
                    r = Replay.read(f);
                } catch (Exception ex) {
                    plugin.getLogger().warning("FastBridge: запись " + f.getName() + " не прочитана: " + ex);
                    Bukkit.getScheduler().runTask(plugin, new Runnable() {
                        public void run() { if (viewer.isOnline()) viewer.sendMessage("§cЗапись повреждена."); }
                    });
                    return;
                }
                final Replay rep = r;
                Bukkit.getScheduler().runTask(plugin, new Runnable() {
                    public void run() {
                        Long active = replayRequests.get(viewer.getUniqueId());
                        if (viewer.isOnline() && active != null && active == request && mayOpenReplay(viewer)) {
                            replayRequests.remove(viewer.getUniqueId());
                            startWatch(viewer, rep, speed);
                        }
                    }
                });
            }
        });
    }

    private boolean buttonSess(Sess s, String name) {
        if (name.equals(I_PERKS)) {
            openPerks(s.p);
        } else if (name.equals(I_MAP)) {
            openMapMenu(s);
        } else if (name.equals(I_REPLAYS)) {
            openReplayMenu(s.p, s.p.getName());
        } else if (name.equals(I_RESTART)) {
            restart(s, null);
        } else if (name.equals(I_EXIT)) {
            detach(s, true);
        } else {
            return false;
        }
        return true;
    }

    /** Закрыть запись, но остаться в режиме: игрок снова на своей дорожке. */
    private void backToTraining(Watch w) {
        Player p = w.viewer;
        boolean personal = w.rep.personal && perks.privateAllowed(rank(p));
        w.cleanup(false);
        if (p.isOnline()) join(p, personal);
    }

    private boolean buttonWatch(Watch w, String name) {
        if (name.equals(W_CAMERA)) {
            w.setFirstPerson(!w.firstPerson);
        } else if (name.equals(W_FAVORITE)) {
            favorite(w.viewer, w.rep.id);
        } else if (name.equals(W_SLOW)) {
            w.speedIdx = Math.max(0, w.speedIdx - 1);
        } else if (name.equals(W_FAST)) {
            w.speedIdx = Math.min(SPEEDS.length - 1, w.speedIdx + 1);
        } else if (name.equals(W_PAUSE)) {
            w.paused = !w.paused;
        } else if (name.equals(W_AGAIN)) {
            w.again();
        } else if (name.equals(W_BACK)) {
            backToTraining(w);
        } else {
            return false;
        }
        return true;
    }

    /* ============================== меню ============================== */

    private void openMapMenu(Sess s) { openMapMenu(s, false); }

    private void openMapMenu(Sess s, boolean parkour) {
        Inventory inv = Bukkit.createInventory(null, 45, parkour ? T_PARKOUR : T_MAP);
        Map<Integer, String> refs = new HashMap<Integer, String>();
        UUID u = s.p.getUniqueId();
        inv.setItem(40, item(parkour ? Material.COMPASS : Material.IRON_BLOCK, 0, parkour ? "§dДистанции" : "§dMovement паркур"));
        refs.put(40, parkour ? "distances" : "parkour");
        inv.setItem(44, item(Material.EMERALD, 0, "§aМагазин FastBridge"));
        refs.put(44, "shop");
        if (!parkour) {
            inv.setItem(18, item(Material.PAPER, 0, "§fПодъёмы"));
            inv.setItem(27, item(Material.PAPER, 0, "§fДиагонали"));
        }
        for (FbMap map : FbMap.values()) {
            if (!map.playable() || map.parkour() != parkour) continue;
            boolean selected = map == s.map;
            List<String> lore = new ArrayList<String>(Arrays.asList(
                    "§f" + map.dimensions(),
                    "§7Твой рекорд: §d" + fmtVal(map, stats.best(u, map)),
                    "§7Твой рекорд за 24ч: §d" + fmtVal(map, stats.best24h(u, map)),
                    "§7Попыток (24ч): §f" + stats.attempts24h(u, map),
                    "",
                    "§dТоп игроков"));
            List<String[]> leaders = stats.top(map, 3);
            if (leaders.isEmpty()) lore.add("§8Пока нет результатов");
            for (int i = 0; i < leaders.size(); i++) {
                lore.add(leaderboardLine(map, i + 1, leaders.get(i)));
            }
            lore.add("");
            lore.add(selected ? "§aСейчас выбрана" : "§7Нажми, чтобы выбрать");
            ItemStack choice = item(map.icon, map.iconData, (selected ? "§a" : "§f") + map.title,
                    lore.toArray(new String[0]));
            inv.setItem(map.menuSlot, choice);
            refs.put(map.menuSlot, "map:" + map.id);
        }
        menuRefs.put(u, refs);
        s.p.openInventory(inv);
    }

    private void openReplayMenu(Player viewer, String nick) { openReplayMenu(viewer, nick, 0, false); }

    private void openReplayMenu(Player viewer, String nick, int page, boolean favorites) {
        if (!requireReplayContext(viewer)) return;
        boolean curator = isReplayCurator(viewer);
        if (!curator && !viewer.getName().equalsIgnoreCase(nick)) {
            viewer.sendMessage("§cЧужие записи доступны только B.Curator.");
            return;
        }
        Inventory inv = Bukkit.createInventory(null, 54, T_REPLAYS);
        Map<Integer, String> refs = new HashMap<Integer, String>();
        List<ReplayEntry> files = replaysOf(nick);
        UUID viewerId = viewer.getUniqueId();
        ReplayOrder order = replayOrders.getOrDefault(viewerId, ReplayOrder.NEWEST);
        Set<String> starred = new HashSet<>(perks.favorites(viewerId));
        files.removeIf(entry -> (!curator && !perks.mayWatch(entry.id, viewerId))
                || (favorites && !starred.contains(entry.id)));
        if (order != ReplayOrder.NEWEST) files.sort(replayComparator(order));
        int pages = Math.max(1, (files.size() + 26) / 27);
        page = Math.max(0, Math.min(page, pages - 1));
        Player online = Bukkit.getPlayerExact(nick);
        UUID target = online != null ? online.getUniqueId() : stats.uuidByName(nick);
        int recordSlot = 0;
        for (FbMap m : FbMap.values()) {
            if (!m.playable() || recordSlot >= 18) continue;
            String id = target == null ? null : stats.bestReplay(target, m);
            if (id != null && (curator || perks.mayWatch(id, viewer.getUniqueId())) && new File(replayDir, id + ".json").isFile()) {
                inv.setItem(recordSlot, item(Material.GOLD_INGOT, 0, "§dРекорд: " + m.title,
                        "§7Результат: §a" + fmtVal(m, stats.best(target, m)), "§fЛКМ §7— смотреть", "§fShift+ЛКМ §7— медленно"));
                refs.put(recordSlot++, "watch:" + id);
            }
        }
        for (int i = page * 27; i < files.size() && i < (page + 1) * 27; i++) {
            ReplayEntry entry = files.get(i);
            FbMap m = entry.map;
            String id = entry.id;
            String d = entry.stamp;
            String when = d.substring(6, 8) + "." + d.substring(4, 6) + " " + d.substring(9, 11) + ":" + d.substring(11, 13);
            int slot = 18 + i % 27;
            inv.setItem(slot, item(starred.contains(id) ? Material.NETHER_STAR : Material.PAPER, 0,
                    (starred.contains(id) ? "§f★ " : "§f") + m.title + " §7— §a" + fmtVal(m, entry.value),
                    "§7" + when + (perks.privateReplay(id) ? " §dПриватная" : ""),
                    "§fЛКМ §7— смотреть; Shift — медленно", "§fПКМ §7— в избранное / убрать",
                    "§fShift+ПКМ §7— удалить свою запись"));
            refs.put(slot, "listed-replay:" + id + ":" + nick + ":" + favorites + ":" + page);
        }
        if (files.isEmpty()) inv.setItem(22, item(Material.BARRIER, 0, "§7Записей пока нет"));
        String nav = "replays:" + nick + ":" + favorites + ":";
        if (page > 0) { inv.setItem(45, item(Material.ARROW, 0, "§fНазад")); refs.put(45, nav + (page - 1)); }
        if (page + 1 < pages) { inv.setItem(53, item(Material.ARROW, 0, "§fДальше")); refs.put(53, nav + (page + 1)); }
        inv.setItem(49, item(Material.NETHER_STAR, 0, "§dСтраница " + (page + 1) + "/" + pages, "§7Нажми: настройки и лимиты хранения"));
        refs.put(49, "settings");
        inv.setItem(47, item(Material.COMPASS, 0, "§dСортировка: §f" + order.label, "§7Нажми для смены"));
        refs.put(47, "replay-order:" + nick + ":" + favorites);
        menuRefs.put(viewer.getUniqueId(), refs);
        viewer.openInventory(inv);
    }

    private void confirmReplayDeletion(Player player, String id, String nick, boolean favorites, int page) {
        if (!requireReplayContext(player)) return;
        Inventory menu = Bukkit.createInventory(null, 9, T_DELETE_REPLAY);
        menu.setItem(3, item(Material.REDSTONE_BLOCK, 0, "§cУдалить запись"));
        menu.setItem(5, item(Material.ARROW, 0, "§fОтмена"));
        Map<Integer, String> refs = new HashMap<>();
        refs.put(3, "delete-replay:" + id + ":" + nick + ":" + favorites + ":" + page);
        refs.put(5, "replays:" + nick + ":" + favorites + ":" + page);
        menuRefs.put(player.getUniqueId(), refs);
        player.openInventory(menu);
    }

    private void deleteReplay(Player player, String id, String nick, boolean favorites, int page) {
        if (!requireReplayContext(player) || !id.matches("[A-Za-z0-9_-]+")) return;
        UUID owner = player.getUniqueId();
        Set<String> records = recordReplayIds();
        File file = new File(replayDir, id + ".json");
        replayWriter.submit(() -> {
            String error = removeOwnedReplay(file, id, owner, records);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                if (error == null) lastReplay.remove(owner, id);
                player.sendMessage(error == null ? "§aРеплей удалён." : error);
                if (mayOpenReplay(player) && player.getOpenInventory().getTopInventory().getType() == org.bukkit.event.inventory.InventoryType.CRAFTING) {
                    openReplayMenu(player, nick, page, favorites);
                }
            });
        });
    }

    private String removeOwnedReplay(File file, String id, UUID owner, Set<String> records) {
        if (!file.isFile()) return "§7Запись уже удалена.";
        try {
            Replay replay = Replay.read(file);
            if (!owner.toString().equals(replay.uuid)) return "§cУдалять можно только свои записи.";
            if (records.contains(id)) return "§cРеплей рекорда нельзя удалить.";
            if (!file.delete()) return "§cНе удалось удалить запись.";
            unindexReplay(file);
            perks.forgetReplay(owner, id);
            perks.flush();
            return null;
        } catch (Exception ex) {
            plugin.getLogger().warning("FastBridge: не удалось удалить реплей " + id + ": " + ex);
            return "§cНе удалось удалить запись.";
        }
    }

    private void openReplayControls(Watch watch) {
        Inventory menu = Bukkit.createInventory(null, 9, T_CONTROLS);
        for (int slot = 0; slot < menu.getSize(); slot++) {
            menu.setItem(slot, watch.viewer.getInventory().getItem(slot));
        }
        watch.controls = menu;
        watch.viewer.openInventory(menu);
    }

    @EventHandler(ignoreCancelled = true)
    public void onReplaySneak(PlayerToggleSneakEvent event) {
        if (!event.isSneaking()) return;
        Watch watch = watches.get(event.getPlayer().getUniqueId());
        if (watch != null && watch.firstPerson) openReplayControls(watch);
    }

    private boolean fbMenu(String title) {
        return T_MAP.equals(title) || T_PARKOUR.equals(title) || T_REPLAYS.equals(title) || T_DELETE_REPLAY.equals(title) || T_PERKS.equals(title) || T_HISTORY.equals(title) || T_SHOP.equals(title) || T_BUY.equals(title);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (fbMenu(e.getInventory().getTitle()) || T_CONTROLS.equals(e.getInventory().getTitle())) e.setCancelled(true);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        final Player p = (Player) e.getWhoClicked();
        String title = e.getInventory() != null ? e.getInventory().getTitle() : null;
        if (T_CONTROLS.equals(title)) {
            e.setCancelled(true);
            Watch watch = watches.get(p.getUniqueId());
            ItemStack control = e.getCurrentItem();
            if (watch == null || watch.controls != e.getView().getTopInventory() || e.getRawSlot() < 0
                    || e.getRawSlot() >= watch.controls.getSize() || control == null || !control.hasItemMeta()) return;
            String name = control.getItemMeta().getDisplayName();
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (watches.get(p.getUniqueId()) != watch || p.getOpenInventory().getTopInventory() != watch.controls) return;
                p.closeInventory();
                buttonWatch(watch, name);
            });
            return;
        }
        if (fbMenu(title)) {
            e.setCancelled(true);
            if (e.getRawSlot() < 0 || e.getRawSlot() >= e.getInventory().getSize()) return;
            Map<Integer, String> refs = menuRefs.get(p.getUniqueId());
            final String ref = refs == null ? null : refs.get(e.getRawSlot());
            if (ref == null) return;
            final boolean right = e.isRightClick(), slow = e.isShiftClick();
            Inventory clicked = e.getView().getTopInventory();
            if ((T_SHOP.equals(title) || T_BUY.equals(title)) && (right || slow || !e.isLeftClick())) return;
            Bukkit.getScheduler().runTask(plugin, new Runnable() {
                public void run() { if (p.isOnline() && p.getOpenInventory().getTopInventory() == clicked) menuAction(p, ref, right, slow); }
            });
            return;
        }
        if (p.getWorld().equals(world) && p.getGameMode() != GameMode.CREATIVE) e.setCancelled(true);
    }

    private void menuAction(Player p, String ref, boolean right, boolean slow) {
        replayRequests.remove(p.getUniqueId());
        p.closeInventory();
        String[] bits = ref.split(":");
        if (ref.equals("shop")) openShop(p);
        else if (ref.startsWith("shop-item:")) chooseShopItem(p, bits[1]);
        else if (ref.equals("island-classic")) selectIsland(p, null);
        else if (ref.startsWith("shop-buy:")) buyShopItem(p, bits[1], Integer.parseInt(bits[2]));
        else if (ref.equals("parkour") || ref.equals("distances")) {
            Sess session = sessions.get(p.getUniqueId());
            if (session != null) openMapMenu(session, ref.equals("parkour"));
        } else if (ref.startsWith("map:")) {
            Sess s = sessions.get(p.getUniqueId());
            FbMap m = FbMap.of(bits[1]);
            if (s != null && m != null) selectMap(s, m);
        } else if (ref.startsWith("replay-order:")) {
            UUID id = p.getUniqueId();
            replayOrders.put(id, replayOrders.getOrDefault(id, ReplayOrder.NEWEST).next());
            openReplayMenu(p, bits[1], 0, Boolean.parseBoolean(bits[2]));
        } else if (ref.startsWith("delete-replay:")) {
            deleteReplay(p, bits[1], bits[2], Boolean.parseBoolean(bits[3]), Integer.parseInt(bits[4]));
        } else if (ref.startsWith("listed-replay:") && right && slow) {
            confirmReplayDeletion(p, bits[1], bits[2], Boolean.parseBoolean(bits[3]), Integer.parseInt(bits[4]));
        } else if (ref.startsWith("watch:") || ref.startsWith("listed-replay:")) {
            if (right) favorite(p, bits[1]);
            else {
                File f = new File(replayDir, bits[1] + ".json");
                if (f.isFile()) startWatchFile(p, f, slow ? 0.5 : 1);
                else p.sendMessage("§7Запись ещё сохраняется или уже удалена.");
            }
        } else if (ref.startsWith("replays:")) {
            openReplayMenu(p, bits[1], Integer.parseInt(bits[3]), Boolean.parseBoolean(bits[2]));
        } else if (ref.startsWith("history:")) {
            openHistory(p, Integer.parseInt(bits[1]));
        } else if (ref.startsWith("preset:")) {
            perksCommand(p, "preset", new String[]{"preset", right ? "delete" : "load", bits[1]});
        } else if (ref.equals("block")) {
            String[] types = {"sandstone", "wool", "clay", "planks"};
            String current = perks.setting(p.getUniqueId(), "block", "sandstone");
            int i = Arrays.asList(types).indexOf(current);
            changeBlock(p, types[(i + 1) % types.length]);
            openPerks(p);
        } else if (ref.equals("practice")) {
            if (togglePractice(p)) openPerks(p);
        } else if (ref.equals("practice-block")) {
            List<String> types = Arrays.asList("wool", "clay", "sandstone", "planks");
            String old = perks.setting(p.getUniqueId(), "practice-block", "wool");
            perks.putSetting(p.getUniqueId(), "practice-block", types.get((types.indexOf(old) + 1) % types.size()));
            Sess session = sessions.get(p.getUniqueId());
            if (session != null) restart(session, null);
            openPerks(p);
        } else if (ref.equals("spawn")) {
            Sess session = sessions.get(p.getUniqueId());
            if (session == null) return;
            String name = "spawn-" + session.map.id;
            Location at = p.getLocation();
            if (right) perks.putSetting(p.getUniqueId(), name, "");
            else if (safeSpawn(session, at)) perks.putSetting(p.getUniqueId(), name, at.getX() + "," + at.getY() + ","
                    + (at.getZ() - laneZ(session.lane, session.map)) + "," + at.getYaw() + "," + at.getPitch());
            else { p.sendMessage("§cВстань на свободный блок стартового острова."); return; }
            restart(session, right ? "§7Стандартный спавн восстановлен." : "§aСпавн сохранён. Попытки с ним проходят вне рейтинга.");
        } else if (ref.startsWith("effect:")) {
            chooseEffect(p, bits[1]); openPerks(p);
        } else if (ref.equals("auto")) {
            perks.putSetting(p.getUniqueId(), "auto", "on".equals(perks.setting(p.getUniqueId(), "auto", "on")) ? "off" : "on");
            openPerks(p);
        } else if (ref.equals("private")) {
            Sess session = sessions.get(p.getUniqueId());
            join(p, session == null || !session.personal);
        } else if (ref.equals("favorites")) {
            openReplayMenu(p, p.getName(), 0, true);
        } else if (ref.equals("settings")) openPerks(p);
    }

    private int rank(Player p) {
        for (int r = 5; r >= 1; r--) if (p.hasPermission("apex.donor." + FbPerks.RANKS[r])) return r;
        return 0;
    }

    private FbShop.Block materialChoice(String id) {
        FbShop.Block block = FbShop.Block.find(id);
        return block != null ? block : FbShop.Block.SANDSTONE;
    }

    private FbShop.Block chosenBlock(Player player) {
        FbShop.Block block = materialChoice(perks.setting(player.getUniqueId(), "block", "sandstone"));
        return block.free() || shop.owns(player, block.id) ? block : FbShop.Block.SANDSTONE;
    }

    private ItemStack replayStack(Replay rep) {
        try {
            String[] parts = rep.material.split(":", 2);
            Material material = Material.valueOf(parts[0]);
            int data = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
            for (FbShop.Block block : FbShop.Block.values()) {
                if (block.material == material && block.data == data) return new ItemStack(material, 1, (short) data);
            }
        } catch (IllegalArgumentException ignored) { }
        return new ItemStack(Material.SANDSTONE);
    }

    private void changeBlock(Player p, String id) {
        FbShop.Block block = FbShop.Block.find(id);
        if (block == null) {
            p.sendMessage("§7Выбери материал в §f/fb shop§7.");
            return;
        }
        if (!block.free() && !shop.owns(p, id)) {
            openShop(p);
            return;
        }
        Sess session = sessions.get(p.getUniqueId());
        if (session != null) logAttempt(session, "смена блока", -1, "");
        perks.putSetting(p.getUniqueId(), "block", id);
        if (session != null) restart(session, "§aБлок выбран: " + block.title);
        else p.sendMessage("§aБлок выбран: " + block.title);
    }

    private void openShop(Player player) {
        renderShop(player, shop.catalog(player));
        Inventory opened = player.getOpenInventory().getTopInventory();
        shop.request(player, null, 0, false, catalog -> {
            if (catalog != null && player.getOpenInventory().getTopInventory() == opened) renderShop(player, catalog);
        });
    }

    private void renderShop(Player player, FbShop.Catalog catalog) {
        Inventory inv = Bukkit.createInventory(null, 54, T_SHOP);
        Map<Integer, String> refs = new HashMap<>();
        inv.setItem(4, item(Material.GOLD_INGOT, 0, catalog == null ? "§7Баланс ApexCoin" : "§6Баланс: " + catalog.balance + " AC",
                "§7Покупка навсегда", "§7Строительные блоки пополняются автоматически"));
        for (FbMap map : new FbMap[]{FbMap.WINTER, FbMap.DESERT}) {
            String id = "map-" + map.id;
            int slot = map == FbMap.WINTER ? 11 : 15;
            inv.setItem(slot, item(map.icon, map.iconData, "§d" + map.title, shopStatus(catalog, id, false), "§7Для всех дистанций FastBridge"));
            refs.put(slot, "shop-item:" + id);
        }
        inv.setItem(13, item(Material.GRASS, 0, "§fСтандартные острова", "§aБесплатно · выбрать"));
        refs.put(13, "island-classic");
        int[] slots = {19,20,21,22,23,24,25, 28,29,30,31,32,33,34, 37,38,39,40,41,42,43, 46,47,51,52};
        for (FbShop.Block block : FbShop.Block.values()) {
            int slot = slots[block.ordinal()];
            inv.setItem(slot, item(block.material, block.data, "§f" + block.title, shopStatus(catalog, block.id, block.free()),
                    block.shaped() ? "§7Забеги с ним вне рейтинга" : "§7Материал для строительства"));
            refs.put(slot, "shop-item:" + block.id);
        }
        inv.setItem(49, item(Material.ARROW, 0, "§7Назад в настройки"));
        refs.put(49, "settings");
        menuRefs.put(player.getUniqueId(), refs);
        player.openInventory(inv);
    }

    private String shopStatus(FbShop.Catalog catalog, String id, boolean free) {
        if (free) return "§aБесплатно · выбрать";
        if (catalog == null || !catalog.prices.containsKey(id)) return "§7Цена пока недоступна";
        if (catalog.owned.contains(id)) return "§aКуплено · выбрать";
        return "§6" + catalog.prices.get(id) + " AC §8· §7нажми для покупки";
    }

    private void chooseShopItem(Player player, String id) {
        FbShop.Block block = FbShop.Block.find(id);
        FbMap map = id.startsWith("map-") ? FbMap.of(id.substring(4)) : null;
        if (block == null && (map == null || !map.legacyIsland())) return;
        if ((block != null && block.free()) || shop.owns(player, id)) {
            if (block != null) changeBlock(player, id);
            else selectIsland(player, map);
            return;
        }
        FbShop.Catalog catalog = shop.catalog(player);
        Integer price = catalog == null ? null : catalog.prices.get(id);
        if (price == null) { openShop(player); return; }
        Inventory confirm = Bukkit.createInventory(null, 27, T_BUY);
        confirm.setItem(13, block == null ? item(map.icon, map.iconData, "§d" + map.title)
                : item(block.material, block.data, "§f" + block.title));
        confirm.setItem(11, item(Material.EMERALD, 0, "§aКупить за " + price + " AC", "§7Разовая покупка"));
        confirm.setItem(15, item(Material.BARRIER, 0, "§cОтмена"));
        Map<Integer, String> refs = new HashMap<>();
        refs.put(11, "shop-buy:" + id + ":" + price);
        refs.put(15, "shop");
        menuRefs.put(player.getUniqueId(), refs);
        player.openInventory(confirm);
    }

    private void buyShopItem(Player player, String id, int price) {
        shop.request(player, id, price, false, result -> {
            if (result != null && result.owned.contains(id)) player.sendMessage("§aПокупка доступна. Баланс: " + result.balance + " AC.");
            if (player.getOpenInventory().getTopInventory().getType() == org.bukkit.event.inventory.InventoryType.CRAFTING) {
                renderShop(player, shop.catalog(player));
            }
        });
    }

    private void logAttempt(Sess s, String outcome, long value, String replay) {
        Run r = s.run;
        if (r.timerStart < 0 || r.historyRecorded) return;
        r.historyRecorded = true;
        StatsBridge.outcome(this, s, outcome, value);
        Replay metrics = new Replay();
        metrics.clicks = r.clicks.toArray(new int[r.clicks.size()][]);
        Map<String, Object> entry = new LinkedHashMap<String, Object>();
        entry.put("at", System.currentTimeMillis());
        entry.put("map", s.map.id);
        entry.put("outcome", outcome);
        entry.put("elapsed", Math.max(0, gameMillis() - r.timerStart));
        entry.put("value", value);
        entry.put("blocks", r.count);
        entry.put("distance", endlessDistance(r));
        entry.put("left_cps", metrics.maxCps(1));
        entry.put("right_cps", metrics.maxCps(2));
        entry.put("private", s.personal);
        entry.put("replay", replay);
        perks.history(s.p.getUniqueId(), rank(s.p), entry);
    }

    private static final String[] EFFECTS = {"none", "hearts", "notes", "sparks", "flame", "crown"};
    private static final String[] EFFECT_NAMES = {"Без эффекта", "Сердца", "Ноты", "Искры", "Огненное кольцо", "Корона"};

    private void chooseEffect(Player p, String id) {
        int required = Arrays.asList(EFFECTS).indexOf(id);
        if (required < 0) { p.sendMessage("§7/fb effect none|hearts|notes|sparks|flame|crown"); return; }
        if (rank(p) < required) { p.sendMessage("§cДля этого эффекта нужен более высокий ранг."); return; }
        perks.putSetting(p.getUniqueId(), "effect", id);
        p.sendMessage("§aЭффект финиша: " + EFFECT_NAMES[required]);
    }

    private void finishEffect(Player p) {
        int effect = Arrays.asList(EFFECTS).indexOf(perks.setting(p.getUniqueId(), "effect", "none"));
        if (effect <= 0 || effect > rank(p)) return;
        Effect particle = effect == 1 ? Effect.HEART : effect == 2 ? Effect.NOTE : effect == 3 ? Effect.FIREWORKS_SPARK : effect == 4 ? Effect.FLAME : Effect.VILLAGER_THUNDERCLOUD;
        Location at = p.getLocation().clone().add(0, effect == 5 ? 2.2 : 0.7, 0);
        for (int i = 0; i < 16; i++) {
            double angle = 2 * Math.PI * i / 16;
            Location l = at.clone().add(Math.cos(angle) * 0.8, 0, Math.sin(angle) * 0.8);
            // Cosmetic packets only to the finisher: no damage or effect leakage into private sessions.
            p.spigot().playEffect(l, particle, 0, 0, 0.03f, 0.03f, 0.03f, 0.01f, 2, 32);
        }
    }

    private void favorite(final Player p, String id) {
        if (id.equalsIgnoreCase("last")) {
            id = lastReplay.get(p.getUniqueId());
            if (id == null) { List<File> files = filesOf(p.getName()); if (!files.isEmpty()) id = files.get(0).getName().replace(".json", ""); }
        }
        if (id == null || !id.matches("[A-Za-z0-9_-]+")) { p.sendMessage("§7/fb favorite last|id"); return; }
        final String replayId = id;
        final File f = new File(replayDir, id + ".json");
        if (!f.isFile()) { p.sendMessage("§7Запись ещё сохраняется или уже удалена."); return; }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, new Runnable() {
            public void run() {
                try {
                    final Replay rep = Replay.read(f);
                    Bukkit.getScheduler().runTask(plugin, new Runnable() {
                        public void run() {
                            if (!p.isOnline()) return;
                            if (!p.getUniqueId().toString().equals(rep.uuid)) { p.sendMessage("§cДобавлять в избранное можно только свои записи."); return; }
                            synchronized (perks) {
                                if (!f.isFile()) { p.sendMessage("§7Запись уже удалена."); return; }
                                if (!perks.toggleFavorite(p.getUniqueId(), replayId, rank(p))) {
                                    p.sendMessage("§cЛимит избранного: " + perks.limit(rank(p), "favorites") + ". Удали старую запись или повысь ранг."); return;
                                }
                            }
                            boolean favorite = perks.favorite(p.getUniqueId(), replayId);
                            replayWriter.execute(() -> {
                                boolean saved = perks.flush();
                                Bukkit.getScheduler().runTask(plugin, () -> {
                                    if (!p.isOnline()) return;
                                    if (!saved) p.sendMessage("§cНе удалось сохранить избранное.");
                                    else if (favorite) p.sendMessage("§f★ Запись в избранном и защищена от автоудаления.");
                                    else p.sendMessage("§7Запись убрана из избранного.");
                                });
                            });
                        }
                    });
                } catch (Exception error) {
                    Bukkit.getScheduler().runTask(plugin, new Runnable() {
                        public void run() { if (p.isOnline()) p.sendMessage("§cНе удалось прочитать запись."); }
                    });
                }
            }
        });
    }

    private void openPerks(Player p) {
        Inventory inv = Bukkit.createInventory(null, 54, T_PERKS);
        Map<Integer, String> refs = new HashMap<Integer, String>();
        UUID u = p.getUniqueId(); int r = rank(p);
        inv.setItem(4, item(Material.BOOK, 0, "§dТвои лимиты",
                "§7Пресеты: §f" + perks.presets(u).size() + "/" + perks.limit(r, "presets"),
                "§7Избранное: §f" + perks.favorites(u).size() + "/" + perks.limit(r, "favorites"),
                "§7Обычные реплеи: до §f" + perks.limit(r, "replays") + " §7за §f" + perks.limit(r, "days") + " дн.",
                "§7Рекорды и избранное защищены отдельно", "§7История: §f" + perks.limit(r, "history") + " попыток"));
        FbShop.Block equipped = chosenBlock(p);
        inv.setItem(10, item(equipped.material, equipped.data, "§fБлок: " + equipped.title, "§7Выбор материала и магазин")); refs.put(10, "shop");
        inv.setItem(11, item(Material.WATCH, 0, "§fАвтоповтор: " + perks.setting(u, "auto", "on"), "§7Возврат через 2,5 секунды после финиша")); refs.put(11, "auto");
        inv.setItem(12, item(Material.PAPER, 0, "§fИстория попыток", "§7Финиши, падения, сбросы и выходы")); refs.put(12, "history:0");
        inv.setItem(14, item(Material.NETHER_STAR, 0, "§fИзбранные реплеи", "§7Защищены от автоудаления")); refs.put(14, "favorites");
        inv.setItem(15, item(Material.ENDER_PEARL, 0, "§dПриватная / общая тренировка", "§7От APEX; 4 отдельные дорожки", "§7Без зрителей и общего рейтинга")); refs.put(15, "private");
        inv.setItem(13, item(Material.REDSTONE_TORCH_ON, 0, "§dПрактика " + (practice(p) ? "включена" : "выключена"), "§7Второй слот — практис-блоки, без рейтинга")); refs.put(13, "practice");
        FbShop.Block training = practiceBlock(p);
        inv.setItem(17, item(training.material, training.data, "§dПрактис-блоки: §f" + training.title,
                "§7Нажми для следующего материала")); refs.put(17, "practice-block");
        inv.setItem(18, item(Material.BED, 0, "§dСвоя точка старта", "§7ЛКМ — сохранить точку, где стоишь", "§7ПКМ — вернуть стандартный спавн")); refs.put(18, "spawn");
        inv.setItem(16, item(Material.NAME_TAG, 0, "§fСохранить пресет", "§f/fb preset save имя", "§7ЛКМ по пресету — загрузить; ПКМ — удалить"));
        for (int i = 0; i < EFFECTS.length; i++) {
            inv.setItem(19 + i, item(Material.FIREWORK, 0, (r >= i ? "§a" : "§c") + EFFECT_NAMES[i],
                    "§7Эффект финиша", perks.setting(u, "effect", "none").equals(EFFECTS[i]) ? "§aВыбран" : r >= i ? "§7Нажми для выбора" : "§7Нужен ранг " + FbPerks.RANKS[i]));
            refs.put(19 + i, "effect:" + EFFECTS[i]);
        }
        List<String> presets = perks.presets(u);
        for (int i = 0; i < presets.size() && i < 12; i++) {
            inv.setItem(27 + i, item(Material.EMPTY_MAP, 0, "§f" + presets.get(i), "§7ЛКМ — загрузить; ПКМ — удалить")); refs.put(27 + i, "preset:" + presets.get(i));
        }
        menuRefs.put(u, refs); p.openInventory(inv);
    }

    private void openHistory(Player p, int page) {
        List<Map<?, ?>> rows = perks.history(p.getUniqueId());
        int pages = Math.max(1, (rows.size() + 44) / 45); page = Math.max(0, Math.min(page, pages - 1));
        Inventory inv = Bukkit.createInventory(null, 54, T_HISTORY);
        Map<Integer, String> refs = new HashMap<Integer, String>();
        for (int i = page * 45; i < rows.size() && i < (page + 1) * 45; i++) {
            Map<?, ?> row = rows.get(i);
            String replay = String.valueOf(row.get("replay"));
            String when = new SimpleDateFormat("dd.MM HH:mm:ss").format(new Date(((Number) row.get("at")).longValue()));
            int slot = i % 45;
            inv.setItem(slot, item(Material.PAPER, 0, "§f" + row.get("map") + " §7— §f" + row.get("outcome"),
                    "§7" + when + (Boolean.TRUE.equals(row.get("private")) ? " §dПриватно" : ""),
                    "§7Время: §f" + fmt(((Number) row.get("elapsed")).longValue()) + " с",
                    "§7Поставлено: §f" + row.get("blocks") + " §7Дальность: §f" + row.get("distance"),
                    "§7Макс. КПС ЛКМ/ПКМ: §f" + row.get("left_cps") + "/" + row.get("right_cps"),
                    replay.length() > 0 && new File(replayDir, replay + ".json").isFile() ? "§fНажми — реплей финиша" : "§8Без доступного реплея"));
            if (!replay.isEmpty() && new File(replayDir, replay + ".json").isFile()) refs.put(slot, "watch:" + replay);
        }
        if (rows.isEmpty()) inv.setItem(22, item(Material.BARRIER, 0, "§7История пока пуста", "§7Начни попытку: поставь первый блок"));
        if (page > 0) { inv.setItem(45, item(Material.ARROW, 0, "§fНазад")); refs.put(45, "history:" + (page - 1)); }
        if (page + 1 < pages) { inv.setItem(53, item(Material.ARROW, 0, "§fДальше")); refs.put(53, "history:" + (page + 1)); }
        inv.setItem(49, item(Material.BOOK, 0, "§dСтраница " + (page + 1) + "/" + pages)); refs.put(49, "settings");
        menuRefs.put(p.getUniqueId(), refs); p.openInventory(inv);
    }

    private boolean perksCommand(Player p, String sub, String[] args) {
        UUID u = p.getUniqueId();
        if (sub.equals("settings") || sub.equals("perks")) openPerks(p);
        else if (sub.equals("shop")) openShop(p);
        else if (sub.equals("island")) {
            String id = args.length > 1 ? args[1] : "";
            FbMap island = FbMap.of(id);
            if (id.equalsIgnoreCase("classic")) selectIsland(p, null);
            else if (island != null && island.legacyIsland()) selectIsland(p, island);
            else openShop(p);
        }
        else if (sub.equals("history")) openHistory(p, 0);
        else if (sub.equals("favorites")) openReplayMenu(p, p.getName(), 0, true);
        else if (sub.equals("favorite")) favorite(p, args.length > 1 ? args[1] : "last");
        else if (sub.equals("private")) join(p, true);
        else if (sub.equals("public")) join(p, false);
        else if (sub.equals("block")) changeBlock(p, args.length > 1 ? args[1] : "");
        else if (sub.equals("effect")) chooseEffect(p, args.length > 1 ? args[1] : "");
        else if (sub.equals("preset")) {
            if (args.length < 3 || !FbPerks.validName(args[2])) {
                p.sendMessage("§7/fb preset save|load|delete имя §8(латиница, цифры, _ и -, до 16 символов)");
                p.sendMessage("§7Сохранены: §f" + perks.presets(u)); return true;
            }
            String action = args[1], name = args[2];
            if (action.equalsIgnoreCase("delete")) { perks.deletePreset(u, name); p.sendMessage("§7Пресет удалён: " + name); }
            else if (action.equalsIgnoreCase("save")) {
                Sess session = sessions.get(u);
                if (session == null) { p.sendMessage("§7Сначала зайди на дорожку: /fb"); return true; }
                p.sendMessage(perks.savePreset(u, name, session.map.id, rank(p)) ? "§aПресет сохранён: " + name : "§cНет доступа или достигнут лимит пресетов: " + perks.limit(rank(p), "presets"));
            } else if (action.equalsIgnoreCase("load")) {
                Map<String, String> preset = perks.preset(u, name, rank(p));
                if (preset == null) { p.sendMessage("§cПресет не найден или недоступен для текущего ранга."); return true; }
                Sess session = sessions.get(u);
                if (session == null) { join(p); session = sessions.get(u); }
                if (session == null) return true;
                logAttempt(session, "загрузка пресета", -1, "");
                FbMap map = FbMap.trainingMap(FbMap.of(preset.get("map")));
                FbShop.Block block = materialChoice(preset.get("block"));
                if (!block.free() && !shop.owns(p, block.id)) {
                    p.sendMessage("§eСначала проверь покупки в /fb shop.");
                    return true;
                }
                for (String key : new String[]{"block", "effect", "auto"}) perks.putSetting(u, key, preset.get(key));
                selectMap(session, FbMap.trainingMap(map));
                p.sendMessage("§aПресет загружен: " + name);
            } else p.sendMessage("§7/fb preset save|load|delete имя");
        } else return false;
        return true;
    }

    private boolean privatePlayer(Player p) {
        Sess session = sessions.get(p.getUniqueId()); Watch watch = watches.get(p.getUniqueId());
        return session != null && session.personal || watch != null && watch.rep.personal;
    }

    private void refreshVisibility() {
        for (Player viewer : Bukkit.getOnlinePlayers()) for (Player subject : Bukkit.getOnlinePlayers()) {
            if (viewer.equals(subject)) continue;
            Set<UUID> ours = hidden.get(viewer.getUniqueId());
            boolean conceal = privatePlayer(subject) && !viewer.hasPermission("apex.fastbridge.private.bypass")
                    || privatePlayer(viewer) && !subject.hasPermission("apex.fastbridge.private.bypass");
            if (conceal && viewer.canSee(subject)) {
                viewer.hidePlayer(subject);
                if (ours == null) { ours = new HashSet<UUID>(); hidden.put(viewer.getUniqueId(), ours); }
                ours.add(subject.getUniqueId());
            } else if (!conceal && ours != null && ours.remove(subject.getUniqueId())) viewer.showPlayer(subject);
        }
    }

    private void restoreVisibility() {
        for (Map.Entry<UUID, Set<UUID>> pair : hidden.entrySet()) {
            Player viewer = Bukkit.getPlayer(pair.getKey());
            if (viewer != null) for (UUID id : pair.getValue()) { Player subject = Bukkit.getPlayer(id); if (subject != null) viewer.showPlayer(subject); }
        }
        hidden.clear();
    }

    private boolean guardPrivate(PlayerMoveEvent e) {
        Location to = e.getTo(); Player p = e.getPlayer();
        if (to == null || !to.getWorld().equals(world) || p.hasPermission("apex.fastbridge.private.bypass")) return true;
        Sess session = sessions.get(p.getUniqueId()); Watch watch = watches.get(p.getUniqueId());
        int own = session != null && session.personal ? session.lane : watch != null && watch.rep.personal ? watch.lane : -1;
        double z = to.getZ();
        boolean inPrivate = (z >= laneZ(PUBLIC_LANES, FbMap.DEFAULT) - 7 && z < laneZ(LANES, FbMap.DEFAULT) - 7)
                || (z >= laneZ(PUBLIC_LANES, FbMap.DIAG_UP_NORMAL) - 14 && z < laneZ(LANES, FbMap.DIAG_UP_NORMAL) - 14)
                || (z >= replayZ(PUBLIC_LANES) - 14 && z < replayZ(LANES) - 14);
        if (own >= 0) {
            FbMap map = session != null ? session.map : watch.map;
            int origin = session != null ? laneZ(own, map) : replayZ(own);
            if (map.containsZ(z - origin, 14) && to.getX() >= -12 && to.getX() <= endX(map) + ISLAND + 12) return true;
        } else if (!inPrivate) return true;
        e.setCancelled(true); return false;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPrivateTeleport(PlayerTeleportEvent e) { guardPrivate(e); }

    @EventHandler
    public void onPrivateJoin(final PlayerJoinEvent e) {
        Bukkit.getScheduler().runTask(plugin, new Runnable() { public void run() {
            Player p = e.getPlayer();
            if (p.isOnline() && p.getWorld().equals(world) && !sessions.containsKey(p.getUniqueId()) && !watches.containsKey(p.getUniqueId())) toHub.accept(p);
            refreshVisibility();
        } });
    }

    /* ============================== команды ============================== */

    @Override
    public boolean onCommand(CommandSender sender, Command c, String label, String[] a) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Только для игрока.");
            return true;
        }
        Player p = (Player) sender;
        if (!enabled()) {
            p.sendMessage("§cFastBridge сейчас недоступен.");
            return true;
        }
        String sub = a.length == 0 ? "play" : a[0].toLowerCase();
        replayRequests.remove(p.getUniqueId());
        if (perksCommand(p, sub, a)) return true;
        if (sub.equals("controls")) {
            Watch watch = watches.get(p.getUniqueId());
            if (watch == null) p.sendMessage("§7Сначала открой запись: §f/fb replay");
            else openReplayControls(watch);
        } else if (sub.equals("camera")) {
            Watch watch = watches.get(p.getUniqueId());
            if (watch == null) p.sendMessage("§7Сначала открой запись: §f/fb replay");
            else if (a.length < 2) watch.setFirstPerson(!watch.firstPerson);
            else if (a[1].equalsIgnoreCase("first")) watch.setFirstPerson(true);
            else if (a[1].equalsIgnoreCase("free")) watch.setFirstPerson(false);
            else p.sendMessage("§7/fb camera [first|free]");
        } else if (sub.equals("practice")) {
            togglePractice(p);
        } else if (sub.equals("oldtop")) {
            FbMap m = a.length > 1 ? FbMap.of(a[1]) : null;
            FbMap selected = m != null ? m : FbMap.B32;
            FbStats[] archives = {previousWorldStats, akinaPlateStats, islandStats, legacyStats};
            String[] names = {"Прежний FastBridge", "Akina: золотые плиты", "Akina: край острова", "старые платформы"};
            for (int archive = 0; archive < archives.length; archive++) {
                p.sendMessage("§dАрхив " + names[archive] + ": §f" + selected.title);
                List<String[]> rows = archives[archive].top(selected, 10);
                if (rows.isEmpty()) p.sendMessage("§7В этом архиве пока нет записей.");
                for (int i = 0; i < rows.size(); i++) p.sendMessage("§f" + (i + 1) + ". §f" + rows.get(i)[0] + " §7— §a" + fmtVal(selected, Long.parseLong(rows.get(i)[1])));
            }
        } else if (sub.equals("play") || sub.equals("join")) {
            join(p);
        } else if (sub.equals("leave") || sub.equals("exit")) {
            leave(p);
        } else if (sub.equals("map")) {
            Sess s = sessions.get(p.getUniqueId());
            if (s == null) {
                join(p);
                s = sessions.get(p.getUniqueId());
                if (s == null) return true;
            }
            FbMap m = a.length > 1 ? FbMap.of(a[1]) : null;
            if (m != null && m.legacyIsland()) selectIsland(p, m);
            else if (m != null && m.playable()) selectMap(s, m);
            else openMapMenu(s);
        } else if (sub.equals("top")) {
            FbMap m = a.length > 1 ? FbMap.of(a[1]) : null;
            Sess s = sessions.get(p.getUniqueId());
            top(p, m != null ? m : s != null ? s.map : FbMap.trainingMap(stats.lastMap(p.getUniqueId())));
        } else if (sub.equals("replays") || sub.equals("records")) {
            openReplayMenu(p, a.length > 1 ? a[1] : p.getName());
        } else if (sub.equals("replay") || sub.equals("watch")) {
            replayCommand(p, a);
        } else {
            p.sendMessage("§dКамера реплея: §f/fb camera [first|free]§7. Архивный рейтинг: §f/fb oldtop [карта]");
            p.sendMessage("§dТренировка: §f/fb practice, /fb settings, /fb preset, /fb favorites, /fb history, /fb private, /fb public");
            p.sendMessage("§dFastbridge: §f/fb §7- играть, §f/fb map [например, 38x3|inf|parkour-1]§7, §f/fb top [карта]§7,");
            p.sendMessage("§f/fb replays [ник] §7- список записей, §f/fb replay [last|best|ник|id] [скорость] §7- смотреть, §f/fb leave");
        }
        return true;
    }

    private void replayCommand(Player p, String[] a) {
        if (!requireReplayContext(p)) return;
        String arg = a.length > 1 ? a[1] : "last";
        double speed = 1;
        if (a.length > 2) {
            try {
                speed = Double.parseDouble(a[2]);
            } catch (NumberFormatException ignored) {
            }
        }
        File f = null;
        UUID u = p.getUniqueId();
        if (arg.equalsIgnoreCase("last")) {
            String id = lastReplay.get(u);
            if (id == null) {
                List<File> mine = filesOf(p.getName());
                if (!mine.isEmpty()) f = mine.get(0);
            } else {
                f = new File(replayDir, id + ".json");
            }
        } else if (arg.equalsIgnoreCase("best")) {
            Sess s = sessions.get(u);
            String id = stats.bestReplay(u, s != null ? s.map : FbMap.trainingMap(stats.lastMap(u)));
            if (id != null) f = new File(replayDir, id + ".json");
        } else {
            String clean = arg.replaceAll("[^A-Za-z0-9_\\-]", "");
            File exact = new File(replayDir, clean + ".json");
            if (exact.exists()) {
                f = exact;
            } else {
                List<File> theirs = filesOf(clean);
                if (!theirs.isEmpty()) f = theirs.get(0);
            }
        }
        if (f == null || !f.exists()) {
            p.sendMessage("§cЗапись не найдена. Закончи попытку или открой список: §f/fb replays");
            return;
        }
        startWatchFile(p, f, speed);
    }

    private void top(Player p, FbMap m) {
        p.sendMessage("§dFastbridge: лучшие на карте §f" + m.title);
        List<String[]> rows = stats.top(m, 10);
        if (rows.isEmpty()) p.sendMessage("§7Пока никто не финишировал.");
        for (int i = 0; i < rows.size(); i++) {
            p.sendMessage(leaderboardLine(m, i + 1, rows.get(i)));
        }
    }

    private String leaderboardLine(FbMap map, int place, String[] row) {
        return "§f" + place + ". §f" + row[0] + " §7— §a" + fmtVal(map, Long.parseLong(row[1]));
    }

    /* ============================== защита мира ============================== */

    private boolean mine(org.bukkit.entity.Entity e) {
        return e instanceof Player && e.getWorld().equals(world);
    }

    @EventHandler
    public void onDamage(EntityDamageEvent e) {
        if (mine(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler
    public void onFood(FoodLevelChangeEvent e) {
        if (mine(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        if (e.getPlayer().getWorld().equals(world)) e.setCancelled(true);
    }

    @EventHandler
    public void onWeather(WeatherChangeEvent e) {
        if (e.getWorld().equals(world) && e.toWeatherState()) e.setCancelled(true);
    }

    /** Призрака реплея создаём мы сами; чужие отмены спавна ему не помеха. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSpawn(CreatureSpawnEvent e) {
        if (ghostSpawn && e.getEntity() instanceof ArmorStand) e.setCancelled(false);
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent e) {
        if (!e.getFrom().equals(world)) return;
        replayRequests.remove(e.getPlayer().getUniqueId());
        Sess s = sessions.get(e.getPlayer().getUniqueId());
        if (s != null) detach(s, false);
        Watch w = watches.get(e.getPlayer().getUniqueId());
        if (w != null) w.cleanup(false);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        shop.forget(e.getPlayer());
        replayRequests.remove(e.getPlayer().getUniqueId());
        UUID id = e.getPlayer().getUniqueId();
        Sess s = sessions.get(id);
        if (s != null) detach(s, false);
        Watch w = watches.get(id);
        if (w != null) w.cleanup(false);
        menuRefs.remove(id);
        replayOrders.remove(id);
        hidden.remove(id);
        for (Set<UUID> set : hidden.values()) set.remove(id);
        lastRight.remove(id);
    }
}
