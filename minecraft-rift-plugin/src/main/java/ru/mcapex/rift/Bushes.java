package ru.mcapex.rift;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.metadata.MetadataValue;
import org.bukkit.configuration.file.YamlConfiguration;
import java.io.*;
import org.bukkit.util.Vector;
import java.util.*;
import ru.mcapex.rift.ApexRift.*;

final class Bushes {
    static final int REGROW_TICKS=300;
    private final ApexRift r;
    private final File recovery;private boolean dirty;
    private final Map<String,Patch> cells=new HashMap<String,Patch>();
    private final Set<String> hidden=new HashSet<String>();
    static final class Patch {
        final int arena,x,z;final boolean tall;int regrowAt;
        Patch(int arena,int x,int z,boolean tall){this.arena=arena;this.x=x;this.z=z;this.tall=tall;}
    }
    Bushes(ApexRift r){
        this.r=r;recovery=new File(r.getDataFolder(),"bush-recovery.yml");
        for(String row:YamlConfiguration.loadConfiguration(recovery).getStringList("destroyed")){
            String[] v=row.split(":");if(v.length!=4)continue;
            try{
                int a=Integer.parseInt(v[0]),x=Integer.parseInt(v[1]),z=Integer.parseInt(v[2]);
                if(a<0||a>2||Math.abs(x-a*128)>23||Math.abs(z)>29)continue;
                Patch p=new Patch(a,x,z,Boolean.parseBoolean(v[3]));
                if(r.arena.world.getBlockAt(x,64,z).getType().isSolid())plant(p);
            }catch(RuntimeException ignored){}
        }
        refresh();persist();
    }
    private String key(int x,int z){return x+":"+z;}
    void refresh(){
        for(int a:Arena.MATCH_ARENAS)for(int x=a*128-23;x<=a*128+23;x++)for(int z=-29;z<=29;z++){
            Block b=r.arena.world.getBlockAt(x,65,z);
            boolean tall=b.getType()==Material.DOUBLE_PLANT&&(b.getData()&7)==2&&(b.getData()&8)==0;
            if(tall||b.getType()==Material.LONG_GRASS){String k=key(x,z);if(!cells.containsKey(k))cells.put(k,new Patch(a,x,z,tall));}
        }
    }
    private void persist(){
        YamlConfiguration data=new YamlConfiguration();List<String> rows=new ArrayList<String>();
        for(Patch p:cells.values())if(p.regrowAt>0)rows.add(p.arena+":"+p.x+":"+p.z+":"+p.tall);
        data.set("destroyed",rows);
        try{data.save(recovery);dirty=false;}catch(IOException e){r.getLogger().warning("GemRush bush recovery: "+e.getClass().getSimpleName());}
    }
    void cut(Fighter f,double range){
        Location at=f.p.getEyeLocation();Vector step=at.getDirection().multiply(0.35);
        for(double distance=0;distance<range;distance+=0.35){
            at.add(step);if(at.getBlock().getType().isSolid())break;
            destroy(f.match,at,0.65);
        }
    }
    private void plant(Patch p){
        Block bottom=r.arena.world.getBlockAt(p.x,65,p.z),top=r.arena.world.getBlockAt(p.x,66,p.z);
        if((bottom.getType()!=Material.AIR&&bottom.getType()!=Material.DOUBLE_PLANT)||(top.getType()!=Material.AIR&&top.getType()!=Material.DOUBLE_PLANT))return;
        bottom.setTypeIdAndData((p.tall?Material.DOUBLE_PLANT:Material.LONG_GRASS).getId(),(byte)(p.tall?2:1),false);
        if(p.tall)top.setTypeIdAndData(Material.DOUBLE_PLANT.getId(),(byte)8,false);p.regrowAt=0;
    }
    boolean isPlant(Block block){return block.getWorld()==r.arena.world&&block.getY()>=65&&block.getY()<=66&&(block.getType()==Material.DOUBLE_PLANT||block.getType()==Material.LONG_GRASS)&&cells.containsKey(key(block.getX(),block.getZ()));}
    boolean covered(Location l){
        if(l.getWorld()!=r.arena.world||l.getY()<64.9||l.getY()>66.5)return false;
        Patch p=cells.get(key(l.getBlockX(),l.getBlockZ()));
        return p!=null&&p.regrowAt==0&&isPlant(r.arena.world.getBlockAt(p.x,65,p.z));
    }
    void destroy(Match match,Location center,double radius){
        for(Patch p:cells.values())if(p.arena==match.arenaId&&p.regrowAt==0){
            double x=p.x+0.5-center.getX(),z=p.z+0.5-center.getZ();
            if(x*x+z*z>radius*radius||Math.abs(center.getY()-65.5)>4)continue;
            for(int y=65;y<=66;y++){Block block=r.arena.world.getBlockAt(p.x,y,p.z);if(block.getType()==Material.DOUBLE_PLANT||block.getType()==Material.LONG_GRASS)block.setTypeIdAndData(0,(byte)0,false);}
            p.regrowAt=r.now()+REGROW_TICKS;dirty=true;
        }
    }
    void tick(Match match){
        if(r.now()%5!=0)return;
        if(dirty&&r.now()%20==0)persist();
        for(Patch p:cells.values())if(p.arena==match.arenaId&&p.regrowAt>0&&r.now()>=p.regrowAt){
            plant(p);dirty=true;
        }
        syncVisibility(match);
    }
    void syncVisibility(Match match){
        for(Fighter viewer:match.players)for(Fighter target:match.players)if(viewer!=target&&viewer.p.isOnline()&&target.p.isOnline()){
            String pair=viewer.p.getUniqueId()+"/"+target.p.getUniqueId();
            boolean conceal=hiddenFrom(viewer,target);
            if(conceal){
                if(viewer.p.canSee(target.p)){viewer.p.hidePlayer(target.p);hidden.add(pair);}
            }else if(hidden.remove(pair)&&!vanished(target.p))viewer.p.showPlayer(target.p);
        }
        if(r.feedback!=null)r.feedback.refresh(match);
    }
    boolean hiddenFrom(Fighter viewer,Fighter target){
        if(viewer.p.getWorld()!=target.p.getWorld()||viewer.team==target.team||!target.alive()||target.match.ended)return false;
        if(target.invisibleUntil>r.now())return true;
        return covered(target.p.getLocation())&&target.revealUntil<=r.now()&&viewer.p.getLocation().distanceSquared(target.p.getLocation())>9;
    }
    private boolean vanished(Player p){for(MetadataValue v:p.getMetadata("vanished"))if(v.asBoolean())return true;return false;}
    void clear(Match match){
        for(Fighter viewer:match.players)for(Fighter target:match.players){
            String pair=viewer.p.getUniqueId()+"/"+target.p.getUniqueId();
            if(hidden.remove(pair)&&viewer.p.isOnline()&&target.p.isOnline()&&!vanished(target.p))viewer.p.showPlayer(target.p);
        }
        for(Patch p:cells.values())if(p.arena==match.arenaId&&p.regrowAt>0)plant(p);
        persist();
    }
}
