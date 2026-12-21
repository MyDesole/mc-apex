package ru.mcapex.chunkbudget;

import com.andrei1058.bedwars.arena.Arena;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

public final class ChunkBudget extends JavaPlugin implements org.bukkit.event.Listener {
    BudgetEngine engine;
    @Override public void onEnable() {
        engine = new BudgetEngine(() -> Arena.getArenas());
        getServer().getPluginManager().registerEvents(this,this);
        getServer().getScheduler().runTaskTimer(this, engine::tick, 1, 1);
    }
    @org.bukkit.event.EventHandler(priority=org.bukkit.event.EventPriority.MONITOR,ignoreCancelled=true)
    public void unload(org.bukkit.event.world.WorldUnloadEvent event) { engine.cancelWorld(event.getWorld()); }
    @Override public void onDisable() { if(engine!=null)engine.close(); }
    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("apex.bwchunks.admin")) return true;
        sender.sendMessage(engine.summary());
        return true;
    }
}
