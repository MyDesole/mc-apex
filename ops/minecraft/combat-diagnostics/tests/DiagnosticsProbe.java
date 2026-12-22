package ru.mcapex.diagnosticstest;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.*;

public final class DiagnosticsProbe extends JavaPlugin implements Listener {
    private String scene="";
    public void onEnable(){Bukkit.getPluginManager().registerEvents(this,this);}
    @EventHandler(priority=EventPriority.HIGH) public void damage(EntityDamageByEntityEvent e){
        if(scene.equals("cancel"))e.setCancelled(true);
        if(scene.equals("zero"))e.setDamage(0);
    }
    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){
        try{
            Player a=Bukkit.getPlayerExact("AuditA"),b=Bukkit.getPlayerExact("AuditB");
            if(args[0].equals("setup")){
                scene=args[1];World world=a.getWorld();world.setPVP(!scene.equals("pvp"));
                world.setDifficulty(Difficulty.NORMAL);
                for(int x=98;x<105;x++)for(int z=98;z<112;z++)world.getBlockAt(x,64,z).setType(Material.STONE);
                for(Player p:Arrays.asList(a,b)){
                    p.setGameMode(GameMode.SURVIVAL);p.setAllowFlight(true);p.setFlying(true);
                    p.setHealth(20);p.setNoDamageTicks(0);p.setFireTicks(0);
                    ((CraftPlayer)p).getHandle().invulnerableTicks=0;
                    ((CraftPlayer)p).getHandle().lastDamage=0;
                }
                a.teleport(new Location(world,100.5,65,100.5,0,0));
                b.teleport(new Location(world,100.5,65,scene.equals("reach")?109:102.5,180,0));
                if(scene.equals("spawn"))((CraftPlayer)b).getHandle().invulnerableTicks=100;
                if(scene.equals("window")){b.setNoDamageTicks(100);((CraftPlayer)b).getHandle().lastDamage=100;}
                getLogger().info("DIAG_READY "+scene+" "+b.getEntityId());
            }else if(args[0].equals("report")){
                getLogger().info("DIAG_RESULT "+args[1]+" health="+b.getHealth());
            }else if(args[0].equals("lag")){
                Thread.sleep(180);getLogger().info("DIAG_LAG_COMPLETE");
            }
        }catch(Throwable error){getLogger().severe("DIAG_TEST_FAIL "+error);}
        return true;
    }
}
