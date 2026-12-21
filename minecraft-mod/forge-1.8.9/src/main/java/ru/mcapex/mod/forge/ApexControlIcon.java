package ru.mcapex.mod.forge;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;

final class ApexControlIcon {
    private static final Map<String,ResourceLocation> CACHE=new HashMap<String,ResourceLocation>();
    static void draw(String name,int x,int y,int size,int color){
        ResourceLocation texture=CACHE.get(name);
        if(texture==null){BufferedImage image=new BufferedImage(48,48,BufferedImage.TYPE_INT_ARGB);Graphics2D g=image.createGraphics();g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);g.scale(2,2);g.setColor(Color.WHITE);g.setStroke(new BasicStroke(1.65f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            switch(name){
            case "next":line(g,5,5,15,12,5,19,5,5);line(g,19,5,19,19);break;
            case "previous":line(g,19,5,9,12,19,19,19,5);line(g,5,5,5,19);break;
            case "music":line(g,9,18,9,5,21,3,21,16);line(g,9,8,21,6);g.draw(new Ellipse2D.Float(3,15,6,6));g.draw(new Ellipse2D.Float(15,13,6,6));break;
            case "wings":line(g,12,9,3,4,4,14,9,19,12,12,15,19,20,14,21,4,12,9);break;
            case "crown":line(g,4,18,3,7,8,11,12,4,16,11,21,7,20,18,4,18);line(g,5,21,19,21);break;
            case "cape":line(g,7,3,17,3,20,21,4,21,7,3);line(g,8,6,16,6);break;
            case "plus":line(g,12,5,12,19);line(g,5,12,19,12);break;
            case "undo":line(g,8,5,3,10,8,15);line(g,3,10,14,10);g.draw(new Arc2D.Float(10,10,10,10,0,180,Arc2D.OPEN));break;
            case "redo":line(g,16,5,21,10,16,15);line(g,21,10,10,10);g.draw(new Arc2D.Float(4,10,10,10,0,180,Arc2D.OPEN));break;
            case "copy":g.draw(new RoundRectangle2D.Float(8,8,12,13,2,2));line(g,15,4,4,4,4,16);break;
            case "mirror":line(g,12,3,12,21);line(g,8,6,3,18,8,18,8,6);line(g,16,6,21,18,16,18,16,6);break;
            case "trash":line(g,4,6,20,6);line(g,9,6,9,3,15,3,15,6);line(g,6,6,7,21,17,21,18,6);line(g,10,10,10,17);line(g,14,10,14,17);break;
            case "move":line(g,12,3,12,21);line(g,3,12,21,12);line(g,8,7,12,3,16,7);line(g,8,17,12,21,16,17);line(g,7,8,3,12,7,16);line(g,17,8,21,12,17,16);break;
            case "orbit":g.draw(new Ellipse2D.Float(4,4,16,16));line(g,13,4,20,4,20,11);g.fill(new Ellipse2D.Float(10,10,4,4));break;
            case "spark":line(g,12,3,14,10,21,12,14,14,12,21,10,14,3,12,10,10,12,3);break;
            case "pause":line(g,8,5,8,19);line(g,16,5,16,19);break;
            case "play":line(g,7,4,20,12,7,20,7,4);break;
            case "save":line(g,4,3,17,3,21,7,21,21,3,21,3,3);line(g,8,3,8,9,16,9,16,3);line(g,7,21,7,14,17,14,17,21);break;
            case "cloud":g.draw(new Arc2D.Float(3,9,10,10,90,240,Arc2D.OPEN));g.draw(new Arc2D.Float(7,4,12,12,0,180,Arc2D.OPEN));g.draw(new Arc2D.Float(13,9,9,10,-90,210,Arc2D.OPEN));line(g,7,19,17,19);break;
            case "upload":line(g,5,16,5,21,19,21,19,16);line(g,12,3,12,16);line(g,7,8,12,3,17,8);break;
            case "download":line(g,5,16,5,21,19,21,19,16);line(g,12,3,12,16);line(g,7,11,12,16,17,11);break;
            case "back":line(g,14,5,7,12,14,19);break;
            default:g.dispose();ApexTheme.icon(name,x,y,size,color);return;
            }
            g.dispose();texture=Minecraft.getMinecraft().getTextureManager().getDynamicTextureLocation("apex-control-"+name,new DynamicTexture(image));CACHE.put(name,texture);
        }
        Minecraft.getMinecraft().getTextureManager().bindTexture(texture);GlStateManager.enableBlend();GlStateManager.color((color>>16&255)/255f,(color>>8&255)/255f,(color&255)/255f,1);Gui.drawScaledCustomSizeModalRect(x,y,0,0,48,48,size,size,48,48);GlStateManager.color(1,1,1,1);
    }
    private static void line(Graphics2D g,float...points){Path2D.Float p=new Path2D.Float();p.moveTo(points[0],points[1]);for(int i=2;i<points.length;i+=2)p.lineTo(points[i],points[i+1]);g.draw(p);}
}
