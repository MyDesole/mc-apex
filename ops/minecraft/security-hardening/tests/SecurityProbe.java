import dev.revere.alley.AlleyPlugin;
import dev.revere.alley.core.profile.*;
import dev.revere.alley.core.profile.enums.ProfileState;
import dev.revere.alley.feature.spawn.SpawnService;
import me.messageofdeath.CommandNPC.CommandNPC;
import me.messageofdeath.CommandNPC.Database.ClickType;
import me.messageofdeath.CommandNPC.NPCDataManager.*;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.event.NPCRightClickEvent;
import net.citizensnpcs.api.npc.NPC;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import java.lang.reflect.Field;
import java.util.*;

public final class SecurityProbe extends JavaPlugin implements CommandExecutor {
    int calls;
    boolean expectedOp;
    Player player;
    NPC npc;
    Profile profile;
    Location spawn;
    void check(boolean ok, String message) { if(!ok) throw new AssertionError(message); }
    void later(long ticks, Runnable action) {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            try { action.run(); } catch(Throwable t) { getLogger().log(java.util.logging.Level.SEVERE,"SECURITY_FAIL",t); Bukkit.shutdown(); }
        }, ticks);
    }
    @Override public void onEnable() {
        getCommand("securityprobe").setExecutor(this);
        new BukkitRunnable() {
            int retries;
            @Override public void run() {
                try {
                    player=Bukkit.getPlayerExact("SecurityGuest");
                    if(player!=null) {
                        profile=AlleyPlugin.getInstance().getService(ProfileService.class).getProfile(player.getUniqueId());
                        if(profile!=null) {cancel();begin();return;}
                    }
                    if(++retries>300)throw new AssertionError("test client/profile timeout");
                } catch(Throwable t) {cancel();getLogger().log(java.util.logging.Level.SEVERE,"SECURITY_FAIL",t);Bukkit.shutdown();}
            }
        }.runTaskTimer(this,20,5);
    }
    void begin() throws Exception {
        Field field=Bukkit.getServer().getClass().getDeclaredField("commandMap");field.setAccessible(true);
        org.bukkit.command.SimpleCommandMap map=(org.bukkit.command.SimpleCommandMap)field.get(Bukkit.getServer());
        for(String old:Arrays.asList("alley","apractice","aprac","practice","prac","hamza","emmy","remi","revere","alleyitems","alley:spawn","alley:leave"))
            check(map.getCommand(old)==null,"legacy command survives: "+old);
        check(map.getCommand("apexduels")!=null,"missing apexduels");
        check(map.getCommand("apexduels:spawn")!=null,"missing new namespace");
        check(map.getCommand("apexduels.items")!=null || map.getCommand("apexduels")!=null,"missing custom item root");
        player.setOp(false);check(!player.hasPermission("alley.admin"),"guest has admin");
        spawn=AlleyPlugin.getInstance().getService(SpawnService.class).getLocation();
        check(spawn!=null,"missing spawn");
        profile.setState(ProfileState.LOBBY);
        player.teleport(spawn.clone().add(40,0,0));player.chat("/spawn");
        check(player.getLocation().distanceSquared(spawn)<1,"public spawn did not teleport");
        check(!player.isOp(),"spawn gave OP");
        for(ProfileState state:Arrays.asList(ProfileState.PLAYING,ProfileState.FIGHTING_BOT,ProfileState.WAITING,ProfileState.PLAYING_EVENT)) {
            player.teleport(spawn.clone().add(40,0,0));profile.setState(state);player.chat("/spawn");
            check(profile.getState()==state && player.getLocation().distanceSquared(spawn)>100,"spawn bypassed "+state);
        }
        profile.setState(ProfileState.LOBBY);
        player.chat("/apexduels");player.chat("/apexduels reload");
        check(!player.isOp(),"admin command gave OP");
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(),"apexduels reload");
        npc=CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER,"SecurityNPC");
        check(npc.spawn(spawn.clone().add(2,0,0)),"NPC spawn");
        NPCCommand spawnCommand=new NPCCommand("spawn","noPerm",ClickType.BOTH,false,true,false,0,0);
        check(!spawnCommand.asOp(),"asOp still enabled");
        CommandNPC.getCommandManager().addNPCData(new NPCData(npc.getId(),spawnCommand));
        player.teleport(spawn.clone().add(40,0,0));
        Bukkit.getPluginManager().callEvent(new NPCRightClickEvent(npc,player));
        later(2,()->{
            check(player.getLocation().distanceSquared(spawn)<1,"NPC spawn failed");
            check(!player.isOp(),"NPC spawn gave OP");
            later(50,()->probe(false,()->later(50,()->probe(true,this::finish))));
        });
    }
    void probe(boolean op,Runnable next) {
        player.setOp(op);expectedOp=op;int before=calls;
        NPCData data=CommandNPC.getCommandManager().getNPCData(npc.getId());
        data.getCommands().clear();
        // Simulates legacy commands.yml with the OP bit still set.
        data.addCommand(new NPCCommand("securityprobe","noPerm",ClickType.BOTH,false,true,false,0,0));
        Bukkit.getPluginManager().callEvent(new NPCRightClickEvent(npc,player));
        check(calls==before+1,"NPC did not execute probe");
        check(player.isOp()==op,"NPC changed persistent OP state");
        next.run();
    }
    void finish() {
        player.setOp(false);
        npc.destroy();CommandNPC.getCommandManager().removeNPCData(npc.getId());
        getLogger().info("SECURITY_PASS commands renamed; public spawn; active states blocked; NPC OP disabled; existing OP preserved; console reload");
        Bukkit.shutdown();
    }
    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args) {
        check(sender instanceof Player,"probe sender");
        check(((Player)sender).isOp()==expectedOp,"OP leaked into NPC command execution");
        calls++;return true;
    }
}
