package ru.mcapex.mod.forge;

import com.google.gson.*;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.opengl.GL11;
import java.util.*;

final class ApexWorkshopModels {
    static final Map<String,JsonObject> MODELS=new LinkedHashMap<String,JsonObject>();
    static JsonObject privatePreview;
    static void render(JsonObject doc,ModelBiped body,boolean effects,double time,String selected){render(doc,body,effects,time,selected,null,0);}
    static void render(JsonObject doc,ModelBiped body,boolean effects,double time,String selected,Set<String> selection){render(doc,body,effects,time,selected,null,0,selection);}
    static void render(JsonObject doc,ModelBiped body,boolean effects,double time,String selected,AbstractClientPlayer player,float partial){render(doc,body,effects,time,selected,player,partial,null);}
    private static void render(JsonObject doc,ModelBiped body,boolean effects,double time,String selected,AbstractClientPlayer player,float partial,Set<String> selection){
        if(doc==null)return;
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT|GL11.GL_CURRENT_BIT|GL11.GL_COLOR_BUFFER_BIT|GL11.GL_DEPTH_BUFFER_BIT|GL11.GL_LIGHTING_BIT);
        GL11.glDisable(GL11.GL_TEXTURE_2D);GL11.glDisable(GL11.GL_LIGHTING);GL11.glDisable(GL11.GL_CULL_FACE);GL11.glEnable(GL11.GL_BLEND);GL11.glBlendFunc(GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA);
        try{
            JsonArray parts=LauncherBridge.array(doc,"parts");
            for(int i=0;i<Math.min(256,parts.size());i++){
                JsonObject p=parts.get(i).getAsJsonObject();GlStateManager.pushMatrix();
                if(LauncherBridge.value(p,"anchor","body").equals("head"))body.bipedHead.postRender(.0625f);else if(!LauncherBridge.value(doc,"category","").equals("cape"))body.bipedBody.postRender(.0625f);
                if(LauncherBridge.value(doc,"category","").equals("cape"))ApexCapePose.apply(player,partial);
                JsonArray position=p.getAsJsonArray("position"),size=p.getAsJsonArray("size"),rotation=p.getAsJsonArray("rotation");
                JsonObject a=p.getAsJsonObject("animation");
                ApexMotion motion=a.has("keys")?new ApexMotion(a.getAsJsonArray("keys"),time/a.get("period").getAsDouble()):null;
                GlStateManager.translate((motion==null?number(position,0):motion.sample("position",0))/16,(motion==null?number(position,1):motion.sample("position",1))/16,(motion==null?number(position,2):motion.sample("position",2))/16);
                JsonArray pivot=LauncherBridge.array(p,"pivot");if(pivot.size()==3)GlStateManager.translate(number(pivot,0)/16,number(pivot,1)/16,number(pivot,2)/16);
                int axis=a.get("axis").getAsInt();double wave=motion!=null?0:Math.sin(time*2*Math.PI/a.get("period").getAsDouble()+Math.toRadians(a.get("phase").getAsDouble()))*a.get("amplitude").getAsDouble();
                GlStateManager.rotate((float)((motion==null?number(rotation,0):motion.sample("rotation",0))+(axis==0?wave:0)),1,0,0);GlStateManager.rotate((float)((motion==null?number(rotation,1):motion.sample("rotation",1))+(axis==1?wave:0)),0,1,0);GlStateManager.rotate((float)((motion==null?number(rotation,2):motion.sample("rotation",2))+(axis==2?wave:0)),0,0,1);
                if(pivot.size()==3)GlStateManager.translate(-number(pivot,0)/16,-number(pivot,1)/16,-number(pivot,2)/16);
                if(motion!=null)GlStateManager.scale(motion.sample("size",0)/number(size,0),motion.sample("size",1)/number(size,1),motion.sample("size",2)/number(size,2));
                color(LauncherBridge.value(p,"color","#bba0ed"),p.get("opacity").getAsFloat());
                double w=number(size,0)/16,h=number(size,1)/16,d=number(size,2)/16;
                JsonObject surface=p.has("surface")?p.getAsJsonObject("surface"):null;
                if(ApexWorkshopTextures.bind(doc,surface,time)){GL11.glEnable(GL11.GL_TEXTURE_2D);GL11.glColor4f(1,1,1,p.get("opacity").getAsFloat());GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_S,GL11.GL_REPEAT);GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_T,GL11.GL_REPEAT);if(p.has("shape"))ApexWorkshopShapes.render(p,surface);else textureBox(w,h,d,surface);GL11.glDisable(GL11.GL_TEXTURE_2D);}else if(p.has("shape"))ApexWorkshopShapes.render(p,null);else box(w,h,d);
                if(LauncherBridge.value(p,"id","").equals(selected)||selection!=null&&selection.contains(LauncherBridge.value(p,"id",""))){GL11.glColor4f(1,1,1,.75f);GL11.glPolygonMode(GL11.GL_FRONT_AND_BACK,GL11.GL_LINE);box(w+.005,h+.005,d+.005);GL11.glPolygonMode(GL11.GL_FRONT_AND_BACK,GL11.GL_FILL);}
                GlStateManager.popMatrix();
            }
            if(effects)for(JsonElement value:LauncherBridge.array(doc,"emitters")){
                JsonObject e=value.getAsJsonObject();int count=Math.min(8,e.get("count").getAsInt());double radius=e.get("radius").getAsDouble();String kind=LauncherBridge.value(e,"kind","orbit");
                for(int i=0;i<count;i++){double t=time*e.get("speed").getAsDouble()+i*2*Math.PI/count,x=Math.cos(t)*radius,y=Math.sin(t*.7)*2,z=Math.sin(t)*radius;
                    if(kind.equals("rise"))y=-(t*4%20);if(kind.equals("snow"))y=t*3%24-16;if(kind.equals("spark")){x*=Math.sin(t);z*=Math.sin(t);y=-Math.abs(Math.sin(t))*12;}
                    JsonArray pos=e.getAsJsonArray("position");GlStateManager.pushMatrix();body.bipedBody.postRender(.0625f);GlStateManager.translate((x+number(pos,0))/16,(y+number(pos,1))/16,(z+number(pos,2))/16);color(LauncherBridge.value(e,"color","#bba0ed"),.8f);box(.035,.035,.035);GlStateManager.popMatrix();
                }
            }
        }finally{GL11.glPopAttrib();}
    }
    private static double number(JsonArray a,int i){return a.get(i).getAsDouble();}
    private static void color(String hex,float opacity){int c=Integer.parseInt(hex.substring(1),16);GL11.glColor4f((c>>16&255)/255f,(c>>8&255)/255f,(c&255)/255f,opacity);}
    private static void textureBox(double w,double h,double d,JsonObject surface){double x=-w/2,y=-h/2,z=-d/2;double[][]v={{x,y,z},{x+w,y,z},{x+w,y+h,z},{x,y+h,z},{x,y,z+d},{x+w,y,z+d},{x+w,y+h,z+d},{x,y+h,z+d}};int[][]faces={{0,1,2,3},{5,4,7,6},{4,0,3,7},{1,5,6,2},{4,5,1,0},{3,2,6,7}};double aw=2*(w+d),ah=h+d;double[][]uv={{d/aw,d/ah,w/aw,h/ah},{(d+w+d)/aw,d/ah,w/aw,h/ah},{0,d/ah,d/aw,h/ah},{(d+w)/aw,d/ah,d/aw,h/ah},{d/aw,0,w/aw,d/ah},{(d+w)/aw,0,w/aw,d/ah}};JsonArray off=surface.getAsJsonArray("offset"),repeat=surface.getAsJsonArray("repeat");boolean atlas=LauncherBridge.value(surface,"mode","face").equals("box");GL11.glBegin(GL11.GL_QUADS);for(int i=0;i<6;i++)for(int n=0;n<4;n++){double u=(atlas?uv[i][0]:0)+((n==1||n==2)?(atlas?uv[i][2]:1)*repeat.get(0).getAsDouble():0)+off.get(0).getAsDouble(),vv=(atlas?uv[i][1]:0)+((n>=2)?(atlas?uv[i][3]:1)*repeat.get(1).getAsDouble():0)+off.get(1).getAsDouble();GL11.glTexCoord2d(u,vv);double[]p=v[faces[i][n]];GL11.glVertex3d(p[0],p[1],p[2]);}GL11.glEnd();}
    private static int cube;
    private static void box(double w,double h,double d){if(cube==0){cube=GL11.glGenLists(1);GL11.glNewList(cube,GL11.GL_COMPILE);unitBox();GL11.glEndList();}GlStateManager.pushMatrix();GlStateManager.scale(w,h,d);GL11.glCallList(cube);GlStateManager.popMatrix();}
    private static void unitBox(){double w=1,h=1,d=1;double x=-w/2,y=-h/2,z=-d/2;double[][]v={{x,y,z},{x+w,y,z},{x+w,y+h,z},{x,y+h,z},{x,y,z+d},{x+w,y,z+d},{x+w,y+h,z+d},{x,y+h,z+d}};int[][] faces={{0,1,2,3},{5,4,7,6},{4,0,3,7},{1,5,6,2},{4,5,1,0},{3,2,6,7}};GL11.glBegin(GL11.GL_QUADS);for(int[]f:faces)for(int n:f)GL11.glVertex3d(v[n][0],v[n][1],v[n][2]);GL11.glEnd();}
    static void fetch(Collection<String> slugs){JsonArray missing=new JsonArray();for(String slug:slugs)if(slug.matches("ws_[a-f0-9]{32}")&&!MODELS.containsKey(slug)&&missing.size()<8)missing.add(new JsonPrimitive(slug));if(missing.size()==0)return;JsonObject args=new JsonObject();args.add("slugs",missing);ApexClientFeatures.instance.request("workshopModels",args,(data,error)->{if(error!=null||data==null||!data.has("models")||!data.get("models").isJsonObject())return;for(Map.Entry<String,JsonElement>e:data.getAsJsonObject("models").entrySet())if(e.getValue().isJsonObject())MODELS.put(e.getKey(),e.getValue().getAsJsonObject());while(MODELS.size()>160)MODELS.remove(MODELS.keySet().iterator().next());});}
}
