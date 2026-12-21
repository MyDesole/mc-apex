package ru.mcapex.kblab;
import java.util.*;import com.comphenix.protocol.*;import com.comphenix.protocol.events.*;import org.bukkit.World;import org.bukkit.Material;import org.bukkit.inventory.ItemStack;import org.bukkit.enchantments.Enchantment;import org.bukkit.*;import org.bukkit.command.*;import org.bukkit.entity.Player;import org.bukkit.plugin.java.JavaPlugin;import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;import net.minecraft.server.v1_8_R3.*;import com.windpvp.windspigot.knockback.*;import dev.cobblesword.nachospigot.knockback.KnockbackProfile;
public final class KnockbackProbe extends JavaPlugin implements org.bukkit.event.Listener {
 Player a,b;int seq;String active;
 public void onEnable(){ComboProfile.install();if(Bukkit.getPluginManager().isPluginEnabled("GrimAC"))GrimDebug.start(this);getCommand("kbprobe").setExecutor(this);Bukkit.getPluginManager().registerEvents(this,this);ProtocolLibrary.getProtocolManager().addPacketListener(new PacketAdapter(this,ListenerPriority.MONITOR,PacketType.Play.Client.USE_ENTITY){public void onPacketReceiving(PacketEvent e){getLogger().info("KB_INCOMING_ATTACK target="+e.getPacket().getIntegers().read(0)+" cancelled="+e.isCancelled());}});}
 @org.bukkit.event.EventHandler(priority=org.bukkit.event.EventPriority.MONITOR) public void damage(org.bukkit.event.entity.EntityDamageByEntityEvent e){if(e.getEntity()==b)getLogger().info("KB_CLIENT_DAMAGE "+seq+" cancelled="+e.isCancelled());}
 public boolean onCommand(CommandSender sender,Command command,String label,String[] args){try{
 a=Bukkit.getPlayerExact("KbLabA");b=Bukkit.getPlayerExact("KbLabB");if(a==null||b==null)throw new AssertionError("missing real TCP clients");
 if(args[0].equals("setup")){World w=a.getWorld();w.setPVP(true);w.setGameRuleValue("naturalRegeneration","false");w.setTime(6000);for(int x=80;x<=120;x++)for(int z=80;z<=120;z++)w.getBlockAt(x,64,z).setType(Material.STONE);for(Player p:Arrays.asList(a,b)){p.setGameMode(GameMode.SURVIVAL);p.setMaxHealth(2000);p.setHealth(2000);p.setFoodLevel(20);}getLogger().info("KB_SETUP_READY");return true;}
 String profile=args[1];String scenario=args[2];KnockbackProfile kb=KnockbackConfig.getKbProfileByName(profile.equals("tight")?"apex_combo_sync":profile.equals("control")?"apex_control_sync":profile.equals("current")?"current_ref":"vanilla_ref");if(kb==null)throw new AssertionError("YAML profile not loaded");
 KnobReset(kb);active=profile+"/"+scenario;int id=++seq;
 Bukkit.getScheduler().runTaskLater(this,()->{try{EntityPlayer attacker=((CraftPlayer)a).getHandle(),victim=((CraftPlayer)b).getHandle();victim.motX=0;victim.motY=scenario.equals("falling")?-.4:scenario.equals("rising")?.3:0;victim.motZ=scenario.equals("opposing")?-.2:scenario.equals("moving_away")?.2:0;
 victim.velocityChanged=false;victim.onGround=!scenario.equals("falling")&&!scenario.equals("rising");b.setHealth(2000);b.setNoDamageTicks(0);victim.invulnerableTicks=0;
 a.setItemInHand(new ItemStack(Material.AIR));if(scenario.equals("enchanted_held")){ItemStack stick=new ItemStack(Material.STICK);stick.addUnsafeEnchantment(Enchantment.KNOCKBACK,2);a.setItemInHand(stick);}
 attacker.setSprinting(!scenario.equals("standing"));attacker.setExtraKnockback(!scenario.equals("standing")&&!scenario.equals("held")&&!scenario.equals("enchanted_held"));
 if(args[0].equals("prepare")){getLogger().info("KB_READY "+id+" attacker="+attacker.getId()+" victim="+victim.getId()+" accurateD2="+attacker.distanceSqrdAccurate(victim)+" los="+attacker.hasLineOfSightAccurate(victim)+" posA="+a.getLocation()+" posB="+b.getLocation());return;}
 boolean before=attacker.isExtraKnockback();attacker.attack(victim);getLogger().info("KB_ROW "+id+" "+active+" damage="+(2000-b.getHealth())+" resetBefore="+before+" resetAfter="+attacker.isExtraKnockback());
 }catch(Throwable e){fail(e);}},4L);
 }catch(Throwable e){fail(e);}return true;}
 void KnobReset(KnockbackProfile kb){World w=a.getWorld();a.teleport(new Location(w,100.5,65,100.5,0,0));b.teleport(new Location(w,100.5,65,102.5,180,0));for(Player p:Arrays.asList(a,b)){EntityPlayer e=((CraftPlayer)p).getHandle();e.setKnockbackProfile(kb.getName().equals("apex_combo_sync")?null:kb);e.motX=e.motY=e.motZ=0;e.velocityChanged=false;p.setFireTicks(0);p.setFallDistance(0);}}
 void fail(Throwable e){getLogger().severe("KB_LAB_FAIL "+e);e.printStackTrace();}
}
