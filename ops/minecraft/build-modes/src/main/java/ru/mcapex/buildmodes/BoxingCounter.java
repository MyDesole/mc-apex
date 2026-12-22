package ru.mcapex.buildmodes;

import dev.revere.alley.AlleyPlugin;
import dev.revere.alley.core.profile.Profile;
import dev.revere.alley.core.profile.ProfileService;
import dev.revere.alley.core.profile.enums.ProfileState;
import dev.revere.alley.feature.match.Match;
import dev.revere.alley.feature.match.MatchState;
import dev.revere.alley.feature.match.model.GameParticipant;
import dev.revere.alley.feature.match.model.internal.MatchGamePlayer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.plugin.*;
import java.util.*;

/** Count accepted melee contacts once per victim's normal ten-tick hit window. */
final class BoxingCounter implements Listener {
    private final BuildModes plugin;
    private final ProfileService profiles;
    private final Map<UUID,Stamp> last=new HashMap<>();
    private final List<NativeHandler> replaced=new ArrayList<>();
    private long tick;
    private boolean active=true;
    private static final class Stamp { final Match match;final long tick;Stamp(Match match,long tick){this.match=match;this.tick=tick;} }
    BoxingCounter(BuildModes plugin) {this.plugin=plugin;profiles=AlleyPlugin.getInstance().getService(ProfileService.class);}
    void start() {
        Bukkit.getPluginManager().registerEvents(this,plugin);
        HandlerList handlers=EntityDamageEvent.getHandlerList();
        RegisteredListener[] original=handlers.getRegisteredListeners();
        // Rebuild in the same order, preserving priorities and all unrelated handlers.
        for(RegisteredListener listener:original) handlers.unregister(listener);
        int boxingHandlers = 0;
        for (RegisteredListener listener : original) {
            String type = listener.getListener().getClass().getName();
            boolean isMatchDamage = type.equals("dev.revere.alley.feature.match.listener.types.MatchDamageListener");
            boolean handlesBoxing = isMatchDamage && listener.getPriority() == EventPriority.NORMAL;
            boolean loadsCombatProfile = isMatchDamage
                    || type.equals("dev.revere.alley.feature.ffa.listener.FFADamageListener")
                    || type.equals("dev.revere.alley.core.profile.listener.ProfileListener")
                    || type.equals("dev.revere.alley.feature.match.snapshot.listener.SnapshotListener")
                    || type.equals("dev.revere.alley.feature.abilities.types.Scrambler")
                    || type.equals("dev.revere.alley.feature.abilities.types.EffectDisabler")
                    || type.equals("dev.revere.alley.feature.abilities.types.AntiTrapper");
            if (listener.getPlugin() == AlleyPlugin.getInstance() && loadsCombatProfile) {
                NativeHandler replacement = new NativeHandler(listener, handlers, handlesBoxing);
                replaced.add(replacement);
                handlers.register(replacement);
                if (handlesBoxing) boxingHandlers++;
            } else {
                handlers.register(listener);
            }
        }
        if (boxingHandlers != 2) throw new IllegalStateException("Unexpected Alley damage handlers: " + boxingHandlers);
        Bukkit.getScheduler().runTaskTimer(plugin,() -> {
            tick++;
            if(tick%20==0) last.entrySet().removeIf(entry -> {
                Profile profile=profiles.getProfiles().get(entry.getKey());
                return profile==null || profile.getMatch()!=entry.getValue().match;
            });
        },1,1);
    }
    private boolean isUntrackedNpc(org.bukkit.entity.Entity entity) {
        return entity instanceof Player && entity.hasMetadata("NPC")
                && !profiles.getProfiles().containsKey(entity.getUniqueId());
    }
    private Match boxing(Player player) {
        Profile profile=profiles.getProfile(player.getUniqueId());
        Match match=profile==null?null:profile.getMatch();
        return match!=null && match.getKit().isSettingEnabled("Boxing")?match:null;
    }
    private boolean valid(Player player,Match match) {
        Profile profile=profiles.getProfile(player.getUniqueId());MatchGamePlayer gp=match.getGamePlayer(player);
        return profile!=null && profile.getState()==ProfileState.PLAYING && profile.getMatch()==match
                && match.getState()==MatchState.RUNNING && gp!=null && !gp.isDead() && !gp.isEliminated();
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void validate(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player) || isUntrackedNpc(event.getEntity())) return;
        Player victim=(Player)event.getEntity();Match match=boxing(victim);if(match==null) return;
        event.setDamage(0);
        if(!(event.getDamager() instanceof Player) || event.getCause()!=EntityDamageEvent.DamageCause.ENTITY_ATTACK) {event.setCancelled(true);return;}
        Player attacker=(Player)event.getDamager();
        if(isUntrackedNpc(attacker) || !valid(victim,match) || !valid(attacker,match) || attacker==victim || match.isInSameTeam(attacker,victim)) event.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void count(EntityDamageByEntityEvent event) {
        if(!(event.getEntity() instanceof Player) || !(event.getDamager() instanceof Player)
                || event.getCause()!=EntityDamageEvent.DamageCause.ENTITY_ATTACK
                || isUntrackedNpc(event.getEntity()) || isUntrackedNpc(event.getDamager())) return;
        Player victim=(Player)event.getEntity(),attacker=(Player)event.getDamager();Match match=boxing(victim);
        if(match==null || !valid(victim,match) || !valid(attacker,match) || attacker==victim || match.isInSameTeam(attacker,victim)) return;
        Stamp stamp=last.get(victim.getUniqueId());
        if(victim.getNoDamageTicks()>victim.getMaximumNoDamageTicks()/2 || stamp!=null && stamp.match==match && tick-stamp.tick<10) return;
        last.put(victim.getUniqueId(),new Stamp(match,tick));
        MatchGamePlayer a=match.getGamePlayer(attacker),v=match.getGamePlayer(victim);
        a.getData().handleAttack();v.getData().resetCombo();
        GameParticipant<MatchGamePlayer> team=match.getParticipant(attacker),opponent=match.getParticipant(victim);
        team.setTeamHits(team.getTeamHits()+1);
        int size=match.getParticipants().stream().mapToInt(p -> p.getPlayers().size()).filter(n -> n>0).min().orElse(1);
        if(team.getTeamHits()>=size*100) for(MatchGamePlayer player:new ArrayList<>(opponent.getPlayers())) {
            match.handleDeath(player.getTeamPlayer(),EntityDamageEvent.DamageCause.ENTITY_ATTACK);
        }
    }
    void stop() {
        active=false;last.clear();
        for(NativeHandler replacement:replaced) {
            if(Arrays.asList(replacement.handlers.getRegisteredListeners()).contains(replacement)) {
                replacement.handlers.unregister(replacement);replacement.handlers.register(replacement.inner);
            }
        }
    }
    private final class NativeHandler extends RegisteredListener {
        final RegisteredListener inner;
        final HandlerList handlers;
        final boolean handlesBoxing;
        NativeHandler(RegisteredListener inner, HandlerList handlers, boolean handlesBoxing) {
            super(inner.getListener(), null, inner.getPriority(), inner.getPlugin(), inner.isIgnoringCancelled());
            this.inner = inner;
            this.handlers = handlers;
            this.handlesBoxing = handlesBoxing;
        }
        @Override public void callEvent(Event event) throws EventException {
            if (active && event instanceof EntityDamageEvent) {
                EntityDamageEvent damage = (EntityDamageEvent) event;
                if (isUntrackedNpc(damage.getEntity())) return;
                if (damage instanceof EntityDamageByEntityEvent) {
                    EntityDamageByEntityEvent attack = (EntityDamageByEntityEvent) damage;
                    if (isUntrackedNpc(attack.getDamager())) return;
                    if (handlesBoxing && attack.getEntity() instanceof Player
                            && boxing((Player) attack.getEntity()) != null) return;
                }
            }
            inner.callEvent(event);
        }
    }
}
