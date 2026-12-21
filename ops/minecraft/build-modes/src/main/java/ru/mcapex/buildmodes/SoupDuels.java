package ru.mcapex.buildmodes;

import dev.revere.alley.AlleyPlugin;
import dev.revere.alley.core.profile.*;
import dev.revere.alley.core.profile.enums.ProfileState;
import dev.revere.alley.feature.arena.*;
import dev.revere.alley.feature.kit.*;
import dev.revere.alley.feature.kit.setting.KitSetting;
import dev.revere.alley.feature.match.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.enchantments.Enchantment;
import java.util.*;

/** Classic instant soup healing, scoped strictly to Soup matches. */
final class SoupDuels implements Listener {
    private final BuildModes plugin;
    private Kit kit;
    SoupDuels(BuildModes plugin){this.plugin=plugin;}
    void start() {
        AlleyPlugin alley=AlleyPlugin.getInstance();KitService kits=alley.getService(KitService.class);
        ItemStack[] items=new ItemStack[36],armor=new ItemStack[4];
        items[0]=new ItemStack(Material.DIAMOND_SWORD);items[0].addEnchantment(Enchantment.DAMAGE_ALL,1);
        for(int i=1;i<36;i++) items[i]=new ItemStack(Material.MUSHROOM_SOUP);
        Material[] materials={Material.IRON_BOOTS,Material.IRON_LEGGINGS,Material.IRON_CHESTPLATE,Material.IRON_HELMET};
        for(int i=0;i<4;i++){armor[i]=new ItemStack(materials[i]);armor[i].addEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL,1);}
        kit=kits.getKit("Soup");if(kit==null){kits.createKit("Soup",items,armor,Material.MUSHROOM_SOUP);kit=kits.getKit("Soup");}
        kit.setItems(items);kit.setArmor(armor);kit.setIcon(Material.MUSHROOM_SOUP);kit.setDisplayName("Soup");
        kit.setDescription("Одна жизнь, Speed I. ПКМ супом лечит 3,5 сердца.");
        kit.setPotionEffects(Collections.singletonList(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.SPEED, Integer.MAX_VALUE, 0)));kit.setDisclaimer("");kit.setMenuTitle("§6§lSoup");kit.setEditable(false);
        Set<String> flags=new HashSet<>(Arrays.asList("Ranked","NoHunger","NoFallDamage","DenyMovement","HealthBar"));
        for(KitSetting setting:kit.getKitSettings()) setting.setEnabled(flags.contains(setting.getName()));
        ArenaService arenas=alley.getService(ArenaService.class);int bound=0;
        for(String name:new String[]{"Waves","Autumn"}) {
            Arena arena=arenas.getArenaByName(name);if(arena==null || !arena.isEnabled()) continue;
            if(!arena.getKits().contains("Soup")) arena.getKits().add("Soup");arenas.saveArena(arena);bound++;
        }
        if(bound==0) throw new IllegalStateException("Soup requires enabled Waves or Autumn arena");
        kit.setEnabled(true);kits.saveKit(kit);Bukkit.getPluginManager().registerEvents(this,plugin);
        plugin.getLogger().info("Soup готов: 35 супов, лечение 7 HP, арен: "+bound);
    }
    private Match match(Player player) {
        Profile profile=AlleyPlugin.getInstance().getService(ProfileService.class).getProfile(player.getUniqueId());
        Match match=profile==null?null:profile.getMatch();
        return profile!=null && profile.getState()==ProfileState.PLAYING && match!=null && match.getKit().getName().equals("Soup")?match:null;
    }
    private boolean active(Player player,Match match) {
        return match.getState()==MatchState.RUNNING && player.getGameMode()==GameMode.SURVIVAL
                && match.getGamePlayer(player)!=null && !match.getGamePlayer(player).isDead() && !match.getGamePlayer(player).isEliminated();
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void use(PlayerInteractEvent event) {
        if(event.getAction()!=Action.RIGHT_CLICK_AIR && event.getAction()!=Action.RIGHT_CLICK_BLOCK) return;
        Player player=event.getPlayer();Match match=match(player);if(match==null) return;
        ItemStack held=player.getItemInHand();if(held==null || held.getType()!=Material.MUSHROOM_SOUP) return;
        event.setCancelled(true);
        if(!active(player,match) || player.getHealth()>=player.getMaxHealth() || held.getAmount()!=1) return;
        EntityRegainHealthEvent heal=new EntityRegainHealthEvent(player,Math.min(7,player.getMaxHealth()-player.getHealth()),EntityRegainHealthEvent.RegainReason.CUSTOM);
        Bukkit.getPluginManager().callEvent(heal);
        if(heal.isCancelled() || heal.getAmount()<=0) return;
        player.setHealth(Math.min(player.getMaxHealth(),player.getHealth()+heal.getAmount()));
        player.setItemInHand(new ItemStack(Material.BOWL));player.updateInventory();
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void regen(EntityRegainHealthEvent event) {
        if(event.getEntity() instanceof Player && match((Player)event.getEntity())!=null
                && (event.getRegainReason()==EntityRegainHealthEvent.RegainReason.SATIATED || event.getRegainReason()==EntityRegainHealthEvent.RegainReason.REGEN)) event.setCancelled(true);
    }
    void stop(){if(kit!=null)kit.setEnabled(false);}
}
