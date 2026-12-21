package ru.mcapex.diagnostics;

import apex.diagnostics.CoreProbe;
import com.comphenix.protocol.*;
import com.comphenix.protocol.events.*;
import com.comphenix.protocol.wrappers.EnumWrappers;
import net.minecraft.server.v1_8_R3.*;
import org.bukkit.Bukkit;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.plugin.RegisteredListener;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.management.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Always-on bounded, read-only flight recorder. It does not adjust reach, damage, movement or anticheat. */
public final class CombatDiagnostics extends JavaPlugin implements Listener {
    private final String boot=UUID.randomUUID().toString();
    private final AtomicLong sequence=new AtomicLong(),attacks=new AtomicLong(),packetDrops=new AtomicLong();
    private final ConcurrentHashMap<Integer,UUID> knownPlayers=new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID,Pending> pending=new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID,LinkedHashMap<Integer,Pose>> poses=new ConcurrentHashMap<>();
    private final ThreadLocal<Attempt> current=new ThreadLocal<>();
    private final Deque<Map<String,Object>> recent=new ArrayDeque<>();
    private final double[] durations=new double[1200];
    private int durationCount;
    private volatile double lastWindowP95,maxTick;
    private volatile boolean recording=true,alive=true;
    private PacketAdapter packets;
    private RotatingLog log;
    private Thread sampler;
    private volatile long lastSpike;
    private final ConcurrentHashMap<String,AtomicLong> totals=new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String,Long> lastDetail=new ConcurrentHashMap<>();
    private long lastDump;
    private final AtomicLong sampled=new AtomicLong();
    private long lastHeartbeat;
    static final class Pose {
        final double x,y,z;final long ns;
        Pose(double x,double y,double z){this.x=x;this.y=y;this.z=z;ns=System.nanoTime();}
        Map<String,Object> json(){return row("x",x,"y",y,"z",z,"age_ms",(System.nanoTime()-ns)/1000000.0);}
    }
    static final class Arrival {
        final long id,ns;final int target,cps;final Map<String,Object> pose;
        Arrival(long id,int target,int cps,Map<String,Object> pose){this.id=id;this.target=target;this.cps=cps;this.pose=pose;ns=System.nanoTime();}
    }
    static final class Pending {
        final Deque<Arrival> items=new ArrayDeque<>();
        final Deque<Long> clicks=new ArrayDeque<>();
        synchronized int cps(long now){while(!clicks.isEmpty()&&now-clicks.peekFirst()>1000000000L)clicks.removeFirst();if(clicks.size()<1024)clicks.addLast(now);return clicks.size();}
        synchronized boolean add(Arrival a){if(items.size()>=128)return false;items.addLast(a);return true;}
        synchronized Arrival take(int entity){
            Iterator<Arrival> it=items.iterator();while(it.hasNext()){Arrival a=it.next();if(a.target==entity){it.remove();return a;}}return null;
        }
        synchronized List<Arrival> expire(long before){List<Arrival> out=new ArrayList<>();while(!items.isEmpty()&&items.peekFirst().ns<before)out.add(items.removeFirst());return out;}
    }
    static final class Attempt {
        final long id,started=System.nanoTime();final EntityPlayer a,b;
        final Map<String,Object> data;final List<Map<String,Object>> changes=new ArrayList<>(),gates=new ArrayList<>();
        final IdentityHashMap<org.bukkit.event.Event,Map<String,Object>> before=new IdentityHashMap<>();
        boolean entered,eventSeen,eventCancelled,exit;
        double reach=Double.NaN,finalDamage;
        Attempt(long id,EntityPlayer a,EntityPlayer b,Map<String,Object> data){this.id=id;this.a=a;this.b=b;this.data=data;}
    }
    static Map<String,Object> row(Object... pairs){
        Map<String,Object> out=new LinkedHashMap<>();
        for(int i=0;i<pairs.length;i+=2){
            Object v=pairs[i+1];
            if(v instanceof Double&&!Double.isFinite((Double)v)||v instanceof Float&&!Float.isFinite((Float)v))v=null;
            out.put(pairs[i].toString(),v);
        }
        return out;
    }
    private void emit(String type,Map<String,Object> data){
        data.put("type",type);data.put("time_ms",System.currentTimeMillis());data.put("boot",boot);
        log.offer(data);
    }
    @Override public void onEnable(){
        try{
            log=new RotatingLog(getDataFolder().toPath());
            for(Player p:Bukkit.getOnlinePlayers())knownPlayers.put(p.getEntityId(),p.getUniqueId());
            Bukkit.getPluginManager().registerEvents(this,this);
            packets=new PacketAdapter(this,ListenerPriority.MONITOR,
                PacketType.Play.Client.USE_ENTITY,PacketType.Play.Server.ENTITY_VELOCITY,
                PacketType.Play.Server.NAMED_ENTITY_SPAWN,PacketType.Play.Server.ENTITY_TELEPORT,
                PacketType.Play.Server.REL_ENTITY_MOVE,PacketType.Play.Server.REL_ENTITY_MOVE_LOOK){
                public void onPacketReceiving(PacketEvent event){receive(event);}
                public void onPacketSending(PacketEvent event){sent(event);}
            };
            ProtocolLibrary.getProtocolManager().addPacketListener(packets);
            CoreProbe.sink=this::core;
            lastHeartbeat=System.nanoTime();
            Bukkit.getScheduler().runTaskTimer(this,this::heartbeat,1L,1L);
            sampler=new Thread(this::sample,"ApexCombatDiagnostics-stack-sampler");sampler.setDaemon(true);sampler.start();
            emit("enabled",row("schema",1,"budget_mib",64,"notes","decoded outbound entity position is not the rendered client model"));
            getLogger().info("Always-on combat and slow-tick recorder enabled; bounded 64 MiB log budget; gameplay unchanged.");
        }catch(Exception|LinkageError error){
            getLogger().severe("Recorder unavailable: "+error.getClass().getSimpleName());Bukkit.getPluginManager().disablePlugin(this);
        }
    }
    @EventHandler public void join(PlayerJoinEvent e){knownPlayers.put(e.getPlayer().getEntityId(),e.getPlayer().getUniqueId());}
    @EventHandler public void quit(PlayerQuitEvent e){
        knownPlayers.remove(e.getPlayer().getEntityId());poses.remove(e.getPlayer().getUniqueId());pending.remove(e.getPlayer().getUniqueId());
    }
    @EventHandler public void world(PlayerChangedWorldEvent e){poses.remove(e.getPlayer().getUniqueId());}
    private void receive(PacketEvent event){
        if(!recording)return;
        try{
            if(event.getPacket().getEntityUseActions().read(0)!=EnumWrappers.EntityUseAction.ATTACK)return;
            int target=event.getPacket().getIntegers().read(0);if(!knownPlayers.containsKey(target))return;
            UUID id=event.getPlayer().getUniqueId();long number=sequence.incrementAndGet();
            Map<String,Object> pose=null;
            LinkedHashMap<Integer,Pose> view=poses.get(id);
            if(view!=null)synchronized(view){Pose p=view.get(target);if(p!=null)pose=p.json();}
            Pending waiting=pending.computeIfAbsent(id,k->new Pending());
            Arrival arrival=new Arrival(number,target,waiting.cps(System.nanoTime()),pose);
            if(!event.isCancelled()&&!waiting.add(arrival))packetDrops.incrementAndGet();
            if(event.isCancelled()||number%20==0)emit("attack_packet",row("id",number,"attacker",id.toString(),"target_entity",target,
                "cancelled_at_protocollib_monitor",event.isCancelled(),"observed_attack_cps",arrival.cps,"outbound_decoded_position",pose));
        }catch(RuntimeException error){packetDrops.incrementAndGet();}
    }
    private void sent(PacketEvent event){
        if(!recording||event.isCancelled())return;
        try{
            UUID viewer=event.getPlayer().getUniqueId();
            int entity=event.getPacket().getIntegers().read(0);if(!knownPlayers.containsKey(entity))return;
            if(event.getPacketType()==PacketType.Play.Server.ENTITY_VELOCITY){
                if(!viewer.equals(knownPlayers.get(entity)))return;
                emit("velocity_packet",row("viewer",viewer.toString(),"entity",entity,
                    "x",event.getPacket().getIntegers().read(1)/8000.0,
                    "y",event.getPacket().getIntegers().read(2)/8000.0,
                    "z",event.getPacket().getIntegers().read(3)/8000.0));
                return;
            }
            LinkedHashMap<Integer,Pose> view=poses.computeIfAbsent(viewer,k->new LinkedHashMap<Integer,Pose>());
            synchronized(view){
                Pose p;
                if(event.getPacketType()==PacketType.Play.Server.NAMED_ENTITY_SPAWN||event.getPacketType()==PacketType.Play.Server.ENTITY_TELEPORT){
                    p=new Pose(event.getPacket().getIntegers().read(1)/32.0,event.getPacket().getIntegers().read(2)/32.0,event.getPacket().getIntegers().read(3)/32.0);
                }else{
                    Pose old=view.get(entity);if(old==null)return;
                    p=new Pose(old.x+event.getPacket().getBytes().read(0)/32.0,
                        old.y+event.getPacket().getBytes().read(1)/32.0,old.z+event.getPacket().getBytes().read(2)/32.0);
                }
                view.put(entity,p);if(view.size()>256)view.remove(view.keySet().iterator().next());
            }
        }catch(RuntimeException error){packetDrops.incrementAndGet();}
    }
    private static Map<String,Object> state(EntityPlayer p){
        AxisAlignedBB box=p.getBoundingBox();
        return row("name",p.getName(),"uuid",p.getUniqueID().toString(),"entity",p.getId(),
            "x",p.locX,"y",p.locY,"z",p.locZ,"yaw",p.yaw,"pitch",p.pitch,"ping_ms",p.ping,
            "dead",p.dead,"last_yaw",p.lastYaw,"last_pitch",p.lastPitch,"health",p.getHealth(),"absorption",p.getAbsorptionHearts(),"no_damage_ticks",p.noDamageTicks,
            "max_no_damage_ticks",p.maxNoDamageTicks,"last_damage",p.lastDamage,"spawn_invulnerable_ticks",p.invulnerableTicks,
            "abilities_invulnerable",p.abilities.isInvulnerable,"gamemode",p.playerInteractManager.getGameMode().name(),
            "motion_x",p.motX,"motion_y",p.motY,"motion_z",p.motZ,"velocity_changed",p.velocityChanged,
            "box",Arrays.asList(box.a,box.b,box.c,box.d,box.e,box.f));
    }
    private void core(String type,Object[] values){
        if(!recording)return;
        if(type.equals("tick")){
            double ms=(Double)values[0];maxTick=Math.max(maxTick,ms);
            if(ms>75)emit("slow_tick",row("work_ms",ms,"tick",MinecraftServer.currentTick));
            durations[durationCount++]=ms;
            if(durationCount==durations.length){
                double[] sorted=durations.clone();Arrays.sort(sorted);lastWindowP95=sorted[1139];
                emit("tick_window",row("ticks",sorted.length,"p50_ms",sorted[599],"p95_ms",sorted[1139],"p99_ms",sorted[1187],"max_ms",sorted[1199]));
                Map<String,Object> counters=new LinkedHashMap<>();
                for(Map.Entry<String,AtomicLong> entry:totals.entrySet())counters.put(entry.getKey(),entry.getValue().get());
                emit("outcome_totals",row("attacks",attacks.get(),"totals",counters,"details_sampled",sampled.get(),
                    "queue_dropped",log.dropped.get(),"packet_observation_errors",packetDrops.get()));
                durationCount=0;
            }
            return;
        }
        if(type.equals("begin")){
            current.remove();
            EntityPlayer a=(EntityPlayer)values[0];Object target=values[1];
            if(!(target instanceof EntityPlayer))return;EntityPlayer b=(EntityPlayer)target;
            Pending waiting=pending.get(a.getUniqueID());Arrival incoming=waiting==null?null:waiting.take(b.getId());
            long id=incoming==null?sequence.incrementAndGet():incoming.id;
            Map<String,Object> data=row("id",id,"tick",MinecraftServer.currentTick,
                "attacker",state(a),"victim",state(b),"world",a.world.getWorldData().getName(),
                "route_thread",Thread.currentThread().getName(),"route_on_tick_thread",Thread.currentThread()==CoreProbe.tickThread,
                "tick_age_ms",(System.nanoTime()-CoreProbe.lastTickStartedNs)/1000000.0,"last_tick_work_ms",CoreProbe.lastTickWorkMs,
                "observed_attack_cps",incoming==null?null:incoming.cps,"packet_to_route_ms",incoming==null?null:(System.nanoTime()-incoming.ns)/1000000.0,
                "outbound_decoded_position",incoming==null?null:incoming.pose);
            current.set(new Attempt(id,a,b,data));return;
        }
        Attempt attempt=current.get();if(attempt==null)return;
        switch(type){
            case "reach":attempt.reach=(Double)values[0];attempt.data.put("core_reach_score_squared",Double.isFinite(attempt.reach)?attempt.reach:null);break;
            case "compensated_box":
                AxisAlignedBB box=(AxisAlignedBB)values[0];attempt.data.put("server_compensated_box",Arrays.asList(box.a,box.b,box.c,box.d,box.e,box.f));break;
            case "attack_enter":attempt.entered=true;break;
            case "attack_exit":attempt.exit=true;break;
            case "attack_exception":attempt.data.put("exception",values[0]);break;
            case "damage_return":
                if(values[0]==attempt.b){
                    String site=(String)values[4];boolean accepted=(Boolean)values[3];
                    if(attempt.gates.size()<32)attempt.gates.add(row("site",site,"accepted",accepted,"amount",values[2]));
                    if(!accepted&&!site.endsWith(":delegated"))attempt.data.put("confirmed_core_reject",site);
                }break;
            case "handler_before":case "handler_after":handler(attempt,(RegisteredListener)values[0],(org.bukkit.event.Event)values[1],type.equals("handler_before"));break;
            case "end":finish(attempt);current.remove();break;
            default:break;
        }
    }
    private void handler(Attempt a,RegisteredListener listener,org.bukkit.event.Event raw,boolean before){
        if(!(raw instanceof EntityDamageByEntityEvent))return;
        EntityDamageByEntityEvent event=(EntityDamageByEntityEvent)raw;
        if(event.getCause()!=EntityDamageEvent.DamageCause.ENTITY_ATTACK
            ||event.getEntity().getEntityId()!=a.b.getId()||event.getDamager().getEntityId()!=a.a.getId())return;
        a.eventSeen=true;
        Map<String,Object> snapshot=row("cancelled",event.isCancelled(),"base",event.getDamage(),"final",event.getFinalDamage());
        if(before){a.before.put(event,snapshot);return;}
        Map<String,Object> old=a.before.remove(event);
        if(old!=null&&!old.equals(snapshot)&&a.changes.size()<32)
            a.changes.add(row("plugin",listener.getPlugin().getName(),"listener",listener.getListener().getClass().getName(),
                "priority",listener.getPriority().name(),"before",old,"after",snapshot));
        a.eventCancelled=event.isCancelled();a.finalDamage=event.getFinalDamage();
    }
    static String outcome(boolean entered,boolean cancelled,boolean eventSeen,double before,double after,String confirmed,double reach){
        if(!entered)return Double.isInfinite(reach)?"core_reach_or_visibility_gate":Double.isNaN(reach)?"not_dispatched_to_attack":"core_reach_gate";
        if(cancelled)return "bukkit_damage_cancelled";
        if(confirmed!=null)return confirmed;
        if(after<before)return "health_decreased";
        return eventSeen?"event_without_health_decrease":"attack_without_damage_event_unresolved";
    }
    private void finish(Attempt a){
        Map<String,Object> after=state(a.b);
        @SuppressWarnings("unchecked") Map<String,Object> before=(Map<String,Object>)a.data.get("victim");
        String reason=outcome(a.entered,a.eventCancelled,a.eventSeen,((Number)before.get("health")).doubleValue(),
            a.b.getHealth(),(String)a.data.get("confirmed_core_reject"),a.reach);
        a.data.put("outcome",reason);a.data.put("attack_called",a.entered);a.data.put("attack_returned",a.exit);
        a.data.put("damage_event_seen",a.eventSeen);a.data.put("final_damage",a.eventSeen?a.finalDamage:null);
        a.data.put("victim_after",after);a.data.put("listener_changes",a.changes);a.data.put("core_damage_results",a.gates);
        a.data.put("route_duration_ms",(System.nanoTime()-a.started)/1000000.0);
        attacks.incrementAndGet();
        totals.computeIfAbsent(reason,k->new AtomicLong()).incrementAndGet();
        boolean expected=reason.equals("health_decreased")||reason.endsWith(":no_damage_window")||reason.endsWith(":spawn_invulnerable");
        a.data.put("time_ms",System.currentTimeMillis());a.data.put("type","attack_result");a.data.put("boot",boot);
        String key=a.a.getUniqueID()+":"+a.b.getId();
        Long previous=lastDetail.get(key);long now=System.nanoTime();
        if(a.id%20==0||!expected&&(previous==null||now-previous>200000000L)){
            emit("attack_result",a.data);lastDetail.put(key,now);
        }else sampled.incrementAndGet();
        synchronized(recent){recent.addLast(a.data);while(recent.size()>200)recent.removeFirst();}
    }
    private void heartbeat(){
        if(!recording)return;long now=System.nanoTime();
        if(now-lastHeartbeat<1000000000L)return;lastHeartbeat=now;
        lastDetail.entrySet().removeIf(entry->now-entry.getValue()>60000000000L);
        for(Map.Entry<UUID,Pending> entry:pending.entrySet())for(Arrival old:entry.getValue().expire(now-3000000000L))
            emit("packet_without_core_dispatch",row("id",old.id,"attacker",entry.getKey().toString(),"target_entity",old.target,
                "note","No matching core callback was observed within 3 seconds; this does not prove a valid hit was lost."));
    }
    private void sample(){
        long observed=0;int samples=0;long lastSample=0;
        while(alive){
            try{
                Thread.sleep(10);if(!recording)continue;
                long start=CoreProbe.lastTickStartedNs;if(start==0)continue;
                if(start!=observed){observed=start;samples=0;}
                long now=System.nanoTime();double elapsed=(now-start)/1000000.0;
                if(elapsed<100||samples>=4||now-lastSample<50000000L)continue;
                Thread main=CoreProbe.tickThread;if(main==null)continue;
                StackTraceElement[] frames=main.getStackTrace();List<String> stack=new ArrayList<>();
                for(int i=0;i<Math.min(48,frames.length);i++)stack.add(frames[i].toString());
                emit("stall_stack",row("tick",MinecraftServer.currentTick,"age_ms",elapsed,"inside_tick",CoreProbe.inTick,
                    "main_thread_state",main.getState().name(),"stack",stack));
                if(samples==0)dumpRecent("pre_stall",20);
                lastSpike=System.currentTimeMillis();samples++;lastSample=now;
            }catch(InterruptedException ignored){}catch(RuntimeException error){packetDrops.incrementAndGet();}
        }
    }
    private synchronized void dumpRecent(String reason,int limit){
        long now=System.nanoTime();if(reason.equals("pre_stall")&&now-lastDump<30000000000L)return;
        synchronized(recent){if(recent.isEmpty())return;lastDump=now;int skip=Math.max(0,recent.size()-limit),i=0;
            for(Map<String,Object> r:recent)if(i++>=skip)emit("attack_context",row("trigger",reason,"attack",new LinkedHashMap<>(r)));
        }
    }
    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){
        if(!sender.hasPermission("apex.diagnostics.admin"))return true;
        String action=args.length==0?"status":args[0].toLowerCase(Locale.ROOT);
        if(action.equals("pause")){recording=false;CoreProbe.sink=null;sender.sendMessage("Диагностика приостановлена.");return true;}
        if(action.equals("resume")){recording=true;CoreProbe.sink=this::core;sender.sendMessage("Диагностика включена.");return true;}
        if(action.equals("profile")){
            org.bukkit.plugin.Plugin spark=Bukkit.getPluginManager().getPlugin("spark");
            if(spark==null||!spark.isEnabled()){sender.sendMessage("spark недоступен.");return true;}
            try{
                java.lang.reflect.Field field=spark.getClass().getDeclaredField("platform");field.setAccessible(true);
                Object platform=field.get(spark);
                Object container=platform.getClass().getMethod("getSamplerContainer").invoke(platform);
                Object active=container.getClass().getMethod("getActiveSampler").invoke(container);
                boolean background=active!=null&&Boolean.TRUE.equals(Class.forName("me.lucko.spark.common.sampler.Sampler",false,spark.getClass().getClassLoader())
                    .getMethod("isRunningInBackground").invoke(active));
                if(active!=null&&!background){sender.sendMessage("Профилировщик уже работает; текущая запись сохранена без изменений.");return true;}
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(),"spark profiler start --only-ticks-over 75 --timeout 60 --interval 4 --save-to-file");
                emit("spark_profile_requested",row("duration_seconds",60,"only_ticks_over_ms",75,"local_file",true));
                sender.sendMessage("Запрошен профиль медленных тиков на 60 секунд. Результат сохраняется локально в plugins/spark.");
            }catch(ReflectiveOperationException error){sender.sendMessage("Версия spark не поддерживает безопасную проверку активного профиля.");}
            return true;
        }
        if(action.equals("mark")){
            String mark=args.length>1?args[1]:"manual";if(!mark.matches("[A-Za-z0-9_-]{1,32}"))return false;
            dumpRecent(mark,200);emit("mark",row("label",mark));sender.sendMessage("Метка сохранена: "+mark);return true;
        }
        if(action.equals("last")&&args.length>1){
            int count=0;synchronized(recent){
                Iterator<Map<String,Object>> it=recent.descendingIterator();
                while(it.hasNext()&&count<5){Map<String,Object> r=it.next();
                    Map<?,?> a=(Map<?,?>)r.get("attacker"),b=(Map<?,?>)r.get("victim");
                    if(!args[1].equalsIgnoreCase(String.valueOf(a.get("name")))&&!args[1].equalsIgnoreCase(String.valueOf(b.get("name"))))continue;
                    sender.sendMessage("#"+r.get("id")+" "+a.get("name")+" -> "+b.get("name")+": "+r.get("outcome"));count++;
                }
            }if(count==0)sender.sendMessage("В последних 200 атаках записей игрока нет.");return true;
        }
        sender.sendMessage("Диагностика: "+(recording?"включена":"пауза")+"; attacks="+attacks+"; p95="+lastWindowP95
            +" ms; maxTick="+maxTick+" ms; queue="+log.queued()+"; dropped="+(log.dropped.get()+packetDrops.get())
            +"; sampled="+sampled+"; ioErrors="+log.errors+"; hookErrors="+CoreProbe.errors+"; lastStall="+lastSpike);
        return true;
    }
    @Override public void onDisable(){
        alive=false;recording=false;CoreProbe.sink=null;
        if(sampler!=null)sampler.interrupt();
        if(packets!=null)ProtocolLibrary.getProtocolManager().removePacketListener(packets);
        if(log!=null){emit("disabled",row("attacks",attacks.get(),"drops",log.dropped.get()+packetDrops.get()));log.close();}
    }
}
