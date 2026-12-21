package ru.mcapex.reporttests;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
public final class ApexAuth extends JavaPlugin {
    private final Manager manager=new Manager();
    public static final class Manager {
        public boolean isAuthenticated(Player player) { return !player.getName().equals("ReportPending"); }
        public boolean bypasses(Player player) { return false; }
    }
}
