package ru.mcapex.rift;
import net.minecraft.server.v1_8_R3.*;
import org.bukkit.Location;
import org.bukkit.Bukkit;
import java.util.Set;
import java.util.UUID;
import java.util.HashSet;
import org.bukkit.craftbukkit.v1_8_R3.CraftWorld;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.util.Vector;

/** Real tracked fireball entity. The match simulation owns movement, collision and damage. */
final class RiftFireball extends EntityLargeFireball {
    private final Set<UUID> shown=new HashSet<UUID>();
    RiftFireball(Player owner,Location point,Vector velocity){
        super(((CraftWorld)point.getWorld()).getHandle());
        shooter=((CraftPlayer)owner).getHandle();yield=0;bukkitYield=0;isIncendiary=false;
        dirX=0;dirY=0;dirZ=0;move(point,velocity);
    }
    boolean spawn(){return world.addEntity(this,CreatureSpawnEvent.SpawnReason.CUSTOM);}
    void move(Location point,Vector velocity){
        setPosition(point.getX(),point.getY(),point.getZ());
        motX=velocity.getX();motY=velocity.getY();motZ=velocity.getZ();
    }
    void show(Player player){
        if(!player.isOnline()||player.getWorld()!=getBukkitEntity().getWorld())return;
        PlayerConnection connection=((CraftPlayer)player).getHandle().playerConnection;
        if(shown.add(player.getUniqueId()))connection.sendPacket(new PacketPlayOutSpawnEntity(this,63,0));
        connection.sendPacket(new PacketPlayOutEntityTeleport(this));
        connection.sendPacket(new PacketPlayOutEntityVelocity(this));
    }
    @Override public void die(){
        if(shown!=null){
            for(UUID id:shown){Player p=Bukkit.getPlayer(id);if(p!=null&&p.isOnline())((CraftPlayer)p).getHandle().playerConnection.sendPacket(new PacketPlayOutEntityDestroy(getId()));}
            shown.clear();
        }
        super.die();
    }
    @Override public void t_(){ticksLived++;}
    @Override protected void a(MovingObjectPosition impact){}
    @Override public boolean damageEntity(DamageSource source,float amount){return false;}
    @Override public boolean c(NBTTagCompound data){return false;}
}
