package ru.mcapex.mod.forge;

import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.EntityFX;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.entity.Entity;

public final class PerformanceHooks {
    private static int densityCounter;
    private static java.lang.ref.WeakReference<net.minecraft.world.World> skyWorld=new java.lang.ref.WeakReference<net.minecraft.world.World>(null);
    private static long skyAt;private static int skyY,skyDistance;private static boolean skyFancy;
    public static long skyChecks,skyRefreshes;
    public static boolean refreshSky(net.minecraft.world.World world,net.minecraft.util.BlockPos pos){
        skyChecks++;net.minecraft.client.settings.GameSettings settings=Minecraft.getMinecraft().gameSettings;long now=System.nanoTime();
        boolean refresh=ApexHud.instance==null||!ApexHud.instance.preferences.enabled("skyCache")||skyWorld.get()!=world||skyY!=pos.getY()||skyDistance!=settings.renderDistanceChunks||skyFancy!=settings.fancyGraphics||now-skyAt>1000000000L;
        if(refresh){skyRefreshes++;if(skyWorld.get()!=world)skyWorld=new java.lang.ref.WeakReference<net.minecraft.world.World>(world);skyY=pos.getY();skyDistance=settings.renderDistanceChunks;skyFancy=settings.fancyGraphics;skyAt=now;}return refresh;
    }
    public static boolean singleStack(){return ApexHud.instance!=null&&ApexHud.instance.preferences.enabled("singleStack");}

    private static final Frustum PARTICLES=new Frustum();
    private static boolean culling;
    public static long particlesTested,particlesSkipped;

    public static void beginParticles(Entity camera,float partial){
        culling=ApexHud.instance!=null&&ApexHud.instance.preferences.enabled("particleCulling")&&camera!=null;
        if(!culling)return;
        // Refresh projection planes once per pass, never once per particle.
        net.minecraft.client.renderer.culling.ClippingHelperImpl.getInstance();
        PARTICLES.setPosition(camera.lastTickPosX+(camera.posX-camera.lastTickPosX)*partial,camera.lastTickPosY+(camera.posY-camera.lastTickPosY)*partial,camera.lastTickPosZ+(camera.posZ-camera.lastTickPosZ)*partial);
    }
    public static void particle(EntityFX effect,WorldRenderer buffer,Entity camera,float partial,float x,float z,float yz,float xy,float xz){if(ApexHud.instance!=null&&ApexHud.instance.preferences.enabled("visualNoise")&&Math.floorMod(++densityCounter,100)>=ApexHud.instance.preferences.option("particleDensity"))return;
        if(culling){particlesTested++;net.minecraft.util.AxisAlignedBB box=effect.getEntityBoundingBox();if(!PARTICLES.isBoxInFrustum(box.minX-1,box.minY-1,box.minZ-1,box.maxX+1,box.maxY+1,box.maxZ+1)){particlesSkipped++;return;}}
        effect.renderParticle(buffer,camera,partial,x,z,yz,xy,xz);
    }
    public static void endParticles(){culling=false;}
    public static long chunkDeadline(long requested){
        if(ApexHud.instance==null||!ApexHud.instance.preferences.enabled("chunkBudget"))return requested;
        int distance=Minecraft.getMinecraft().gameSettings.renderDistanceChunks;
        long budget=distance<=6?2_000_000L:distance<=10?4_000_000L:6_000_000L;
        return Math.min(requested,System.nanoTime()+budget);
    }
}
