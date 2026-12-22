import com.sun.tools.attach.VirtualMachine;
import java.lang.instrument.Instrumentation;
import java.nio.file.Files;
import java.nio.file.Path;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

public final class ApplyBedWarsShoutConfig {
    private static final String KEY = "shout-cmd-cooldown";

    public static void main(String[] args) throws Exception {
        VirtualMachine vm = VirtualMachine.attach(args[0]);
        try {
            vm.loadAgent(args[1], args[2]);
        } finally {
            vm.detach();
        }
    }

    public static void agentmain(String resultFile, Instrumentation instrumentation) {
        Plugin bedWars = Bukkit.getPluginManager().getPlugin("BedWars1058");
        if (bedWars == null || !bedWars.isEnabled()) {
            throw new IllegalStateException("BedWars1058 is unavailable");
        }
        Bukkit.getScheduler().runTask(bedWars, () -> {
            Path result = Path.of(resultFile);
            try {
                Files.writeString(result, apply(bedWars));
            } catch (Exception failure) {
                try {
                    Files.writeString(result, "ERROR " + failure + "\n");
                } catch (Exception writeFailure) {
                    failure.addSuppressed(writeFailure);
                }
                throw new IllegalStateException("Could not set BedWars chat cooldown", failure);
            }
        });
    }

    private static String apply(Plugin bedWars) throws Exception {
        ClassLoader loader = bedWars.getClass().getClassLoader();
        Class<?> bedWarsType = loader.loadClass("com.andrei1058.bedwars.BedWars");
        Object config = bedWarsType.getField("config").get(null);
        YamlConfiguration live = (YamlConfiguration) config.getClass().getMethod("getYml").invoke(config);
        int before = live.getInt(KEY);
        Path file = bedWars.getDataFolder().toPath().resolve("config.yml");
        if (YamlConfiguration.loadConfiguration(file.toFile()).getInt(KEY, -1) != 0) {
            throw new IllegalStateException("Expected zero cooldown in " + file);
        }

        live.set(KEY, 0);
        return "before=" + before + " live=" + live.getInt(KEY, -1) + " disk=0\n";
    }
}
