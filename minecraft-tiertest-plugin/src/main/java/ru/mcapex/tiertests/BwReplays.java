package ru.mcapex.tiertests;

import com.andrei1058.bedwars.api.arena.*;
import com.andrei1058.bedwars.api.events.gameplay.GameEndEvent;
import com.andrei1058.bedwars.api.events.player.PlayerBedBreakEvent;
import com.andrei1058.bedwars.arena.Arena;
import com.mojang.authlib.properties.Property;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.command.*;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.BlockVector;

final class BwReplays implements Listener, CommandExecutor {
    private static BwReplays instance;
    private static final String TITLE="§8BedWars §7· §fТвои реплеи";
    private final JavaPlugin plugin;
    private final Path folder, worlds, cache;
    private final Map<IArena, Recording> recordings=new IdentityHashMap<>();
    private final Map<UUID, BwReplayView> viewers=new HashMap<>();
    private final Map<UUID, Inventory> menus=new HashMap<>();
    private final Map<UUID, List<BwReplayFile>> menuRecords=new HashMap<>();
    private final Set<UUID> loading=new HashSet<>();
    private final Set<IArena> skipped=Collections.newSetFromMap(new IdentityHashMap<IArena,Boolean>());
    private final ExecutorService io=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,new ArrayBlockingQueue<Runnable>(16),task->{
        Thread thread=new Thread(task,"Apex BedWars replay IO"); thread.setDaemon(true); return thread;
    });

    static void enable(JavaPlugin plugin) {
        if (!Bukkit.getPluginManager().isPluginEnabled("BedWars1058")) {
            plugin.getLogger().info("BedWars replays unavailable until BedWars1058 starts");
            return;
        }
        instance=new BwReplays(plugin);
        instance.start();
    }

    static void disable() {
        if (instance==null) return;
        instance.close();
        instance=null;
    }

    private BwReplays(JavaPlugin plugin) {
        this.plugin=plugin;
        folder=plugin.getDataFolder().toPath().resolve("bedwars-replays");
        worlds=Bukkit.getWorldContainer().toPath().toAbsolutePath().normalize();
        cache=Bukkit.getPluginManager().getPlugin("BedWars1058").getDataFolder().toPath().resolve("Cache");
    }

    private void start() {
        plugin.getCommand("bwreplay").setExecutor(this);
        Bukkit.getPluginManager().registerEvents(this,plugin);
        Bukkit.getScheduler().runTaskTimer(plugin,this::capture,1L,BwReplayFile.STEP);
        Bukkit.getScheduler().runTaskTimer(plugin,this::play,1L,1L);
        try (DirectoryStream<Path> old=Files.newDirectoryStream(worlds,"apex_bw_replay_*")) {
            for (Path path:old) if (Bukkit.getWorld(path.getFileName().toString())==null) cleanup(path);
        } catch (IOException scanFailure) {
            plugin.getLogger().warning("BedWars replay cleanup: "+scanFailure.getMessage());
        }
    }

    private void close() {
        for (BwReplayView view : new ArrayList<>(viewers.values())) leave(view,true);
        io.shutdown();
    }

    private void capture() {
        for (IArena arena : Arena.getArenas()) {
            if (arena.getStatus()!=GameState.playing) {
                recordings.remove(arena);
                skipped.remove(arena);
                continue;
            }
            Recording current=recordings.get(arena);
            if (current==null && !skipped.contains(arena) && recordings.size()<6 && arena.getWorld()!=null) {
                String name=arena.getArenaName();
                if (name.matches("[A-Za-z0-9_-]{1,80}") && Files.isRegularFile(cache.resolve(name+".zip"))) {
                    current=new Recording(arena);
                    recordings.put(arena,current);
                } else {
                    skipped.add(arena);
                }
            }
            if (current!=null) current.sample();
        }
    }

    private final class Recording {
        final IArena arena;
        final BwReplayFile data;
        final Map<UUID,Integer> indices=new HashMap<>();
        final Set<BlockVector> changed=new HashSet<>();
        final Map<BlockVector,Integer> last=new HashMap<>();
        final Set<UUID> swings=new HashSet<>(), damaged=new HashSet<>();
        boolean ended;
        Recording(IArena arena) {
            this.arena=arena;
            long time=System.currentTimeMillis();
            data=new BwReplayFile(time+"-"+UUID.randomUUID().toString().substring(0,8),arena.getArenaName(),time);
        }

        void sample() {
            if (ended || data.frames.size()>=BwReplayFile.MAX_FRAMES || arena.getWorld()==null) return;
            List<Player> players=arena.getPlayers();
            for (Player p : players) {
                if (indices.containsKey(p.getUniqueId()) || data.actors.size()>=BwReplayFile.MAX_ACTORS) continue;
                List<Property> textures=new ArrayList<>();
                for (Property prop : ((CraftPlayer)p).getProfile().getProperties().get("textures")) {
                    if (textures.size()>=4) break;
                    textures.add(prop);
                }
                indices.put(p.getUniqueId(),data.actors.size());
                data.actors.add(new BwReplayFile.Actor(p.getUniqueId(),p.getName(),textures));
            }
            BwReplayFile.Pose[] frame=new BwReplayFile.Pose[data.actors.size()];
            for (Player p : players) {
                Integer at=indices.get(p.getUniqueId());
                if (at==null || !p.isOnline() || p.isDead() || arena.isSpectator(p)
                        || arena.isReSpawning(p) || p.getWorld()!=arena.getWorld()) continue;
                Location l=p.getLocation();
                int flags=(p.isSneaking()?1:0)|(p.isSprinting()?2:0)|(swings.contains(p.getUniqueId())?4:0)
                        |(damaged.contains(p.getUniqueId())?8:0);
                ItemStack[] armor=p.getInventory().getArmorContents();
                short[] gear={item(p.getItemInHand()),item(armor[0]),item(armor[1]),item(armor[2]),item(armor[3])};
                frame[at]=new BwReplayFile.Pose((float)l.getX(),(float)l.getY(),(float)l.getZ(),l.getYaw(),l.getPitch(),flags,gear);
            }
            World world=arena.getWorld();
            for (BlockVector vec : changed) {
                if (data.edits.size()>=BwReplayFile.MAX_EDITS) break;
                Block block=world.getBlockAt(vec.getBlockX(),vec.getBlockY(),vec.getBlockZ());
                int state=block.getTypeId()*16+(block.getData()&15);
                Integer previous=last.put(vec,state);
                if (previous==null || previous!=state) {
                    data.edits.add(new BwReplayFile.Edit(data.frames.size(),vec.getBlockX(),vec.getBlockY(),vec.getBlockZ(),state));
                }
            }
            data.frames.add(frame);
            changed.clear(); swings.clear(); damaged.clear();
        }

        void change(Block b) {
            if (changed.size()<2048 && data.edits.size()<BwReplayFile.MAX_EDITS) {
                changed.add(new BlockVector(b.getX(),b.getY(),b.getZ()));
            }
        }
    }

    private static short item(ItemStack item) {
        return item==null || item.getType()==Material.AIR ? 0
                : (short)(item.getTypeId()*16+(item.getType().getMaxDurability()>0?0:item.getDurability()&15));
    }

    private Recording recording(World world) {
        for (Recording r : recordings.values()) if (r.arena.getWorld()==world && !r.ended) return r;
        return null;
    }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void place(BlockPlaceEvent event) { change(event.getBlock()); }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void broken(BlockBreakEvent event) { change(event.getBlock()); }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void explode(EntityExplodeEvent event) { for (Block block:event.blockList()) change(block); }
    private void change(Block b) {
        Recording record=recording(b.getWorld());
        if (record!=null) record.change(b);
    }

    @EventHandler(priority=EventPriority.MONITOR)
    public void bed(PlayerBedBreakEvent event) {
        Location bed=event.getVictimTeam().getBed();
        if (bed==null) return;
        Block block=bed.getBlock();
        change(block);
        for (BlockFace face : new BlockFace[]{BlockFace.NORTH,BlockFace.SOUTH,BlockFace.EAST,BlockFace.WEST}) {
            Block other=block.getRelative(face);
            change(other);
        }
    }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void swing(PlayerAnimationEvent event) {
        Recording r=recording(event.getPlayer().getWorld());
        if (r!=null) r.swings.add(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void damage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player) || event.getFinalDamage()<=0) return;
        Recording r=recording(event.getEntity().getWorld());
        if (r!=null) r.damaged.add(event.getEntity().getUniqueId());
    }

    @EventHandler(priority=EventPriority.MONITOR)
    public void end(GameEndEvent event) {
        Recording r=recordings.remove(event.getArena());
        if (r==null) return;
        skipped.add(event.getArena());
        r.sample(); r.ended=true;
        if (r.data.frames.size()<5 || r.data.actors.size()<2) return;
        r.data.winner=event.getTeamWinner()==null?"":event.getTeamWinner().getName();
        submit(()-> {
            r.data.save(folder,cache.resolve(r.data.arena+".zip"));
            sync(()->{
                for (BwReplayFile.Actor actor:r.data.actors) {
                    Player player=Bukkit.getPlayer(actor.id);
                    if (player!=null) player.sendMessage("§dBedWars §8· §7Реплей матча готов. Открой §f/bwreplay §7из лобби.");
                }
            });
            BwReplayFile.prune(folder);
        });
    }

    private boolean canOpen(Player player) {
        String world=player.getWorld().getName();
        return !world.startsWith("apex_bw_replay_") && Arena.getArenaByPlayer(player)==null
                && (world.equals("world") || world.equals("bw_lobby"));
    }

    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p=(Player)sender;
        BwReplayView view=viewers.get(p.getUniqueId());
        if (view!=null) {
            if (args.length==0) view.controls();
            else switch(args[0].toLowerCase(Locale.ROOT)) {
                case "pause": view.toggle(); break;
                case "back": view.seek(-10); break;
                case "forward": view.seek(10); break;
                case "exit": leave(view,true); break;
                default: view.controls();
            }
            return true;
        }
        if (!canOpen(p)) {
            p.sendMessage("§cОткрыть реплеи можно из главного лобби или лобби BedWars.");
            return true;
        }
        UUID id=p.getUniqueId();
        if (!loading.add(id)) return true;
        if (!submit(()->{
            List<BwReplayFile> records=new ArrayList<>();
            try {
                for (Path file:BwReplayFile.recent(folder)) {
                    BwReplayFile record;
                    try { record=BwReplayFile.read(file,false); }
                    catch(IOException bad){ continue; }
                    if (record.owns(id)) records.add(record);
                    if (records.size()==21) break;
                }
            } finally { sync(()-> {
                loading.remove(id);
                if (p.isOnline() && canOpen(p)) menu(p,records);
            }); }
        })) loading.remove(id);
        return true;
    }

    private void menu(Player p,List<BwReplayFile> records) {
        Inventory inv=Bukkit.createInventory(null,27,TITLE);
        for (int i=0;i<records.size();i++) {
            BwReplayFile r=records.get(i);
            ItemStack item=new ItemStack(Material.MAP);
            ItemMeta meta=item.getItemMeta();
            meta.setDisplayName("§d"+r.arena);
            meta.setLore(Arrays.asList("§7"+r.duration()/60+" мин "+r.duration()%60+" сек",
                    "§7Игроков: §f"+r.actors.size(),"§7Победитель: §f"+(r.winner.isEmpty()?"—":r.winner),"§eОткрыть реплей"));
            item.setItemMeta(meta); inv.setItem(i,item);
        }
        if (records.isEmpty()) {
            ItemStack item=new ItemStack(Material.PAPER);
            ItemMeta meta=item.getItemMeta(); meta.setDisplayName("§7Здесь появятся твои матчи BedWars");
            item.setItemMeta(meta); inv.setItem(13,item);
        }
        p.openInventory(inv);
        menus.put(p.getUniqueId(),inv); menuRecords.put(p.getUniqueId(),records);
    }

    @EventHandler public void click(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player p=(Player)event.getWhoClicked(); UUID id=p.getUniqueId();
        if (!event.getInventory().equals(menus.get(id))) return;
        event.setCancelled(true);
        List<BwReplayFile> records=menuRecords.get(id);
        int slot=event.getRawSlot();
        if (records==null || slot<0 || slot>=records.size()) return;
        BwReplayFile record=records.get(slot);
        sync(()->{ if (canOpen(p)) {p.closeInventory(); open(p,record.id);} });
    }

    @EventHandler public void closeMenu(org.bukkit.event.inventory.InventoryCloseEvent event) {
        UUID id=event.getPlayer().getUniqueId();
        if (event.getInventory().equals(menus.get(id))) { menus.remove(id); menuRecords.remove(id); }
    }

    private void open(Player p,String replay) {
        UUID id=p.getUniqueId();
        if (viewers.size()+loading.size()>=4 || !loading.add(id)) {
            p.sendMessage("§cВсе просмотры заняты. Попробуй чуть позже."); return;
        }
        p.sendMessage("§7Загружаем реплей BedWars…");
        Path directory=worlds.resolve("apex_bw_replay_"+UUID.randomUUID().toString().replace("-",""));
        if (!submit(()->{
            try {
                BwReplayFile data=BwReplayFile.read(folder.resolve(replay+".bwr"),true);
                if (!data.owns(id) || data.frames.isEmpty()) throw new IOException("Replay is unavailable");
                BwReplayFile.unpack(folder.resolve("maps").resolve(data.map+".zip"),directory);
                if (plugin.isEnabled()) sync(()->finishOpen(p,data,directory));
                else BwReplayFile.deleteWorld(directory);
            } catch(IOException failure) {
                try { BwReplayFile.deleteWorld(directory); }
                catch (IOException cleanup) { failure.addSuppressed(cleanup); }
                sync(()->{loading.remove(id);if(p.isOnline())p.sendMessage("§cНе удалось загрузить реплей.");});
                throw failure;
            }
        })) loading.remove(id);
    }

    private void finishOpen(Player p,BwReplayFile record,Path directory) {
        loading.remove(p.getUniqueId());
        if (!p.isOnline() || !canOpen(p)) { cleanup(directory); return; }
        World world=null;
        try {
            world=Bukkit.createWorld(new WorldCreator(directory.getFileName().toString()).generateStructures(false));
            if (world==null) throw new IllegalStateException("Could not load replay world");
            BwReplayView view=new BwReplayView(p,world,directory,record);
            viewers.put(p.getUniqueId(),view);
            if (!view.enter()) leave(view,true);
        } catch(RuntimeException failure) {
            BwReplayView view=viewers.get(p.getUniqueId());
            if (view!=null) leave(view,true);
            else if(world==null || Bukkit.unloadWorld(world,false)) cleanup(directory);
            p.sendMessage("§cНе удалось открыть мир реплея.");
            plugin.getLogger().warning("BedWars replay world: "+failure);
        }
    }

    private void play() {
        for (BwReplayView view:new ArrayList<>(viewers.values())) {
            if (!view.player.isOnline() || view.player.getWorld()!=view.world) leave(view,false);
            else view.tick();
        }
    }

    @EventHandler public void quit(PlayerQuitEvent event) {
        BwReplayView view=viewers.get(event.getPlayer().getUniqueId());
        if (view!=null) leave(view,true);
        menus.remove(event.getPlayer().getUniqueId()); menuRecords.remove(event.getPlayer().getUniqueId());
    }

    private void leave(BwReplayView view,boolean teleport) {
        viewers.remove(view.player.getUniqueId());
        view.close(teleport);
        if (Bukkit.unloadWorld(view.world,false)) cleanup(view.directory);
    }

    private void cleanup(Path directory) { submit(()->BwReplayFile.deleteWorld(directory)); }

    private interface Task {void run() throws IOException;}
    private boolean submit(Task task) {
        try {
            io.execute(()->{try {task.run();} catch(IOException e){plugin.getLogger().warning("BedWars replay: "+e.getMessage());}});
            return true;
        } catch(RejectedExecutionException busy){return false;}
    }
    private void sync(Runnable task) {
        if (plugin.isEnabled()) Bukkit.getScheduler().runTask(plugin,task);
    }
}
