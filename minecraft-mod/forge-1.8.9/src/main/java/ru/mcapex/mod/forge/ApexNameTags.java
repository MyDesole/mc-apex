package ru.mcapex.mod.forge;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

final class ApexNameTags {
    private final ApexHud hud;

    ApexNameTags(ApexHud hud) {
        this.hud = hud;
    }

    @SubscribeEvent
    public void renderOwnName(RenderPlayerEvent.Post event) {
        Minecraft client = Minecraft.getMinecraft();
        if (!hud.preferences.enabled("nameTags") || event.entityPlayer != client.thePlayer
                || client.gameSettings.thirdPersonView == 0 || client.gameSettings.hideGUI
                || event.entityPlayer.isInvisible() || event.entityPlayer.isSneaking()
                || event.entityPlayer.isPlayerSleeping() || event.entityPlayer.isSpectator()) return;

        RenderManager camera = client.getRenderManager();
        FontRenderer font = client.fontRendererObj;
        String label = event.entityPlayer.getDisplayName().getFormattedText();
        int halfWidth = font.getStringWidth(label) / 2;

        GlStateManager.pushMatrix();
        try {
            GlStateManager.translate(event.x, event.y + event.entityPlayer.height + 0.45, event.z);
            GlStateManager.rotate(-camera.playerViewY, 0, 1, 0);
            float pitch = client.gameSettings.thirdPersonView == 2 ? -camera.playerViewX : camera.playerViewX;
            GlStateManager.rotate(pitch, 1, 0, 0);
            GlStateManager.scale(-0.025f, -0.025f, 0.025f);

            // The depth buffer naturally occludes the label behind world geometry.
            Gui.drawRect(-halfWidth - 2, -2, halfWidth + 2, font.FONT_HEIGHT, 0x66000000);
            font.drawString(label, -halfWidth, 0, 0xFFFFFFFF, false);
        } finally {
            GlStateManager.color(1, 1, 1, 1);
            GlStateManager.popMatrix();
        }
    }
}
