package ru.mcapex.rift;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.*;
import org.bukkit.scoreboard.*;
import org.bukkit.util.Vector;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import net.minecraft.server.v1_8_R3.ChatComponentText;
import net.minecraft.server.v1_8_R3.PacketPlayOutChat;
import net.minecraft.server.v1_8_R3.PacketPlayOutTitle;
import java.io.*;
import java.util.*;

public class ApexRift extends JavaPlugin implements Listener,CommandExecutor {
    static final String P="§d§lGemRush §8» §f";
    RiftTactics tactics;PhantomPearls pearls;Arena arena;RestoreStore restores;RiftInput inputs;RiftRoles roles;Bushes bushes;BattleFeedback feedback;MatchBar matchBar;
    final Map<UUID,Fighter> fighters=new LinkedHashMap<UUID,Fighter>();
    final Map<UUID,Hero> choices=new HashMap<UUID,Hero>();
    final Map<Integer,LinkedHashSet<UUID>> queues=new HashMap<Integer,LinkedHashSet<UUID>>();
    final List<Match> matches=new ArrayList<Match>();
    final Set<UUID> returning=new HashSet<UUID>();
    final Set<UUID> gameLobby=new HashSet<UUID>(),confirmedClasses=new HashSet<UUID>();
    final Map<UUID,Integer> teamChoices=new HashMap<UUID,Integer>();
    final Map<UUID,Integer> selectedQueues=new HashMap<UUID,Integer>();
    private final Map<UUID,GameMode> builders=new HashMap<UUID,GameMode>();
    private final List<Location> lobbies=new ArrayList<Location>();
    private int clock;
    int now(){return clock;}
    private static final int[] TEAM_SIZES={2,3,4};
    private static final int[] CLASS_SLOTS={9,10,11,12,13,14,15,16,17,19,20,21};
    static final class Fighter {
        final Player p;final Match match;final int team,index;final Hero hero;
        boolean customKnockback;int knockbackAt;
        int gems,kills,charge,attackAt,skillAt,shieldUntil,respawnAt,lastHurt,lastRegen,dashUntil,revealUntil,lastAction;
        int invisibleUntil,hintUntil;String hint;
        final Set<UUID> dashed=new HashSet<UUID>();Scoreboard board;
        Fighter(Player p,Match m,int team,int index,Hero hero){this.p=p;match=m;this.team=team;this.index=index;this.hero=hero;}
        boolean alive(){return respawnAt==0;}
    }
    static final class Crystal {
        final Item item;final int amount,ready;
        Crystal(Item item,int amount,int ready){this.item=item;this.amount=amount;this.ready=ready;}
    }
    static final class Shot {
        final Fighter owner;Location point;final Vector step;int life;
        final double damage;final boolean explosive;final RiftFireball visual;
        Shot(Fighter owner,Location point,Vector step,int life,double damage,boolean explosive,RiftFireball visual){
            this.owner=owner;this.point=point;this.step=step;this.life=life;this.damage=damage;this.explosive=explosive;this.visual=visual;
        }
    }
    static final class Match {
        final int arenaId;final Round rules=new Round();final List<Fighter> players=new ArrayList<Fighter>();
        final List<Crystal> crystals=new ArrayList<Crystal>();final List<Shot> shots=new ArrayList<Shot>();
        int startAt,endAt,gemAt;boolean ended,started;
        Match(int id){arenaId=id;}
        int total(int team){int n=0;for(Fighter f:players)if(f.team==team)n+=f.gems;return n;}
    }
    static final class Menu implements InventoryHolder {
        Inventory inventory;boolean classes=true;
        public Inventory getInventory(){return inventory;}
    }
    private RiftLobbyDisplays lobbyDisplays;

    @Override public void onEnable(){
        try{
            getDataFolder().mkdirs();
            File ownership=new File(getDataFolder(),"arena-owned");
            if(!ownership.exists()&&new File(Bukkit.getWorldContainer(),Arena.WORLD).exists())
                throw new IOException("World apex_rift already exists without ownership marker; refusing to overwrite");
            restores=new RestoreStore(this);
            File layoutFile=new File(getDataFolder(),"arena-layout.yml");
            YamlConfiguration layout=YamlConfiguration.loadConfiguration(layoutFile);
            boolean initial=!ownership.exists();
            arena=new Arena(initial,!layout.getBoolean("waiting-built",false));
            layout.set("waiting-built",true);layout.save(layoutFile);
            if(!ownership.exists())ownership.createNewFile();
            for(Entity e:arena.world.getEntities()){
                if(e instanceof Bat||e instanceof Wolf||e instanceof IronGolem||e instanceof Item||e instanceof Snowball||e instanceof EnderPearl||e instanceof Fireball||(e instanceof ArmorStand&&e.getCustomName()!=null&&e.getCustomName().startsWith("§dМетка ")))e.remove();
            }
            for(int size:TEAM_SIZES)queues.put(size,new LinkedHashSet<UUID>());
            loadLobbies();tactics=new RiftTactics(this);pearls=new PhantomPearls(this);roles=new RiftRoles(this);bushes=new Bushes(this);feedback=new BattleFeedback(this);matchBar=new MatchBar(this);
            inputs=new RiftInput(this,p->{Fighter f=fighters.get(p.getUniqueId());if(ready(f))ultimate(f);});
            for(Player p:Bukkit.getOnlinePlayers())inputs.inject(p);
            getCommand("rift").setExecutor(this);Bukkit.getPluginManager().registerEvents(this,this);
            Bukkit.getScheduler().runTaskTimer(this,()->tick(),1,1);
            try {
                RiftQueueNpc.register(this);
            } catch (ReflectiveOperationException incompatibleCitizens) {
                getLogger().warning("GemRush queue NPCs are unavailable: " + incompatibleCitizens);
            }
            lobbyDisplays = new RiftLobbyDisplays(this, arena.lobby);
            lobbyDisplays.start();
            getLogger().info("RIFT_READY: 8 protected arenas, 12 heroes, queues 2v2/3v3/4v4");
        }catch(Exception e){getLogger().severe("Rift disabled safely: "+e);Bukkit.getPluginManager().disablePlugin(this);}
    }
    @Override public void onDisable(){
        if(lobbyDisplays!=null)lobbyDisplays.close();
        for(Match m:new ArrayList<Match>(matches))finish(m,-1,"Перезапуск режима");
        for(Match m:new ArrayList<Match>(matches))close(m);
        if(restores!=null)for(Player p:Bukkit.getOnlinePlayers()){
            if(inputs!=null)inputs.active(p.getUniqueId(),false);restores.restore(p);
        }
        for(UUID id:new ArrayList<UUID>(builders.keySet())){Player p=Bukkit.getPlayer(id);if(p!=null)buildOff(p);}
        fighters.clear();queues.clear();gameLobby.clear();confirmedClasses.clear();selectedQueues.clear();teamChoices.clear();if(tactics!=null)tactics.unregister();if(inputs!=null)inputs.close();
    }
    private void loadLobbies(){
        File config=new File(getDataFolder().getParentFile(),"ApexTierTests/config.yml");
        YamlConfiguration cfg=YamlConfiguration.loadConfiguration(config);
        for(String key:new String[]{"hub.hub","hub.duels","hub.bedwars"}){
            String[] v=cfg.getString(key,"").split(":");
            try{World w=Bukkit.getWorld(v[0]);if(w!=null&&v.length>=4)lobbies.add(new Location(w,Double.parseDouble(v[1]),Double.parseDouble(v[2]),Double.parseDouble(v[3])));}
            catch(RuntimeException ignored){}
        }
        if(lobbies.isEmpty())lobbies.add(Bukkit.getWorlds().get(0).getSpawnLocation());
    }
    private boolean inLobby(Player p){
        for(Location l:lobbies)if(p.getWorld()==l.getWorld()&&p.getLocation().distanceSquared(l)<200*200)return true;
        return false;
    }
    private boolean queued(UUID id){for(Set<UUID> q:queues.values())if(q.contains(id))return true;return false;}
    private void unqueue(UUID id){for(Set<UUID> q:queues.values())q.remove(id);}
    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){
        if(args.length>0&&args[0].equalsIgnoreCase("admin")){
            if(!sender.hasPermission("apexrift.admin"))return true;
            if(args.length>1&&args[1].equalsIgnoreCase("build")){
                if(!(sender instanceof Player)){
                    if(args.length>2&&args[2].equalsIgnoreCase("off")){
                        for(UUID id:new ArrayList<UUID>(builders.keySet())){Player builder=Bukkit.getPlayer(id);if(builder!=null){buildOff(builder);builder.sendMessage(P+"Строительство выключено администратором. Карта сохранена.");}else builders.remove(id);}
                        arena.world.save();sender.sendMessage(P+"Строительство выключено. Запуск матчей разблокирован.");
                    }else sender.sendMessage("/gemrush admin build off — завершить строительство карты");
                    return true;
                }
                Player builder=(Player)sender;
                if(args.length>2&&args[2].equalsIgnoreCase("off")){buildOff(builder);builder.sendMessage(P+"Строительство выключено. Карта сохранена.");arena.world.save();return true;}
                if(!matches.isEmpty()||fighters.containsKey(builder.getUniqueId())||gameLobby.contains(builder.getUniqueId())){builder.sendMessage(P+"Сначала завершите матчи и выйдите из очереди.");return true;}
                if(!builders.containsKey(builder.getUniqueId()))builders.put(builder.getUniqueId(),builder.getGameMode());
                builder.setGameMode(GameMode.CREATIVE);
                builder.sendMessage(P+"§dСтроительство включено. §fМожно менять блоки в apex_rift. Выключить: §d/gemrush admin build off");
                return true;
            }
            if(args.length>1&&args[1].equalsIgnoreCase("stop"))for(Match m:new ArrayList<Match>(matches))finish(m,-1,"Остановлено администратором");
            else if(args.length>1&&args[1].equalsIgnoreCase("start")){
                boolean ok=false;
                for(int size:TEAM_SIZES)if(queues.get(size).size()>=2){ok=start(size,true);if(ok)break;}
                sender.sendMessage(P+(ok?"Тестовый матч запущен.":"Нужны хотя бы два игрока в одной очереди и свободная арена."));
            }else sender.sendMessage(P+"Матчей: "+matches.size()+"; бойцов: "+fighters.size()+"; 4×4: "+queues.get(4).size()+"; 2×2: "+queues.get(2).size()+"; 3×3: "+queues.get(3).size()+"; строительство: "+builders.size()+(builders.isEmpty()?"":" (запуск заблокирован; /gemrush admin build off)"));
            return true;
        }
        if(!(sender instanceof Player)){sender.sendMessage("/gemrush admin status|start|stop");return true;}
        Player p=(Player)sender;
        if(args.length>0&&(args[0].equalsIgnoreCase("leave")||args[0].equalsIgnoreCase("exit"))){leave(p);return true;}
        if(fighters.containsKey(p.getUniqueId())){p.sendMessage(P+"Вы уже в матче. Выход: §d/l");return true;}
        if(returning.contains(p.getUniqueId())||(!gameLobby.contains(p.getUniqueId())&&restores.pending(p.getUniqueId()))){
            restores.restore(p);p.sendMessage(P+"Сначала завершаем возврат из предыдущего матча.");return true;
        }
        if(!gameLobby.contains(p.getUniqueId())&&!inLobby(p)){p.sendMessage(P+"Выйдите в лобби перед входом в GemRush: §d/hub");return true;}
        if(args.length>0&&args[0].equalsIgnoreCase("join")){
            if(args.length!=2||!args[1].matches("[2-4]")){p.sendMessage(P+"Доступны форматы 2×2, 3×3 и 4×4.");return true;}
            enterLobby(p,Integer.parseInt(args[1]));
        }else if(gameLobby.contains(p.getUniqueId()))menu(p);else enterLobby(p,0);
        return true;
    }
    private void buildOff(Player p){GameMode old=builders.remove(p.getUniqueId());if(old!=null)p.setGameMode(old);}
    void enterLobby(Player p,int size){
        buildOff(p);UUID id=p.getUniqueId();
        if((size!=0&&!queues.containsKey(size))||fighters.containsKey(id)||returning.contains(id))return;
        boolean arriving=!gameLobby.contains(id);
        if(arriving){
            if(restores.pending(id)||!inLobby(p))return;
            if(!inputs.ready(id)){p.sendMessage(P+"Управление ещё подключается. Попробуйте через секунду.");return;}
            try{restores.capture(p);}catch(IOException e){p.sendMessage(P+"Не удалось сохранить инвентарь. Вход отменён.");return;}
            gameLobby.add(id);inputs.active(id,false);
        }
        unqueue(id);teamChoices.remove(id);confirmedClasses.remove(id);
        if(size==0)selectedQueues.remove(id);else selectedQueues.put(id,size);
        if(arriving&&!p.teleport(waitingSpawn(p))){leave(p);return;}
        waitingKit(p);
        if(size==0)p.sendMessage(P+"Зимнее лобби. Выберите очередь через звезду или NPC.");
        else p.sendMessage(P+"Формат §d"+size+"×"+size+"§f выбран. Откройте предмет «Класс и команда», чтобы встать в очередь.");
    }
    int teamCount(int size,int side,UUID except){
        int count=0;
        for(UUID id:gameLobby)if(!id.equals(except)&&Objects.equals(selectedQueues.get(id),size)&&Objects.equals(teamChoices.get(id),side))count++;
        return count;
    }
    boolean selectTeam(Player p,int side){
        UUID id=p.getUniqueId();Integer size=selectedQueues.get(id);
        if(!gameLobby.contains(id)||size==null||side< -1||side>1)return false;
        if(side>=0&&teamCount(size,side,id)>=size){p.sendMessage(P+"В этой команде уже заняты все места. Выберите другую или авто.");return false;}
        if(side<0)teamChoices.remove(id);else teamChoices.put(id,side);
        refreshTeamMenus();
        p.sendMessage(P+"Команда: "+(side<0?"§fАвтоматически":team(side))+"§f. Изменить: §d/gemrush");
        return true;
    }
    int[] assignTeams(List<UUID> selected){
        int capacity=selected.size()/2;int[] assigned=new int[selected.size()],counts=new int[2];Arrays.fill(assigned,-1);
        for(int i=0;i<assigned.length;i++){
            Integer side=teamChoices.get(selected.get(i));if(side==null)continue;
            if(++counts[side]>capacity)return null;assigned[i]=side;
        }
        for(int i=0;i<assigned.length;i++)if(assigned[i]<0){int side=counts[0]<=counts[1]?0:1;assigned[i]=side;counts[side]++;}
        return assigned;
    }
    void selectHero(Player p,Hero hero){
        UUID id=p.getUniqueId();if(!gameLobby.contains(id))return;
        choices.put(id,hero);confirmedClasses.add(id);waitingKit(p);
        join(p,selectedQueues.get(id));
    }
    void join(Player p,int size){
        UUID id=p.getUniqueId();
        if(!gameLobby.contains(id)||!confirmedClasses.contains(id)||!restores.pending(id))return;
        unqueue(id);selectedQueues.put(id,size);queues.get(size).add(id);p.closeInventory();
        p.sendMessage(P+"Класс: §d"+hero(p).title+"§f. Подбор "+size+"×"+size+". Можно бегать по карте. §d/gemrush §f— сменить класс, §d/l §f— выйти.");
        announceQueue(size);
    }
    private Location waitingSpawn(Player p){int h=p.getUniqueId().hashCode();return arena.spawn(2,h&1,Math.floorMod(h,3));}
    private void waitingKit(Player p){
        inputs.active(p.getUniqueId(),false);
        p.closeInventory();p.setGameMode(GameMode.ADVENTURE);p.setFlying(false);p.setAllowFlight(false);p.setWalkSpeed(0.23f);
        p.setMaxHealth(20);p.setHealth(20);p.setFoodLevel(20);p.setSaturation(20);
        for(PotionEffect effect:p.getActivePotionEffects())p.removePotionEffect(effect.getType());
        p.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION,Integer.MAX_VALUE,0,true,false));
        p.getInventory().clear();p.getInventory().setArmorContents(null);
        p.getInventory().setItem(0,item(Material.NETHER_STAR,"§dВыбрать очередь","§7ПКМ · 2×2 / 3×3 / 4×4"));
        if(selectedQueues.containsKey(p.getUniqueId()))
            p.getInventory().setItem(4,item(Material.BOOK,"§dКласс и команда","§7ПКМ · открыть выбор класса и команды"));
        p.getInventory().setItem(8,item(Material.COMPASS,"§dСменить лобби","§7ПКМ · вернуться в предыдущее лобби"));
        p.setLevel(0);p.setExp(0);p.updateInventory();
    }
    Hero hero(Player p){Hero h=choices.get(p.getUniqueId());return h==null?Hero.BRUTE:h;}
    private void announceQueue(int size){
        Set<UUID> q=queues.get(size);
        int capacity=size*2;
        String status="";
        if(!builders.isEmpty())status=" §8· §eСтроительство карты: ждём администратора";
        else if(q.size()>=capacity&&availableArena()<0)status=" §8· §7Ждём свободную арену";
        else if(q.size()>=capacity&&assignTeams(new ArrayList<UUID>(q).subList(0,capacity))==null)status=" §8· §eВыберите разные команды или автовыбор";
        int position=0;
        for(UUID id:q){Player p=Bukkit.getPlayer(id);position++;
            if(p!=null)action(p,"§dGemRush "+size+"×"+size+" §8· §f"+Math.min(q.size(),capacity)+"/"+capacity
                +(q.size()>capacity?" §8· §7Ещё в очереди: "+(q.size()-capacity):"")
                +(position>capacity?" §8· §7Следующий матч":"")+status+" §8· §7/l — выйти");
        }
    }
    void leave(Player p){
        unqueue(p.getUniqueId());gameLobby.remove(p.getUniqueId());confirmedClasses.remove(p.getUniqueId());selectedQueues.remove(p.getUniqueId());teamChoices.remove(p.getUniqueId());Fighter f=fighters.get(p.getUniqueId());
        if(f!=null){finish(f.match,1-f.team,p.getName()+" вышел из матча");close(f.match);}
        else if(restores.pending(p.getUniqueId())){inputs.active(p.getUniqueId(),false);restores.restore(p);}
        else p.sendMessage(P+"Вы вышли из очереди.");
    }
    private ItemStack item(Material type,String name,String... lines){
        ItemStack i=new ItemStack(type);ItemMeta meta=i.getItemMeta();meta.setDisplayName(name);meta.setLore(Arrays.asList(lines));i.setItemMeta(meta);return i;
    }
    private void entryMenu(Player p){
        Menu holder=new Menu();holder.classes=false;
        Inventory inv=Bukkit.createInventory(holder,27,"§8GemRush · выбор очереди");holder.inventory=inv;
        inv.setItem(4,item(Material.EMERALD,"§f§lGemRush","§7Соберите 10 кристаллов и удержите 15 секунд.","§7Матч до 10 минут. Смерть роняет кристаллы.","§7Класс выберете после входа в лобби игры."));
        inv.setItem(11,item(Material.IRON_SWORD,"§f§l2×2","§7Выбрать формат","§7В подборе: §f"+queues.get(2).size()));
        inv.setItem(13,item(Material.WOOL,"§f§l3×3","§7Выбрать формат","§7В подборе: §f"+queues.get(3).size()));
        inv.setItem(15,item(Material.WOOL,"§d§l4×4","§7Выбрать формат","§7В подборе: §f"+queues.get(4).size()));
        inv.setItem(26,item(Material.ARROW,"§7Закрыть"));p.openInventory(inv);
    }
    private void menu(Player p){
        if(!gameLobby.contains(p.getUniqueId())){enterLobby(p,0);return;}
        if(!selectedQueues.containsKey(p.getUniqueId())){entryMenu(p);return;}
        Menu holder=new Menu();Inventory inv=Bukkit.createInventory(holder,54,"§8GemRush · выберите класс");holder.inventory=inv;
        int size=selectedQueues.get(p.getUniqueId());
        inv.setItem(4,item(Material.EMERALD,"§f§lОчередь "+size+"×"+size+" · выберите класс","§7Выберите команду, затем класс.","§7Меч и лук — обычное управление.","§7Способности: ПКМ (лук: ЛКМ), ульта: Q.","§7После выбора начнётся подбор соперников."));
        for(Hero h:Hero.values()){
            boolean chosen=confirmedClasses.contains(p.getUniqueId())&&hero(p)==h;
            inv.setItem(CLASS_SLOTS[h.ordinal()],item(h.item,(chosen?"§d§l✓ ":"§f")+h.title,"§7Здоровье: §f"+h.health/2+" ❤","§7Атака: §f"+h.attack,(h==Hero.ARCHER?"§7Способность: §f":"§7ПКМ: §f")+h.skill,"§7Q: §f"+h.ultimate,chosen?"§dВыбран":"§7Выбрать класс и встать в подбор"));
        }
        teamItems(p,inv,size);
        inv.setItem(49,item(Material.BARRIER,"§cВыйти в главное лобби"));inv.setItem(53,item(Material.ARROW,"§7Закрыть"));
        p.openInventory(inv);
    }
    private void teamItems(Player p,Inventory inv,int size){
        for(int side=-1;side<2;side++){
            List<String> names=new ArrayList<String>();
            for(UUID id:gameLobby)if(Objects.equals(selectedQueues.get(id),size)&&Objects.equals(teamChoices.get(id),side<0?null:side)){
                Player member=Bukkit.getPlayer(id);if(member!=null)names.add(member.getName());
            }
            Collections.sort(names,String.CASE_INSENSITIVE_ORDER);
            boolean chosen=Objects.equals(teamChoices.get(p.getUniqueId()),side<0?null:side);
            List<String> lore=new ArrayList<String>();
            lore.add(side<0?"§7Распределение по свободным местам":"§7Занято мест: §f"+names.size()+"/"+size);
            lore.add(" ");lore.add(side<0?"§7Без выбранной команды:":"§7Игроки команды:");
            if(names.isEmpty())lore.add("§8Пока никого");
            for(String name:names)lore.add((name.equals(p.getName())?"§d":"§f")+"• "+name+(name.equals(p.getName())?" §7(вы)":""));
            lore.add(" ");lore.add(chosen?"§d✓ Выбрано":side>=0&&names.size()>=size?"§8Команда заполнена":"§7Нажмите, чтобы выбрать");
            ItemStack icon=item(side<0?Material.COMPASS:Material.WOOL,(side<0?"§fАвтоматически":team(side))+(chosen?" §l✓":""),lore.toArray(new String[0]));
            if(side>=0)icon.setDurability((short)(side==0?14:11));
            inv.setItem(side<0?40:side==0?38:42,icon);
        }
    }
    private void refreshTeamMenus(){
        for(UUID id:gameLobby){
            Player p=Bukkit.getPlayer(id);Integer size=selectedQueues.get(id);if(p==null||size==null)continue;
            Inventory inv=p.getOpenInventory().getTopInventory();
            if(inv.getHolder() instanceof Menu&&((Menu)inv.getHolder()).classes)teamItems(p,inv,size);
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void mainMenu(InventoryOpenEvent e){
        if(e.getInventory().getSize()!=27)return;
        String title=ChatColor.stripColor(e.getInventory().getTitle());
        int slot=title.equals("Выбор лобби")?22:-1;
        if(slot>=0&&e.getInventory().getItem(slot)==null)
            e.getInventory().setItem(slot,item(Material.EMERALD,"§d§lGemRush","§7Кристаллы · классы · 2×2 / 3×3 / 4×4","§8apexrift:lobby"));
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void click(InventoryClickEvent e){
        if(!(e.getWhoClicked() instanceof Player))return;Player p=(Player)e.getWhoClicked();
        if(e.getInventory().getHolder() instanceof Menu){
            e.setCancelled(true);if(e.getRawSlot()<0||e.getRawSlot()>=e.getInventory().getSize())return;
            int slot=e.getRawSlot();Menu holder=(Menu)e.getInventory().getHolder();
            if(!holder.classes){
                if(slot==11||slot==13||slot==15){int size=(slot-11)/2+2;Bukkit.getScheduler().runTask(this,()->enterLobby(p,size));}
                else if(slot==26)Bukkit.getScheduler().runTask(this,p::closeInventory);
                return;
            }
            int heroIndex=-1;for(int n=0;n<CLASS_SLOTS.length;n++)if(CLASS_SLOTS[n]==slot)heroIndex=n;
            if(slot==38||slot==40||slot==42){int side=slot==38?0:slot==42?1:-1;Bukkit.getScheduler().runTask(this,()->{if(gameLobby.contains(p.getUniqueId())){selectTeam(p,side);menu(p);}});}
            else if(heroIndex>=0){Hero selected=Hero.values()[heroIndex];Bukkit.getScheduler().runTask(this,()->selectHero(p,selected));}
            else if(slot==49)Bukkit.getScheduler().runTask(this,()->{leave(p);p.closeInventory();});
            else if(slot==53)Bukkit.getScheduler().runTask(this,p::closeInventory);
        }else if(fighters.containsKey(p.getUniqueId())||gameLobby.contains(p.getUniqueId()))e.setCancelled(true);
        else if((e.getRawSlot()==22||e.getRawSlot()==4)&&e.getInventory().getSize()==27){
            ItemStack current=e.getCurrentItem();
            if(current!=null&&current.hasItemMeta()&&current.getItemMeta().hasLore()&&current.getItemMeta().getLore().contains("§8apexrift:lobby")){
                e.setCancelled(true);Bukkit.getScheduler().runTask(this,()->menu(p));
            }
        }
    }
    @EventHandler public void drag(InventoryDragEvent e){if(e.getInventory().getHolder() instanceof Menu||fighters.containsKey(e.getWhoClicked().getUniqueId())||gameLobby.contains(e.getWhoClicked().getUniqueId()))e.setCancelled(true);}
    private int availableArena(){for(int id:Arena.MATCH_ARENAS){boolean used=false;for(Match m:matches)if(m.arenaId==id)used=true;if(!used)return id;}return -1;}
    boolean start(int size,boolean force){
        if(!builders.isEmpty())return false;
        LinkedHashSet<UUID> q=queues.get(size);
        if(q==null)return false;
        for(UUID id:new ArrayList<UUID>(q)){Player p=Bukkit.getPlayer(id);if(p==null||p.getWorld()!=arena.lobby||!confirmedClasses.contains(id)){q.remove(id);if(p!=null)leave(p);}}
        int count=force?Math.min(size*2,q.size()/2*2):size*2;
        if(q.size()<count||count<2)return false;int id=availableArena();if(id<0)return false;
        arena.refreshSpawns();bushes.refresh();
        Match m=new Match(id);m.startAt=clock+100;m.gemAt=m.startAt+(count==2?Balance.crystalInterval(count,0):40);
        List<UUID> selected=new ArrayList<UUID>(q).subList(0,count);
        int[] teams=assignTeams(selected);if(teams==null)return false;int[] slots=new int[2];
        try{
            for(int i=0;i<count;i++){
                Player p=Bukkit.getPlayer(selected.get(i));if(!restores.pending(p.getUniqueId()))restores.capture(p);
                Fighter f=new Fighter(p,m,teams[i],slots[teams[i]]++,hero(p));m.players.add(f);fighters.put(p.getUniqueId(),f);inputs.active(p.getUniqueId(),true);
            }
            matches.add(m);roles.cages(m);
            for(Fighter f:m.players){
                q.remove(f.p.getUniqueId());gameLobby.remove(f.p.getUniqueId());confirmedClasses.remove(f.p.getUniqueId());selectedQueues.remove(f.p.getUniqueId());teamChoices.remove(f.p.getUniqueId());
                if(!f.p.teleport(arena.spawn(id,f.team,f.index)))throw new IllegalStateException("Arena teleport cancelled for "+f.p.getName());
                spawn(f);
                f.p.sendMessage(P+"§f"+f.hero.title+" §8· §7Команда "+team(f.team)+"§7. 10 кристаллов + 15 секунд удержания.");
                f.p.sendMessage(f.hero==Hero.ARCHER?"§7ПКМ §fнатянуть лук и отпустить §8│ §7ЛКМ §fтройной залп §8│ §7Q §fпробивающая стрела":"§7ЛКМ §fатака §8│ §7ПКМ §f"+f.hero.skill+" §8│ §7Q §f"+f.hero.ultimate);
                if(f.hero==Hero.PHANTOM)f.p.sendMessage("§dФантом: §fПКМ — бросок жемчуга: телепортация при попадании. Скорость +20%. §dQ §f— невидимость на 5 секунд. Атака или полученный урон раскрывают вас.");
                f.p.sendMessage("§7Смерть роняет кристаллы. §cВыход завершает матч в пользу противника.");
            }
            return true;
        }catch(Exception e){getLogger().warning("Rift match start failed safely: "+e);m.ended=true;close(m);return false;}
    }
    private void spawn(Fighter f){
        Player p=f.p;f.respawnAt=0;f.shieldUntil=clock+40;f.dashUntil=0;f.dashed.clear();
        inputs.active(p.getUniqueId(),true);
        p.closeInventory();p.setGameMode(GameMode.ADVENTURE);p.setAllowFlight(false);p.setFlying(false);p.setWalkSpeed(0.23f);
        p.setMaxHealth(f.hero.health);p.setHealth(f.hero.health);f.lastHurt=clock;f.lastRegen=clock;p.setFoodLevel(20);p.setSaturation(20);
        for(PotionEffect effect:p.getActivePotionEffects())p.removePotionEffect(effect.getType());
        p.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION,Integer.MAX_VALUE,0,true,false));
        if(f.hero==Hero.PHANTOM)p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED,Integer.MAX_VALUE,0,true,false));
        if(f.hero==Hero.BRUTE)p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW,Integer.MAX_VALUE,0,true,false));
        tactics.spawned(f);
        p.setFireTicks(0);p.setFallDistance(0);p.setNoDamageTicks(0);p.setVelocity(new Vector());
        p.teleport(arena.spawn(f.match.arenaId,f.team,f.index));f.invisibleUntil=0;f.hintUntil=0;
        p.getInventory().clear();p.getInventory().setArmorContents(null);
        p.getInventory().setItem(0,item(f.hero.item,"§f§l"+f.hero.title,"§7Атака — "+f.hero.attack,(f.hero==Hero.ARCHER?"§7Способность — ":"§7ПКМ — ")+f.hero.skill,"§7Q — "+f.hero.ultimate));
        ItemStack helmet=new ItemStack(Material.LEATHER_HELMET);
        org.bukkit.inventory.meta.LeatherArmorMeta armor=(org.bukkit.inventory.meta.LeatherArmorMeta)helmet.getItemMeta();
        armor.setColor(f.team==0?Color.RED:Color.BLUE);helmet.setItemMeta(armor);p.getInventory().setHelmet(helmet);
        if(f.hero==Hero.ARCHER)p.getInventory().setItem(9,new ItemStack(Material.ARROW,64));
        inputs.lock(p);p.setLevel(0);p.setExp(0);p.updateInventory();
        if(f.board==null)createBoard(f);
    }
    private void tick(){
        clock++;
        if(clock%20==0){
            for(int size:TEAM_SIZES){
                for(UUID id:new ArrayList<UUID>(queues.get(size))){Player p=Bukkit.getPlayer(id);if(p==null||p.getWorld()!=arena.lobby){unqueue(id);inputs.active(id,false);if(p!=null)restores.restore(p);}}
                announceQueue(size);while(queues.get(size).size()>=size*2&&start(size,false)){}
            }
        }
        if(clock%20==0)refreshTeamMenus();
        if(clock%20==0)for(UUID id:gameLobby)if(!confirmedClasses.contains(id)){Player p=Bukkit.getPlayer(id);if(p!=null)action(p,selectedQueues.containsKey(id)?"§dКласс и команда §8· §fкнига в инвентаре":"§dВыберите очередь §8· §fзвезда или NPC");}
        if(clock%100==0)for(Player p:Bukkit.getOnlinePlayers())if(!fighters.containsKey(p.getUniqueId())&&!gameLobby.contains(p.getUniqueId())&&restores.pending(p.getUniqueId()))restores.restore(p);
        for(Match m:new ArrayList<Match>(matches)){
            if(m.ended){if(clock>=m.endAt)close(m);continue;}
            if(clock<m.startAt){roles.tick(m);if(clock%20==0)for(Fighter f:m.players)action(f.p,"§fНачало через §d"+((m.startAt-clock+19)/20)+" §8· §7"+f.hero.title);continue;}
            if(!m.started){m.started=true;for(Fighter f:m.players){title(f.p,"§d§lGEMRUSH","§fСобирайте кристаллы!");f.shieldUntil=clock+40;}crystal(m,arena.center(m.arenaId),2);}
            for(Fighter f:m.players){
                if(!f.p.isOnline()){finish(m,1-f.team,"Игрок отключился");break;}
                if(!f.alive()){if(clock>=f.respawnAt)spawn(f);else if(clock%10==0)action(f.p,"§7Возрождение через §f"+((f.respawnAt-clock+19)/20));continue;}
                if(!arena.inside(m.arenaId,f.p.getLocation())){die(f,null);continue;}
                if(f.dashUntil>clock){
                    bushes.destroy(m,f.p.getLocation(),1.25);
                    Vector dir=flatDirection(f.p).multiply(0.8);
                    if(free(f.p.getLocation().clone().add(dir)))f.p.setVelocity(dir);else f.dashUntil=0;
                    for(Fighter target:m.players)if(target.team!=f.team&&target.alive()&&!f.dashed.contains(target.p.getUniqueId())&&target.p.getLocation().distanceSquared(f.p.getLocation())<5){
                        f.dashed.add(target.p.getUniqueId());hit(f,target,Balance.BRUTE_DASH,0.65);
                    }
                }
                double regeneration=Balance.passive(f.p.getHealth(),f.hero.health,clock,f.lastHurt,f.lastRegen,bushes.covered(f.p.getLocation())&&clock-f.lastAction>=60);
                if(regeneration>0){f.p.setHealth(f.p.getHealth()+regeneration);f.lastRegen=clock;}
                if(clock%10==0){f.p.setFoodLevel(20);action(f.p,clock<f.hintUntil?f.hint:hud(f));}
            }
            if(m.ended)continue;
            roles.tick(m);tactics.tick(m);pearls.tick(m);bushes.tick(m);collect(m);shots(m);feedback.tick(m);matchBar.tick(m);
            if(clock>=m.gemAt){crystal(m,arena.center(m.arenaId),1);m.gemAt=clock+Balance.crystalInterval(m.players.size(),m.rules.seconds);}
            if(clock>m.startAt&&(clock-m.startAt)%20==0){
                int previous=m.rules.holding;m.rules.tick(m.total(0),m.total(1));
                if(previous!=m.rules.holding&&m.rules.holding>=0){
                    broadcast(m,"Команда "+team(m.rules.holding)+" §fначала удержание! §d15 секунд");feedback.holding(m,m.rules.holding);
                }
                feedback.countdown(m);
                if(previous>=0&&m.rules.holding<0)broadcast(m,"§fУдержание сбито!");
                for(Fighter f:m.players)board(f);
                if(m.rules.finished())finish(m,m.rules.winner,m.rules.seconds>=Round.LIMIT?"Время вышло":"Матч окончен");
            }
        }
    }
    private void crystal(Match m,Location where,int count){
        if(m.crystals.size()>=48)return;
        ItemStack stack=item(Material.EMERALD,"§dКристалл GemRush","§8apexrift:crystal");stack.setAmount(Math.min(64,count));
        Item dropped=arena.world.dropItem(where,stack);dropped.setPickupDelay(Integer.MAX_VALUE);
        dropped.setVelocity(new Vector((Math.random()-0.5)*0.12,0.14,(Math.random()-0.5)*0.12));
        m.crystals.add(new Crystal(dropped,count,clock+10));
    }
    private void collect(Match m){
        Iterator<Crystal> iterator=m.crystals.iterator();
        while(iterator.hasNext()){
            Crystal c=iterator.next();if(c.item.isDead()){iterator.remove();continue;}
            if(clock<c.ready)continue;
            Fighter nearest=null;double best=2.25;
            for(Fighter f:m.players)if(f.alive()&&f.p.getWorld()==c.item.getWorld()){
                double d=f.p.getLocation().distanceSquared(c.item.getLocation());if(d<best){nearest=f;best=d;}
            }
            if(nearest!=null){nearest.gems+=c.amount;nearest.charge=Math.min(100,nearest.charge+c.amount*3);nearest.p.playSound(nearest.p.getLocation(),Sound.ORB_PICKUP,0.7f,1.3f);c.item.remove();iterator.remove();}
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void swing(PlayerAnimationEvent e){Fighter f=fighters.get(e.getPlayer().getUniqueId());if(ready(f))attack(f);}
    @EventHandler(priority=EventPriority.HIGHEST) public void use(PlayerInteractEvent e){
        Fighter f=fighters.get(e.getPlayer().getUniqueId());if(f==null){
            if(gameLobby.contains(e.getPlayer().getUniqueId())&&(e.getAction()==Action.RIGHT_CLICK_AIR||e.getAction()==Action.RIGHT_CLICK_BLOCK)){
                e.setCancelled(true);
                Player player=e.getPlayer();
                ItemStack held=e.getItem();
                if(held!=null&&held.getType()==Material.NETHER_STAR)entryMenu(player);
                else if(held!=null&&held.getType()==Material.COMPASS)leave(player);
                else if(held!=null&&held.getType()==Material.BOOK)menu(player);
            }
            return;
        }
        boolean right=e.getAction()==Action.RIGHT_CLICK_AIR||e.getAction()==Action.RIGHT_CLICK_BLOCK;
        if(f.hero==Hero.ARCHER&&right&&ready(f)){
            e.setCancelled(false);e.setUseItemInHand(Event.Result.ALLOW);return;
        }
        e.setCancelled(true);
        if(e.getAction()==Action.LEFT_CLICK_BLOCK&&ready(f)&&bushes.isPlant(e.getClickedBlock()))bushes.destroy(f.match,e.getClickedBlock().getLocation().add(0.5,0.5,0.5),0.6);
        if((e.getAction()==Action.RIGHT_CLICK_AIR||e.getAction()==Action.RIGHT_CLICK_BLOCK)&&ready(f)){
            skill(f);
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void bow(EntityShootBowEvent e){
        if(!(e.getEntity() instanceof Player))return;
        Fighter f=fighters.get(e.getEntity().getUniqueId());if(f==null)return;
        e.setCancelled(true);e.getProjectile().remove();
        if(f.hero==Hero.ARCHER){
            // Cancelling ItemBow skips its inventory sync. Correct the client's predicted ammo
            // consumption without touching the held bow or interrupting the next draw.
            f.p.getInventory().setItem(9,new ItemStack(Material.ARROW,64));
            ((CraftPlayer)f.p).getHandle().playerConnection.sendPacket(new net.minecraft.server.v1_8_R3.PacketPlayOutSetSlot(0,9,org.bukkit.craftbukkit.v1_8_R3.inventory.CraftItemStack.asNMSCopy(f.p.getInventory().getItem(9))));
        }
        if(ready(f)&&f.hero==Hero.ARCHER&&e.getForce()>=0.1){
            f.shieldUntil=clock;f.lastAction=clock;f.revealUntil=clock+40;
            roles.bow(f,e.getForce());
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void velocity(PlayerVelocityEvent e){
        Fighter f=fighters.get(e.getPlayer().getUniqueId());
        if(ready(f)&&!f.customKnockback){Vector v=f.hero==Hero.BRUTE?CombatKnockback.resist(e.getVelocity()):e.getVelocity();e.setVelocity(v.multiply(tactics.knockback(f)));}
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void flight(PlayerToggleFlightEvent e){
        Fighter f=fighters.get(e.getPlayer().getUniqueId());if((f!=null&&!f.match.ended)||gameLobby.contains(e.getPlayer().getUniqueId()))e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void held(PlayerItemHeldEvent e){
        if(!fighters.containsKey(e.getPlayer().getUniqueId()))return;
        e.setCancelled(true);inputs.lock(e.getPlayer());
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void drop(PlayerDropItemEvent e){Fighter f=fighters.get(e.getPlayer().getUniqueId());if(f==null){if(gameLobby.contains(e.getPlayer().getUniqueId()))e.setCancelled(true);return;}e.setCancelled(true);if(ready(f))ultimate(f);}
    boolean ready(Fighter f){return f!=null&&f.alive()&&!f.match.ended&&clock>=f.match.startAt;}
    private void attack(Fighter f){
        if(f.hero==Hero.ARCHER){skill(f);return;}
        if(RiftTactics.nativeMelee(f.hero)){bushes.cut(f,3.5);f.lastAction=clock;f.revealUntil=clock+40;f.shieldUntil=clock;return;}
        if(f.attackAt>clock)return;reveal(f);bushes.cut(f,3.5);f.attackAt=clock+f.hero.attackCd;f.shieldUntil=clock;f.lastAction=clock;f.revealUntil=clock+40;
        if(roles.supports(f.hero)){roles.attack(f);return;}
        if(f.hero==Hero.SPARK){for(double angle:new double[]{-5,0,5})shoot(f,angle,3,false);}
        else melee(f,f.hero==Hero.BRUTE?Balance.BRUTE_ATTACK:4,f.hero==Hero.BRUTE?3.5:2.9,.25);
    }
    void melee(Fighter f,double damage,double range,double push){
        f.p.playSound(f.p.getLocation(),Sound.SWIM,.4f,1.7f);
        if(tactics.meleePet(f,range,damage))return;
        Vector look=flatDirection(f.p);Fighter nearest=null;double distance=Double.MAX_VALUE;
        for(Fighter target:f.match.players)if(target.team!=f.team&&target.alive()){
            Vector diff=target.p.getLocation().toVector().subtract(f.p.getLocation().toVector());double d=diff.length();
            if(d<=range&&d<distance&&(d<.7||look.dot(diff.clone().setY(0).normalize())>.35)&&line(f.p.getEyeLocation(),target.p.getEyeLocation())){nearest=target;distance=d;}
        }
        if(nearest!=null)hit(f,nearest,damage,push);
    }
    private void skill(Fighter f){
        if(f.skillAt>clock){hint(f,"§7Способность будет готова через §f"+((f.skillAt-clock+19)/20)+" с.");return;}
        if(roles.supports(f.hero)){
            if(roles.skill(f)){f.skillAt=clock+f.hero.skillCd;f.shieldUntil=clock;f.lastAction=clock;f.revealUntil=clock+40;}return;
        }
        if(f.hero==Hero.PHANTOM){
            if(!pearls.launch(f)){hint(f,"§7Жемчуг уже в полёте.");return;}
            hint(f,"§dЖЕМЧУГ §8· §fТелепортация при попадании");
        }else if(f.hero==Hero.BRUTE){
            f.dashUntil=clock+7;f.dashed.clear();
            f.p.playSound(f.p.getLocation(),Sound.IRONGOLEM_THROW,0.6f,1f);
        }else shoot(f,0,5,true);
        f.skillAt=clock+f.hero.skillCd;f.shieldUntil=clock;f.lastAction=clock;f.revealUntil=clock+40;
    }
    private void ultimate(Fighter f){
        if(f.charge<100){hint(f,"§7Ульта заряжена на §d"+f.charge+"%");return;}
        if(roles.supports(f.hero)){
            if(roles.ultimate(f)){f.charge=0;f.shieldUntil=clock;f.lastAction=clock;f.revealUntil=clock+40;title(f.p,"§d§lУЛЬТА","§f"+f.hero.ultimate);}return;
        }
        if(f.hero==Hero.PHANTOM){
            if(f.invisibleUntil>clock){hint(f,"§7Невидимость уже активна.");return;}
            f.invisibleUntil=clock+100;
            bushes.syncVisibility(f.match);
            hint(f,"§dНЕВИДИМОСТЬ §8· §f5 секунд · атака или урон раскрывают вас");
            title(f.p,"§d§lНЕВИДИМОСТЬ","§fВраги вас не видят · 5 секунд");
            f.p.playSound(f.p.getLocation(),Sound.ENDERMAN_TELEPORT,0.5f,0.8f);
        }else{
            if(f.hero==Hero.BRUTE){pulse(f,f.p.getLocation(),5.5,Balance.BRUTE_ULT,1.1);particle(f.p.getLocation().add(0,0.3,0),0.7f,0.4f,1f,25);}
            else for(double angle:new double[]{-15,0,15})shoot(f,angle,6,true);
            title(f.p,"§d§lУЛЬТА","§f"+f.hero.ultimate);
            f.p.playSound(f.p.getLocation(),Sound.ENDERDRAGON_GROWL,0.4f,1.5f);
        }
        f.charge=0;f.shieldUntil=clock;f.lastAction=clock;f.revealUntil=clock+40;
    }
    void hint(Fighter f,String text){f.hint=text;f.hintUntil=clock+35;action(f.p,text);}
    String hud(Fighter f){
        String skill=f.hero==Hero.PHANTOM?"ПКМ жемчуг":f.hero==Hero.ARCHER?"ЛКМ":"ПКМ";
        String ultimate=f.hero==Hero.PHANTOM?"Q невидимость":"Q";
        String marker=f.invisibleUntil>clock?" §8· §dНЕВИДИМОСТЬ §f"+((f.invisibleUntil-clock+19)/20)+"с":"";
        String countdown=f.match.rules.holding>=0&&f.match.rules.remaining<=5?"§d§lУДЕРЖАНИЕ "+f.match.rules.remaining+"с §8│ ":"";
        return countdown+"§d◆ "+f.gems+" §8│ §f"+skill+" "+(f.skillAt<=clock?"§aготово":"§7"+((f.skillAt-clock+19)/20)+"с")+" §8│ §f"+ultimate+" "+(f.charge>=100?"§d§lГОТОВО":"§7"+f.charge+"%")+marker+tactics.status(f);
    }
    void reveal(Fighter f){
        if(f.invisibleUntil<=0)return;
        f.invisibleUntil=0;f.revealUntil=clock+40;bushes.syncVisibility(f.match);
    }
    void teleportEffect(Location from,Location to){
        Vector delta=to.toVector().subtract(from.toVector());
        for(int i=0;i<=16;i++)particle(from.clone().add(delta.clone().multiply(i/16.0)).add(0,0.8,0),0.75f,0.45f,1f,1);
        for(Location end:new Location[]{from,to}){
            end.getWorld().playSound(end,Sound.ENDERMAN_TELEPORT,0.8f,1.1f);
            end.getWorld().playEffect(end.clone().add(0,0.8,0),Effect.ENDER_SIGNAL,0);
        }
    }
    Vector flatDirection(Player p){
        double yaw=Math.toRadians(p.getLocation().getYaw());return new Vector(-Math.sin(yaw),0,Math.cos(yaw));
    }
    boolean free(Location l){
        for(double x:new double[]{-0.3,0.3})for(double z:new double[]{-0.3,0.3})
            if(l.clone().add(x,0,z).getBlock().getType().isSolid()||l.clone().add(x,1.7,z).getBlock().getType().isSolid())return false;
        return true;
    }
    boolean line(Location a,Location b){
        if(a.getWorld()!=b.getWorld())return false;
        Vector delta=b.toVector().subtract(a.toVector());double length=delta.length();if(length<0.01)return true;
        delta.normalize().multiply(0.25);
        Location p=a.clone();for(double n=0;n<length;n+=0.25){if(p.getBlock().getType().isSolid())return false;p.add(delta);}return true;
    }
    private void shoot(Fighter f,double angle,double damage,boolean explosive){
        Vector direction=f.p.getEyeLocation().getDirection();double rad=Math.toRadians(angle),x=direction.getX(),z=direction.getZ();
        direction.setX(x*Math.cos(rad)-z*Math.sin(rad));direction.setZ(x*Math.sin(rad)+z*Math.cos(rad));
        Location origin=f.p.getEyeLocation().clone().add(direction.clone().multiply(0.6));
        Vector velocity=direction.multiply(explosive?0.8:1.15);
        RiftFireball visual=new RiftFireball(f.p,origin,velocity);
        if(!visual.spawn()){visual.die();getLogger().warning("Rift fireball spawn was denied");return;}
        f.match.shots.add(new Shot(f,origin,velocity,explosive?18:17,damage,explosive,visual));
        for(Fighter viewer:f.match.players)visual.show(viewer.p);
        f.p.getWorld().playSound(f.p.getLocation(),Sound.GHAST_FIREBALL,explosive?0.55f:0.3f,explosive?0.8f:1.4f);
    }
    private void shots(Match m){
        Iterator<Shot> iterator=m.shots.iterator();
        while(iterator.hasNext()){
            Shot s=iterator.next();boolean stop=--s.life<=0,absorbed=false;
            if(s.visual.dead||!ready(s.owner)){s.visual.die();iterator.remove();continue;}
            Vector sub=s.step.clone().multiply(0.25);
            for(int step=0;step<4&&!stop;step++){
                s.point.add(sub);
                if(!arena.inside(m.arenaId,s.point)||s.point.getBlock().getType().isSolid()){s.point.subtract(sub);stop=true;break;}
                bushes.destroy(m,s.point,0.65);
                if(tactics.projectilePet(s.owner,s.point,s.damage)){stop=true;break;}
                for(Fighter f:m.players)if(f.team!=s.owner.team&&f.alive()){
                    Location l=f.p.getLocation();
                    if(Math.abs(l.getX()-s.point.getX())<0.55&&Math.abs(l.getZ()-s.point.getZ())<0.55&&s.point.getY()>l.getY()-0.1&&s.point.getY()<l.getY()+1.9){
                        if(tactics.blockProjectile(f,s.point.clone().subtract(s.step.clone().multiply(2))))absorbed=true;
                        else if(!s.explosive)hit(s.owner,f,s.damage,0.12,RiftTactics.Kind.RANGED,s.point.clone().subtract(s.step.clone().multiply(2)));stop=true;break;
                    }
                }
            }
            s.visual.move(s.point,s.step);
            if(s.life%2==0)for(Fighter viewer:m.players)s.visual.show(viewer.p);
            if(s.life%2==0)s.point.getWorld().spigot().playEffect(s.point,Effect.FLAME,0,0,0.04f,0.04f,0.04f,0,2,48);
            if(stop){
                if(s.explosive&&!absorbed){pulse(s.owner,s.point,3.8,s.damage,0.35);s.point.getWorld().playEffect(s.point,Effect.EXPLOSION_LARGE,0);}
                s.visual.die();iterator.remove();
            }
        }
    }
    void discardShots(Match m){for(Shot shot:m.shots)shot.visual.die();m.shots.clear();}
    private void pulse(Fighter owner,Location center,double radius,double damage,double knockback){
        bushes.destroy(owner.match,center,radius);tactics.areaPets(owner,center,radius,damage);
        for(Fighter f:owner.match.players)if(f.team!=owner.team&&f.alive()&&f.p.getLocation().distanceSquared(center)<radius*radius&&line(center,f.p.getEyeLocation()))hit(owner,f,damage,knockback,owner.hero==Hero.BRUTE?RiftTactics.Kind.MELEE:RiftTactics.Kind.EXPLOSION,center);
    }
    void hit(Fighter from,Fighter to,double damage,double push){hit(from,to,damage,push,RiftTactics.Kind.MELEE,from.p.getLocation());}
    void hit(Fighter from,Fighter to,double damage,double push,RiftTactics.Kind kind,Location origin){
        if(!ready(from)||!ready(to)||from.team==to.team||from.match!=to.match||clock<to.shieldUntil)return;
        damage=tactics.damage(to,roles.damage(to,damage),kind,origin);if(damage<=0)return;
        tactics.mark(from,to);
        reveal(from);reveal(to);
        to.lastHurt=clock;to.revealUntil=clock+40;from.charge=Math.min(100,from.charge+(int)Math.ceil(damage*2));to.charge=Math.min(100,to.charge+(int)Math.ceil(damage));
        double actual=Math.min(damage,to.p.getHealth());
        double remaining=to.p.getHealth()-damage;
        to.p.playSound(to.p.getLocation(),Sound.HURT_FLESH,0.7f,1f);
        ((CraftPlayer)to.p).getHandle().world.broadcastEntityEffect(((CraftPlayer)to.p).getHandle(),(byte)2);
        if(remaining<=0){die(to,from);return;}
        to.p.setHealth(remaining);feedback.hit(from,to,actual,false);
        Vector direction=to.p.getLocation().toVector().subtract(from.p.getLocation().toVector()).setY(0);
        if(push>0&&clock>=to.knockbackAt&&direction.lengthSquared()>0.01){
            to.knockbackAt=clock+2;to.customKnockback=true;
            try{to.p.setVelocity(CombatKnockback.velocity(to.p.getVelocity(),direction,push,to.hero==Hero.BRUTE).multiply(tactics.knockback(to)));}
            finally{to.customKnockback=false;}
        }
    }
    void die(Fighter f,Fighter killer){
        if(!f.alive())return;
        if(f.gems>0)crystal(f.match,f.p.getLocation().clone().add(0,0.3,0),f.gems);
        f.invisibleUntil=0;pearls.remove(f);tactics.died(f);roles.died(f);f.gems=0;f.dashUntil=0;f.respawnAt=clock+60;f.charge=Math.max(0,f.charge-20);
        if(killer!=null){feedback.hit(killer,f,0,true);killer.kills++;broadcast(f.match,team(killer.team)+" "+killer.p.getName()+" §8→ "+team(f.team)+" "+f.p.getName());}
        f.p.setGameMode(GameMode.SPECTATOR);f.p.setHealth(Math.min(f.hero.health,Math.max(1,f.p.getHealth())));
        f.p.teleport(arena.spawn(f.match.arenaId,f.team,f.index).add(0,3,0));
        title(f.p,"§7Возрождение","§fЧерез 3 секунды");
    }
    void finish(Match m,int winner,String reason){
        if(m.ended)return;m.ended=true;m.endAt=clock+160;discardShots(m);if(pearls!=null)pearls.clear(m);if(tactics!=null)tactics.clear(m);if(roles!=null)roles.clear(m);if(bushes!=null)bushes.clear(m);if(feedback!=null)feedback.clear(m);if(matchBar!=null)matchBar.clear(m);
        if(lobbyDisplays!=null)lobbyDisplays.record(m,winner);
        for(Fighter f:m.players)f.invisibleUntil=0;
        broadcast(m,"§7"+reason+" §8· §fСчёт кристаллов: "+team(0)+" "+m.total(0)+" §8: "+team(1)+" "+m.total(1));
        for(Fighter f:m.players)if(f.p.isOnline()){
            f.p.setVelocity(new Vector());f.p.setGameMode(GameMode.SPECTATOR);f.p.setAllowFlight(true);f.p.setFlying(true);
            title(f.p,winner<0?"§f§lНИЧЬЯ":winner==f.team?"§d§lПОБЕДА":"§7§lПОРАЖЕНИЕ","§fУбийств: "+f.kills+" · Кристаллов: "+f.gems);
            f.p.playSound(f.p.getLocation(),winner==f.team?Sound.LEVEL_UP:Sound.NOTE_BASS,0.6f,1f);
            action(f.p,"§7Свободный полёт · возврат в лобби через 8 секунд");
        }
    }
    void close(Match m){
        for(Crystal c:m.crystals)c.item.remove();m.crystals.clear();discardShots(m);if(pearls!=null)pearls.clear(m);if(tactics!=null)tactics.clear(m);
        if(roles!=null)roles.clear(m);if(bushes!=null)bushes.clear(m);if(feedback!=null)feedback.clear(m);if(matchBar!=null)matchBar.clear(m);matches.remove(m);
        for(Fighter f:m.players){
            f.invisibleUntil=0;fighters.remove(f.p.getUniqueId());inputs.active(f.p.getUniqueId(),false);unqueue(f.p.getUniqueId());gameLobby.remove(f.p.getUniqueId());confirmedClasses.remove(f.p.getUniqueId());selectedQueues.remove(f.p.getUniqueId());teamChoices.remove(f.p.getUniqueId());returning.add(f.p.getUniqueId());
            if(f.p.isOnline())restores.restore(f.p);
            returning.remove(f.p.getUniqueId());
        }
    }
    @EventHandler(priority=EventPriority.LOWEST) public void command(PlayerCommandPreprocessEvent e){
        Player p=e.getPlayer();boolean active=fighters.containsKey(p.getUniqueId()),waiting=gameLobby.contains(p.getUniqueId());
        if(!active&&!waiting)return;
        String text=e.getMessage().toLowerCase(Locale.ROOT).trim(),base=text.split(" ")[0];
        if(base.equals("/rift")||base.equals("/gr")){text="/gemrush"+text.substring(base.length());base="/gemrush";}
        if(Arrays.asList("/l","/leave","/hub","/lobby","/spawnhub","/gemrush leave","/gemrush exit").contains(text)){
            e.setCancelled(true);leave(p);return;
        }
        if(active&&!base.equals("/msg")&&!base.equals("/tell")&&!base.equals("/w")&&!base.equals("/report")&&!(base.equals("/gemrush")&&p.hasPermission("apexrift.admin"))){
            e.setCancelled(true);p.sendMessage(P+"Сначала выйдите из матча: §d/l");
        }else if(waiting&&!base.equals("/gemrush")&&!base.equals("/msg")&&!base.equals("/tell")&&!base.equals("/w")&&!base.equals("/report")){
            e.setCancelled(true);p.sendMessage(P+"Вы на карте разминки. Выход: §d/l");
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void teleport(PlayerTeleportEvent e){
        Fighter f=fighters.get(e.getPlayer().getUniqueId());if(f!=null&&e.getTo()!=null&&e.getTo().getWorld()!=arena.world)e.setCancelled(true);
        if(f==null&&e.getTo()!=null&&(e.getTo().getWorld()==arena.world||e.getTo().getWorld()==arena.lobby)&&!gameLobby.contains(e.getPlayer().getUniqueId())&&!returning.contains(e.getPlayer().getUniqueId())&&!e.getPlayer().hasPermission("apexrift.admin"))e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void move(PlayerMoveEvent e){
        Fighter f=fighters.get(e.getPlayer().getUniqueId());
        if(e instanceof PlayerTeleportEvent)return;
        if(f==null){
            if(gameLobby.contains(e.getPlayer().getUniqueId())&&e.getTo()!=null&&!arena.inside(2,e.getTo()))e.setTo(waitingSpawn(e.getPlayer()));
            return;
        }
        if(e.getTo()!=null&&roles!=null)e.setTo(roles.limitFlight(f,e.getTo()));
        if((!f.alive()&&!f.match.ended)&&e.getTo()!=null&&(e.getFrom().getX()!=e.getTo().getX()||e.getFrom().getZ()!=e.getTo().getZ()||e.getFrom().getY()!=e.getTo().getY()))e.setTo(e.getFrom());
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void damage(EntityDamageEvent e){
        if(e.getEntity().hasMetadata("apex-rift-mark")){e.setCancelled(true);return;}
        if(!(e.getEntity() instanceof Player))return;
        Fighter f=fighters.get(e.getEntity().getUniqueId());
        if(gameLobby.contains(e.getEntity().getUniqueId())){e.setCancelled(true);return;}
        if(f!=null){
            if(e instanceof EntityDamageByEntityEvent&&((EntityDamageByEntityEvent)e).getDamager() instanceof Player){
                Fighter from=fighters.get(((EntityDamageByEntityEvent)e).getDamager().getUniqueId());
                if(!e.isCancelled()&&ready(from)&&ready(f)&&RiftTactics.nativeMelee(from.hero)&&from.team!=f.team&&from.match==f.match&&clock>=f.shieldUntil){
                    // Vanilla target selection, criticals, hurt immunity and sprint knockback remain native.
                    // Keep the kit's previous base damage (half a vanilla diamond sword).
                    e.setDamage(tactics.damage(f,roles.damage(f,e.getDamage()*RiftTactics.nativeScale(from.hero)),RiftTactics.Kind.MELEE,from.p.getLocation()));
                    double actual=Math.min(f.p.getHealth(),Math.max(0,e.getFinalDamage()));
                    if(actual<=0){e.setCancelled(true);return;}
                    reveal(from);reveal(f);
                    from.shieldUntil=clock;from.lastAction=clock;from.revealUntil=clock+40;f.lastHurt=clock;f.revealUntil=clock+40;
                    from.charge=Math.min(100,from.charge+(int)Math.ceil(actual*2));f.charge=Math.min(100,f.charge+(int)Math.ceil(actual));
                    if(actual>=f.p.getHealth()){e.setCancelled(true);die(f,from);return;}
                    feedback.hit(from,f,actual,false);return;
                }
            }
            e.setCancelled(true);if(e.getCause()==EntityDamageEvent.DamageCause.VOID&&ready(f))die(f,null);
        }
        else if(e instanceof EntityDamageByEntityEvent){
            Entity source=((EntityDamageByEntityEvent)e).getDamager();
            if(source instanceof Player&&fighters.containsKey(source.getUniqueId()))e.setCancelled(true);
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void hunger(FoodLevelChangeEvent e){if(fighters.containsKey(e.getEntity().getUniqueId())||gameLobby.contains(e.getEntity().getUniqueId()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void pickup(PlayerPickupItemEvent e){if(fighters.containsKey(e.getPlayer().getUniqueId())||e.getItem().getWorld()==arena.world)e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void breakBlock(BlockBreakEvent e){if((e.getBlock().getWorld()==arena.world||e.getBlock().getWorld()==arena.lobby)&&!builders.containsKey(e.getPlayer().getUniqueId())){
        e.setCancelled(true);Fighter f=fighters.get(e.getPlayer().getUniqueId());
        if(ready(f)&&bushes.isPlant(e.getBlock()))bushes.destroy(f.match,e.getBlock().getLocation().add(0.5,0.5,0.5),0.6);
    }}
    @EventHandler(priority=EventPriority.HIGHEST) public void place(BlockPlaceEvent e){if((e.getBlock().getWorld()==arena.world||e.getBlock().getWorld()==arena.lobby)&&!builders.containsKey(e.getPlayer().getUniqueId()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void merge(ItemMergeEvent e){if(e.getEntity().getWorld()==arena.world)e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void explode(EntityExplodeEvent e){if((e.getLocation().getWorld()==arena.world||e.getLocation().getWorld()==arena.lobby))e.blockList().clear();}
    @EventHandler public void quit(PlayerQuitEvent e){buildOff(e.getPlayer());leave(e.getPlayer());if(inputs!=null)inputs.remove(e.getPlayer().getUniqueId());}
    @EventHandler public void join(PlayerJoinEvent e){inputs.inject(e.getPlayer());Bukkit.getScheduler().runTaskLater(this,()->{if(!fighters.containsKey(e.getPlayer().getUniqueId())&&!gameLobby.contains(e.getPlayer().getUniqueId()))restores.restore(e.getPlayer());},40);}
    private static String team(int t){return t==0?"§cКрасные":"§9Синие";}
    private void broadcast(Match m,String text){for(Fighter f:m.players)if(f.p.isOnline())f.p.sendMessage(P+text);}
    static void particle(Location l,float r,float g,float b,int count){
        for(int i=0;i<count;i++){
            Location at=count>1?l.clone().add(Math.cos(i*Math.PI*2/count)*3,0.1,Math.sin(i*Math.PI*2/count)*3):l;
            at.getWorld().spigot().playEffect(at,Effect.COLOURED_DUST,0,0,r,g,b,1,0,48);
        }
    }
    private static void action(Player p,String text){((CraftPlayer)p).getHandle().playerConnection.sendPacket(new PacketPlayOutChat(new ChatComponentText(text),(byte)2));}
    private static void title(Player p,String title,String subtitle){
        net.minecraft.server.v1_8_R3.PlayerConnection c=((CraftPlayer)p).getHandle().playerConnection;
        c.sendPacket(new PacketPlayOutTitle(PacketPlayOutTitle.EnumTitleAction.TIMES,(net.minecraft.server.v1_8_R3.IChatBaseComponent)null,3,35,8));
        c.sendPacket(new PacketPlayOutTitle(PacketPlayOutTitle.EnumTitleAction.TITLE,new ChatComponentText(title)));
        c.sendPacket(new PacketPlayOutTitle(PacketPlayOutTitle.EnumTitleAction.SUBTITLE,new ChatComponentText(subtitle)));
    }
    private void createBoard(Fighter f){
        f.board=Bukkit.getScoreboardManager().getNewScoreboard();
        Objective obj=f.board.registerNewObjective("rift","dummy");obj.setDisplaySlot(DisplaySlot.SIDEBAR);obj.setDisplayName("§f§lAPEX §8┃ §d§lGEMRUSH");
        for(int i=0;i<12;i++){String entry=ChatColor.values()[i]+"§r";Team t=f.board.registerNewTeam("rfl"+i);t.addEntry(entry);obj.getScore(entry).setScore(12-i);}
        f.p.setScoreboard(f.board);board(f);
    }
    private void board(Fighter f){
        Match m=f.match;String[] rows={"§8────────────────","§7Класс: §f"+f.hero.title,"§7Команда: "+team(f.team),"","§cКрасные: §f"+m.total(0)+" §8/ §f10","§9Синие: §f"+m.total(1)+" §8/ §f10","§7У вас: §d"+f.gems,"§7Убийства: §f"+f.kills,"",m.rules.holding<0?"§7Время: §f"+(m.rules.seconds/60)+":"+String.format("%02d",m.rules.seconds%60):"§fУдержание: §d"+m.rules.remaining+"с","§7/l §8— §7в лобби","§dmc-apex.ru"};
        for(int i=0;i<rows.length;i++){
            String text=rows[i];int cut=Math.min(16,text.length());if(cut>0&&text.charAt(cut-1)=='§')cut--;
            String first=text.substring(0,cut),rest=ChatColor.getLastColors(first)+text.substring(cut);
            if(rest.length()>16)rest=rest.substring(0,16);if(rest.endsWith("§"))rest=rest.substring(0,rest.length()-1);
            Team t=f.board.getTeam("rfl"+i);t.setPrefix(first);t.setSuffix(rest);
        }
    }
}
