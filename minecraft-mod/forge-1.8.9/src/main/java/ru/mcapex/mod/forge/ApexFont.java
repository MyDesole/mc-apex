package ru.mcapex.mod.forge;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.InputStream;

final class ApexFont {
    private final int[] advance=new int[9000],slots=new int[9000];
    private ResourceLocation texture;
    private final boolean bold;
    ApexFont(boolean bold){this.bold=bold;}
    private void load(){
        if(texture!=null)return;
        try(InputStream input=ApexFont.class.getResourceAsStream("/assets/apex/fonts/golos-"+(bold?"bold":"regular")+".ttf")){
            Font font=Font.createFont(Font.TRUETYPE_FONT,input).deriveFont(18f);
            BufferedImage image=new BufferedImage(1024,1024,BufferedImage.TYPE_INT_ARGB);Graphics2D g=image.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);g.setFont(font);g.setColor(Color.WHITE);FontMetrics fm=g.getFontMetrics();
            java.util.List<Integer> chars=new java.util.ArrayList<Integer>();for(int c=32;c<256;c++)chars.add(c);for(int c=0x400;c<=0x52f;c++)chars.add(c);for(char c:new char[]{'…','×','→','•','—','№','↑','↓','“','”','‘','’','–','−'})chars.add((int)c);
            int index=0;
            for(int c:chars){if(c>=advance.length)continue;slots[c]=index;advance[c]=Math.max(1,fm.charWidth(c));g.drawString(String.valueOf((char)c),(index%32)*32+1,(index/32)*32+fm.getAscent());index++;}
            g.dispose();DynamicTexture atlas=new DynamicTexture(image);atlas.setBlurMipmap(true,false);texture=Minecraft.getMinecraft().getTextureManager().getDynamicTextureLocation("apex-font-"+bold,atlas);
        }catch(Exception e){throw new IllegalStateException("APEX font could not be loaded",e);}
    }
    float width(String text){load();float n=0;for(int i=0;i<text.length();i++){char c=text.charAt(i);if(c=='§'&&i+1<text.length()){i++;continue;}n+=advance[c<advance.length&&advance[c]!=0?c:'?']*.5f;}return n;}
    String trim(String text,float max){if(width(text)<=max)return text;float remaining=max-width("…"),used=0;int end=0;for(int i=0;i<text.length();i++){char c=text.charAt(i);if(c=='§'&&i+1<text.length()){i++;end=i+1;continue;}int ch=c<advance.length&&advance[c]!=0?c:'?';float next=advance[ch]*.5f;if(used+next>remaining)break;used+=next;end=i+1;}return text.substring(0,end)+"…";}
    void draw(String text,float x,float y,int color){
        load();GlStateManager.pushMatrix();GlStateManager.translate(x,y,0);GlStateManager.scale(.5f,.5f,1);GlStateManager.enableBlend();GlStateManager.tryBlendFuncSeparate(770,771,1,0);GlStateManager.enableTexture2D();
        Minecraft.getMinecraft().getTextureManager().bindTexture(texture);GlStateManager.color(((color>>16)&255)/255f,((color>>8)&255)/255f,(color&255)/255f,1);
        int cursor=0;Tessellator tessellator=Tessellator.getInstance();WorldRenderer vertices=tessellator.getWorldRenderer();vertices.begin(7,DefaultVertexFormats.POSITION_TEX);
        for(int i=0;i<text.length();i++){char c=text.charAt(i);if(c=='§'&&i+1<text.length()){i++;continue;}int ch=c<advance.length&&advance[c]!=0?c:'?',slot=slots[ch];double u=(slot%32)*32/1024d,v=(slot/32)*32/1024d;vertices.pos(cursor,28,0).tex(u,v+28/1024d).endVertex();vertices.pos(cursor+32,28,0).tex(u+32/1024d,v+28/1024d).endVertex();vertices.pos(cursor+32,0,0).tex(u+32/1024d,v).endVertex();vertices.pos(cursor,0,0).tex(u,v).endVertex();cursor+=advance[ch];}
        tessellator.draw();GlStateManager.color(1,1,1,1);GlStateManager.popMatrix();
    }
    void centered(String text,float x,float y,int color){draw(text,x-width(text)/2,y,color);}
}
