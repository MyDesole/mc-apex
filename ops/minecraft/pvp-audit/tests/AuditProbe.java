package ru.mcapex.pvptest;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.plugin.*;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.*;
public final class AuditProbe extends JavaPlugin implements Listener {
    private boolean cancel; private RegisteredListener[] original;
    @Override public void onEnable(){Bukkit.getPluginManager().registerEvents(this,this);}
    @EventHandler(priority=EventPriority.HIGH)public void damage(EntityDamageByEntityEvent e){if(cancel)e.setCancelled(true);}
    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){
        Player a=Bukkit.getPlayerExact("AuditA"),b=Bukkit.getPlayerExact("AuditB");
        try{
            if(args[0].equals("setup")){
                World w=a.getWorld();w.setPVP(true);
                for(int x=98;x<105;x++)for(int z=98;z<105;z++)w.getBlockAt(x,64,z).setType(Material.STONE);
                for(Player p:Arrays.asList(a,b)){p.setGameMode(GameMode.SURVIVAL);p.setAllowFlight(true);p.setFlying(true);p.setHealth(20);p.setNoDamageTicks(0);}
                a.teleport(new Location(w,100.5,65,100.5,0,0));b.teleport(new Location(w,100.5,65,102.5,180,0));
                original=EntityDamageEvent.getHandlerList().getRegisteredListeners();
                getLogger().info("AUDIT_SETUP "+a.getEntityId()+" "+b.getEntityId());
            }else if(args[0].equals("cancel")){cancel=true;}
            else if(args[0].equals("hit")){
                b.setNoDamageTicks(0);b.damage(2,a);
                getLogger().info("AUDIT_HIT health="+b.getHealth()+" cancelled="+cancel);
            }else if(args[0].equals("lag")){Thread.sleep(100);}
            else if(args[0].equals("verify")){
                RegisteredListener[] current=EntityDamageEvent.getHandlerList().getRegisteredListeners();
                if(current.length!=original.length)throw new AssertionError("listener count");
                for(int i=0;i<current.length;i++)if(current[i]!=original[i])throw new AssertionError("listener order "+i);
                getLogger().info("AUDIT_RESTORE_PASS");
            }
        }catch(Throwable error){getLogger().severe("AUDIT_TEST_FAIL "+error);}
        return true;
    }
}
