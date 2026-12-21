package ru.mcapex.rift;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.bukkit.potion.*;
import java.util.*;
import java.io.*;
import java.nio.file.*;
import ru.mcapex.rift.ApexRift.Fighter;
import ru.mcapex.rift.ApexRift.Match;

/** Additional roles own all temporary geometry, healing zones, flight and TNT. */
final class RiftRoles {
    private final ApexRift r;private final File journal;
    private final Map<Match,State> states=new HashMap<Match,State>();
    static final class State {
        final List<Zone> zones=new ArrayList<Zone>();
        final List<Bomb> bombs=new ArrayList<Bomb>();
        final List<Bolt> arrows=new ArrayList<Bolt>();
        final List<Structure> structures=new ArrayList<Structure>();
        final Map<Fighter,Air> air=new HashMap<Fighter,Air>();
    }
    static final class Zone {
        final Fighter owner;final Location center;final int until;
        Zone(Fighter f,int until){owner=f;center=f.p.getLocation();this.until=until;}
    }
    static final class Air {
        final int until;final double ceiling;final boolean flight;
        Air(int until,double ceiling,boolean flight){this.until=until;this.ceiling=ceiling;this.flight=flight;}
    }
    static final class Bomb {
        final Fighter owner;final RiftTnt entity;final double damage,radius;final int until;
        Location point;Vector velocity;
        Bomb(Fighter f,RiftTnt entity,Location point,Vector velocity,int until,double damage,double radius){
            owner=f;this.entity=entity;this.point=point;this.velocity=velocity;this.until=until;this.damage=damage;this.radius=radius;
        }
    }
    static final class Bolt {
        final Fighter owner;final RiftArrow entity;final double damage;final boolean piercing;final int until;
        final Set<UUID> hit=new HashSet<UUID>();Location point;Vector velocity;
        Bolt(Fighter f,RiftArrow e,Location l,Vector v,int until,double damage,boolean piercing){owner=f;entity=e;point=l;velocity=v;this.until=until;this.damage=damage;this.piercing=piercing;}
    }
    static final class Cell {
        final int x,y,z,type,data;
        Cell(int x,int y,int z,int type,int data){this.x=x;this.y=y;this.z=z;this.type=type;this.data=data;}
        String key(){return x+":"+y+":"+z;}
    }
    static final class Structure {
        final Fighter owner;final boolean tower;final int until;final List<Cell> cells;boolean cage;
        Structure(Fighter f,boolean tower,int until,List<Cell> cells){owner=f;this.tower=tower;this.until=until;this.cells=cells;}
    }
    RiftRoles(ApexRift r)throws IOException{
        this.r=r;journal=new File(r.getDataFolder(),"temporary-blocks.yml");
        YamlConfiguration saved=YamlConfiguration.loadConfiguration(journal);
        for(String row:saved.getStringList("blocks")){
            String[] v=row.split(":");if(v.length!=5)continue;
            try{
                Cell c=new Cell(Integer.parseInt(v[0]),Integer.parseInt(v[1]),Integer.parseInt(v[2]),Integer.parseInt(v[3]),Integer.parseInt(v[4]));
                if(c.y>=65&&c.y<=71&&Math.abs(c.z)<30&&(Math.abs(c.x)<24||Math.abs(c.x-128)<24))erase(c);
            }catch(RuntimeException ignored){}
        }
        saveJournal();
    }
    private State state(Match m){State s=states.get(m);if(s==null){s=new State();states.put(m,s);}return s;}
    boolean supports(Hero hero){return r.tactics.supports(hero)||hero==Hero.MEDIC||hero==Hero.WIND||hero==Hero.BUILDER||hero==Hero.BOMBER||hero==Hero.SWORD||hero==Hero.ARCHER;}
    void attack(Fighter f){
        if(r.tactics.supports(f.hero)){r.tactics.attack(f);return;}
        switch(f.hero){
            case MEDIC:beam(f,16,2,4,0.2f,1,0.4f);break;
            case WIND:beam(f,17,3,0,0.5f,0.9f,1);break;
            case BUILDER:beam(f,15,3,0,1,0.9f,0.65f);break;
            case BOMBER:throwBomb(f,0,1.05,18,Balance.TNT_ATTACK,4.5);break;
            default:break;
        }
    }
    boolean skill(Fighter f){
        if(r.tactics.supports(f.hero))return r.tactics.skill(f);
        switch(f.hero){
            case MEDIC:
                for(Fighter ally:f.match.players)if(ally.team==f.team&&r.ready(ally)&&ally.p.getLocation().distanceSquared(f.p.getLocation())<=25)heal(f,ally,6);
                ring(f.p.getLocation(),5,0.2f,1,0.4f);f.p.getWorld().playSound(f.p.getLocation(),Sound.ORB_PICKUP,0.7f,0.8f);return true;
            case WIND:return airborne(f,false);
            case BUILDER:return build(f,false);
            case BOMBER:return throwBomb(f,0,1.3,20,Balance.TNT_SKILL,5);
            case SWORD:sword(f,2,4.2,1.15,false);r.bushes.destroy(f.match,f.p.getLocation(),4);return true;
            case ARCHER:for(double angle:new double[]{-10,0,10})arrow(f,angle,3,false);return true;
            default:return false;
        }
    }
    boolean ultimate(Fighter f){
        if(r.tactics.supports(f.hero))return r.tactics.ultimate(f);
        switch(f.hero){
            case MEDIC:
                for(Zone z:state(f.match).zones)if(z.owner==f&&z.until>r.now()){r.hint(f,"§7Ваш лечебный купол уже работает.");return false;}
                state(f.match).zones.add(new Zone(f,r.now()+120));r.hint(f,"§aЛЕЧЕБНЫЙ КУПОЛ §8· §f6 секунд лечения и защиты");return true;
            case WIND:return airborne(f,true);
            case BUILDER:return build(f,true);
            case SWORD:
                for(Fighter enemy:f.match.players)if(enemy.team!=f.team&&r.ready(enemy)&&enemy.p.getLocation().distanceSquared(f.p.getLocation())<16&&r.line(f.p.getEyeLocation(),enemy.p.getEyeLocation()))r.hit(f,enemy,5,0.7);
                ring(f.p.getLocation(),4,0.8f,0.7f,1);r.bushes.destroy(f.match,f.p.getLocation(),4);
                f.p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED,40,0));return true;
            case ARCHER:return arrow(f,0,8,true);
            case BOMBER:
                boolean any=false;for(double angle:new double[]{-14,0,14})any|=throwBomb(f,angle,1.15,20,Balance.TNT_ULT,5);return any;
            default:return false;
        }
    }
    private void beam(Fighter f,double range,double damage,double healing,float red,float green,float blue){
        Location point=f.p.getEyeLocation();Vector step=point.getDirection().multiply(0.35);
        for(double distance=0;distance<range;distance+=0.35){
            point.add(step);if(point.getBlock().getType().isSolid()||!r.arena.inside(f.match.arenaId,point))break;
            r.bushes.destroy(f.match,point,0.6);
            if(r.tactics.projectilePet(f,point,damage))return;
            if(((int)(distance/0.35))%2==0)ApexRift.particle(point,red,green,blue,1);
            Fighter target=null;double nearest=Double.MAX_VALUE;
            for(Fighter other:f.match.players)if(other!=f&&r.ready(other)&&(healing>0||other.team!=f.team)){
                Location feet=other.p.getLocation();
                double horizontal=Math.pow(feet.getX()-point.getX(),2)+Math.pow(feet.getZ()-point.getZ(),2);
                if(horizontal<0.7*0.7&&point.getY()>feet.getY()-0.1&&point.getY()<feet.getY()+1.9&&horizontal<nearest){nearest=horizontal;target=other;}
            }
            if(target!=null){
                if(target.team==f.team)heal(f,target,healing);else r.hit(f,target,damage,0.12,RiftTactics.Kind.RANGED,f.p.getLocation());
                return;
            }
        }
        f.p.playSound(f.p.getLocation(),Sound.NOTE_PLING,0.35f,1.6f);
    }
    void heal(Fighter caster,Fighter target,double amount){
        if(!r.ready(caster)||!r.ready(target)||caster.match!=target.match||caster.team!=target.team)return;
        double actual=Math.min(amount,target.hero.health-target.p.getHealth());if(actual<=0)return;
        target.p.setHealth(target.p.getHealth()+actual);r.feedback.healed(caster,actual);
        if(caster!=target)caster.charge=Math.min(100,caster.charge+(int)Math.ceil(actual*1.5));
        target.p.getWorld().playEffect(target.p.getLocation().add(0,1.5,0),Effect.HEART,0);
        target.p.playSound(target.p.getLocation(),Sound.ORB_PICKUP,0.3f,1.7f);
    }
    double damage(Fighter target,double damage){
        State s=states.get(target.match);if(s==null)return damage;
        for(Zone zone:s.zones)if(zone.owner.team==target.team&&zone.until>r.now()&&r.ready(zone.owner)&&zone.center.distanceSquared(target.p.getLocation())<=36)return damage*0.75;
        return damage;
    }
    private boolean airborne(Fighter f,boolean full){
        if(!r.free(f.p.getLocation().clone().add(0,1,0))){r.hint(f,"§7Слишком низкий потолок для взлёта.");return false;}
        state(f.match).air.put(f,new Air(r.now()+(full?80:60),Math.min(full?72:73,f.p.getLocation().getY()+(full?4:7)),full));
        f.p.setAllowFlight(full);f.p.setFlying(full);f.p.setFallDistance(0);
        Vector velocity=r.flatDirection(f.p).multiply(full?0.65:0.35).setY(full?0.3:1.1);f.p.setVelocity(velocity);
        f.p.getWorld().playSound(f.p.getLocation(),Sound.ENDERDRAGON_WINGS,0.65f,1.6f);
        r.hint(f,full?"§bПОЛЁТ §8· §f4 секунды · WASD и пробел":"§bВЫСОКИЙ ПРЫЖОК §8· §fБез урона от падения");
        return true;
    }
    Location limitFlight(Fighter f,Location to){
        State state=states.get(f.match);if(state==null||!state.air.containsKey(f)||f.match.ended)return to;
        Air air=state.air.get(f);
        Location safe=to.clone();
        safe.setX(Math.max(f.match.arenaId*128-22.6,Math.min(f.match.arenaId*128+22.6,safe.getX())));
        safe.setZ(Math.max(-28.6,Math.min(28.6,safe.getZ())));
        safe.setY(Math.min(air.ceiling,safe.getY()));
        return safe;
    }
    private void ground(Fighter f){
        if(f.p.isOnline()){f.p.setFlying(false);f.p.setAllowFlight(false);f.p.setFallDistance(0);}
    }
    private boolean throwBomb(Fighter f,double angle,double speed,int fuse,double damage,double radius){
        Location origin=f.p.getEyeLocation();Vector direction=origin.getDirection();
        double a=Math.toRadians(angle),x=direction.getX(),z=direction.getZ();
        direction.setX(x*Math.cos(a)-z*Math.sin(a));direction.setZ(x*Math.sin(a)+z*Math.cos(a));
        Vector velocity=direction.multiply(speed);velocity.setY(velocity.getY()+0.35);
        origin.add(direction.clone().normalize().multiply(0.6));
        RiftTnt entity=new RiftTnt(origin,velocity,fuse);
        if(!entity.spawn()){entity.die();return false;}
        state(f.match).bombs.add(new Bomb(f,entity,origin,velocity,r.now()+fuse,damage,radius));
        for(Fighter viewer:f.match.players)entity.show(viewer.p);
        f.p.getWorld().playSound(f.p.getLocation(),Sound.FUSE,0.7f,1.3f);return true;
    }
    void tick(Match match){
        State s=states.get(match);if(s==null)return;
        Iterator<Map.Entry<Fighter,Air>> flights=s.air.entrySet().iterator();
        while(flights.hasNext()){
            Map.Entry<Fighter,Air> e=flights.next();Fighter f=e.getKey();Air air=e.getValue();
            if(!r.ready(f)||r.now()>=air.until){ground(f);flights.remove();continue;}
            Location loc=f.p.getLocation();Vector velocity=f.p.getVelocity();
            if(loc.getY()>air.ceiling){velocity.setY(-0.2);f.p.setVelocity(velocity);}
            if(air.flight&&loc.getY()>air.ceiling+0.4){
                Location safe=loc.clone();safe.setY(air.ceiling);f.p.teleport(safe);
            }
            f.p.setFallDistance(0);if(r.now()%4==0)ApexRift.particle(loc,0.5f,0.9f,1,1);
        }
        Set<Fighter> healed=new HashSet<Fighter>();
        Iterator<Zone> zones=s.zones.iterator();
        while(zones.hasNext()){
            Zone zone=zones.next();
            if(r.now()>=zone.until||!r.ready(zone.owner)){zones.remove();continue;}
            if(r.now()%10==0)ring(zone.center,6,0.2f,1,0.4f);
            if(r.now()%20==0)for(Fighter ally:match.players)
                if(ally.team==zone.owner.team&&r.ready(ally)&&zone.center.distanceSquared(ally.p.getLocation())<=36&&healed.add(ally))heal(zone.owner,ally,2);
        }
        Iterator<Structure> builds=s.structures.iterator();boolean changed=false;
        while(builds.hasNext()){
            Structure structure=builds.next();
            if(r.now()>=structure.until){for(Cell c:structure.cells)erase(c);builds.remove();changed=true;}
        }
        if(changed)persist();
        bombs(match,s);arrows(match,s);
    }
    private void bombs(Match match,State s){
        Iterator<Bomb> bombs=s.bombs.iterator();
        while(bombs.hasNext()){
            Bomb b=bombs.next();
            if(!r.ready(b.owner)||b.entity.dead){b.entity.die();bombs.remove();continue;}
            Vector sub=b.velocity.clone().multiply(0.25);
            for(int i=0;i<4;i++){
                Location next=b.point.clone().add(sub);
                if(Math.abs(next.getX()-match.arenaId*128)>23||Math.abs(next.getZ())>29){b.velocity.multiply(-0.3);break;}
                if(next.getBlock().getType().isSolid()){
                    if(sub.getY()<0&&b.point.clone().subtract(0,0.2,0).getBlock().getType().isSolid()){
                        b.velocity.setY(Math.abs(b.velocity.getY())*0.25);b.velocity.setX(b.velocity.getX()*0.7);b.velocity.setZ(b.velocity.getZ()*0.7);
                    }else{b.velocity.setX(-b.velocity.getX()*0.4);b.velocity.setZ(-b.velocity.getZ()*0.4);}
                    break;
                }
                r.bushes.destroy(match,next,0.6);b.point=next;
            }
            b.velocity.setY(b.velocity.getY()-0.04);b.entity.move(b.point,b.velocity);
            if(r.now()%2==0)for(Fighter viewer:match.players)b.entity.show(viewer.p);
            if(b.until-r.now()<=8&&r.now()%4==0)ring(b.point,Math.min(2,b.radius),1,0.25f,0.1f);
            if(r.now()>=b.until){
                r.tactics.areaPets(b.owner,b.point,b.radius,b.damage);b.entity.die();destroyBuildings(s,b.point,2.4);r.bushes.destroy(match,b.point,b.radius);
                for(Fighter enemy:match.players)if(enemy.team!=b.owner.team&&r.ready(enemy)&&enemy.p.getLocation().distanceSquared(b.point)<b.radius*b.radius&&r.line(b.point,enemy.p.getEyeLocation()))
                    r.hit(b.owner,enemy,b.damage,0.5,RiftTactics.Kind.EXPLOSION,b.point);
                b.point.getWorld().playEffect(b.point,Effect.EXPLOSION_LARGE,0);b.point.getWorld().playSound(b.point,Sound.EXPLODE,0.8f,1.2f);
                bombs.remove();
            }
        }
    }
    void cages(Match match)throws IOException{
        State s=state(match);
        for(int team=0;team<2;team++){
            Fighter owner=null;for(Fighter f:match.players)if(f.team==team){owner=f;break;}
            if(owner==null)continue;
            Arena.SpawnPad pad=r.arena.pad(match.arenaId,team);
            int x1=pad.minX-1,x2=pad.maxX+1,z1=pad.minZ-1,z2=pad.maxZ+1;
            List<Cell> cells=new ArrayList<Cell>();
            for(int x=x1;x<=x2;x++)for(int z=z1;z<=z2;z++)for(int y=pad.y+1;y<=pad.y+5;y++)
                if((x==x1||x==x2||z==z1||z==z2||y==pad.y+5)&&r.arena.world.getBlockAt(x,y,z).getType()==Material.AIR)
                    cells.add(new Cell(x,y,z,Material.STAINED_GLASS.getId(),team==0?14:11));
            Structure cage=new Structure(owner,false,match.startAt,cells);cage.cage=true;s.structures.add(cage);
        }
        saveJournal();
        for(Structure cage:s.structures)if(cage.cage)for(Cell cell:cage.cells)r.arena.world.getBlockAt(cell.x,cell.y,cell.z).setTypeIdAndData(cell.type,(byte)cell.data,false);
    }
    private boolean build(Fighter f,boolean tower){
        Location origin=f.p.getLocation().add(r.flatDirection(f.p).multiply(tower?6:4));
        int cx=origin.getBlockX(),cz=origin.getBlockZ();
        Vector look=r.flatDirection(f.p);
        int dx=Math.abs(look.getX())>Math.abs(look.getZ())?(look.getX()>0?1:-1):0;
        int dz=dx==0?(look.getZ()>0?1:-1):0;
        int rx=-dz,rz=dx,teamColor=f.team==0?14:11;
        Map<String,Cell> cells=new LinkedHashMap<String,Cell>();
        if(!tower){
            for(int side=-2;side<=2;side++)for(int y=65;y<=67;y++)
                cell(cells,cx+rx*side,y,cz+rz*side,Material.STAINED_CLAY,teamColor);
        }else{
            for(int side:new int[]{-1,1})for(int forward:new int[]{-1,1})for(int y=65;y<=68;y++)
                cell(cells,cx+rx*side+dx*forward,y,cz+rz*side+dz*forward,Material.STAINED_CLAY,teamColor);
            for(int side=-1;side<=1;side++)for(int forward=-1;forward<=1;forward++)
                cell(cells,cx+rx*side+dx*forward,69,cz+rz*side+dz*forward,Material.QUARTZ_BLOCK,0);
            for(int step=1;step<=4;step++)for(int y=65;y<=64+step;y++)
                cell(cells,cx-dx*(5-step),y,cz-dz*(5-step),Material.STAINED_CLAY,teamColor);
            for(int side:new int[]{-1,1})
                cell(cells,cx+rx*side+dx,70,cz+rz*side+dz,Material.STAINED_CLAY,teamColor);
        }
        for(Cell cell:cells.values()){
            Location point=new Location(r.arena.world,cell.x+0.5,cell.y,cell.z+0.5);
            if(!r.arena.inside(f.match.arenaId,point)||Math.abs(cell.z)>=22
                ||(Math.abs(cell.x-f.match.arenaId*128)<=3&&Math.abs(cell.z)<=3)
                ||(r.arena.world.getBlockAt(cell.x,cell.y,cell.z).getType()!=Material.AIR&&!r.bushes.isPlant(r.arena.world.getBlockAt(cell.x,cell.y,cell.z)))){
                r.hint(f,"§7Здесь не построить. Нужна свободная площадка вдали от шахты и спавна.");return false;
            }
            for(Fighter player:f.match.players)if(player.alive()){
                Location l=player.p.getLocation();
                if(Math.abs(l.getX()-point.getX())<0.8&&Math.abs(l.getZ()-point.getZ())<0.8&&l.getY()<cell.y+1&&l.getY()+1.8>cell.y){
                    r.hint(f,"§7Постройка заденет игрока. Выберите другое место.");return false;
                }
            }
        }
        State s=state(f.match);
        Structure fresh=new Structure(f,tower,r.now()+(tower?240:100),new ArrayList<Cell>(cells.values()));
        s.structures.add(fresh);
        try{saveJournal();}catch(IOException e){s.structures.remove(fresh);r.hint(f,"§7Не удалось сохранить постройку. Попробуйте позже.");return false;}
        Iterator<Structure> old=s.structures.iterator();
        while(old.hasNext()){
            Structure structure=old.next();
            if(structure!=fresh&&!structure.cage&&structure.owner==f&&structure.tower==tower){for(Cell c:structure.cells)erase(c);old.remove();}
        }
        for(Cell c:fresh.cells)r.bushes.destroy(f.match,new Location(r.arena.world,c.x+0.5,c.y,c.z+0.5),0.6);
        for(Cell c:fresh.cells)r.arena.world.getBlockAt(c.x,c.y,c.z).setTypeIdAndData(c.type,(byte)c.data,false);
        persist();
        if(tower){
            Location roof=new Location(r.arena.world,cx+0.5,70.1,cz+0.5,f.p.getLocation().getYaw(),0);
            if(r.free(roof))f.p.teleport(roof);
        }
        f.p.getWorld().playSound(origin,Sound.DIG_STONE,0.9f,0.8f);
        r.hint(f,tower?"§dБАШНЯ §8· §f12 секунд · лестница сзади":"§dСТЕНА §8· §fУкрытие на 5 секунд");
        return true;
    }
    private void sword(Fighter f,double damage,double radius,double push,boolean single){
        r.tactics.areaPets(f,f.p.getEyeLocation(),radius,damage);
        Fighter closest=null;double best=radius*radius;
        for(Fighter other:f.match.players)if(other.team!=f.team&&r.ready(other)){
            Vector delta=other.p.getLocation().toVector().subtract(f.p.getLocation().toVector());double distance=delta.lengthSquared();
            if(distance<=best&&(distance<0.5||r.flatDirection(f.p).dot(delta.clone().normalize())>0.25)&&r.line(f.p.getEyeLocation(),other.p.getEyeLocation())){
                if(single){closest=other;best=distance;}else r.hit(f,other,damage,push);
            }
        }
        if(closest!=null)r.hit(f,closest,damage,push);
        if(!single)ring(f.p.getLocation(),3,0.8f,0.7f,1);
        f.p.getWorld().playSound(f.p.getLocation(),Sound.IRONGOLEM_THROW,0.4f,1.5f);
    }
    void bow(Fighter f,float force){arrow(f,0,5*Math.max(0.1,Math.min(1,force)),false,3*Math.min(1,force));}
    private boolean arrow(Fighter f,double angle,double damage,boolean piercing){return arrow(f,angle,damage,piercing,piercing?2:1.6);}
    private boolean arrow(Fighter f,double angle,double damage,boolean piercing,double speed){
        Location origin=f.p.getEyeLocation();Vector direction=origin.getDirection();
        double a=Math.toRadians(angle),x=direction.getX(),z=direction.getZ();
        direction.setX(x*Math.cos(a)-z*Math.sin(a));direction.setZ(x*Math.sin(a)+z*Math.cos(a));
        origin.add(direction.clone().multiply(0.7));Vector velocity=direction.multiply(speed);
        RiftArrow entity=new RiftArrow(f.p,origin,velocity);entity.setCritical(piercing);
        if(!entity.spawn()){entity.die();return false;}
        state(f.match).arrows.add(new Bolt(f,entity,origin,velocity,r.now()+35,damage,piercing));
        for(Fighter viewer:f.match.players)entity.show(viewer.p);
        f.p.getWorld().playSound(f.p.getLocation(),Sound.SHOOT_ARROW,0.7f,piercing?0.7f:1.3f);return true;
    }
    private void arrows(Match match,State s){
        Iterator<Bolt> arrows=s.arrows.iterator();
        while(arrows.hasNext()){
            Bolt bolt=arrows.next();boolean stop=r.now()>=bolt.until||bolt.entity.dead||!r.ready(bolt.owner);
            Vector step=bolt.velocity.clone().multiply(0.25);
            for(int n=0;n<4&&!stop;n++){
                bolt.point.add(step);
                if(Math.abs(bolt.point.getX()-match.arenaId*128)>23||Math.abs(bolt.point.getZ())>29||bolt.point.getY()<64||bolt.point.getBlock().getType().isSolid()){stop=true;break;}
                r.bushes.destroy(match,bolt.point,0.7);
                if(r.tactics.projectilePet(bolt.owner,bolt.point,bolt.damage)){stop=true;break;}
                for(Fighter enemy:match.players)if(enemy.team!=bolt.owner.team&&r.ready(enemy)&&!bolt.hit.contains(enemy.p.getUniqueId())){
                    Location l=enemy.p.getLocation();
                    if(Math.abs(l.getX()-bolt.point.getX())<0.6&&Math.abs(l.getZ()-bolt.point.getZ())<0.6&&bolt.point.getY()>l.getY()-0.1&&bolt.point.getY()<l.getY()+1.9){
                        if(r.tactics.blockProjectile(enemy,bolt.point.clone().subtract(bolt.velocity.clone().multiply(2)))){stop=true;break;}
                        bolt.hit.add(enemy.p.getUniqueId());r.hit(bolt.owner,enemy,bolt.damage,0.25,RiftTactics.Kind.RANGED,bolt.point.clone().subtract(bolt.velocity.clone().multiply(2)));
                        if(!bolt.piercing||bolt.hit.size()>=3)stop=true;break;
                    }
                }
            }
            bolt.velocity.multiply(0.99).setY(bolt.velocity.getY()-0.05);bolt.entity.move(bolt.point,bolt.velocity);
            if(r.now()%2==0)for(Fighter viewer:match.players)bolt.entity.show(viewer.p);
            if(bolt.piercing)ApexRift.particle(bolt.point,0.8f,0.5f,1,1);
            if(stop){bolt.entity.die();arrows.remove();}
        }
    }
    private void cell(Map<String,Cell> cells,int x,int y,int z,Material material,int data){
        Cell c=new Cell(x,y,z,material.getId(),data);cells.put(c.key(),c);
    }
    private void erase(Cell c){
        Block block=r.arena.world.getBlockAt(c.x,c.y,c.z);
        if(block.getTypeId()==c.type&&block.getData()==(byte)c.data)block.setTypeIdAndData(0,(byte)0,false);
    }
    private void destroyBuildings(State s,Location point,double radius){
        boolean changed=false;
        for(Structure structure:s.structures){
            Iterator<Cell> cells=structure.cells.iterator();
            while(cells.hasNext()){
                Cell c=cells.next();
                if(new Location(r.arena.world,c.x+0.5,c.y+0.5,c.z+0.5).distanceSquared(point)<radius*radius){erase(c);cells.remove();changed=true;}
            }
        }
        if(changed)persist();
    }
    void died(Fighter f){
        State s=states.get(f.match);if(s==null)return;
        if(s.air.remove(f)!=null)ground(f);
        Iterator<Zone> zones=s.zones.iterator();while(zones.hasNext())if(zones.next().owner==f)zones.remove();
    }
    void clear(Match match){
        State s=states.remove(match);if(s==null)return;
        for(Fighter f:s.air.keySet())ground(f);
        for(Bomb bomb:s.bombs)bomb.entity.die();
        for(Bolt bolt:s.arrows)bolt.entity.die();
        for(Structure structure:s.structures)for(Cell cell:structure.cells)erase(cell);
        persist();
    }
    private void ring(Location center,double radius,float red,float green,float blue){
        for(int i=0;i<24;i++){double a=i*Math.PI*2/24;ApexRift.particle(center.clone().add(Math.cos(a)*radius,0.1,Math.sin(a)*radius),red,green,blue,1);}
    }
    private void persist(){try{saveJournal();}catch(IOException e){r.getLogger().warning("Rift build journal: "+e.getClass().getSimpleName());}}
    private void saveJournal()throws IOException{
        YamlConfiguration data=new YamlConfiguration();List<String> blocks=new ArrayList<String>();
        for(State s:states.values())for(Structure structure:s.structures)for(Cell c:structure.cells)blocks.add(c.key()+":"+c.type+":"+c.data);
        data.set("blocks",blocks);File tmp=new File(journal.getParentFile(),"temporary-blocks.yml.tmp");data.save(tmp);
        try{Files.move(tmp.toPath(),journal.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
        catch(AtomicMoveNotSupportedException e){Files.move(tmp.toPath(),journal.toPath(),StandardCopyOption.REPLACE_EXISTING);}
    }
}
