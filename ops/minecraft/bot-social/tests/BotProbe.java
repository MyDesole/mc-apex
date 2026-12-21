package ru.mcapex.tiertests;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.lang.reflect.*;

public final class BotProbe extends JavaPlugin {
 void check(boolean b,String message){if(!b)throw new AssertionError(message);}
 Object field(Object o,String n)throws Exception{Field f=o.getClass().getDeclaredField(n);f.setAccessible(true);return f.get(o);}
 void set(Object o,String n,Object v)throws Exception{Field f=o.getClass().getDeclaredField(n);f.setAccessible(true);f.set(o,v);}
 public boolean onCommand(CommandSender sender,Command cmd,String label,String[] args){
  try{
   Player p=Bukkit.getPlayerExact("SocialViewer");check(p!=null,"viewer");
   BotSocial social=new BotSocial(this);
   for(int i=0;i<100;i++)check(social.pick(p).name.equals("FixtureSkin12345"),"excluded online name");
   check(BotSocial.reply("gg!")==BotSocial.Event.GG,"gg reply");
   check(BotSocial.reply("изи")==BotSocial.Event.EZ,"ez reply");
   check(BotSocial.reply("у меня лаги")==BotSocial.Event.LAG,"lag reply");
   check(BotSocial.reply("бот?")==BotSocial.Event.BOT,"bot reply");
   check(BotSocial.reply("обычный текст")==null,"unrelated chat");
   BotSocial.State state=new BotSocial.State();Set<String> seen=new HashSet<String>();
   for(int i=0;i<8;i++)check(seen.add(social.phrase(state,BotSocial.Event.WIN)),"repetition");
   social.enabled(p.getUniqueId(),false);check(!new BotSocial(this).enabled(p.getUniqueId()),"mute persistence");
   social.enabled(p.getUniqueId(),true);
   BotReplay.Rec r=new BotReplay.Rec();r.nick=p.getName();r.uuid=p.getUniqueId();r.botNick="FixtureSkin12345";r.botSkinUuid="11111111-1111-1111-1111-111111111111";
   for(int i=0;i<60;i++){float[] fr=new float[17];fr[0]=i;fr[16]=3;r.frames.add(fr);}
   r.blocks.add(new int[]{1,2,3,4,5,6});r.projs.add(new float[]{1,2,0,4,5,6,7,8,1});
   BotReplay.save(this,r);File file=new File(BotReplay.dir(this,r.uuid),r.started+".bin");
   BotReplay.Rec loaded=BotReplay.load(file);check(loaded.botNick.equals(r.botNick)&&loaded.botSkinUuid.equals(r.botSkinUuid),"identity roundtrip");
   check(loaded.frames.size()==60&&loaded.frames.get(59)[0]==59&&loaded.blocks.get(0)[5]==6&&loaded.projs.get(0)[8]==1,"replay payload");
   ByteArrayOutputStream bytes=new ByteArrayOutputStream();
   try(InputStream in=new GZIPInputStream(new FileInputStream(file))){byte[] buf=new byte[4096];int n;while((n=in.read(buf))>0)bytes.write(buf,0,n);}
   byte[] raw=bytes.toByteArray();int metadata=4+2+r.botNick.length()+2+r.botSkinUuid.length();
   for(int cut:new int[]{metadata,metadata+4+36}){
    File old=new File(getDataFolder(),"old-"+cut+".bin");
    try(OutputStream out=new GZIPOutputStream(new FileOutputStream(old))){out.write(raw,0,raw.length-cut);}
    BotReplay.Rec legacy=BotReplay.load(old);check(legacy.botNick.isEmpty()&&legacy.frames.size()==60,"legacy replay");
   }
   BotDuel duel=new BotDuel(this,x->{});set(duel,"social",social);
   Class<?> sess=Class.forName("ru.mcapex.tiertests.BotDuel$Sess"),lv=Class.forName("ru.mcapex.tiertests.BotDuel$Level"),kit=Class.forName("ru.mcapex.tiertests.BotDuel$Kit");
   Field level=lv.getDeclaredField("T5");level.setAccessible(true);
   Constructor<?> ctor=sess.getDeclaredConstructors()[0];ctor.setAccessible(true);
   Object session=ctor.newInstance(duel,p,level.get(null),kit.getEnumConstants()[0],p.getWorld());
   Map<UUID,Object> sessions=(Map<UUID,Object>)field(duel,"sessions");sessions.put(p.getUniqueId(),session);
   Ghost ghost=(Ghost)field(session,"bot");Location l=p.getLocation();ghost.spawn(l.getX()+2,l.getY(),l.getZ(),0,null);
   Method say=BotDuel.class.getDeclaredMethod("say",sess,BotSocial.Event.class,boolean.class);say.setAccessible(true);
   say.invoke(duel,session,BotSocial.Event.HELLO,true);say.invoke(duel,session,BotSocial.Event.WIN,true);
   Bukkit.getScheduler().runTaskLater(this,()->{
    try{
     BotSocial.State chat=(BotSocial.State)field(session,"chat");check(chat.lastSent>0&&!chat.pending,"delivery");
     long last=chat.lastSent;say.invoke(duel,session,BotSocial.Event.WIN,true);check(!chat.pending&&chat.lastSent==last,"cooldown");
     chat.lastSent=0;say.invoke(duel,session,BotSocial.Event.EZ,true);social.enabled(p.getUniqueId(),false);
     Bukkit.getScheduler().runTaskLater(this,()->{
      try{
       check(chat.lastSent==0&&!chat.pending,"muted queued speech");
       social.enabled(p.getUniqueId(),true);say.invoke(duel,session,BotSocial.Event.LOSE,true);sessions.clear();
       Bukkit.getScheduler().runTaskLater(this,()->{
        try{check(chat.lastSent==0&&!chat.pending,"stale session");getLogger().info("BOT_SOCIAL_PASS");}
        catch(Throwable e){getLogger().severe("BOT_SOCIAL_FAIL "+e);}
       },65L);
      }catch(Throwable e){getLogger().severe("BOT_SOCIAL_FAIL "+e);}
     },65L);
    }catch(Throwable e){getLogger().severe("BOT_SOCIAL_FAIL "+e);}
   },65L);
  }catch(Throwable e){e.printStackTrace();getLogger().severe("BOT_SOCIAL_FAIL "+e);}
  return true;
 }
}
