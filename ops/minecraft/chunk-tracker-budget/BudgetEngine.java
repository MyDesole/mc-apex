package ru.mcapex.chunkbudget;

import com.andrei1058.bedwars.api.arena.GameState;
import com.andrei1058.bedwars.api.arena.IArena;
import com.andrei1058.bedwars.api.arena.team.ITeam;
import java.util.*;
import java.util.function.Supplier;
import org.bukkit.*;
import org.bukkit.craftbukkit.v1_8_R3.CraftWorld;

public final class BudgetEngine {
    static final int MAX_OPERATIONS = 2;
    static final long BUDGET_NANOS = 2_000_000;
    private final Supplier<? extends Collection<? extends IArena>> arenas;
    private final Map<UUID, State> states = new LinkedHashMap<>();
    private int ticks, cursor, inFlight;
    private final Map<UUID, Map<Long, Pending>> pending = new HashMap<>();

    private final class Pending {
        final World world;
        final long key;
        boolean done;
        final Runnable callback;
        Pending(World world,long key) {
            this.world=world;this.key=key;
            callback=()->finish(true);
        }
        void finish(boolean success) {
            if(done)return;
            done=true;inFlight--;
            Map<Long,Pending> map=pending.get(world.getUID());
            if(map!=null)map.remove(key);
            if(success && Bukkit.getWorld(world.getUID())==world && world.isChunkLoaded(x(key),z(key)))warmed++;
        }
    }

    public void cancelWorld(World world) {
        Map<Long,Pending> map=pending.remove(world.getUID());
        if(map!=null)for(Pending job:new ArrayList<>(map.values())) {
            org.bukkit.craftbukkit.v1_8_R3.chunkio.ChunkIOExecutor.dropQueuedChunkLoad(
                    ((CraftWorld)world).getHandle(),x(job.key),z(job.key),job.callback);
            job.finish(false);
        }
        states.remove(world.getUID());
    }

    public void close() {
        for(State state:new ArrayList<>(states.values()))cancelWorld(state.world);
    }
    long warmed, unloadRequests;
    int lastOperations;

    public BudgetEngine(Supplier<? extends Collection<? extends IArena>> arenas) { this.arenas=arenas; }

    public void tick() {
        if (!Bukkit.isPrimaryThread()) throw new IllegalStateException("Chunk operations require main thread");
        if (ticks++ % 20 == 0) scan();
        long start=System.nanoTime();
        lastOperations=0;
        List<State> all=new ArrayList<>(states.values());
        if (all.isEmpty()) return;
        for (int checks=0; checks<32 && lastOperations<MAX_OPERATIONS
                && System.nanoTime()-start<BUDGET_NANOS; checks++) {
            State state=all.get(Math.floorMod(cursor++,all.size()));
            if (state.step()) lastOperations++;
        }
    }

    private void scan() {
        Set<UUID> alive=new HashSet<>();
        for (IArena arena:arenas.get()) {
            World world=arena.getWorld();
            if (world==null || Bukkit.getWorld(world.getUID())!=world) continue;
            UUID id=world.getUID(); alive.add(id);
            State state=states.get(id);
            if (state==null || state.arena!=arena) {
                state=new State(arena,world);
                states.put(id,state);
            }
            // Same flag as CraftWorld.setKeepSpawnInMemory(false), without its 625-chunk loop.
            if (arena.getStatus()==GameState.waiting && world.getPlayers().isEmpty()
                    && arena.getPlayers().isEmpty() && arena.getSpectators().isEmpty()) {
                ((CraftWorld)world).getHandle().keepSpawnInMemory=false;
            }
            state.refresh();
        }
        states.keySet().removeIf(id -> !alive.contains(id));
    }

    public int getLastOperations() { return lastOperations; }

    public String summary() {
        int pending=0;
        for(State state:states.values()) pending+=state.warm.size();
        return "BW chunks: worlds="+states.size()+", warmPending="+pending
                +", inFlight="+inFlight+", warmed="+warmed+", unloadRequests="+unloadRequests;
    }

    private static long key(int x,int z) { return ((long)x<<32) | (z&0xffffffffL); }
    private static int x(long key) { return (int)(key>>32); }
    private static int z(long key) { return (int)key; }

    private final class State {
        final IArena arena;
        final World world;
        final Set<Long> protectedChunks=new HashSet<>(), queued=new HashSet<>();
        final Deque<Long> warm=new ArrayDeque<>(), cleanup=new ArrayDeque<>();
        boolean snapshot;
        GameState previous;
        State(IArena arena,World world) { this.arena=arena;this.world=world; }

        void square(Location location,int radius,boolean prepare) {
            if(location==null || location.getWorld()!=world) return;
            int cx=location.getBlockX()>>4,cz=location.getBlockZ()>>4;
            for(int dx=-radius;dx<=radius;dx++)for(int dz=-radius;dz<=radius;dz++) {
                long k=key(cx+dx,cz+dz);
                protectedChunks.add(k);
                if(prepare && queued.add(k)) warm.add(k);
            }
        }

        void refresh() {
            GameState status=arena.getStatus();
            if(previous==null) {
                int radius=((CraftWorld)world).getHandle().spigotConfig.viewDistance;
                square(arena.getWaitingLocation(),Math.max(2,Math.min(8,radius)),true);
                square(arena.getSpectatorLocation(),1,false);
                for(ITeam team:arena.getTeams()) {
                    square(team.getSpawn(),1,false);
                    square(team.getShop(),0,false);
                    square(team.getTeamUpgrades(),0,false);
                    square(team.getBed(),0,false);
                }
                for(var generator:arena.getOreGenerators()) square(generator.getLocation(),0,false);
            }
            if(status==GameState.starting && previous!=status) {
                int radius=((CraftWorld)world).getHandle().spigotConfig.viewDistance;
                for(ITeam team:arena.getTeams()) square(team.getSpawn(),Math.max(2,Math.min(8,radius)),true);
            }
            if(status==GameState.playing) warm.clear();
            previous=status;
        }

        boolean step() {
            if(Bukkit.getWorld(world.getUID())!=world || arena.getWorld()!=world) return false;
            GameState status=arena.getStatus();
            if(status==GameState.playing || status==GameState.restarting) return false;
            if(!warm.isEmpty() && inFlight>=MAX_OPERATIONS)return false;
            Long k=warm.poll();
            if(k!=null) {
                if(!world.isChunkLoaded(x(k),z(k))) {
                    var provider=((CraftWorld)world).getHandle().chunkProviderServer;
                    if(provider.chunkLoader instanceof net.minecraft.server.v1_8_R3.ChunkRegionLoader loader
                            && loader.chunkExists(provider.world,x(k),z(k))) {
                        Pending job=new Pending(world,k);
                        pending.computeIfAbsent(world.getUID(),id->new HashMap<>()).put(k,job);
                        inFlight++;
                        try { provider.getChunkAt(x(k),z(k),job.callback); }
                        catch(RuntimeException failure) { job.finish(false);throw failure; }
                        return true;
                    }
                }
                return false;
            }
            if(status!=GameState.waiting || !world.getPlayers().isEmpty()
                    || !arena.getPlayers().isEmpty() || !arena.getSpectators().isEmpty()) return false;
            if(!snapshot) {
                for(Chunk chunk:world.getLoadedChunks()) cleanup.add(key(chunk.getX(),chunk.getZ()));
                snapshot=true;
            }
            k=cleanup.poll();
            if(k==null || protectedChunks.contains(k) || !world.isChunkLoaded(x(k),z(k))) return false;
            Chunk chunk=world.getChunkAt(x(k),z(k));
            // Never remove generators, NPCs, holograms, dropped items or decorative entities.
            if(chunk.getEntities().length!=0) return false;
            var handle=((CraftWorld)world).getHandle();
            boolean configured=handle.nachoSpigotConfig.doChunkUnload;
            try {
                // This fork may disable automatic unloading globally. Permit only this checked
                // request, then restore the setting before returning to the server tick.
                handle.nachoSpigotConfig.doChunkUnload=true;
                world.unloadChunkRequest(x(k),z(k),true);
            } finally {
                handle.nachoSpigotConfig.doChunkUnload=configured;
            }
            if(handle.chunkProviderServer.unloadQueue.contains(
                    org.bukkit.craftbukkit.v1_8_R3.util.LongHash.toLong(x(k),z(k)))) {
                unloadRequests++;
            } else {
                // Lighting may still be using the chunk; retry later.
                cleanup.add(k);
            }
            return true;
        }
    }
}
