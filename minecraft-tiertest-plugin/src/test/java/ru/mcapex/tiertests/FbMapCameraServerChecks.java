package ru.mcapex.tiertests;

import com.google.gson.JsonObject;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import java.util.*;

/** Real WindSpigot checks; test-only harness, never shipped in the production JAR. */
final class FbMapCameraServerChecks {
    static void maps(FbServerTest h) throws Exception {
        World world = Bukkit.getWorld("fastbridge");
        FbIslands islands = (FbIslands) h.field(h.fb, "islands");
        int near = FastBridge.laneZ(0, FbMap.UP16);
        h.check(world.getBlockAt(1,70,near).getType() == Material.GOLD_BLOCK, "Lanix start");
        h.check(islands.finishPlate(FbMap.UP16,22,2,0), "Lanix raised finish");
        h.check(!islands.finishPlate(FbMap.UP16,21,2,0), "edge is not finish");
        h.check(!FbMap.B16.playable() && !FbMap.DIAG_SHORT.playable() && FbMap.INF.playable(), "flat and diagonal archive layouts stay archived; endless is playable");
        h.check(FastBridge.laneZ(1,FbMap.UP16)-near == 15, "six air blocks between nine-wide islands");
        int diagonal = FastBridge.laneZ(0,FbMap.DIAG_UP_NORMAL);
        islands.build(world,0,FbMap.DIAG_UP_NORMAL);
        h.check(world.getBlockAt(1,70,near).getType()==Material.AIR && world.getBlockAt(1,70,diagonal).getType()==Material.GOLD_BLOCK,"map switch clears prior lane footprint");
        h.check(FastBridge.laneZ(1,FbMap.DIAG_UP_NORMAL)-diagonal>=48,"diagonal lanes have independent room");
        islands.build(world,0,FbMap.DEFAULT);
        Replay old = new Replay();old.frames=new double[][]{{0,2.5,1,0.5,-90,0,0}};
        JsonObject json=old.toJson();json.remove("layout");json.addProperty("v",1);
        h.check(Replay.fromJson(json).layout.equals("legacy"),"old records retain legacy metadata");
    }

    @SuppressWarnings("unchecked") static void camera(FbServerTest h, Player owner) throws Exception {
        Map<UUID,FastBridge.Watch> watches=(Map<UUID,FastBridge.Watch>)h.field(h.fb,"watches");
        FastBridge.Watch watch=watches.get(owner.getUniqueId());
        h.check(watch.rep.layout.equals(FbIslands.LANIX),"new replay marked Akina");
        watch.paused=true;
        owner.performCommand("fb camera first");
        h.check(watch.firstPerson,"first-person command active");
        double t=watch.t;watch.tick();h.check(watch.t==t,"pause preserved with camera");
        Location from=owner.getLocation(),to=from.clone().add(1,0,0);
        PlayerMoveEvent move=new PlayerMoveEvent(owner,from,to);h.fb.onMove(move);
        h.check(move.getTo().distanceSquared(from)==0,"camera input cannot move body");
        watch.again();h.check(watch.firstPerson && !watch.paused && watch.t==0,"restart preserves first person and restarts timeline");
        watch.tick();owner.performCommand("fb camera free");
        h.check(!watch.firstPerson,"free camera command detaches");
        owner.performCommand("fb camera");h.check(watch.firstPerson,"camera toggle command");
        watch.t=watch.rep.duration()+1300;watch.tick();h.check(watch.ended&&!watch.firstPerson,"end releases camera");
        watch.again();owner.performCommand("fb camera first");
        // The original harness will now return to training: cleanup must reset the wire camera.
    }
    static void legacyAndExit(FbServerTest h, Player owner, Replay rep) throws Exception {
        JsonObject data=rep.toJson();data.remove("layout");
        Replay legacy=Replay.fromJson(data);
        h.call(h.fb,"startWatch",new Class<?>[]{Player.class,Replay.class,double.class},owner,legacy,1.0);
        FastBridge.Watch watch=(FastBridge.Watch)((Map<?,?>)h.field(h.fb,"watches")).get(owner.getUniqueId());
        h.check(watch!=null && watch.rep.layout.equals("legacy"),"legacy file opens full replay session");
        h.check(owner.getWorld().getBlockAt(2,70,4096 + watch.lane * 64).getType()!=Material.QUARTZ_BLOCK,"legacy replay cannot recreate quartz platforms");
        h.check(owner.getWorld().getBlockAt(5+watch.map.gap,70,4096 + watch.lane * 64).getType()!=Material.EMERALD_BLOCK,"legacy replay cannot recreate emerald platforms");
        owner.performCommand("fb camera first");h.check(watch.firstPerson,"legacy first-person available");
        h.check(owner.teleport(Bukkit.getWorlds().get(0).getSpawnLocation()),"external world teleport succeeds");
        h.check(!watch.firstPerson && !((Map<?,?>)h.field(h.fb,"watches")).containsKey(owner.getUniqueId()),"world change cleans target and camera");
    }

}
