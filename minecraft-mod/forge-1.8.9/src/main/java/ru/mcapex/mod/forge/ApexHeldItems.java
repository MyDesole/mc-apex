package ru.mcapex.mod.forge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.entity.projectile.EntityFishHook;
import org.lwjgl.opengl.GL11;
public final class ApexHeldItems {
 private static boolean mirrored;private static int previousFace;private static float lastSwing;private static long lastFrame;private static double visual=1;
 private static ClientPreferences preferences(){return ApexHud.instance==null?null:ApexHud.instance.preferences;}
 public static void begin(){ClientPreferences p=preferences();if(p==null)return;if(p.enabled("itemSize")){GlStateManager.translate(p.option("itemX"),p.option("itemY"),p.option("itemZ"));}mirrored=p.enabled("leftHand");if(mirrored){previousFace=GL11.glGetInteger(GL11.GL_FRONT_FACE);GlStateManager.scale(-1,1,1);GL11.glFrontFace(previousFace==GL11.GL_CW?GL11.GL_CCW:GL11.GL_CW);}}
 public static void scaleArm(){
   ClientPreferences p=preferences();
   if(p==null||!p.enabled("itemSize"))return;
   // Scale around the visible hand, not the camera (uniform scaling there is invisible).
   GlStateManager.translate(.56,-.52,-.72);
   scale();
   GlStateManager.translate(-.56,.52,.72);
 }
 public static void scale(){ClientPreferences p=preferences();if(p!=null&&p.enabled("itemSize")){double scale=p.option("itemScale");GlStateManager.scale(scale,scale,scale);}}
 public static void end(){if(mirrored){GL11.glFrontFace(previousFace);mirrored=false;}}
 public static boolean noHandBob(){ClientPreferences p=preferences();return p!=null&&p.enabled("noHandBob");}
 public static float swing(float original){ClientPreferences p=preferences();long now=System.nanoTime();double elapsed=lastFrame==0?0:Math.min(.1,(now-lastFrame)/1e9);lastFrame=now;if(p==null||!p.enabled("itemSize")||p.option("swingSpeed")==1){lastSwing=original;visual=original>0?original:1;return original;}boolean start=original>0&&(lastSwing<=0||original<lastSwing-.1f);if(start&&visual>=1)visual=Math.min(1,original*p.option("swingSpeed"));lastSwing=original;visual=Math.min(1,visual+elapsed*p.option("swingSpeed")/.3);return visual>=1?0:(float)visual;}
 public static double rodOrigin(EntityFishHook hook){ClientPreferences p=preferences();return p!=null&&p.enabled("leftHand")&&hook.angler==Minecraft.getMinecraft().thePlayer?.36:-.36;}
 public static float rodWidth(){ClientPreferences p=preferences();return p!=null&&p.enabled("packTweaks")?(float)p.option("rodWidth"):1;}
 public static WorldRenderer rodColor(WorldRenderer renderer,int r,int g,int b,int a){ClientPreferences p=preferences();if(p!=null&&p.enabled("packTweaks")){int color=Integer.parseInt(p.string("rodColor").substring(1),16);return renderer.color((color>>16)&255,(color>>8)&255,color&255,a);}return renderer.color(r,g,b,a);}
}
