package ru.mcapex.mod.forge;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.entity.Entity;
import net.minecraft.entity.IProjectile;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.passive.EntityAmbientCreature;
import net.minecraft.entity.passive.EntityAnimal;
import net.minecraft.entity.passive.EntityWaterMob;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.projectile.EntityFireball;
import net.minecraft.entity.projectile.EntityFishHook;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import org.lwjgl.opengl.GL11;

/** Visual outlines only: collision bounds, targeting and attack packets remain vanilla. */
final class ApexHitboxes {
    private final ApexHud hud;
    private final Frustum frustum = new Frustum();

    ApexHitboxes(ApexHud hud) { this.hud = hud; }

    boolean selected(Entity entity) {
        Minecraft mc = Minecraft.getMinecraft();
        ClientPreferences p = hud.preferences;
        if (entity.isDead || entity.isInvisible()) return false;
        if (entity == mc.thePlayer)
            return p.flag("hitboxSelf") && mc.gameSettings.thirdPersonView != 0;
        if (entity instanceof EntityPlayer) {
            EntityPlayer player = (EntityPlayer) entity;
            if (!p.flag("hitboxPlayers") || player.isSpectator()) return false;
            String filter = p.string("hitboxPlayerFilter");
            boolean ally = mc.thePlayer.isOnSameTeam(player);
            return filter.equals("all") || filter.equals("allies") == ally;
        }
        if (entity instanceof EntityItem) return p.flag("hitboxItems");
        if (entity instanceof IProjectile || entity instanceof EntityFireball || entity instanceof EntityFishHook)
            return p.flag("hitboxProjectiles");
        if (entity instanceof IMob) return p.flag("hitboxHostiles");
        if (entity instanceof EntityAnimal || entity instanceof EntityAmbientCreature || entity instanceof EntityWaterMob)
            return p.flag("hitboxAnimals");
        return p.flag("hitboxOthers");
    }

    static Vec3 nearest(AxisAlignedBB box, Vec3 point) {
        return new Vec3(Math.max(box.minX, Math.min(box.maxX, point.xCoord)),
                Math.max(box.minY, Math.min(box.maxY, point.yCoord)),
                Math.max(box.minZ, Math.min(box.maxZ, point.zCoord)));
    }

    boolean inReach(Entity entity, float partialTicks) {
        Minecraft mc = Minecraft.getMinecraft();
        if (!(entity instanceof EntityPlayer) || entity == mc.thePlayer || !entity.canBeCollidedWith()
                || ((EntityPlayer) entity).isSpectator() || mc.thePlayer.isSpectator()
                || !mc.thePlayer.canAttackPlayer((EntityPlayer) entity)) return false;
        Vec3 eyes = mc.thePlayer.getPositionEyes(partialTicks);
        double dx = (entity.posX - entity.lastTickPosX) * (partialTicks - 1);
        double dy = (entity.posY - entity.lastTickPosY) * (partialTicks - 1);
        double dz = (entity.posZ - entity.lastTickPosZ) * (partialTicks - 1);
        double border = entity.getCollisionBorderSize();
        AxisAlignedBB box = entity.getEntityBoundingBox().offset(dx, dy, dz).expand(border, border, border);
        Vec3 target = nearest(box, eyes);
        double reach = mc.playerController.extendedReach() ? 6 : 3;
        double distance = eyes.squareDistanceTo(target);
        if (distance > reach * reach) return false;
        MovingObjectPosition block = mc.theWorld.rayTraceBlocks(eyes, target, false, true, false);
        return block == null || eyes.squareDistanceTo(block.hitVec) + 1e-6 >= distance;
    }

    @SubscribeEvent
    public void render(RenderWorldLastEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (!hud.preferences.enabled("hitboxes") || mc.theWorld == null || mc.thePlayer == null
                || mc.gameSettings.hideGUI) return;
        Entity view = mc.getRenderViewEntity();
        if (view == null) return;
        float partial = event.partialTicks;
        double x = view.lastTickPosX + (view.posX - view.lastTickPosX) * partial;
        double y = view.lastTickPosY + (view.posY - view.lastTickPosY) * partial;
        double z = view.lastTickPosZ + (view.posZ - view.lastTickPosZ) * partial;
        frustum.setPosition(x, y, z);
        int normal = Integer.parseInt(hud.preferences.string("hitboxColor").substring(1), 16);
        int close = Integer.parseInt(hud.preferences.string("hitboxReachColorValue").substring(1), 16);
        // Raw GL changes are scoped by the attribute stack; Minecraft's state cache stays untouched.
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT
                | GL11.GL_LINE_BIT | GL11.GL_CURRENT_BIT);
        GlStateManager.pushMatrix();
        GlStateManager.translate(-x, -y, -z);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glLineWidth((float) hud.preferences.option("hitboxWidth"));
        try {
            for (Entity entity : mc.theWorld.loadedEntityList) {
                if (!selected(entity) || view.getDistanceSqToEntity(entity) > 64 * 64) continue;
                AxisAlignedBB box = entity.getEntityBoundingBox().offset(
                        (entity.posX - entity.lastTickPosX) * (partial - 1),
                        (entity.posY - entity.lastTickPosY) * (partial - 1),
                        (entity.posZ - entity.lastTickPosZ) * (partial - 1));
                if (!frustum.isBoundingBoxInFrustum(box)) continue;
                int color = hud.preferences.flag("hitboxReachColor") && inReach(entity, partial) ? close : normal;
                RenderGlobal.drawOutlinedBoundingBox(box, color >> 16 & 255, color >> 8 & 255, color & 255, 255);
            }
        } finally {
            GlStateManager.popMatrix();
            GL11.glPopAttrib();

        }
    }
}
