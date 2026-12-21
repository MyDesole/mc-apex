import java.util.*;
import org.bukkit.*;
import org.bukkit.block.Biome;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.plugin.java.JavaPlugin;
public final class VoidProbe extends JavaPlugin {
 static final class Empty extends ChunkGenerator {
  @Override public ChunkData generateChunkData(World w,Random r,int x,int z,BiomeGrid b){
   for(int a=0;a<16;a++)for(int c=0;c<16;c++)b.setBiome(a,c,Biome.PLAINS);
   return createChunkData(w);
  }
 }
 public void onEnable(){Bukkit.getScheduler().runTask(this,()->{try{
  World n=new WorldCreator("probe_normal").type(WorldType.NORMAL).seed(12345).generateStructures(false).generator(new Empty()).createWorld();
  World f=new WorldCreator("probe_flat").type(WorldType.FLAT).generatorSettings("3;0;1;").seed(12345).generateStructures(false).generator(new Empty()).createWorld();
  n.setKeepSpawnInMemory(false);f.setKeepSpawnInMemory(false);
  for(int round=0;round<3;round++)for(World w:Arrays.asList(n,f)){
   long start=System.nanoTime();int base=1000+round*100;
   for(int x=base;x<base+8;x++)for(int z=base;z<base+8;z++){
    w.getChunkAt(x,z);
    if(w.getBiome(x*16,z*16)!=Biome.PLAINS)throw new AssertionError("biome");
    for(int y:new int[]{0,64,100,255})if(w.getBlockAt(x*16,y,z*16).getType()!=Material.AIR)throw new AssertionError("terrain");
   }
   getLogger().info("VOID_BENCH "+w.getName()+" "+round+" ms="+((System.nanoTime()-start)/1000000.0));
  }
  getLogger().info("VOID_PASS");
 }catch(Throwable t){getLogger().log(java.util.logging.Level.SEVERE,"VOID_FAIL",t);}finally{Bukkit.shutdown();}});}
}
