package ru.mcapex.pvpaudit;

import com.comphenix.protocol.*;
import com.comphenix.protocol.events.*;
import com.comphenix.protocol.wrappers.EnumWrappers;
import com.google.gson.Gson;
import net.minecraft.server.v1_8_R3.EntityPlayer;
import net.minecraft.server.v1_8_R3.GenericAttributes;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.plugin.*;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.AtomicLong;

/** No damage, movement, packet or anticheat changes; active only for a named pair and a bounded period. */
public final class PvpAudit extends JavaPlugin implements Listener {
    private static final int LIMIT=20000;
    private final List<Map<String,Object>> rows=new ArrayList<Map<String,Object>>();
    private final List<Trace> traces=new ArrayList<Trace>();
    private final ArrayBlockingQueue<Map<String,Object>> queue=new ArrayBlockingQueue<Map<String,Object>>(1024);
    private final AtomicLong dropped=new AtomicLong();
    private volatile Pair pair;
    private PacketAdapter packets;
    private Trace firstTrace, lastTrace;
    private GrimTrace grimTrace;
    private long end,armed,lastTick,ticks,slowTicks,maxGap,damageEvents,cancelledEvents;
    private long packetsSeen,packetCancelled,velocityPackets,flags;
    private int lineDropped, idleTicks;
    private static final class Pair {
        final UUID a,b;final int ae,be;final String an,bn;
        Pair(Player a,Player b){this.a=a.getUniqueId();this.b=b.getUniqueId();ae=a.getEntityId();be=b.getEntityId();an=a.getName();bn=b.getName();}
        boolean player(UUID id){return a.equals(id)||b.equals(id);}
        boolean attack(UUID id,int target){return a.equals(id)&&target==be||b.equals(id)&&target==ae;}
    }
    public static Map<String,Object> row(String type,Object... values){
        Map<String,Object> r=new LinkedHashMap<String,Object>();r.put("time_ms",System.currentTimeMillis());r.put("type",type);
        for(int i=0;i<values.length;i+=2)r.put(values[i].toString(),values[i+1]);return r;
    }
    @Override public void onEnable(){
        getDataFolder().mkdirs();
        Bukkit.getPluginManager().registerEvents(this,this);
        packets=new PacketAdapter(this,ListenerPriority.MONITOR,PacketType.Play.Client.USE_ENTITY,PacketType.Play.Server.ENTITY_VELOCITY){
            @Override public void onPacketReceiving(PacketEvent event){
                Pair p=pair;if(p==null)return;
                try{
                    if(event.getPacket().getEntityUseActions().read(0)!=EnumWrappers.EntityUseAction.ATTACK)return;
                    int target=event.getPacket().getIntegers().read(0);
                    if(!p.attack(event.getPlayer().getUniqueId(),target))return;
                    offer(row("attack_packet","attacker",event.getPlayer().getUniqueId().toString(),"target_entity",target,"cancelled_at_protocollib",event.isCancelled()));
                }catch(RuntimeException error){offer(row("packet_decode_error","class",error.getClass().getSimpleName()));}
            }
            @Override public void onPacketSending(PacketEvent event){
                Pair p=pair;if(p==null)return;
                int entity=event.getPacket().getIntegers().read(0);
                UUID viewer=event.getPlayer().getUniqueId();
                if(!p.player(viewer)||entity!=(p.a.equals(viewer)?p.ae:p.be))return;
                offer(row("velocity_packet","player",viewer.toString(),"x",event.getPacket().getIntegers().read(1)/8000.0,
                    "y",event.getPacket().getIntegers().read(2)/8000.0,"z",event.getPacket().getIntegers().read(3)/8000.0,"cancelled_at_protocollib",event.isCancelled()));
            }
        };
        ProtocolLibrary.getProtocolManager().addPacketListener(packets);
        if(Bukkit.getPluginManager().isPluginEnabled("GrimAC"))try{grimTrace=new GrimTrace(this);}catch(LinkageError error){getLogger().warning("Grim events unavailable; damage/packet audit still available.");}
        Bukkit.getScheduler().runTaskTimer(this,()->tick(),1L,1L);
        getLogger().info("PvP audit ready; inactive until /pvpaudit start or next. No combat changes.");
    }
    private void offer(Map<String,Object> row){if(!queue.offer(row))dropped.incrementAndGet();}
    void grim(UUID id,String check,double violations,boolean cancelled){Pair p=pair;if(p!=null&&p.player(id))offer(row("grim_flag","player",id.toString(),"check",check,"violations",violations,"flag_cancelled",cancelled));}
    private void record(Map<String,Object> row){if(rows.size()<LIMIT)rows.add(row);else lineDropped++;}
    private void tick(){
        long now=System.nanoTime();double gap=lastTick==0?50:(now-lastTick)/1000000.0;lastTick=now;
        if(pair==null){
            if(armed>System.currentTimeMillis())findDuel();else armed=0;
            return;
        }
        ticks++;maxGap=Math.max(maxGap,(long)Math.ceil(gap));if(gap>75)slowTicks++;
        Map<String,Object> sample;int count=0;
        while(count++<1024&&(sample=queue.poll())!=null){
            String type=(String)sample.get("type");
            if(type.equals("attack_packet")){packetsSeen++;if(Boolean.TRUE.equals(sample.get("cancelled_at_protocollib")))packetCancelled++;}
            if(type.equals("velocity_packet"))velocityPackets++;
            if(type.equals("grim_flag"))flags++;
            record(sample);
        }
        if(gap>75)record(row("slow_tick_gap","gap_ms",gap));
        if(ticks%20==0){snapshot(Bukkit.getPlayer(pair.a));snapshot(Bukkit.getPlayer(pair.b));}
        if(System.currentTimeMillis()>=end||Bukkit.getPlayer(pair.a)==null||Bukkit.getPlayer(pair.b)==null)stop("timeout_or_disconnect");
    }
    private void snapshot(Player player){
        if(player==null)return;EntityPlayer handle=((CraftPlayer)player).getHandle();Location pos=player.getLocation();
        record(row("player_state","player",player.getName(),"world",pos.getWorld().getName(),"world_pvp",pos.getWorld().getPVP(),"x",pos.getX(),"y",pos.getY(),"z",pos.getZ(),
            "ping_ms",handle.ping,"spawn_invulnerable_ticks",handle.invulnerableTicks,"gamemode",player.getGameMode().name(),"no_damage_ticks",player.getNoDamageTicks(),"max_no_damage_ticks",player.getMaximumNoDamageTicks(),
            "abilities_invulnerable",handle.abilities.isInvulnerable,"entity_invulnerable",handle.isInvulnerable(net.minecraft.server.v1_8_R3.DamageSource.GENERIC),"health",player.getHealth(),"mode",matchInfo(player)));
    }
    private String matchInfo(Player player){
        try{Object match=match(player);if(match==null)return "none";Object kit=invoke(match,"getKit");return String.valueOf(invoke(kit,"getName"))+":"+String.valueOf(invoke(match,"getState"));}
        catch(Exception ignored){return "unknown";}
    }
    private Object match(Player player)throws Exception{
        Plugin alley=Bukkit.getPluginManager().getPlugin("Alley");if(alley==null)return null;
        Class<?> service=Class.forName("dev.revere.alley.core.profile.ProfileService",false,alley.getClass().getClassLoader());
        Object profiles=invoke(alley,"getService",service);Object profile=invoke(profiles,"getProfile",player.getUniqueId());return invoke(profile,"getMatch");
    }
    private Object invoke(Object o,String name,Object...args)throws Exception{
        if(o==null)return null;
        for(Method m:o.getClass().getMethods())if(m.getName().equals(name)&&m.getParameterTypes().length==args.length)
            try{return m.invoke(o,args);}catch(IllegalArgumentException ignored){}
        return null;
    }
    private void findDuel(){
        if(++idleTicks%20!=0)return;
        List<Player> players=new ArrayList<Player>(Bukkit.getOnlinePlayers());
        for(int i=0;i<players.size();i++)try{
            Object a=match(players.get(i));if(a==null)continue;
            for(int j=i+1;j<players.size();j++)if(a==match(players.get(j))){start(players.get(i),players.get(j),180);armed=0;return;}
        }catch(Exception ignored){}
    }
    private void start(Player a,Player b,int seconds){
        if(pair!=null)stop("replaced");
        rows.clear();queue.clear();dropped.set(0);lineDropped=0;ticks=slowTicks=maxGap=damageEvents=cancelledEvents=packetsSeen=packetCancelled=velocityPackets=flags=0;
        pair=new Pair(a,b);
        if(grimTrace!=null)try{grimTrace.start();}catch(LinkageError|RuntimeException error){getLogger().warning("Grim flag observation unavailable; continuing packet/damage trace.");}
        end=System.currentTimeMillis()+seconds*1000L;lastTick=System.nanoTime();
        record(row("start","attacker",a.getName(),"opponent",b.getName(),"duration_seconds",seconds,
            "note","Passive observation: no Bukkit damage event is NOT proof of a missed valid hit. Invulnerability/core/anticheat filters may suppress events."));
        HandlerList handlers=EntityDamageEvent.getHandlerList();RegisteredListener[] originals=handlers.getRegisteredListeners();
        for(RegisteredListener inner:originals)handlers.unregister(inner);
        for(RegisteredListener inner:originals){Trace trace=new Trace(inner,handlers);traces.add(trace);handlers.register(trace);lastTrace=trace;
            if(firstTrace==null)firstTrace=trace;
            record(row("listener_inventory","plugin",inner.getPlugin().getName(),"listener",inner.getListener().getClass().getName(),"priority",inner.getPriority().name(),"ignore_cancelled",inner.isIgnoringCancelled()));}
        snapshot(a);snapshot(b);getLogger().info("PVP_AUDIT_STARTED "+a.getName()+" vs "+b.getName()+" seconds="+seconds);
    }
    private boolean scoped(EntityDamageEvent event){
        Pair p=pair;
        if(p==null||!(event instanceof EntityDamageByEntityEvent)||!(event.getEntity() instanceof Player))return false;
        EntityDamageByEntityEvent hit=(EntityDamageByEntityEvent)event;
        return hit.getDamager() instanceof Player&&p.attack(hit.getDamager().getUniqueId(),hit.getEntity().getEntityId())&&hit.getCause()==EntityDamageEvent.DamageCause.ENTITY_ATTACK;
    }
    private final class Trace extends RegisteredListener{
        final RegisteredListener inner;final HandlerList handlers;
        Trace(RegisteredListener inner,HandlerList handlers){super(inner.getListener(),null,inner.getPriority(),inner.getPlugin(),false);this.inner=inner;this.handlers=handlers;}
        @Override public void callEvent(Event event)throws EventException{
            if(!(event instanceof EntityDamageEvent)||!scoped((EntityDamageEvent)event)){inner.callEvent(event);return;}
            EntityDamageByEntityEvent hit=(EntityDamageByEntityEvent)event;
            if(this==firstTrace)record(damageSample("damage_initial",hit));
            boolean cancelled=hit.isCancelled();double damage=hit.getDamage(),finalDamage=hit.getFinalDamage();
            try{inner.callEvent(event);}finally{
                if(cancelled!=hit.isCancelled()||damage!=hit.getDamage()||finalDamage!=hit.getFinalDamage())
                    record(row("listener_change","plugin",inner.getPlugin().getName(),"listener",inner.getListener().getClass().getName(),"priority",inner.getPriority().name(),
                        "attacker",hit.getDamager().getName(),"victim",hit.getEntity().getName(),"cancelled_before",cancelled,"cancelled_after",hit.isCancelled(),"damage_before",damage,"damage_after",hit.getDamage(),"final_before",finalDamage,"final_after",hit.getFinalDamage()));
                if(this==lastTrace)damage(hit);
            }
        }
    }
    @EventHandler(priority=EventPriority.MONITOR)public void observer(EntityDamageByEntityEvent event){ /* Keeps one observer in the handler list even on a bare test server. */ }
    private void damage(EntityDamageByEntityEvent event){
        if(!scoped(event))return;damageEvents++;if(event.isCancelled())cancelledEvents++;
        record(damageSample("damage_final",event));
    }
    private Map<String,Object> damageSample(String type,EntityDamageByEntityEvent event){
        Player attacker=(Player)event.getDamager(),victim=(Player)event.getEntity();
        EntityPlayer handle=((CraftPlayer)attacker).getHandle();
        ItemStack held=attacker.getItemInHand();
        return row(type,"attacker",attacker.getName(),"victim",victim.getName(),
            "event",System.identityHashCode(event),"cancelled",event.isCancelled(),"damage",event.getDamage(),
            "final_damage",event.getFinalDamage(),"held_slot",attacker.getInventory().getHeldItemSlot(),
            "held_item",held==null?Material.AIR.name():held.getType().name(),
            "attack_attribute",handle.getAttributeInstance(GenericAttributes.ATTACK_DAMAGE).getValue(),
            "strength",attacker.hasPotionEffect(PotionEffectType.INCREASE_DAMAGE),
            "distance_feet",attacker.getWorld().equals(victim.getWorld())?attacker.getLocation().distance(victim.getLocation()):-1,
            "ping_a",handle.ping,"ping_b",((CraftPlayer)victim).getHandle().ping,"no_damage_ticks",victim.getNoDamageTicks());
    }
    private String summary(){return "packets="+packetsSeen+", cancelled_at_ProtocolLib="+packetCancelled+", damage_events="+damageEvents+", cancelled_events="+cancelledEvents+", velocity="+velocityPackets+", grim_flags="+flags+", tick_gaps_over_75ms="+slowTicks+", max_gap_ms="+maxGap+", dropped="+(dropped.get()+lineDropped);}
    private void stop(String reason){
        if(pair==null)return;
        String names=pair.an+"-"+pair.bn;pair=null;
        if(grimTrace!=null)try{grimTrace.stop();}catch(LinkageError|RuntimeException ignored){}
        for(Trace trace:traces)trace.handlers.unregister(trace);
        for(Trace trace:traces)trace.handlers.register(trace.inner);
        traces.clear();firstTrace=null;lastTrace=null;record(row("summary","reason",reason,"counters",summary()));
        final List<Map<String,Object>> output=new ArrayList<Map<String,Object>>(rows);rows.clear();queue.clear();
        final File file=new File(getDataFolder(),"audit-"+System.currentTimeMillis()+"-"+names+".jsonl");
        Runnable write=()->{
            try(PrintWriter out=new PrintWriter(new OutputStreamWriter(new FileOutputStream(file),StandardCharsets.UTF_8))){Gson gson=new Gson();for(Map<String,Object> row:output)out.println(gson.toJson(row));}
            catch(IOException error){getLogger().severe("Audit write failed: "+error.getClass().getSimpleName());}
        };
        if(isEnabled())Bukkit.getScheduler().runTaskAsynchronously(this,write);else write.run();
        getLogger().info("PVP_AUDIT_STOPPED "+file.getName()+" "+summary());
    }
    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){
        if(!sender.hasPermission("apexpvpaudit.admin"))return true;
        if(args.length==0||args[0].equalsIgnoreCase("status")){sender.sendMessage("PvP audit: "+(pair==null?(armed>System.currentTimeMillis()?"armed for next duel":"inactive"):pair.an+" vs "+pair.bn)+"; "+summary());return true;}
        if(args[0].equalsIgnoreCase("stop")){armed=0;stop("manual");sender.sendMessage("PvP audit stopped; listeners restored.");return true;}
        if(args[0].equalsIgnoreCase("next")){if(pair!=null){sender.sendMessage("Audit already running.");return true;}armed=System.currentTimeMillis()+15*60*1000;sender.sendMessage("Next Alley duel will be recorded for 180s. Arming expires in 15 minutes.");return true;}
        if(args[0].equalsIgnoreCase("start")&&args.length>=3){
            Player a=Bukkit.getPlayerExact(args[1]),b=Bukkit.getPlayerExact(args[2]);
            if(a==null||b==null||a==b||!a.getWorld().equals(b.getWorld())){sender.sendMessage("Укажи двух игроков онлайн в одном мире.");return true;}
            int seconds=120;try{if(args.length>3)seconds=Integer.parseInt(args[3]);}catch(NumberFormatException ignored){}
            armed=0;start(a,b,Math.max(10,Math.min(300,seconds)));sender.sendMessage("Passive PvP audit started. Combat rules unchanged.");return true;
        }
        return false;
    }
    @Override public void onDisable(){armed=0;stop("plugin_disable");if(packets!=null)ProtocolLibrary.getProtocolManager().removePacketListener(packets);}
}
