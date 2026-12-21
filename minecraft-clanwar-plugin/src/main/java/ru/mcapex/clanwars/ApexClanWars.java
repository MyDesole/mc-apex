package ru.mcapex.clanwars;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import net.minecraft.server.v1_8_R3.ChatComponentText;
import net.minecraft.server.v1_8_R3.PacketPlayOutChat;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

public class ApexClanWars extends JavaPlugin implements Listener {
    private static final String KITS_TITLE = "§8КВ: выбор дуэлей";

    private Api api;
    private ReportOutbox outbox;
    private Bw bw;
    private WarAdminMenus adminMenus;
    private final Set<Integer> admissionEdits = new HashSet<>();
    private final Set<UUID> readyChecks = new HashSet<>();
    private long admissionRevision;
    private final Map<Integer, War> wars = new HashMap<Integer, War>();
    private final Map<UUID, War> byController = new HashMap<UUID, War>();
    private static final int MAX_WINS = 10;
    private static final long RETURN_WINDOW_MS = 90_000;
    private War bwWar;

    /** Один клан в войне. */
    static final class Side {
        String name = "", tag = "", leader = "";
        final Set<String> members = new HashSet<String>();      // ники в нижнем регистре
        final Set<String> eligible = new HashSet<>();
        final Set<String> guests = new HashSet<>();
        final Set<UUID> controllers = new HashSet<>();
        final Set<UUID> enrolled = new LinkedHashSet<>();
        final Map<UUID, String> roster = new LinkedHashMap<>();
        boolean agreed;

        String label() {
            return tag.isEmpty() ? name : "[" + tag + "] " + name;
        }
    }

    enum Phase { GATHER, SETUP, CONFIRM, RUNNING, DONE }

    static final class War {
        int id;
        final Side a = new Side();     // вызвавший клан
        final Side b = new Side();     // принявший клан
        Phase phase = Phase.GATHER;
        String mode;                   // duels | bedwars
        final List<String> kits = new ArrayList<String>();
        int rounds = 1;
        int target = 3;
        String requestedMap, arena, finish = "target";
        long schedule, readyAt, roundDeadline;
        boolean roundQueued, roundLive, announced;
        final Set<UUID> watchers = new HashSet<>();
        int scoreA, scoreB;
        final JsonArray games = new JsonArray();
        // ход дуэлей
        final List<String> queue = new ArrayList<String>();
        Duels.Game current;
        String currentKit;
        UUID curA, curB;
        long nextAt;
        int stuck, gameNo;
        BukkitRunnable task;
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        api = new Api(getConfig().getString("api.url", "https://mc-apex.ru"), getConfig().getString("api.server-key", ""));
        outbox = new ReportOutbox(this, api);
        Bukkit.getPluginManager().registerEvents(this, this);
        if (Bukkit.getPluginManager().getPlugin("BedWars1058") != null) {
            bw = new Bw(this);
            Bukkit.getPluginManager().registerEvents(bw, this);
            if (Bukkit.getPluginManager().isPluginEnabled("ProtocolLib")) BwDeathScreen.install(this, bw);
        } else {
            getLogger().warning("BedWars1058 не найден: КВ на BedWars недоступны.");
        }
        adminMenus = new WarAdminMenus(this, api, bw);
        Bukkit.getPluginManager().registerEvents(adminMenus, this);
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            for (War war : new ArrayList<>(wars.values())) {
                if ("bedwars".equals(war.mode)) tickSeries(war);
            }
        }, 20L, 20L);
        Bukkit.getScheduler().runTaskTimer(this, outbox::flush, 20L, 600L);
        getLogger().info("ApexClanWars включён");
    }

    @Override public void onDisable() {
        if (bw != null) {
            bw.abortStart();
            bw.release();
            bw.restoreTeamNames();
        }
    }

    static String c(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    // ---------------------------------------------------------------- команда /cw

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (cmd.getName().equalsIgnoreCase("cwmap")) {
            manageMap(sender, args);
            return true;
        }
        if (cmd.getName().equalsIgnoreCase("cwadmin")) {
            manageAdmissions(sender, args);
            return true;
        }
        if (!(sender instanceof Player)) {
            sender.sendMessage("Только для игрока.");
            return true;
        }
        Player p = (Player) sender;
        if (cmd.getName().equalsIgnoreCase("bwpos")) {
            savePoint(p, args);
            return true;
        }
        String sub = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "";
        War w = byController.get(p.getUniqueId());

        Side side = w == null ? null : sideOf(w, p);
        if (w != null && (side == null || !side.members.contains(p.getName().toLowerCase(Locale.ROOT)))
                && Arrays.asList("rules", "duels", "agree", "cancel").contains(sub)) {
            p.sendMessage("§7Гостевой допуск даёт доступ к составу BedWars.");
            return true;
        }
        if (sub.equals("watch")) {
            watch(p, args.length > 1 ? args[1] : null);
        } else if (sub.equals("unwatch")) {
            stopWatching(p);
        } else if (sub.equals("rules")) {
            rules(w, p, args);
        } else if (sub.equals("unready")) {
            if (w != null && w.phase == Phase.GATHER) {
                if (side != null) side.enrolled.remove(p.getUniqueId());
                w.readyAt = 0;
                p.sendMessage("§7Вы вышли из состава на старт КВ.");
            }
        } else if (sub.equals("ready")) {
            if (w == null) p.sendMessage("§7Откройте нужную войну командой §f/cw§7.");
            else open(p, String.valueOf(w.id), true);
        } else if (sub.equals("duels")) {
            if (w == null || w.phase != Phase.GATHER) p.sendMessage("§7Сначала откройте принятую КВ командой §f/cw§7.");
            else if (!w.a.enrolled.isEmpty() || !w.b.enrolled.isEmpty()) p.sendMessage("§7Для этой войны уже собирают состав BedWars.");
            else {
                w.mode = "duels";
                w.phase = Phase.SETUP;
                openKits(p);
            }
        } else if (sub.equals("agree")) {
            if (w == null || w.phase != Phase.CONFIRM) p.sendMessage("§cНечего подтверждать.");
            else agree(w, p);
        } else if (sub.equals("cancel")) {
            if (w == null) p.sendMessage("§cУ вас нет открытой войны.");
            else if ("bedwars".equals(w.mode)) p.sendMessage("§7Выйти из готового состава: §f/cw unready§7.");
            else cancel(w, p.getName() + " отменил КВ");
        } else if (sub.equals("pick") && args.length > 1) {
            if (args[1].matches("[1-9][0-9]{0,8}")) open(p, args[1]);
        } else if (sub.matches("[1-9][0-9]{0,8}")) {
            open(p, sub);
        } else {
            open(p, null);
        }
        return true;
    }

    /** Помощник настройки арен BedWars: /bwpos метка - пишет текущую точку в points.txt рядом с плагином. */
    private void savePoint(Player p, String[] args) {
        if (!p.isOp()) {
            p.sendMessage("§cТолько для операторов.");
            return;
        }
        if (args.length < 1) {
            p.sendMessage("§7/bwpos <метка>, например: /bwpos red-iron, /bwpos red-shop, /bwpos diamond1");
            return;
        }
        org.bukkit.Location l = p.getLocation();
        String line = String.format(Locale.ROOT, "%s | world=%s | %.1f,%.1f,%.1f,%.1f,%.1f%n", args[0], l.getWorld().getName(),
                l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch());
        try {
            java.io.File f = new java.io.File(getDataFolder(), "points.txt");
            getDataFolder().mkdirs();
            java.nio.file.Files.write(f.toPath(), line.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
            p.sendMessage("§aСохранено: §f" + line.trim());
        } catch (java.io.IOException e) {
            p.sendMessage("§cНе удалось записать: " + e.getMessage());
        }
    }

    private void open(Player p, String id) {
        open(p, id, false);
    }

    private void open(final Player p, String id, boolean ready) {
        UUID playerId = p.getUniqueId();
        if (ready && !readyChecks.add(playerId)) return;
        long revision = admissionRevision;
        Bukkit.getScheduler().runTaskAsynchronously(this, new Runnable() {
            public void run() {
                try {
                    JsonObject r = api.get("/clan-wars?player=" + java.net.URLEncoder.encode(p.getName(), "UTF-8") + (id == null ? "" : "&war=" + id));
                    final JsonArray arr = r.getAsJsonArray("wars");
                    Bukkit.getScheduler().runTask(ApexClanWars.this, new Runnable() {
                        public void run() {
                            readyChecks.remove(playerId);
                            if (!p.isOnline()) return;
                            if (!ready) {
                                onWars(p, arr);
                            } else if (revision != admissionRevision) {
                                p.sendMessage("§7Допуски обновились. Повторите /cw ready.");
                            } else if (arr.size() == 1) {
                                join(p, arr.get(0).getAsJsonObject(), true);
                            } else {
                                p.sendMessage("§7Для этой КВ у вас нет действующего допуска.");
                            }
                        }
                    });
                } catch (Exception e) {
                    Bukkit.getScheduler().runTask(ApexClanWars.this, () -> readyChecks.remove(playerId));
                    msg(playerId, "&cНе удалось получить войны: " + e.getMessage());
                }
            }
        });
    }

    private void onWars(Player p, JsonArray arr) {
        if (arr.size() == 0) {
            if (bwWar != null && bwWar.announced) watch(p, null);
            else p.sendMessage("§7Доступных клановых войн пока нет.");

            return;
        }
        if (arr.size() == 1) {
            join(p, arr.get(0).getAsJsonObject());
            return;
        }
        WarMenu menu = new WarMenu(4, "§8APEX  /  Клановые войны");
        int[] slots = {10, 11, 12, 13, 14, 15, 16, 20, 21, 22};
        for (int position = 0; position < arr.size() && position < slots.length; position++) {
            JsonObject war = arr.get(position).getAsJsonObject();
            String number = war.get("id").getAsString();
            menu.link(p, slots[position], Material.IRON_SWORD, "§dКВ §f#" + number, "cw " + number,
                    "§c" + war.getAsJsonObject("challenger").get("name").getAsString(),
                    "§9" + war.getAsJsonObject("opponent").get("name").getAsString(), "§7Открыть состав");
        }
        if (bwWar != null && bwWar.announced) {
            menu.link(p, 31, Material.EYE_OF_ENDER, "§dСмотреть активную КВ", "cw watch");
        }
        menu.open(p);
    }

    private void join(Player p, JsonObject o) {
        join(p, o, false);
    }

    private void join(Player p, JsonObject o, boolean ready) {
        int id = o.get("id").getAsInt();
        if (outbox.isPending(id)) {
            p.sendMessage("§7Серия уже завершена. Итог ожидает записи на сайте.");
            return;
        }
        War w = wars.get(id);
        if (w == null) {
            w = new War();
            w.id = id;
            w.target = Math.max(1, Math.min(MAX_WINS, getConfig().getInt("war.bedwars-wins", 3)));
            if (o.has("scheduled_at") && !o.get("scheduled_at").isJsonNull()) {
                w.schedule = java.time.OffsetDateTime.parse(o.get("scheduled_at").getAsString()).toInstant().toEpochMilli();
            }
            fill(w.a, o.getAsJsonObject("challenger"));
            fill(w.b, o.getAsJsonObject("opponent"));
            wars.put(id, w);
        } else if (w.phase == Phase.GATHER && !admissionEdits.contains(id)) {
            fill(w.a, o.getAsJsonObject("challenger"));
            fill(w.b, o.getAsJsonObject("opponent"));
        }
        Side mine = o.get("my_side").getAsString().equals("challenger") ? w.a : w.b;
        String nickname = p.getName().toLowerCase(Locale.ROOT);
        if (!mine.members.contains(nickname) && !mine.guests.contains(nickname)) {
            p.sendMessage("§7Для этой КВ у вас нет действующего допуска.");
            return;
        }
        Side other = mine == w.a ? w.b : w.a;
        other.controllers.remove(p.getUniqueId());
        other.enrolled.remove(p.getUniqueId());
        War previous = byController.get(p.getUniqueId());
        if (previous != null && previous != w) {
            if (previous.phase == Phase.RUNNING && bwFighter(p.getUniqueId())) {
                p.sendMessage("§cВы уже играете в другой серии.");
                return;
            }
            Side oldSide = sideOf(previous, p);
            if (oldSide != null) {
                oldSide.controllers.remove(p.getUniqueId());
                oldSide.enrolled.remove(p.getUniqueId());
                previous.readyAt = 0;
            }
        }
        mine.controllers.add(p.getUniqueId());
        byController.put(p.getUniqueId(), w);
        if (ready) {
            readySeries(w, p);
            return;
        }
        if (w.phase == Phase.RUNNING) {
            p.sendMessage(c(seriesScore(w)));
            return;
        }
        if (w.phase != Phase.GATHER) return;
        if (mine.eligible.contains(nickname) && !admissionEdits.contains(id)
                && bw != null && bw.available(p)) clearParty(p);
        openRoster(p, w, mine);
    }

    boolean clearParty(Player player) {
        org.bukkit.plugin.Plugin party = Bukkit.getPluginManager().getPlugin("ApexParty");
        if (party == null || !party.isEnabled()) return true;
        try {
            CwParty.disband(party, player.getUniqueId());
            return true;
        } catch (ReflectiveOperationException | RuntimeException error) {
            getLogger().log(java.util.logging.Level.WARNING, "Не удалось распустить группу перед КВ", error);
            player.sendMessage("§cНе удалось распустить группу. Выйдите из неё через /party leave.");
            return false;
        }
    }

    private void openRoster(Player p, War w, Side mine) {
        boolean allowed = mine.eligible.contains(p.getName().toLowerCase(Locale.ROOT));
        boolean ready = mine.enrolled.contains(p.getUniqueId());
        WarMenu menu = new WarMenu(5, "§8APEX  /  КВ #" + w.id);
        menu.button(4, Material.NETHER_STAR, "§d§lКлановая война", Arrays.asList(
                "§7BedWars · до §f" + w.target + " §7побед",
                "§7Карта · §f" + (w.requestedMap == null ? "автовыбор" : w.requestedMap)), null);
        teamCard(menu, 11, (short) 14, "§c", w.a, mine == w.a);
        teamCard(menu, 15, (short) 11, "§9", w.b, mine == w.b);
        if (allowed) {
            menu.link(p, 22, ready ? Material.REDSTONE : Material.EMERALD,
                    ready ? "§eСнять готовность" : "§a§lЯ готов",
                    ready ? "cw unready" : "cw ready", "§7Раунд стартует после сбора обеих сторон.");
        } else {
            menu.button(22, Material.BARRIER, "§cТребуется допуск", Arrays.asList(
                    "§7Нужен тир-тест и 7 полных дней в клане.",
                    "§7Для исключения обратитесь в поддержку."), null);
        }
        menu.link(p, 30, Material.COMPASS, "§dВыбрать КВ", "cw");
        if (mine.members.contains(p.getName().toLowerCase(Locale.ROOT))) {
            menu.link(p, 32, Material.IRON_SWORD, "§fУсловия дуэлей", "cw duels");
            if (allowed) {
                menu.button(31, Material.REDSTONE_COMPARATOR, "§dНастроить BedWars", Arrays.asList(
                        "§7Выбрать карту и число побед"), () -> openRules(p, w, mine));
            }
        }
        menu.link(p, 40, Material.PAPER, "§fОбновить состав", "cw " + w.id);
        menu.open(p);
    }

    private void openRules(Player p, War w, Side mine) {
        if (byController.get(p.getUniqueId()) != w || w.phase != Phase.GATHER) return;
        WarMenu menu = new WarMenu(4, "§8APEX  /  Условия BedWars");
        menu.button(4, Material.NETHER_STAR, "§dДо " + w.target + " побед",
                Arrays.asList(w.requestedMap == null ? "§7Карта выбирается автоматически" : "§7Карта §f" + w.requestedMap), null);
        for (int target = 1; target <= MAX_WINS; target++) {
            int wins = target;
            int slot = target <= 7 ? 9 + target : 11 + target;
            menu.button(slot, target == w.target ? Material.EMERALD : Material.PAPER, "§fПобед · §d" + target,
                    null, () -> {
                        rules(w, p, new String[]{"rules", String.valueOf(wins), w.requestedMap == null ? "auto" : w.requestedMap});
                        openRules(p, w, mine);
                    });
        }
        menu.button(26, Material.COMPASS, "§dСменить карту", Arrays.asList("§7Следующая одобренная карта"), () -> {
            List<String> maps = getConfig().getStringList("war.approved-maps");
            int next = w.requestedMap == null ? 0 : maps.indexOf(w.requestedMap) + 1;
            rules(w, p, new String[]{"rules", String.valueOf(w.target), next < maps.size() ? maps.get(next) : "auto"});
            openRules(p, w, mine);
        });
        menu.button(31, Material.ARROW, "§7К составу", null, () -> openRoster(p, w, mine));
        menu.open(p);
    }

    private void teamCard(WarMenu menu, int slot, short color, String format, Side team, boolean own) {
        List<String> lore = new ArrayList<>();
        lore.add("§7Готовы §f" + team.enrolled.size() + (own ? " §7· ваша сторона" : ""));
        for (UUID id : team.enrolled) {
            Player player = Bukkit.getPlayer(id);
            if (player != null && lore.size() < 12) {
                lore.add("§f" + player.getName() + (team.guests.contains(player.getName().toLowerCase(Locale.ROOT)) ? " §7· гость" : ""));
            }
        }
        if (team.enrolled.size() > 11) lore.add("§7И ещё " + (team.enrolled.size() - 11));
        menu.button(slot, new ItemStack(Material.WOOL, 1, color), format + team.label(), lore, null);
    }

    private void fill(Side s, JsonObject o) {
        s.name = o.get("name").getAsString();
        s.tag = o.has("tag") && !o.get("tag").isJsonNull() ? o.get("tag").getAsString() : "";
        s.leader = o.has("leader") && !o.get("leader").isJsonNull() ? o.get("leader").getAsString() : "";
        s.members.clear();
        s.eligible.clear();
        s.guests.clear();
        for (JsonElement m : o.getAsJsonArray("members")) s.members.add(m.getAsString().toLowerCase(Locale.ROOT));
        if (o.has("eligible_members")) for (JsonElement m : o.getAsJsonArray("eligible_members")) {
            s.eligible.add(m.getAsString().toLowerCase(Locale.ROOT));
        }
        if (o.has("guests")) for (JsonElement guest : o.getAsJsonArray("guests")) {
            s.guests.add(guest.getAsString().toLowerCase(Locale.ROOT));
        }
        s.enrolled.removeIf(id -> {
            Player player = Bukkit.getPlayer(id);
            return player == null || !s.eligible.contains(player.getName().toLowerCase(Locale.ROOT));
        });
    }

    private Side sideOf(War w, Player p) {
        return w.a.controllers.contains(p.getUniqueId()) ? w.a : (w.b.controllers.contains(p.getUniqueId()) ? w.b : null);
    }

    private final Map<UUID, List<String>> pickedKits = new HashMap<UUID, List<String>>();
    private final Map<UUID, Integer> pickedRounds = new HashMap<UUID, Integer>();

    private void openKits(Player p) {
        List<String> picked = pickedKits.get(p.getUniqueId());
        if (picked == null) {
            picked = new ArrayList<String>();
            pickedKits.put(p.getUniqueId(), picked);
        }
        int rounds = pickedRounds.containsKey(p.getUniqueId()) ? pickedRounds.get(p.getUniqueId()) : 1;
        Inventory inv = Bukkit.createInventory(null, 54, KITS_TITLE);
        List<Duels.KitInfo> kits = Duels.kits(getConfig().getStringList("war.allowed-kits"));
        for (int i = 0; i < kits.size() && i < 36; i++) {
            Duels.KitInfo k = kits.get(i);
            int idx = picked.indexOf(k.name);
            ItemStack it = item(k.icon, c(k.display), Arrays.asList(idx >= 0 ? "§aВыбрано, номер " + (idx + 1) : "§7Нажмите, чтобы добавить"));
            if (idx >= 0) it.setAmount(idx + 1);
            inv.setItem(i, it);
        }
        inv.setItem(45, item(Material.REDSTONE_BLOCK, "§cМеньше раундов", null));
        inv.setItem(46, item(Material.PAPER, "§fРаундов на режим: §e" + rounds, Arrays.asList("§7Всего боёв: §f" + picked.size() * rounds)));
        inv.setItem(47, item(Material.EMERALD_BLOCK, "§aБольше раундов", null));
        inv.setItem(49, item(Material.DIAMOND, "§aПредложить условия", picked.isEmpty() ? Arrays.asList("§cВыберите хотя бы один режим") : null));
        p.openInventory(inv);
    }

    @EventHandler
    public void onMenuDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof WarMenu) event.setCancelled(true);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getInventory().getHolder() instanceof WarMenu) {
            e.setCancelled(true);
            WarMenu menu = (WarMenu) e.getInventory().getHolder();
            int slot = e.getRawSlot();
            if (slot >= 0 && slot < e.getInventory().getSize()) {
                Bukkit.getScheduler().runTask(this, () -> {
                    if (e.getWhoClicked().getOpenInventory().getTopInventory().getHolder() == menu) menu.click(slot);
                });
            }
            return;
        }
        String title = e.getInventory().getTitle();
        if (title == null || !(e.getWhoClicked() instanceof Player)) return;
        if (!title.equals(KITS_TITLE)) return;
        e.setCancelled(true);
        Player p = (Player) e.getWhoClicked();
        War w = byController.get(p.getUniqueId());
        if (w == null || w.phase != Phase.SETUP || e.getRawSlot() < 0 || e.getRawSlot() >= 54) return;
        int slot = e.getRawSlot();
        List<String> picked = pickedKits.get(p.getUniqueId());
        int rounds = pickedRounds.containsKey(p.getUniqueId()) ? pickedRounds.get(p.getUniqueId()) : 1;
        List<Duels.KitInfo> kits = Duels.kits(getConfig().getStringList("war.allowed-kits"));
        int max = Math.max(1, getConfig().getInt("war.max-rounds", 7));
        if (slot < 36 && slot < kits.size()) {
            String n = kits.get(slot).name;
            if (!picked.remove(n)) picked.add(n);
        } else if (slot == 45) {
            pickedRounds.put(p.getUniqueId(), Math.max(1, rounds - 1));
        } else if (slot == 47) {
            pickedRounds.put(p.getUniqueId(), Math.min(max, rounds + 1));
        } else if (slot == 49 && !picked.isEmpty()) {
            w.kits.clear();
            w.kits.addAll(picked);
            w.rounds = rounds;
            p.closeInventory();
            propose(w);
            return;
        }
        openKits(p);
    }

    // ---------------------------------------------------------------- согласование

    private void propose(War w) {
        w.phase = Phase.CONFIRM;
        w.a.agreed = false;
        w.b.agreed = false;
        String what = "дуэли: " + w.kits + ", раундов на режим: " + w.rounds;
        tellWar(w, "&6Условия КВ: &f" + what);
        TextComponent t = new TextComponent(c("&a&l[ПРИНЯТЬ УСЛОВИЯ]"));
        t.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/cw agree"));
        TextComponent no = new TextComponent(c(" &c[ОТМЕНА]"));
        no.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/cw cancel"));
        t.addExtra(no);
        for (Side s : new Side[]{w.a, w.b}) {
            for (UUID u : s.controllers) {
                Player p = Bukkit.getPlayer(u);
                if (p != null) p.spigot().sendMessage(t);
            }
        }
    }

    private void agree(War w, Player p) {
        Side s = sideOf(w, p);
        if (s == null) return;
        s.agreed = true;
        tellWar(w, "&a" + s.label() + " принял условия.");
        if (w.a.agreed && w.b.agreed) begin(w);
    }

    // ---------------------------------------------------------------- старт

    private List<Player> online(Side s) {
        List<Player> out = new ArrayList<Player>();
        for (Player p : Bukkit.getOnlinePlayers()) if (s.members.contains(p.getName().toLowerCase(Locale.ROOT))) out.add(p);
        return out;
    }

    private void begin(final War w) {
        List<Player> pa = online(w.a), pb = online(w.b);
        if (pa.isEmpty() || pb.isEmpty()) {
            tellWar(w, "&cНа сервере нет игроков одного из кланов. Соберите бойцов и подтвердите условия снова.");
            w.a.agreed = false;
            w.b.agreed = false;
            return;
        }
        w.phase = Phase.RUNNING;
        for (String k : w.kits) for (int i = 0; i < w.rounds; i++) w.queue.add(k);
        tellWar(w, "&6Дуэли: " + w.queue.size() + " боёв. Бойцы: " + w.a.label() + " (" + pa.size() + ") против " + w.b.label() + " (" + pb.size() + ").");
        w.nextAt = System.currentTimeMillis() + 3000;
        w.task = new BukkitRunnable() {
            public void run() {
                tick(w);
            }
        };
        w.task.runTaskTimer(this, 20L, 20L);
    }


    private void tick(War w) {
        if (w.current != null) {
            w.current.poll();
            if (w.current.isFinished()) {
                finishGame(w, w.current.winner());
                w.current = null;
                w.nextAt = System.currentTimeMillis() + getConfig().getInt("war.between-games-seconds", 6) * 1000L;
            }
            return;
        }
        if (w.queue.isEmpty()) {
            report(w, "duels");
            return;
        }
        if (System.currentTimeMillis() < w.nextAt) return;
        List<Player> pa = online(w.a), pb = online(w.b);
        if (pa.isEmpty() || pb.isEmpty()) {
            tellWar(w, "&cОдин из кланов остался без бойцов. Война прервана, зачтены сыгранные бои.");
            report(w, "duels");
            return;
        }
        Player fa = pa.get(w.gameNo % pa.size()), fb = pb.get(w.gameNo % pb.size());
        if (Duels.busy(fa) || Duels.busy(fb)) {
            w.nextAt = System.currentTimeMillis() + 3000;
            if (++w.stuck > 40) {
                tellWar(w, "&cБойцы заняты другим матчем. Война прервана.");
                report(w, "duels");
            }
            return;
        }
        w.stuck = 0;
        String kit = w.queue.remove(0);
        try {
            w.current = Duels.start(kit, fa, fb);
            w.currentKit = kit;
            w.curA = fa.getUniqueId();
            w.curB = fb.getUniqueId();
            tellWar(w, "&7Бой " + (w.gameNo + 1) + ": &f" + fa.getName() + " &7против &f" + fb.getName() + " &7(" + kit + ")");
            w.gameNo++;
        } catch (RuntimeException ex) {
            tellWar(w, "&c" + ex.getMessage());
            report(w, "duels");
        }
    }

    private void finishGame(War w, UUID winner) {
        StatsReportBridge.duelRound(this,w,winner);
        JsonObject g = new JsonObject();
        g.addProperty("name", w.currentKit);
        if (winner == null) {
            g.addProperty("winner", "none");
        } else if (winner.equals(w.curA)) {
            w.scoreA++;
            g.addProperty("winner", "challenger");
        } else {
            w.scoreB++;
            g.addProperty("winner", "opponent");
        }
        w.games.add(g);
        tellWar(w, "&7Счёт: &f" + w.a.label() + " " + w.scoreA + " : " + w.scoreB + " " + w.b.label());
    }

    // BedWars series. Every ready player explicitly enrolls themself.
    private void manageAdmissions(CommandSender sender, String[] args) {
        if (!sender.hasPermission("apexclanwars.admissions")) {
            sender.sendMessage("§cНет доступа к управлению составами КВ.");
            return;
        }
        if (sender instanceof Player) {
            if (args.length == 0) {
                adminMenus.wars((Player) sender);
                return;
            }
            if (args.length == 2 && args[0].equalsIgnoreCase("list") && args[1].matches("[1-9][0-9]{0,8}")) {
                adminMenus.war((Player) sender, Integer.parseInt(args[1]));
                return;
            }
        }
        String action = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (!Arrays.asList("allow", "revoke", "list").contains(action)
                || args.length != ("allow".equals(action) ? 4 : "revoke".equals(action) ? 3 : 2)
                || !args[1].matches("[1-9][0-9]{0,8}")
                || (args.length > 2 && !args[2].matches("[A-Za-z0-9_]{3,16}"))
                || (args.length == 4 && !args[3].equalsIgnoreCase("red") && !args[3].equalsIgnoreCase("blue"))) {
            sender.sendMessage("§d/cwadmin allow <КВ> <ник> <red|blue>");
            sender.sendMessage("§d/cwadmin revoke <КВ> <ник> §8· §d/cwadmin list <КВ>");
            return;
        }
        String target = args.length > 2 ? args[2] : null;
        String side = args.length == 4 ? args[3].toLowerCase(Locale.ROOT) : null;
        admissions(sender, Integer.parseInt(args[1]), action, target, side, entries -> {
            if (!"list".equals(action)) return;
            sender.sendMessage("§d§lДопуски КВ #" + args[1] + " §8· §f" + entries.size());
            for (JsonElement entry : entries) {
                JsonObject row = entry.getAsJsonObject();
                sender.sendMessage("§f" + row.get("player").getAsString() + " §8· §7" + row.get("team").getAsString()
                        + " §8· §7выдал " + row.get("actor").getAsString());
            }
        }, error -> sender.sendMessage("§c" + error));
    }

    boolean canEditAdmissions(int id) {
        War current = wars.get(id);
        return (current == null || current.phase == Phase.GATHER) && !admissionEdits.contains(id);
    }

    void admissions(CommandSender sender, int id, String action, String target, String assignedSide,
                    Consumer<JsonArray> onSuccess, Consumer<String> onError) {
        if (!sender.hasPermission("apexclanwars.admissions")) {
            onError.accept("Нет доступа к управлению составами КВ.");
            return;
        }
        boolean edit = !"list".equals(action);
        if (edit && (!canEditAdmissions(id) || !admissionEdits.add(id))) {
            onError.accept("Состав можно менять до начала серии.");
            return;
        }
        if (edit) admissionRevision++;
        JsonObject body = new JsonObject();
        body.addProperty("action", action);
        body.addProperty("actor", sender.getName());
        if (target != null) body.addProperty("player", target);
        if (assignedSide != null) body.addProperty("side", assignedSide);
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            try {
                JsonArray entries = api.post("/clan-wars/" + id + "/admissions", body).getAsJsonArray("admissions");
                Bukkit.getScheduler().runTask(this, () -> {
                    if (edit) {
                        War gathering = wars.get(id);
                        if (gathering != null && gathering.phase == Phase.GATHER) {
                            String nick = target.toLowerCase(Locale.ROOT);
                            Player player = Bukkit.getOnlinePlayers().stream()
                                    .filter(online -> online.getName().equalsIgnoreCase(target)).findFirst().orElse(null);
                            for (Side side : Arrays.asList(gathering.a, gathering.b)) {
                                side.eligible.remove(nick);
                                side.guests.remove(nick);
                                if (player != null) {
                                    side.enrolled.remove(player.getUniqueId());
                                    if (!side.members.contains(nick)) side.controllers.remove(player.getUniqueId());
                                }
                            }
                            gathering.readyAt = 0;
                        }
                        admissionEdits.remove(id);
                        sender.sendMessage("§aДопуск обновлён §8· §f" + target + " §8/ §7КВ #" + id);
                        if ("allow".equals(action)) {
                            Player invited = Bukkit.getPlayerExact(target);
                            if (invited != null) invited.spigot().sendMessage(link("§d[ОТКРЫТЬ КВ #" + id + "]",
                                    "/cw " + id, "У вас есть допуск. Откройте состав и отметьте готовность."));
                        }
                    }
                    onSuccess.accept(entries);
                });
            } catch (Exception error) {
                Bukkit.getScheduler().runTask(this, () -> {
                    if (edit) admissionEdits.remove(id);
                    onError.accept(error.getMessage());
                });
            }
        });
    }

    private void manageMap(CommandSender sender, String[] args) {
        if (!sender.hasPermission("apexclanwars.maps")) {
            sender.sendMessage("§cНет доступа к управлению картами КВ.");
            return;
        }
        if (sender instanceof Player && (args.length == 0 || args.length == 1 && args[0].equalsIgnoreCase("list"))) {
            adminMenus.maps((Player) sender, 0, args.length == 1);
            return;
        }
        List<String> maps = getConfig().getStringList("war.approved-maps");
        if (args.length == 1 && args[0].equalsIgnoreCase("list")) {
            sender.sendMessage("§dКарты КВ: §f" + (maps.isEmpty() ? "пока нет" : String.join(", ", maps)));
            return;
        }
        if (args.length != 2 || !(args[0].equalsIgnoreCase("allow") || args[0].equalsIgnoreCase("deny"))) {
            sender.sendMessage("§7/cwmap allow <арена> · /cwmap deny <арена> · /cwmap list");
            return;
        }
        changeMap(sender, args[1], args[0].equalsIgnoreCase("allow"));
    }

    boolean mapInUse(String name) {
        return bwWar != null && name.equalsIgnoreCase(bwWar.arena);
    }

    void changeMap(CommandSender sender, String name, boolean allowed) {
        if (!sender.hasPermission("apexclanwars.maps")) {
            sender.sendMessage("§cНет доступа к управлению картами КВ.");
            return;
        }
        List<String> maps = getConfig().getStringList("war.approved-maps");
        if (allowed) {
            String error = bw == null ? "BedWars не загружен." : bw.validate(name);
            if (error != null) {
                sender.sendMessage("§c" + error);
                return;
            }
            maps.removeIf(name::equalsIgnoreCase);
            maps.add(bw.arena(name).getArenaName());
        } else {
            if (mapInUse(name)) {
                sender.sendMessage("§cДождитесь окончания серии на этой карте.");
                return;
            }
            maps.removeIf(name::equalsIgnoreCase);
        }
        getConfig().set("war.approved-maps", maps);
        saveConfig();
        sender.sendMessage("§aСписок карт КВ обновлён.");
    }

    private void rules(War w, Player p, String[] args) {
        Side side = w == null ? null : sideOf(w, p);
        if (side == null || w.phase != Phase.GATHER) {
            p.sendMessage("§7Откройте КВ через §f/cw§7. После старта условия зафиксированы.");
            return;
        }
        if (!side.eligible.contains(p.getName().toLowerCase(Locale.ROOT))) {
            p.sendMessage("§cВаш аккаунт пока не допущен к участию в КВ на сайте.");
            return;
        }
        if (args.length < 2 || args.length > 3 || !args[1].matches("[1-9]|10")) {
            p.sendMessage("§7/cw rules <победы от 1 до " + MAX_WINS + "> [арена]");
            return;
        }
        String map = args.length == 3 && !args[2].equalsIgnoreCase("auto") ? args[2] : null;
        if (map != null && getConfig().getStringList("war.approved-maps").stream().noneMatch(map::equalsIgnoreCase)) {
            p.sendMessage("§cАдминистратор ещё не подтвердил эту арену.");
            return;
        }
        int target = Integer.parseInt(args[1]);
        if ("bedwars".equals(w.mode) && target == w.target && java.util.Objects.equals(map, w.requestedMap)) {
            p.sendMessage("§7Эти условия уже выбраны.");
            return;
        }
        w.mode = "bedwars";
        w.target = target;
        w.requestedMap = map;
        w.a.enrolled.clear();
        w.b.enrolled.clear();
        w.readyAt = 0;
        tellWar(w, "&dКВ до " + w.target + " побед &7· &f" +
                (map == null ? "свободная одобренная карта" : map) + " &7· подтвердите готовность заново");
        invite(w);
    }

    private void readySeries(War w, Player p) {
        Side side = sideOf(w, p);
        if (admissionEdits.contains(w.id)) {
            p.sendMessage("§7Администратор обновляет состав. Повторите через секунду.");
            return;
        }
        if (w.phase != Phase.GATHER || side == null) {
            p.sendMessage("§7Состав этой серии уже набран.");
            return;
        }
        if (!side.eligible.contains(p.getName().toLowerCase(Locale.ROOT))) {
            p.sendMessage("§cНа сайте пока нет допуска к КВ. Проверьте тир-тест и стаж в клане.");
            return;
        }
        if (bw == null || !bw.available(p)) {
            p.sendMessage("§cВыйдите из текущей игры перед записью на КВ.");
            return;
        }
        if (getConfig().getStringList("war.approved-maps").isEmpty()) {
            p.sendMessage("§cАдминистраторы ещё не подтвердили карты КВ.");
            return;
        }
        if (side.enrolled.size() >= 50) {
            p.sendMessage("§cСостав заполнен.");
            return;
        }
        if (!clearParty(p)) return;
        w.mode = "bedwars";
        boolean first = w.a.enrolled.isEmpty() && w.b.enrolled.isEmpty();
        if (side.enrolled.add(p.getUniqueId())) {
            w.readyAt = 0;
            tellWar(w, "&dКВ #" + w.id + " &7· готовы &f" + w.a.enrolled.size() + " : " + w.b.enrolled.size()
                    + " &7· " + p.getName());
            if (first) invite(w);
        }
    }

    private void invite(War w) {
        TextComponent button = link("§d[Открыть КВ #" + w.id + "]", "/cw " + w.id, "Посмотреть условия и отметить готовность");
        for (Player p : Bukkit.getOnlinePlayers()) {
            String nick = p.getName().toLowerCase(Locale.ROOT);
            if (w.a.members.contains(nick) || w.b.members.contains(nick)) p.spigot().sendMessage(button);
        }
    }

    private static TextComponent link(String text, String command, String tooltip) {
        TextComponent component = new TextComponent(text);
        component.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command));
        component.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new ComponentBuilder(tooltip).create()));
        return component;
    }

    private List<Player> readyPlayers(Set<UUID> ids) {
        List<Player> players = new ArrayList<>();
        for (UUID id : ids) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && bw.available(p)) players.add(p);
        }
        return players;
    }

    private void tickSeries(War w) {
        if (bw == null) return;
        long now = System.currentTimeMillis();
        if (w.phase == Phase.GATHER) {
            if (bwWar != null || now < w.schedule || admissionEdits.contains(w.id)) return;
            List<Player> red = readyPlayers(w.a.enrolled), blue = readyPlayers(w.b.enrolled);
            if (red.isEmpty() || red.size() != blue.size() || red.size() != w.a.enrolled.size()
                    || blue.size() != w.b.enrolled.size()) {
                w.readyAt = 0;
                return;
            }
            String map = bw.findMap(w.requestedMap, red.size());
            if (map == null) {
                if (w.readyAt != -1) tellWar(w, "&7Ждём свободную одобренную карту для " + red.size() + "×" + blue.size() + ".");
                w.readyAt = -1;
                return;
            }
            if (w.readyAt <= 0) {
                w.readyAt = now + 5_000;
                tellWar(w, "&dКВ начнётся через 5 секунд &7· &f" + red.size() + "×" + blue.size()
                        + " &7· до " + w.target + " побед");
                return;
            }
            if (now < w.readyAt) return;
            w.arena = map;
            for (Player p : red) w.a.roster.put(p.getUniqueId(), p.getName());
            for (Player p : blue) w.b.roster.put(p.getUniqueId(), p.getName());
            bwWar = w;
            w.phase = Phase.RUNNING;
            startRound(w, red, blue);
            return;
        }
        if (w.phase != Phase.RUNNING || bwWar != w) return;
        if (w.roundLive) {
            if (!bw.roundRunning()) {
                w.roundLive = false;
                bw.release();
                w.nextAt = now + 3_000;
                w.roundDeadline = w.nextAt + RETURN_WINDOW_MS;
                tellWar(w, "&7Раунд завершился без результата. Переиграем его.");
                return;
            }
            for (Player p : bw.viewers()) {
                ((CraftPlayer) p).getHandle().playerConnection.sendPacket(new PacketPlayOutChat(
                        new ChatComponentText(c(seriesScore(w))), (byte) 2));
            }
            return;
        }
        if (w.roundQueued) {
            if (w.a.roster.keySet().stream().allMatch(id -> bw.present(Bukkit.getPlayer(id)))
                && w.b.roster.keySet().stream().allMatch(id -> bw.present(Bukkit.getPlayer(id)))) return;
            bw.abortStart();
            interruptStart(w);
            return;
        }
        if (now < w.nextAt) return;
        List<Player> red = readyPlayers(w.a.roster.keySet()), blue = readyPlayers(w.b.roster.keySet());
        boolean aReady = red.size() == w.a.roster.size(), bReady = blue.size() == w.b.roster.size();
        if (aReady && bReady && bw.findMap(w.arena, red.size()) != null) {
            startRound(w, red, blue);
        } else if (now >= w.roundDeadline) {
            if (aReady != bReady) {
                if (aReady) w.scoreA = w.target;
                else w.scoreB = w.target;
                w.finish = "forfeit";
                completeSeries(w);
            } else {
                tellWar(w, "&cСерию не удалось продолжить. Результат не отправлен на сайт.");
                bw.release();
                bwWar = null;
                forget(w);
            }
        }
    }

    private void startRound(War w, List<Player> red, List<Player> blue) {
        w.roundQueued = true;
        try {
            if (!bw.start(w.arena, red, blue, w.a.tag, w.b.tag)) interruptStart(w);
        } catch (RuntimeException error) {
            bw.abortStart();
            interruptStart(w);
            getLogger().log(java.util.logging.Level.WARNING, "Не удалось запустить раунд КВ #" + w.id, error);
        }
    }

    private void interruptStart(War w) {
        w.roundQueued = false;
        if (!w.announced) {
            w.phase = Phase.GATHER;
            bwWar = null;
            w.a.enrolled.clear();
            w.b.enrolled.clear();
            w.a.roster.clear();
            w.b.roster.clear();
            w.readyAt = 0;
            tellWar(w, "&cСтарт не состоялся. Соберите состав и нажмите /cw ready ещё раз.");
        } else {
            w.nextAt = System.currentTimeMillis() + 2_000;
            tellWar(w, "&7Раунд ждёт возвращения полного состава.");
        }
    }

    /** Round identity for the BedWars replay recorder, queried on the main thread. */
    public String[] bedWarsReplayRound(String arena) {
        War active = bwWar;
        if (active == null || !active.roundLive || !arena.equalsIgnoreCase(active.arena)) return null;
        return new String[]{String.valueOf(active.id), String.valueOf(active.games.size() + 1), active.a.tag, active.b.tag};
    }

    boolean bwReserved(String arena) {
        return bwWar != null && arena.equalsIgnoreCase(bwWar.arena);
    }

    boolean bwFighter(UUID id) {
        return bwWar != null && (bwWar.a.roster.containsKey(id) || bwWar.b.roster.containsKey(id));
    }

    void bwWatching(Player player) {
        if (bwWar != null && player != null && !bwFighter(player.getUniqueId())) bwWar.watchers.add(player.getUniqueId());
    }

    void bwStarted() {
        War w = bwWar;
        if (w == null || !w.roundQueued) return;
        w.roundQueued = false;
        w.roundLive = true;
        w.announced = true;
        for (Player player : Bukkit.getOnlinePlayers()) announceRound(w, player, "Начался раунд");
        Bukkit.getScheduler().runTask(this, () -> {
            if (bwWar != w || !w.roundLive) return;
            for (UUID id : new HashSet<>(w.watchers)) {
                Player spectator = Bukkit.getPlayer(id);
                if (spectator != null) bw.spectate(spectator);
            }
        });
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        War active = bwWar;
        if (active == null || !active.announced) return;
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (player.isOnline() && bwWar == active) announceRound(active, player, "КВ уже идёт");
        }, 20L);
    }

    private void announceRound(War war, Player player, String title) {
        player.sendMessage("§8§m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
        player.sendMessage("§d§lAPEX §8/ §f" + title + " §8· §7BedWars §8· §7КВ #" + war.id);
        player.sendMessage("§c§l" + war.a.label() + " §f" + war.scoreA + " §8: §f" + war.scoreB + " §9§l" + war.b.label());
        player.sendMessage("§7" + (war.roundLive ? "Раунд " + (war.games.size() + 1) : "Перерыв между раундами")
                + " §8· §7до " + war.target + " побед §8· §f" + war.arena);
        if (bwFighter(player.getUniqueId())) {
            player.spigot().sendMessage(link("§d§l[ВЕРНУТЬСЯ В ИГРУ]", "/rejoin", "После отключения от матча"));
        } else {
            player.spigot().sendMessage(link("§d§l[СМОТРЕТЬ МАТЧ]", "/cw watch " + war.id, "Подключиться зрителем"));
        }
        player.sendMessage("§8§m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
    }

    private String seriesScore(War w) {
        return "&d&lКВ &f" + w.a.label() + " &d" + w.scoreA + " : " + w.scoreB + " &f" + w.b.label()
                + " &7· до " + w.target + " · раунд " + (w.games.size() + 1);
    }

    void bwFinished(String teamName) {
        StatsReportBridge.bedwarsRound(this,teamName);
        War w = bwWar;
        if (w == null || !w.roundLive) return;
        w.roundLive = false;
        bw.release();
        String winner = "none";
        if ("RED".equals(teamName)) {
            w.scoreA++;
            winner = "challenger";
        } else if ("BLUE".equals(teamName)) {
            w.scoreB++;
            winner = "opponent";
        }
        JsonObject game = new JsonObject();
        game.addProperty("name", w.arena);
        game.addProperty("winner", winner);
        w.games.add(game);
        if (Math.max(w.scoreA, w.scoreB) == w.target) {
            completeSeries(w);
        } else if (w.games.size() >= 100) {
            tellWar(w, "&cСерия остановлена после 100 раундов. Итог может внести администратор.");
            bwWar = null;
            forget(w);
        } else {
            tellWar(w, seriesScore(w));
            w.nextAt = System.currentTimeMillis() + Math.max(1, getConfig().getInt("war.between-games-seconds", 6)) * 1000L;
            w.roundDeadline = w.nextAt + RETURN_WINDOW_MS;
        }
    }

    private void completeSeries(War w) {
        bw.release();
        bwWar = null;
        Bukkit.broadcastMessage(c("&d&lИТОГ КВ &f" + w.a.label() + " &d" + w.scoreA + " : " + w.scoreB + " &f" + w.b.label()
                + ("forfeit".equals(w.finish) ? " &7· техническая победа" : "")));
        report(w, "bedwars");
    }

    private void watch(Player p, String id) {
        War w = bwWar;
        if (w == null || !w.announced || (id != null && !id.equals(String.valueOf(w.id)))) {
            p.sendMessage("§7Эта серия сейчас недоступна для просмотра.");
            return;
        }
        if (id == null) {
            WarMenu menu = new WarMenu(3, "§8APEX  /  Трансляция КВ");
            menu.link(p, 13, Material.EYE_OF_ENDER, "§d§lСмотреть КВ #" + w.id, "cw watch " + w.id,
                    "§c" + w.a.label() + " §f" + w.scoreA + " : " + w.scoreB + " §9" + w.b.label(),
                    w.roundLive ? "§7Идёт раунд " + (w.games.size() + 1) : "§7Перерыв между раундами");
            menu.open(p);
            return;
        }
        if (bwFighter(p.getUniqueId())) {
            p.sendMessage("§7Вы в составе серии. После отключения используйте §f/rejoin§7.");
            return;
        }
        if (w.roundLive && !bw.spectate(p)) {
            p.sendMessage("§7Выйдите из текущего режима, чтобы посмотреть КВ.");
            return;
        }
        w.watchers.add(p.getUniqueId());
        if (!w.roundLive) p.sendMessage("§7Подключим вас, когда начнётся следующий раунд.");
    }

    private void stopWatching(Player p) {
        if (bwWar == null || !bwWar.watchers.remove(p.getUniqueId())) return;
        bw.leaveSpectator(p);
    }

    private void report(final War w, String mode) {
        if (w.phase == Phase.DONE) return;
        w.phase = Phase.DONE;
        if (w.task != null) w.task.cancel();
        tellWar(w, "&6Итог КВ: &f" + w.a.label() + " " + w.scoreA + " : " + w.scoreB + " " + w.b.label());
        final JsonObject body = new JsonObject();
        body.addProperty("challenger_score", w.scoreA);
        body.addProperty("opponent_score", w.scoreB);
        body.addProperty("mode", mode);
        body.add("games", w.games);
        StatsReportBridge.enqueue(this, w, body);
        if ("bedwars".equals(mode)) {
            JsonObject roster = new JsonObject();
            roster.add("challenger", rosterNames(w.a));
            roster.add("opponent", rosterNames(w.b));
            body.add("roster", roster);
            body.addProperty("wins_to_finish", w.target);
            body.addProperty("finish", w.finish);
            outbox.enqueue(w.id, body);
            forget(w);
            outbox.flush();
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(this, new Runnable() {
            public void run() {
                try {
                    api.post("/clan-wars/" + w.id + "/result", body);
                    tellWar(w, "&aРезультат записан на сайте.");
                } catch (Exception e) {
                    tellWar(w, "&cНе удалось записать результат на сайте: " + e.getMessage());
                }
                Bukkit.getScheduler().runTask(ApexClanWars.this, new Runnable() {
                    public void run() {
                        forget(w);
                    }
                });
            }
        });
    }

    private static JsonArray rosterNames(Side side) {
        JsonArray names = new JsonArray();
        for (String nickname : side.roster.values()) names.add(new com.google.gson.JsonPrimitive(nickname));
        return names;
    }

    private void cancel(War w, String why) {
        if (w.phase == Phase.RUNNING && w.mode != null && w.mode.equals("bedwars")) {
            tellWar(w, "&cBedWars уже идёт, отмена невозможна.");
            return;
        }
        if (w.task != null) w.task.cancel();
        tellWar(w, "&c" + why);
        forget(w);
    }

    private void forget(War w) {
        wars.remove(w.id);
        byController.values().removeAll(Arrays.asList(w));
    }

    private void tellWar(final War w, final String text) {
        Bukkit.getScheduler().runTask(this, new Runnable() {
            public void run() {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    String n = p.getName().toLowerCase(Locale.ROOT);
                    if (w.a.members.contains(n) || w.b.members.contains(n)) p.sendMessage(c(text));
                }
            }
        });
    }

    private void msg(final UUID id, final String text) {
        Bukkit.getScheduler().runTask(this, new Runnable() {
            public void run() {
                Player p = Bukkit.getPlayer(id);
                if (p != null) p.sendMessage(c(text));
            }
        });
    }

    // ---------------------------------------------------------------- прочее

    /** Команда /leave у Alley не знает про BedWars: из арены выходим командой BedWars. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        String m = e.getMessage().toLowerCase(Locale.ROOT).trim();
        if (m.equals("/cw unwatch") && bwWar != null && bwWar.watchers.contains(e.getPlayer().getUniqueId())) {
            e.setCancelled(true);
            stopWatching(e.getPlayer());
            return;
        }
        if (bwWar != null && (m.equals("/bw leave") || m.equals("/bedwars leave") || m.equals("/leave")
                || m.equals("/l") || m.equals("/lobby") || m.equals("/hub"))) {
            bwWar.watchers.remove(e.getPlayer().getUniqueId());
        }
        if (bw != null && (m.equals("/leave") || m.equals("/l") || m.equals("/lobby") || m.equals("/hub")) && bw.inArena(e.getPlayer())) {
            e.setCancelled(true);
            e.getPlayer().performCommand("bw leave");
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        War w = byController.get(id);
        if (w != null && w.phase == Phase.GATHER) {
            Side side = sideOf(w, e.getPlayer());
            if (side != null) side.enrolled.remove(id);
            w.readyAt = 0;
        }
        byController.remove(id);
        if (bwWar != null) bwWar.watchers.remove(id);
        pickedKits.remove(id);
        pickedRounds.remove(id);
        readyChecks.remove(id);
    }

    private static ItemStack item(Material m, String name, List<String> lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.setDisplayName(name);
        if (lore != null) meta.setLore(lore);
        it.setItemMeta(meta);
        return it;
    }
}
