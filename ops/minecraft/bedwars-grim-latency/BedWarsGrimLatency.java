package ru.mcapex.bedwars;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.player.GrimPlayer;
import com.andrei1058.bedwars.api.arena.GameState;
import com.andrei1058.bedwars.api.arena.IArena;
import com.andrei1058.bedwars.arena.Arena;
import io.netty.channel.Channel;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public final class BedWarsGrimLatency extends JavaPlugin {
    private static final int SCAN_TICKS = 10;
    private static final int REFRESH_SCANS = 10;
    private static final Set<String> SCOPED_CHECKS = Set.of("Simulation", "Knockback", "TimerA", "GroundSpoof");
    private final Map<UUID, GrimPlayer> applied = new HashMap<>();
    private Map<String, Double> overrides;
    private ConfigManager original;
    private ConfigManager bedWars;
    private BukkitTask scan;
    private int scans;

    @Override public void onEnable() {
        saveDefaultConfig();
        Map<String, Double> configured = new HashMap<>();
        for (String section : SCOPED_CHECKS) {
            var settings = getConfig().getConfigurationSection(section);
            if (settings == null) continue;
            for (String key : settings.getKeys(false)) {
                double value = settings.getDouble(key, Double.NaN);
                if (!Double.isFinite(value) || value <= 0) throw new IllegalArgumentException(section + "." + key);
                configured.put(section + "." + key, value);
            }
        }
        overrides = Map.copyOf(configured);
        scan = getServer().getScheduler().runTaskTimer(this, this::updateProfiles, 1, SCAN_TICKS);
    }

    @Override public void onDisable() {
        if (scan != null) scan.cancel();
        ConfigManager defaults = GrimAPI.INSTANCE.getConfigManager().getConfig();
        for (GrimPlayer user : applied.values()) setProfile(user, defaults);
        applied.clear();
    }

    private void updateProfiles() {
        ConfigManager defaults = GrimAPI.INSTANCE.getConfigManager().getConfig();
        boolean reload = original != defaults;
        if (reload) {
            original = defaults;
            bedWars = overlay(defaults, overrides);
        }
        // Grim can reload the same config object. Periodically reapply only to participants.
        boolean refresh = reload || ++scans % REFRESH_SCANS == 0;
        Set<UUID> playing = new HashSet<>();
        for (Player player : getServer().getOnlinePlayers()) {
            IArena arena = Arena.getArenaByPlayer(player);
            if (arena == null || arena.getWorld() != player.getWorld()
                    || arena.getStatus() != GameState.playing || arena.isSpectator(player)) continue;
            if (!(GrimAPI.INSTANCE.getExternalAPI().getGrimUser(player) instanceof GrimPlayer user)) continue;
            UUID id = player.getUniqueId();
            playing.add(id);
            if ((refresh || applied.get(id) != user) && setProfile(user, bedWars)) applied.put(id, user);
        }
        applied.entrySet().removeIf(entry -> {
            if (playing.contains(entry.getKey())) return false;
            setProfile(entry.getValue(), defaults);
            return true;
        });
    }

    private boolean setProfile(GrimPlayer user, ConfigManager config) {
        if (!(user.user.getChannel() instanceof Channel channel) || !channel.isOpen()) return false;
        channel.eventLoop().execute(() -> {
            for (var check : user.getChecks()) {
                String name = check.getConfigName();
                if (name != null && SCOPED_CHECKS.contains(name) && check instanceof Check configured) configured.reload(config);
            }
        });
        return true;
    }

    private static ConfigManager overlay(ConfigManager original, Map<String, Double> overrides) {
        return (ConfigManager) Proxy.newProxyInstance(ConfigManager.class.getClassLoader(),
                new Class<?>[] {ConfigManager.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getDoubleElse")) {
                        Double value = overrides.get((String) args[0]);
                        if (value != null) return value;
                    }
                    try {
                        return method.invoke(original, args);
                    } catch (InvocationTargetException failure) {
                        throw failure.getCause();
                    }
                });
    }
}
