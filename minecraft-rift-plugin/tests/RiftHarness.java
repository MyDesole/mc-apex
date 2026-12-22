package ru.mcapex.rift;
import org.bukkit.*;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import java.util.*;
import java.lang.reflect.*;

public final class RiftHarness extends ApexRift {
 private int drops,bowShots;private boolean nativeBowTesting;
 @org.bukkit.event.EventHandler(priority=org.bukkit.event.EventPriority.MONITOR)
 public void traceBow(PlayerInteractEvent e){if(e.getPlayer().getName().equals("RiftP0")&&fighters.get(e.getPlayer().getUniqueId())!=null&&fighters.get(e.getPlayer().getUniqueId()).hero==Hero.ARCHER)getLogger().info("BOW_TRACE "+e.getAction()+" item="+e.getItem()+" use="+e.useItemInHand());}

 @org.bukkit.event.EventHandler(priority=org.bukkit.event.EventPriority.MONITOR)
 public void countBow(org.bukkit.event.entity.EntityShootBowEvent e){if(e.getEntity().getName().equals("RiftP0")){
  bowShots++;if(nativeBowTesting){
   getLogger().info("RIFT_BOW_SHOT "+bowShots);
   Fighter f=fighters.get(e.getEntity().getUniqueId());
   if(bowShots==1)f.p.setSneaking(true);
   if(bowShots==2){f.skillAt=0;Bukkit.getPluginManager().callEvent(new PlayerAnimationEvent(f.p));check(f.skillAt>now(),"left click starts triple-shot cooldown");}
  }
 }}
 private void releaseBow(Fighter f,float force){
  org.bukkit.entity.Arrow raw=f.p.getWorld().spawnArrow(f.p.getEyeLocation(),f.p.getEyeLocation().getDirection(),1,0);
  Bukkit.getPluginManager().callEvent(new org.bukkit.event.entity.EntityShootBowEvent(f.p,f.p.getItemInHand(),raw,force));
 }

 @org.bukkit.event.EventHandler(priority=org.bukkit.event.EventPriority.MONITOR)
 public void countDrops(PlayerDropItemEvent e){if(e.getPlayer().getName().equals("RiftP0"))drops++;}
 private final Map<UUID,Location> original=new HashMap<UUID,Location>();
 private void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 @Override public void onEnable(){super.onEnable();queues.put(1,new LinkedHashSet<UUID>());Bukkit.getWorld("world").setGameRuleValue("naturalRegeneration","false");getCommand("riftprobe").setExecutor(this);}
 @Override public boolean onCommand(CommandSender s,Command c,String l,String[] a){
  if(!c.getName().equals("riftprobe"))return super.onCommand(s,c,l,a);
  try{
   if(a.length>0&&a[0].equals("bow")){
    for(int i=0;i<6;i++){
     Player p=player(i);p.setMaxHealth(20);p.setHealth(17);p.setLevel(7);p.setExp(.35f);p.getInventory().clear();
     ItemStack sentinel=new ItemStack(Material.DIAMOND,3);ItemMeta meta=sentinel.getItemMeta();meta.setDisplayName("Sentinel-"+i);sentinel.setItemMeta(meta);p.getInventory().setItem(5,sentinel);original.put(p.getUniqueId(),p.getLocation());
    }
    nativeWeapons(()->controls());
   }else begin();
  }catch(Throwable e){fail(e);}return true;
 }
 private void enroll(Player p,int size){Hero h=hero(p);enterLobby(p,size);selectHero(p,h);}
 private int labelId(Match match,Player viewer,Fighter target){
  try{
   Field field=BattleFeedback.class.getDeclaredField("labels");field.setAccessible(true);
   Map<?,?> all=(Map<?,?>)field.get(feedback);Map<?,?> own=(Map<?,?>)all.get(match);
   if(own==null)return -1;
   BattleFeedback.Label label=(BattleFeedback.Label)own.get(viewer.getUniqueId()+"/"+target.p.getUniqueId());
   return label==null?-1:label.model.getId();
  }catch(Exception e){throw new RuntimeException(e);}
 }
 private void fail(Throwable e){e.printStackTrace();getLogger().severe("RIFT_NATIVE_FAIL "+e);}
 private void later(int ticks,Runnable action){Bukkit.getScheduler().runTaskLater(this,()->{try{action.run();}catch(Throwable e){fail(e);}},ticks);}
 private Player player(int i){return Bukkit.getPlayerExact("RiftP"+i);}
 private int clock(){try{Field f=ApexRift.class.getDeclaredField("clock");f.setAccessible(true);return f.getInt(this);}catch(Exception e){throw new RuntimeException(e);}}
 private void invoke(String name,Class<?>[] types,Object... args){try{Method m=ApexRift.class.getDeclaredMethod(name,types);m.setAccessible(true);m.invoke(this,args);}catch(Exception e){throw new RuntimeException(e);}}
 private void use(Fighter f){Bukkit.getPluginManager().callEvent(new PlayerInteractEvent(f.p,Action.RIGHT_CLICK_AIR,f.p.getItemInHand(),null,BlockFace.SELF));}
 private void position(Fighter f,double x,double z,float yaw){f.p.teleport(new Location(arena.world,f.match.arenaId*128+x,65.1,z,yaw,0));f.p.setVelocity(new org.bukkit.util.Vector());}
 private void begin()throws Exception{
  check(isEnabled(),"plugin enabled");
  check(arena.world.getGameRuleValue("naturalRegeneration").equals("false"),"vanilla food regeneration disabled only in Rift");
  Inventory hub=Bukkit.createInventory(null,27,"§8Выбор лобби");
  player(0).openInventory(hub);
  check(hub.getItem(22)!=null&&hub.getItem(22).getType()==Material.EMERALD,"main lobby entry");
  Inventory practice=Bukkit.createInventory(null,27,"§d§lМеню практики");practice.setItem(4,new ItemStack(Material.STAINED_GLASS_PANE));player(0).openInventory(practice);
  check(practice.getItem(4).getType()==Material.STAINED_GLASS_PANE,"practice menu has no duplicate GemRush entry");player(0).closeInventory();
  for(int i=0;i<8;i++){
   Player p=player(i);check(p!=null,"missing player "+i);
   p.setMaxHealth(20);p.setHealth(17);p.setLevel(7);p.setExp(0.35f);
   p.getInventory().clear();ItemStack sentinel=new ItemStack(Material.DIAMOND,3);ItemMeta meta=sentinel.getItemMeta();meta.setDisplayName("Sentinel-"+i);sentinel.setItemMeta(meta);p.getInventory().setItem(5,sentinel);
   original.put(p.getUniqueId(),p.getLocation());
   if(i<6){choices.put(p.getUniqueId(),Hero.values()[i%3]);enroll(p,3);}
  }
  for(int i=0;i<3;i++)check(selectTeam(player(i),0),"reserve red team");
  check(!selectTeam(player(3),0),"reject full red team");
  for(int i=3;i<6;i++)check(selectTeam(player(i),1),"reserve blue team");
  java.util.List<UUID> ordered=new java.util.ArrayList<UUID>(queues.get(3));
  int[] assigned=assignTeams(ordered);
  for(int i=0;i<6;i++)check(assigned[i]==(i<3?0:1),"explicit team overrides alternating assignment");
  invoke("menu",new Class<?>[]{Player.class},player(0));
  Inventory teamMenu=player(0).getOpenInventory().getTopInventory();
  String redLore=teamMenu.getItem(38).getItemMeta().getLore().toString(),blueLore=teamMenu.getItem(42).getItemMeta().getLore().toString();
  check(redLore.contains("RiftP0")&&redLore.contains("RiftP1")&&redLore.contains("RiftP2")&&!redLore.contains("RiftP3"),"red roster shows selected players only");
  check(blueLore.contains("RiftP3")&&blueLore.contains("RiftP4")&&blueLore.contains("RiftP5")&&!blueLore.contains("RiftP0"),"blue roster shows selected players only");
  check(selectTeam(player(0),-1),"switch back to auto");
  check(!teamMenu.getItem(38).getItemMeta().getLore().toString().contains("RiftP0")&&teamMenu.getItem(40).getItemMeta().getLore().toString().contains("RiftP0"),"open roster updates when a player switches teams");
  assigned=assignTeams(ordered);check(assigned[0]==0,"auto fills remaining team slot");
  for(int i=0;i<6;i++)selectTeam(player(i),-1);
  for(int i=0;i<6;i++)check(selectTeam(player(i),i%2),"choose alternating teams for combat fixtures");
  check(start(3,false),"six players start");
  check(teamChoices.isEmpty(),"team reservations cleared after start");
  for(int i=0;i<6;i++)check(fighters.get(player(i).getUniqueId()).team==i%2,"chosen team applied to fighter");
  getLogger().info("RIFT_TEAMS_PASS: explicit choices, capacity, auto balance and reservation cleanup");
  Match m=matches.get(0);check(m.players.size()==6&&queues.get(3).isEmpty(),"3v3 consumes queue");
  m.startAt=0;m.started=true;
  for(Fighter f:m.players){f.shieldUntil=0;position(f,18,20-f.index*3-f.team*2,0);}
  for(Fighter member:m.players){
   org.bukkit.inventory.meta.LeatherArmorMeta helmet=(org.bukkit.inventory.meta.LeatherArmorMeta)member.p.getInventory().getHelmet().getItemMeta();
   check(helmet.getColor().equals(member.team==0?Color.RED:Color.BLUE),"helmets match red and blue teams");
   check(member.p.hasPotionEffect(org.bukkit.potion.PotionEffectType.NIGHT_VISION),"all classes have night vision");
  }
  check(arena.world.getBlockAt(0,64,0).getType().isSolid(),"center mine remains on solid map floor");
  check(arena.world.getBlockAt(7,66,11).getType().isSolid(),"cover");
  for(int side:new int[]{-1,1})check(arena.world.getBlockAt(7,66,side*11).getType().isSolid(),"symmetric cover");
  Fighter brute=fighters.get(player(0).getUniqueId()),spark=fighters.get(player(1).getUniqueId()),phantom=fighters.get(player(2).getUniqueId());
  position(brute,0,-1,0);position(spark,0,1.5,180);
  double hp=spark.p.getHealth();
  Bukkit.getPluginManager().callEvent(new PlayerAnimationEvent(brute.p));
  check(spark.p.getHealth()==hp-4,"melee hits");
  Bukkit.getPluginManager().callEvent(new PlayerAnimationEvent(brute.p));
  check(spark.p.getHealth()==hp-4,"attack cooldown");
  hit(brute,phantom,5,0);check(phantom.p.getHealth()==Hero.PHANTOM.health,"friendly fire blocked");
  spark.shieldUntil=clock()+40;hit(brute,spark,5,0);check(spark.p.getHealth()==hp-4,"spawn shield");
  spark.shieldUntil=0;brute.attackAt=0;
  arena.world.getBlockAt(0,65,0).setType(Material.STONE);arena.world.getBlockAt(0,66,0).setType(Material.STONE);
  Bukkit.getPluginManager().callEvent(new PlayerAnimationEvent(brute.p));
  check(spark.p.getHealth()==hp-4,"melee cannot pass through wall");
  arena.world.getBlockAt(0,65,0).setType(Material.AIR);arena.world.getBlockAt(0,66,0).setType(Material.AIR);
  position(brute,15,20,0);position(spark,0,-3,0);position(phantom,0,2,180);
  Bukkit.getPluginManager().callEvent(new PlayerAnimationEvent(spark.p));
  check(m.shots.size()==3,"Spark fires three projectiles");
  for(Shot shot:m.shots){
   check(shot.visual.getBukkitEntity() instanceof org.bukkit.entity.LargeFireball,"real fireball entity model");
   check(!shot.visual.dead&&!shot.visual.isIncendiary&&shot.visual.yield==0,"safe live fireball");
  }
  later(12,()->{
   check(phantom.p.getHealth()<Hero.PHANTOM.health,"swept projectiles hit native player");
   discardShots(m);spark.skillAt=0;use(spark);int count=m.shots.size();check(count==1,"Spark explosive skill");
   use(spark);check(m.shots.size()==count,"ability cooldown");discardShots(m);
   position(brute,0,-1,0);position(spark,0,0.2,180);spark.p.setHealth(Hero.SPARK.health);brute.skillAt=0;use(brute);
   later(6,()->{
    check(spark.p.getHealth()==Hero.SPARK.health-3,"dash damages once");
    position(brute,15,20,0);position(spark,15,-20,0);position(phantom,0,-4,0);phantom.skillAt=0;
    Location initial=phantom.p.getLocation();
    phantom.charge=100;invoke("ultimate",new Class<?>[]{Fighter.class},phantom);
    check(phantom.charge==0&&phantom.invisibleUntil==now()+100&&phantom.p.getLocation().distance(initial)<.01,"Q activates five-second invisibility without requiring a blink");
    reveal(phantom);
    check(phantom.p.hasPotionEffect(org.bukkit.potion.PotionEffectType.SPEED)&&brute.p.hasPotionEffect(org.bukkit.potion.PotionEffectType.SLOW),"Phantom has speed and Brute has slowness");
    Location aim=phantom.p.getLocation();aim.setPitch(20);phantom.p.teleport(aim);
    Location before=phantom.p.getLocation();double pearlHp=phantom.p.getHealth();use(phantom);
    check(pearls.active.size()==1&&phantom.p.getLocation().distance(before)<.01,"RMB launches pearl without instant teleport");
    check(pearls.active.get(phantom).visual.getBukkitEntity() instanceof org.bukkit.entity.EnderPearl,"real visible ender pearl model");
    int skillCooldown=phantom.skillAt;use(phantom);check(pearls.active.size()==1&&phantom.skillAt==skillCooldown,"pearl respects cooldown");
    for(int tick=0;tick<80;tick++)pearls.tick(m);
    check(pearls.active.isEmpty()&&phantom.p.getLocation().distance(before)>2&&free(phantom.p.getLocation()),"pearl flies and teleports onto safe ground");
    check(phantom.p.getHealth()==pearlHp&&phantom.p.getFallDistance()==0,"pearl has no self damage or accumulated fall damage");
    position(phantom,0,-4,0);Location wallAim=phantom.p.getLocation();wallAim.setPitch(20);phantom.p.teleport(wallAim);
    arena.world.getBlockAt(0,65,-3).setType(Material.STONE);arena.world.getBlockAt(0,66,-3).setType(Material.STONE);
    phantom.skillAt=0;use(phantom);for(int tick=0;tick<80;tick++)pearls.tick(m);
    check(phantom.p.getLocation().getZ()< -3&&phantom.p.getLocation().getZ()> -3.9&&free(phantom.p.getLocation()),"pearl lands beside a wall without passing through or embedding the player");
    arena.world.getBlockAt(0,65,-3).setType(Material.AIR);arena.world.getBlockAt(0,66,-3).setType(Material.AIR);
    position(phantom,0,-4,0);phantom.skillAt=0;use(phantom);
    check(!pearls.active.isEmpty(),"pearl active before death");die(phantom,null);
    check(pearls.active.isEmpty(),"death removes in-flight pearl");invoke("spawn",new Class<?>[]{Fighter.class},phantom);phantom.shieldUntil=0;position(phantom,0,-4,0);
    check(phantom.p.hasPotionEffect(org.bukkit.potion.PotionEffectType.SPEED),"Phantom speed restored on respawn");
    Location cloakedAt=phantom.p.getLocation();
    phantom.charge=100;phantom.p.setHealth(8);phantom.gems=4;
    Item dropped=arena.world.dropItem(phantom.p.getLocation(),new ItemStack(Material.IRON_SWORD));
    PlayerDropItemEvent q=new PlayerDropItemEvent(phantom.p,dropped);Bukkit.getPluginManager().callEvent(q);dropped.remove();
    check(q.isCancelled()&&phantom.charge==0,"Q consumes ultimate, never drops weapon");
    check(phantom.p.getLocation().distance(cloakedAt)<0.01&&phantom.p.getHealth()==8,"invisibility neither returns nor heals");
    Fighter witness=fighters.get(player(3).getUniqueId());
    position(witness,phantom.p.getLocation().getX()+1.5,phantom.p.getLocation().getZ(),180);
    bushes.syncVisibility(m);
    for(int repeat=0;repeat<40;repeat++)syncAlleyVisibility();
    check(!witness.p.canSee(phantom.p),"invisible Phantom fully hidden from nearby enemy, including equipment");
    check(brute.p.canSee(phantom.p),"invisible Phantom remains visible to ally");
    check(labelId(m,witness.p,phantom)==-1,"invisibility does not leak health or carried crystal labels");
    phantom.skillAt=0;use(phantom);
    for(int tick=0;tick<80;tick++)pearls.tick(m);
    check(phantom.invisibleUntil>now()&&!witness.p.canSee(phantom.p),"pearl can be used without breaking invisibility");
    phantom.attackAt=0;Bukkit.getPluginManager().callEvent(new PlayerAnimationEvent(phantom.p));
    check(phantom.invisibleUntil==0&&witness.p.canSee(phantom.p),"attack reveals Phantom immediately");
    phantom.charge=100;invoke("ultimate",new Class<?>[]{Fighter.class},phantom);
    hit(witness,phantom,1,0);
    check(phantom.invisibleUntil==0&&witness.p.canSee(phantom.p),"taking damage reveals Phantom immediately");
    phantom.invisibleUntil=now()+4;bushes.syncVisibility(m);
    later(10,()->check(witness.p.canSee(phantom.p),"invisibility expires and restores visibility"));
    phantom.gems=0;
    getLogger().info("RIFT_PHANTOM_PASS five-second invisibility, safe flying pearl, no self damage, wall collision, movement passives, attack/damage reveal and expiry");
    for(Crystal gem:m.crystals)gem.item.remove();m.crystals.clear();
    spark.gems=7;position(spark,0,3,0);die(spark,brute);
    check(!spark.alive()&&spark.p.getGameMode()==GameMode.SPECTATOR&&m.crystals.size()==1&&m.crystals.get(0).amount==7,"death drops all crystals");
    position(brute,0,3,0);
    later(16,()->{
     check(brute.gems==7&&m.crystals.isEmpty(),"crystal pickup and ownership");
     later(50,()->{
      check(spark.alive()&&spark.p.getGameMode()==GameMode.ADVENTURE&&spark.p.getHealth()==Hero.SPARK.health,"three-second respawn");
      check(spark.p.hasPotionEffect(org.bukkit.potion.PotionEffectType.NIGHT_VISION),"night vision returns on respawn");
      check(matchBar.active(m,spark.p),"boss bar remains present after respawn");
      check(arena.world.getEntitiesByClass(org.bukkit.entity.Wither.class).isEmpty(),"boss bar never spawns a real wither in the world");
      for(Fighter f:m.players)f.gems=0;
      brute.gems=10;m.rules.holding=0;m.rules.remaining=1;
      later(22,()->{
       check(m.ended&&m.rules.winner==0,"hold countdown wins native round");
       later(165,()->{
        check(matches.isEmpty()&&fighters.isEmpty(),"finish returns all players");
        check(!matchBar.active(m,spark.p),"boss bar cleaned up after match");
        check(arena.world.getEntitiesByClass(org.bukkit.entity.Fireball.class).isEmpty(),"match cleanup removes actual fireballs");
        for(org.bukkit.entity.ArmorStand stand:arena.world.getEntitiesByClass(org.bukkit.entity.ArmorStand.class))check(!stand.hasMetadata("apex-rift-mark"),"match cleanup removes marks");
        restored(6);
        exits(0);
       });
      });
     });
    });
   });
  });
 }
 private void restored(int count){
  for(int i=0;i<count;i++){
   Player p=player(i);check(p.getWorld()!=arena.world,"returned world "+i);
   check(p.getLocation().distance(original.get(p.getUniqueId()))<0.01,"returned original location "+i);
   ItemStack item=p.getInventory().getItem(5);
   check(item!=null&&item.getType()==Material.DIAMOND&&item.getAmount()==3&&item.getItemMeta().getDisplayName().equals("Sentinel-"+i),"inventory restore "+i);
   check(p.getMaxHealth()==20&&p.getHealth()==17&&p.getLevel()==7&&Math.abs(p.getExp()-0.35)<0.001,"attributes restore "+i+" hp="+p.getHealth()+" xp="+p.getLevel()+"/"+p.getExp());
   check(!restores.pending(p.getUniqueId()),"restore file cleared "+i);
   check(!p.hasPotionEffect(org.bukkit.potion.PotionEffectType.SPEED)&&!p.hasPotionEffect(org.bukkit.potion.PotionEffectType.SLOW),"class movement effects removed on exit "+i);
   check(!p.hasPotionEffect(org.bukkit.potion.PotionEffectType.NIGHT_VISION),"game night vision removed on exit "+i);
  }
 }
 private void exits(int index){
  String[] commands={"/l","/leave","/hub","/lobby","/spawnhub","/rift leave","/rift exit"};
  if(index==commands.length){recovery();return;}
  for(int i=0;i<4;i++)enroll(player(i),2);
  check(start(2,false),"2v2 start "+commands[index]);
  PlayerCommandPreprocessEvent e=new PlayerCommandPreprocessEvent(player(0),commands[index]);Bukkit.getPluginManager().callEvent(e);
  check(e.isCancelled()&&fighters.isEmpty()&&matches.isEmpty(),"whole match exits "+commands[index]);
  restored(4);exits(index+1);
 }
 private void recovery(){
  for(int i=0;i<4;i++)enroll(player(i),2);
  check(start(2,false),"recovery match");
  restores=new RestoreStore(this);
  check(restores.pending(player(0).getUniqueId()),"snapshot survived new store instance");
  Match m=matches.get(0);finish(m,-1,"test recovery");close(m);restored(4);
  parallelMatches();
  tacticalClasses(()->expanded(()->newKitsAndBushes(()->officialDuel(()->{try{buildMode();nativeWeapons(()->controls());}catch(Exception e){throw new RuntimeException(e);}}))));
  getLogger().info("RIFT_NATIVE_PASS: 3v3/2v2, classes, melee, swept projectiles, skills, cooldowns, ultimate, friendly-fire/shield/wall checks, gems, death, respawn, hold win, seven exit commands, disk inventory recovery");
 }
 private void parallelMatches(){
  for(int i=0;i<2;i++)enroll(player(i),2);
  check(start(2,true),"first test arena");
  for(int i=2;i<4;i++)enroll(player(i),2);
  check(start(2,true),"second test arena");
  for(int i=4;i<6;i++)enroll(player(i),2);
  check(start(2,true)&&matches.size()==3,"third simultaneous match gets its own arena");
  Match a=matches.get(0),b=matches.get(1),c=matches.get(2);
  check(a.arenaId!=b.arenaId&&a.arenaId!=c.arenaId&&b.arenaId!=c.arenaId,"arena assignment remains unique");a.startAt=0;b.startAt=0;
  Fighter from=a.players.get(0),other=b.players.get(1);other.shieldUntil=0;double hp=other.p.getHealth();
  hit(from,other,5,0);check(other.p.getHealth()==hp,"cross-match damage blocked");
  leave(from.p);check(matches.size()==2&&fighters.size()==4,"leaving one match preserves other match");
  close(b);close(c);restored(6);
  for(int i=0;i<8;i++)enroll(player(i),4);
  check(start(4,false),"official 4v4 starts");
  Match large=matches.get(0);
  check(large.players.size()==8,"all eight players in the game");
  for(int team=0;team<2;team++){
   final int side=team;
   check(large.players.stream().filter(f->f.team==side).count()==4,"four fighters on side "+team);
   check(large.players.stream().filter(f->f.team==side).map(f->f.p.getLocation()).distinct().count()==4,"separate spawns on side "+team);
  }
  close(large);restored(8);
  getLogger().info("RIFT_4V4_PASS: eight fighters, distinct spawns and three simultaneous matches");
  for(int i=4;i<6;i++)leave(player(i));
 }

 private void tacticalClasses(Runnable done){
  enterLobby(player(0),3);player(0).performCommand("rift");Inventory expandedMenu=player(0).getOpenInventory().getTopInventory();
  check(expandedMenu.getSize()==54&&expandedMenu.getItem(19).getType()==Material.BONE&&expandedMenu.getItem(20).getType()==Material.IRON_SWORD&&expandedMenu.getItem(21).getType()==Material.IRON_BLOCK,"new classes occupy separate menu slots");
  check(expandedMenu.getItem(38).getType()==Material.WOOL&&expandedMenu.getItem(40).getType()==Material.COMPASS&&expandedMenu.getItem(42).getType()==Material.WOOL,"team selection remains separate from classes");
  Hero[] heroes={Hero.SUMMONER,Hero.GUARD,Hero.MONOLITH,Hero.SPARK,Hero.ARCHER,Hero.SWORD};
  for(int n=0;n<6;n++){choices.put(player(n).getUniqueId(),heroes[n]);enroll(player(n),3);}
  check(start(3,false),"tactical class match starts");Match m=matches.get(0);m.startAt=0;m.started=true;
  for(Fighter f:m.players){f.shieldUntil=0;position(f,18,18-f.team*4-f.index*3,0);}
  Fighter summ=fighters.get(player(0).getUniqueId()),guard=fighters.get(player(1).getUniqueId()),tank=fighters.get(player(2).getUniqueId()),spark=fighters.get(player(3).getUniqueId()),bow=fighters.get(player(4).getUniqueId()),sword=fighters.get(player(5).getUniqueId());
  check(tank.p.getHealth()==60&&Math.abs(tank.p.getWalkSpeed()-.184)<.001,"Monolith has sixty health and slower movement");
  position(guard,0,0,180);position(summ,0,-6,0);guard.skillAt=0;use(guard);
  check(guard.p.getWalkSpeed()<.2,"directional shield slows guard");
  hit(summ,guard,5,0,RiftTactics.Kind.RANGED,summ.p.getLocation());check(guard.p.getHealth()==26,"front ranged attack absorbed");
  hit(summ,guard,5,0,RiftTactics.Kind.RANGED,guard.p.getLocation().clone().add(0,0,6));check(guard.p.getHealth()==21,"rear ranged attack bypasses shield");
  hit(summ,guard,3,0);check(guard.p.getHealth()==18,"melee bypasses directional shield");
  hit(summ,guard,10,0,RiftTactics.Kind.EXPLOSION,summ.p.getLocation());check(Math.abs(guard.p.getHealth()-14)<.01,"front blast reduced by sixty percent");
  guard.p.setHealth(26);position(bow,0,-6,0);roles.bow(bow,1);
  later(6,()->{
   check(guard.p.getHealth()==26,"real bow projectile stopped by front shield");
   invoke("shoot",new Class<?>[]{Fighter.class,double.class,double.class,boolean.class},summ,0.0,6.0,true);
   for(int tick=0;tick<24;tick++)invoke("shots",new Class<?>[]{Match.class},m);
   check(guard.p.getHealth()==26,"front shield absorbs explosive fireball without splash damage");
   Location saved=summ.p.getLocation();position(summ,0,-2,0);
   Fighter closeRange=new Fighter(summ.p,m,0,0,Hero.BRUTE);
   invoke("pulse",new Class<?>[]{Fighter.class,Location.class,double.class,double.class,double.class},closeRange,summ.p.getLocation(),5.5,5.0,0.0);
   check(guard.p.getHealth()==21,"Brute melee ultimate is not treated as a ranged explosion");guard.p.setHealth(26);summ.p.teleport(saved);
   position(summ,0,-2,0);summ.p.setHealth(22);guard.attackAt=0;
   Bukkit.getPluginManager().callEvent(new PlayerAnimationEvent(guard.p));check(summ.p.getHealth()==19,"guard primary attack deals three damage");
   Bukkit.getPluginManager().callEvent(new PlayerAnimationEvent(guard.p));check(summ.p.getHealth()==19,"guard immediate repeated click respects cooldown");
   org.bukkit.event.entity.EntityDamageByEntityEvent nativeHit=new org.bukkit.event.entity.EntityDamageByEntityEvent(guard.p,summ.p,org.bukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_ATTACK,6);
   Bukkit.getPluginManager().callEvent(nativeHit);check(nativeHit.isCancelled()&&summ.p.getHealth()==19,"native sword damage cannot duplicate guard ability hit");
   later(5,()->{
   Bukkit.getPluginManager().callEvent(new PlayerAnimationEvent(guard.p));check(summ.p.getHealth()==16,"guard can hit again after 0.2-second cooldown");summ.p.setHealth(22);summ.p.teleport(saved);
   guard.charge=100;invoke("ultimate",new Class<?>[]{Fighter.class},guard);position(spark,4,0,180);spark.p.setHealth(22);
   hit(summ,spark,8,0,RiftTactics.Kind.RANGED,summ.p.getLocation());check(spark.p.getHealth()==18,"guard aura protects nearby ally from ranged damage");
   hit(summ,spark,4,0);check(spark.p.getHealth()==14,"guard aura does not reduce melee damage");
   position(guard,18,20,0);position(sword,18,-20,0);position(bow,-18,-20,0);position(tank,-18,20,0);
   position(summ,0,-6,0);position(spark,0,-1,180);spark.p.setHealth(22);summ.attackAt=0;Bukkit.getPluginManager().callEvent(new PlayerAnimationEvent(summ.p));
   later(10,()->{
    check(spark.p.getHealth()==20&&tactics.marked.get(summ)==spark,"magic projectile deals damage and marks target");
    summ.skillAt=0;use(summ);check(tactics.pets.size()==12,"RMB creates twelve airborne bats");
    check(!tactics.hurtPet(tank,tactics.pets.get(0).entity.getId(),100),"allies cannot damage summons");
    spark.invisibleUntil=now()+40;tactics.tick(m);for(RiftTactics.Pet pet:tactics.pets)check(pet.target==null,"summons lose invisible marked target");
    spark.invisibleUntil=0;Location visibleAt=spark.p.getLocation();position(spark,-13.5,-16.5,0);spark.revealUntil=0;
    check(bushes.covered(spark.p.getLocation()),"hidden target test uses intact bushes");tactics.tick(m);for(RiftTactics.Pet pet:tactics.pets)check(pet.target==null,"summons cannot track an enemy concealed in bushes");
    spark.p.teleport(visibleAt);tactics.tick(m);for(RiftTactics.Pet pet:tactics.pets)check(pet.target==spark,"bats pursue visible marked enemy");
    Location old=tactics.pets.get(0).point.clone();
    later(14,()->{
     check(tactics.pets.get(0).point.distance(old)>.2,"summons move toward target");
     for(RiftTactics.Pet bat:tactics.pets)check(bat.entity instanceof RiftBat&&bat.hp==3&&bat.point.getY()>Arena.Y+.8,"swarm consists of fragile flying bats");
     for(RiftTactics.Pet bat:tactics.pets){bat.point=spark.p.getLocation().clone().add(.5,1,0);bat.attackAt=0;}
     double swarmBefore=spark.p.getHealth();tactics.tick(m);
     check(Math.abs(spark.p.getHealth()-(swarmBefore-12*.35))<.001,"twelve bites each deal only 0.35 damage");
     double afterBites=spark.p.getHealth();tactics.tick(m);check(spark.p.getHealth()==afterBites,"swarm respects individual bite cooldowns");
     RiftTactics.Pet bat=tactics.pets.get(0);bat.hurtAt=0;
     check(tactics.projectilePet(spark,bat.point.clone().add(0,.5,0),1),"ranged projectiles collide with flying bats");check(bat.hp==2,"ranged damage removes real bat health");
     bat.hurtAt=0;((org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer)sword.p).getHandle().attack(bat.entity);
     check(bat.hp<=0&&!tactics.pets.contains(bat),"native sword can kill a fragile bat");
     RiftTactics.Pet obstacleBat=tactics.pets.get(0);Location wall=spark.p.getLocation().clone().add(0,1,-1);
     wall.getBlock().setType(Material.STONE);wall.clone().add(0,1,0).getBlock().setType(Material.STONE);
     for(RiftTactics.Pet b:tactics.pets){b.point=spark.p.getLocation().clone().add(0,1,-2);b.attackAt=0;b.pathAt=0;b.waypoint=null;}
     double wallBefore=spark.p.getHealth();tactics.tick(m);
     check(spark.p.getHealth()==wallBefore,"bats cannot bite through solid walls");
     for(RiftTactics.Pet b:tactics.pets)check(!b.point.getBlock().getType().isSolid(),"aerial movement does not enter solid blocks");
     wall.getBlock().setType(Material.AIR);wall.clone().add(0,1,0).getBlock().setType(Material.AIR);
     summ.charge=100;invoke("ultimate",new Class<?>[]{Fighter.class},summ);
     check(tactics.pets.size()==1&&tactics.pets.get(0).giant&&tactics.pets.get(0).hp==24,"ultimate replaces pack with one golem");
     RiftTactics.Pet golem=tactics.pets.get(0);position(guard,golem.point.getX()+1,golem.point.getZ(),180);position(sword,golem.point.getX()-1,golem.point.getZ(),0);position(tank,golem.point.getX(),golem.point.getZ()+1,0);
     guard.p.setHealth(26);sword.p.setHealth(24);tank.p.setHealth(60);tactics.marked.put(summ,guard);golem.attackAt=0;tactics.tick(m);
     check(guard.p.getHealth()==24&&sword.p.getHealth()==22&&tank.p.getHealth()==60,"golem damages enemies in area and spares allies");
     position(spark,-6,0,180);position(tank,-6,-2,0);tank.p.setHealth(60);tank.p.setVelocity(new org.bukkit.util.Vector());tank.charge=100;invoke("ultimate",new Class<?>[]{Fighter.class},tank);
     hit(spark,tank,10,.4,RiftTactics.Kind.RANGED,spark.p.getLocation());check(tank.p.getHealth()==54,"Monolith ultimate reduces actual damage by forty percent");
     check(tank.p.getVelocity().clone().setY(0).length()<.25,"Monolith ultimate resists knockback");
     tank.skillAt=0;use(tank);check(spark.p.getWalkSpeed()<.2,"stomp slows nearby enemy");check(Math.abs(summ.p.getWalkSpeed()-.23)<.001,"stomp does not slow allies");
     double before=spark.p.getHealth();tank.attackAt=0;Bukkit.getPluginManager().callEvent(new PlayerAnimationEvent(tank.p));check(spark.p.getHealth()==before-1.5,"Monolith basic attack deals little damage");
     later(165,()->{
      check(tactics.pets.isEmpty(),"golem expires after eight seconds");
      check(Math.abs(tank.p.getWalkSpeed()-.184)<.001&&Math.abs(spark.p.getWalkSpeed()-.23)<.001,"temporary movement effects expire");
      summ.skillAt=0;use(summ);check(tactics.pets.size()==12,"swarm can be summoned again");die(summ,null);check(tactics.pets.isEmpty(),"owner death removes summons");
      invoke("spawn",new Class<?>[]{Fighter.class},summ);summ.skillAt=0;use(summ);check(tactics.pets.size()==12,"summons work after respawn");
      finish(m,-1,"tactical classes verified");close(m);check(tactics.pets.isEmpty()&&tactics.orbs.isEmpty()&&tactics.powers.isEmpty(),"match cleanup removes creatures, projectiles and powers");restored(6);
      getLogger().info("RIFT_BAT_SWARM_PASS 12 flying bats, tiny bites, cooldowns, native damage, collision, stealth and cleanup");
      getLogger().info("RIFT_TACTICS_PASS twelve-class menus, magic projectile, summons and native damage, invisibility, golem replacement/expiry, directional shield, aura, tank damage/knockback, movement and cleanup");done.run();
     });
    });
   });
   });
  });
 }
 private void nativeWeapons(Runnable done){
  choices.put(player(0).getUniqueId(),Hero.ARCHER);choices.put(player(1).getUniqueId(),Hero.SWORD);
  for(int n=0;n<2;n++)enroll(player(n),1);check(start(1,false),"native weapon duel");
  Match m=matches.get(0);m.startAt=0;m.started=true;
  Fighter bow=fighters.get(player(0).getUniqueId()),sword=fighters.get(player(1).getUniqueId());
  bow.shieldUntil=0;sword.shieldUntil=0;bowShots=0;nativeBowTesting=true;
  position(bow,0,-8,0);position(sword,0,-2,180);
  ((org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer)bow.p).getHandle().playerConnection.sendPacket(new net.minecraft.server.v1_8_R3.PacketPlayOutSetSlot(0,36,org.bukkit.craftbukkit.v1_8_R3.inventory.CraftItemStack.asNMSCopy(bow.p.getItemInHand())));
  getLogger().info("RIFT_BOW_INPUT_READY");
  later(24,()->getLogger().info("BOW_TRACE using="+((org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer)bow.p).getHandle().bS()+" hand="+bow.p.getItemInHand()+" ammo="+bow.p.getInventory().contains(Material.ARROW)));
  later(100,()->{
   check(bowShots==3,"three consecutive native bow releases, count="+bowShots);
   check(bow.skillAt>now(),"normal shot works during triple-shot cooldown");
   check(bow.p.isSneaking(),"crouched bow shots work normally");nativeBowTesting=false;bow.p.setSneaking(false);
   check(sword.p.getHealth()<24,"native bow release damages enemy");
   check(bow.p.getInventory().getItem(9).getAmount()==64,"bow ammunition stays available");
   position(sword,0,-1,0);position(bow,0,1.5,180);bow.p.setHealth(20);bow.p.setNoDamageTicks(0);
   double before=bow.p.getHealth();
   ((org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer)sword.p).getHandle().attack(((org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer)bow.p).getHandle());
   check(bow.p.getHealth()<before,"native sword target packet path applies damage");
   double after=bow.p.getHealth();
   ((org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer)sword.p).getHandle().attack(((org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer)bow.p).getHandle());
   check(bow.p.getHealth()==after,"native sword immunity prevents duplicate hits");
   later(12,()->{
    ((org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer)sword.p).getHandle().attack(((org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer)bow.p).getHandle());
    check(bow.p.getHealth()<after,"native sword combo continues after ordinary hurt immunity");
    finish(m,-1,"native weapons checked");close(m);restored(2);
    getLogger().info("RIFT_BOW_INPUT_PASS native draw, release, ammo, sword combos and immunity");done.run();
   });
  });
 }
 private void controls(){
  choices.put(player(0).getUniqueId(),Hero.PHANTOM);
  for(int n=0;n<4;n++)enroll(player(n),2);
  check(start(2,false),"control match");
  Match m=matches.get(0);m.startAt=0;m.started=true;
  Fighter f=fighters.get(player(0).getUniqueId());
  position(f,0,-4,0);use(f);for(int tick=0;tick<80;tick++)pearls.tick(f.match);Location afterBlink=f.p.getLocation();
  f.charge=100;int cooldown=f.skillAt;drops=0;
  check(f.p.getInventory().getHeldItemSlot()==0,"single weapon selected");
  for(int n=1;n<9;n++)check(f.p.getInventory().getItem(n)==null,"no ability items in hotbar");
  getLogger().info("RIFT_INPUT_READY");
  later(8,()->{
   f.p.setLevel(93);f.p.setExp(0.73f);
   ((org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer)f.p).getHandle().playerConnection.sendPacket(new net.minecraft.server.v1_8_R3.PacketPlayOutExperience(0.73f,0,93));
  });
  later(30,()->{
   check(f.p.getInventory().getHeldItemSlot()==0,"network hotbar scroll/number key rejected");
   check(f.charge==0&&f.invisibleUntil>now()&&f.p.getLocation().distance(afterBlink)<0.01,"network Q activates ultimate");
   check(f.skillAt==cooldown,"Q does not activate right-click skill");
   check(drops==0,"Q swallowed before vanilla inventory mutation");
   check(f.p.getInventory().getItem(0)!=null&&f.p.getInventory().getItem(0).getType()==Material.IRON_SWORD,"weapon never moved or dropped");
   for(int n=1;n<9;n++)check(f.p.getInventory().getItem(n)==null,"Q leaves other slots empty");
   leave(f.p);restored(4);
   player(0).getInventory().setHeldItemSlot(5);player(0).setLevel(66);
   ((org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer)player(0)).getHandle().playerConnection.sendPacket(new net.minecraft.server.v1_8_R3.PacketPlayOutExperience(0.35f,0,66));
   getLogger().info("RIFT_INPUT_OUTSIDE");
   later(25,()->{
    check(drops==1&&player(0).getInventory().getItem(5).getAmount()==2,"normal Q works outside Rift");
    check(player(0).getInventory().getHeldItemSlot()==5&&player(0).getLevel()==66,"normal hotbar and XP outside Rift");
    getLogger().info("RIFT_INPUT_PASS");
   });
  });
 }

 private void expanded(Runnable done){
  Hero[] heroes={Hero.MEDIC,Hero.WIND,Hero.BUILDER,Hero.BOMBER,Hero.BRUTE,Hero.PHANTOM};
  for(int n=0;n<6;n++){choices.put(player(n).getUniqueId(),heroes[n]);enroll(player(n),3);}
  check(start(3,false),"expanded classes start");
  Match m=matches.get(0);m.startAt=0;m.started=true;
  for(Fighter f:m.players){f.shieldUntil=0;position(f,-18,18-f.team*6-f.index*3,0);}
  Fighter medic=fighters.get(player(0).getUniqueId()),wind=fighters.get(player(1).getUniqueId()),builder=fighters.get(player(2).getUniqueId()),bomber=fighters.get(player(3).getUniqueId()),ally=fighters.get(player(4).getUniqueId());
  position(medic,0,-8,0);position(ally,0,-4,0);ally.p.setHealth(20);
  Bukkit.getPluginManager().callEvent(new PlayerAnimationEvent(medic.p));
  check(ally.p.getHealth()==24&&medic.charge==6,"medic aimed beam heals and charges only effective ally healing");
  double enemyHp=wind.p.getHealth();roles.heal(medic,wind,5);check(wind.p.getHealth()==enemyHp,"cannot heal enemies");
  ally.p.setHealth(18);medic.p.setHealth(20);use(medic);
  check(ally.p.getHealth()==24&&medic.p.getHealth()==24,"medic pulse heals allies and self");
  medic.charge=100;invoke("ultimate",new Class<?>[]{Fighter.class},medic);
  check(medic.charge==0&&roles.damage(ally,8)==6,"healing dome reduces damage by 25 percent");
  hit(bomber,ally,8,0);check(ally.p.getHealth()==18,"damage goes through dome protection");
  position(wind,-18,-15,0);use(wind);
  check(!wind.p.getAllowFlight()&&!wind.p.isFlying()&&wind.p.getVelocity().getY()>1.05,"wind jumps higher without flight or glide");
  wind.p.setVelocity(new org.bukkit.util.Vector(0,-0.5,0));roles.tick(m);
  check(wind.p.getVelocity().getY()<-0.49,"wind keeps normal fast falling velocity");
  org.bukkit.event.entity.EntityDamageEvent falling=new org.bukkit.event.entity.EntityDamageEvent(wind.p,org.bukkit.event.entity.EntityDamageEvent.DamageCause.FALL,9);
  Bukkit.getPluginManager().callEvent(falling);check(falling.isCancelled(),"wind takes no fall damage");
  wind.charge=100;invoke("ultimate",new Class<?>[]{Fighter.class},wind);
  check(wind.p.isFlying()&&wind.charge==0,"wind ultimate is actual timed flight");
  Location high=wind.p.getLocation();high.setY(73);wind.p.teleport(high);roles.tick(m);
  check(wind.p.getLocation().getY()<=72.1,"flight ceiling");
  roles.died(wind);check(!wind.p.isFlying()&&!wind.p.getAllowFlight(),"flight cleanup");
  position(builder,0,-14,0);use(builder);
  check(arena.world.getBlockAt(0,65,-10).getType()==Material.STAINED_CLAY,"engineer builds wall");
  position(builder,12,-16,0);builder.charge=100;invoke("ultimate",new Class<?>[]{Fighter.class},builder);
  check(arena.world.getBlockAt(12,69,-10).getType()==Material.QUARTZ_BLOCK&&builder.p.getLocation().getY()>70,"engineer tower platform");
  position(builder,0,-5,0);builder.skillAt=0;use(builder);
  check(builder.skillAt==0,"cannot block central mine, failed build spends no cooldown");
  final Material originalCover=arena.world.getBlockAt(7,66,11).getType();
  position(builder,18,19,0);position(ally,-5,-13.1,0);ally.p.setHealth(30);
  position(bomber,-5,10,180);bomber.attackAt=0;
  Bukkit.getPluginManager().callEvent(new PlayerAnimationEvent(bomber.p));
  check(!arena.world.getEntitiesByClass(org.bukkit.entity.TNTPrimed.class).isEmpty(),"real throwable TNT entity");
  later(20,()->{
   check(ally.p.getHealth()==23,"faster TNT damages an enemy beyond the old explosion radius by one second");
   check(arena.world.getEntitiesByClass(org.bukkit.entity.TNTPrimed.class).isEmpty(),"basic TNT has already exploded before the old fuse expires");
   bomber.skillAt=0;use(bomber);bomber.charge=100;invoke("ultimate",new Class<?>[]{Fighter.class},bomber);
   check(arena.world.getEntitiesByClass(org.bukkit.entity.TNTPrimed.class).size()>=4,"strong bomb and triple TNT ultimate");
   later(80,()->{
    check(arena.world.getBlockAt(0,65,-10).getType()==Material.AIR,"wall expires");
    check(arena.world.getBlockAt(7,66,11).getType()==originalCover,"original map survives explosions");
    check(arena.world.getEntitiesByClass(org.bukkit.entity.TNTPrimed.class).isEmpty(),"TNT cleanup");
    try{roles=new RiftRoles(this);}catch(Exception e){throw new RuntimeException(e);}
    check(arena.world.getBlockAt(12,69,-10).getType()==Material.AIR,"build journal restores temporary tower after reload");
    finish(m,-1,"expanded class checks");close(m);restored(6);
    getLogger().info("RIFT_ROLES_PASS healer, timed flight, protected temporary wall/tower, TNT arc and cleanup");
    done.run();
   });
  });
 }
 private void clickSlot(Player p,int slot){
  org.bukkit.event.inventory.InventoryClickEvent e=new org.bukkit.event.inventory.InventoryClickEvent(
   p.getOpenInventory(),org.bukkit.event.inventory.InventoryType.SlotType.CONTAINER,slot,
   org.bukkit.event.inventory.ClickType.LEFT,org.bukkit.event.inventory.InventoryAction.PICKUP_ALL);
  Bukkit.getPluginManager().callEvent(e);check(e.isCancelled(),"menu click cannot take items");
 }
 private void officialDuel(Runnable done){
  player(0).openInventory(Bukkit.createInventory(null,27,"§8Выбор лобби"));
  check(player(0).getOpenInventory().getTopInventory().getItem(22).getType()==Material.EMERALD,"hub lobby picker has emerald");
  clickSlot(player(0),22);
  later(2,()->{
   check(arena.lobby != arena.world && arena.lobby.getName().equals("gemrush_lobby"), "separate GemRush lobby");
   for(int slot: Arena.MATCH_ARENAS) {
    for(int team=0;team<2;team++) {
     Set<String> spawnColumns=new HashSet<>();
     for(int index=0;index<4;index++){
      Location spawn=arena.spawn(slot,team,index);
      spawnColumns.add(spawn.getBlockX()+":"+spawn.getBlockZ());
     }
     check(spawnColumns.size()==4, "four distinct spawn positions");
    }
   }
   check(arena.inside(2,player(0).getLocation())&&!selectedQueues.containsKey(player(0).getUniqueId()),"emerald enters winter lobby before queue");
   check(player(0).getInventory().getItem(0).getType()==Material.NETHER_STAR
       && player(0).getInventory().getItem(8).getType()==Material.COMPASS,"lobby hotbar");
   check(player(0).getOpenInventory().getTopInventory().getSize()!=54,"classes do not open automatically");
   player(0).performCommand("rift");
   check(player(0).getOpenInventory().getTopInventory().getSize()==27,"winter lobby offers queue menu");
   clickSlot(player(0),11);
  later(2,()->{
   check(!queues.get(2).contains(player(0).getUniqueId())&&!confirmedClasses.contains(player(0).getUniqueId()),"class selection mandatory before matchmaking");
   Location lobby = player(0).getLocation();
   check(arena.inside(2, lobby) && lobby.getX() == 106.5 && lobby.getY() == 61.5
           && lobby.getZ() == 72.5 && lobby.getYaw() == 0, "queue button enters winter lobby");
   Location lowerHall = new Location(arena.lobby, 106.5, 55.0, 96.5);
   PlayerMoveEvent descend = new PlayerMoveEvent(player(0), lobby, lowerHall);
   Bukkit.getPluginManager().callEvent(descend);
   check(lowerHall.equals(descend.getTo()), "lower hall is accessible from the upper lobby");
   PlayerItemHeldEvent scroll = new PlayerItemHeldEvent(player(0), 0, 8);
   Bukkit.getPluginManager().callEvent(scroll);
   check(!scroll.isCancelled(), "lobby hotbar can scroll to compass");
   Location outside = new Location(arena.lobby, 106.5, 49.0, 72.5);
   PlayerMoveEvent fall = new PlayerMoveEvent(player(0), lobby, outside);
   Bukkit.getPluginManager().callEvent(fall);
   check(lobby.equals(fall.getTo()), "falling below winter lobby returns to its spawn");
   check(restores.pending(player(0).getUniqueId()),"lobby inventory snapshot saved");
   check(player(0).hasPotionEffect(org.bukkit.potion.PotionEffectType.NIGHT_VISION),"night vision in game lobby");
   check(player(0).getOpenInventory().getTopInventory().getSize()!=54,"class selection is manual");
   check(player(0).getInventory().getItem(4).getType()==Material.BOOK,"class item after queue");
   player(0).performCommand("rift");
   check(player(0).getOpenInventory().getTopInventory().getSize()==54,"class selection available after choosing queue");
   for(int i=1;i<4;i++)enterLobby(player(i),2);
   later(22,()->{
    check(matches.isEmpty(),"unconfirmed classes cannot start match");
    clickSlot(player(0),9+Hero.SWORD.ordinal());selectHero(player(1),Hero.ARCHER);selectHero(player(2),Hero.SWORD);selectHero(player(3),Hero.ARCHER);
    later(22,()->{
     check(matches.size()==1&&matches.get(0).players.size()==4,"official 2v2 starts automatically after class click");
     Match m=matches.get(0);check(fighters.get(player(0).getUniqueId()).hero==Hero.SWORD,"class menu click chooses exact kit");
     for(Fighter member:m.players){
      Arena.SpawnPad pad=arena.pad(m.arenaId,member.team);
      Location at=member.p.getLocation();
      check(arena.world.getBlockAt(at.getBlockX(),64,at.getBlockZ()).getData()==(member.team==0?14:11),"spawn stands on matching red/blue clay");
      check(arena.world.getBlockAt(pad.minX-1,65,pad.minZ-1).getType()==Material.STAINED_GLASS,"starting cage follows painted clay pad");
      org.bukkit.util.Vector toward=arena.center(m.arenaId).toVector().subtract(at.toVector()).setY(0).normalize();
      check(at.getDirection().dot(toward)>0.99,"spawn faces arena center");
     }
     Player p=player(0);Location to=p.getLocation().clone().add(0.2,0,0);
     PlayerMoveEvent move=new PlayerMoveEvent(p,p.getLocation(),to);Bukkit.getPluginManager().callEvent(move);
     check(move.getTo().distance(p.getLocation())>0.1&&!move.isCancelled(),"movement allowed during cage countdown");
     for(Fighter member:m.players)member.gems=0;
     m.players.get(0).gems=2;m.rules.seconds=599;m.started=true;matchBar.tick(m);
     m.rules.tick(2,0);check(m.rules.winner==0,"native ten minute timeout determines winner by crystals");
     finish(m,m.rules.winner,"Время вышло");
     check(p.isFlying()&&p.getGameMode()==GameMode.SPECTATOR,"everyone flies after finish");
     PlayerMoveEvent fly=new PlayerMoveEvent(p,p.getLocation(),to);Bukkit.getPluginManager().callEvent(fly);
     check(fly.getTo().distance(p.getLocation())>0.1,"post-match flight is not frozen");
     close(m);restored(4);
     getLogger().info("RIFT_FLOW_PASS real queue/menu clicks, mandatory class, automatic 2v2, cages and results flight");done.run();
    });
   });
  });
  });
 }
 private void buildMode()throws Exception{
  Player p=player(0);boolean wasOp=p.isOp();p.setOp(true);
  p.performCommand("rift admin build on");check(p.getGameMode()==GameMode.CREATIVE,"build on enables creative");
  Block test=arena.world.getBlockAt(20,65,20);
  org.bukkit.event.block.BlockBreakEvent allowed=new org.bukkit.event.block.BlockBreakEvent(test,p);Bukkit.getPluginManager().callEvent(allowed);check(!allowed.isCancelled(),"admin can edit Rift blocks");
  for(int i=1;i<6;i++)enroll(player(i),2);
  check(queues.get(2).size()==5,"five players may wait for a four-player match");
  check(!start(2,false),"map building prevents a match while the admin edits");
  Bukkit.dispatchCommand(Bukkit.getConsoleSender(),"rift admin build off");
  check(start(2,false),"console ends building and unblocks a full queue");
  check(matches.size()==1&&fighters.size()==4&&queues.get(2).size()==1,"four start, fifth waits for next match");
  leave(player(1));leave(player(5));
  check(matches.isEmpty()&&fighters.isEmpty()&&queues.get(2).isEmpty(),"queue regression cleanup");
  org.bukkit.event.block.BlockBreakEvent denied=new org.bukkit.event.block.BlockBreakEvent(test,p);Bukkit.getPluginManager().callEvent(denied);check(denied.isCancelled(),"build off protects arena");
  p.setOp(wasOp);p.teleport(original.get(p.getUniqueId()));
  getLogger().info("RIFT_BUILD_PASS explicit admin building and protection");
 }

 private void syncAlleyVisibility(){
  try{
   Class<?> type=Class.forName("ru.mcapex.tiertests.AlleyGate");
   java.lang.reflect.Constructor<?> ctor=type.getDeclaredConstructors()[0];ctor.setAccessible(true);
   java.util.function.Predicate<org.bukkit.entity.Player> noZone=p->false,showable=p->true;
   java.util.function.Predicate<org.bukkit.World> noWorld=w->false;
   Object gate=ctor.newInstance(null,null,noZone,noWorld);
   java.lang.reflect.Method keep=type.getDeclaredMethod("keepVisible",java.util.function.Predicate.class);keep.setAccessible(true);keep.invoke(gate,showable);
   java.lang.reflect.Method sync=type.getDeclaredMethod("syncVisibility");sync.setAccessible(true);sync.invoke(gate);
  }catch(Exception e){throw new RuntimeException(e);}
 }
 private void newKitsAndBushes(Runnable done){
  Hero[] heroes={Hero.SWORD,Hero.ARCHER,Hero.BRUTE,Hero.PHANTOM,Hero.MEDIC,Hero.WIND};
  for(int n=0;n<6;n++){choices.put(player(n).getUniqueId(),heroes[n]);enroll(player(n),3);}
  check(start(3,false),"nine-kit match");
  Match m=matches.get(0);m.startAt=0;m.started=true;
  for(Fighter f:m.players){f.shieldUntil=0;position(f,18,18-f.team*5-f.index*2,0);}
  Fighter sword=fighters.get(player(0).getUniqueId()),archer=fighters.get(player(1).getUniqueId()),enemy=fighters.get(player(3).getUniqueId());
  position(sword,0,-1,0);position(archer,0,1.5,180);
  Bukkit.getPluginManager().callEvent(new PlayerAnimationEvent(sword.p));
  check(archer.p.getHealth()==20,"sword swing never auto-aims or applies damage");
  org.bukkit.event.entity.EntityDamageByEntityEvent melee=new org.bukkit.event.entity.EntityDamageByEntityEvent(sword.p,archer.p,org.bukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_ATTACK,7);
  Bukkit.getPluginManager().callEvent(melee);check(!melee.isCancelled()&&melee.getDamage()==3.5,"normal sword hit is allowed through vanilla damage engine");
  sword.skillAt=0;use(sword);check(archer.p.getHealth()==18&&archer.p.getVelocity().length()>0.8,"swordsman knockback skill");
  sword.charge=100;invoke("ultimate",new Class<?>[]{Fighter.class},sword);check(sword.charge==0,"swordsman round strike");
  position(sword,0,4,0);position(archer,0,-4,0);sword.p.setHealth(24);archer.attackAt=0;
  PlayerInteractEvent draw=new PlayerInteractEvent(archer.p,Action.RIGHT_CLICK_AIR,archer.p.getItemInHand(),null,BlockFace.SELF);
  Bukkit.getPluginManager().callEvent(draw);check(draw.useItemInHand()==org.bukkit.event.Event.Result.ALLOW&&archer.skillAt==0,"ordinary right click draws without ability cooldown");
  releaseBow(archer,1);
  check(!arena.world.getEntitiesByClass(org.bukkit.entity.Arrow.class).isEmpty(),"release of drawn bow creates real arrow");
  later(9,()->{
   check(sword.p.getHealth()==19,"basic arrow damage");
   archer.skillAt=0;Bukkit.getPluginManager().callEvent(new PlayerAnimationEvent(archer.p));check(arena.world.getEntitiesByClass(org.bukkit.entity.Arrow.class).size()>=3,"bow triple volley");
   archer.charge=100;invoke("ultimate",new Class<?>[]{Fighter.class},archer);check(archer.charge==0,"piercing arrow ultimate");
   position(sword,-13.5,-12.5,0);position(archer,-13.5,-8.5,180);sword.gems=0;
   feedback.refresh(m);
   check(labelId(m,archer.p,sword)>=0,"enemy health visible without crystals");
   sword.gems=5;
   feedback.refresh(m);
   final int carrierLabel=labelId(m,archer.p,sword);
   check(carrierLabel>=0,"visible crystal carrier label");
   org.bukkit.block.Block manualGrass=arena.world.getBlockAt(-19,65,0);
   check(bushes.isPlant(manualGrass),"manual grass target exists");
   position(archer,-17.5,0,90);
   Bukkit.getPluginManager().callEvent(new PlayerInteractEvent(archer.p,Action.LEFT_CLICK_BLOCK,archer.p.getItemInHand(),manualGrass,BlockFace.EAST));
   check(manualGrass.getType()==Material.AIR,"any held weapon can instantly break grass by left click");
   org.bukkit.block.Block protectedFloor=arena.world.getBlockAt(0,64,0);
   org.bukkit.event.block.BlockBreakEvent forbidden=new org.bukkit.event.block.BlockBreakEvent(protectedFloor,archer.p);
   Bukkit.getPluginManager().callEvent(forbidden);check(forbidden.isCancelled(),"map geometry remains protected");
   position(sword,-13.5,-16.5,0);position(archer,-13.5,-8.5,180);
   sword.revealUntil=0;sword.lastAction=now()-100;sword.lastHurt=now()-100;
   check(bushes.covered(sword.p.getLocation()),"bush cover exists");
   later(7,()->{
    for(int repeat=0;repeat<40;repeat++)syncAlleyVisibility();
    check(!archer.p.canSee(sword.p),"enemy stays hidden after forty Alley visibility refreshes");
    check(labelId(m,archer.p,sword)==-1,"crystal label does not reveal hidden carrier");
    getLogger().info("RIFT_LABEL_HIDDEN id="+carrierLabel+" viewer="+archer.p.getName());
    check(player(2).canSee(sword.p),"allies still visible");
    sword.attackAt=0;Bukkit.getPluginManager().callEvent(new PlayerAnimationEvent(sword.p));
    later(7,()->{
     check(archer.p.canSee(sword.p),"attacking reveals bush player");
     int restoredLabel=labelId(m,archer.p,sword);check(restoredLabel>=0&&restoredLabel!=carrierLabel,"revealed carrier gets a fresh visible label");
     getLogger().info("RIFT_LABEL_REVEALED id="+restoredLabel+" viewer="+archer.p.getName());
     bushes.destroy(m,sword.p.getLocation(),2);
     check(!bushes.covered(sword.p.getLocation()),"ability destroys hiding cover");
     position(archer,0,18,180);
     later(165,()->check(!bushes.covered(new Location(arena.world,-13.5,65.1,-16.5)),"grass stays destroyed past old eight-second timer"));
     later(305,()->{
      check(bushes.covered(new Location(arena.world,-13.5,65.1,-16.5)),"bushes regrow after fifteen seconds even with a player inside");
      Fighter healer=fighters.get(player(4).getUniqueId());
      position(healer,-13.5,-12.5,180);sword.p.setHealth(21);healer.attackAt=0;healer.charge=0;
      Bukkit.getPluginManager().callEvent(new PlayerAnimationEvent(healer.p));
      check(sword.p.getHealth()==24&&healer.charge==5,"healing feedback uses actual three HP, not nominal four");
      later(3,()->{
       check(labelId(m,healer.p,sword)>=0,"ally health label visible to healer");
       finish(m,-1,"new kits and bushes checked");close(m);restored(6);
       check(labelId(m,healer.p,sword)==-1,"labels cleaned up on match exit");
       getLogger().info("RIFT_NEW_KITS_PASS swordsman, real bow arrows, knockback, volley, piercing, hidden enemies, reveal and destructible/regrowing bushes");
       getLogger().info("RIFT_FEEDBACK_PASS visible ally health, crystal carriers, conceal/reveal, actual healing and cleanup");done.run();
      });
     });
    });
   });
  });
 }

}
