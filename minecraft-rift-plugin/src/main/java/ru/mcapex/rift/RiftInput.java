package ru.mcapex.rift;
import io.netty.channel.*;
import net.minecraft.server.v1_8_R3.*;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Q is a game button: swallow the packet before vanilla removes the held item. */
final class RiftInput {
    private static final String KEY="apex_rift_controls";
    private final JavaPlugin plugin;
    private final Consumer<Player> ultimate;
    private final Set<UUID> active=ConcurrentHashMap.newKeySet(),installed=ConcurrentHashMap.newKeySet();
    private final Map<UUID,Channel> channels=new ConcurrentHashMap<UUID,Channel>();
    private final Map<UUID,AtomicBoolean> pendingQ=new ConcurrentHashMap<UUID,AtomicBoolean>(),pendingHand=new ConcurrentHashMap<UUID,AtomicBoolean>();
    RiftInput(JavaPlugin plugin,Consumer<Player> ultimate){this.plugin=plugin;this.ultimate=ultimate;}
    void active(UUID id,boolean value){if(value)active.add(id);else{active.remove(id);pendingQ.remove(id);pendingHand.remove(id);}}
    boolean ready(UUID id){return installed.contains(id);}
    void inject(final Player p){
        final UUID id=p.getUniqueId();
        final Channel channel=((CraftPlayer)p).getHandle().playerConnection.networkManager.channel;
        channels.put(id,channel);
        channel.eventLoop().execute(()->{
            if(!plugin.isEnabled()||!channel.isOpen())return;
            try{
                if(channel.pipeline().get(KEY)!=null)channel.pipeline().remove(KEY);
                channel.pipeline().addBefore("packet_handler",KEY,new ChannelDuplexHandler(){
                    @Override public void channelRead(ChannelHandlerContext context,Object message)throws Exception{
                        if(active.contains(id)){
                            if(message instanceof PacketPlayInBlockDig){
                                PacketPlayInBlockDig.EnumPlayerDigType type=((PacketPlayInBlockDig)message).c();
                                if(type==PacketPlayInBlockDig.EnumPlayerDigType.DROP_ITEM||type==PacketPlayInBlockDig.EnumPlayerDigType.DROP_ALL_ITEMS){
                                    schedule(p,pendingQ,()->ultimate.accept(p));return;
                                }
                            }
                            if(message instanceof PacketPlayInHeldItemSlot){
                                schedule(p,pendingHand,()->lock(p));return;
                            }
                        }
                        super.channelRead(context,message);
                    }
                    @Override public void write(ChannelHandlerContext context,Object message,ChannelPromise promise)throws Exception{
                        if(active.contains(id)){
                            if(message instanceof PacketPlayOutExperience)message=new PacketPlayOutExperience(0f,0,0);
                            if(message instanceof PacketPlayOutHeldItemSlot)message=new PacketPlayOutHeldItemSlot(0);
                        }
                        super.write(context,message,promise);
                    }
                });
                installed.add(id);
            }catch(RuntimeException e){plugin.getLogger().warning("Rift controls unavailable for "+id+": "+e.getClass().getSimpleName());}
        });
    }
    private void schedule(Player p,Map<UUID,AtomicBoolean> pending,Runnable callback){
        UUID id=p.getUniqueId();if(!plugin.isEnabled())return;
        AtomicBoolean signal=pending.computeIfAbsent(id,k->new AtomicBoolean());
        if(!signal.compareAndSet(false,true))return;
        try{
            Bukkit.getScheduler().runTask(plugin,()->{
                try{if(plugin.isEnabled()&&p.isOnline()&&active.contains(id))callback.run();}
                finally{signal.set(false);}
            });
        }catch(RuntimeException disabled){signal.set(false);}
    }
    void lock(Player p){
        p.getInventory().setHeldItemSlot(0);
        ((CraftPlayer)p).getHandle().playerConnection.sendPacket(new PacketPlayOutHeldItemSlot(0));
    }
    void remove(UUID id){
        active(id,false);installed.remove(id);
        Channel channel=channels.remove(id);
        if(channel!=null)channel.eventLoop().execute(()->{if(channel.pipeline().get(KEY)!=null)channel.pipeline().remove(KEY);});
    }
    void close(){for(UUID id:new ArrayList<UUID>(channels.keySet()))remove(id);}
}
