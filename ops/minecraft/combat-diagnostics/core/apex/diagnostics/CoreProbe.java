package apex.diagnostics;

import java.util.function.BiConsumer;
import net.minecraft.server.v1_8_R3.*;

/** Transparent observation only. The original methods and their return values are always preserved. */
public final class CoreProbe {
    public static volatile BiConsumer<String,Object[]> sink;
    public static volatile long tickStartedNs,lastTickStartedNs,lastTickEndedNs;
    public static volatile double lastTickWorkMs;
    public static volatile Thread tickThread;
    public static volatile boolean inTick;
    public static final java.util.concurrent.atomic.AtomicLong errors=new java.util.concurrent.atomic.AtomicLong();
    private static final ThreadLocal<Boolean> active=new ThreadLocal<>();
    private static void send(String type,Object... values) {
        BiConsumer<String,Object[]> observer=sink;
        if(observer==null)return;
        try {observer.accept(type,values);}catch(Throwable error){errors.incrementAndGet();}
    }
    public static void tickStart() {
        if(sink==null)return;
        tickThread=Thread.currentThread();tickStartedNs=System.nanoTime();lastTickStartedNs=tickStartedNs;inTick=true;
    }
    public static void tickEnd() {
        if(sink==null||!inTick)return;
        long end=System.nanoTime();lastTickEndedNs=end;inTick=false;
        lastTickWorkMs=(end-tickStartedNs)/1000000.0;
        send("tick",lastTickWorkMs);
    }
    public static void begin(EntityPlayer attacker,PacketPlayInUseEntity packet) {
        if(sink==null||packet.a()!=PacketPlayInUseEntity.EnumEntityUseAction.ATTACK)return;
        Entity target=packet.a(attacker.world);
        if(!(target instanceof EntityPlayer))return;
        active.set(Boolean.TRUE);send("begin",attacker,target);
    }
    public static void end() {if(active.get()!=null){send("end");active.remove();}}
    public static double reach(EntityPlayer attacker,Entity target,PacketPlayInUseEntity packet) {
        double value=ApexAttackReach.distanceSquared(attacker,target,packet);
        if(sink!=null&&packet.a()==PacketPlayInUseEntity.EnumEntityUseAction.ATTACK)send("reach",value);
        return value;
    }
    public static void compensated(AxisAlignedBB box,EntityPlayer attacker,EntityPlayer victim) {
        if(sink!=null&&active.get()!=null)send("compensated_box",box);
    }
    public static void attack(EntityPlayer attacker,Entity target) {
        if(sink!=null)send("attack_enter",attacker,target);
        try{attacker.attack(target);}
        catch(Throwable error){if(sink!=null){send("attack_exception",error.getClass().getName());end();}throw error;}
        if(sink!=null)send("attack_exit",attacker,target);
    }
    public static void damage(boolean accepted,EntityLiving victim,DamageSource source,float amount,String site) {
        if(sink!=null&&active.get()!=null)send("damage_return",victim,source,amount,accepted,site);
    }
    public static void handler(org.bukkit.plugin.RegisteredListener listener,org.bukkit.event.Event event,boolean before) {
        if(sink!=null&&active.get()!=null)send(before?"handler_before":"handler_after",listener,event);
    }
}
