package ru.mcapex.buildmodes;

import dev.revere.alley.AlleyPlugin;
import dev.revere.alley.core.profile.Profile;
import dev.revere.alley.core.profile.ProfileService;
import dev.revere.alley.feature.arena.Arena;
import dev.revere.alley.feature.arena.ArenaService;
import dev.revere.alley.feature.arena.internal.types.StandAloneArena;
import dev.revere.alley.feature.arena.schematic.ArenaSchematicService;
import dev.revere.alley.feature.kit.Kit;
import dev.revere.alley.feature.kit.KitService;
import dev.revere.alley.feature.kit.setting.KitSetting;
import dev.revere.alley.feature.match.Match;
import dev.revere.alley.feature.match.MatchService;
import dev.revere.alley.feature.match.MatchState;
import dev.revere.alley.feature.match.internal.types.RoundsMatch;
import dev.revere.alley.feature.match.model.GameParticipant;
import dev.revere.alley.feature.match.model.internal.MatchGamePlayer;
import dev.revere.alley.feature.queue.Queue;
import dev.revere.alley.feature.queue.QueueService;
import dev.revere.alley.library.assemble.AssembleAdapter;
import dev.revere.alley.library.assemble.AssembleService;
import dev.revere.alley.library.assemble.AssembleServiceImpl;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;
import java.util.logging.Level;

/** Registers built maps in the existing Alley queues; the build worlds remain templates. */
public final class BuildModes extends JavaPlugin implements Listener {
    static final String[] MODES = {"StickFight", "FireballFight", "TheBridge"};
    private final List<Arena> registered = new ArrayList<>();
    private final List<Kit> managedKits = new ArrayList<>();
    private Map<Class<?>, Object> factories;
    private final Map<Class<?>,Object> originalFactories = new HashMap<>();
    private ModeExplosions explosions;
    private AssembleServiceImpl assemble;
    private AssembleAdapter originalScoreboard;
    private ModeScoreboard scoreboard;
    private BoxingCounter boxingCounter;
    private SoupDuels soup;
    private boolean ready;
    private final MatchRules matchRules = new MatchRules();

    @Override public void onEnable() {
        saveDefaultConfig();
        try {
            installBridgeFactory();
            for (String mode : MODES) install(mode);
            soup=new SoupDuels(this);soup.start();
            service(QueueService.class).reloadQueues();
            assemble=(AssembleServiceImpl)service(AssembleService.class);
            originalScoreboard=assemble.getAdapter();
            scoreboard=new ModeScoreboard(originalScoreboard);
            assemble.setAdapter(scoreboard);
            Bukkit.getPluginManager().registerEvents(this, this);
            explosions = new ModeExplosions(this);
            Bukkit.getPluginManager().registerEvents(explosions, this);
            Bukkit.getPluginManager().registerEvents(new MatchExitGuard(), this);
            boxingCounter=new BoxingCounter(this);boxingCounter.start();
            Bukkit.getPluginManager().registerEvents(matchRules, this);
            getCommand("specspeed").setExecutor((sender, command, label, args) -> matchRules.speed(sender, args));
            Bukkit.getScheduler().runTaskTimer(this, () -> matchRules.resetSpeeds(false), 1L, 1L);
            ready = true;
            getLogger().info("Готовы StickFight, FireballFight, TheBridge, Soup; счётчик Boxing подключён.");
        } catch (Exception | LinkageError failure) {
            getLogger().log(Level.SEVERE, "Режимы не готовы; очереди закрыты", failure);
            Bukkit.getPluginManager().disablePlugin(this);
        }
    }

    @Override public void onDisable() {
        ready = false;
        matchRules.resetSpeeds(true);
        // A disabled integration must never leave playable kits without their mechanics.
        for (Kit kit : managedKits) kit.setEnabled(false);
        for (Arena arena : registered) arena.setEnabled(false);
        if (factories != null) factories.putAll(originalFactories);
        if (explosions != null) explosions.stop();
        if (assemble != null && assemble.getAdapter()==scoreboard) assemble.setAdapter(originalScoreboard);
        if(boxingCounter!=null) boxingCounter.stop();
        if(soup!=null) soup.stop();
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        sender.sendMessage(ready ? "§aГотовы: StickFight, FireballFight, TheBridge, Soup; исправлен счётчик Boxing. Вход — через меню очередей практики или /duel <ник>." : "§cРежимы не готовы; проверьте журнал сервера.");
        return true;
    }

    private <T extends dev.revere.alley.bootstrap.lifecycle.Service> T service(Class<T> type) {
        return AlleyPlugin.getInstance().getService(type);
    }

    @SuppressWarnings("unchecked")
    private void installBridgeFactory() throws Exception {
        Object matches = service(MatchService.class);
        factories = (Map<Class<?>, Object>) matches.getClass().getMethod("getMatchFactoryRegistry").invoke(matches);
        installFactory("Rounds", "TheBridge");
        installFactory("StickFight", "StickFight");
        installFactory("Bed", "FireballFight");
    }

    @SuppressWarnings("unchecked")
    private void installFactory(String settingName, String mode) throws Exception {
        Class<?> setting = Class.forName("dev.revere.alley.feature.kit.setting.types.mode.KitSetting" + settingName);
        Object delegate = factories.get(setting);
        if (delegate == null) throw new IllegalStateException("Alley factory missing: " + settingName);
        originalFactories.put(setting,delegate);
        // Alley's factory interface is package-private. Its own loader creates the proxy.
        Class<?> api = Class.forName("dev.revere.alley.feature.match.internal.MatchServiceImpl$MatchFactory");
        java.lang.reflect.Method create = api.getDeclaredMethods()[0];
        create.setAccessible(true);
        Object replacement = Proxy.newProxyInstance(api.getClassLoader(), new Class<?>[]{api}, (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                if (method.getName().equals("toString")) return "ApexBuildModesRoundsFactory";
                if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                return proxy == args[0];
            }
            Kit kit = (Kit) args[1];
            if (!kit.getName().equals(mode)) return create.invoke(delegate, args);
            Queue queue=(Queue)args[0];Arena arena=(Arena)args[2];boolean ranked=(Boolean)args[3];
            GameParticipant<MatchGamePlayer> a=(GameParticipant<MatchGamePlayer>)args[4], b=(GameParticipant<MatchGamePlayer>)args[5];
            if (mode.equals("StickFight")) return new StickMatch(queue,kit,arena,ranked,a,b,this);
            if (mode.equals("FireballFight")) return new FireballMatch(queue,kit,arena,ranked,a,b);
            return new BridgeMatch(queue,kit,arena,ranked,a,b,this);
        });
        factories.put(setting, replacement);
    }

    private void install(String mode) {
        String path = "arenas." + mode + ".";
        World world = Bukkit.getWorld(getConfig().getString(path + "world"));
        if (world == null) throw new IllegalStateException("Строительный мир не загружен: " + mode);
        Location min = location(world, path + "min"), max = location(world, path + "max");
        Location a = location(world, path + "spawn-a"), b = location(world, path + "spawn-b");
        requireSafeSpawn(a); requireSafeSpawn(b);
        Location portalA = mode.equals("TheBridge") ? location(world, path + "portal-a") : null;
        Location portalB = mode.equals("TheBridge") ? location(world, path + "portal-b") : null;
        if (portalA != null && (portalA.getBlock().getType() != Material.ENDER_PORTAL || portalB.getBlock().getType() != Material.ENDER_PORTAL)) {
            throw new IllegalStateException("Не найдены порталы TheBridge");
        }
        TemplateArena arena = new TemplateArena("Apex" + mode, min, max, portalA, portalB,
                getConfig().getInt(path + "height"), getConfig().getInt(path + "void"));
        arena.setPos1(a); arena.setPos2(b);
        arena.setCenter(new Location(world, (a.getX()+b.getX())/2, a.getY(), (a.getZ()+b.getZ())/2));
        arena.setDisplayName("§6" + mode); arena.setEnabled(true);
        arena.setKits(new ArrayList<>(Arrays.asList(mode)));
        ArenaSchematicService schematics = service(ArenaSchematicService.class);
        schematics.updateSchematic(arena);
        File schematic = schematics.getSchematicFile(arena);
        if (!schematic.isFile() || schematic.length() == 0) throw new IllegalStateException("Нет схемы: " + mode);
        KitService kits = service(KitService.class);
        Kit kit = kits.getKit(mode);
        if (kit == null) {
            kits.createKit(mode, items(mode), armor(mode), icon(mode));
            kit = kits.getKit(mode);
        }
        managedKits.add(kit);
        kit.setItems(items(mode)); kit.setArmor(armor(mode)); kit.setIcon(icon(mode));
        kit.setEditable(false); kit.setDisplayName(mode.equals("TheBridge") ? "The Bridge" : mode);
        kit.setDescription(description(mode)); kit.setDisclaimer(""); kit.setMenuTitle("§6§l" + kit.getDisplayName());
        Set<String> flags = new HashSet<>(Arrays.asList("Ranked", "Build", "VoidDeath", "NoHunger", "NoFallDamage", "DenyMovement"));
        if (mode.equals("StickFight")) flags.addAll(Arrays.asList("StickFight", "NoDamage"));
        if (mode.equals("FireballFight")) flags.addAll(Arrays.asList("Bed", "Explosive", "RespawnTimer", "HealthBar"));
        if (mode.equals("TheBridge")) flags.addAll(Arrays.asList("Bridge", "Rounds", "HealthBar", "BowShotIndicator"));
        for (KitSetting setting : kit.getKitSettings()) setting.setEnabled(flags.contains(setting.getName()));
        for (String flag : flags) if (!kit.isSettingEnabled(flag)) throw new IllegalStateException("Неизвестный флаг Alley: " + flag);
        kit.setEnabled(true);
        kits.saveKit(kit);
        service(ArenaService.class).registerNewArena(arena);
        registered.add(arena);
        getLogger().info(mode + ": шаблон " + world.getName() + ", схема " + schematic.length() + " байт");
    }

    private Location location(World world, String path) {
        List<?> xyz = getConfig().getList(path);
        if (xyz == null || xyz.size() < 3) throw new IllegalArgumentException(path);
        return new Location(world, ((Number)xyz.get(0)).doubleValue(), ((Number)xyz.get(1)).doubleValue(),
                ((Number)xyz.get(2)).doubleValue(), xyz.size() > 3 ? ((Number)xyz.get(3)).floatValue() : 0, 0);
    }

    private void requireSafeSpawn(Location spawn) {
        if (!spawn.clone().subtract(0, 1, 0).getBlock().getType().isSolid()
                || spawn.getBlock().getType().isSolid() || spawn.clone().add(0, 1, 0).getBlock().getType().isSolid()) {
            throw new IllegalStateException("Небезопасный спавн: " + spawn);
        }
    }

    static Material icon(String mode) {
        return mode.equals("StickFight") ? Material.STICK : mode.equals("TheBridge") ? Material.STAINED_CLAY : Material.FIREBALL;
    }

    static String description(String mode) {
        return mode.equals("StickFight") ? "Первым сломай 3 кровати соперника!"
                : mode.equals("TheBridge") ? "Забей 5 голов в портал соперника!" : "Сломай кровать и победи соперника!";
    }

    static ItemStack[] items(String mode) {
        ItemStack[] out = new ItemStack[36];
        if (mode.equals("StickFight")) {
            out[0] = new ItemStack(Material.STICK); out[0].addUnsafeEnchantment(Enchantment.KNOCKBACK, 1);
            out[1] = new ItemStack(Material.WOOL, 64); out[2] = new ItemStack(Material.SHEARS);
        } else if (mode.equals("TheBridge")) {
            out[0] = new ItemStack(Material.IRON_SWORD); out[1] = new ItemStack(Material.BOW);
            out[2] = new ItemStack(Material.DIAMOND_PICKAXE);
            out[2].addUnsafeEnchantment(Enchantment.DIG_SPEED, 2);
            out[3] = new ItemStack(Material.STAINED_CLAY, 64); out[4] = new ItemStack(Material.STAINED_CLAY, 64);
            out[5] = new ItemStack(Material.GOLDEN_APPLE, 8); out[8] = new ItemStack(Material.ARROW);
        } else {
            out[0] = new ItemStack(Material.IRON_SWORD); out[1] = new ItemStack(Material.WOOL, 64);
            out[2] = new ItemStack(Material.WOOL, 64); out[3] = new ItemStack(Material.FIREBALL, 5);
            out[4] = new ItemStack(Material.TNT, 2); out[5] = new ItemStack(Material.SHEARS);
            out[6] = new ItemStack(Material.WOOD_PICKAXE);
            out[7] = new ItemStack(Material.WOOD_AXE);
            out[5].addUnsafeEnchantment(Enchantment.DIG_SPEED, 1);
            out[6].addUnsafeEnchantment(Enchantment.DIG_SPEED, 1);
            out[7].addUnsafeEnchantment(Enchantment.DIG_SPEED, 1);
        }
        return out;
    }

    static ItemStack[] armor(String mode) {
        if (mode.equals("StickFight")) return new ItemStack[4];
        return new ItemStack[]{new ItemStack(Material.LEATHER_BOOTS), new ItemStack(Material.LEATHER_LEGGINGS),
                new ItemStack(Material.LEATHER_CHESTPLATE), new ItemStack(Material.LEATHER_HELMET)};
    }

    private Match bridge(Player player) {
        Profile profile = service(ProfileService.class).getProfile(player.getUniqueId());
        Match match = profile == null ? null : profile.getMatch();
        return match instanceof BridgeMatch ? match : null;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBedBreak(BlockBreakEvent event) {
        if (event.getBlock().getType() != Material.BED_BLOCK) return;
        Profile profile=service(ProfileService.class).getProfile(event.getPlayer().getUniqueId());
        if (profile == null || !(profile.getMatch() instanceof StickMatch)) return;
        event.setCancelled(true);
        ((StickMatch)profile.getMatch()).breakBed(event.getPlayer(),event.getBlock());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onGlassBreak(BlockBreakEvent event) {
        if (!DefenceGlass.isGlass(event.getBlock().getType())) return;
        Profile profile=service(ProfileService.class).getProfile(event.getPlayer().getUniqueId());
        if (profile==null || profile.getState()!=dev.revere.alley.core.profile.enums.ProfileState.PLAYING
                || !(profile.getMatch() instanceof FireballMatch)) return;
        if (((FireballMatch)profile.getMatch()).allowGlassBreak(event.getPlayer(),event.getBlock())) {
            // Alley's BedFight protection rejects original glass; permit only eligible arena glass.
            event.setCancelled(false);event.setExpToDrop(0);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPortal(PlayerPortalEvent event) {
        Match match = bridge(event.getPlayer());
        if (match == null) return;
        event.setCancelled(true);
        // Move/score before Alley's legacy listener examines the player's block.
        // It ignores cancellation and otherwise scores during countdown or changes dimensions.
        ((BridgeMatch)match).enterPortal(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBow(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player)) return;
        Player player = (Player) event.getEntity();
        Match match = bridge(player);
        if (match == null || match.getState() != MatchState.RUNNING) return;
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (player.isOnline() && bridge(player) == match && match.getState() == MatchState.RUNNING
                    && !player.getInventory().contains(Material.ARROW)) {
                player.getInventory().addItem(new ItemStack(Material.ARROW));
            }
        }, 100L);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onApple(PlayerItemConsumeEvent event) {
        Player player = event.getPlayer();
        Match match = bridge(player);
        if (match == null || event.getItem().getType() != Material.GOLDEN_APPLE) return;
        Bukkit.getScheduler().runTask(this, () -> {
            if (player.isOnline() && bridge(player) == match && match.getState() == MatchState.RUNNING) player.setHealth(player.getMaxHealth());
        });
    }

    /** Alley moves copies to Y=100; its stock copy method leaves the void threshold unchanged. */
    static final class TemplateArena extends StandAloneArena {
        TemplateArena(String name, Location min, Location max, Location portalA, Location portalB, int height, int voidLevel) {
            super(name, min, max, portalA, portalB, height, voidLevel);
        }
        @Override public StandAloneArena createCopy(World world, Location target, int copyId) {
            StandAloneArena copy = super.createCopy(world, target, copyId);
            copy.setVoidLevel(getVoidLevel() + copy.getPos1().getBlockY() - getPos1().getBlockY());
            return copy;
        }
    }
}
