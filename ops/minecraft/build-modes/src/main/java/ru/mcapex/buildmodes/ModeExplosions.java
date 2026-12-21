package ru.mcapex.buildmodes;

import dev.revere.alley.AlleyPlugin;
import dev.revere.alley.core.profile.Profile;
import dev.revere.alley.core.profile.ProfileService;
import dev.revere.alley.core.profile.enums.ProfileState;
import dev.revere.alley.feature.combat.CombatService;
import dev.revere.alley.feature.match.Match;
import dev.revere.alley.feature.match.MatchState;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.metadata.MetadataValue;
import org.bukkit.util.Vector;
import org.bukkit.craftbukkit.v1_8_R3.CraftWorld;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftEntity;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Custom explosions are scoped to FireballFight; other Alley modes retain their listeners. */
public final class ModeExplosions implements Listener {
    private static final String KEY = "APEX_MODE_EXPLOSIVE";
    private final BuildModes plugin;
    private final Set<Entity> entities = new HashSet<>();

    ModeExplosions(BuildModes plugin) { this.plugin = plugin; }
    private static final class Source {
        final FireballMatch match;
        final UUID owner;
        final boolean tnt;
        boolean detonated;
        Location center;
        final Map<Player,Vector> impulses = new HashMap<>();
        Source(FireballMatch match, Player player, boolean tnt) { this.match=match;owner=player.getUniqueId();this.tnt=tnt; }
    }
    private FireballMatch match(Player player) {
        Profile profile=AlleyPlugin.getInstance().getService(ProfileService.class).getProfile(player.getUniqueId());
        return profile != null && profile.getState() == ProfileState.PLAYING && profile.getMatch() instanceof FireballMatch
                ? (FireballMatch)profile.getMatch() : null;
    }
    private Source source(Entity entity) {
        for (MetadataValue value : entity.getMetadata(KEY)) if (value.getOwningPlugin()==plugin) return (Source)value.value();
        return null;
    }
    private void track(Entity entity, Source source) {
        entity.setMetadata(KEY,new FixedMetadataValue(plugin,source));entities.add(entity);
        Bukkit.getScheduler().runTaskLater(plugin, () -> { entities.remove(entity);entity.remove(); },200L);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void onLaunch(ProjectileLaunchEvent event) {
        if (!(event.getEntity() instanceof Fireball) || !(event.getEntity().getShooter() instanceof Player)) return;
        Player player=(Player)event.getEntity().getShooter();FireballMatch match=match(player);
        if (match!=null) track(event.getEntity(),new Source(match,player,false));
    }
    @EventHandler(priority=EventPriority.MONITOR)
    public void onTntPlace(PlayerInteractEvent event) {
        if (event.getAction()!=Action.RIGHT_CLICK_BLOCK || event.getClickedBlock()==null
                || event.getItem()==null || event.getItem().getType()!=Material.TNT) return;
        FireballMatch match=match(event.getPlayer());if (match==null) return;
        Location target=event.getClickedBlock().getRelative(event.getBlockFace()).getLocation().add(.5,0,.5);
        for (Entity entity: target.getWorld().getNearbyEntities(target,.3,.3,.3)) {
            if (!(entity instanceof TNTPrimed) || !entity.hasMetadata("PRACTICE_TNT") || source(entity)!=null) continue;
            // Native Alley consumes/spawns the TNT; our handler owns its blast from this point.
            entity.removeMetadata("PRACTICE_TNT",AlleyPlugin.getInstance());
            track(entity,new Source(match,event.getPlayer(),true));
        }
    }
    @EventHandler(priority=EventPriority.LOWEST)
    public void onHit(ProjectileHitEvent event) {
        Source source=source(event.getEntity());if (source==null) return;
        // Keep the shooter while flying (Minecraft excludes its owner from collisions), then
        // remove it here so Alley's legacy hit handler cannot apply a second explosion.
        event.getEntity().setShooter(null);
        detonate(event.getEntity(),source);
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void onPrime(ExplosionPrimeEvent event) {
        Source source=source(event.getEntity());if (source==null) return;
        event.setCancelled(true);detonate(event.getEntity(),source);
    }
    @EventHandler(priority=EventPriority.LOWEST)
    public void onDirectHit(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Fireball && source(event.getDamager())!=null
                && event.getCause()!=EntityDamageEvent.DamageCause.ENTITY_EXPLOSION) event.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent event) {
        if (!(event instanceof EntityDamageByEntityEvent) || !(event.getEntity() instanceof Player)
                || (event.getCause()!=EntityDamageEvent.DamageCause.BLOCK_EXPLOSION
                && event.getCause()!=EntityDamageEvent.DamageCause.ENTITY_EXPLOSION)) return;
        Source active=source(((EntityDamageByEntityEvent)event).getDamager());
        if (active==null || !active.detonated) return;
        Player player=(Player)event.getEntity();
        if (!eligible(player,active.match)) { event.setCancelled(true);return; }
        double distance=player.getLocation().add(0,.9,0).distance(active.center);
        double radius=4.0;
        double maximum=active.tnt ? 8.0 : 2.0;
        event.setDamage(Math.max(0,maximum*(1-distance/radius)));
        // WindSpigot may deliver damage/vanilla knockback several ticks after createExplosion.
        // Reapply our impulse after that callback as well, using entity identity rather than time.
        Bukkit.getScheduler().runTask(plugin, () -> {
            Vector impulse=active.impulses.get(player);
            if (impulse!=null && eligible(player,active.match)) player.setVelocity(impulse);
        });
    }
    private boolean eligible(Player player, Match match) {
        return player.isOnline() && match(player)==match && match.getState()==MatchState.RUNNING
                && player.getGameMode()==GameMode.SURVIVAL && match.getGamePlayer(player)!=null
                && !match.getGamePlayer(player).isDead() && !match.getGamePlayer(player).isEliminated();
    }
    private void detonate(Entity entity, Source source) {
        if (source.detonated) return;
        source.detonated=true;entities.remove(entity);
        Location center=entity.getLocation();source.center=center;entity.remove();
        if (source.match.getState()!=MatchState.RUNNING) return;
        Player owner=Bukkit.getPlayer(source.owner);
        Map<Player,Vector> velocity=new HashMap<>();
        Map<Player,Vector> outsiders=new HashMap<>();
        for (Entity nearby:center.getWorld().getNearbyEntities(center,5,5,5)) {
            if (!(nearby instanceof Player)) continue;
            Player player=(Player)nearby;
            if (!eligible(player,source.match)) { outsiders.put(player,player.getVelocity());continue; }
            Vector delta=player.getLocation().add(0,.9,0).toVector().subtract(center.toVector());
            double distance=delta.length();if (distance>5) continue;
            double falloff=1-distance/5;
            Vector horizontal=delta.clone().setY(0);
            if (horizontal.lengthSquared()<.000001) {
                double yaw=Math.toRadians(player.getLocation().getYaw());horizontal=new Vector(-Math.sin(yaw),0,Math.cos(yaw));
            }
            Vector impulse=horizontal.normalize().multiply((source.tnt?1.6:1.4)*falloff);
            impulse.setY((source.tnt?1.25:1.15)*Math.sqrt(falloff));velocity.put(player,impulse);
            source.impulses.put(player,impulse);
            if (owner!=null && player!=owner && !source.match.isInSameTeam(owner,player)) {
                AlleyPlugin.getInstance().getService(CombatService.class).setLastAttacker(player,owner);
            }
        }
        // Vanilla produces normal explosion damage events and armor calculations. Block damage
        // is handled separately, so beds and scenery outside the arena cannot be destroyed.
        ((CraftWorld)center.getWorld()).getHandle().createExplosion(((CraftEntity)entity).getHandle(),
                center.getX(),center.getY(),center.getZ(),2.0f,false,false);
        breakBlocks(source.match,center,source.tnt);
        // Send velocity after the vanilla explosion packet, which otherwise overwrites self KB.
        Bukkit.getScheduler().runTask(plugin, () -> {
            velocity.forEach((player,impulse) -> {
                if (eligible(player,source.match)) { player.setFallDistance(0);player.setVelocity(impulse); }
            });
            outsiders.forEach((player,before) -> { if (player.isOnline() && !eligible(player,source.match)) player.setVelocity(before); });
        });
    }
    private void breakBlocks(Match match,Location center,boolean tnt) {
        Location min=match.getArena().getMinimum(),max=match.getArena().getMaximum();
        for (int x=-3;x<=3;x++) for (int y=-3;y<=3;y++) for (int z=-3;z<=3;z++) {
            if (x*x+y*y+z*z>9) continue;
            Block block=center.clone().add(x,y,z).getBlock();Location at=block.getLocation();
            if (at.getX()<min.getX() || at.getX()>max.getX() || at.getY()<min.getY() || at.getY()>max.getY()
                    || at.getZ()<min.getZ() || at.getZ()>max.getZ()) continue;
            Material material=block.getType();
            if (material!=Material.WOOL && !(tnt && (material==Material.WOOD || material==Material.ENDER_STONE))) continue;
            if (DefenceGlass.shields(center,block)) continue;
            match.addBlockToBrokenBlocksMap(block.getState(),at);block.setType(Material.AIR,false);
        }
    }
    void stop() { for (Entity entity:new ArrayList<>(entities)) entity.remove();entities.clear(); }
}
