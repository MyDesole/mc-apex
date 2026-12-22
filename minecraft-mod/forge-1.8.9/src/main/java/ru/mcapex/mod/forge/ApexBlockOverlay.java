package ru.mcapex.mod.forge;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.AxisAlignedBB;
import org.lwjgl.opengl.GL11;
import java.awt.Color;

final class ApexBlockOverlay {
    private static AxisAlignedBB from,to;
    private static Object world;
    private static long changed,last;
    static AxisAlignedBB interpolate(AxisAlignedBB a,AxisAlignedBB b,double fraction){double t=Math.max(0,Math.min(1,fraction));t=1-Math.pow(1-t,3);return new AxisAlignedBB(a.minX+(b.minX-a.minX)*t,a.minY+(b.minY-a.minY)*t,a.minZ+(b.minZ-a.minZ)*t,a.maxX+(b.maxX-a.maxX)*t,a.maxY+(b.maxY-a.maxY)*t,a.maxZ+(b.maxZ-a.maxZ)*t);}
    static void render(AxisAlignedBB target,float partial,ClientPreferences p){
        Minecraft mc=Minecraft.getMinecraft();if(mc.thePlayer==null||target==null)return;long now=System.nanoTime();double seconds=now/1e9*p.option("blockOverlaySpeed");
        boolean fresh=world!=mc.theWorld||to==null||now-last>250000000L;world=mc.theWorld;
        if(fresh){from=to=target;changed=now;}
        else if(!same(target,to)){double duration=p.option("blockOverlayDuration")*1000000;from=interpolate(from,to,(now-changed)/duration);double distance=Math.abs(target.minX-to.minX)+Math.abs(target.minY-to.minY)+Math.abs(target.minZ-to.minZ);to=target;if(distance>6)from=target;changed=now;}
        last=now;AxisAlignedBB box=p.flag("blockOverlaySmooth")?interpolate(from,to,(now-changed)/(p.option("blockOverlayDuration")*1000000)):target;
        String style=p.string("blockOverlayStyle");double pulse=(Math.sin(seconds*3.2)+1)/2;
        if(style.equals("pulse"))box=box.expand(.004+pulse*.018,.004+pulse*.018,.004+pulse*.018);else box=box.expand(.003,.003,.003);
        double x=mc.thePlayer.lastTickPosX+(mc.thePlayer.posX-mc.thePlayer.lastTickPosX)*partial,y=mc.thePlayer.lastTickPosY+(mc.thePlayer.posY-mc.thePlayer.lastTickPosY)*partial,z=mc.thePlayer.lastTickPosZ+(mc.thePlayer.posZ-mc.thePlayer.lastTickPosZ)*partial;box=box.offset(-x,-y,-z);
        int rgb=style.equals("rainbow")?Color.HSBtoRGB((float)((seconds/5)%1),.6f,1):Integer.parseInt(p.string("blockOverlayColor").substring(1),16);
        float opacity=style.equals("pulse")?(float)(.45+pulse*.5):.9f,width=(float)p.option("blockOverlayWidth");
        boolean blend=GL11.glIsEnabled(GL11.GL_BLEND),texture=GL11.glIsEnabled(GL11.GL_TEXTURE_2D),cull=GL11.glIsEnabled(GL11.GL_CULL_FACE),mask=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);float line=GL11.glGetFloat(GL11.GL_LINE_WIDTH);
        GlStateManager.enableBlend();GlStateManager.tryBlendFuncSeparate(770,771,1,0);GlStateManager.disableTexture2D();GlStateManager.disableCull();GlStateManager.depthMask(false);
        try{
            float fill=(float)p.option("blockOverlayFill")/100;if(fill>0){color(rgb,fill*(style.equals("pulse")?(float)(.4+pulse*.6):1));fill(box);}
            if(p.flag("blockOverlayGlow")){color(rgb,.06f*opacity);GL11.glLineWidth(Math.min(9,width+4));RenderGlobal.drawSelectionBoundingBox(box);color(rgb,.16f*opacity);GL11.glLineWidth(Math.min(8,width+2));RenderGlobal.drawSelectionBoundingBox(box);}
            color(rgb,opacity);GL11.glLineWidth(width);RenderGlobal.drawSelectionBoundingBox(box);
            if(style.equals("scan")){double height=box.maxY-box.minY,scan=box.minY+height*((seconds*.5)%1);AxisAlignedBB band=new AxisAlignedBB(box.minX,scan,box.minZ,box.maxX,Math.min(box.maxY,scan+.012),box.maxZ);color(rgb,.22f);fill(band);color(rgb,.9f);GL11.glLineWidth(Math.max(1,width));RenderGlobal.drawSelectionBoundingBox(band);}
        }finally{GL11.glLineWidth(line);GlStateManager.color(1,1,1,1);GlStateManager.depthMask(mask);if(texture)GlStateManager.enableTexture2D();if(cull)GlStateManager.enableCull();if(!blend)GlStateManager.disableBlend();}
    }
    private static boolean same(AxisAlignedBB a,AxisAlignedBB b){return a.minX==b.minX&&a.minY==b.minY&&a.minZ==b.minZ&&a.maxX==b.maxX&&a.maxY==b.maxY&&a.maxZ==b.maxZ;}
    private static void color(int c,float a){GlStateManager.color((c>>16&255)/255f,(c>>8&255)/255f,(c&255)/255f,a);}
    private static void fill(AxisAlignedBB b){double[][] v={{b.minX,b.minY,b.minZ},{b.maxX,b.minY,b.minZ},{b.maxX,b.maxY,b.minZ},{b.minX,b.maxY,b.minZ},{b.minX,b.minY,b.maxZ},{b.maxX,b.minY,b.maxZ},{b.maxX,b.maxY,b.maxZ},{b.minX,b.maxY,b.maxZ}};int[][] faces={{0,1,2,3},{5,4,7,6},{4,0,3,7},{1,5,6,2},{4,5,1,0},{3,2,6,7}};Tessellator t=Tessellator.getInstance();WorldRenderer r=t.getWorldRenderer();r.begin(7,DefaultVertexFormats.POSITION);for(int[] f:faces)for(int i:f)r.pos(v[i][0],v[i][1],v[i][2]).endVertex();t.draw();}
}
