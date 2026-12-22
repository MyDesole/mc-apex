package ru.mcapex.rift;
import net.minecraft.server.v1_8_R3.*;
import org.bukkit.Location;
import org.bukkit.craftbukkit.v1_8_R3.CraftWorld;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.CreatureSpawnEvent;
import java.util.*;
final class RiftBat extends EntityBat {
    private final RiftTactics control;private final Set<UUID> shown=new HashSet<UUID>();
    RiftBat(RiftTactics control,Location point){super(((CraftWorld)point.getWorld()).getHandle());this.control=control;setPosition(point.getX(),point.getY(),point.getZ());persistent=true;setAsleep(false);}
    boolean spawn(){return world.addEntity(this,CreatureSpawnEvent.SpawnReason.CUSTOM);}
    void show(Player p){
        if(!p.isOnline())return;PlayerConnection c=((CraftPlayer)p).getHandle().playerConnection;
        if(shown.add(p.getUniqueId()))c.sendPacket(new PacketPlayOutSpawnEntityLiving(this));
        c.sendPacket(new PacketPlayOutEntityMetadata(getId(),getDataWatcher(),true));c.sendPacket(new PacketPlayOutEntityTeleport(this));
    }
    @Override public void t_(){ticksLived++;}
    @Override public boolean damageEntity(DamageSource source,float amount){return control.nativeDamage(getId(),source,amount);}
    @Override public boolean c(NBTTagCompound data){return false;}
    @Override public void die(){if(shown!=null){for(UUID id:shown){Player p=org.bukkit.Bukkit.getPlayer(id);if(p!=null&&p.isOnline())((CraftPlayer)p).getHandle().playerConnection.sendPacket(new PacketPlayOutEntityDestroy(getId()));}shown.clear();}super.die();}
}
