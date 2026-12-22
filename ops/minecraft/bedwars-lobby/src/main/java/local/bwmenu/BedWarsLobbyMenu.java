package local.bwmenu;

import com.andrei1058.bedwars.api.BedWars;
import com.andrei1058.bedwars.api.arena.GameState;
import com.andrei1058.bedwars.api.arena.IArena;
import com.andrei1058.bedwars.api.events.gameplay.GameStateChangeEvent;
import com.andrei1058.bedwars.api.events.player.PlayerJoinArenaEvent;
import com.andrei1058.bedwars.api.tasks.StartingTask;
import com.andrei1058.bedwars.arena.ReJoin;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.event.NPCRightClickEvent;
import net.citizensnpcs.api.npc.NPC;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

public final class BedWarsLobbyMenu extends JavaPlugin implements Listener {
    private static final String BOOST_NAME = "§d§lСократить отсчёт";
    private static final String[] DONOR_RANKS = {"vip", "mvp", "mvp_plus", "apex", "legend"};
    private static final int PAGE_SIZE = 36;
    private static final String ALL = "*";
    private BedWars api;
    private YamlConfiguration popularity;
    private File popularityFile;
    private boolean popularityChanged;
    private FormatNpcs npcs;

    private enum Filter {
        ALL("Все"), ACTIVE("Активные"), INACTIVE("Неактивные");
        final String label;
        Filter(String label) { this.label = label; }
        boolean includes(GameState status) {
            boolean active = status == GameState.starting || status == GameState.playing;
            return this == ALL || active == (this == ACTIVE);
        }
    }

    private enum Sort {
        MIN_ASC("Меньше игроков для старта"), MIN_DESC("Больше игроков для старта"),
        POP_DESC("Самые популярные"), POP_ASC("Наименее популярные");
        final String label;
        Sort(String label) { this.label = label; }
    }

    private enum ArenaAction {
        JOIN(Material.BED, "§dНажми, чтобы войти"),
        SPECTATE(Material.EYE_OF_ENDER, "§bНажми, чтобы смотреть матч"),
        CLOSED(Material.BED, "§8Вход закрыт");

        final Material icon;
        final String hint;

        ArenaAction(Material icon, String hint) {
            this.icon = icon;
            this.hint = hint;
        }
    }

    private static final class ArenaEntry {
        final IArena arena;
        final ArenaAction action;

        ArenaEntry(IArena arena, ArenaAction action) {
            this.arena = arena;
            this.action = action;
        }
    }

    private static final class Menu implements InventoryHolder {
        final String scope;
        final Filter filter;
        final Sort sort;
        final int page;
        final Map<Integer, ArenaEntry> entries = new HashMap<>();
        boolean hasNext;
        Inventory inventory;

        Menu(String scope, Filter filter, Sort sort, int page) {
            this.scope = scope;
            this.filter = filter;
            this.sort = sort;
            this.page = page;
        }

        @Override public Inventory getInventory() { return inventory; }
    }

    @Override public void onEnable() {
        api = Bukkit.getServicesManager().load(BedWars.class);
        if (api == null) {
            getLogger().severe("BedWars API missing");
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }
        getConfig().options().copyDefaults(true);
        popularityFile = new File(getDataFolder(), "arena-popularity.yml");
        popularity = YamlConfiguration.loadConfiguration(popularityFile);
        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskTimer(this, this::savePopularity, 1200L, 1200L);
        if (getConfig().getBoolean("format-npcs")) {
            npcs = new FormatNpcs(this);
            Bukkit.getScheduler().runTaskLater(this, npcs::start, 80L);
        }
    }

    @Override public void onDisable() {
        if (npcs != null) npcs.stop();
        savePopularity();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof Menu) player.closeInventory();
            removeBoost(player);
        }
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String alias, String[] args) {
        if (command.getName().equals("bwmenunpc")) return bind(sender, args);
        if (!(sender instanceof Player)) return false;
        Player player = (Player) sender;
        String scope = args.length == 0 ? ALL : args[0].replace('×', 'x');
        if (args.length > 1 || !validScope(scope)) {
            player.sendMessage("§7/bwmenu [8x1|8x2|2x4|4x3|4x4|4x8]");
            return true;
        }
        open(player, scope, Filter.ALL, Sort.MIN_ASC, 0);
        return true;
    }

    private boolean validScope(String scope) {
        return scope.equals(ALL) || scope.matches("[1-9][0-9]?x[1-9][0-9]?")
                || api.getConfigs().getMainConfig().getYml().getStringList("arenaGroups").contains(scope);
    }

    private boolean bind(CommandSender sender, String[] args) {
        if (!sender.hasPermission("bwmenu.admin")) return true;
        if (args.length > 0 && args[0].equalsIgnoreCase("move")) {
            if (args.length != 2 || !(sender instanceof Player)) {
                sender.sendMessage("§7Встань на новое место и введи /bwmenunpc move <формат>");
                return true;
            }
            String format = args[1].replace('×', 'x');
            if (npcs != null && npcs.move(format, ((Player) sender).getLocation())) {
                sender.sendMessage("§aNPC и подпись перемещены.");
            } else {
                sender.sendMessage("§cПроверь формат и встань на свободное место в лобби BedWars.");
            }
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("skin")) {
            if (args.length != 3 || !args[2].matches("[A-Za-z0-9_]{3,16}")) {
                sender.sendMessage("§7/bwmenunpc skin <формат> <ник Minecraft>");
                return true;
            }
            String format = args[1].replace('×', 'x');
            if (npcs != null && npcs.setSkin(format, args[2])) {
                sender.sendMessage("§aСкин для " + format.replace('x', '×') + " сохранён.");
            } else {
                sender.sendMessage("§cNPC для этого формата не найден.");
            }
            return true;
        }
        if (args.length < 1 || args.length > 2 || !args[0].matches("[0-9]{1,9}")) {
            sender.sendMessage("§7/bwmenunpc <ID> [формат|группа|remove]");
            return true;
        }
        NPC npc = CitizensAPI.getNPCRegistry().getById(Integer.parseInt(args[0]));
        if (npc == null) {
            sender.sendMessage("§cNPC не найден.");
            return true;
        }
        String scope = args.length == 2 ? args[1].replace('×', 'x') : ALL;
        String key = "npcs." + npc.getId();
        if (scope.equalsIgnoreCase("remove")) {
            getConfig().set(key, null);
        } else if (validScope(scope)) {
            getConfig().set(key + ".uuid", npc.getUniqueId().toString());
            getConfig().set(key + ".group", scope);
        } else {
            sender.sendMessage("§cНеизвестный формат или группа.");
            return true;
        }
        saveConfig();
        sender.sendMessage("§aПривязка NPC обновлена.");
        return true;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void npcClick(NPCRightClickEvent event) {
        NPC npc = event.getNPC();
        String key = "npcs." + npc.getId();
        String scope = npcs == null ? null : npcs.scope(npc);
        if (scope == null && npc.getUniqueId().toString().equals(getConfig().getString(key + ".uuid"))) {
            scope = getConfig().getString(key + ".group", ALL);
        }
        if (scope == null) return;
        event.setCancelled(true);
        Player player = event.getClicker();
        String selectedScope = scope;
        Bukkit.getScheduler().runTask(this, () -> open(player, selectedScope, Filter.ALL, Sort.MIN_ASC, 0));
    }

    private void open(Player player, String scope, Filter filter, Sort order, int requestedPage) {
        if (!player.isOnline() || api.getArenaUtil().getArenaByPlayer(player) != null) return;
        List<IArena> arenas = new ArrayList<>();
        for (IArena arena : api.getArenaUtil().getArenas()) {
            if (arena.getWorld() != null && inScope(arena, scope) && filter.includes(arena.getStatus())) arenas.add(arena);
        }
        Comparator<IArena> byMin = Comparator.comparingInt(this::minimum);
        Comparator<IArena> byPopularity = Comparator.comparingLong(this::matchesPlayed);
        Comparator<IArena> comparator;
        switch (order) {
            case MIN_DESC: comparator = byMin.reversed(); break;
            case POP_DESC: comparator = byPopularity.reversed(); break;
            case POP_ASC: comparator = byPopularity; break;
            default: comparator = byMin;
        }
        arenas.sort(comparator.thenComparing(IArena::getArenaName));
        int page = Math.max(0, Math.min(requestedPage, Math.max(0, (arenas.size() - 1) / PAGE_SIZE)));
        Menu menu = new Menu(scope, filter, order, page);
        menu.inventory = Bukkit.createInventory(menu, 45, "§8Арены BedWars" + (scope.equals(ALL) ? "" : " · " + scope.replace('x', '×')));
        int offset = page * PAGE_SIZE;
        for (int i = offset; i < Math.min(offset + PAGE_SIZE, arenas.size()); i++) {
            IArena arena = arenas.get(i);
            int slot = i - offset;
            ArenaAction action = actionFor(arena);
            menu.entries.put(slot, new ArenaEntry(arena, action));
            menu.inventory.setItem(slot, item(action.icon, "§f" + arena.getDisplayName(),
                    "§d" + format(arena).replace('x', '×') + " §8· §7" + status(arena.getStatus()),
                    "§7Игроки §f" + arena.getPlayers().size() + "/" + arena.getMaxPlayers(),
                    "§7Минимум для старта §f" + minimum(arena),
                    "§7Сыграно матчей §f" + matchesPlayed(arena),
                    action.hint));
        }
        if (arenas.isEmpty()) menu.inventory.setItem(13, item(Material.MAP, "§7Арены не найдены"));
        menu.hasNext = offset + PAGE_SIZE < arenas.size();
        if (page > 0) menu.inventory.setItem(36, item(Material.ARROW, "§fПредыдущая страница"));
        menu.inventory.setItem(38, item(Material.HOPPER, "§dСостояние", "§f" + filter.label, "§7Нажми, чтобы сменить"));
        menu.inventory.setItem(40, item(Material.NETHER_STAR, "§dБыстрая игра", "§7Войти на самую заполненную доступную арену из списка"));
        menu.inventory.setItem(42, item(Material.REDSTONE_COMPARATOR, "§dСортировка", "§f" + order.label, "§7Нажми, чтобы сменить"));
        if (menu.hasNext) menu.inventory.setItem(44, item(Material.ARROW, "§fСледующая страница"));
        player.openInventory(menu.inventory);
    }

    private static boolean inScope(IArena arena, String scope) {
        return !arena.getArenaName().equalsIgnoreCase("bw_cw")
                && (scope.equals(ALL) || scope.equals(format(arena)) || scope.equals(arena.getGroup()));
    }

    private static String format(IArena arena) {
        return arena.getTeams().size() + "x" + arena.getMaxInTeam();
    }

    private static boolean joinable(IArena arena) {
        return (arena.getStatus() == GameState.waiting || arena.getStatus() == GameState.starting)
                && arena.getWorld() != null && arena.getPlayers().size() < arena.getMaxPlayers();
    }

    private static ArenaAction actionFor(IArena arena) {
        if (arena.getStatus() == GameState.playing && arena.isAllowSpectate()
                && arena.getWorld() != null && arena.getSpectatorLocation() != null) return ArenaAction.SPECTATE;
        return joinable(arena) ? ArenaAction.JOIN : ArenaAction.CLOSED;
    }

    private static String status(GameState state) {
        switch (state) {
            case starting: return "Скоро старт";
            case playing: return "Идёт матч";
            case restarting: return "Перезапуск";
            default: return "Ожидание";
        }
    }

    private int minimum(IArena arena) { return arena.getConfig().getYml().getInt("minPlayers", 2); }

    private long matchesPlayed(IArena arena) { return popularity.getLong("matches." + arena.getArenaName()); }

    private void savePopularity() {
        if (!popularityChanged) return;
        try {
            popularity.save(popularityFile);
            popularityChanged = false;
        } catch (IOException failure) {
            getLogger().warning("Could not save arena popularity: " + failure.getMessage());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void arenaState(GameStateChangeEvent event) {
        IArena arena = event.getArena();
        if (event.getOldState() == GameState.starting && event.getNewState() == GameState.playing) {
            popularity.set("matches." + arena.getArenaName(), matchesPlayed(arena) + 1);
            popularityChanged = true;
        }
        if (event.getNewState() == GameState.playing || event.getNewState() == GameState.restarting) {
            for (Player player : arena.getPlayers()) removeBoost(player);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void joinArena(PlayerJoinArenaEvent event) {
        if (event.isSpectator() || !donor(event.getPlayer())) return;
        Player player = event.getPlayer();
        IArena arena = event.getArena();
        Bukkit.getScheduler().runTask(this, () -> {
            if (player.isOnline() && arena.isPlayer(player) && joinableState(arena) && donor(player)) giveBoost(player);
        });
    }

    private static boolean joinableState(IArena arena) {
        return arena.getStatus() == GameState.waiting || arena.getStatus() == GameState.starting;
    }

    private static boolean donor(Player player) {
        for (String rank : DONOR_RANKS) if (player.hasPermission("apex.donor." + rank)) return true;
        return false;
    }

    private void giveBoost(Player player) {
        int preferred = Math.max(0, Math.min(8, getConfig().getInt("boost-slot")));
        for (int offset = 0; offset < 9; offset++) {
            int slot = (preferred + offset) % 9;
            ItemStack current = player.getInventory().getItem(slot);
            if (current != null && current.getType() != Material.AIR) continue;
            player.getInventory().setItem(slot, item(Material.WATCH, BOOST_NAME, "§7ПКМ во время отсчёта"));
            return;
        }
    }

    private static boolean boost(ItemStack item) {
        return item != null && item.getType() == Material.WATCH && item.hasItemMeta()
                && BOOST_NAME.equals(item.getItemMeta().getDisplayName());
    }

    private static void removeBoost(Player player) {
        for (int slot = 0; slot < 9; slot++) if (boost(player.getInventory().getItem(slot))) player.getInventory().clear(slot);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void boostClick(PlayerInteractEvent event) {
        if (!boost(event.getItem()) || (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK)) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        IArena arena = api.getArenaUtil().getArenaByPlayer(player);
        if (arena == null || !arena.isPlayer(player) || !donor(player)) return;
        StartingTask task = arena.getStartingTask();
        int shortened = Math.max(1, getConfig().getInt("shortened-countdown"));
        if (arena.getStatus() != GameState.starting || task == null || arena.getPlayers().size() < minimum(arena)) {
            player.sendMessage("§7Часы сработают, когда начнётся отсчёт.");
        } else if (task.getCountdown() > shortened) {
            task.setCountdown(shortened);
            for (Player member : arena.getPlayers()) {
                removeBoost(member);
                member.sendMessage("§dBedWars §8· §f" + player.getName() + " сократил отсчёт до " + shortened + " сек.");
            }
        }
    }

    @EventHandler
    public void click(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Menu) || !(event.getWhoClicked() instanceof Player)) return;
        event.setCancelled(true);
        Player player = (Player) event.getWhoClicked();
        Menu menu = (Menu) event.getView().getTopInventory().getHolder();
        int slot = event.getRawSlot();
        Bukkit.getScheduler().runTask(this, () -> {
            if (!player.isOnline() || player.getOpenInventory().getTopInventory().getHolder() != menu) return;
            if (slot == 38) {
                Filter next = Filter.values()[(menu.filter.ordinal() + 1) % Filter.values().length];
                open(player, menu.scope, next, menu.sort, 0);
            } else if (slot == 42) {
                Sort next = Sort.values()[(menu.sort.ordinal() + 1) % Sort.values().length];
                open(player, menu.scope, menu.filter, next, 0);
            } else if ((slot == 36 && menu.page > 0) || (slot == 44 && menu.hasNext)) {
                open(player, menu.scope, menu.filter, menu.sort, menu.page + (slot == 44 ? 1 : -1));
            } else if (slot == 40) {
                IArena arena = api.getArenaUtil().getArenas().stream()
                        .filter(a -> inScope(a, menu.scope) && menu.filter.includes(a.getStatus()) && joinable(a))
                        .max(Comparator.comparingInt(a -> a.getPlayers().size())).orElse(null);
                join(player, arena);
            } else if (menu.entries.containsKey(slot)) {
                openArena(player, menu, menu.entries.get(slot));
            }
        });
    }

    private void openArena(Player player, Menu menu, ArenaEntry entry) {
        IArena arena = entry.arena;
        if (!api.getArenaUtil().getArenas().contains(arena) || !inScope(arena, menu.scope)
                || entry.action != actionFor(arena)) {
            player.sendMessage("§7Состояние арены изменилось. Список обновлён.");
            open(player, menu.scope, menu.filter, menu.sort, menu.page);
            return;
        }

        if (entry.action != ArenaAction.SPECTATE) {
            join(player, arena);
            return;
        }

        if (api.getArenaUtil().getArenaByPlayer(player) != null || api.isInSetupSession(player.getUniqueId())) return;
        ReJoin pending = ReJoin.getPlayer(player);
        if (pending != null && pending.canReJoin()) {
            player.sendMessage("§7У тебя идёт свой матч. Введи §f/rejoin§7, чтобы вернуться.");
            return;
        }
        if (!arena.addSpectator(player, false, null)) {
            player.sendMessage("§7Сейчас нельзя начать просмотр этого матча.");
        }
    }

    private void join(Player player, IArena arena) {
        if (api.getArenaUtil().getArenaByPlayer(player) != null) return;
        if (arena == null || !api.getArenaUtil().getArenas().contains(arena) || !joinable(arena)) {
            player.sendMessage("§7Сейчас на эту арену нельзя войти.");
            return;
        }
        player.closeInventory();
        player.performCommand("bw join " + arena.getArenaName());
    }

    @EventHandler
    public void drag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Menu) event.setCancelled(true);
    }

    static ItemStack item(Material material, String name, String... lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(Arrays.asList(lore));
        item.setItemMeta(meta);
        return item;
    }
}
