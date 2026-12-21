import com.mojang.authlib.GameProfile;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.event.NPCSpawnEvent;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.api.trait.trait.Spawned;
import net.minecraft.server.v1_8_R3.PacketPlayOutNamedEntitySpawn;
import net.minecraft.server.v1_8_R3.PacketPlayOutPlayerInfo;
import net.minecraft.server.v1_8_R3.PacketPlayOutPlayerInfo.EnumPlayerInfoAction;
import net.minecraft.server.v1_8_R3.PacketPlayOutPlayerInfo.PlayerInfoData;
import net.minecraft.server.v1_8_R3.WorldSettings;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

public final class ApexNpcVisibility extends JavaPlugin implements Listener {
    private static final String HANDLER = "apex_duels_npc_profile";
    private static final Set<String> LOBBIES = Set.of("world", "pr_lobby", "bw_lobby", "gemrush_lobby");
    private static final long EARLY_REMOVAL_WINDOW = TimeUnit.SECONDS.toNanos(3);
    private static final int MAX_RECENT_PROFILES = 256;
    private volatile Map<UUID, NpcProfile> profiles = Map.of();
    private final Map<UUID, Channel> channels = new HashMap<>();

    @Override public void onEnable() {
        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskTimer(this, this::refreshProfiles, 1, 20);
        Bukkit.getOnlinePlayers().forEach(this::attach);
    }

    @Override public void onDisable() {
        profiles = Map.of();
        channels.values().forEach(this::detach);
        channels.clear();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        attach(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Channel channel = channels.remove(event.getPlayer().getUniqueId());
        if (channel != null) detach(channel);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onNpcSpawn(NPCSpawnEvent event) {
        if (!Bukkit.isPrimaryThread()) return;
        NPC npc = event.getNPC();
        if (npc.getEntity() instanceof CraftPlayer player) {
            Map<UUID, NpcProfile> next = new HashMap<>(profiles);
            addProfile(next, npc, player);
            profiles = Map.copyOf(next);
        }
    }

    private void refreshProfiles() {
        Map<UUID, NpcProfile> next = new HashMap<>();
        for (NPC npc : CitizensAPI.getNPCRegistry()) {
            if (!npc.isSpawned()) restoreIfNeeded(npc);
            if (npc.isSpawned() && npc.getEntity() instanceof CraftPlayer player) addProfile(next, npc, player);
        }
        profiles = Map.copyOf(next);
    }

    private void restoreIfNeeded(NPC npc) {
        Location at = npc.getStoredLocation();
        if (at == null || !npc.getTrait(Spawned.class).shouldSpawn()) return;
        World world = at.getWorld();
        if (world == null || (!LOBBIES.contains(world.getName())
                && !("fastbridge".equals(world.getName()) && npc.data().has("apex-fastbridge-selector")))) return;
        if (!world.isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)) return;
        for (Player viewer : world.getPlayers()) {
            if (viewer.hasMetadata("NPC") || viewer.getLocation().distanceSquared(at) > 80 * 80) continue;
            if (npc.spawn(at)) getLogger().info("Restored NPC " + npc.getId() + " in " + world.getName());
            return;
        }
    }

    private void addProfile(Map<UUID, NpcProfile> destination, NPC npc, CraftPlayer player) {
        GameProfile source = player.getHandle().getProfile();
        GameProfile profile = new GameProfile(source.getId(), source.getName());
        profile.getProperties().putAll(source.getProperties());
        destination.put(profile.getId(), new NpcProfile(player.getEntityId(), profile,
                npc.data().get("removefromtablist", true)));
    }

    private void attach(Player player) {
        Channel channel = ((CraftPlayer) player).getHandle().playerConnection.networkManager.channel;
        if (channel == null) return;
        Channel prior = channels.put(player.getUniqueId(), channel);
        if (prior != null && prior != channel) detach(prior);
        channel.eventLoop().execute(() -> {
            if (channel.isOpen() && channel.pipeline().get("packet_handler") != null && channel.pipeline().get(HANDLER) == null) {
                channel.pipeline().addBefore("packet_handler", HANDLER, new ProfileBeforeSpawn());
            }
        });
    }

    private void detach(Channel channel) {
        channel.eventLoop().execute(() -> {
            if (channel.pipeline().get(HANDLER) != null) channel.pipeline().remove(HANDLER);
        });
    }

    private record NpcProfile(int entityId, GameProfile profile, boolean hideTab) {
        PacketPlayOutPlayerInfo packet(EnumPlayerInfoAction action) {
            PacketPlayOutPlayerInfo packet = new PacketPlayOutPlayerInfo();
            packet.setPlayerInfoAction(action);
            packet.getPlayersInfo().add(packet.new PlayerInfoData(profile, 0, WorldSettings.EnumGamemode.SURVIVAL, null));
            return packet;
        }
    }

    private record CachedProfile(GameProfile profile, long removedAt) {}

    private final class ProfileBeforeSpawn extends ChannelOutboundHandlerAdapter {
        private final Map<UUID, NpcProfile> protectedProfiles = new HashMap<>();
        private final Map<UUID, CachedProfile> recentProfiles = new LinkedHashMap<>();

        @Override public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) {
            if (message instanceof PacketPlayOutNamedEntitySpawn spawn) {
                protectSpawn(context, spawn);
            } else if (message instanceof PacketPlayOutPlayerInfo info) {
                if (info.getPlayerInfoAction() == EnumPlayerInfoAction.ADD_PLAYER) {
                    for (PlayerInfoData entry : info.getPlayersInfo()) remember(entry.a());
                } else if (info.getPlayerInfoAction() == EnumPlayerInfoAction.REMOVE_PLAYER) {
                    message = filterRemoval(info);
                    if (message == null) {
                        promise.trySuccess();
                        return;
                    }
                }
            }
            context.write(message, promise);
        }

        private void remember(GameProfile profile) {
            recentProfiles.remove(profile.getId());
            recentProfiles.put(profile.getId(), new CachedProfile(profile, 0));
            if (recentProfiles.size() > MAX_RECENT_PROFILES) recentProfiles.remove(recentProfiles.keySet().iterator().next());
        }

        private Object filterRemoval(PacketPlayOutPlayerInfo info) {
            long now = System.nanoTime();
            List<PlayerInfoData> kept = new ArrayList<>();
            for (PlayerInfoData entry : info.getPlayersInfo()) {
                UUID id = entry.a().getId();
                if (protectedProfiles.containsKey(id)) continue;
                CachedProfile cached = recentProfiles.get(id);
                if (cached != null) recentProfiles.put(id, new CachedProfile(cached.profile(), now));
                kept.add(entry);
            }
            if (kept.size() == info.getPlayersInfo().size()) return info;
            if (kept.isEmpty()) return null;
            PacketPlayOutPlayerInfo filtered = new PacketPlayOutPlayerInfo();
            filtered.setPlayerInfoAction(EnumPlayerInfoAction.REMOVE_PLAYER);
            filtered.getPlayersInfo().addAll(kept);
            return filtered;
        }

        private void protectSpawn(ChannelHandlerContext context, PacketPlayOutNamedEntitySpawn spawn) {
            UUID id = spawn.getUUID();
            NpcProfile known = profiles.get(id);
            if (known == null || known.entityId() != spawn.getEntityId()) {
                CachedProfile last = recentProfiles.get(id);
                if (last == null || last.removedAt() == 0 || System.nanoTime() - last.removedAt() > EARLY_REMOVAL_WINDOW) return;
                // Citizens can send add/remove before its first registry refresh.
                known = new NpcProfile(spawn.getEntityId(), last.profile(), true);
            }
            NpcProfile displayed = new NpcProfile(known.entityId(), known.profile(), known.hideTab());
            context.write(displayed.packet(EnumPlayerInfoAction.ADD_PLAYER), context.voidPromise());
            if (!displayed.hideTab()) return;
            protectedProfiles.put(id, displayed);
            context.executor().schedule(() -> {
                if (protectedProfiles.get(id) != displayed) return;
                protectedProfiles.remove(id);
                recentProfiles.remove(id);
                if (context.channel().isActive() && !context.isRemoved()) {
                    context.writeAndFlush(displayed.packet(EnumPlayerInfoAction.REMOVE_PLAYER));
                }
            }, 900, TimeUnit.MILLISECONDS);
        }
    }
}
