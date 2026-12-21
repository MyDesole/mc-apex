import com.mojang.authlib.GameProfile;
import io.netty.channel.ChannelHandler;
import io.netty.channel.embedded.EmbeddedChannel;
import java.lang.reflect.Constructor;
import java.util.UUID;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.event.DespawnReason;
import net.citizensnpcs.api.npc.NPC;
import net.minecraft.server.v1_8_R3.PacketPlayOutNamedEntitySpawn;
import net.minecraft.server.v1_8_R3.PacketPlayOutPlayerInfo;
import net.minecraft.server.v1_8_R3.PacketPlayOutPlayerInfo.EnumPlayerInfoAction;
import net.minecraft.server.v1_8_R3.WorldSettings;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.EntityType;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

public final class NpcVisibilityCheck extends JavaPlugin implements Listener {
    @Override public void onEnable() {
        Bukkit.getPluginManager().registerEvents(this, this);
    }

    private void check(boolean passed, String message) {
        if (!passed) throw new AssertionError(message);
    }

    @EventHandler public void join(PlayerJoinEvent event) {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            try {
                testEarlyRemoval();
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException(failure);
            }
            Location at = event.getPlayer().getLocation().clone().add(3, 0, 0);
            NPC npc = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER, "RecoveryTest");
            check(npc.spawn(at), "Initial Citizens spawn");
            check(npc.despawn(DespawnReason.PLUGIN) && !npc.isSpawned(), "Forced disappearance");
            Bukkit.getScheduler().runTaskLater(this, () -> {
                check(npc.isSpawned(), "Nearby NPC recovered after despawn");
                npc.getOwningRegistry().deregister(npc);
                getLogger().info("NPC_VISIBILITY_PASS");
            }, 45);
        }, 12);
    }

    private void testEarlyRemoval() throws ReflectiveOperationException {
        Plugin plugin = Bukkit.getPluginManager().getPlugin("ApexNpcVisibility");
        Class<?> handler = Class.forName("ApexNpcVisibility$ProfileBeforeSpawn", true, plugin.getClass().getClassLoader());
        Constructor<?> constructor = handler.getDeclaredConstructor(plugin.getClass());
        constructor.setAccessible(true);
        EmbeddedChannel channel = new EmbeddedChannel((ChannelHandler) constructor.newInstance(plugin));
        try {
            GameProfile profile = new GameProfile(UUID.randomUUID(), "EarlyNpc");
            channel.writeOutbound(info(profile, EnumPlayerInfoAction.ADD_PLAYER));
            channel.writeOutbound(info(profile, EnumPlayerInfoAction.REMOVE_PLAYER));
            channel.readOutbound();
            channel.readOutbound();
            PacketPlayOutNamedEntitySpawn spawn = new PacketPlayOutNamedEntitySpawn();
            spawn.setEntityId(777);
            spawn.setUUID(profile.getId());
            channel.writeOutbound(spawn);
            PacketPlayOutPlayerInfo repaired = channel.readOutbound();
            check(repaired.getPlayerInfoAction() == EnumPlayerInfoAction.ADD_PLAYER
                    && repaired.getPlayersInfo().get(0).a().getId().equals(profile.getId()),
                    "Profile reissued before a spawn that beats the registry snapshot");
            check(channel.readOutbound() == spawn, "Original spawn delivered");
            channel.writeOutbound(info(profile, EnumPlayerInfoAction.REMOVE_PLAYER));
            check(channel.readOutbound() == null, "Early removal deferred");
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    private PacketPlayOutPlayerInfo info(GameProfile profile, EnumPlayerInfoAction action) {
        PacketPlayOutPlayerInfo info = new PacketPlayOutPlayerInfo();
        info.setPlayerInfoAction(action);
        info.getPlayersInfo().add(info.new PlayerInfoData(profile, 0, WorldSettings.EnumGamemode.SURVIVAL, null));
        return info;
    }
}
