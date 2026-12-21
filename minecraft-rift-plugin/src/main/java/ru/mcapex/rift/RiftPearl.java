package ru.mcapex.rift;
import net.minecraft.server.v1_8_R3.*;
import org.bukkit.*;
import org.bukkit.craftbukkit.v1_8_R3.CraftWorld;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.util.Vector;
import java.util.*;

final class RiftPearl extends EntityEnderPearl {
    private final Set<UUID> shown=new HashSet<UUID>();
    RiftPearl(Player owner,Location point,Vector velocity){
        super(((CraftWorld)point.getWorld()).getHandle(),((CraftPlayer)owner).getHandle());move(point,velocity);
    }
    boolean spawn(){return world.addEntity(this,CreatureSpawnEvent.SpawnReason.CUSTOM);}
    void move(Location point,Vector velocity){
        setPosition(point.getX(),point.getY(),point.getZ());motX=velocity.getX();motY=velocity.getY();motZ=velocity.getZ();
        yaw=(float)(Math.atan2(motX,motZ)*180/Math.PI);pitch=(float)(Math.atan2(motY,Math.sqrt(motX*motX+motZ*motZ))*180/Math.PI);lastYaw=yaw;lastPitch=pitch;
    }
    void show(Player p){
        if(!p.isOnline())return;PlayerConnection c=((CraftPlayer)p).getHandle().playerConnection;
        if(shown.add(p.getUniqueId()))c.sendPacket(new PacketPlayOutSpawnEntity(this,65,0));
        c.sendPacket(new PacketPlayOutEntityTeleport(this));c.sendPacket(new PacketPlayOutEntityVelocity(this));
    }
    @Override public void die(){
        if(shown!=null){for(UUID id:shown){Player p=Bukkit.getPlayer(id);if(p!=null&&p.isOnline())((CraftPlayer)p).getHandle().playerConnection.sendPacket(new PacketPlayOutEntityDestroy(getId()));}shown.clear();}
        super.die();
    }
    @Override public void t_(){ticksLived++;}
    @Override protected void a(MovingObjectPosition impact){}
    @Override public boolean damageEntity(DamageSource source,float damage){return false;}
    @Override public boolean c(NBTTagCompound data){return false;}
}
