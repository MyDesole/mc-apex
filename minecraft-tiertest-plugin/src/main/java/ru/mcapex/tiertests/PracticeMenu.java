package ru.mcapex.tiertests;

import org.bukkit.Bukkit;
import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Меню практики (слот 9 в лобби Alley), алиас /l для /leave и эффекты входа в лобби практики.
 */
final class PracticeMenu implements Listener, CommandExecutor {
    private static final String TITLE = "§d§lМеню практики";
    private static final String LOBBY_WORLD = "pr_lobby";

    private final JavaPlugin plugin;

    PracticeMenu(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    void start() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        plugin.getCommand("practicemenu").setExecutor(this);
        plugin.getCommand("l").setExecutor(this);
    }

    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (!(s instanceof Player)) return true;
        Player p = (Player) s;
        if (c.getName().equalsIgnoreCase("l")) {
            p.performCommand("leave");
            return true;
        }
        open(p);
        return true;
    }

    private static ItemStack item(Material m, int data, String name, String... lore) {
        ItemStack it = new ItemStack(m, 1, (short) data);
        ItemMeta im = it.getItemMeta();
        im.setDisplayName(name);
        List<String> l = new ArrayList<String>(Arrays.asList(lore));
        im.setLore(l);
        it.setItemMeta(im);
        return it;
    }

    private static ItemStack glass(int data) {
        ItemStack it = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) data);
        ItemMeta im = it.getItemMeta();
        im.setDisplayName(" ");
        it.setItemMeta(im);
        return it;
    }

    // слот -> команда
    private static final int[] SLOTS = {10, 12, 14, 16, 20, 22, 24};
    private static final String[] CMDS = {"practicesettings", "layout", "leaderboard", "currentmatches", "stats", "bot", "host"};

    void open(Player p) {
        Inventory inv = Bukkit.createInventory(null, 27, TITLE);
        for (int i = 0; i < 27; i++) inv.setItem(i, glass(i % 2 == 0 ? 1 : 4));
        inv.setItem(10, item(Material.REDSTONE_COMPARATOR, 0, "§d§lНастройки", "§7Табло, видимость, звуки и прочее.", "", "§fНажмите, чтобы открыть"));
        inv.setItem(12, item(Material.BOOK, 0, "§d§lРаскладка", "§7Расположение предметов набора", "§7в вашем инвентаре.", "", "§fНажмите, чтобы открыть"));
        inv.setItem(14, item(Material.EMERALD, 0, "§d§lРейтинги", "§7Лучшие игроки по режимам.", "", "§fНажмите, чтобы открыть"));
        inv.setItem(16, item(Material.COMPASS, 0, "§d§lТекущие матчи", "§7Наблюдайте за боями других.", "", "§fНажмите, чтобы открыть"));
        inv.setItem(20, item(Material.SKULL_ITEM, 3, "§d§lСтатистика", "§7Ваши победы, поражения и ELO.", "", "§fНажмите, чтобы открыть"));
        inv.setItem(22, item(Material.DIAMOND_SWORD, 0, "§d§lБой с ботом", "§7Тренировка против PvP-бота", "§7на карте Waves, 4 уровня.", "", "§fНажмите, чтобы открыть"));
        inv.setItem(24, item(Material.EYE_OF_ENDER, 0, "§d§lИвенты", "§7Массовые события на сервере.", "", "§fНажмите, чтобы открыть"));
        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.CHEST_OPEN, 0.6f, 1.4f);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent e) {
        if (e.getInventory() == null || !TITLE.equals(e.getInventory().getTitle())) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player)) return;
        if (e.getClickedInventory() == null || e.getClickedInventory() != e.getInventory()) return;
        Player p = (Player) e.getWhoClicked();
        for (int i = 0; i < SLOTS.length; i++) {
            if (SLOTS[i] == e.getRawSlot()) {
                final String cmd = CMDS[i];
                p.playSound(p.getLocation(), Sound.CLICK, 0.7f, 1.6f);
                p.closeInventory();
                Bukkit.getScheduler().runTask(plugin, new Runnable() {
                    public void run() {
                        p.performCommand(cmd);
                    }
                });
                return;
            }
        }
    }

    // ---- эффекты входа в лобби практики ----

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        final Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            public void run() {
                if (p.isOnline() && LOBBY_WORLD.equals(p.getWorld().getName())) welcome(p);
            }
        }, 15L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorld(PlayerChangedWorldEvent e) {
        final Player p = e.getPlayer();
        if (!LOBBY_WORLD.equals(p.getWorld().getName())) return;
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            public void run() {
                if (p.isOnline() && LOBBY_WORLD.equals(p.getWorld().getName())) welcome(p);
            }
        }, 5L);
    }

    private void welcome(Player p) {
        title(p, "§d§lAPEX §f§lПРАКТИКА", "§7Выбери режим и сражайся", 5, 40, 15);
        p.playSound(p.getLocation(), Sound.LEVEL_UP, 0.8f, 1.2f);
        final Location l = p.getLocation().add(0, 0.2, 0);
        final Player pp = p;
        new org.bukkit.scheduler.BukkitRunnable() {
            int t = 0;

            public void run() {
                if (!pp.isOnline() || t++ > 12) {
                    cancel();
                    return;
                }
                double r = 0.4 + t * 0.12;
                for (int i = 0; i < 16; i++) {
                    double ang = i * Math.PI / 8 + t * 0.3;
                    Location pt = l.clone().add(Math.cos(ang) * r, t * 0.12, Math.sin(ang) * r);
                    pp.getWorld().playEffect(pt, Effect.FLAME, 0);
                }
            }
        }.runTaskTimer(plugin, 0L, 2L);
    }

    private static Method sendPacket;
    private static Constructor<?> titleCtor;
    private static Constructor<?> timesCtor;
    private static Method serialize;
    private static Object enumTitle, enumSub;
    private static boolean nmsReady, nmsFailed;
    private static Method getHandle;
    private static java.lang.reflect.Field connField;

    private static void initNms() {
        if (nmsReady || nmsFailed) return;
        try {
            String v = Bukkit.getServer().getClass().getPackage().getName().split("\\.")[3];
            Class<?> baseComp = Class.forName("net.minecraft.server." + v + ".IChatBaseComponent");
            Class<?> serializer = Class.forName("net.minecraft.server." + v + ".IChatBaseComponent$ChatSerializer");
            serialize = serializer.getMethod("a", String.class);
            Class<?> packet = Class.forName("net.minecraft.server." + v + ".PacketPlayOutTitle");
            Class<?> action = Class.forName("net.minecraft.server." + v + ".PacketPlayOutTitle$EnumTitleAction");
            enumTitle = action.getField("TITLE").get(null);
            enumSub = action.getField("SUBTITLE").get(null);
            titleCtor = packet.getConstructor(action, baseComp);
            timesCtor = packet.getConstructor(int.class, int.class, int.class);
            Class<?> craftPlayer = Class.forName("org.bukkit.craftbukkit." + v + ".entity.CraftPlayer");
            getHandle = craftPlayer.getMethod("getHandle");
            Class<?> entityPlayer = Class.forName("net.minecraft.server." + v + ".EntityPlayer");
            connField = entityPlayer.getField("playerConnection");
            sendPacket = Class.forName("net.minecraft.server." + v + ".PlayerConnection")
                    .getMethod("sendPacket", Class.forName("net.minecraft.server." + v + ".Packet"));
            nmsReady = true;
        } catch (Throwable t) {
            nmsFailed = true;
        }
    }

    static void title(Player p, String title, String sub, int in, int stay, int out) {
        initNms();
        if (!nmsReady) return;
        try {
            Object conn = connField.get(getHandle.invoke(p));
            sendPacket.invoke(conn, timesCtor.newInstance(in, stay, out));
            sendPacket.invoke(conn, titleCtor.newInstance(enumTitle, serialize.invoke(null, "{\"text\":\"" + title + "\"}")));
            sendPacket.invoke(conn, titleCtor.newInstance(enumSub, serialize.invoke(null, "{\"text\":\"" + sub + "\"}")));
        } catch (Throwable ignored) {
        }
    }
}
