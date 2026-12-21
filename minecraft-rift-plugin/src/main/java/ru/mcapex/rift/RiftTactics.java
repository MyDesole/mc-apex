package ru.mcapex.rift;
import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import net.minecraft.server.v1_8_R3.EntityLiving;
import net.minecraft.server.v1_8_R3.EntityPlayer;
import net.minecraft.server.v1_8_R3.GenericAttributes;
import net.minecraft.server.v1_8_R3.DamageSource;
import ru.mcapex.rift.ApexRift.Fighter;
import ru.mcapex.rift.ApexRift.Match;

final class RiftTactics {
    static final int SWARM_SIZE=12;
    static final double BAT_HEALTH=3,BAT_DAMAGE=.35;
    enum Kind { MELEE, RANGED, EXPLOSION, SUMMON }
    private final ApexRift r;
    final Map<Fighter,Power> powers=new HashMap<Fighter,Power>();
    final List<Pet> pets=new ArrayList<Pet>();final List<Orb> orbs=new ArrayList<Orb>();
    final Map<Fighter,Fighter> marked=new HashMap<Fighter,Fighter>();
    static final class Power {int shield,dome,tank,slow;}
    static final class Pet {
        final Fighter owner;final EntityLiving entity;final boolean giant;final int until;
        Location point,waypoint;double hp;int attackAt,hurtAt,pathAt;Fighter target;
        Pet(Fighter f,EntityLiving e,boolean giant,Location point,int until){owner=f;entity=e;this.giant=giant;this.point=point;this.until=until;hp=giant?24:BAT_HEALTH;}
    }
    static final class Orb {
        final Fighter owner;final RiftOrb visual;Location point;final Vector step;int life=24;
        Orb(Fighter f,RiftOrb v,Location p,Vector s){owner=f;visual=v;point=p;step=s;}
    }
    @SuppressWarnings("unchecked")
    RiftTactics(ApexRift r)throws ReflectiveOperationException{
        this.r=r;
        java.lang.reflect.Field ids=net.minecraft.server.v1_8_R3.EntityTypes.class.getDeclaredField("f"),names=net.minecraft.server.v1_8_R3.EntityTypes.class.getDeclaredField("d");ids.setAccessible(true);names.setAccessible(true);
        Map<Class<?>,Integer> idMap=(Map<Class<?>,Integer>)ids.get(null);Map<Class<?>,String> nameMap=(Map<Class<?>,String>)names.get(null);
        // Add only class-to-wire-type aliases; ordinary world mobs keep their original constructors.
        idMap.put(RiftBat.class,65);idMap.put(RiftGolem.class,99);nameMap.put(RiftBat.class,"Bat");nameMap.put(RiftGolem.class,"VillagerGolem");
    }
    void unregister(){
        for(String name:new String[]{"f","d"})try{java.lang.reflect.Field field=net.minecraft.server.v1_8_R3.EntityTypes.class.getDeclaredField(name);field.setAccessible(true);Map<?,?> map=(Map<?,?>)field.get(null);map.remove(RiftBat.class);map.remove(RiftGolem.class);}catch(ReflectiveOperationException ignored){}
    }
    private Power power(Fighter f){Power p=powers.get(f);if(p==null){p=new Power();powers.put(f,p);}return p;}
    boolean supports(Hero h){return h==Hero.SUMMONER||h==Hero.GUARD||h==Hero.MONOLITH;}
    static boolean nativeMelee(Hero h){return h==Hero.SWORD;}
    static double nativeScale(Hero h){return 0.5;}
    void spawned(Fighter f){powers.remove(f);movement(f);}
    void attack(Fighter f){
        if(f.hero==Hero.SUMMONER){
            Location at=f.p.getEyeLocation();Vector step=at.getDirection().multiply(.7);RiftOrb visual=new RiftOrb(f.p,at,step);
            if(!visual.spawn()){visual.die();return;}orbs.add(new Orb(f,visual,at,step));for(Fighter viewer:f.match.players)visual.show(viewer.p);
            f.p.playSound(at,Sound.NOTE_PLING,.45f,1.3f);
        }else if(f.hero==Hero.GUARD)r.melee(f,3,2.9,.25);
        else if(f.hero==Hero.MONOLITH)r.melee(f,1.5,2.9,.2);
    }
    boolean skill(Fighter f){
        switch(f.hero){
            case SUMMONER:return summon(f,false);
            case GUARD:power(f).shield=r.now()+40;movement(f);r.hint(f,"§bЩИТ §8· §f2 секунды · держите врага перед собой");return true;
            case MONOLITH:
                for(Fighter target:f.match.players)if(target.team!=f.team&&r.ready(target)&&target.p.getLocation().distanceSquared(f.p.getLocation())<=16&&r.line(f.p.getEyeLocation(),target.p.getEyeLocation())){
                    if(r.now()<target.shieldUntil)continue;
                    r.hit(f,target,.5,.5);if(target.alive()){power(target).slow=r.now()+40;movement(target);}
                }
                r.bushes.destroy(f.match,f.p.getLocation(),4);ring(f.p.getLocation(),4,.7f,.5f,1);f.p.getWorld().playSound(f.p.getLocation(),Sound.IRONGOLEM_THROW,.8f,.7f);return true;
            default:return false;
        }
    }
    boolean ultimate(Fighter f){
        if(f.hero==Hero.SUMMONER)return summon(f,true);
        Power p=power(f);
        if(f.hero==Hero.GUARD){if(p.dome>r.now())return false;p.dome=r.now()+100;r.hint(f,"§bЗАЩИТНЫЙ КРУГ §8· §f−50% дальнего урона союзникам · 5 сек");return true;}
        if(f.hero==Hero.MONOLITH){if(p.tank>r.now())return false;p.tank=r.now()+120;movement(f);r.hint(f,"§dНЕСОКРУШИМЫЙ §8· §f−40% урона · 6 секунд");return true;}
        return false;
    }
    private void movement(Fighter f){
        if(!f.p.isOnline())return;Power p=powers.get(f);
        float speed=f.hero==Hero.MONOLITH?.184f:.23f;
        if(p!=null){if(p.shield>r.now())speed*=.6f;if(p.tank>r.now())speed*=.75f;if(p.slow>r.now())speed*=.7f;}
        if(Math.abs(f.p.getWalkSpeed()-speed)>.0001f)f.p.setWalkSpeed(speed);
    }
    boolean facing(Fighter f,Location origin){
        if(origin==null||origin.getWorld()!=f.p.getWorld())return false;
        Vector direction=origin.toVector().subtract(f.p.getLocation().toVector()).setY(0);
        return direction.lengthSquared()>.0001&&r.flatDirection(f.p).dot(direction.normalize())>=.5;
    }
    boolean blocking(Fighter f,Location origin){Power p=powers.get(f);return r.ready(f)&&p!=null&&p.shield>r.now()&&facing(f,origin);}
    boolean blockProjectile(Fighter target,Location origin){
        if(!blocking(target,origin))return false;
        target.p.playSound(target.p.getLocation(),Sound.ANVIL_LAND,.25f,1.8f);return true;
    }
    double damage(Fighter target,double amount,Kind kind,Location origin){
        if(kind==Kind.RANGED&&blockProjectile(target,origin))return 0;
        if(kind==Kind.EXPLOSION&&blocking(target,origin))amount*=.4;
        Power own=powers.get(target);if(own!=null&&own.tank>r.now())amount*=.6;
        if(kind==Kind.RANGED||kind==Kind.EXPLOSION)for(Map.Entry<Fighter,Power> entry:powers.entrySet()){
            Fighter guard=entry.getKey();if(guard.match==target.match&&guard.team==target.team&&r.ready(guard)&&entry.getValue().dome>r.now()&&guard.p.getLocation().distanceSquared(target.p.getLocation())<=36){amount*=.5;break;}
        }
        return amount;
    }
    double knockback(Fighter f){Power p=powers.get(f);return p!=null&&p.tank>r.now()?.35:1;}
    String status(Fighter f){
        Power p=powers.get(f);if(p==null)return "";
        if(p.shield>r.now())return " §8· §bЩИТ "+((p.shield-r.now()+19)/20)+"с";
        if(p.dome>r.now())return " §8· §bЗАЩИТА "+((p.dome-r.now()+19)/20)+"с";
        if(p.tank>r.now())return " §8· §dБРОНЯ "+((p.tank-r.now()+19)/20)+"с";return "";
    }
    private boolean summon(Fighter f,boolean giant){
        List<Pet> fresh=new ArrayList<Pet>();
        for(int i=0;i<(giant?1:SWARM_SIZE);i++){
            Location at=null;
            for(int tries=0;tries<8&&at==null;tries++){
                double angle=(tries*45+i*360.0/(giant?1:SWARM_SIZE))*Math.PI/180;
                Location candidate=f.p.getLocation().clone().add(Math.cos(angle)*1.3,0,Math.sin(angle)*1.3);
                if(giant)at=ground(f.match,candidate.getBlockX(),candidate.getBlockZ(),candidate.getBlockY(),true);
                else{candidate.add(0,1.0+(i%3)*.25,0);if(flightFits(f.match,candidate))at=candidate;}
            }
            if(at==null)continue;EntityLiving entity;
            if(giant){RiftGolem mob=new RiftGolem(this,at);if(!mob.spawn()){mob.die();continue;}entity=mob;}
            else{RiftBat mob=new RiftBat(this,at);if(!mob.spawn()){mob.die();continue;}entity=mob;}
            Pet pet=new Pet(f,entity,giant,at,r.now()+(giant?160:200));entity.getAttributeInstance(GenericAttributes.maxHealth).setValue(pet.hp);entity.setHealth((float)pet.hp);entity.setCustomNameVisible(giant);pet.attackAt=r.now()+i*2;pet.pathAt=r.now()+i%10;fresh.add(pet);
        }
        if(fresh.isEmpty()){r.hint(f,"§7Недостаточно места для призыва.");return false;}
        removePets(f);pets.addAll(fresh);for(Pet p:fresh)show(p);
        f.p.getWorld().playSound(f.p.getLocation(),giant?Sound.IRONGOLEM_THROW:Sound.BAT_TAKEOFF,.6f,1);
        r.hint(f,giant?"§dГОЛЕМ §8· §f8 секунд":"§dПРИЗЫВ §8· §fСтая из 12 мышей · 10 секунд");return true;
    }
    private void show(Pet pet){
        pet.entity.setCustomName((pet.owner.team==0?"§c":"§9")+(pet.giant?"Голем":"Мышь")+" §7· "+pet.owner.p.getName()+" §f"+(int)Math.ceil(pet.hp)+"❤");
        for(Fighter viewer:pet.owner.match.players){if(pet.entity instanceof RiftBat)((RiftBat)pet.entity).show(viewer.p);else ((RiftGolem)pet.entity).show(viewer.p);}
    }
    boolean nativeDamage(int id,DamageSource source,float amount){
        if(!(source.getEntity() instanceof EntityPlayer))return false;
        Player player=((EntityPlayer)source.getEntity()).getBukkitEntity();Fighter from=r.fighters.get(player.getUniqueId());
        if(from==null||!nativeMelee(from.hero))return false;
        return hurtPet(from,id,amount*nativeScale(from.hero));
    }
    boolean hurtPet(Fighter from,int id,double amount){
        for(Pet pet:new ArrayList<Pet>(pets))if(pet.entity.getId()==id){
            if(!r.ready(from)||!r.ready(pet.owner)||from.match!=pet.owner.match||from.team==pet.owner.team||pet.hurtAt>r.now()||amount<=0)return false;
            pet.hp-=amount;pet.hurtAt=r.now()+4;r.reveal(from);from.lastAction=r.now();from.shieldUntil=r.now();from.revealUntil=r.now()+40;
            from.charge=Math.min(100,from.charge+(int)Math.ceil(Math.min(amount,Math.max(0,pet.hp+amount))));
            pet.entity.world.broadcastEntityEffect(pet.entity,(byte)2);
            if(pet.hp<=0){pet.entity.die();pets.remove(pet);}else{pet.entity.setHealth((float)pet.hp);show(pet);}return true;
        }
        return false;
    }
    boolean projectilePet(Fighter from,Location point,double amount){
        for(Pet pet:new ArrayList<Pet>(pets))if(pet.owner.match==from.match&&pet.owner.team!=from.team&&Math.abs(point.getX()-pet.point.getX())<(pet.giant?.85:.55)&&Math.abs(point.getZ()-pet.point.getZ())<(pet.giant?.85:.55)&&point.getY()>pet.point.getY()-.1&&point.getY()<pet.point.getY()+(pet.giant?2.8:1)){
            hurtPet(from,pet.entity.getId(),amount);return true;
        }return false;
    }
    boolean meleePet(Fighter from,double range,double amount){
        Location eye=from.p.getEyeLocation();Vector step=eye.getDirection().multiply(.2);
        for(double d=0;d<range;d+=.2){eye.add(step);if(eye.getBlock().getType().isSolid())break;if(projectilePet(from,eye,amount))return true;}return false;
    }
    void areaPets(Fighter from,Location point,double radius,double amount){
        for(Pet pet:new ArrayList<Pet>(pets))if(pet.owner.match==from.match&&pet.owner.team!=from.team&&pet.point.distanceSquared(point)<radius*radius&&r.line(point,pet.point.clone().add(0,.5,0)))hurtPet(from,pet.entity.getId(),amount);
    }
    void mark(Fighter from,Fighter target){if(from.hero==Hero.SUMMONER)marked.put(from,target);}
    private boolean visible(Pet pet,Fighter target){return target!=null&&target.team!=pet.owner.team&&target.match==pet.owner.match&&r.ready(target)&&!r.bushes.hiddenFrom(pet.owner,target)&&target.p.getLocation().distanceSquared(pet.owner.p.getLocation())<324;}
    private Fighter target(Pet pet){
        Fighter selected=marked.get(pet.owner);if(visible(pet,selected))return selected;
        Fighter best=null;double distance=144;
        for(Fighter target:pet.owner.match.players)if(visible(pet,target)){
            double d=pet.point.distanceSquared(target.p.getLocation());if(d<distance){distance=d;best=target;}
        }return best;
    }
    void tick(Match match){
        for(Fighter f:match.players)if(r.ready(f)){
            movement(f);Power p=powers.get(f);if(p==null)continue;
            if(r.now()%5==0&&p.shield>r.now())shield(f);
            if(r.now()%10==0&&p.dome>r.now())ring(f.p.getLocation(),6,.3f,.6f,1);
            if(r.now()%10==0&&p.tank>r.now())ring(f.p.getLocation(),.8,.7f,.5f,1);
        }
        for(Pet pet:new ArrayList<Pet>(pets))if(pet.owner.match==match){
            if(!r.ready(pet.owner)||r.now()>=pet.until||pet.entity.dead){pet.entity.die();pets.remove(pet);continue;}
            pet.target=target(pet);Location goal=pet.target==null?pet.owner.p.getLocation():pet.target.p.getLocation();
            if(!pet.giant){tickBat(pet,goal);continue;}
            double range=2.6;
            if(pet.target!=null&&pet.point.distanceSquared(goal)<=range*range&&r.line(pet.point.clone().add(0,.8,0),pet.target.p.getEyeLocation())){
                if(r.now()>=pet.attackAt){
                    pet.attackAt=r.now()+(pet.giant?20:16);
                    if(pet.giant){for(Fighter enemy:match.players)if(visible(pet,enemy)&&enemy.p.getLocation().distanceSquared(pet.point)<range*range&&r.line(pet.point.clone().add(0,1.4,0),enemy.p.getEyeLocation()))r.hit(pet.owner,enemy,2,0,Kind.SUMMON,pet.point);}
                    else r.hit(pet.owner,pet.target,1,0,Kind.SUMMON,pet.point);
                    pet.entity.world.broadcastEntityEffect(pet.entity,(byte)4);
                }
            }else if(pet.point.distanceSquared(goal)>2){
                if(r.now()>=pet.pathAt||pet.waypoint==null||pet.point.distanceSquared(pet.waypoint)<.15){pet.pathAt=r.now()+10;pet.waypoint=path(pet,goal);}
                if(pet.waypoint!=null){Vector delta=pet.waypoint.toVector().subtract(pet.point.toVector());double length=delta.length();if(length>.01){Location next=pet.point.clone().add(delta.multiply(Math.min(pet.giant?.14:.24,length)/length));if(pet.waypoint.getY()>pet.point.getY()+.1)next.setY(pet.waypoint.getY());if(fits(match,next,pet.giant))pet.point=next;}}
            }
            Vector look=goal.toVector().subtract(pet.point.toVector());pet.entity.yaw=(float)(Math.atan2(-look.getX(),look.getZ())*180/Math.PI);pet.entity.lastYaw=pet.entity.yaw;pet.entity.setPosition(pet.point.getX(),pet.point.getY(),pet.point.getZ());
            if(r.now()%2==0)show(pet);
        }
        tickOrbs(match);
    }
    private void tickBat(Pet pet,Location feet){
        Location goal=feet.clone().add(0,1.0,0);
        double phase=pet.entity.getId()*2.39996323+r.now()*.055;
        Location orbit=goal.clone().add(Math.cos(phase)*.7,Math.sin(phase*.7)*.3,Math.sin(phase)*.7);
        if(!flightFits(pet.owner.match,orbit))orbit=goal;
        if(pet.point.distanceSquared(orbit)>.04){
            if(r.now()>=pet.pathAt||pet.waypoint==null||pet.point.distanceSquared(pet.waypoint)<.12){
                pet.pathAt=r.now()+10;
                pet.waypoint=flightClear(pet.owner.match,pet.point,orbit)?orbit:flightPath(pet,orbit);
            }
            if(pet.waypoint!=null){
                Vector delta=pet.waypoint.toVector().subtract(pet.point.toVector());double length=delta.length();
                if(length>.01){Location next=pet.point.clone().add(delta.multiply(Math.min(.27,length)/length));
                    if(flightClear(pet.owner.match,pet.point,next))pet.point=next;else pet.pathAt=0;}
            }
        }
        if(pet.target!=null&&pet.point.distanceSquared(goal)<1.45*1.45&&r.now()>=pet.attackAt
                &&r.line(pet.point.clone().add(0,.35,0),pet.target.p.getEyeLocation())){
            pet.attackAt=r.now()+24; // each small bite has its own cooldown, staggered across the swarm
            r.hit(pet.owner,pet.target,BAT_DAMAGE,0,Kind.SUMMON,pet.point);
        }
        Vector look=goal.toVector().subtract(pet.point.toVector());
        pet.entity.yaw=(float)(Math.atan2(-look.getX(),look.getZ())*180/Math.PI);pet.entity.lastYaw=pet.entity.yaw;
        pet.entity.setPosition(pet.point.getX(),pet.point.getY(),pet.point.getZ());
        if(r.now()%2==0)show(pet);
    }
    private boolean flightFits(Match match,Location point){
        if(!r.arena.inside(match.arenaId,point)||!r.arena.inside(match.arenaId,point.clone().add(0,.9,0)))return false;
        for(double x:new double[]{-.25,.25})for(double z:new double[]{-.25,.25})for(double y:new double[]{0,.45,.9})
            if(point.clone().add(x,y,z).getBlock().getType().isSolid())return false;
        return true;
    }
    private boolean flightClear(Match match,Location from,Location to){
        double length=from.distance(to);int steps=Math.max(1,(int)Math.ceil(length/.2));
        Vector step=to.toVector().subtract(from.toVector()).multiply(1.0/steps);Location point=from.clone();
        for(int i=0;i<=steps;i++){if(!flightFits(match,point))return false;point.add(step);}return true;
    }
    private Location flightPath(Pet pet,Location goal){
        PriorityQueue<Node> open=new PriorityQueue<Node>(Comparator.comparingDouble(n->n.score));
        Set<String> seen=new HashSet<String>();Node best=new Node(pet.point,null,0,goal);open.add(best);
        for(int count=0;count<96&&!open.isEmpty();count++){
            Node n=open.poll();String key=n.at.getBlockX()+":"+n.at.getBlockY()+":"+n.at.getBlockZ();if(!seen.add(key))continue;
            if(n.at.distanceSquared(goal)<best.at.distanceSquared(goal))best=n;if(n.at.distanceSquared(goal)<1)break;
            for(int[] d:new int[][]{{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}}){
                Location at=n.at.clone().add(d[0],d[1],d[2]);
                if(flightClear(pet.owner.match,n.at,at))open.add(new Node(at,n,n.cost+1,goal));
            }
        }
        if(best.parent==null)return null;while(best.parent.parent!=null)best=best.parent;return best.at;
    }
    private void tickOrbs(Match match){
        for(Iterator<Orb> it=orbs.iterator();it.hasNext();){Orb orb=it.next();if(orb.owner.match!=match)continue;
            boolean done=!r.ready(orb.owner)||--orb.life<=0||orb.visual.dead;
            for(int step=0;step<4&&!done;step++){
                orb.point.add(orb.step.clone().multiply(.25));if(!r.arena.inside(match.arenaId,orb.point)||orb.point.getBlock().getType().isSolid()){done=true;break;}
                if(projectilePet(orb.owner,orb.point,2)){done=true;break;}
                for(Fighter target:match.players)if(target.team!=orb.owner.team&&r.ready(target)&&Math.abs(target.p.getLocation().getX()-orb.point.getX())<.6&&Math.abs(target.p.getLocation().getZ()-orb.point.getZ())<.6&&orb.point.getY()>target.p.getLocation().getY()-.1&&orb.point.getY()<target.p.getLocation().getY()+1.9){r.hit(orb.owner,target,2,.1,Kind.RANGED,orb.point.clone().subtract(orb.step.clone().multiply(2)));done=true;break;}
            }
            if(done){orb.visual.die();it.remove();}else{orb.visual.move(orb.point,orb.step);if(r.now()%2==0){for(Fighter viewer:match.players)orb.visual.show(viewer.p);ApexRift.particle(orb.point,.7f,.3f,1,1);}}
        }
    }
    private void shield(Fighter f){
        Vector look=r.flatDirection(f.p),right=new Vector(-look.getZ(),0,look.getX());Location center=f.p.getLocation().add(look.multiply(.85)).add(0,1,0);
        for(double x=-.6;x<=.6;x+=.3)for(double y=-.6;y<=.6;y+=.4)ApexRift.particle(center.clone().add(right.clone().multiply(x)).add(0,y,0),.3f,.6f,1,1);
    }
    private void ring(Location center,double radius,float red,float green,float blue){for(int i=0;i<24;i++){double a=i*Math.PI/12;ApexRift.particle(center.clone().add(Math.cos(a)*radius,.15,Math.sin(a)*radius),red,green,blue,1);}}
    private boolean fits(Match m,Location p,boolean giant){
        if(!r.arena.inside(m.arenaId,p))return false;double width=giant?.65:.3,height=giant?2.7:1;
        for(double x:new double[]{-width,width})for(double z:new double[]{-width,width})for(double y=0;y<=height;y+=.9)if(p.clone().add(x,y,z).getBlock().getType().isSolid())return false;
        return true;
    }
    private Location ground(Match m,int x,int z,int nearY,boolean giant){
        for(int offset:new int[]{0,1,-1}){Location at=new Location(r.arena.world,x+.5,nearY+offset,z+.5);if(fits(m,at,giant)&&at.clone().add(0,-.05,0).getBlock().getType().isSolid())return at;}return null;
    }
    static final class Node {final Location at;final Node parent;final double cost,score;Node(Location at,Node parent,double cost,Location goal){this.at=at;this.parent=parent;this.cost=cost;score=cost+Math.abs(at.getX()-goal.getX())+Math.abs(at.getZ()-goal.getZ());}}
    private Location path(Pet pet,Location goal){
        PriorityQueue<Node> open=new PriorityQueue<Node>(Comparator.comparingDouble(n->n.score));Set<String> seen=new HashSet<String>();Node best=new Node(pet.point,null,0,goal);open.add(best);
        for(int count=0;count<256&&!open.isEmpty();count++){
            Node n=open.poll();String key=n.at.getBlockX()+":"+n.at.getBlockY()+":"+n.at.getBlockZ();if(!seen.add(key))continue;
            if(n.at.distanceSquared(goal)<best.at.distanceSquared(goal))best=n;if(n.at.distanceSquared(goal)<2)break;
            for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}){Location at=ground(pet.owner.match,n.at.getBlockX()+d[0],n.at.getBlockZ()+d[1],n.at.getBlockY(),pet.giant);if(at!=null)open.add(new Node(at,n,n.cost+1,goal));}
        }
        if(best.parent==null)return null;while(best.parent.parent!=null)best=best.parent;return best.at;
    }
    private void removePets(Fighter f){for(Iterator<Pet> it=pets.iterator();it.hasNext();){Pet p=it.next();if(p.owner==f){p.entity.die();it.remove();}}}
    void died(Fighter f){removePets(f);powers.remove(f);marked.remove(f);for(Iterator<Orb> it=orbs.iterator();it.hasNext();){Orb orb=it.next();if(orb.owner==f){orb.visual.die();it.remove();}}}
    void clear(Match m){for(Fighter f:m.players)died(f);}
}
