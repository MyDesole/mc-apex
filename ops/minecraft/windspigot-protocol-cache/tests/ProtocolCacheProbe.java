import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import net.techcable.tacospigot.CompatHacks;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

public final class ProtocolCacheProbe extends JavaPlugin {
    @Override public void onEnable() {
        Bukkit.getScheduler().runTask(this, () -> {
            try {
                check();
                getLogger().info("PROTOCOL_CACHE_PASS lifecycle and packet thread without manager lock");
            } catch (Throwable failure) {
                getLogger().log(java.util.logging.Level.SEVERE, "PROTOCOL_CACHE_FAIL", failure);
            } finally { Bukkit.shutdown(); }
        });
    }

    private void check() throws Exception {
        PluginManager manager = Bukkit.getPluginManager();
        Plugin protocol = manager.getPlugin("ProtocolSupport");
        if (protocol == null) throw new AssertionError("Missing test fixture");
        same(manager);
        manager.disablePlugin(protocol);
        same(manager);
        if (CompatHacks.hasProtocolSupport()) throw new AssertionError("Disabled plugin cached enabled");
        manager.enablePlugin(protocol);
        same(manager);
        if (!CompatHacks.hasProtocolSupport()) throw new AssertionError("Enabled plugin cached disabled");

        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Throwable> error = new AtomicReference<>();
        Thread packet = new Thread(() -> {
            try {
                for (int n=0; n<1_000_000; n++) {
                    if (!CompatHacks.hasProtocolSupport()) throw new AssertionError("Lost presence");
                }
            } catch (Throwable failure) { error.set(failure); }
            finally { done.countDown(); }
        }, "protocol-cache-test-packet");
        packet.setDaemon(true);
        synchronized (manager) {
            packet.start();
            if (!done.await(2, TimeUnit.SECONDS)) throw new AssertionError("Packet thread waits for plugin manager lock");
        }
        if (error.get()!=null) throw new AssertionError(error.get());
        manager.clearPlugins();
        if (CompatHacks.hasProtocolSupport()) throw new AssertionError("Cleared plugin retained");
    }

    private void same(PluginManager manager) {
        if (CompatHacks.hasProtocolSupport()!=manager.isPluginEnabled("ProtocolSupport")) {
            throw new AssertionError("Lifecycle mismatch");
        }
    }
}
