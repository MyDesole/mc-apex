package ru.mcapex.buildmodes;
import dev.revere.alley.core.profile.ProfileService;
import dev.revere.alley.feature.arena.*;
import dev.revere.alley.feature.kit.*;
import dev.revere.alley.feature.match.*;
import dev.revere.alley.feature.match.model.*;
import dev.revere.alley.feature.match.model.internal.*;
import org.bukkit.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;

public final class BoxingSoupServerTest extends ModesServerTest {
    int hits;boolean cancel;
    @Override public void onEnable(){
        Bukkit.getPluginManager().registerEvent(EntityDamageByEntityEvent.class,new Listener(){},EventPriority.HIGHEST,(listener,event)->{if(cancel)((EntityDamageByEntityEvent)event).setCancelled(true);},this);
        until(()->Bukkit.getPlayerExact("ModesTestA")!=null && Bukkit.getPlayerExact("ModesTestB")!=null,()->{
            a=Bukkit.getPlayerExact("ModesTestA");b=Bukkit.getPlayerExact("ModesTestB");open("Boxing",this::boxing);
        },1000);
    }
    void open(String name,Runnable next){
        Kit kit=service(KitService.class).getKit(name);check(kit!=null && kit.isEnabled(),"enabled kit "+name);
        Arena arena=service(ArenaService.class).getRandomArena(kit);check(arena!=null,"arena "+name);
        service(MatchService.class).createAndStartMatch(kit,arena,new GameParticipant<>(new MatchGamePlayer(a.getUniqueId(),a.getName())),new GameParticipant<>(new MatchGamePlayer(b.getUniqueId(),b.getName())),false,false,false);
        match=service(ProfileService.class).getProfile(a.getUniqueId()).getMatch();match.setAffectStatistics(false);
        until(()->match.getState()==MatchState.RUNNING,next,400);
    }
    void boxing(){
        cancel=true;EntityDamageByEntityEvent rejected=new EntityDamageByEntityEvent(a,b,EntityDamageEvent.DamageCause.ENTITY_ATTACK,1);
        Bukkit.getPluginManager().callEvent(rejected);cancel=false;
        check(rejected.isCancelled() && match.getParticipant(a).getTeamHits()==0,"cancelled hit counted");
        hit();
    }
    void hit(){
        b.setNoDamageTicks(0);b.damage(1,a);hits++;
        check(match.getParticipant(a).getTeamHits()==hits,"accepted hit count "+hits);
        check(match.getFromAllGamePlayers(a).getData().getHits()==hits,"personal hits "+hits);
        check(a.getHealth()==20 && b.getHealth()==20,"boxing health");
        if(hits==100){
            check(match.getState()!=MatchState.RUNNING,"100 hits must finish");
            getLogger().info("BOXING_CHECK accepted=100 cancelled=0 burst=0 winner-at-100");
            until(()->service(ProfileService.class).getProfile(a.getUniqueId()).getMatch()==null && service(ProfileService.class).getProfile(b.getUniqueId()).getMatch()==null,()->open("Soup",this::soup),400);return;
        }
        for(int i=0;i<15;i++){
            b.setNoDamageTicks(0);b.damage(2+i,a);
        }
        check(match.getParticipant(a).getTeamHits()==hits,"burst added hits");
        after(11,this::hit);
    }
    void click(){Bukkit.getPluginManager().callEvent(new PlayerInteractEvent(a,Action.RIGHT_CLICK_AIR,a.getItemInHand(),null,null));}
    void soup(){
        check(a.hasPotionEffect(org.bukkit.potion.PotionEffectType.SPEED), "Soup Speed I");
        int soups=0;for(ItemStack item:a.getInventory().getContents())if(item!=null && item.getType()==Material.MUSHROOM_SOUP)soups+=item.getAmount();
        check(soups==35,"35 soups, got "+soups);
        check(a.getInventory().getItem(0).getType()==Material.DIAMOND_SWORD,"sword");
        check(a.getInventory().getHelmet().getType()==Material.IRON_HELMET,"iron armor");
        a.getInventory().setHeldItemSlot(1);a.setHealth(7);click();
        check(a.getHealth()==14 && a.getItemInHand().getType()==Material.BOWL,"soup heal and bowl");
        click();check(a.getHealth()==14,"bowl duplicate healed");
        a.getInventory().setHeldItemSlot(2);click();check(a.getHealth()==20,"heal cap");
        a.getInventory().setHeldItemSlot(3);click();check(a.getItemInHand().getType()==Material.MUSHROOM_SOUP,"full health consumed soup");
        EntityRegainHealthEvent regen=new EntityRegainHealthEvent(a,1,EntityRegainHealthEvent.RegainReason.SATIATED);Bukkit.getPluginManager().callEvent(regen);check(regen.isCancelled(),"natural regen");
        org.bukkit.entity.Item bowl=a.getWorld().dropItem(a.getLocation(),new ItemStack(Material.BOWL));PlayerDropItemEvent drop=new PlayerDropItemEvent(a,bowl);Bukkit.getPluginManager().callEvent(drop);check(drop.isCancelled(),"drop blocked");bowl.remove();
        a.setNoDamageTicks(0);a.damage(2,b);check(a.getHealth()<20,"nonboxing damage suppressed");
        match.handleDeath(a,EntityDamageEvent.DamageCause.ENTITY_ATTACK);
        until(()->service(ProfileService.class).getProfile(a.getUniqueId()).getMatch()==null && service(ProfileService.class).getProfile(b.getUniqueId()).getMatch()==null,()->{
            getLogger().info("SOUP_CHECK inventory heal bowl full-health regen damage match-cleanup passed");getLogger().info("BOXING_SOUP_TEST_PASS");Bukkit.shutdown();
        },400);
    }
}
