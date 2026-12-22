package ru.mcapex.mod.forge;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.ResourceLocation;

abstract class ApexScreen extends GuiScreen {
    private boolean blur;
    public void initGui(){
        super.initGui();
        if(mc.theWorld!=null&&ApexHud.instance!=null&&ApexHud.instance.preferences.flag("glass")&&!mc.entityRenderer.isShaderActive())try{mc.entityRenderer.loadShader(new ResourceLocation("shaders/post/blur.json"));blur=mc.entityRenderer.isShaderActive();}catch(Exception ignored){}
    }
    void backdrop(){net.minecraft.client.renderer.GlStateManager.disableDepth();net.minecraft.client.renderer.GlStateManager.depthMask(false);if(mc.theWorld==null)ApexTheme.background(width,height);else ApexTheme.rect(0,0,width,height,0x770B0910);}
    public void onGuiClosed(){net.minecraft.client.renderer.GlStateManager.depthMask(true);net.minecraft.client.renderer.GlStateManager.enableDepth();if(blur&&mc.entityRenderer.isShaderActive())mc.entityRenderer.stopUseShader();super.onGuiClosed();}
    public boolean doesGuiPauseGame(){return false;}
}
