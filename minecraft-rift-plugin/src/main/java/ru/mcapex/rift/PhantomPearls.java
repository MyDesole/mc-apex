package ru.mcapex.rift;
import org.bukkit.*;
import org.bukkit.util.Vector;
import java.util.*;

/** A visible pearl with match-owned collision and teleportation; no vanilla pearl damage or endermites. */
final class PhantomPearls {
    private final ApexRift r;
    final Map<ApexRift.Fighter,Flight> active=new HashMap<ApexRift.Fighter,Flight>();
    static final class Flight {
        final RiftPearl visual;final Location origin;Location point;Vector velocity;int age;
        Flight(RiftPearl visual,Location point,Vector velocity){this.visual=visual;this.point=point;origin=point.clone();this.velocity=velocity;}
    }
    PhantomPearls(ApexRift r){this.r=r;}
    boolean launch(ApexRift.Fighter f){
        if(active.containsKey(f))return false;
        Location point=f.p.getEyeLocation();Vector velocity=point.getDirection().multiply(1.5);
        RiftPearl visual=new RiftPearl(f.p,point,velocity);
        if(!visual.spawn())return false;
        active.put(f,new Flight(visual,point,velocity));
        for(ApexRift.Fighter viewer:f.match.players)visual.show(viewer.p);
        f.p.playSound(f.p.getLocation(),Sound.SHOOT_ARROW,0.5f,0.8f);return true;
    }
    void tick(ApexRift.Match match){
        for(ApexRift.Fighter f:match.players){
            Flight pearl=active.get(f);if(pearl==null)continue;
            if(!r.ready(f)||!f.p.isOnline()||++pearl.age>80){remove(f);continue;}
            Vector step=pearl.velocity.clone().multiply(1.0/Math.max(1,(int)Math.ceil(pearl.velocity.length()/0.15)));
            int steps=Math.max(1,(int)Math.ceil(pearl.velocity.length()/0.15));
            boolean done=false;
            for(int i=0;i<steps;i++){
                Location next=pearl.point.clone().add(step);
                if(next.getWorld()!=r.arena.world||Math.abs(next.getX()-match.arenaId*128)>=23||Math.abs(next.getZ())>=29||next.getY()<64||next.getY()>96||next.distanceSquared(pearl.origin)>32*32){
                    remove(f);r.hint(f,"§7Жемчуг вылетел за пределы арены.");done=true;break;
                }
                boolean impact=next.getBlock().getType().isSolid();
                if(!impact&&pearl.age>2)for(ApexRift.Fighter target:match.players)if(target!=f&&target.alive()&&target.p.getWorld()==next.getWorld()&&Math.abs(target.p.getLocation().getY()+0.9-next.getY())<0.9&&target.p.getLocation().toVector().setY(0).distanceSquared(next.toVector().setY(0))<0.45){impact=true;break;}
                if(impact){land(f,pearl.point,pearl.velocity);remove(f);done=true;break;}
                pearl.point=next;
            }
            if(done)continue;
            pearl.velocity.multiply(0.99).subtract(new Vector(0,0.03,0));pearl.visual.move(pearl.point,pearl.velocity);
            for(ApexRift.Fighter viewer:match.players)pearl.visual.show(viewer.p);
        }
    }
    private void land(ApexRift.Fighter f,Location point,Vector velocity){
        Location dest=null;
        // Step back along the incoming path so the player's wider body fits beside a wall.
        Vector direction=velocity.clone().normalize();
        for(double back=0;back<=1.05;back+=0.15){dest=landing(f,point.clone().subtract(direction.clone().multiply(back)));if(dest!=null)break;}
        if(dest==null){r.hint(f,"§7Здесь нет безопасного места для телепортации.");return;}
        Location from=f.p.getLocation();dest.setYaw(from.getYaw());dest.setPitch(from.getPitch());
        if(!f.p.teleport(dest)){r.hint(f,"§7Телепортация отменена.");return;}
        f.p.setFallDistance(0);f.p.setVelocity(new Vector());
        if(f.invisibleUntil<=r.now())r.teleportEffect(from,dest);
        else f.p.playSound(dest,Sound.ENDERMAN_TELEPORT,0.5f,1.2f);
        r.hint(f,"§dЖЕМЧУГ §8· §fТелепортация");
    }
    Location landing(ApexRift.Fighter f,Location point){
        int top=point.getBlockY();
        for(int y=top;y>=top-4;y--){
            Location feet=new Location(point.getWorld(),point.getX(),y,point.getZ());
            if(!r.free(feet))return null;
            if(r.arena.inside(f.match.arenaId,feet)&&feet.clone().add(0,-0.05,0).getBlock().getType().isSolid())return feet;
        }
        return null;
    }
    void remove(ApexRift.Fighter f){Flight pearl=active.remove(f);if(pearl!=null)pearl.visual.die();}
    void clear(ApexRift.Match match){for(ApexRift.Fighter f:match.players)remove(f);}
}
