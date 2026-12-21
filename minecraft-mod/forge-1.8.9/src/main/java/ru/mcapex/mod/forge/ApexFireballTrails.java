package ru.mcapex.mod.forge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.entity.*;
import net.minecraft.entity.projectile.EntityFireball;
import net.minecraft.util.*;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import org.lwjgl.opengl.GL11;
import java.util.*;
final class ApexFireballTrails {
 static ApexFireballTrails instance;
 static final class Trail{final java.util.List<Vec3> prediction=new ArrayList<Vec3>();final Deque<Vec3> points=new ArrayDeque<Vec3>();EntityFireball entity;int lastTick;}
 private final ApexHud hud;private final Map<Integer,Trail> trails=new LinkedHashMap<Integer,Trail>();private Object world;private int tick;
 ApexFireballTrails(ApexHud hud){this.hud=hud;instance=this;}
 @SubscribeEvent public void tick(TickEvent.ClientTickEvent event){if(event.phase!=TickEvent.Phase.END)return;Minecraft mc=Minecraft.getMinecraft();if(world!=mc.theWorld){trails.clear();world=mc.theWorld;}if(!hud.preferences.enabled("fireballTrails")||mc.theWorld==null||mc.thePlayer==null){trails.clear();return;}tick++;int max=(int)hud.preferences.option("fireballTrailLength");int visited=0;
  for(Entity entity:mc.theWorld.loadedEntityList){if(!(entity instanceof EntityFireball)||entity.isDead||entity.isInvisible()||mc.thePlayer.getDistanceSqToEntity(entity)>96*96||!mc.thePlayer.canEntityBeSeen(entity))continue;if(++visited>64)break;Trail trail=trails.get(entity.getEntityId());if(trail==null){if(trails.size()>=64)continue;trail=new Trail();trails.put(entity.getEntityId(),trail);}trail.entity=(EntityFireball)entity;trail.lastTick=tick;trail.points.addLast(new Vec3(entity.posX,entity.posY,entity.posZ));while(trail.points.size()>max)trail.points.removeFirst();trail.prediction.clear();if(hud.preferences.flag("fireballPrediction")){EntityFireball f=(EntityFireball)entity;Vec3 at=new Vec3(f.posX,f.posY,f.posZ);double vx=f.motionX,vy=f.motionY,vz=f.motionZ;trail.prediction.add(at);for(int step=0;step<12;step++){Vec3 next=at.addVector(vx,vy,vz);MovingObjectPosition hit=mc.theWorld.rayTraceBlocks(at,next,false,true,false);if(hit!=null){trail.prediction.add(hit.hitVec);break;}trail.prediction.add(next);at=next;vx=(vx+f.accelerationX)*.95;vy=(vy+f.accelerationY)*.95;vz=(vz+f.accelerationZ)*.95;}}}
  for(Iterator<Trail> it=trails.values().iterator();it.hasNext();)if(tick-it.next().lastTick>max)it.remove();
 }
 @SubscribeEvent public void render(RenderWorldLastEvent event){Minecraft mc=Minecraft.getMinecraft();if(!hud.preferences.enabled("fireballTrails")||mc.thePlayer==null||mc.gameSettings.hideGUI||trails.isEmpty())return;Entity view=mc.getRenderViewEntity();double x=view.lastTickPosX+(view.posX-view.lastTickPosX)*event.partialTicks,y=view.lastTickPosY+(view.posY-view.lastTickPosY)*event.partialTicks,z=view.lastTickPosZ+(view.posZ-view.lastTickPosZ)*event.partialTicks;int color=Integer.parseInt(hud.preferences.string("fireballTrailColor").substring(1),16);boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST),blend=GL11.glIsEnabled(GL11.GL_BLEND),texture=GL11.glIsEnabled(GL11.GL_TEXTURE_2D),lighting=GL11.glIsEnabled(GL11.GL_LIGHTING),mask=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);float width=GL11.glGetFloat(GL11.GL_LINE_WIDTH);
  GlStateManager.pushMatrix();GlStateManager.translate(-x,-y,-z);GlStateManager.enableDepth();GlStateManager.depthMask(false);GlStateManager.enableBlend();GlStateManager.tryBlendFuncSeparate(770,771,1,0);GlStateManager.disableTexture2D();GlStateManager.disableLighting();GL11.glLineWidth((float)hud.preferences.option("fireballTrailWidth"));
  try{for(Trail trail:trails.values()){float alpha=(float)Math.max(0,1-(tick-trail.lastTick)/hud.preferences.option("fireballTrailLength"));GlStateManager.color((color>>16&255)/255f,(color>>8&255)/255f,(color&255)/255f,alpha*.8f);GL11.glBegin(GL11.GL_LINE_STRIP);for(Vec3 point:trail.points)GL11.glVertex3d(point.xCoord,point.yCoord,point.zCoord);GL11.glEnd();EntityFireball f=trail.entity;if(hud.preferences.flag("fireballPrediction")&&!f.isDead&&tick==trail.lastTick&&mc.thePlayer.canEntityBeSeen(f)){GlStateManager.color((color>>16&255)/255f,(color>>8&255)/255f,(color&255)/255f,.3f);GL11.glBegin(GL11.GL_LINE_STRIP);for(Vec3 point:trail.prediction)GL11.glVertex3d(point.xCoord,point.yCoord,point.zCoord);GL11.glEnd();}}}finally{GL11.glLineWidth(width);GlStateManager.color(1,1,1,1);GlStateManager.depthMask(mask);if(!depth)GlStateManager.disableDepth();if(!blend)GlStateManager.disableBlend();if(texture)GlStateManager.enableTexture2D();if(lighting)GlStateManager.enableLighting();GlStateManager.popMatrix();}
 }
}
