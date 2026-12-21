import net.techcable.tacospigot.CompatHacks;
import org.bukkit.plugin.java.JavaPlugin;

public final class FakeProtocolSupport extends JavaPlugin {
    static int starts;
    @Override public void onEnable() {
        if (!CompatHacks.hasProtocolSupport()) throw new AssertionError("Cache missing inside onEnable");
        starts++;
    }
}
