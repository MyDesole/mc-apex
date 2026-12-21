package ru.mcapex.tiertests;

import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.node.types.InheritanceNode;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.event.block.Action;
import org.bukkit.block.BlockFace;
import org.bukkit.plugin.java.JavaPlugin;
import java.lang.reflect.*;
import java.io.File;
import java.util.*;

/** Integration harness packaged separately; never installed on production. */
public final class FbServerTest extends JavaPlugin implements Listener {
    FastBridge fb; int checks; boolean started;
    private java.util.concurrent.CompletableFuture<Group> curatorGroup;
    void check(boolean yes,String text) { checks++; if(!yes)throw new AssertionError(text); }
    Object field(Object o,String name)throws Exception { Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o); }
    Object call(Object o,String name,Class<?>[] types,Object...args)throws Exception { Method m=o.getClass().getDeclaredMethod(name,types);m.setAccessible(true);return m.invoke(o,args); }
    public void onEnable() {
        curatorGroup = LuckPermsProvider.get().getGroupManager().createAndLoadGroup("bridge_curator");
        fb=new FastBridge(this,p->p.teleport(Bukkit.getWorlds().get(0).getSpawnLocation()));
        fb.start(); Bukkit.getPluginManager().registerEvents(this,this);
        getLogger().info("FB_TEST_READY");
    }
    public void onDisable() { if(fb!=null)fb.stop(); }
    @EventHandler public void joined(PlayerJoinEvent e) {
        if(started||Bukkit.getOnlinePlayers().size()<2)return;started=true;
        curatorGroup.whenComplete((group, error) -> Bukkit.getScheduler().runTaskLater(this, () -> {
            if (error != null) { fail(error); return; }
            try { first(); } catch(Throwable failure){fail(failure);}
        },20));
    }
    void fail(Throwable error) { getLogger().log(java.util.logging.Level.SEVERE,"FB_TEST_FAIL",error); }
    @SuppressWarnings("unchecked") void first()throws Exception {
        Player owner=Bukkit.getPlayerExact("FBTestOwner"), outsider=Bukkit.getPlayerExact("FBTestOther");
        check(owner!=null&&outsider!=null,"both test clients connected");
        FbMapCameraServerChecks.maps(this);
        LanixServerChecks.run(this, outsider);
        owner.addAttachment(this,"apex.donor.apex",true);
        call(fb,"join",new Class<?>[]{Player.class,boolean.class},owner,true);
        fb.join(outsider);
        check(owner.getWorld().getName().equals("fastbridge")&&owner.getLocation().getZ()>470,"private spawn allocated");
        check(!outsider.teleport(owner.getLocation()),"outsider teleport blocked");
        check(!owner.teleport(new Location(owner.getWorld(),2.5,71,FastBridge.laneZ(17,FbMap.DEFAULT)+0.5)),"neighbor private lane blocked");
        check(!owner.canSee(outsider)&&!outsider.canSee(owner),"private visibility isolated in both directions");
        outsider.performCommand("fb private");
        Map<UUID,FastBridge.Sess> sessions=(Map<UUID,FastBridge.Sess>)field(fb,"sessions");
        check(!sessions.get(outsider.getUniqueId()).personal,"default rank cannot open private session");
        owner.performCommand("fb block wool"); owner.performCommand("fb effect flame"); owner.performCommand("fb settings");
        check(owner.getOpenInventory().getTitle().contains("настройки"),"settings menu opens");
        check(owner.getOpenInventory().getTopInventory().getItem(10).getType()==Material.WOOL,"selected material displayed");owner.closeInventory();
        owner.performCommand("fb preset save test");owner.performCommand("fb block clay");owner.performCommand("fb preset load test");
        check(owner.getInventory().getItem(0).getType()==Material.WOOL,"preset restores block kit");
        check(owner.getInventory().getItem(1).getType()==Material.WOOL
                && owner.getInventory().getItem(2).getType()==Material.SHEARS
                && owner.getInventory().getItem(3).getType()==Material.INK_SACK
                && (owner.getInventory().getItem(5)==null || owner.getInventory().getItem(5).getType()==Material.AIR)
                && owner.getInventory().getItem(6).getType()==Material.BOOK,"canonical hotbar");
        FastBridge.Sess session=sessions.get(owner.getUniqueId());
        org.bukkit.block.Block plate=owner.getWorld().getBlockAt(22,72,FastBridge.laneZ(session.lane,session.map));
        fb.onInteract(new PlayerInteractEvent(owner,Action.PHYSICAL,null,plate,BlockFace.UP));
        check(!session.run.finished,"plate does not finish an unstarted attempt");
        org.bukkit.block.Block block=owner.getWorld().getBlockAt(5,70,FastBridge.laneZ(session.lane,session.map));block.setType(Material.WOOL);
        call(fb,"record",new Class<?>[]{FastBridge.Sess.class,org.bukkit.block.Block.class},session,block);
        PlayerMoveEvent finish=new PlayerMoveEvent(owner,owner.getLocation(),new Location(owner.getWorld(),21.5,72,FastBridge.laneZ(session.lane,session.map)+0.5));
        fb.onMove(finish);
        check(!session.run.finished,"entering finish island does not finish attempt");
        org.bukkit.block.Block foreign=owner.getWorld().getBlockAt(22,72,0);
        fb.onInteract(new PlayerInteractEvent(owner,Action.PHYSICAL,null,foreign,BlockFace.UP));
        check(!session.run.finished,"other lane plate cannot finish attempt");
        fb.onInteract(new PlayerInteractEvent(owner,Action.RIGHT_CLICK_BLOCK,null,plate,BlockFace.UP));
        check(!session.run.finished,"right-click on plate does not finish attempt");
        org.bukkit.block.Block fake=owner.getWorld().getBlockAt(10,71,FastBridge.laneZ(session.lane,session.map));fake.setType(Material.GOLD_PLATE);
        fb.onInteract(new PlayerInteractEvent(owner,Action.PHYSICAL,null,fake,BlockFace.UP));
        check(!session.run.finished,"unregistered gold plate does not finish attempt");fake.setType(Material.AIR);
        check(owner.teleport(new Location(owner.getWorld(),22.5,72,FastBridge.laneZ(session.lane,session.map)+0.5)),"reach own gold finish plate");
        fb.onInteract(new PlayerInteractEvent(owner,Action.PHYSICAL,null,plate,BlockFace.UP));
        check(session.run.finished,"physical own-plate press completes attempt");
        fb.onInteract(new PlayerInteractEvent(owner,Action.PHYSICAL,null,plate,BlockFace.UP));
        FbStats stats=(FbStats)field(fb,"stats");check(stats.best(owner.getUniqueId(),session.map)<0,"private finish excluded from leaderboard");
        FbPerks profiles=(FbPerks)field(fb,"perks");check(profiles.history(owner.getUniqueId()).size()==1,"private finish history recorded once");
        String id=((Map<UUID,String>)field(fb,"lastReplay")).get(owner.getUniqueId());
        Bukkit.getScheduler().runTaskLater(this,()->{
            try { second(owner,outsider,id); }catch(Throwable error){fail(error);}
        },20);
    }
    @SuppressWarnings("unchecked") void second(Player owner,Player outsider,String id)throws Exception {
        File file=new File((File)field(fb,"replayDir"),id+".json");
        check(file.isFile(),"replay writer completed");Replay rep=Replay.read(file);
        check(rep.personal&&rep.material.equals("WOOL")&&rep.layout.equals(FbIslands.LANIX)&&rep.finishRule.equals("gold-plate"),"private/material/finish metadata persisted");
        check(Replay.parseName(id + ".json")[1].equals(owner.getName()), "modern map IDs are parsed without truncating player names");
        check(Replay.parseName("20261219-120000_Player_21_1500.json")[1].equals("Player_21"), "legacy nick suffix retained");
        check(((List<?>) call(fb, "replaysOf", new Class<?>[]{String.class}, owner.getName())).size() == 1, "saved replay indexed");
        Replay sample = Replay.fromJson(rep.toJson());
        sample.id = "20261219-120000000_" + owner.getName() + "_parkour-2_1234";
        File sampleFile = new File(file.getParentFile(), sample.id + ".json");
        sample.write(sampleFile);
        call(fb, "indexReplay", new Class<?>[]{File.class}, sampleFile);
        owner.performCommand("fb replays");
        check(owner.getOpenInventory().getTopInventory().getItem(47).getItemMeta().getDisplayName().contains("новые"), "newest is the default replay order");
        Class<?>[] clickTypes = {Player.class, String.class, boolean.class, boolean.class};
        call(fb, "menuAction", clickTypes, owner, "replay-order:" + owner.getName() + ":false", false, false);
        check(owner.getOpenInventory().getTopInventory().getItem(47).getItemMeta().getDisplayName().contains("старые"), "replay order button cycles to oldest");
        check(owner.getOpenInventory().getTopInventory().getItem(18).getItemMeta().getDisplayName().contains("Movement паркур II"), "oldest replay appears first with the renamed map");
        check(FbMap.of("fb-паркур-ii") == FbMap.PARKOUR_2, "previous parkour title remains an alias");
        owner.closeInventory();
        FbPerks replayProfiles = (FbPerks) field(fb, "perks");
        replayProfiles.toggleFavorite(owner.getUniqueId(), sample.id, 4);
        Class<?>[] removeTypes = {File.class, String.class, UUID.class, Set.class};
        check(call(fb, "removeOwnedReplay", removeTypes, sampleFile, sample.id, outsider.getUniqueId(), Collections.emptySet()) != null
                && sampleFile.isFile(), "another player cannot delete the replay");
        check(call(fb, "removeOwnedReplay", removeTypes, sampleFile, sample.id, owner.getUniqueId(), Collections.singleton(sample.id)) != null
                && sampleFile.isFile(), "record replay cannot be deleted");
        check(call(fb, "removeOwnedReplay", removeTypes, sampleFile, sample.id, owner.getUniqueId(), Collections.emptySet()) == null
                && !sampleFile.exists() && !replayProfiles.favorite(owner.getUniqueId(), sample.id), "owner deletion clears file and favorite");
        check(((List<?>) call(fb, "replaysOf", new Class<?>[]{String.class}, owner.getName())).size() == 1, "deleted replay removed from index");

        call(fb,"startWatch",new Class<?>[]{Player.class,Replay.class,double.class},outsider,rep,1.0);
        Map<UUID,?> watches=(Map<UUID,?>)field(fb,"watches");check(!watches.containsKey(outsider.getUniqueId()),"private replay denied to outsider");
        outsider.performCommand("fb replays " + owner.getName());
        check(!outsider.getOpenInventory().getTitle().contains("реплеи"), "outsider cannot list foreign replays");
        Replay publicReplay = Replay.fromJson(rep.toJson());
        publicReplay.personal = false;
        publicReplay.id = "test_public";
        outsider.setOp(true);
        call(fb, "startWatch", new Class<?>[]{Player.class, Replay.class, double.class}, outsider, publicReplay, 1.0);
        check(!watches.containsKey(outsider.getUniqueId()), "OP cannot open a foreign public replay without the group");
        outsider.setOp(false);

        net.luckperms.api.model.user.User user = LuckPermsProvider.get().getUserManager().getUser(outsider.getUniqueId());
        InheritanceNode curator = InheritanceNode.builder(curatorGroup.join().getName()).build();
        user.data().add(curator);
        outsider.performCommand("fb replays " + owner.getName());
        check(outsider.getOpenInventory().getTitle().contains("реплеи"), "curator can list foreign replays");
        outsider.closeInventory();
        call(fb, "startWatch", new Class<?>[]{Player.class, Replay.class, double.class}, outsider, rep, 1.0);
        FastBridge.Watch curatorWatch = (FastBridge.Watch) watches.get(outsider.getUniqueId());
        check(curatorWatch != null, "curator can open a foreign private replay");
        user.data().remove(curator);
        for (int tick = 0; tick < 20 && watches.containsKey(outsider.getUniqueId()); tick++) curatorWatch.tick();
        check(!watches.containsKey(outsider.getUniqueId()), "removing curator access closes an open foreign replay");
        call(fb,"startWatch",new Class<?>[]{Player.class,Replay.class,double.class},owner,rep,1.0);
        check(watches.containsKey(owner.getUniqueId()),"owner can view private replay and ghost spawns");
        FbMapCameraServerChecks.camera(this,owner);
        owner.performCommand("fb favorite "+id);
        Bukkit.getScheduler().runTaskLater(this,()->{
            try {
                FbPerks profiles=(FbPerks)field(fb,"perks");check(profiles.favorite(owner.getUniqueId(),id),"favorite command persists ownership-checked replay");
                Object watch=((Map<?,?>)field(fb,"watches")).get(owner.getUniqueId());
                call(fb,"backToTraining",new Class<?>[]{FastBridge.Watch.class},watch);
                check(((FastBridge.Sess)((Map<?,?>)field(fb,"sessions")).get(owner.getUniqueId())).personal,"return from private replay stays private");
                check(!((FastBridge.Watch)watch).firstPerson,"cleanup releases camera state");
                owner.performCommand("fb history");check(owner.getOpenInventory().getTitle().contains("история"),"history menu opens");owner.closeInventory();
                owner.performCommand("fb public");check(owner.canSee(outsider)&&outsider.canSee(owner),"visibility restored after private exit");
                BattleStyleServerChecks.run(this,(BattleStyle)field(fb,"battleStyle"),owner,outsider);
                FbMapCameraServerChecks.legacyAndExit(this,owner,rep);
                getLogger().info("FB_TEST_PASS "+checks+" live Bukkit integration checks");
            } catch(Throwable error){fail(error);}
        },10);
    }
}
