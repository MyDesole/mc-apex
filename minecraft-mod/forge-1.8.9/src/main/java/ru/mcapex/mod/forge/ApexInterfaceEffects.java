package ru.mcapex.mod.forge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.renderer.*;
import net.minecraft.client.shader.ShaderGroup;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.*;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.eventhandler.*;
import org.lwjgl.opengl.GL11;
import java.nio.ByteBuffer;
final class ApexInterfaceEffects {
 static ApexInterfaceEffects instance;
 private final ApexHud hud;private int texture=-1,textureWidth,textureHeight;private boolean valid,failed;private long opened;private ShaderGroup owned;private String shader="";
 ApexInterfaceEffects(ApexHud hud){this.hud=hud;instance=this;}
 @SubscribeEvent(priority=EventPriority.LOWEST) public void open(GuiOpenEvent event){Minecraft mc=Minecraft.getMinecraft();if(event.gui==null&&mc.currentScreen==null)return;opened=0;valid=false;if(!hud.preferences.enabled("menuAnimations")||event.gui instanceof GuiChat||mc.currentScreen instanceof GuiChat||(event.gui==null&&mc.currentScreen==null)||!OpenGlHelper.isFramebufferEnabled())return;
  int w=mc.displayWidth,h=mc.displayHeight;if(w<=0||h<=0)return;int previous=GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D),framebuffer=GL11.glGetInteger(0x8CA6);OpenGlHelper.glBindFramebuffer(OpenGlHelper.GL_FRAMEBUFFER,0);int readBuffer=GL11.glGetInteger(GL11.GL_READ_BUFFER);
  try{GL11.glReadBuffer(GL11.GL_FRONT);if(texture<0)texture=GL11.glGenTextures();GlStateManager.bindTexture(texture);if(textureWidth!=w||textureHeight!=h){textureWidth=w;textureHeight=h;GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_LINEAR);GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_LINEAR);GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_S,GL11.GL_CLAMP);GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_T,GL11.GL_CLAMP);GL11.glTexImage2D(GL11.GL_TEXTURE_2D,0,GL11.GL_RGB8,w,h,0,GL11.GL_RGB,GL11.GL_UNSIGNED_BYTE,(ByteBuffer)null);}GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D,0,0,0,0,0,w,h);valid=true;opened=System.nanoTime();}finally{GL11.glReadBuffer(readBuffer);GlStateManager.bindTexture(previous);OpenGlHelper.glBindFramebuffer(OpenGlHelper.GL_FRAMEBUFFER,framebuffer);}
 }
 private long duration(){return (long)(hud.preferences.option("menuAnimationDuration")*1000000);}
 @SubscribeEvent(priority=EventPriority.LOWEST) public void draw(GuiScreenEvent.DrawScreenEvent.Post event){transition();}
 @SubscribeEvent(priority=EventPriority.LOWEST) public void frame(TickEvent.RenderTickEvent event){Minecraft mc=Minecraft.getMinecraft();if(event.phase==TickEvent.Phase.END&&mc.currentScreen==null&&mc.theWorld!=null&&opened!=0){mc.entityRenderer.setupOverlayRendering();transition();}}
 private void transition(){if(opened==0||!valid||!hud.preferences.enabled("menuAnimations"))return;double t=(System.nanoTime()-opened)/(double)duration();if(t>=1){opened=0;return;}Minecraft mc=Minecraft.getMinecraft();if(textureWidth!=mc.displayWidth||textureHeight!=mc.displayHeight)return;float alpha=(float)Math.pow(1-Math.max(0,t),3);ScaledResolution resolution=new ScaledResolution(mc);int previous=GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);GlStateManager.pushMatrix();GlStateManager.translate(0,0,900);GlStateManager.disableDepth();GlStateManager.depthMask(false);GlStateManager.enableBlend();GlStateManager.tryBlendFuncSeparate(770,771,1,0);GlStateManager.enableTexture2D();GlStateManager.bindTexture(texture);GlStateManager.color(1,1,1,alpha);GL11.glBegin(GL11.GL_QUADS);GL11.glTexCoord2f(0,1);GL11.glVertex2f(0,0);GL11.glTexCoord2f(0,0);GL11.glVertex2f(0,resolution.getScaledHeight());GL11.glTexCoord2f(1,0);GL11.glVertex2f(resolution.getScaledWidth(),resolution.getScaledHeight());GL11.glTexCoord2f(1,1);GL11.glVertex2f(resolution.getScaledWidth(),0);GL11.glEnd();GlStateManager.color(1,1,1,1);GlStateManager.bindTexture(previous);GlStateManager.depthMask(true);GlStateManager.enableDepth();GlStateManager.popMatrix();}
 @SubscribeEvent public void tick(TickEvent.ClientTickEvent event){if(event.phase!=TickEvent.Phase.END)return;Minecraft mc=Minecraft.getMinecraft();if(opened!=0&&System.nanoTime()-opened>duration()){valid=false;opened=0;}if(opened==0&&mc.currentScreen==null){if(texture>=0){GL11.glDeleteTextures(texture);texture=-1;textureWidth=textureHeight=0;}}
  boolean use=mc.theWorld!=null&&mc.currentScreen==null&&hud.preferences.enabled("motionBlur")&&OpenGlHelper.shadersSupported&&OpenGlHelper.isFramebufferEnabled()&&!failed;String wanted="apex:shaders/post/motionblur-"+(int)hud.preferences.option("motionBlurStrength")+".json";
  if(owned!=null&&mc.entityRenderer.getShaderGroup()!=owned){owned=null;shader="";}
  if(owned!=null&&(!use||!wanted.equals(shader))){mc.entityRenderer.stopUseShader();owned=null;shader="";}
  if(use&&owned==null&&!mc.entityRenderer.isShaderActive())try{mc.entityRenderer.loadShader(new ResourceLocation(wanted));owned=mc.entityRenderer.getShaderGroup();shader=wanted;if(owned==null)failed=true;}catch(Exception error){failed=true;ApexClientFeatures.say(ApexI18n.tr("Motion blur недоступен с текущими настройками графики"));}
 }
}
