package ru.mcapex.tiertests;

import com.andrei1058.bedwars.api.BedWars;
import dev.revere.alley.AlleyPlugin;
import dev.revere.alley.feature.hotbar.HotbarService;
import dev.revere.alley.feature.spawn.SpawnService;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Arrays;

/**
 * Нейтральный хаб: все заходят сюда и выбирают лобби дуэлей или BedWars.
 * Точки в config.yml: hub.hub / hub.duels / hub.bedwars ("мир:x:y:z:yaw:pitch"), hub.radius.
 */
final class Hub implements Listener, CommandExecutor {
    private static final String COMPASS = "§d§lВыбор лобби";
    private static final String OLD_COMPASS = "§aВыбор лобби §7(ПКМ)";

    private final ApexTierTests plugin;
    private Location hub, duels, bedwars;
    private double radius;

    Hub(ApexTierTests plugin) {
        this.plugin = plugin;
    }

    void start() {
        hub = loc("hub.hub");
        duels = loc("hub.duels");
        bedwars = loc("hub.bedwars");
        radius = plugin.getConfig().getDouble("hub.radius", 200);
        if (hub == null) {
            plugin.getLogger().info("Хаб не настроен (hub.hub в config.yml) - отключён");
            return;
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        plugin.getCommand("hub").setExecutor(this);
        startBoard();
        plugin.getLogger().info("Хаб включён");
    }

    /** Скорборд основного лобби: один на всех режимах, без мерцания (Alley и BedWars тут свои доски не рисуют). */
    private FbHud board;
    private static final String SEP = UiStyle.RULE;

    private void startBoard() {
        board = new FbHud(plugin.getLogger(), new FbHud.Source() {
            public String title(Player p) {
                return UiStyle.title(inBedwarsLobby(p) ? "BEDWARS" : "ЛОББИ");
            }

            public java.util.List<String> lines(Player p) {
                boolean bwLobby = inBedwarsLobby(p);
                if (!bwLobby && (hub == null || !p.getWorld().equals(hub.getWorld()))) return null;
                String tier = plugin.tierOf(p.getName());
                java.util.List<String> l = new java.util.ArrayList<String>();
                l.add(SEP);
                l.add("§d§lПРОФИЛЬ");
                l.add("§7Ник: §f" + p.getName());
                l.add("§7Тир: " + (tier.isEmpty() ? "§fбез тира" : "§d§l" + UiStyle.value(tier, 6)));
                String[] site = plugin.siteOf(p.getName());
                String clan = site[0].isEmpty() ? "нет клана" : site[1].isEmpty() ? site[0] : "[" + site[1] + "] " + site[0];
                l.add("§7Клан: §f" + UiStyle.value(clan, 18));
                if (!site[2].isEmpty()) l.add("§7Монеты: §f" + site[2]);
                l.add("");
                l.add("§d§lСЕРВЕР");
                l.add("§7Онлайн: §f" + Bukkit.getOnlinePlayers().size());
                if (bwLobby) {
                    // BedWars в режиме SHARED панель в лобби не выдаёт, только внутри арены
                    int playing = 0;
                    for (Player q : Bukkit.getOnlinePlayers()) {
                        String w = q.getWorld().getName();
                        if (w.startsWith("bw_") && !w.equals(bedwars.getWorld().getName())) playing++;
                    }
                    l.add("§7В боях: §f" + playing);
                }
                l.add("");
                l.add(UiStyle.FOOTER);
                return l;
            }

            /** Название клана так, чтобы строка влезла в скорборд 1.8 (до 40 символов вместе с цветами). */
            private String trimName(String name, String tag) {
                int max = 20 - (tag.isEmpty() ? 0 : tag.length() + 3);
                return name.length() > max ? name.substring(0, Math.max(1, max)) : name;
            }

            private boolean inBedwarsLobby(Player p) {
                return bedwars != null && p.getWorld().equals(bedwars.getWorld());
            }
        });
        Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            public void run() {
                for (Player p : Bukkit.getOnlinePlayers()) board.refresh(p);
            }
        }, 20L, 20L);
    }

    private Location loc(String path) {
        String s = plugin.getConfig().getString(path);
        if (s == null) return null;
        String[] p = s.split(":");
        World w = Bukkit.getWorld(p[0]);
        if (w == null || p.length < 4) return null;
        return new Location(w, Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]),
                p.length > 4 ? Float.parseFloat(p[4]) : 0f, p.length > 5 ? Float.parseFloat(p[5]) : 0f);
    }

    /** Игрок в хабе или в лобби BedWars (там нет строительства и урона). */
    private boolean inZone(Location l) {
        return near(l, hub) || near(l, bedwars);
    }

    private boolean near(Location l, Location c) {
        if (c == null || !l.getWorld().equals(c.getWorld())) return false;
        double dx = l.getX() - c.getX(), dz = l.getZ() - c.getZ();
        return dx * dx + dz * dz <= radius * radius;
    }

    private ItemStack item(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta im = it.getItemMeta();
        im.setDisplayName(name);
        im.setLore(Arrays.asList(lore));
        it.setItemMeta(im);
        return it;
    }

    private void reset(Player p) {
        p.getInventory().clear();
        p.getInventory().setArmorContents(null);
        p.setHealth(p.getMaxHealth());
        p.setFoodLevel(20);
        p.setFireTicks(0);
        p.setFallDistance(0);
        p.setGameMode(GameMode.SURVIVAL);
    }

    void toHub(Player p) {
        reset(p);
        p.teleport(hub);
        p.getInventory().setItem(4, item(Material.COMPASS, COMPASS, "§7ПКМ · открыть меню"));
        p.getInventory().setHeldItemSlot(4);
    }

    void toDuels(Player p) {
        reset(p);
        AlleyPlugin ap = AlleyPlugin.getInstance();
        if (duels != null) ap.getService(SpawnService.class).updateSpawnLocation(duels);
        ap.getService(SpawnService.class).teleportToSpawn(p);
        ap.getService(HotbarService.class).applyHotbarItems(p);
    }

    private void toBedwars(Player p) {
        reset(p);
        p.teleport(bedwars != null ? bedwars : hub);
        BedWars bw = Bukkit.getServicesManager().load(BedWars.class);
        if (bw != null && bedwars != null && p.getWorld().equals(bedwars.getWorld())) {
            bw.getArenaUtil().sendLobbyCommandItems(p);
        } else {
            p.getInventory().setItem(4, item(Material.COMPASS, COMPASS, "§7ПКМ · открыть меню"));
        }
        p.getInventory().setHeldItemSlot(4);
    }

    private LobbyMenu.Destination currentLobby(Player player) {
        Location at = player.getLocation();
        if (near(at, hub)) return LobbyMenu.Destination.HUB;
        if (near(at, duels)) return LobbyMenu.Destination.DUELS;
        if (near(at, bedwars)) return LobbyMenu.Destination.BEDWARS;
        return null;
    }

    private void openMenu(Player player) {
        LobbyMenu.Destination current = currentLobby(player);
        if (current == null) return;
        FastBridge bridge = plugin.fastBridge();
        LobbyMenu menu = new LobbyMenu(current, duels != null, bedwars != null,
                bridge != null && bridge.enabled(), Bukkit.getPluginManager().isPluginEnabled("ApexRift"));
        player.openInventory(menu.getInventory());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player player = (Player) sender;
        if (args.length == 1 && args[0].equalsIgnoreCase("menu")) {
            openMenu(player);
        } else {
            toHub(player);
        }
        return true;
    }

    /** Куда Alley переносит игрока при входе: запоминаем, подменяем на хаб на время обработки входа и возвращаем. */
    private Location alleySpawn;

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoinFirst(PlayerJoinEvent e) {
        try {
            SpawnService spawn = AlleyPlugin.getInstance().getService(SpawnService.class);
            alleySpawn = spawn.getLocation();
            // Alley при входе сам отправляет игрока на свой спавн: пусть этот спавн будет хабом, и игрок сразу попадёт туда
            if (hub != null) spawn.updateSpawnLocation(hub);
        } catch (Throwable ex) {
            alleySpawn = null;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        final Player p = e.getPlayer();
        try {
            if (alleySpawn != null) AlleyPlugin.getInstance().getService(SpawnService.class).updateSpawnLocation(alleySpawn);
        } catch (Throwable ignored) {
        }
        alleySpawn = null;
        // сразу и ещё пару раз: если что-то в начале входа успело переставить игрока
        toHub(p);
        // Alley успевает выдать свои предметы лобби чуть позже: убираем их на 12-м и 25-м тике
        for (long delay : new long[]{12L, 25L}) {
            Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
                public void run() {
                    if (p.isOnline() && near(p.getLocation(), hub)) toHub(p);
                }
            }, delay);
        }
    }

    /** В хабе и лобби BedWars нельзя пользоваться блоками (двери, сундуки, кровати), предметы работают. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBlockUse(PlayerInteractEvent e) {
        if (e.getClickedBlock() == null || e.getPlayer().getGameMode() == GameMode.CREATIVE) return;
        if (inZone(e.getPlayer().getLocation())) e.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = e.getItem();
        if (item == null || item.getType() != Material.COMPASS || !item.hasItemMeta()) return;
        Player player = e.getPlayer();
        Location at = player.getLocation();
        if (!near(at, hub) && (!near(at, bedwars) || Bukkit.getServicesManager().load(BedWars.class) != null)) return;
        String name = item.getItemMeta().getDisplayName();
        if (!COMPASS.equals(name) && !OLD_COMPASS.equals(name)) return;
        e.setCancelled(true);
        openMenu(player);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();
        if (!(event.getView().getTopInventory().getHolder() instanceof LobbyMenu)) {
            if (inZone(player.getLocation()) && player.getGameMode() != GameMode.CREATIVE) event.setCancelled(true);
            return;
        }
        LobbyMenu menu = (LobbyMenu) event.getView().getTopInventory().getHolder();
        event.setCancelled(true);
        int slot = event.getRawSlot();
        LobbyMenu.Destination selected = menu.getDestination(slot);
        if (selected == null && slot != LobbyMenu.CLOSE) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline() || player.getOpenInventory().getTopInventory().getHolder() != menu
                    || currentLobby(player) != menu.current) return;
            player.closeInventory();
            if (selected == null || selected == menu.current) return;
            switch (selected) {
                case HUB: toHub(player); break;
                case DUELS: toDuels(player); break;
                case BEDWARS: toBedwars(player); break;
                case FASTBRIDGE: plugin.fastBridge().join(player); break;
                case GEMRUSH: player.performCommand("gemrush"); break;
            }
        });
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof LobbyMenu) event.setCancelled(true);
    }

    @EventHandler
    public void onBreak(BlockBreakEvent e) {
        if (inZone(e.getBlock().getLocation()) && e.getPlayer().getGameMode() != GameMode.CREATIVE) e.setCancelled(true);
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent e) {
        if (inZone(e.getBlock().getLocation()) && e.getPlayer().getGameMode() != GameMode.CREATIVE) e.setCancelled(true);
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        if (inZone(e.getPlayer().getLocation())) e.setCancelled(true);
    }

    @EventHandler
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player && inZone(e.getEntity().getLocation())) e.setCancelled(true);
    }

    @EventHandler
    public void onFood(FoodLevelChangeEvent e) {
        if (inZone(e.getEntity().getLocation())) e.setCancelled(true);
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        // упал в бездну - вернуть на точку своего лобби
        if (e.getTo().getY() < 10 && inZone(e.getTo())) {
            e.getPlayer().teleport(near(e.getTo(), bedwars) && bedwars != null ? bedwars : hub);
        }
    }
}
