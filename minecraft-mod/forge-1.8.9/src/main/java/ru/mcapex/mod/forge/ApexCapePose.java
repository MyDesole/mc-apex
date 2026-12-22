package ru.mcapex.mod.forge;

import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.MathHelper;

/** Uses Minecraft's chasing position, gait and sneak pose instead of a wall-clock wave. */
final class ApexCapePose {
    static void apply(AbstractClientPlayer player, float partial) {
        if (player == null) return;
        float[] pose = angles(player, partial);
        if (player.isSneaking()) GlStateManager.translate(0, .125, 0);
        GlStateManager.translate(0, 0, .125);
        GlStateManager.rotate(pose[0], 1, 0, 0);
        GlStateManager.rotate(pose[1], 0, 0, 1);
        GlStateManager.rotate(-pose[1], 0, 1, 0);
        GlStateManager.translate(0, 0, -.125);
    }
    static float[] angles(AbstractClientPlayer player, float partial) {
        double dx = lerp(player.prevChasingPosX, player.chasingPosX, partial) - lerp(player.prevPosX, player.posX, partial);
        double dy = lerp(player.prevChasingPosY, player.chasingPosY, partial) - lerp(player.prevPosY, player.posY, partial);
        double dz = lerp(player.prevChasingPosZ, player.chasingPosZ, partial) - lerp(player.prevPosZ, player.posZ, partial);
        float yaw = (float) lerp(player.prevRenderYawOffset, player.renderYawOffset, partial);
        double sin = MathHelper.sin(yaw * (float) Math.PI / 180), cos = -MathHelper.cos(yaw * (float) Math.PI / 180);
        float lift = MathHelper.clamp_float((float) dy * 10, -6, 32);
        float forward = Math.max(0, (float) (dx * sin + dz * cos) * 100);
        float sideways = (float) (dx * cos - dz * sin) * 100;
        float stride = (float) lerp(player.prevDistanceWalkedModified, player.distanceWalkedModified, partial);
        float camera = (float) lerp(player.prevCameraYaw, player.cameraYaw, partial);
        lift += MathHelper.sin(stride * 6) * 32 * camera;
        if (player.isSneaking()) lift += 25;
        return new float[]{6 + forward / 2 + lift, sideways / 2};
    }
    private static double lerp(double from, double to, float partial) { return from + (to - from) * partial; }
}
