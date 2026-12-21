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
    private static final String ADMIN="apex.bwreplay.admin";
    private static final int PAGE_SIZE=36;

    private enum Section { OWN, ALL, WARS, SERIES }

    private static final class ReplayMenu {
        final Inventory inventory;
        final Map<Integer,Runnable> buttons=new HashMap<>();
        final boolean admin;

        ReplayMenu(String title,boolean admin) {
            inventory=Bukkit.createInventory(null,54,title);
            this.admin=admin;
        }

        void button(int slot,Material material,String name,Runnable action,String... lore) {
            ItemStack item=new ItemStack(material);
            ItemMeta meta=item.getItemMeta();
            meta.setDisplayName(name);
            meta.setLore(Arrays.asList(lore));
            item.setItemMeta(meta);
            inventory.setItem(slot,item);
            if (action!=null) buttons.put(slot,action);
        }
    }
    private final JavaPlugin plugin;
    private final Path folder, worlds, cache, skinCache;
    private final Map<IArena, Recording> recordings=new IdentityHashMap<>();
    private final Map<UUID, BwReplayView> viewers=new HashMap<>();
    private final Map<UUID, ReplayMenu> menus=new HashMap<>();
    private final Map<UUID, ReplayMenu> controls=new HashMap<>();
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
        skinCache=plugin.getDataFolder().toPath().resolveSibling("ApexSkins").resolve("skins.json");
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

    private BwReplayFile.WarRound activeRound(String arena) {
        org.bukkit.plugin.Plugin clanWars=Bukkit.getPluginManager().getPlugin("ApexClanWars");
        if (clanWars==null || !clanWars.isEnabled()) return null;
        try {
            String[] round=(String[])clanWars.getClass().getMethod("bedWarsReplayRound",String.class).invoke(clanWars,arena);
            return round==null ? null : new BwReplayFile.WarRound(Integer.parseInt(round[0]),Integer.parseInt(round[1]),round[2],round[3]);
        } catch (ReflectiveOperationException | IllegalArgumentException unavailable) {
            plugin.getLogger().fine("BedWars replay clan war context unavailable: "+unavailable.getClass().getSimpleName());
            return null;
        }
    }

    private void resolveSkins(BwReplayFile data,boolean recording) {
        try { BwReplaySkins.fillMissing(data,skinCache,recording); }
        catch (IOException unavailable) { plugin.getLogger().fine("BedWars replay skins: "+unavailable.getMessage()); }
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
            data.war=activeRound(arena.getArenaName());
        }

        void sample() {
            if (ended || data.frames.size()>=BwReplayFile.MAX_FRAMES || arena.getWorld()==null) return;
            List<String> scoreboard=new ArrayList<>();
            for (com.andrei1058.bedwars.api.arena.team.ITeam team:arena.getTeams()) {
                if (scoreboard.size()==12) break;
                String tag=team.getName();
                if (data.war!=null) {
                    if ("RED".equalsIgnoreCase(tag)) tag=data.war.red;
                    if ("BLUE".equalsIgnoreCase(tag)) tag=data.war.blue;
                }
                int members=team.getMembers().size();
                String status=members==0 ? "§c✗" : team.isBedDestroyed() ? "§f"+members : "§a✔";
                scoreboard.add(team.getColor().chat()+tag.substring(0,Math.min(tag.length(),22))+" §7· "+status);
            }
            if (data.scoreboards.isEmpty() || !data.scoreboards.lastEntry().getValue().equals(scoreboard)) {
                data.scoreboards.put(data.frames.size(),scoreboard);
            }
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
            for (TNTPrimed tnt:world.getEntitiesByClass(TNTPrimed.class)) {
                if (data.tnt.size()>=BwReplayFile.MAX_TNT) break;
                if (!tnt.isDead()) recordTnt(tnt.getEntityId(),tnt.getLocation());
            }
            data.frames.add(frame);
            changed.clear(); swings.clear(); damaged.clear();
        }

        void recordTnt(int id,Location at) {
            if (data.frames.size()>=BwReplayFile.MAX_FRAMES || data.tnt.size()>=BwReplayFile.MAX_TNT) return;
            data.tnt.add(new BwReplayFile.Tnt(data.frames.size(),id,(float)at.getX(),(float)at.getY(),(float)at.getZ()));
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
    public void explode(EntityExplodeEvent event) {
        Recording replay=recording(event.getLocation().getWorld());
        if (replay==null) return;
        if (event.getEntity() instanceof TNTPrimed) replay.recordTnt(BwReplayFile.BLAST,event.getLocation());
        for (Block block:event.blockList()) replay.change(block);
    }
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

    @EventHandler(priority=EventPriority.HIGHEST)
    public void protectReplay(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player && viewers.containsKey(event.getEntity().getUniqueId())) event.setCancelled(true);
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
            resolveSkins(r.data,true);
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
                case "timeline": timeline(view); break;
                case "players": participants(view); break;
                case "camera": view.freeCamera(); break;
                case "next": nextRound(view); break;
                case "exit": leave(view,true); break;
                default: view.controls();
            }
            return true;
        }
        if (!canOpen(p)) {
            p.sendMessage("§cОткрыть реплеи можно из главного лобби или лобби BedWars.");
            return true;
        }
        Section section=Section.OWN;
        if (args.length>0 && (args[0].equalsIgnoreCase("all") || args[0].equalsIgnoreCase("cw"))) {
            if (!p.hasPermission(ADMIN)) { p.sendMessage("§cЭтот раздел доступен администрации."); return true; }
            section=args[0].equalsIgnoreCase("cw") ? Section.WARS : Section.ALL;
        }
        browse(p,section);
        return true;
    }

    private void browse(Player p,Section section) {
        UUID id=p.getUniqueId();
        boolean admin=p.hasPermission(ADMIN);
        if (!loading.add(id)) return;
        if (!submit(()->{
            List<BwReplayFile> records=new ArrayList<>();
            try {
                Map<String,BwReplayFile.WarRound> legacy=legacyRounds();
                for (Path file:BwReplayFile.recent(folder)) {
                    BwReplayFile record;
                    try { record=BwReplayFile.read(file,false); }
                    catch(IOException bad){ continue; }
                    if (record.war==null) record.war=legacy.get(record.id);
                    if (admin || record.owns(id)) records.add(record);
                }
            } finally { sync(()-> {
                loading.remove(id);
                if (p.isOnline() && canOpen(p)) menu(p,records,section,0,0);
            }); }
        })) {
            loading.remove(id);
            p.sendMessage("§7Архив занят. Попробуй чуть позже.");
        }
    }

    private Map<String,BwReplayFile.WarRound> legacyRounds() {
        Map<String,BwReplayFile.WarRound> rounds=new HashMap<>();
        Path index=folder.resolve("clan-rounds.tsv");
        if (!Files.isRegularFile(index)) return rounds;
        try {
            for (String line:Files.readAllLines(index,java.nio.charset.StandardCharsets.UTF_8)) {
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] row=line.split("\t",-1);
                if (row.length!=5 || !row[0].matches("[0-9]+-[a-f0-9]{8}")) continue;
                try {
                    int id=Integer.parseInt(row[1]), round=Integer.parseInt(row[2]);
                    if (id>0 && round>0 && round<=100) rounds.put(row[0],new BwReplayFile.WarRound(id,round,row[3],row[4]));
                } catch (NumberFormatException ignored) { }
            }
        } catch (IOException unavailable) { plugin.getLogger().fine("BedWars replay index: "+unavailable.getMessage()); }
        return rounds;
    }

    private void menu(Player p,List<BwReplayFile> records,Section section,int series,int page) {
        UUID id=p.getUniqueId();
        boolean admin=p.hasPermission(ADMIN);
        if (!admin && section!=Section.OWN) return;
        Map<Integer,List<BwReplayFile>> wars=new LinkedHashMap<>();
        if (admin) for (BwReplayFile r:records) {
            if (r.war!=null) wars.computeIfAbsent(r.war.id,ignored->new ArrayList<>()).add(r);
        }
        List<BwReplayFile> matches=new ArrayList<>();
        switch (section) {
            case OWN: for (BwReplayFile r:records) if (r.owns(id)) matches.add(r); break;
            case ALL: matches.addAll(records); break;
            case WARS: for (List<BwReplayFile> rounds:wars.values()) matches.add(rounds.get(0)); break;
            case SERIES:
                matches.addAll(wars.getOrDefault(series,Collections.emptyList()));
                matches.sort(Comparator.comparingInt(r->r.war.round));
                break;
        }
        String title=section==Section.OWN ? "Твои реплеи" : section==Section.ALL ? "Все реплеи"
                : section==Section.WARS ? "Клановые войны" : "КВ #"+series;
        ReplayMenu menu=new ReplayMenu("§8BedWars §7· §f"+title,section!=Section.OWN);
        menu.button(2,Material.BOOK,"§fМои матчи",()->menu(p,records,Section.OWN,0,0));
        if (admin) {
            menu.button(4,Material.CHEST,"§dВсе реплеи",()->menu(p,records,Section.ALL,0,0));
            menu.button(6,Material.DIAMOND_SWORD,"§dКлановые войны",()->menu(p,records,Section.WARS,0,0));
        }
        if (matches.isEmpty()) menu.button(22,Material.PAPER,"§7Здесь пока нет записей",null);
        int pages=Math.max(1,(matches.size()+PAGE_SIZE-1)/PAGE_SIZE);
        page=Math.min(page,pages-1);
        final int current=page;
        java.text.SimpleDateFormat date=new java.text.SimpleDateFormat("dd.MM HH:mm");
        for (int i=page*PAGE_SIZE;i<Math.min(matches.size(),(page+1)*PAGE_SIZE);i++) {
            BwReplayFile r=matches.get(i);
            int slot=9+i%PAGE_SIZE;
            if (section==Section.WARS) {
                menu.button(slot,Material.PAPER,"§d"+r.war.title(),()->menu(p,records,Section.SERIES,r.war.id,0),
                        "§7Записанных раундов: §f"+wars.get(r.war.id).size(),"§eОткрыть серию");
                continue;
            }
            menu.button(slot,Material.MAP,"§d"+(r.war!=null ? "Раунд "+r.war.round+" · " : "")+r.arena,
                    ()->{p.closeInventory();open(p,r.id);},"§7"+date.format(new Date(r.created))+" §8· §7"+r.duration()/60+" мин "+r.duration()%60+" сек",
                    r.war==null?"§8Без привязки к КВ":"§d"+r.war.title(),
                    "§7Игроков: §f"+r.actors.size(),"§7Победитель: §f"+(r.winner.isEmpty()?"—":r.winner),"§eОткрыть реплей");
        }
        if (page>0) menu.button(45,Material.ARROW,"§fПредыдущая страница",()->menu(p,records,section,series,current-1));
        if (section==Section.SERIES) menu.button(49,Material.BOOK,"§fК списку КВ",()->menu(p,records,Section.WARS,0,0));
        else menu.button(49,Material.PAPER,"§7Страница "+(page+1)+" / "+pages,null);
        if (page+1<pages) menu.button(53,Material.ARROW,"§fСледующая страница",()->menu(p,records,section,series,current+1));
        p.openInventory(menu.inventory);
        menus.put(id,menu);
    }

    private void timeline(BwReplayView view) {
        ReplayMenu menu=new ReplayMenu("§8Реплей · Перемотка",false);
        menu.button(4,Material.WATCH,"§d"+BwReplayView.seconds(view.time())+" / "+BwReplayView.seconds(view.duration()),null);
        for (int i=0;i<27;i++) {
            int percent=(i*100+13)/26;
            int time=(int)(view.duration()*percent/100.0);
            Material icon=i/26.0<=view.progress()?Material.EMERALD:Material.PAPER;
            menu.button(9+i,icon,"§f"+BwReplayView.seconds(time),()->{
                view.player.closeInventory(); view.seekPercent(percent);
            },"§7Перейти к этому моменту");
        }
        menu.button(45,Material.ARROW,"§f−5 секунд",()->{view.seek(-5); timeline(view);});
        menu.button(49,Material.BARRIER,"§cЗакрыть меню",view.player::closeInventory);
        menu.button(53,Material.ARROW,"§f+5 секунд",()->{view.seek(5); timeline(view);});
        showControls(view,menu);
    }

    private void participants(BwReplayView view) {
        ReplayMenu menu=new ReplayMenu("§8Реплей · Игроки",false);
        menu.button(4,Material.COMPASS,"§dКамера игроков",null,"§7ЛКМ · лететь рядом","§7ПКМ · смотреть глазами игрока");
        for (int i=0;i<view.replay.actors.size();i++) {
            int actor=i;
            menu.button(9+i,view.active(i)?Material.SKULL_ITEM:Material.PAPER,"§f"+view.replay.actors.get(i).name,
                    ()->{view.player.closeInventory();view.target(actor,false);},
                    view.active(i)?"§aВ кадре":"§7Сейчас вне кадра");
        }
        menu.button(49,Material.FEATHER,"§dСвободная камера",()->{view.player.closeInventory();view.freeCamera();});
        showControls(view,menu);
    }

    private void showControls(BwReplayView view,ReplayMenu menu) {
        view.player.openInventory(menu.inventory);
        controls.put(view.player.getUniqueId(),menu);
    }

    @EventHandler public void replayHotbar(PlayerInteractEvent event) {
        BwReplayView view=viewers.get(event.getPlayer().getUniqueId());
        if (view==null) return;
        event.setCancelled(true);
        if (!event.getAction().name().startsWith("RIGHT_CLICK")) return;
        int slot=event.getPlayer().getInventory().getHeldItemSlot();
        sync(()->{
            if (viewers.get(view.player.getUniqueId())!=view) return;
            switch (slot) {
                case 0: view.toggle(); break;
                case 1: view.seek(-10); break;
                case 2: timeline(view); break;
                case 3: view.seek(10); break;
                case 4: participants(view); break;
                case 5: view.speed(view.player.isSneaking()); break;
                case 6: view.flight(view.player.isSneaking()); break;
                case 7: if (view.replay.war!=null) nextRound(view); break;
                case 8: leave(view,true); break;
                default: break;
            }
        });
    }

    @EventHandler public void releaseCamera(PlayerToggleSneakEvent event) {
        BwReplayView view=viewers.get(event.getPlayer().getUniqueId());
        if (view!=null && event.isSneaking() && view.following()) view.freeCamera();
    }

    @EventHandler public void moveCamera(PlayerMoveEvent event) {
        BwReplayView view=viewers.get(event.getPlayer().getUniqueId());
        if (view!=null && view.following() && !(event instanceof PlayerTeleportEvent)) event.setTo(event.getFrom());
    }

    @EventHandler public void protectReplayInventory(PlayerDropItemEvent event) {
        if (viewers.containsKey(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler public void preventReplayPickup(PlayerPickupItemEvent event) {
        if (viewers.containsKey(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler public void click(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player p=(Player)event.getWhoClicked();
        UUID id=p.getUniqueId();
        BwReplayView view=viewers.get(id);
        if (view!=null) {
            event.setCancelled(true);
            ReplayMenu control=controls.get(id);
            if (control==null || !control.inventory.equals(event.getInventory()) || event.isShiftClick()) return;
            int slot=event.getRawSlot();
            sync(()->{
                if (viewers.get(id)!=view || controls.get(id)!=control) return;
                if (event.isRightClick() && control.inventory.getTitle().endsWith("Игроки") && slot>=9 && slot<9+view.replay.actors.size()) {
                    p.closeInventory(); view.target(slot-9,true);
                } else if (event.isLeftClick() && control.buttons.containsKey(slot)) control.buttons.get(slot).run();
            });
            return;
        }
        ReplayMenu menu=menus.get(id);
        if (menu==null || !menu.inventory.equals(event.getInventory())) return;
        event.setCancelled(true);
        Runnable action=menu.buttons.get(event.getRawSlot());
        if (action!=null && event.isLeftClick() && !event.isShiftClick()) sync(()->{
            if (menus.get(id)==menu && canOpen(p) && (!menu.admin || p.hasPermission(ADMIN))) action.run();
        });
    }

    @EventHandler public void drag(org.bukkit.event.inventory.InventoryDragEvent event) {
        if (viewers.containsKey(event.getWhoClicked().getUniqueId())) { event.setCancelled(true); return; }
        ReplayMenu menu=menus.get(event.getWhoClicked().getUniqueId());
        if (menu!=null && menu.inventory.equals(event.getInventory())) event.setCancelled(true);
    }

    @EventHandler public void closeMenu(org.bukkit.event.inventory.InventoryCloseEvent event) {
        UUID id=event.getPlayer().getUniqueId();
        ReplayMenu menu=menus.get(id);
        if (menu!=null && menu.inventory.equals(event.getInventory())) menus.remove(id);
        ReplayMenu control=controls.get(id);
        if (control!=null && control.inventory.equals(event.getInventory())) controls.remove(id);
    }

    private void nextRound(BwReplayView current) {
        if (current.replay.war==null) return;
        open(current.player,null,current);
    }

    private void open(Player p,String replay) { open(p,replay,null); }

    private void open(Player p,String replay,BwReplayView current) {
        UUID id=p.getUniqueId();
        boolean admin=p.hasPermission(ADMIN);
        if ((current==null && viewers.size()+loading.size()>=4) || !loading.add(id)) {
            p.sendMessage("§cВсе просмотры заняты. Попробуй чуть позже."); return;
        }
        p.sendMessage("§7Загружаем реплей BedWars…");
        Path directory=worlds.resolve("apex_bw_replay_"+UUID.randomUUID().toString().replace("-",""));
        if (!submit(()->{
            try {
                Map<String,BwReplayFile.WarRound> legacy=legacyRounds();
                String selected=current==null?replay:nextId(current.replay,legacy,id,admin);
                if (selected==null) {
                    sync(()->{loading.remove(id); if (p.isOnline()) p.sendMessage("§7Следующей доступной записи в этой серии нет.");});
                    return;
                }
                BwReplayFile data=BwReplayFile.read(folder.resolve(selected+".bwr"),true);
                if ((!admin && !data.owns(id)) || data.frames.isEmpty()) throw new IOException("Replay is unavailable");
                if (data.war==null) data.war=legacy.get(data.id);
                fillSeriesScore(data,legacy);
                resolveSkins(data,false);
                BwReplayFile.unpack(folder.resolve("maps").resolve(data.map+".zip"),directory);
                if (plugin.isEnabled()) sync(()->finishOpen(p,data,directory,current));
                else BwReplayFile.deleteWorld(directory);
            } catch(IOException failure) {
                try { BwReplayFile.deleteWorld(directory); }
                catch (IOException cleanup) { failure.addSuppressed(cleanup); }
                sync(()->{loading.remove(id);if(p.isOnline())p.sendMessage("§cНе удалось загрузить реплей.");});
                throw failure;
            }
        })) loading.remove(id);
    }

    private String nextId(BwReplayFile current,Map<String,BwReplayFile.WarRound> legacy,UUID viewer,boolean admin) throws IOException {
        BwReplayFile next=null;
        for (Path file:BwReplayFile.recent(folder)) {
            BwReplayFile candidate;
            try { candidate=BwReplayFile.read(file,false); }
            catch (IOException unreadable) { continue; }
            if (candidate.war==null) candidate.war=legacy.get(candidate.id);
            if (candidate.war==null || candidate.war.id!=current.war.id || candidate.war.round<=current.war.round
                    || (!admin && !candidate.owns(viewer))) continue;
            if (next==null || candidate.war.round<next.war.round) next=candidate;
        }
        return next==null?null:next.id;
    }

    private void fillSeriesScore(BwReplayFile data,Map<String,BwReplayFile.WarRound> legacy) throws IOException {
        if (data.war==null) return;
        Map<Integer,String> winners=new HashMap<>();
        for (Path file:BwReplayFile.recent(folder)) {
            BwReplayFile round;
            try { round=BwReplayFile.read(file,false); }
            catch (IOException unreadable) { continue; }
            if (round.war==null) round.war=legacy.get(round.id);
            if (round.war!=null && round.war.id==data.war.id && round.war.round<data.war.round) {
                winners.putIfAbsent(round.war.round,round.winner);
            }
        }
        if (winners.size()!=data.war.round-1) return;
        int red=0,blue=0;
        for (String winner:winners.values()) {
            if (winner.equalsIgnoreCase("RED") || winner.equalsIgnoreCase(data.war.red)) red++;
            if (winner.equalsIgnoreCase("BLUE") || winner.equalsIgnoreCase(data.war.blue)) blue++;
        }
        data.seriesScore="§c"+data.war.red+" §f"+red+":"+blue+" §9"+data.war.blue;
    }

    private void finishOpen(Player p,BwReplayFile record,Path directory,BwReplayView current) {
        loading.remove(p.getUniqueId());
        boolean validContext=current==null?canOpen(p):viewers.get(p.getUniqueId())==current && p.getWorld()==current.world;
        if (!p.isOnline() || !validContext || (!record.owns(p.getUniqueId()) && !p.hasPermission(ADMIN))) { cleanup(directory); return; }
        World world=null;
        try {
            world=Bukkit.createWorld(new WorldCreator(directory.getFileName().toString()).generateStructures(false));
            if (world==null) throw new IllegalStateException("Could not load replay world");
            Location returnTo=current==null?p.getLocation():current.returnTo;
            if (current!=null) {
                p.closeInventory();
                current.close(false);
                viewers.remove(p.getUniqueId());
            }
            BwReplayView view=new BwReplayView(p,world,directory,record,returnTo);
            viewers.put(p.getUniqueId(),view);
            if (!view.enter()) {
                p.teleport(returnTo);
                leave(view,true);
            }
            if (current!=null && Bukkit.unloadWorld(current.world,false)) cleanup(current.directory);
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
            else if (!view.replay.owns(view.player.getUniqueId()) && !view.player.hasPermission(ADMIN)) leave(view,true);
            else view.tick();
        }
    }

    @EventHandler public void quit(PlayerQuitEvent event) {
        BwReplayView view=viewers.get(event.getPlayer().getUniqueId());
        if (view!=null) leave(view,true);
        menus.remove(event.getPlayer().getUniqueId());
        controls.remove(event.getPlayer().getUniqueId());
    }

    private void leave(BwReplayView view,boolean teleport) {
        viewers.remove(view.player.getUniqueId());
        if (controls.remove(view.player.getUniqueId())!=null) view.player.closeInventory();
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
