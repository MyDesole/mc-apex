import com.sun.tools.attach.VirtualMachine;
import java.io.File;
import java.lang.instrument.Instrumentation;
import java.nio.file.Files;
import java.nio.file.Path;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

public final class LoadCombatWindow {
    public static void main(String[] args) throws Exception {
        VirtualMachine vm = VirtualMachine.attach(args[0]);
        try {
            vm.loadAgent(args[1], args[2]);
        } finally {
            vm.detach();
        }
    }

    public static void agentmain(String directory, Instrumentation instrumentation) {
        Plugin host = Bukkit.getPluginManager().getPlugin("ApexPvpAudit");
        if (host == null || !host.isEnabled()) throw new IllegalStateException("ApexPvpAudit is unavailable");
        Bukkit.getScheduler().runTask(host, () -> {
            Path status = Path.of(directory, "load-status");
            try {
                Plugin existing = Bukkit.getPluginManager().getPlugin("ApexCombatTrace");
                if (existing == null) {
                    Plugin loaded = Bukkit.getPluginManager().loadPlugin(new File("plugins/ApexCombatTrace.jar"));
                    loaded.onLoad();
                    Bukkit.getPluginManager().enablePlugin(loaded);
                    existing = loaded;
                }
                if (!existing.isEnabled()) throw new IllegalStateException("ApexCombatTrace did not enable");
                Files.writeString(status, "enabled\n");
            } catch (Exception failure) {
                host.getLogger().log(java.util.logging.Level.SEVERE, "Could not load combat recording", failure);
            }
        });
    }
}
