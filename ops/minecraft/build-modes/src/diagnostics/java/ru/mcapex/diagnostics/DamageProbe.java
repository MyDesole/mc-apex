package ru.mcapex.diagnostics;

import java.lang.instrument.Instrumentation;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.plugin.*;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;

/** Temporary read-only trace, attached to the JVM; never installed as a gameplay plugin. */
public final class DamageProbe {
    private static PrintWriter out;
    private static String target;
    private static final List<Trace> traces=new ArrayList<>();
    private static String previous="";
    public static void agentmain(String args,Instrumentation instrumentation) throws Exception {
        String[] parts=args.split(";",2);target=parts[0];
        out=new PrintWriter(new OutputStreamWriter(new FileOutputStream(parts[1],true),"UTF-8"),true);
        Plugin host=Bukkit.getPluginManager().getPlugin("Alley");
        Bukkit.getScheduler().runTask(host,() -> {
            try {
                snapshot();
                HandlerList handlers=EntityDamageEvent.getHandlerList();
                for (RegisteredListener inner:handlers.getRegisteredListeners()) {
                    Trace trace=new Trace(inner,handlers);handlers.unregister(inner);handlers.register(trace);traces.add(trace);
                }
                log("TRACE_STARTED listeners="+traces.size());
                final int[] task={0};
                task[0]=Bukkit.getScheduler().scheduleSyncRepeatingTask(host,DamageProbe::snapshot,20,20);
                Bukkit.getScheduler().runTaskLater(host,() -> {
                    for (Trace trace:traces) { trace.handlers.unregister(trace);trace.handlers.register(trace.inner); }
                    Bukkit.getScheduler().cancelTask(task[0]);log("TRACE_STOPPED handlers restored");out.close();
                },2400);
            } catch (Throwable t) { t.printStackTrace(out); }
        });
    }
    private static void log(String text) { out.println(System.currentTimeMillis()+" "+text); }
    private static Object invoke(Object object,String method,Object... args) throws Exception {
        for (Method m:object.getClass().getMethods()) if (m.getName().equals(method) && m.getParameterCount()==args.length) {
            try{return m.invoke(object,args);}catch(IllegalArgumentException ignored){}
        }
        return null;
    }
    private static Object field(Object object,String name) {
        for (Class<?> c=object.getClass();c!=null;c=c.getSuperclass()) try {
            Field f=c.getDeclaredField(name);f.setAccessible(true);return f.get(object);
        } catch (ReflectiveOperationException ignored) {}
        return "unavailable";
    }
    private static void snapshot() {
        try {
            Player p=Bukkit.getPlayerExact(target);
            if(p==null){log("PLAYER_OFFLINE");return;}
            Object handle=((CraftPlayer)p).getHandle();
            String s="STATE "+p.getName()+" world="+p.getWorld().getName()+" pvp="+p.getWorld().getPVP()
                    +" mode="+p.getGameMode()+" hp="+p.getHealth()+" noDamage="+p.getNoDamageTicks()+" maxNoDamage="+p.getMaximumNoDamageTicks()
                    +" abilities.invulnerable="+((CraftPlayer)p).getHandle().abilities.isInvulnerable
                    +" entity.invulnerable="+field(handle,"invulnerable")+" effects="+p.getActivePotionEffects();
            Plugin alley=Bukkit.getPluginManager().getPlugin("Alley");
            Class<?> ps=Class.forName("dev.revere.alley.core.profile.ProfileService",false,alley.getClass().getClassLoader());
            Object service=invoke(alley,"getService",ps),profile=invoke(service,"getProfile",p.getUniqueId());
            Object match=invoke(profile,"getMatch");s+=" profile="+invoke(profile,"getState");
            if(match!=null){
                Object kit=invoke(match,"getKit"),gp=invoke(match,"getFromAllGamePlayers",p);
                s+=" match="+match.getClass().getSimpleName()+" state="+invoke(match,"getState")+" kit="+invoke(kit,"getName")
                        +" noDamageSetting="+invoke(kit,"isSettingEnabled","NoDamage")+" player="+gp;
            }
            if(!s.equals(previous)){log(s);previous=s;}
        }catch(Throwable failure){failure.printStackTrace(out);}
    }
    private static final class Trace extends RegisteredListener {
        final RegisteredListener inner;final HandlerList handlers;
        Trace(RegisteredListener inner,HandlerList handlers){super(inner.getListener(),null,inner.getPriority(),inner.getPlugin(),inner.isIgnoringCancelled());this.inner=inner;this.handlers=handlers;}
        @Override public void callEvent(Event event) throws EventException {
            EntityDamageEvent damage=(EntityDamageEvent)event;
            boolean interested=damage.getEntity() instanceof Player && damage.getEntity().getName().equalsIgnoreCase(target);
            if(!interested){inner.callEvent(event);return;}
            boolean cancelled=damage.isCancelled();double before=damage.getDamage(),finalBefore=damage.getFinalDamage();
            try { inner.callEvent(event); }
            finally {
                if(cancelled!=damage.isCancelled() || before!=damage.getDamage() || finalBefore!=damage.getFinalDamage() || getPriority()==EventPriority.MONITOR) {
                    String attacker="none";
                    if(damage instanceof EntityDamageByEntityEvent){org.bukkit.entity.Entity e=((EntityDamageByEntityEvent)damage).getDamager();attacker=e.getType()+":"+e.getName();}
                    log("DAMAGE victim="+target+" cause="+damage.getCause()+" attacker="+attacker+" plugin="+inner.getPlugin().getName()+" listener="+inner.getListener().getClass().getName()
                            +" priority="+inner.getPriority()+" cancelled="+cancelled+"->"+damage.isCancelled()+" base="+before+"->"+damage.getDamage()+" final="+finalBefore+"->"+damage.getFinalDamage());
                }
            }
        }
    }
}
