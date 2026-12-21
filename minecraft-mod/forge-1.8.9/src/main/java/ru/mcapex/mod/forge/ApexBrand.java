package ru.mcapex.mod.forge;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import ru.mcapex.mod.core.VectorBrand;
import java.io.*;
import java.util.*;

final class ApexBrand {
    static long tabDraws;
    private static final Map<Integer, ResourceLocation> TEXTURES = new HashMap<Integer, ResourceLocation>();
    private static final VectorBrand VECTOR = load();
    private static VectorBrand load() {
        try (InputStream in = ApexBrand.class.getResourceAsStream("/assets/apex/brand.svg")) {
            ByteArrayOutputStream data = new ByteArrayOutputStream();byte[] buffer = new byte[1024];int count;
            while ((count = in.read(buffer)) != -1) { data.write(buffer,0,count);if(data.size()>8192)throw new IOException("Brand asset too large"); }
            return new VectorBrand(new String(data.toByteArray(), "UTF-8"));
        } catch (IOException e) { throw new IllegalStateException("APEX vector brand is missing",e); }
    }
    static void draw(float x, float y, int size, boolean compact) {
        if(compact)tabDraws++;
        Minecraft mc = Minecraft.getMinecraft();
        int pixels = Math.max(8, Math.min(1024, size * new ScaledResolution(mc).getScaleFactor()));
        int key = pixels * 2 + (compact ? 1 : 0);
        ResourceLocation texture = TEXTURES.get(key);
        if (texture == null) {
            texture = mc.getTextureManager().getDynamicTextureLocation("apex-vector-"+key,new DynamicTexture(VECTOR.render(pixels,compact)));TEXTURES.put(key,texture);
        }
        mc.getTextureManager().bindTexture(texture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_LINEAR);
        GL11.glPushAttrib(GL11.GL_CURRENT_BIT|GL11.GL_ENABLE_BIT|GL11.GL_COLOR_BUFFER_BIT);
        GL11.glEnable(GL11.GL_BLEND);GL11.glBlendFunc(GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA);GL11.glColor4f(1,1,1,1);
        GlStateManager.pushMatrix();GlStateManager.translate(x,y,0);
        Gui.drawModalRectWithCustomSizedTexture(0,0,0,0,size,size,size,size);
        GlStateManager.popMatrix();GL11.glPopAttrib();
    }
}
