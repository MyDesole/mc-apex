package ru.mcapex.tiertests;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Color;
import org.bukkit.Effect;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Функции для донатеров и общие команды: /fly, /ping, /perks (меню), /tag, /joinmsg.
 *
 * Ранг определяется правами apex.donor.vip ... apex.donor.legend (их выдают группы LuckPerms,
 * по цепочке наследования). Выбор игрока хранится в plugins/ApexTierTests/donors.yml.
 */
final class Donors implements Listener, CommandExecutor {

    static final String[] RANK_NAME = {"", "VIP", "MVP", "MVP+", "APEX", "LEGEND"};
    static final String[] RANK_COLOR = {"§7", "§a", "§b", "§d", "§d", "§c"};
    private static final String[] RANK_NODE = {"", "vip", "mvp", "mvp_plus", "apex", "legend"};

    private static final class Opt {
        final String id;
        final String title;
        final int rank;
        final String text;
        final Material icon;
        final int data;

        Opt(String id, String title, int rank, String text, Material icon, int data) {
            this.id = id;
            this.title = title;
            this.rank = rank;
            this.text = text;
            this.icon = icon;
            this.data = data;
        }
    }

    // ---------------------------------------------------------------- каталог

    private static final List<Opt> JOIN = new ArrayList<Opt>();
    private static final List<Opt> FX = new ArrayList<Opt>();
    private static final List<Opt> TAGS = new ArrayList<Opt>();
    private static final List<Opt> CHAT = new ArrayList<Opt>();
    private static final List<Opt> TRAIL = new ArrayList<Opt>();

    static {
        JOIN.add(new Opt("v1", "Классика", 1, "§a[VIP] §f{p} §7зашёл на сервер", Material.PAPER, 0));
        JOIN.add(new Opt("v2", "Приземление", 1, "§a{p} §7приземлился в лобби", Material.FEATHER, 0));
        JOIN.add(new Opt("m1", "Встречайте", 2, "§b[MVP] §f{p} §bпоявился в лобби, встречайте!", Material.PAPER, 0));
        JOIN.add(new Opt("m2", "Дорогу", 2, "§bВ игру вступил §f{p}§b, дорогу!", Material.IRON_SWORD, 0));
        JOIN.add(new Opt("p1", "Впорхнул", 3, "§d✦ §f{p} §dвпорхнул на сервер §d✦", Material.NETHER_STAR, 0));
        JOIN.add(new Opt("p2", "Кровати под угрозой", 3, "§dВнимание! §f{p} §dготов ломать кровати!", Material.BED, 0));
        JOIN.add(new Opt("a1", "Игрок APEX", 4, "§d★ §fИгрок APEX §f{p} §fзашёл на сервер §d★", Material.GOLD_INGOT, 0));
        JOIN.add(new Opt("a2", "Навести порядок", 4, "§d{p} §fпришёл навести порядок на арене", Material.DIAMOND_SWORD, 0));
        JOIN.add(new Opt("l1", "Легенда объявилась", 5, "§c§l⚡ ЛЕГЕНДА §f§l{p} §c§lОБЪЯВИЛСЯ НА СЕРВЕРЕ ⚡", Material.DRAGON_EGG, 0));
        JOIN.add(new Opt("l2", "Покоритель", 5, "§5§k||§r §d§l{p} §fпокоряет §d§lAPEX §5§k||", Material.EXP_BOTTLE, 0));

        FX.add(new Opt("none", "Без эффекта", 1, "", Material.BARRIER, 0));
        FX.add(new Opt("sound", "Звон", 1, "", Material.NOTE_BLOCK, 0));
        FX.add(new Opt("hearts", "Сердечки", 2, "", Material.RED_ROSE, 0));
        FX.add(new Opt("flame", "Огненный круг", 3, "", Material.BLAZE_POWDER, 0));
        FX.add(new Opt("firework", "Фейерверк", 4, "", Material.FIREWORK, 0));
        FX.add(new Opt("lightning", "Молния", 4, "", Material.GLOWSTONE_DUST, 0));
        FX.add(new Opt("phoenix", "Феникс", 5, "", Material.BLAZE_ROD, 0));

        TAGS.add(new Opt("hero", "§a[Герой]", 1, "§a[Герой]", Material.NAME_TAG, 0));
        TAGS.add(new Opt("runner", "§b[Бегун]", 1, "§b[Бегун]", Material.NAME_TAG, 0));
        TAGS.add(new Opt("archer", "§f[Лучник]", 1, "§f[Лучник]", Material.NAME_TAG, 0));
        TAGS.add(new Opt("master", "§d[Мастер]", 2, "§d[Мастер]", Material.NAME_TAG, 0));
        TAGS.add(new Opt("fire", "§c[Огонь]", 2, "§c[Огонь]", Material.NAME_TAG, 0));
        TAGS.add(new Opt("guard", "§9[Страж]", 2, "§9[Страж]", Material.NAME_TAG, 0));
        TAGS.add(new Opt("magic", "§d[Магия]", 3, "§d[Магия]", Material.NAME_TAG, 0));
        TAGS.add(new Opt("shadow", "§5[Тень]", 3, "§5[Тень]", Material.NAME_TAG, 0));
        TAGS.add(new Opt("tiger", "§d[Тигр]", 3, "§d[Тигр]", Material.NAME_TAG, 0));
        TAGS.add(new Opt("pirate", "§f[Пират]", 4, "§f[Пират]", Material.NAME_TAG, 0));
        TAGS.add(new Opt("king", "§b§l[Король битв]", 4, "§b§l[Король битв]", Material.NAME_TAG, 0));
        TAGS.add(new Opt("legend", "§c§l[Легенда]", 5, "§c§l[Легенда]", Material.NAME_TAG, 0));
        TAGS.add(new Opt("dragon", "§4[Дракон]", 5, "§4[Дракон]", Material.NAME_TAG, 0));

        CHAT.add(new Opt("white", "Белый (обычный)", 1, "§f", Material.INK_SACK, 15));
        CHAT.add(new Opt("green", "Зелёный", 1, "§a", Material.INK_SACK, 10));
        CHAT.add(new Opt("aqua", "Голубой", 2, "§b", Material.INK_SACK, 12));
        CHAT.add(new Opt("yellow", "Жёлтый", 2, "§f", Material.INK_SACK, 11));
        CHAT.add(new Opt("pink", "Розовый", 3, "§d", Material.INK_SACK, 13));
        CHAT.add(new Opt("gold", "Золотой", 3, "§d", Material.INK_SACK, 14));
        CHAT.add(new Opt("red", "Красный", 4, "§c", Material.INK_SACK, 1));
        CHAT.add(new Opt("rainbow", "Радужный", 5, "rainbow", Material.NETHER_STAR, 0));

        TRAIL.add(new Opt("none", "Без следа", 3, "", Material.BARRIER, 0));
        TRAIL.add(new Opt("flame", "Огонь", 3, "FLAME", Material.BLAZE_POWDER, 0));
        TRAIL.add(new Opt("hearts", "Сердца", 3, "HEART", Material.RED_ROSE, 0));
        TRAIL.add(new Opt("notes", "Ноты", 3, "NOTE", Material.NOTE_BLOCK, 0));
        TRAIL.add(new Opt("magic", "Магия", 4, "WITCH_MAGIC", Material.POTION, 0));
        TRAIL.add(new Opt("spark", "Искры", 4, "FIREWORKS_SPARK", Material.FIREWORK, 0));
        TRAIL.add(new Opt("cloud", "Облачко", 4, "CLOUD", Material.SNOW_BALL, 0));
        TRAIL.add(new Opt("lava", "Лава", 5, "LAVA_POP", Material.LAVA_BUCKET, 0));
        TRAIL.add(new Opt("villager", "Зелень", 5, "HAPPY_VILLAGER", Material.EMERALD, 0));
    }

    private static final String[] DEFAULT_FX = {"none", "sound", "hearts", "flame", "firework", "phoenix"};
    private static final String RAINBOW = "c6eab5d";
    private static final Pattern TAG_OK = Pattern.compile("^[\\p{L}\\p{N} &★✦♥☠⚔✿♛\\-_]{1,40}$");

    // ---------------------------------------------------------------- состояние

    private final org.bukkit.plugin.java.JavaPlugin plugin;
    private final File file;
    private YamlConfiguration data;
    private final Set<String> lobby = new HashSet<String>();
    private final Map<UUID, Map<Integer, Runnable>> menus = new HashMap<UUID, Map<Integer, Runnable>>();
    private final Map<UUID, Integer> trailTick = new HashMap<UUID, Integer>();

    Donors(org.bukkit.plugin.java.JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "donors.yml");
    }

    void start() {
        plugin.getDataFolder().mkdirs();
        data = YamlConfiguration.loadConfiguration(file);
        for (String key : new String[]{"hub.hub", "hub.duels", "hub.bedwars"}) {
            String v = plugin.getConfig().getString(key, "");
            if (v.contains(":")) lobby.add(v.substring(0, v.indexOf(':')));
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        for (String c : new String[]{"fly", "ping", "perks", "tag", "joinmsg", "dc"}) {
            if (plugin.getCommand(c) != null) plugin.getCommand(c).setExecutor(this);
        }
        plugin.getLogger().info("Donors: донат-меню, /fly, /ping, /tag, /joinmsg включены (лобби-миры: " + lobby + ")");
    }

    // ---------------------------------------------------------------- ранг и данные

    int rank(Player p) {
        for (int r = 5; r >= 1; r--) {
            if (p.hasPermission("apex.donor." + RANK_NODE[r])) return r;
        }
        return 0;
    }

    private String key(Player p, String field) {
        return "players." + p.getUniqueId() + "." + field;
    }

    private String get(Player p, String field) {
        return data.getString(key(p, field), "");
    }

    private void put(Player p, String field, String value) {
        data.set(key(p, field), value == null || value.isEmpty() ? null : value);
        try {
            data.save(file);
        } catch (Exception e) {
            plugin.getLogger().warning("donors.yml не сохранён: " + e.getMessage());
        }
    }

    private static Opt find(List<Opt> list, String id) {
        for (Opt o : list) if (o.id.equals(id)) return o;
        return null;
    }

    /** Выбранный вариант, если он ещё доступен по рангу; иначе null. */
    private Opt chosen(Player p, List<Opt> list, String field, int rank) {
        Opt o = find(list, get(p, field));
        return o != null && o.rank <= rank ? o : null;
    }

    private Opt defaultJoin(int rank) {
        Opt best = null;
        for (Opt o : JOIN) if (o.rank == rank) {
            best = o;
            break;
        }
        return best;
    }

    // ---------------------------------------------------------------- чат (вызывается из ApexTierTests)

    /** Звание перед ником ("§d[Мастер] ") или пусто. */
    String tag(Player p) {
        int r = rank(p);
        if (r < 1) return "";
        String custom = get(p, "customtag");
        if (r >= 3 && !custom.isEmpty()) return ChatColor.translateAlternateColorCodes('&', custom) + "§r ";
        Opt t = chosen(p, TAGS, "tag", r);
        return t == null ? "" : t.text + "§r ";
    }

    /** Раскрашивает сообщение выбранным цветом. */
    String paint(Player p, String msg) {
        int r = rank(p);
        if (r < 1) return msg;
        Opt c = chosen(p, CHAT, "chat", r);
        if (c == null || c.id.equals("white")) return msg;
        if (c.text.equals("rainbow")) {
            StringBuilder sb = new StringBuilder();
            int i = 0;
            for (char ch : msg.toCharArray()) {
                if (ch == ' ') {
                    sb.append(ch);
                    continue;
                }
                sb.append('§').append(RAINBOW.charAt(i++ % RAINBOW.length())).append(ch);
            }
            return sb.toString();
        }
        return c.text + msg;
    }

    // ---------------------------------------------------------------- вход и выход

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onJoin(final PlayerJoinEvent e) {
        final Player p = e.getPlayer();
        int r = rank(p);
        String line;
        if (r < 1) {
            line = "§8[§a+§8] §7{p} зашёл на сервер";
        } else {
            Opt o = chosen(p, JOIN, "join", r);
            String custom = get(p, "customjoin");
            if (r >= 5 && !custom.isEmpty()) line = ChatColor.translateAlternateColorCodes('&', custom);
            else line = (o != null ? o : defaultJoin(r)).text;
        }
        e.setJoinMessage(line.replace("{p}", p.getName()));
        if (r >= 1) {
            Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
                public void run() {
                    if (p.isOnline() && lobby.contains(p.getWorld().getName())) joinEffect(p);
                }
            }, 12L);
        }
    }

    // ---------------------------------------------------------------- донат-чат /dc

    private final Set<UUID> dcMode = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<UUID, Boolean>());

    private boolean inDc(Player p) {
        return rank(p) >= 1 || p.isOp() || p.hasPermission("apex.donor.admin");
    }

    private void dcSend(Player from, String msg) {
        int r = rank(from);
        String rankName = r >= 1 ? RANK_COLOR[r] + RANK_NAME[r] : "§fСтафф";
        String line = "§8[§dDC§8] " + rankName + " §7" + from.getName() + "§8: §f" + paint(from, msg);
        for (Player q : new ArrayList<Player>(Bukkit.getOnlinePlayers())) {
            if (inDc(q)) q.sendMessage(line);
        }
        plugin.getLogger().info("[DC] " + from.getName() + ": " + msg);
    }

    /** Режим /dc: пока включён, обычные сообщения идут только в донат-чат. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDcChat(org.bukkit.event.player.AsyncPlayerChatEvent e) {
        Player p = e.getPlayer();
        if (!dcMode.contains(p.getUniqueId())) return;
        if (!inDc(p)) {
            dcMode.remove(p.getUniqueId());
            return;
        }
        e.setCancelled(true);
        dcSend(p, e.getMessage());
    }

    // ---------------------------------------------------------------- задержка чата

    private static final long CHAT_COOLDOWN_MS = 3000L;
    private final Map<UUID, Long> lastChat = new java.util.concurrent.ConcurrentHashMap<UUID, Long>();

    /** 3 секунды между сообщениями; без задержки: донатеры от MVP, модераторы и выше. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onChatCooldown(org.bukkit.event.player.AsyncPlayerChatEvent e) {
        Player p = e.getPlayer();
        if (p.isOp() || p.hasPermission("apex.chat.bypass") || p.hasPermission("apex.donor.admin") || rank(p) >= 2) return;
        long now = System.currentTimeMillis();
        Long last = lastChat.get(p.getUniqueId());
        if (last != null && now - last < CHAT_COOLDOWN_MS) {
            e.setCancelled(true);
            double left = (CHAT_COOLDOWN_MS - (now - last)) / 1000.0;
            p.sendMessage("§cПодожди " + String.format("%.1f", left).replace(',', '.') + " с перед следующим сообщением. §7Без задержки — от §bMVP");
            return;
        }
        lastChat.put(p.getUniqueId(), now);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onQuit(PlayerQuitEvent e) {
        lastChat.remove(e.getPlayer().getUniqueId());
        Player p = e.getPlayer();
        int r = rank(p);
        e.setQuitMessage(r < 1 ? "§8[§c-§8] §7" + p.getName() + " вышел" : RANK_COLOR[r] + p.getName() + " §7вышел с сервера");
        menus.remove(p.getUniqueId());
        trailTick.remove(p.getUniqueId());
    }

    private void joinEffect(Player p) {
        int r = rank(p);
        Opt o = chosen(p, FX, "fx", r);
        String id = o != null ? o.id : DEFAULT_FX[Math.min(r, DEFAULT_FX.length - 1)];
        fx(p, id);
    }

    private void fx(final Player p, String id) {
        final Location l = p.getLocation();
        final World w = l.getWorld();
        if (id.equals("none")) return;
        if (id.equals("sound")) {
            w.playSound(l, Sound.LEVEL_UP, 1f, 1.2f);
        } else if (id.equals("hearts")) {
            w.playSound(l, Sound.ORB_PICKUP, 1f, 1.5f);
            w.spigot().playEffect(l.clone().add(0, 1.2, 0), Effect.HEART, 0, 0, 0.6f, 0.5f, 0.6f, 0.1f, 14, 32);
        } else if (id.equals("flame")) {
            w.playSound(l, Sound.FIRE_IGNITE, 1f, 1f);
            ring(l, Effect.FLAME, 1.4, 24);
        } else if (id.equals("firework")) {
            rocket(l, Color.ORANGE, Color.YELLOW, FireworkEffect.Type.BALL_LARGE);
        } else if (id.equals("lightning")) {
            w.strikeLightningEffect(l);
            ring(l, Effect.FIREWORKS_SPARK, 1.2, 20);
        } else if (id.equals("phoenix")) {
            w.playSound(l, Sound.ENDERDRAGON_GROWL, 0.8f, 1.2f);
            w.strikeLightningEffect(l);
            ring(l, Effect.FLAME, 1.8, 36);
            ring(l.clone().add(0, 1.0, 0), Effect.LAVA_POP, 1.2, 18);
            rocket(l, Color.RED, Color.ORANGE, FireworkEffect.Type.STAR);
            Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
                public void run() {
                    if (p.isOnline()) rocket(p.getLocation(), Color.YELLOW, Color.WHITE, FireworkEffect.Type.BURST);
                }
            }, 10L);
        }
    }

    private void ring(Location c, Effect e, double radius, int points) {
        for (int i = 0; i < points; i++) {
            double a = 2 * Math.PI * i / points;
            Location l = c.clone().add(Math.cos(a) * radius, 0.15, Math.sin(a) * radius);
            c.getWorld().spigot().playEffect(l, e, 0, 0, 0.05f, 0.2f, 0.05f, 0.02f, 2, 32);
        }
    }

    private void rocket(Location l, Color a, Color b, FireworkEffect.Type type) {
        try {
            Firework fw = l.getWorld().spawn(l.clone().add(0, 0.5, 0), Firework.class);
            FireworkMeta m = fw.getFireworkMeta();
            m.addEffect(FireworkEffect.builder().withColor(a).withFade(b).with(type).flicker(true).trail(true).build());
            m.setPower(0);
            fw.setFireworkMeta(m);
            fw.detonate();
        } catch (Throwable ignored) {
        }
    }

    // ---------------------------------------------------------------- след, полёт

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Location f = e.getFrom(), t = e.getTo();
        if (f.getBlockX() == t.getBlockX() && f.getBlockY() == t.getBlockY() && f.getBlockZ() == t.getBlockZ()) return;
        Player p = e.getPlayer();
        if (!lobby.contains(t.getWorld().getName())) return;
        String id = get(p, "trail");
        if (id.isEmpty()) return;
        int r = rank(p);
        Opt o = find(TRAIL, id);
        if (o == null || o.rank > r || o.id.equals("none")) return;
        try {
            Effect eff = Effect.valueOf(o.text);
            t.getWorld().spigot().playEffect(t.clone().add(0, 0.15, 0), eff, 0, 0, 0.25f, 0.05f, 0.25f, 0.02f, 3, 24);
        } catch (Throwable ignored) {
        }
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        if (!lobby.contains(p.getWorld().getName()) && p.getAllowFlight() && p.getGameMode() != org.bukkit.GameMode.CREATIVE
                && p.getGameMode() != org.bukkit.GameMode.SPECTATOR && !p.hasPermission("apex.fly.anywhere")) {
            p.setFlying(false);
            p.setAllowFlight(false);
            p.sendMessage("§7Полёт выключен: он работает только в лобби.");
        }
    }

    private void toggleFly(Player p) {
        if (!p.hasPermission("apex.fly")) {
            p.sendMessage("§cПолёт доступен донатерам от §aVIP§c. Подробности на mc-apex.ru");
            return;
        }
        if (!lobby.contains(p.getWorld().getName()) && !p.hasPermission("apex.fly.anywhere")) {
            p.sendMessage("§cЛетать можно только в лобби.");
            return;
        }
        boolean on = !p.getAllowFlight();
        p.setAllowFlight(on);
        if (!on) p.setFlying(false);
        p.sendMessage(on ? "§aПолёт включён. §7Дважды нажми пробел." : "§cПолёт выключен.");
    }

    // ---------------------------------------------------------------- команды

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        String n = c.getName().toLowerCase();
        if (n.equals("ping")) {
            Player t = s instanceof Player ? (Player) s : null;
            if (a.length > 0) t = Bukkit.getPlayerExact(a[0]);
            if (t == null) {
                s.sendMessage("§cИгрок не найден.");
                return true;
            }
            int ping = ping(t);
            String col = ping < 60 ? "§a" : ping < 120 ? "§f" : "§c";
            s.sendMessage((t == s ? "§7Твой пинг: " : "§7Пинг §f" + t.getName() + "§7: ") + col + ping + " мс");
            return true;
        }
        if (!(s instanceof Player)) {
            s.sendMessage("Только для игроков.");
            return true;
        }
        Player p = (Player) s;
        if (n.equals("fly")) {
            toggleFly(p);
        } else if (n.equals("perks")) {
            openMain(p);
        } else if (n.equals("dc")) {
            if (!inDc(p)) {
                p.sendMessage("§cДонат-чат только для донатеров от §aVIP§c. Подробности на mc-apex.ru");
            } else if (a.length == 0) {
                boolean on = dcMode.add(p.getUniqueId());
                if (!on) dcMode.remove(p.getUniqueId());
                p.sendMessage(on ? "§dРежим донат-чата включён §7— все сообщения идут в него. Выключить: §f/dc" : "§7Режим донат-чата выключен.");
            } else {
                dcSend(p, String.join(" ", a));
            }
        } else if (n.equals("tag")) {
            tagCommand(p, a);
        } else if (n.equals("joinmsg")) {
            joinCommand(p, a);
        }
        return true;
    }

    static int ping(Player p) {
        try {
            return ((org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer) p).getHandle().ping;
        } catch (Throwable t) {
            return 0;
        }
    }

    private void tagCommand(Player p, String[] a) {
        int r = rank(p);
        if (a.length >= 2 && a[0].equalsIgnoreCase("reset") && p.hasPermission("apex.donor.admin")) {
            Player t = Bukkit.getPlayerExact(a[1]);
            if (t == null) {
                p.sendMessage("§cИгрок не в сети.");
                return;
            }
            put(t, "customtag", "");
            put(t, "tag", "");
            put(t, "customjoin", "");
            p.sendMessage("§aЗвание и сообщение входа у " + t.getName() + " сброшены.");
            return;
        }
        if (r < 3) {
            p.sendMessage("§cСвой префикс доступен с §dMVP+§c. Готовые звания: §f/perks");
            return;
        }
        if (a.length == 0) {
            p.sendMessage("§7Использование: §f/tag <текст> §7(до 12 символов, цвета через &) или §f/tag off");
            return;
        }
        String text = String.join(" ", a);
        if (text.equalsIgnoreCase("off")) {
            put(p, "customtag", "");
            p.sendMessage("§7Свой префикс убран.");
            return;
        }
        text = text.replaceAll("(?i)&[k-or]", "");
        if (!TAG_OK.matcher(text).matches()) {
            p.sendMessage("§cТолько буквы, цифры, пробел и значки ★ ✦ ♥ ☠ ⚔ ✿ ♛, цвета через &0-9a-f.");
            return;
        }
        String plain = ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', text));
        if (plain.trim().isEmpty() || plain.length() > 12) {
            p.sendMessage("§cДлина текста — от 1 до 12 символов (без цветов).");
            return;
        }
        List<String> bad = plugin.getConfig().getStringList("donors.blacklist");
        String low = plain.toLowerCase();
        for (String b : bad) {
            if (!b.isEmpty() && low.contains(b.toLowerCase())) {
                p.sendMessage("§cТакой текст нельзя.");
                return;
            }
        }
        put(p, "customtag", "&8[&r" + text + "&r&8]");
        p.sendMessage("§aПрефикс установлен: " + tag(p));
    }

    private void joinCommand(Player p, String[] a) {
        if (rank(p) < 5) {
            p.sendMessage("§cСвой текст входа доступен на ранге §cLEGEND§c. Готовые: §f/perks");
            return;
        }
        if (a.length == 0) {
            p.sendMessage("§7Использование: §f/joinmsg <текст> §7(можно {p} — твой ник, цвета через &) или §f/joinmsg off");
            return;
        }
        String text = String.join(" ", a);
        if (text.equalsIgnoreCase("off")) {
            put(p, "customjoin", "");
            p.sendMessage("§7Свой текст входа убран.");
            return;
        }
        text = text.replaceAll("(?i)&[k-or]", "");
        String plain = ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', text));
        if (plain.length() > 60 || plain.trim().isEmpty() || !text.contains("{p}")) {
            p.sendMessage("§cДо 60 символов и обязательно {p} — туда подставится ник.");
            return;
        }
        for (String b : plugin.getConfig().getStringList("donors.blacklist")) {
            if (!b.isEmpty() && plain.toLowerCase().contains(b.toLowerCase())) {
                p.sendMessage("§cТакой текст нельзя.");
                return;
            }
        }
        put(p, "customjoin", text);
        p.sendMessage("§aТекст входа: §r" + ChatColor.translateAlternateColorCodes('&', text).replace("{p}", p.getName()));
    }

    // ---------------------------------------------------------------- меню

    private static final String TITLE = "§0Донат-меню";

    private ItemStack item(Material m, int data, String name, String... lore) {
        ItemStack it = new ItemStack(m, 1, (short) data);
        ItemMeta im = it.getItemMeta();
        im.setDisplayName(name);
        List<String> l = new ArrayList<String>();
        for (String x : lore) l.add(x);
        im.setLore(l);
        it.setItemMeta(im);
        return it;
    }

    private void show(Player p, Inventory inv, Map<Integer, Runnable> actions) {
        menus.put(p.getUniqueId(), actions);
        p.openInventory(inv);
    }

    private void openMain(final Player p) {
        final int r = rank(p);
        Inventory inv = Bukkit.createInventory(null, 27, TITLE);
        Map<Integer, Runnable> act = new HashMap<Integer, Runnable>();
        String rankLine = r == 0 ? "§7Ранг: нет §8(mc-apex.ru)" : "§7Ранг: " + RANK_COLOR[r] + RANK_NAME[r];
        inv.setItem(4, item(Material.DIAMOND, 0, "§d§lДонат-меню", rankLine, "§7Выбирай эффекты и звания."));
        put(inv, act, 10, Material.NAME_TAG, "§fЗвание в чате", "§7Сейчас: " + (tag(p).isEmpty() ? "§8нет" : tag(p)),
                "§7/tag <текст> — свой префикс (MVP+)", () -> openList(p, "tag"));
        put(inv, act, 11, Material.PAPER, "§fТекст при входе", "§7Что видят все, когда ты заходишь.",
                "§7/joinmsg <текст> — свой (LEGEND)", () -> openList(p, "join"));
        put(inv, act, 12, Material.FIREWORK, "§fЭффект при входе", "§7Салют, молния, огонь...", () -> openList(p, "fx"));
        put(inv, act, 14, Material.INK_SACK, "§fЦвет сообщений", "§7Цвет твоего текста в чате.", () -> openList(p, "chat"));
        put(inv, act, 15, Material.BLAZE_POWDER, "§fСлед за тобой", "§7Частицы при ходьбе в лобби (MVP+).", () -> openList(p, "trail"));
        put(inv, act, 16, Material.FEATHER, "§fПолёт", p.getAllowFlight() ? "§aВключён" : "§cВыключен",
                "§7Только в лобби. Клик — переключить.", new Runnable() {
                    public void run() {
                        p.closeInventory();
                        toggleFly(p);
                    }
                });
        show(p, inv, act);
    }

    private void put(Inventory inv, Map<Integer, Runnable> act, int slot, Material m, String name, String l1, Runnable r) {
        put(inv, act, slot, m, name, l1, "", r);
    }

    private void put(Inventory inv, Map<Integer, Runnable> act, int slot, Material m, String name, String l1, String l2, Runnable r) {
        inv.setItem(slot, item(m, 0, name, l1, l2));
        act.put(slot, r);
    }

    private void openList(final Player p, final String kind) {
        final int r = rank(p);
        List<Opt> list = kind.equals("tag") ? TAGS : kind.equals("join") ? JOIN : kind.equals("fx") ? FX : kind.equals("chat") ? CHAT : TRAIL;
        final String field = kind;
        if (kind.equals("trail") && r < 3) {
            p.sendMessage("§cСлед доступен с §dMVP+§c.");
            return;
        }
        Inventory inv = Bukkit.createInventory(null, 36, TITLE + " §8· " + title(kind));
        Map<Integer, Runnable> act = new HashMap<Integer, Runnable>();
        String cur = get(p, field);
        int slot = 9;
        for (final Opt o : list) {
            boolean ok = o.rank <= r;
            boolean sel = o.id.equals(cur);
            String name = (ok ? "§f" : "§8") + o.title + (sel ? " §a✔" : "");
            String desc = kind.equals("join") ? o.text.replace("{p}", p.getName()) : "";
            ItemStack it = item(o.icon, o.data, name,
                    ok ? "§aДоступно" : "§cНужен ранг " + RANK_COLOR[o.rank] + RANK_NAME[o.rank] + "§c+",
                    desc, ok ? "§7Клик — выбрать" : "");
            inv.setItem(slot, it);
            if (ok) {
                act.put(slot, new Runnable() {
                    public void run() {
                        put(p, field, o.id);
                        if (field.equals("tag")) put(p, "customtag", "");
                        if (field.equals("join")) put(p, "customjoin", "");
                        p.sendMessage("§aВыбрано: §f" + o.title);
                        if (field.equals("fx")) fx(p, o.id);
                        else if (field.equals("join")) p.sendMessage("§7Так увидят твой вход: §r" + o.text.replace("{p}", p.getName()));
                        openList(p, kind);
                    }
                });
            }
            slot++;
            if (slot >= 27) break;
        }
        put(inv, act, 31, Material.ARROW, "§7Назад", "", new Runnable() {
            public void run() {
                openMain(p);
            }
        });
        if (field.equals("tag") || field.equals("join")) {
            put(inv, act, 32, Material.BARRIER, "§cСбросить", "§7Вернуть значения по умолчанию.", new Runnable() {
                public void run() {
                    put(p, field, "");
                    put(p, field.equals("tag") ? "customtag" : "customjoin", "");
                    openList(p, kind);
                }
            });
        }
        show(p, inv, act);
    }

    private String title(String kind) {
        if (kind.equals("tag")) return "Звание";
        if (kind.equals("join")) return "Вход";
        if (kind.equals("fx")) return "Эффект";
        if (kind.equals("chat")) return "Цвет";
        return "След";
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player p = (Player) e.getWhoClicked();
        Map<Integer, Runnable> act = menus.get(p.getUniqueId());
        if (act == null || e.getInventory() == null || e.getInventory().getTitle() == null
                || !e.getInventory().getTitle().startsWith(TITLE)) return;
        e.setCancelled(true);
        if (e.getRawSlot() < 0 || e.getRawSlot() >= e.getInventory().getSize()) return;
        Runnable r = act.get(e.getRawSlot());
        if (r != null) r.run();
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (e.getInventory() != null && e.getInventory().getTitle() != null && e.getInventory().getTitle().startsWith(TITLE)) {
            // меню могло просто смениться на другое: убираем запись чуть позже
            final UUID id = e.getPlayer().getUniqueId();
            Bukkit.getScheduler().runTask(plugin, new Runnable() {
                public void run() {
                    Player p = Bukkit.getPlayer(id);
                    if (p == null || p.getOpenInventory() == null || p.getOpenInventory().getTitle() == null
                            || !p.getOpenInventory().getTitle().startsWith(TITLE)) menus.remove(id);
                }
            });
        }
    }
}
