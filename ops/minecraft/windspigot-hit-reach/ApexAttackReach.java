package net.minecraft.server.v1_8_R3;

import com.windpvp.windspigot.WindSpigot;
import com.windpvp.windspigot.config.WindSpigotConfig;
import org.bukkit.Location;

public final class ApexAttackReach {
    private static final double MAX_VANILLA_RAY = 6.0;
    private static final double LEGACY_HITBOX_BORDER = 0.1;

    private ApexAttackReach() {}

    public static double distanceSquared(EntityPlayer attacker, Entity target, PacketPlayInUseEntity packet) {
        if (packet.a() != PacketPlayInUseEntity.EnumEntityUseAction.ATTACK) {
            return attacker.distanceSqrdAccurate(target);
        }
        if (!attacker.isAlive()) {
            return Double.POSITIVE_INFINITY;
        }
        if (!(target instanceof EntityPlayer)) {
            return attacker.distanceSqrdAccurate(target);
        }

        EntityPlayer victim = (EntityPlayer) target;
        if (!victim.isAlive() || attacker.world != victim.world) {
            return Double.POSITIVE_INFINITY;
        }

        Vec3D eye = new Vec3D(attacker.locX, attacker.locY + attacker.getHeadHeight(), attacker.locZ);
        AxisAlignedBB current = victim.getBoundingBox();
        AxisAlignedBB compensated = compensatedBox(attacker, victim);
        boolean creativeBypass = WindSpigotConfig.creativeBypass
                && attacker.playerInteractManager.getGameMode() == WorldSettings.EnumGamemode.CREATIVE;

        int poses = current == compensated ? 1 : 2;
        boolean lookChanged = attacker.lastYaw != attacker.yaw || attacker.lastPitch != attacker.pitch;
        int lookSamples = lookChanged ? 2 : 1;
        for (int pose = 0; pose < poses; pose++) {
            AxisAlignedBB box = (pose == 0 ? compensated : current)
                    .grow(LEGACY_HITBOX_BORDER, LEGACY_HITBOX_BORDER, LEGACY_HITBOX_BORDER);
            boolean poseRayFound = false;
            for (int look = 0; look < lookSamples; look++) {
                float yaw = look == 0 ? attacker.yaw : attacker.lastYaw;
                float pitch = look == 0 ? attacker.pitch : attacker.lastPitch;
                Vec3D hit = intersection(box, eye, yaw, pitch);
                if (hit == null) {
                    continue;
                }

                poseRayFound = true;
                double squared = eye.distanceSquared(hit);
                if ((creativeBypass || squared <= WindSpigotConfig.maxReachSqrd)
                        && attacker.world.rayTrace(eye, hit) == null) {
                    return squared;
                }
            }
            // ATTACK does not include the look used by the client. A ray that misses this
            // pose must not inherit rejection from another pose with a different timestamp.
            // Still require an in-range point and an unobstructed segment for this pose.
            if (!poseRayFound) {
                Vec3D nearest = new Vec3D(
                        Math.max(box.a, Math.min(eye.a, box.d)),
                        Math.max(box.b, Math.min(eye.b, box.e)),
                        Math.max(box.c, Math.min(eye.c, box.f)));
                double squared = eye.distanceSquared(nearest);
                if ((creativeBypass || squared <= WindSpigotConfig.maxReachSqrd)
                        && attacker.world.rayTrace(eye, nearest) == null) {
                    return squared;
                }
            }
        }

        return Double.POSITIVE_INFINITY;
    }

    static void resetPositionHistory(EntityPlayer player) {
        if (WindSpigotConfig.improvedHitDetection) {
            WindSpigot.getInstance().getLagCompensator().clearCache(player.getBukkitEntity());
        }
    }

    private static AxisAlignedBB compensatedBox(EntityPlayer attacker, EntityPlayer victim) {
        AxisAlignedBB box = victim.getBoundingBox();
        if (!WindSpigotConfig.improvedHitDetection
                || attacker.playerConnection.getClass() != PlayerConnection.class
                || victim.playerConnection.getClass() != PlayerConnection.class) {
            return box;
        }

        // Minecraft 1.8 interpolates remote players over three 50 ms ticks.
        // WindSpigot already adds 92 ms to the supplied round-trip latency.
        int interpolationOffset = 3 * 50 - 92;
        Location previous = WindSpigot.getInstance().getLagCompensator()
                .getHistoryLocation(victim.getBukkitEntity(), attacker.ping + interpolationOffset);
        if (previous == null || previous.getWorld() != victim.getBukkitEntity().getWorld()) {
            return box;
        }
        double dx = previous.getX() - victim.locX;
        double dy = previous.getY() - victim.locY;
        double dz = previous.getZ() - victim.locZ;
        return dx == 0 && dy == 0 && dz == 0 ? box : box.c(dx, dy, dz);
    }

    private static Vec3D intersection(AxisAlignedBB box, Vec3D eye, float yaw, float pitch) {
        if (box.contains(eye)) {
            return eye;
        }
        double yawRadians = Math.toRadians(yaw);
        double pitchRadians = Math.toRadians(pitch);
        double horizontal = Math.cos(pitchRadians) * MAX_VANILLA_RAY;
        Vec3D end = eye.add(-Math.sin(yawRadians) * horizontal,
                -Math.sin(pitchRadians) * MAX_VANILLA_RAY, Math.cos(yawRadians) * horizontal);
        MovingObjectPosition intercept = box.a(eye, end);
        return intercept == null ? null : intercept.pos;
    }
}
