package net.techcable.tacospigot;

import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;

/** Protocol presence is published during plugin lifecycle changes, never by a packet thread. */
public final class CompatHacks {
    private static volatile Plugin protocolSupport;

    private CompatHacks() {}

    public static boolean hasProtocolSupport() {
        Plugin plugin = protocolSupport;
        return plugin != null && plugin.isEnabled();
    }

    public static void refreshProtocolSupport(PluginManager manager) {
        protocolSupport = manager.getPlugin("ProtocolSupport");
    }
}
