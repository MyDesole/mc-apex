package ru.mcapex.tiertests;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import java.lang.reflect.*;
import java.util.*;
public final class MovementProbe extends MovementExitBase {
 Object invoke(Object o,String name,Class<?>[] types,Object...args)throws Exception{Method m=o.getClass().getDeclaredMethod(name,types);m.setAccessible(true);return m.invoke(o,args);}
 Object fixture(BotDuel duel,Constructor<?> constructor,Player p,World w,double x,double z,BotDuel.Kit kit)throws Exception{
  Object s=constructor.newInstance(duel,p,BotDuel.Level.T1,kit,w);((Map<UUID,Object>)field(duel,"sessions")).put(p.getUniqueId(),s);
  set(s,"brain",new CombatBrain(1.7));set(s,"clicks",new HumanInput.Click(HumanInput.Style.NORMAL));set(s,"x",x);set(s,"y",70.0);set(s,"z",z);set(s,"yaw",180.0);set(s,"lastPx",p.getLocation().getX());set(s,"lastPz",p.getLocation().getZ());set(s,"lastPy",70.0);
  for(String name:new String[]{"rodCd","bowCd","actCd","webCd","lavaCd","mineCd","nextLapse","boostCd","pillarCd","bpCd"})set(s,name,10000);
  set(s,"atkCd",0);set(s,"gapplesLeft",0);set(s,"arrows",0);set(s,"blocks",0);set(s,"webs",0);set(s,"lavas",0);set(s,"stallT",10000);set(s,"mistakeCd",10000);
  double[][] history=(double[][])field(s,"php");for(int i=0;i<history.length;i++)history[i]=new double[]{p.getLocation().getX(),p.getLocation().getZ()};
  ((Random)field(s,"rnd")).setSeed(22);((Ghost)field(s,"bot")).spawn(x,70,z,180,new ItemStack(Material.DIAMOND_SWORD));return s;
 }
 void ticks(BotDuel duel,Object s,Class<?> sess,Player p,int n)throws Exception{for(int i=0;i<n;i++){p.setNoDamageTicks(Math.max(0,p.getNoDamageTicks()-1));invoke(duel,"step",new Class<?>[]{sess},s);}}
 void webChecks(BotDuel duel,Constructor<?> constructor,Player p,World w,double x,double z,Class<?> sess)throws Exception{
  p.teleport(new Location(w,x,70,z-3.3,0,0));p.setHealth(200);p.setNoDamageTicks(0);
  Object pressure=fixture(duel,constructor,p,w,x,z,BotDuel.Kit.CLASSIC);set(pressure,"stallT",0);set(pressure,"pressure",14);set(pressure,"ticks",105);
  HumanMovement.Recovery recovery=(HumanMovement.Recovery)field(pressure,"recovery");recovery.hit(100,5,2,1,new Random(0));
  invoke(duel,"step",new Class<?>[]{sess},pressure);check((boolean)field(pressure,"sprint")&&(double)field(pressure,"mvz")<-.001,"healthy bot keeps forward sprint pressure while counter-strafing");
  recovery.reset();set(pressure,"wtapT",2);set(pressure,"mvx",0.0);set(pressure,"mvz",0.0);set(pressure,"vx",0.0);set(pressure,"vz",0.0);
  invoke(duel,"step",new Class<?>[]{sess},pressure);double yaw=Math.toRadians((double)field(pressure,"yaw"));
  double toward=(double)field(pressure,"mvx")*-Math.sin(yaw)+(double)field(pressure,"mvz")*Math.cos(yaw);
  check(!(boolean)field(pressure,"sprint")&&Math.abs(toward)<.002,"W tap releases forward input after confirmed hit");
  p.teleport(new Location(w,x,70,z-2.4,0,0));set(pressure,"x",x);set(pressure,"z",z);set(pressure,"yaw",180.0);set(pressure,"mvx",0.0);set(pressure,"mvz",0.0);set(pressure,"wtapT",0);set(pressure,"closing",.2);set(pressure,"comboHits",3);set(pressure,"comboT",16);set(pressure,"hurtTicks",0);
  double[][] seen=(double[][])field(pressure,"php");for(int i=0;i<seen.length;i++)seen[i]=new double[]{x,z-2.4};
  invoke(duel,"step",new Class<?>[]{sess},pressure);check((double)field(pressure,"mvz")>.001&&!(boolean)field(pressure,"sprint"),"S tap creates a short backward step when opponent closes into an established combo");
  ((Ghost)field(pressure,"bot")).remove();((Map<?,?>)field(duel,"sessions")).clear();
  p.teleport(new Location(w,x,70,z-2.7,0,0));p.setNoDamageTicks(0);Object trapped=fixture(duel,constructor,p,w,x,z,BotDuel.Kit.CLASSIC);
  org.bukkit.block.Block web=w.getBlockAt((int)Math.floor(x),70,(int)Math.floor(z));web.setType(Material.WEB);double before=p.getHealth();ticks(duel,trapped,sess,p,14);
  check((boolean)field(trapped,"inWebNow")&&p.getHealth()<before,"trapped bot retaliates through web with real damage hp="+p.getHealth()+" was="+before+" web="+field(trapped,"inWebNow")+" fight="+field(trapped,"webFighting")+" swings="+((Ghost)field(trapped,"bot")).swings());check(web.getType()==Material.WEB,"retaliating does not instantly destroy web");
  w.getBlockAt((int)Math.floor(x),70,(int)Math.floor(z)-1).setType(Material.STONE);w.getBlockAt((int)Math.floor(x),71,(int)Math.floor(z)-1).setType(Material.STONE);p.setNoDamageTicks(0);before=p.getHealth();ticks(duel,trapped,sess,p,8);check(p.getHealth()==before,"solid wall still prevents retaliation");
  ((Ghost)field(trapped,"bot")).remove();((Map<?,?>)field(duel,"sessions")).clear();
  w.getBlockAt((int)Math.floor(x),70,(int)Math.floor(z)-1).setType(Material.AIR);w.getBlockAt((int)Math.floor(x),71,(int)Math.floor(z)-1).setType(Material.AIR);
  p.teleport(new Location(w,x,70,z-5,0,0));p.setNoDamageTicks(0);Object defender=fixture(duel,constructor,p,w,x,z,BotDuel.Kit.COBWEB);set(defender,"hp",10.0);set(defender,"blocks",10);
  web.setType(Material.WEB);org.bukkit.block.Block upper=w.getBlockAt(web.getX(),71,web.getZ());upper.setType(Material.WEB);ticks(duel,defender,sess,p,10);
  int used=10-(int)field(defender,"blocks");check(used>=1&&used<=2,"trapped builder places bounded defensive cover used="+used+" yaw="+field(defender,"yaw")+" budget="+field(defender,"webCoverBudget")+" cd="+field(defender,"webCoverCd"));check(web.getType()==Material.WEB&&upper.getType()==Material.WEB,"cover does not erase the trap");
  check(w.getBlockAt((int)Math.floor(p.getLocation().getX()),70,(int)Math.floor(p.getLocation().getZ())).getType()!=Material.SANDSTONE,"cover cannot be placed inside the opponent");
  p.teleport(new Location(w,x,70,z-10,0,0));ticks(duel,defender,sess,p,38);check(web.getType()==Material.AIR&&upper.getType()==Material.WEB,"bot cuts one web at a time after creating space");
  ticks(duel,defender,sess,p,45);check(upper.getType()==Material.AIR,"bot eventually cuts remaining web");ticks(duel,defender,sess,p,1);check(!(boolean)field(defender,"inWebNow")&&field(defender,"webCutBlock")==null,"web state clears after escape");
  check(10-(int)field(defender,"blocks")<=2,"cover budget prevents endless self-boxing");((Ghost)field(defender,"bot")).remove();((Map<?,?>)field(duel,"sessions")).clear();
  getLogger().info("BOT_WEB_STRENGTH_PASS healthy forward pressure, web retaliation, solid-wall occlusion, bounded safe cover, sequential cutting and escape cleanup");
 }
 void memoryChecks(BotDuel duel,Constructor<?> constructor,Player p,World w,double x,double z,Class<?> sess)throws Exception{
  for(int dx=-5;dx<=5;dx++)for(int dz=-9;dz<=3;dz++)for(int y=70;y<=73;y++)w.getBlockAt((int)Math.floor(x)+dx,y,(int)Math.floor(z)+dz).setType(Material.AIR);
  p.teleport(new Location(w,x,70,z-5,0,0));Object state=fixture(duel,constructor,p,w,x,z,BotDuel.Kit.COBWEB);
  TacticMemory memory=(TacticMemory)field(state,"memory");Class<?>[] observe={sess};
  org.bukkit.block.Block web=p.getLocation().getBlock();
  invoke(duel,"put",new Class<?>[]{sess,org.bukkit.block.Block.class,Material.class},state,web,Material.WEB);
  check(memory.outcomes(TacticMemory.Action.WEB,true)==0,"placement alone is not success");
  invoke(duel,"observeEvidence",observe,state);check(memory.outcomes(TacticMemory.Action.WEB,true)==1,"real web intersection credits trap");
  invoke(duel,"observeEvidence",observe,state);check(memory.outcomes(TacticMemory.Action.WEB,true)==1,"trap counted once");web.setType(Material.AIR);
  org.bukkit.block.Block missed=w.getBlockAt(web.getX()+3,70,web.getZ());
  invoke(duel,"put",new Class<?>[]{sess,org.bukkit.block.Block.class,Material.class},state,missed,Material.WEB);set(state,"ticks",42);
  invoke(duel,"observeEvidence",observe,state);check(memory.outcomes(TacticMemory.Action.WEB,false)==1,"unused web times out");missed.setType(Material.AIR);
  invoke(duel,"put",new Class<?>[]{sess,org.bukkit.block.Block.class,Material.class},state,web,Material.STATIONARY_LAVA);
  invoke(duel,"observeEvidence",observe,state);check(memory.outcomes(TacticMemory.Action.LAVA,true)==1,"lava credit requires contact with placed lava");web.setType(Material.AIR);p.setFireTicks(0);
  set(state,"arrows",4);invoke(duel,"shoot",new Class<?>[]{sess,Location.class,double.class},state,p.getLocation(),5.0);
  Map<Integer,Object> shots=(Map<Integer,Object>)field(state,"shotEvidence");check(shots.size()==1,"normal shot observed");
  Object shot=shots.values().iterator().next();org.bukkit.entity.Arrow arrow=(org.bukkit.entity.Arrow)field(shot,"arrow");
  org.bukkit.event.entity.EntityDamageByEntityEvent event=new org.bukkit.event.entity.EntityDamageByEntityEvent(arrow,p,org.bukkit.event.entity.EntityDamageEvent.DamageCause.PROJECTILE,3.0);
  event.setCancelled(true);duel.onTacticArrow(event);check(memory.outcomes(TacticMemory.Action.BOW,true)==0,"cancelled damage ignored");
  event.setCancelled(false);duel.onTacticArrow(event);duel.onTacticArrow(event);check(memory.outcomes(TacticMemory.Action.BOW,true)==1,"positive arrow damage credited once");arrow.remove();
  invoke(duel,"shoot",new Class<?>[]{sess,Location.class,double.class},state,p.getLocation(),5.0);
  shot=shots.values().iterator().next();((org.bukkit.entity.Arrow)field(shot,"arrow")).remove();invoke(duel,"observeEvidence",observe,state);
  check(memory.outcomes(TacticMemory.Action.BOW,false)==1,"lost arrow resolves as miss");
  set(state,"boostDx",1.0);set(state,"boostDz",0.0);invoke(duel,"shootBoost",observe,state);check(shots.isEmpty(),"self bowboost excluded from offensive aim statistics");
  set(state,"retreat",12);org.bukkit.block.Block cover=w.getBlockAt((int)Math.floor(x),71,(int)Math.floor(z)-2);
  invoke(duel,"put",new Class<?>[]{sess,org.bukkit.block.Block.class,Material.class},state,cover,Material.SANDSTONE);
  for(int i=0;i<3;i++){set(state,"ticks",43+i);invoke(duel,"observeEvidence",observe,state);}
  check(memory.outcomes(TacticMemory.Action.COVER,true)==1,"defensive wall must block actual line of sight: type="+cover.getType()+" trials="+((List<?>)field(state,"groundEvidence")).size()+" report="+memory.report()+" sight="+invoke(duel,"sight",new Class<?>[]{sess,double.class,double.class,double.class,double.class,double.class,double.class},state,x,71.5,z,x,71.0,z-5));cover.setType(Material.AIR);
  invoke(duel,"put",new Class<?>[]{sess,org.bukkit.block.Block.class,Material.class},state,cover,Material.SANDSTONE);
  set(state,"taken",1.0);invoke(duel,"observeEvidence",observe,state);check(memory.outcomes(TacticMemory.Action.COVER,false)==1,"cover failed when incoming damage penetrated");cover.setType(Material.AIR);
  for(int i=0;i<3;i++)memory.finish(memory.begin(TacticMemory.Action.ROD,5,50+i,1),false,50+i);
  set(state,"ticks",53);check(!(boolean)invoke(duel,"tacticAvailable",new Class<?>[]{sess,TacticMemory.Action.class,double.class},state,TacticMemory.Action.ROD,5.0),"selection respects failed attempts");
  set(state,"hp",4.0);check((boolean)invoke(duel,"tacticAvailable",new Class<?>[]{sess,TacticMemory.Action.class,double.class},state,TacticMemory.Action.ROD,5.0),"emergency defence can override preference");
  TacticMemory.Trial pending=memory.begin(TacticMemory.Action.ROD,5,53,10);
  invoke(duel,"resetRound",new Class<?>[]{sess,boolean.class},state,false);
  check(!memory.finish(pending,false,54)&&shots.isEmpty()&&((List<?>)field(state,"groundEvidence")).isEmpty(),"round cleanup cancels stale observations");
  check(memory.outcomes(TacticMemory.Action.ROD,false)==3,"completed learning retained across rounds");
  ((Ghost)field(state,"bot")).remove();((Map<?,?>)field(duel,"sessions")).clear();
  getLogger().info("BOT_TACTIC_MEMORY_PASS actual placements, contact, cover, arrow damage, cancellation, miss, bowboost, action selection and lifecycle");
 }
 int amount(Player p,Material type){int count=0;for(ItemStack item:p.getInventory().getContents())if(item!=null&&item.getType()==type)count+=item.getAmount();return count;}
 void kitParity(BotDuel duel,Constructor<?> constructor,Player p,World world,Class<?> sess)throws Exception{
  org.bukkit.configuration.file.YamlConfiguration config=(org.bukkit.configuration.file.YamlConfiguration)invoke(duel,"cfg",new Class<?>[]{});
  for(BotDuel.Kit kit:BotDuel.Kit.values()){
   config.set(p.getUniqueId()+"."+kit.id+".sword",6);
   for(int tier=0;tier<6;tier++){
    BotDuel.Level level=tier<5?BotDuel.Level.values()[tier]:BotDuel.Level.endless(7);
    Object s=constructor.newInstance(duel,p,level,kit,world);((Map<UUID,Object>)field(duel,"sessions")).put(p.getUniqueId(),s);
    if(tier==5){set(s,"endless",true);set(s,"power",7.0);}
    invoke(duel,"resetRound",new Class<?>[]{sess,boolean.class},s,true);
    Material[] materials={Material.GOLDEN_APPLE,Material.ARROW,Material.WEB,Material.SANDSTONE,Material.POTION,Material.LAVA_BUCKET,Material.WATER_BUCKET,Material.BUCKET};
    String[] counters={"gapplesLeft","arrows","webs","blocks","pots","lavas","waters","emptyBuckets"};
    for(int i=0;i<materials.length;i++)check((int)field(s,counters[i])==amount(p,materials[i]),"kit resource mismatch "+kit+" "+tier+" "+materials[i]);
    check((int)field(s,"rodLimit")==amount(p,Material.FISHING_ROD)*Material.FISHING_ROD.getMaxDurability(),"rod budget matches supplied rods");
    check(p.getInventory().getHeldItemSlot()==6&&p.getItemInHand().getType()==Material.DIAMOND_SWORD,"custom hotbar layout starts with selected sword");
    ItemStack[] armor=(ItemStack[])field(s,"armor"),playerArmor=p.getInventory().getArmorContents();
    for(int i=0;i<4;i++)check(armor[i].isSimilar(playerArmor[i]),"player and NPC armor match");
    double damage=(double)invoke(duel,"botWeapon",new Class<?>[]{sess},s);p.getInventory().setItem(6,new ItemStack(Material.WOOD_SWORD));
    check((double)invoke(duel,"botWeapon",new Class<?>[]{sess},s)==damage,"bot weapon cannot change when opponent changes inventory");
    p.getInventory().remove(Material.GOLDEN_APPLE);set(s,"gapplesLeft",0);duel.openEditor(p,kit);
    check(!((Map<?,?>)field(duel,"editing")).containsKey(p.getUniqueId())&&amount(p,Material.GOLDEN_APPLE)==0,"active fight cannot open editor or refill inventory");
    p.openInventory(Bukkit.createInventory(null,36,"§d§lРаскладка: "+kit.title));((Map<UUID,BotDuel.Kit>)field(duel,"editing")).put(p.getUniqueId(),kit);
    duel.onEditorClose(new org.bukkit.event.inventory.InventoryCloseEvent(p.getOpenInventory()));p.closeInventory();
    check(amount(p,Material.GOLDEN_APPLE)==0&&(int)field(s,"gapplesLeft")==0,"closing stale editor during battle cannot replenish either side");
    set(s,"gapplesLeft",0);set(s,"arrows",0);invoke(duel,"resetRound",new Class<?>[]{sess,boolean.class},s,true);
    check((int)field(s,"gapplesLeft")==amount(p,Material.GOLDEN_APPLE)&&(int)field(s,"arrows")==amount(p,Material.ARROW),"round resets refill both sides from shared kit");
    ((Ghost)field(s,"bot")).remove();((Map<?,?>)field(duel,"sessions")).clear();
   }
  }
  getLogger().info("BOT_KIT_PARITY_PASS three kits, five tiers and endless, all resource counters, rod durability, armor, saved hotbar layout, fixed weapon and round refill");
 }
 public boolean onCommand(CommandSender sender,Command command,String label,String[] args){
  try{
   Player p=Bukkit.getPlayerExact("SocialViewer");check(p!=null,"viewer online");World w=p.getWorld();
   double cx=155419.5,cz=155480.5;
   for(int x=(int)cx-16;x<cx+17;x++)for(int z=(int)cz-16;z<cz+17;z++){w.getBlockAt(x,69,z).setType(Material.STONE);for(int y=70;y<=73;y++)w.getBlockAt(x,y,z).setType(Material.AIR);}
   p.teleport(new Location(w,cx,70,cz-6,0,0));p.setMaxHealth(200);p.setHealth(200);p.setNoDamageTicks(200);p.getInventory().setItem(0,new ItemStack(Material.DIAMOND_SWORD));
   BotDuel duel=new BotDuel(this,x->{});set(duel,"social",new BotSocial(this));
   Class<?> sess=Class.forName("ru.mcapex.tiertests.BotDuel$Sess");Constructor<?> constructor=sess.getDeclaredConstructors()[0];constructor.setAccessible(true);
   Object s=constructor.newInstance(duel,p,BotDuel.Level.T3,BotDuel.Kit.CLASSIC,w);
   ((Map<UUID,Object>)field(duel,"sessions")).put(p.getUniqueId(),s);
   set(s,"brain",new CombatBrain(1));set(s,"clicks",new HumanInput.Click(HumanInput.Style.NORMAL));set(s,"x",cx);set(s,"y",70.0);set(s,"z",cz+4);set(s,"yaw",180.0);set(s,"lastPx",cx);set(s,"lastPz",cz-6);set(s,"lastPy",70.0);
   for(String n:new String[]{"rodCd","bowCd","actCd","webCd","lavaCd","mineCd","nextLapse","boostCd","pillarCd","bpCd"})set(s,n,10000);
   set(s,"gapplesLeft",0);set(s,"arrows",0);set(s,"blocks",0);set(s,"webs",0);set(s,"lavas",0);
   double[][] history=(double[][])field(s,"php");for(int i=0;i<history.length;i++)history[i]=new double[]{cx,cz-6};
   ((Random)field(s,"rnd")).setSeed(8);Ghost bot=(Ghost)field(s,"bot");bot.spawn(cx,70,cz+4,180,new ItemStack(Material.DIAMOND_SWORD));
   for(int i=0;i<18;i++)invoke(duel,"step",new Class<?>[]{sess},s);
   check((double)field(s,"z")<cz+3,"live controller approaches opponent");
   set(s,"mvx",.1);set(s,"mvz",.2);set(s,"vx",.05);set(s,"vz",-.04);set(s,"hurtTicks",0);set(s,"blockHitT",0);
   Class<?>[] damage={sess,double.class,double.class,double.class,double.class,double.class,boolean.class};
   invoke(duel,"damageBot",damage,s,4.0,1.0,0.0,.5274,.35,false);
   check(Math.abs((double)field(s,"vx")-.6024)<.0001&&Math.abs((double)field(s,"vz")-.08)<.0001,"knockback preserves half total prior motion");
   set(s,"hurtTicks",0);set(s,"ticks",25);invoke(duel,"damageBot",damage,s,4.0,1.0,0.0,.5274,.35,false);
   HumanMovement.Recovery recovery=(HumanMovement.Recovery)field(s,"recovery");check(!recovery.active(25)&&recovery.active(33),"native damage schedules delayed escape");
   invoke(duel,"step",new Class<?>[]{sess},s);check(Math.hypot((double)field(s,"mvx"),(double)field(s,"mvz"))>.0001,"keyboard input continues during hurt animation");
   set(s,"hp",14.0);((CombatBrain)field(s,"brain")).healNow=false;set(s,"botHand",Material.FISHING_ROD);set(s,"holdT",10);
   check((boolean)invoke(duel,"rodOpening",new Class<?>[]{sess,double.class},s,4.0),"hook hit starts bounded sword follow-up");
   check((int)field(s,"rodFollow")==12&&(int)field(s,"holdT")<=4&&field(s,"botHand")==Material.FISHING_ROD,"switching to sword takes reaction time");
   set(s,"x",cx);set(s,"y",70.0);set(s,"z",cz-3);set(s,"yaw",180.0);set(s,"atkCd",0);set(s,"mvx",0.0);set(s,"mvz",0.0);set(s,"vx",0.0);set(s,"vz",0.0);
   int swings=bot.swings();for(int i=0;i<2;i++)invoke(duel,"step",new Class<?>[]{sess},s);check(bot.swings()==swings,"rod in hand cannot execute sword swings");
   for(int i=0;i<3;i++)invoke(duel,"step",new Class<?>[]{sess},s);check(field(s,"botHand")==Material.DIAMOND_SWORD,"weapon switches to sword before next melee attack");
   bot.remove();((Map<?,?>)field(duel,"sessions")).clear();
   webChecks(duel,constructor,p,w,cx,cz,sess);
   memoryChecks(duel,constructor,p,w,cx,cz,sess);
   kitParity(duel,constructor,p,w,sess);
   Ghost ghost=new Ghost(this,p,w,"MovementFixture","11111111-1111-1111-1111-111111111111");ghost.spawn(cx,70,cz,0,new ItemStack(Material.DIAMOND_SWORD));
   for(int i=1;i<=12;i++)ghost.move(cx+i*.125,70,cz,0,0,false,false);
   check((int)field(ghost,"wireX")==Math.floor((cx+1.5)*32),"relative packet position has no rounding drift");ghost.move(cx+12,70,cz,0,0,false,false);ghost.remove();
   p.setMaxHealth(20);p.setHealth(20);
   getLogger().info("BOT_MOVEMENT_NATIVE_PASS approach, inherited momentum, input during knockback, delayed recovery, relative movement and large teleport");
   return super.onCommand(sender,command,label,args);
  }catch(Throwable e){e.printStackTrace();getLogger().severe("BOT_MOVEMENT_FAIL "+e);return true;}
 }
}
