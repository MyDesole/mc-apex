import com.sun.tools.attach.VirtualMachine;
import java.io.InputStream;
import java.lang.instrument.ClassDefinition;
import java.lang.instrument.Instrumentation;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

public final class ActivateGeneratorSplit {
    private static final String ARENA_PACKAGE = "com.andrei1058.bedwars.arena.";

    public static void main(String[] args) throws Exception {
        VirtualMachine vm = VirtualMachine.attach(args[0]);
        try {
            vm.loadAgent(args[1], args[2]);
        } finally {
            vm.detach();
        }
    }

    public static void agentmain(String directory, Instrumentation instrumentation) {
        Plugin plugin = Bukkit.getPluginManager().getPlugin("BedWars1058");
        if (plugin == null || !plugin.isEnabled()) {
            throw new IllegalStateException("BedWars1058 is unavailable");
        }
        Path base = Path.of(directory);
        Bukkit.getScheduler().runTask(plugin, () -> {
            Path status = base.resolve("result/status");
            try {
                Files.writeString(status, "applying\n");
                activate(plugin, base.resolve("candidate.jar"), instrumentation);
                Files.writeString(status, "active\n");
            } catch (Exception | LinkageError failure) {
                try {
                    Files.writeString(status, "ERROR " + failure + "\n");
                } catch (Exception writeFailure) {
                    failure.addSuppressed(writeFailure);
                }
                throw new IllegalStateException("Could not activate BedWars generator split", failure);
            }
        });
    }

    private static void activate(Plugin plugin, Path candidate, Instrumentation instrumentation) throws Exception {
        ClassLoader loader = plugin.getClass().getClassLoader();
        Class<?> generator = loader.loadClass(ARENA_PACKAGE + "OreGenerator");
        if (!instrumentation.isModifiableClass(generator)) {
            throw new IllegalStateException("OreGenerator cannot be redefined");
        }
        try (ZipFile jar = new ZipFile(candidate.toFile())) {
            byte[] updatedGenerator = readClass(jar, "OreGenerator");
            byte[] updatedHook = readClass(jar, "GeneratorSplit");
            Class<?> hook;
            try {
                hook = Class.forName(ARENA_PACKAGE + "GeneratorSplit", false, loader);
            } catch (ClassNotFoundException absent) {
                MethodHandles.privateLookupIn(generator, MethodHandles.lookup()).defineClass(updatedHook);
                instrumentation.redefineClasses(new ClassDefinition(generator, updatedGenerator));
                return;
            }
            instrumentation.redefineClasses(
                    new ClassDefinition(generator, updatedGenerator),
                    new ClassDefinition(hook, updatedHook)
            );
        }
    }

    private static byte[] readClass(ZipFile jar, String name) throws Exception {
        ZipEntry entry = jar.getEntry(ARENA_PACKAGE.replace('.', '/') + name + ".class");
        if (entry == null) {
            throw new IllegalArgumentException("Class missing from candidate: " + name);
        }
        try (InputStream input = jar.getInputStream(entry)) {
            return input.readAllBytes();
        }
    }
}
