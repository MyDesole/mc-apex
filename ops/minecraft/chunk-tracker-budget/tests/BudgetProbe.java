package ru.mcapex.chunkbudget;

import java.lang.reflect.Proxy;
import java.util.*;
import java.util.concurrent.atomic.*;
import com.andrei1058.bedwars.api.arena.*;
import com.windpvp.windspigot.async.entitytracker.MultithreadedEntityTracker;
import net.minecraft.server.v1_8_R3.WorldServer;
import net.minecraft.server.v1_8_R3.EntityTrackerEntry;
import net.minecraft.server.v1_8_R3.EntityArmorStand;
import org.bukkit.*;
import org.bukkit.craftbukkit.v1_8_R3.CraftWorld;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.EntityType;
import org.bukkit.plugin.java.JavaPlugin;

public final class BudgetProbe extends JavaPlugin {
    BudgetEngine engine;
    World idle, playing, unrelated;
    AtomicBoolean occupied=new AtomicBoolean(true);
    int ticks;
    World oldArenaWorld;
    boolean started;
    @Override public void onEnable() {
        String stage=System.getProperty("apex.budget.stage");
        if(stage==null) { begin(); return; }
        Bukkit.getScheduler().runTaskTimer(this,()->{
            if(started)return;
            try {
                java.nio.file.Path result=java.nio.file.Path.of(stage,"result.txt");
                if(java.nio.file.Files.exists(result) && java.nio.file.Files.readString(result).startsWith("BUDGET_APPLY_PASS")) {
                    started=true;begin();
                }
            }catch(Exception e){fail(e);}
        },1,1);
    }
    void begin() {
        if(!new TestWorldTickFix(this).start())throw new AssertionError("World lifecycle guard missing");
        ticks=0;
        Bukkit.getScheduler().runTask(this,()->{
            try {
                tracker();
                idle=world("budget_idle"); playing=world("budget_playing"); unrelated=world("budget_unrelated");
                for(World w:List.of(idle,playing,unrelated)) ((CraftWorld)w).getHandle().keepSpawnInMemory=true;
                block(idle,5,5); block(idle,6,5); block(idle,0,0);
                block(idle,1,0);idle.save();
                if(!idle.unloadChunk(1,0,true,false))throw new AssertionError("Warm fixture did not unload");
                block(playing,5,5); block(unrelated,6,6);
                ((ArmorStand)idle.spawnEntity(new Location(idle,6*16+8,65,5*16+8),EntityType.ARMOR_STAND)).setGravity(false);
                IArena a=arena(idle,GameState.waiting),b=arena(playing,GameState.playing);
                engine=new BudgetEngine(()->List.of(a,b));
                Bukkit.getScheduler().runTaskTimer(this,this::step,1,1);
            } catch(Throwable t){fail(t);}
        });
    }
    World world(String name) {
        World w=new WorldCreator(name).type(WorldType.FLAT).generateStructures(false).createWorld();
        w.setAutoSave(true);w.setKeepSpawnInMemory(false);w.setSpawnFlags(false,false);
        return w;
    }
    void block(World world,int cx,int cz){world.getBlockAt(cx*16,65,cz*16).setType(Material.STONE);}
    IArena arena(World world,GameState status) {
        return (IArena)Proxy.newProxyInstance(IArena.class.getClassLoader(),new Class[]{IArena.class},(p,m,a)->{
            return switch(m.getName()){
                case "getWorld" -> world;
                case "getStatus" -> status;
                case "getWaitingLocation","getSpectatorLocation" -> new Location(world,8,66,8);
                case "getTeams","getOreGenerators","getSpectators" -> Collections.emptyList();
                case "getPlayers" -> world==idle&&occupied.get()?Collections.singletonList(null):Collections.emptyList();
                case "getWorldName","getArenaName" -> world.getName();
                default -> throw new UnsupportedOperationException(m.getName());
            };
        });
    }
    void step() {
        try {
            engine.tick();ticks++;
            if(engine.getLastOperations()>2)throw new AssertionError("Exceeded global operation cap");
            if(ticks==45) {
                if(!idle.isChunkLoaded(5,5))throw new AssertionError("Unloaded occupied waiting arena");
                occupied.set(false);
            }
            if(ticks==150) {
                if(idle.isChunkLoaded(5,5))throw new AssertionError("Unused far chunk retained");
                if(!idle.isChunkLoaded(6,5))throw new AssertionError("Entity chunk unloaded");
                if(!idle.isChunkLoaded(0,0))throw new AssertionError("Waiting chunk unloaded");
                if(!playing.isChunkLoaded(5,5))throw new AssertionError("Playing arena unloaded");
                if(!((CraftWorld)playing).getHandle().keepSpawnInMemory)throw new AssertionError("Playing world unpinned");
                if(!unrelated.isChunkLoaded(6,6))throw new AssertionError("Unrelated world touched");
                if(!((CraftWorld)unrelated).getHandle().keepSpawnInMemory)throw new AssertionError("Unrelated world unpinned");
                if(((CraftWorld)idle).getHandle().keepSpawnInMemory)throw new AssertionError("Arena remained pinned");
                if(idle.getBlockAt(5*16,65,5*16).getType()!=Material.STONE)throw new AssertionError("Saved block lost");
                if(!engine.summary().matches(".*warmed=[1-9][0-9]*,.*"))throw new AssertionError("No stored chunk warmed");
                getLogger().info("BUDGET_PROBE_PASS "+engine.summary());
                if(Boolean.getBoolean("apex.budget.lifecycle")) {
                    IArena actual=com.andrei1058.bedwars.arena.Arena.getArenaByName("bw_picnic");
                    if(actual==null)throw new AssertionError("Real BW arena not loaded");
                    oldArenaWorld=actual.getWorld();
                    actual.restart();
                } else Bukkit.shutdown();
            }
        if(ticks>240 && Boolean.getBoolean("apex.budget.lifecycle")) {
                IArena actual=com.andrei1058.bedwars.arena.Arena.getArenaByName("bw_picnic");
                if(actual!=null && actual.getWorld()!=null && actual.getWorld()!=oldArenaWorld) {
                    if(((CraftWorld)actual.getWorld()).getHandle().keepSpawnInMemory)throw new AssertionError("Restored arena spawn pinned");
                    int chunks=actual.getWorld().getLoadedChunks().length;
                    if(chunks>=500)throw new AssertionError("Restored arena loaded spawn square: "+chunks);
                    getLogger().info("BW_RESTORE_PROBE_PASS chunks="+chunks+" status="+actual.getStatus());
                    Bukkit.shutdown();
                } else if(ticks>500)throw new AssertionError("BW restore timeout");
            }
        } catch(Throwable t){fail(t);}
    }
    void tracker() {
        WorldServer w=((CraftWorld)Bukkit.getWorlds().get(0)).getHandle();
        if(w.ticker==null)throw new AssertionError("Missing world ticker");
        var tracker=new MultithreadedEntityTracker(w);
        Thread main=Thread.currentThread();
        for(int size:new int[]{0,1,63,64,65,128,64,65}) {
            tracker.c.clear();List<Entry> entries=new ArrayList<>();
            for(int i=0;i<size;i++){Entry e=new Entry(w);entries.add(e);tracker.c.add(e);}
            tracker.updatePlayers();
            for(Entry e:entries) {
                if(e.calls.get()!=1)throw new AssertionError("Wrong update count "+size+" "+e.calls);
                if((e.thread.get()==main)!=(size<=64))throw new AssertionError("Wrong tracking branch "+size);
            }
        }
        getLogger().info("TRACKER_PROBE_PASS boundary 0/1/63/64/65/128 and repeated transitions");
    }
    static final class Entry extends EntityTrackerEntry {
        final AtomicInteger calls=new AtomicInteger();
        final AtomicReference<Thread> thread=new AtomicReference<>();
        Entry(WorldServer w){super(new EntityArmorStand(w),64,1,false);}
        @Override public void update(){calls.incrementAndGet();thread.set(Thread.currentThread());}
    }
    void fail(Throwable t){getLogger().log(java.util.logging.Level.SEVERE,"BUDGET_PROBE_FAIL",t);Bukkit.shutdown();}
}
