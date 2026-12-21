package ru.mcapex.mod.forge;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.RenderPlayer;
import net.minecraft.client.renderer.entity.layers.LayerRenderer;

final class ApexCosmeticLayer implements LayerRenderer<AbstractClientPlayer> {
    private final RenderPlayer renderer;
    ApexCosmeticLayer(RenderPlayer renderer) { this.renderer = renderer; }
    public void doRenderLayer(AbstractClientPlayer player, float limb, float amount, float partial, float age, float yaw, float pitch, float scale) {
        if (ApexHud.instance == null || !ApexHud.instance.preferences.enabled("cosmetics") || player.isInvisible() || player.isSpectator() || Minecraft.getMinecraft().thePlayer == null
                || Minecraft.getMinecraft().thePlayer.getDistanceSqToEntity(player) > 48 * 48) return;
        if(player==Minecraft.getMinecraft().thePlayer && ApexWorkshopModels.privatePreview!=null){ApexWorkshopModels.render(ApexWorkshopModels.privatePreview,renderer.getMainModel(),true,System.nanoTime()/1e9,"",player,partial);return;}
        ApexCosmetics.Entry entry = ApexCosmetics.player(player.getName());
        if (entry == null || entry.equipped.isEmpty()) return;
        ApexCosmeticModels.render(entry.equipped, renderer.getMainModel(), player == Minecraft.getMinecraft().thePlayer || Minecraft.getMinecraft().thePlayer.getDistanceSqToEntity(player) < 24 * 24, Math.min(1, Math.abs(amount)), player, partial);
    }
    public boolean shouldCombineTextures() { return false; }
}
