package ru.mcapex.tiertests;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import net.minecraft.server.v1_8_R3.DataWatcher;
import net.minecraft.server.v1_8_R3.EntityPlayer;
import net.minecraft.server.v1_8_R3.MinecraftServer;
import net.minecraft.server.v1_8_R3.Packet;
import net.minecraft.server.v1_8_R3.PacketPlayOutAnimation;
import net.minecraft.server.v1_8_R3.PacketPlayOutEntityDestroy;
import net.minecraft.server.v1_8_R3.PacketPlayOutEntityEquipment;
import net.minecraft.server.v1_8_R3.PacketPlayOutEntityHeadRotation;
import net.minecraft.server.v1_8_R3.PacketPlayOutEntityMetadata;
import net.minecraft.server.v1_8_R3.PacketPlayOutEntityTeleport;
import net.minecraft.server.v1_8_R3.PacketPlayOutEntity.PacketPlayOutRelEntityMoveLook;
import net.minecraft.server.v1_8_R3.PacketPlayOutNamedEntitySpawn;
import net.minecraft.server.v1_8_R3.PacketPlayOutPlayerInfo;
import net.minecraft.server.v1_8_R3.PlayerInteractManager;
import net.minecraft.server.v1_8_R3.WorldServer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.craftbukkit.v1_8_R3.CraftServer;
import org.bukkit.craftbukkit.v1_8_R3.CraftWorld;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.craftbukkit.v1_8_R3.inventory.CraftItemStack;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.FileReader;
import java.util.UUID;

/**
 * «Бот» для реплея: настоящая модель игрока со скином, которая видна только смотрящему.
 * В мир не добавляется, всё идёт пакетами: появление, движение, приседание, бег, взмах рукой.
 */
final class Ghost {
    private final Player viewer;
    private final EntityPlayer ep;
    private boolean sneak, sprint, alive;
    private int spawnSequence;
    private int wireX,wireY,wireZ,resync;private byte wireYaw,wirePitch;

    Ghost(Plugin plugin, Player viewer, World world, String name, String uuid) {
        this(viewer, world, name, profile -> copySkin(plugin, profile, uuid));
    }

    Ghost(Player viewer, World world, String name, Iterable<Property> textures) {
        this(viewer, world, name, profile -> {
            for (Property texture : textures) profile.getProperties().put("textures", texture);
        });
    }

    private Ghost(Player viewer, World world, String name, java.util.function.Consumer<GameProfile> skin) {
        this.viewer = viewer;
        MinecraftServer server = ((CraftServer) Bukkit.getServer()).getServer();
        WorldServer ws = ((CraftWorld) world).getHandle();
        String shown = name.length() > 16 ? name.substring(0, 16) : name;
        GameProfile gp = new GameProfile(UUID.randomUUID(), shown);
        skin.accept(gp);
        ep = new EntityPlayer(server, ws, gp, new PlayerInteractManager(ws));
    }

    private static void copySkin(Plugin plugin, GameProfile target, String uuid) {
        try {
            Player online = null;
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getUniqueId().toString().equalsIgnoreCase(uuid)) online = p;
            }
            if (online != null) {
                GameProfile src = ((CraftPlayer) online).getProfile();
                for (Property pr : src.getProperties().get("textures")) target.getProperties().put("textures", pr);
                if (!target.getProperties().get("textures").isEmpty()) return;
            }
            File f = new File(plugin.getDataFolder().getParentFile(), "ApexSkins/skins.json");
            if (!f.exists() || uuid == null) return;
            FileReader rd = new FileReader(f);
            try {
                JsonObject all = new JsonParser().parse(rd).getAsJsonObject();
                if (!all.has(uuid)) return;
                JsonObject s = all.getAsJsonObject(uuid);
                String url = s.get("url").getAsString();
                String model = s.has("model") ? s.get("model").getAsString() : "classic";
                String meta = "slim".equals(model) ? ",\"metadata\":{\"model\":\"slim\"}" : "";
                String json = "{\"textures\":{\"SKIN\":{\"url\":\"" + url + "\"" + meta + "}}}";
                String b64 = java.util.Base64.getEncoder().encodeToString(json.getBytes("UTF-8"));
                target.getProperties().put("textures", new Property("textures", b64));
            } finally {
                rd.close();
            }
        } catch (Throwable ignored) {
        }
    }

    private void send(Packet<?> pk) {
        ((CraftPlayer) viewer).getHandle().playerConnection.sendPacket(pk);
    }

    int id() {
        return ep.getId();
    }

    void spawn(double x, double y, double z, float yaw, ItemStack hand) {
        spawn(x,y,z,yaw,hand,20);
    }

    void spawn(double x, double y, double z, float yaw, ItemStack hand, int skinLoadTicks) {
        int sequence=++spawnSequence;
        ep.setLocation(x, y, z, yaw, 0f);
        send(new PacketPlayOutPlayerInfo(PacketPlayOutPlayerInfo.EnumPlayerInfoAction.ADD_PLAYER, ep));
        send(new PacketPlayOutNamedEntitySpawn(ep));
        send(new PacketPlayOutEntityHeadRotation(ep, angle(yaw)));
        if (hand != null) send(new PacketPlayOutEntityEquipment(ep.getId(), 0, CraftItemStack.asNMSCopy(hand)));
        alive = true;wireX=(int)Math.floor(x*32);wireY=(int)Math.floor(y*32);wireZ=(int)Math.floor(z*32);wireYaw=angle(yaw);wirePitch=0;resync=0;
        // из списка игроков убираем сразу (имя над головой остаётся)
        final PacketPlayOutPlayerInfo rm = new PacketPlayOutPlayerInfo(PacketPlayOutPlayerInfo.EnumPlayerInfoAction.REMOVE_PLAYER, ep);
        Bukkit.getScheduler().runTaskLater(Bukkit.getPluginManager().getPlugin("ApexTierTests"), new Runnable() {
            public void run() {
                if (alive && spawnSequence==sequence && viewer.isOnline()) send(rm);
            }
        }, skinLoadTicks);
    }

    private static byte angle(float deg) {
        return (byte) (int) (deg * 256.0f / 360.0f);
    }

    void move(double x, double y, double z, float yaw, float pitch, boolean sneaking, boolean sprinting) {
        if (!alive) return;
        ep.setLocation(x, y, z, yaw, pitch);
        int qx=(int)Math.floor(x*32),qy=(int)Math.floor(y*32),qz=(int)Math.floor(z*32);
        int dx=qx-wireX,dy=qy-wireY,dz=qz-wireZ;byte ay=angle(yaw),ap=angle(pitch);
        if(dx< -128||dx>127||dy< -128||dy>127||dz< -128||dz>127||++resync>=100){send(new PacketPlayOutEntityTeleport(ep));resync=0;}
        else if(dx!=0||dy!=0||dz!=0||ay!=wireYaw||ap!=wirePitch)send(new PacketPlayOutRelEntityMoveLook(ep.getId(),(byte)dx,(byte)dy,(byte)dz,ay,ap,ep.onGround));
        if(ay!=wireYaw)send(new PacketPlayOutEntityHeadRotation(ep,ay));
        wireX=qx;wireY=qy;wireZ=qz;wireYaw=ay;wirePitch=ap;
        if (sneaking != sneak || sprinting != sprint) {
            sneak = sneaking;
            sprint = sprinting;
            flags();
        }
    }

    private boolean using;

    /** Анимация использования предмета: натяжение лука, еда, питьё. */
    void use(boolean on) {
        if (!alive || on == using) return;
        using = on;
        flags();
    }

    private boolean fire;

    /** Горение: модель объята огнём. */
    void fire(boolean on) {
        if (!alive || on == fire) return;
        fire = on;
        flags();
    }

    private void flags() {
        int b = (fire ? 1 : 0) | (sneak ? 2 : 0) | (sprint ? 8 : 0) | (using ? 16 : 0);
        DataWatcher dw = ep.getDataWatcher();
        dw.watch(0, Byte.valueOf((byte) b));
        send(new PacketPlayOutEntityMetadata(ep.getId(), dw, true));
    }

    private int swingCount;

    /** Сколько раз модель махнула рукой (нужно записи боёв). */
    int swings() {
        return swingCount;
    }

    void swing() {
        swingCount++;
        if (alive) send(new PacketPlayOutAnimation(ep, 0));
    }

    /** Поплавок удочки, летящий к цели (только картинка для смотрящего). */
    void hook(double tx, double ty, double tz, int lifeTicks) {
        if (!alive) return;
        try {
            WorldServer ws = (WorldServer) ep.world;
            double dx = tx - ep.locX, dy = ty - (ep.locY + 1.5), dz = tz - ep.locZ;
            ep.yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            ep.pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
            final net.minecraft.server.v1_8_R3.EntityFishingHook h = new net.minecraft.server.v1_8_R3.EntityFishingHook(ws, ep);
            send(new net.minecraft.server.v1_8_R3.PacketPlayOutSpawnEntity(h, 90, ep.getId()));
            send(new net.minecraft.server.v1_8_R3.PacketPlayOutEntityVelocity(h));
            ep.hookedFish = null;
            Bukkit.getScheduler().runTaskLater(Bukkit.getPluginManager().getPlugin("ApexTierTests"), new Runnable() {
                public void run() {
                    if (viewer.isOnline()) send(new PacketPlayOutEntityDestroy(h.getId()));
                }
            }, Math.max(2, lifeTicks));
        } catch (Throwable ignored) {
        }
    }

    /** Критическое попадание (звёздочки у модели). */
    void crit() {
        if (alive) send(new PacketPlayOutAnimation(ep, 4));
    }

    /** Статус сущности: 2 - красная вспышка урона, 3 - падение при смерти. */
    void status(int code) {
        if (alive) send(new net.minecraft.server.v1_8_R3.PacketPlayOutEntityStatus(ep, (byte) code));
    }

    /** Предмет на модели: 0 - рука, 1 - ботинки, 2 - штаны, 3 - нагрудник, 4 - шлем. */
    void equip(int slot, ItemStack item) {
        if (alive) send(new PacketPlayOutEntityEquipment(ep.getId(), slot, CraftItemStack.asNMSCopy(item)));
    }

    void remove() {
        if (!alive) return;
        alive = false;
        if (!viewer.isOnline()) return;
        send(new PacketPlayOutEntityDestroy(ep.getId()));
        send(new PacketPlayOutPlayerInfo(PacketPlayOutPlayerInfo.EnumPlayerInfoAction.REMOVE_PLAYER, ep));
    }

    boolean alive() {
        return alive;
    }
}
