package ru.mcapex.buildmodes;

import dev.revere.alley.AlleyPlugin;
import dev.revere.alley.core.profile.ProfileService;
import dev.revere.alley.feature.arena.Arena;
import dev.revere.alley.feature.arena.ArenaService;
import dev.revere.alley.feature.arena.internal.types.StandAloneArena;
import dev.revere.alley.feature.kit.Kit;
import dev.revere.alley.feature.kit.KitService;
import dev.revere.alley.feature.match.Match;
import dev.revere.alley.feature.match.MatchService;
import dev.revere.alley.feature.match.MatchState;
import dev.revere.alley.feature.match.internal.types.BedMatch;
import dev.revere.alley.feature.match.internal.types.RoundsMatch;
import dev.revere.alley.feature.match.model.GameParticipant;
import dev.revere.alley.feature.match.model.internal.MatchGamePlayer;
import dev.revere.alley.feature.queue.QueueService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.Player;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.function.BooleanSupplier;
import java.util.logging.Level;

/** Real WindSpigot + Alley integration, with two protocol-47 socket clients. */
public class ModesServerTest extends JavaPlugin {
    Player a, b;
    Match match;
    int goals;
    Location originalBed;

    <T extends dev.revere.alley.bootstrap.lifecycle.Service> T service(Class<T> c) { return AlleyPlugin.getInstance().getService(c); }
    void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    void after(long ticks, Runnable step) {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            try { step.run(); } catch (Throwable failure) {
                getLogger().log(Level.SEVERE, "MODES_TEST_FAIL", failure); Bukkit.shutdown();
            }
        }, ticks);
    }
    void until(BooleanSupplier condition, Runnable next, int remaining) {
        after(5, () -> {
            if (condition.getAsBoolean()) next.run();
            else { check(remaining > 0, "condition timeout"); until(condition, next, remaining-5); }
        });
    }
    @Override public void onEnable() {
        Bukkit.getPluginManager().registerEvent(EntityDamageEvent.class,new org.bukkit.event.Listener(){},org.bukkit.event.EventPriority.MONITOR,(listener,event) -> {
            EntityDamageEvent damage=(EntityDamageEvent)event;
            if (damage.getEntity() instanceof Player && (damage.getCause()==EntityDamageEvent.DamageCause.BLOCK_EXPLOSION || damage.getCause()==EntityDamageEvent.DamageCause.ENTITY_EXPLOSION)) {
                getLogger().info("BLAST_EVENT cause="+damage.getCause()+" base="+damage.getDamage()+" final="+damage.getFinalDamage()+" cancelled="+damage.isCancelled());
            }
        },this);
        until(() -> Bukkit.getPlayerExact("ModesTestA") != null && Bukkit.getPlayerExact("ModesTestB") != null, () -> {
            a = Bukkit.getPlayerExact("ModesTestA"); b = Bukkit.getPlayerExact("ModesTestB");
            for (String mode : new String[]{"StickFight", "FireballFight", "TheBridge"}) {
                Kit kit = service(KitService.class).getKit(mode);
                check(kit != null && kit.isEnabled(), "kit " + mode);
                check(service(QueueService.class).getQueues().stream().anyMatch(q -> q.getKit() == kit), "queue " + mode);
                check(service(ArenaService.class).getArenaByName("Apex"+mode) != null, "arena " + mode);
            }
            start("StickFight", this::stick);
        }, 1000);
    }
    void start(String name, Runnable next) {
        Kit kit = service(KitService.class).getKit(name);
        if (name.equals("FireballFight")) for (Player player:new Player[]{a,b}) {
            // Reproduce an existing player's stale saved layout with no TNT or tools.
            service(ProfileService.class).getProfile(player.getUniqueId()).getProfileData().getLayoutData().getLayouts()
                    .put(name,new java.util.ArrayList<>(java.util.Arrays.asList(new dev.revere.alley.feature.layout.data.LayoutData("stale","Old layout",new org.bukkit.inventory.ItemStack[36]))));
        }
        Arena arena = service(ArenaService.class).getRandomArena(kit);
        check(arena.getMinimum().getWorld().getName().equals("temporary_arena_world"), "not an isolated copy");
        check(((StandAloneArena)arena).getVoidLevel() < arena.getPos1().getY()-15, "void level not translated");
        service(MatchService.class).createAndStartMatch(kit, arena,
                new GameParticipant<>(new MatchGamePlayer(a.getUniqueId(), a.getName())),
                new GameParticipant<>(new MatchGamePlayer(b.getUniqueId(), b.getName())), false, false, false);
        match = service(ProfileService.class).getProfile(a.getUniqueId()).getMatch();
        check(match != null, "match not assigned");
        match.setAffectStatistics(false);
        if (name.equals("TheBridge")) {
            portal(((StandAloneArena)match.getArena()).getTeam2Portal());
            check(match.getParticipant(a).getLeader().getData().getScore() == 0, "countdown goal must be blocked");
        }
        until(() -> match.getState() == MatchState.RUNNING, next, 400);
    }
    void stick() {
        check(match instanceof StickMatch && ((RoundsMatch)match).getRounds() == 3, "stick three beds");
        java.util.List<String> lines=service(dev.revere.alley.library.assemble.AssembleService.class).getAdapter().getLines(a);
        check(lines.stream().filter(s -> s.contains("■")).allMatch(s -> s.chars().filter(c -> c=='■').count()==3),"StickFight scoreboard must show three beds");
        double health = a.getHealth(); a.damage(3, b);
        check(a.getHealth() == health, "stick damage must be zero");
        match.handleDeath(a, EntityDamageEvent.DamageCause.VOID);
        after(3, () -> {
            check(match.getParticipant(b).getLeader().getData().getScore()==0,"fall must not score in StickFight");
            Block own=findBedNear(match.getArena().getPos1());
            Bukkit.getPluginManager().callEvent(new BlockBreakEvent(own,a));
            check(own.getType()==Material.BED_BLOCK && match.getParticipant(a).getLeader().getData().getScore()==0,"own bed must be protected");
            stickRound();
        });
    }
    void stickRound() {
        Block bed=findBedNear(match.getArena().getPos2());
        Bukkit.getPluginManager().callEvent(new BlockBreakEvent(bed,a));
        goals++;
        check(match.getParticipant(a).getLeader().getData().getScore() == goals, "stick bed point");
        check(match.getParticipant(b).getLeader().getData().getDeaths()==0,"bed score must not count as death");
        check(findBedNear(match.getArena().getPos1())!=null && findBedNear(match.getArena().getPos2())!=null,"beds must restore between rounds");
        if (goals < 3) until(() -> match.getState() == MatchState.RUNNING, this::stickRound, 400);
        else {
            check(match.canEndMatch(), "stick did not finish at three beds");
            getLogger().info("MODES_TEST_STICK_PASS zero damage, fall without point, own bed protected, three enemy beds, map restoration, finish");
            until(() -> service(ProfileService.class).getProfile(a.getUniqueId()).getMatch() == null, () -> start("FireballFight", this::fireball), 400);
        }
    }
    void fireball() {
        check(match instanceof FireballMatch, "fireball must use managed bed match");
        check(a.getInventory().getItem(4).getType()==Material.TNT && a.getInventory().getItem(4).getAmount()==2,"two TNT must be in actual loadout");
        check(a.getInventory().getItem(7).getType()==Material.WOOD_AXE,"wooden axe missing");
        for (int slot:new int[]{5,6,7}) check(a.getInventory().getItem(slot).getEnchantmentLevel(org.bukkit.enchantments.Enchantment.DIG_SPEED)==1,"efficiency I missing");
        defenceGlass();
        fireballPhysics();
    }
    void defenceGlass() {
        // Check the actual map's original coloured glass with an empty hand.
        Block bed=findBedNear(match.getArena().getPos2()),mapGlass=null;
        for (int x=-4;x<=4 && mapGlass==null;x++) for (int y=0;y<=4 && mapGlass==null;y++) for (int z=-4;z<=4;z++) {
            Block candidate=bed.getRelative(x,y,z);
            if (candidate.getType()==Material.STAINED_GLASS) { mapGlass=candidate;break; }
        }
        check(mapGlass!=null,"original defence glass missing from map");
        a.setGameMode(org.bukkit.GameMode.SPECTATOR);
        BlockBreakEvent denied=new BlockBreakEvent(mapGlass,a);Bukkit.getPluginManager().callEvent(denied);
        check(denied.isCancelled(),"spectator must not break defence glass");
        a.setGameMode(org.bukkit.GameMode.SURVIVAL);
        match.setState(MatchState.STARTING);
        denied=new BlockBreakEvent(mapGlass,a);Bukkit.getPluginManager().callEvent(denied);
        check(denied.isCancelled(),"countdown must protect glass");match.setState(MatchState.RUNNING);
        handBreak(mapGlass);
        Block origin=match.getArena().getPos1().clone().add(0,16,-4).getBlock();
        for (Material material:new Material[]{Material.GLASS,Material.STAINED_GLASS,Material.THIN_GLASS,Material.STAINED_GLASS_PANE}) {
            Block wool=origin.getRelative(2,0,0),wood=origin.getRelative(2,1,0),stone=origin.getRelative(2,-1,0);
            Block exposed=origin.getRelative(0,0,2);
            wool.setType(Material.WOOL,false);wood.setType(Material.WOOD,false);stone.setType(Material.ENDER_STONE,false);exposed.setType(Material.WOOL,false);
            for (int y=-1;y<=1;y++) origin.getRelative(1,y,0).setType(material,false);
            tntBlast(origin);
            check(wool.getType()==Material.WOOL && wood.getType()==Material.WOOD && stone.getType()==Material.ENDER_STONE,"glass must shield defence from TNT: "+material);
            check(exposed.getType()==Material.AIR,"glass must not protect unrelated exposed blocks");
            for (int y=-1;y<=1;y++) {
                check(origin.getRelative(1,y,0).getType()==material,"blast must preserve glass");handBreak(origin.getRelative(1,y,0));
            }
            tntBlast(origin);
            check(wool.getType()==Material.AIR && wood.getType()==Material.AIR && stone.getType()==Material.AIR,"removing glass must expose defence to TNT: "+material+" remaining="+wool.getType()+","+wood.getType()+","+stone.getType());
        }
        Block target=origin.getRelative(2,0,0),shield=origin.getRelative(1,0,0);
        target.setType(Material.WOOL,false);shield.setType(Material.STAINED_GLASS,false);
        Fireball ball=a.launchProjectile(Fireball.class);ball.teleport(origin.getLocation().add(.5,.5,.5));
        Bukkit.getPluginManager().callEvent(new ProjectileHitEvent(ball));
        check(target.getType()==Material.WOOL && shield.getType()==Material.STAINED_GLASS,"glass must shield against fireballs too");
        handBreak(shield);
        ball=a.launchProjectile(Fireball.class);ball.teleport(origin.getLocation().add(.5,.5,.5));
        Bukkit.getPluginManager().callEvent(new ProjectileHitEvent(ball));
        check(target.getType()==Material.AIR,"fireball must break exposed wool after glass is removed");
        match.giveLoadout(a,match.getKit());a.setVelocity(new org.bukkit.util.Vector());
        getLogger().info("MODES_TEST_GLASS_PASS original glass breaks by hand; four glass types shield wool/wood/endstone; exposed blocks break; TNT/fireballs preserve shield; removing shield exposes defence");
    }
    void handBreak(Block glass) {
        a.getInventory().setHeldItemSlot(8);a.getInventory().setItem(8,null);
        BlockBreakEvent event=new BlockBreakEvent(glass,a);Bukkit.getPluginManager().callEvent(event);
        check(!event.isCancelled(),"glass must be breakable with empty hand: "+glass.getType());
        glass.setType(Material.AIR,false); // Apply the server's normal block-break action after event approval.
    }
    void tntBlast(Block origin) {
        match.giveLoadout(a,match.getKit());a.getInventory().setHeldItemSlot(4);
        Block floor=origin.getRelative(0,-1,0);floor.setType(Material.SNOW_BLOCK,false);
        Bukkit.getPluginManager().callEvent(new PlayerInteractEvent(a,Action.RIGHT_CLICK_BLOCK,a.getItemInHand(),floor,BlockFace.UP));
        org.bukkit.entity.TNTPrimed tnt=a.getWorld().getEntitiesByClass(org.bukkit.entity.TNTPrimed.class).stream().filter(e -> !e.isDead()).findFirst().orElse(null);
        check(tnt!=null && tnt.hasMetadata("APEX_MODE_EXPLOSIVE"),"fixture TNT not tracked");
        Bukkit.getPluginManager().callEvent(new org.bukkit.event.entity.ExplosionPrimeEvent(tnt,4,false));
    }
    void fireballPhysics() {
        originalBed = new Location(Bukkit.getWorld("build_fireballfight"), 11,81,-107);
        check(originalBed.getBlock().getType() == Material.BED_BLOCK, "source bed missing");
        // Verify real right-click launching, wool explosion, and self knockback.
        a.getInventory().setHeldItemSlot(3);
        Bukkit.getPluginManager().callEvent(new PlayerInteractEvent(a, Action.RIGHT_CLICK_AIR, a.getItemInHand(), null, BlockFace.SELF));
        Fireball ball = a.getWorld().getEntitiesByClass(Fireball.class).stream().filter(e -> !e.isDead()).findFirst().orElse(null);
        check(ball != null && a.getItemInHand().getAmount() == 4, "fireball launching/consumption");
        Location blast = a.getLocation().add(0,-.1,0);
        Block wool = blast.clone().add(0,0,1).getBlock(); wool.setType(Material.WOOL);
        ball.teleport(blast); Bukkit.getPluginManager().callEvent(new ProjectileHitEvent(ball)); ball.remove();
        check(wool.getType() == Material.AIR, "fireball did not break wool");
        after(3, () -> {
            check(a.getVelocity().getY()>.7,"fireball self-jump must launch upwards after vanilla explosion packet");
            a.setVelocity(new org.bukkit.util.Vector());
            a.setHealth(a.getMaxHealth());a.setNoDamageTicks(0);
            a.getInventory().setHeldItemSlot(4);
            Block ground=a.getLocation().clone().subtract(0,1,0).getBlock();
            Bukkit.getPluginManager().callEvent(new PlayerInteractEvent(a,Action.RIGHT_CLICK_BLOCK,a.getItemInHand(),ground,BlockFace.UP));
            org.bukkit.entity.TNTPrimed tnt=a.getWorld().getEntitiesByClass(org.bukkit.entity.TNTPrimed.class).stream().filter(e -> !e.isDead()).findFirst().orElse(null);
            check(tnt!=null && a.getItemInHand().getAmount()==1,"TNT right-click placement/consumption");
            check(tnt.hasMetadata("APEX_MODE_EXPLOSIVE"),"TNT must transfer to mode handler");
            double health=a.getHealth();
            Bukkit.getPluginManager().callEvent(new org.bukkit.event.entity.ExplosionPrimeEvent(tnt,4,false));
            until(() -> a.getHealth()<health, () -> {
                check(a.getHealth()>0,"single TNT must not instantly kill healthy player");
                after(2, () -> {
                check(a.getVelocity().getY()>.7,"TNT jump must launch upwards");
                match.handleDeath(a, EntityDamageEvent.DamageCause.VOID);
                after(120, this::fireballRespawn);
                });
            },100);
        });
    }
    void fireballRespawn() {
            check(!match.getParticipant(a).isBedBroken() && !match.getGamePlayer(a).isEliminated(), "death before bed eliminated player");
            check(a.getGameMode() == org.bukkit.GameMode.SURVIVAL && a.getLocation().distance(match.getArena().getPos1()) < 2, "bed respawn failed");
            check(a.getInventory().getItem(4).getType()==Material.TNT && a.getInventory().getItem(4).getAmount()==2,"TNT must replenish on respawn");
            Block bed = findBedNear(match.getArena().getPos2());
            Bukkit.getPluginManager().callEvent(new BlockBreakEvent(bed, a));
            check(match.getParticipant(b).isBedBroken(), "enemy bed did not break");
            check(originalBed.getBlock().getType() == Material.BED_BLOCK, "builder original changed");
            match.handleDeath(b, EntityDamageEvent.DamageCause.VOID);
            after(5, () -> {
                check(match.getGamePlayer(b).isEliminated() || match.canEndMatch(), "final kill did not eliminate");
                getLogger().info("MODES_TEST_FIREBALL_PASS two TNT, axe, efficiency I, fireball self-jump, TNT damage and jump, respawn kit, bed, final kill, original intact");
                until(() -> service(ProfileService.class).getProfile(a.getUniqueId()).getMatch() == null, () -> start("TheBridge", this::bridge), 400);
            });
    }
    Block findBedNear(Location center) {
        for (int x=-20;x<=20;x++) for (int z=-20;z<=20;z++) for (int y=-8;y<=4;y++) {
            Block block = center.clone().add(x,y,z).getBlock();
            if (block.getType() == Material.BED_BLOCK) return block;
        }
        throw new AssertionError("copied bed not found");
    }
    void bridge() {
        check(match instanceof BridgeMatch && ((RoundsMatch)match).getRounds() == 5, "bridge factory/five goals");
        match.handleDeath(a, EntityDamageEvent.DamageCause.VOID);
        after(3, () -> {
            check(match.getParticipant(b).getLeader().getData().getScore() == 0, "bridge death awarded a goal");
            check(match.getState() == MatchState.RUNNING && !match.getGamePlayer(a).isDead(), "bridge death ended round");
            check(a.getLocation().distance(match.getArena().getPos1()) < 2, "bridge respawn");
            service(dev.revere.alley.feature.combat.CombatService.class).setLastAttacker(a,b);
            a.setHealth(0);
            after(5, () -> {
                check(!a.isDead() && a.getHealth() == a.getMaxHealth(), "lethal combat death did not respawn");
                check(match.getParticipant(b).getLeader().getData().getScore() == 0, "lethal death awarded goal");
                a.setHealth(10);
                Bukkit.getPluginManager().callEvent(new org.bukkit.event.player.PlayerItemConsumeEvent(a, new org.bukkit.inventory.ItemStack(Material.GOLDEN_APPLE)));
                a.getInventory().remove(Material.ARROW);
                org.bukkit.entity.Arrow arrow=a.launchProjectile(org.bukkit.entity.Arrow.class);
                Bukkit.getPluginManager().callEvent(new org.bukkit.event.entity.EntityShootBowEvent(a, new org.bukkit.inventory.ItemStack(Material.BOW), arrow, 1));
                arrow.remove();
                after(105, () -> {
                    check(a.getHealth() == a.getMaxHealth(), "bridge apple did not heal fully");
                    check(a.getInventory().contains(Material.ARROW), "bridge arrow did not regenerate");
                    portal(((StandAloneArena)match.getArena()).getTeam1Portal());
                    check(match.getParticipant(a).getLeader().getData().getScore() == 0, "own portal goal");
                    goals=0; bridgeGoal();
                });
            });
        });
    }
    void portal(Location location) {
        a.teleport(location);
        PlayerPortalEvent event = new PlayerPortalEvent(a, location, a.getWorld().getSpawnLocation(), null);
        Bukkit.getPluginManager().callEvent(event);
        check(event.isCancelled(), "portal must not change dimensions");
    }
    void bridgeGoal() {
        portal(((StandAloneArena)match.getArena()).getTeam2Portal()); goals++;
        check(match.getParticipant(a).getLeader().getData().getScore() == goals, "enemy goal not counted exactly once");
        if (goals<5) until(() -> match.getState() == MatchState.RUNNING, this::bridgeGoal, 400);
        else {
            check(match.canEndMatch(), "bridge did not finish at five");
            getLogger().info("MODES_TEST_BRIDGE_PASS void and lethal deaths without goal, respawn, healing, arrow cooldown, countdown, own portal, five goals, finish");
            until(() -> service(ProfileService.class).getProfile(a.getUniqueId()).getMatch() == null, () -> {
                Arena copy=service(ArenaService.class).getRandomArena(service(KitService.class).getKit("FireballFight"));
                after(30, () -> {
                    check(findBedNear(copy.getPos2()).getType()==Material.BED_BLOCK, "next match did not restore beds");
                    getLogger().info("MODES_TEST_PASS queues, independent maps, kits, scoring, respawns, explosions, fresh beds");
                    Bukkit.shutdown();
                });
            },400);
        }
    }
}
