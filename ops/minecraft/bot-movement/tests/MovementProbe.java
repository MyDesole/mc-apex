package ru.mcapex.tiertests;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import java.lang.reflect.*;
import java.util.*;
public final class MovementProbe extends MovementExitBase {
 Object invoke(Object o,String name,Class<?>[] types,Object...args)throws Exception{Method m=o.getClass().getDeclaredMethod(name,types);m.setAccessible(true);return m.invoke(o,args);}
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
   Ghost ghost=new Ghost(this,p,w,"MovementFixture","11111111-1111-1111-1111-111111111111");ghost.spawn(cx,70,cz,0,new ItemStack(Material.DIAMOND_SWORD));
   for(int i=1;i<=12;i++)ghost.move(cx+i*.125,70,cz,0,0,false,false);
   check((int)field(ghost,"wireX")==Math.floor((cx+1.5)*32),"relative packet position has no rounding drift");ghost.move(cx+12,70,cz,0,0,false,false);ghost.remove();
   p.setMaxHealth(20);p.setHealth(20);
   getLogger().info("BOT_MOVEMENT_NATIVE_PASS approach, inherited momentum, input during knockback, delayed recovery, relative movement and large teleport");
   return super.onCommand(sender,command,label,args);
  }catch(Throwable e){e.printStackTrace();getLogger().severe("BOT_MOVEMENT_FAIL "+e);return true;}
 }
}
