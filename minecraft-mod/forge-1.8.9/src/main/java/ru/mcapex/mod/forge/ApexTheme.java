package ru.mcapex.mod.forge;

import com.google.gson.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import java.io.*;
import java.util.*;

final class ApexTheme {
    static final ApexFont TEXT=new ApexFont(false),BOLD=new ApexFont(true);
    static final int TEXT_COLOR=0xEEE9F5,MUTED=0x91859F,PANEL=0xF017131E,BORDER=0xFF3B304A,ACCENT=0xA78BFA;
    static final ResourceLocation BACKGROUND=new ResourceLocation("apex","textures/gui/background.png"),LOGO=new ResourceLocation("apex","textures/gui/logo.png"),ICONS=new ResourceLocation("apex","textures/gui/icons.png");
    private static final Map<String,Integer> ICON_IDS=new HashMap<String,Integer>();
    static {try(Reader r=new InputStreamReader(ApexTheme.class.getResourceAsStream("/assets/apex/icons.json"),"UTF-8")){JsonObject j=new JsonParser().parse(r).getAsJsonObject();for(Map.Entry<String,JsonElement> e:j.entrySet())ICON_IDS.put(e.getKey(),e.getValue().getAsInt());}catch(Exception ignored){}}
    private static int uiDepth;
    private static boolean savedDepth,savedCull,savedMask;
    private static final float[] CORNER_X=new float[36],CORNER_Y=new float[36];
    static {for(int corner=0;corner<4;corner++){int start=corner==0?180:corner==1?270:corner==2?0:90;for(int step=0;step<=8;step++){double angle=Math.toRadians(start+step*90d/8);CORNER_X[corner*9+step]=(float)Math.cos(angle);CORNER_Y[corner*9+step]=(float)Math.sin(angle);}}}
    static void beginUi(){if(uiDepth++>0)return;savedDepth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST);savedCull=GL11.glIsEnabled(GL11.GL_CULL_FACE);savedMask=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);GlStateManager.disableDepth();GlStateManager.depthMask(false);GlStateManager.disableCull();}
    static void endUi(){if(--uiDepth>0)return;GlStateManager.depthMask(savedMask);if(savedDepth)GlStateManager.enableDepth();else GlStateManager.disableDepth();if(savedCull)GlStateManager.enableCull();else GlStateManager.disableCull();}
    static void rect(float x,float y,float w,float h,int color){if((color>>>24)==0)return;Gui.drawRect((int)x,(int)y,(int)(x+w),(int)(y+h),color);}
    static void round(float x,float y,float w,float h,float radius,int color){
        if(w<=0||h<=0||(color>>>24)==0)return;float r=Math.min(radius,Math.min(w,h)/2);
        boolean standalone=uiDepth==0;if(standalone)beginUi();GlStateManager.enableBlend();GlStateManager.tryBlendFuncSeparate(770,771,1,0);GlStateManager.disableTexture2D();GlStateManager.color(((color>>16)&255)/255f,((color>>8)&255)/255f,(color&255)/255f,(color>>>24)/255f);
        GL11.glBegin(GL11.GL_TRIANGLE_FAN);GL11.glVertex2f(x+w/2,y+h/2);
        for(int corner=0;corner<4;corner++){float cx=corner==0||corner==3?x+r:x+w-r,cy=corner<2?y+r:y+h-r;for(int step=0;step<=8;step++){int index=corner*9+step;GL11.glVertex2f(cx+CORNER_X[index]*r,cy+CORNER_Y[index]*r);}}
        GL11.glVertex2f(x,y+r);GL11.glEnd();GlStateManager.enableTexture2D();GlStateManager.color(1,1,1,1);if(standalone)endUi();
    }
    static void panel(int x,int y,int w,int h){boolean glass=ApexHud.instance!=null&&ApexHud.instance.preferences.flag("glass");int alpha=glass?Math.min(230,(int)(ApexHud.instance.preferences.option("menuOpacity")*255/100)+40):245;round(x-.5f,y-.5f,w+1,h+1,4,0x457A7684);round(x,y,w,h,4,(alpha<<24)|0x101014);}

    static void image(ResourceLocation texture,int x,int y,int w,int h){Minecraft.getMinecraft().getTextureManager().bindTexture(texture);GlStateManager.color(1,1,1,1);GlStateManager.enableBlend();Gui.drawModalRectWithCustomSizedTexture(x,y,0,0,w,h,w,h);}
    static void background(int w,int h){image(BACKGROUND,0,0,w,h);rect(0,0,w,h,0x770D0B15);}
    static void icon(String name,int x,int y,int size,int color){
        if(name.equals("music")){ApexControlIcon.draw(name,x,y,size,color);return;}
        Integer index=ICON_IDS.get(name);if(index==null)return;Minecraft.getMinecraft().getTextureManager().bindTexture(ICONS);GlStateManager.enableBlend();GlStateManager.color(((color>>16)&255)/255f,((color>>8)&255)/255f,(color&255)/255f,1);Gui.drawScaledCustomSizeModalRect(x,y,(index%8)*64,(index/8)*64,64,64,size,size,512,1024);GlStateManager.color(1,1,1,1);
    }
    static void logo(int x,int y,int size){ApexBrand.draw(x,y,size,false);}

    static boolean inside(int mx,int my,int x,int y,int w,int h){return mx>=x&&my>=y&&mx<x+w&&my<y+h;}
    static void clip(int x,int y,int w,int h){ScaledResolution r=new ScaledResolution(Minecraft.getMinecraft());int s=r.getScaleFactor();GL11.glEnable(GL11.GL_SCISSOR_TEST);GL11.glScissor(x*s,Minecraft.getMinecraft().displayHeight-(y+h)*s,w*s,h*s);}
    static void unclip(){GL11.glDisable(GL11.GL_SCISSOR_TEST);}
}
