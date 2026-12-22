package ru.mcapex.mod.forge;

import com.google.gson.JsonObject;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.opengl.GL11;
import java.util.*;

/** Original voxel models. Static meshes are compiled once; only poses and a few aura vertices animate. */
final class ApexCosmeticModels {
    private static final Map<String, Integer> LISTS = new HashMap<String, Integer>();
    static void render(List<String> slugs, ModelBiped body, boolean aura) { render(slugs, body, aura, 0); }
    static void render(List<String> slugs, ModelBiped body, boolean aura, float activity) { render(slugs, body, aura, activity, null, 0); }
    static void render(List<String> slugs, ModelBiped body, boolean aura, float activity, AbstractClientPlayer player, float partial) {
        double time = System.nanoTime() / 1e9;
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_LIGHTING_BIT);
        GL11.glDisable(GL11.GL_TEXTURE_2D); GL11.glDisable(GL11.GL_LIGHTING); GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glEnable(GL11.GL_BLEND); GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        try {
            for (String slug : slugs) {
                if(slug.startsWith("ws_")){ApexWorkshopModels.render(ApexWorkshopModels.MODELS.get(slug),body,aura,time,"",player,partial);continue;}
                JsonObject item = ApexCosmetics.CATALOG.get(slug); if (item == null) continue;
                String category = item.get("category").getAsString();
                GlStateManager.pushMatrix();
                if (category.equals("hat")) body.bipedHead.postRender(.0625f); else if (!category.equals("cape")) body.bipedBody.postRender(.0625f);
                if (category.equals("wings")) {
                    for (int side : new int[]{-1, 1}) {
                        GlStateManager.pushMatrix(); GlStateManager.translate(side * .16, .08, .18);
                        String style = item.get("style").getAsString();
                        double rate = style.equals("dragon") ? 1.65 : style.equals("ice") ? .85 : style.equals("astral") ? 1.2 : 2;
                        double amplitude = style.equals("dragon") ? 13 : style.equals("ice") ? 4 : 7;
                        GlStateManager.rotate((float) (side * (17 + Math.sin(time * rate) * amplitude * (1 + activity * .5))), 0, 1, 0);
                        GlStateManager.rotate((float) (side * Math.sin(time * rate + .5) * (style.equals("dragon") ? 4 : 2)), 0, 0, 1);
                        GlStateManager.scale(side, 1, 1); mesh(slug, item); if (aura) wingEffects(item, time); GlStateManager.popMatrix();
                    }
                } else if (category.equals("aura")) {
                    if (aura) aura(item, time);
                } else {
                    if (category.equals("cape")) { ApexCapePose.apply(player, partial); GlStateManager.translate(0, .02, .17); }
                    mesh(slug, item);
                }
                GlStateManager.popMatrix();
            }
        } finally { GL11.glPopAttrib(); }
    }
    private static void mesh(String slug, JsonObject item) {
        Integer list = LISTS.get(slug);
        if (list == null) {
            list = GL11.glGenLists(1); GL11.glNewList(list, GL11.GL_COMPILE);
            build(item); GL11.glEndList(); LISTS.put(slug, list);
        }
        GL11.glCallList(list);
    }
    private static void build(JsonObject item) {
        int color = Integer.parseInt(item.get("color").getAsString().substring(1), 16);
        String style = item.get("style").getAsString(), category = item.get("category").getAsString();
        if (category.equals("wings")) {
            if (style.equals("dragon")) {
                float[][] edge = {{.08f,.02f},{.34f,-.38f},{.77f,-.60f},{1.24f,-.43f},{.96f,-.02f},{1.05f,.64f},{.73f,.39f},{.62f,1.08f},{.41f,.68f},{.08f,.83f}};
                GL11.glBegin(GL11.GL_TRIANGLE_FAN);GL11.glColor4f((color>>16&255)/255f*.65f,(color>>8&255)/255f*.65f,(color&255)/255f*.65f,1);GL11.glVertex3f(.28f,.22f,.01f);
                for(int n=0;n<=edge.length;n++){float[] point=edge[n%edge.length];GL11.glVertex3f(point[0],point[1],.01f);}GL11.glEnd();
                for(int n=0;n<edge.length;n++)bone(edge[n][0],edge[n][1],edge[(n+1)%edge.length][0],edge[(n+1)%edge.length][1],color,.035f);
                bone(.08f,.02f,.77f,-.60f,color,.055f);bone(.08f,.02f,1.05f,.64f,color,.035f);bone(.08f,.02f,.62f,1.08f,color,.035f);
                box(.75f,-.66f,-.015f,.07f,.13f,.06f,0xF5D6E4);box(1.2f,-.49f,-.015f,.07f,.11f,.06f,0xF5D6E4);
            } else if (style.equals("ice")) {
                bone(.06f,.04f,.85f,-.58f,0xCDEFFF,.045f);
                for(int i=0;i<7;i++){
                    float cx=.22f+i*.145f,cy=-.20f-i*.035f;
                    crystal(cx,cy,.02f,.10f,.58f-i*.035f,0x91CCF0);
                    crystal(cx+.025f,cy+.42f,.04f,.065f,.28f,0xDCEFFF);
                }
                crystal(.72f,-.56f,.03f,.12f,.25f,0xF5FFFF);
            } else if (style.equals("astral")) {
                float[][] points={{.08f,.1f},{.3f,-.25f},{.76f,-.58f},{1.15f,-.26f},{1.02f,.36f},{.65f,.92f},{.26f,.58f}};
                for(int i=0;i<points.length;i++){float[] a=points[i],b=points[(i+1)%points.length];bone(a[0],a[1],b[0],b[1],color,.018f);star(a[0],a[1],.01f,i==2?.09f:.055f,0xF0DEFF);}
                bone(.3f,-.25f,.65f,.92f,shade(color,.6f),.014f);bone(.76f,-.58f,.26f,.58f,shade(color,.6f),.014f);
                crystal(.61f,.22f,.01f,.09f,.14f,0xCFABF5);
            } else {
                for (int i = 0; i < 10; i++) {
                    float x = i * .105f, y = -.12f - (float)Math.sin(i / 9d * Math.PI) * .27f + i * .025f;
                    box(x, y, i * .003f, .15f, 1.18f - i * .045f, .05f, shade(color, .65f + i * .035f));
                    box(x + .018f, y, -.022f, .10f, .38f, .035f, shade(0xEFE7FF,.78f+i*.02f));
                    box(x + .045f, y + .33f, -.024f, .025f, .45f-i*.02f, .022f, color);
                }
            }
        } else if (category.equals("hat")) {
            if (style.equals("crown")) {
                box(-.28f, -.58f, -.28f, .56f, .1f, .56f, color);
                for (int side = 0; side < 4; side++) for (int i = 0; i < 3; i++) {
                    float a = -.25f + i * .21f;
                    box(side < 2 ? a : side == 2 ? -.28f : .22f, -.72f, side < 2 ? side == 0 ? -.28f : .22f : a, .065f, .18f, .065f, color);
                }
                box(-.04f, -.57f, -.3f, .08f, .09f, .035f, 0xBA8BF3);
            } else if (style.equals("witch")) {
                box(-.39f, -.54f, -.39f, .78f, .06f, .78f, shade(color, .45f));
                for (int i = 0; i < 5; i++) { float size = .46f - i * .075f; box(-size / 2 + i * .025f, -.56f - i * .11f, -size / 2, size, .12f, size, shade(color, .6f + i * .07f)); }
                box(-.25f, -.59f, -.25f, .5f, .065f, .5f, 0xCDB594);
            } else if (style.equals("halo")) {
                for (int i = 0; i < 20; i++) { double angle = i * Math.PI * 2 / 20; box((float) Math.cos(angle) * .3f - .04f, -.76f, (float) Math.sin(angle) * .3f - .04f, .08f, .035f, .08f, color); }
            } else {
                box(-.34f, -.54f, -.07f, .68f, .055f, .14f, color);
                box(-.34f, -.5f, -.08f, .07f, .22f, .16f, color); box(.27f, -.5f, -.08f, .07f, .22f, .16f, color);
                box(-.36f, -.38f, -.14f, .12f, .23f, .24f, shade(color, .6f)); box(.24f, -.38f, -.14f, .12f, .23f, .24f, shade(color, .6f));
            }
        } else if (category.equals("cape")) {
            box(-.30f, 0, 0, .6f, .98f, .025f, shade(color, .35f));
            for (int i = 0; i < 8; i++) box(-.3f, .82f + i * .02f, .026f, .6f, .02f, .008f, shade(color, .5f + i * .06f));
            if (style.equals("apex")) {
                for (int i = 0; i < 6; i++) { float y = .2f + i * .045f, offset = i * .022f; box(-.03f - offset, y, .03f, .04f, .05f, .015f, 0xDDC9FF); box(offset, y, .03f, .04f, .05f, .015f, 0xDDC9FF); }
                box(-.1f, .38f, .03f, .2f, .035f, .015f, 0xDDC9FF);
            } else for (int i = 0; i < 20; i++) box(-.26f + ((i * 13) % 17) / 17f * .5f, .1f + ((i * 7) % 19) / 19f * .63f, .03f, .018f, .025f, .01f, i % 2 == 0 ? color : 0xE8DFFD);
        }
    }
    private static void aura(JsonObject item, double time) {
        int c = Integer.parseInt(item.get("color").getAsString().substring(1), 16);
        String style = item.get("style").getAsString();
        GL11.glDepthMask(false); GL11.glBegin(GL11.GL_QUADS);
        for (int i = 0; i < 18; i++) {
            double angle = time * .8 + i * Math.PI * 2 / 18;
            float radius = style.equals("orbit") ? .55f : .42f + (i % 3) * .08f;
            float x = (float) Math.cos(angle) * radius, z = (float) Math.sin(angle) * radius;
            float y = style.equals("orbit") ? .45f + (float) Math.sin(angle * 2) * .4f : 1.4f - (float) ((time * .17 + i / 18d) % 1) * 1.9f;
            float s = i % 3 == 0 ? .022f : .012f;
            GL11.glColor4f((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, .65f);
            GL11.glVertex3f(x - s, y, z); GL11.glVertex3f(x, y - s, z); GL11.glVertex3f(x + s, y, z); GL11.glVertex3f(x, y + s, z);
            GL11.glVertex3f(x, y, z - s); GL11.glVertex3f(x, y - s, z); GL11.glVertex3f(x, y, z + s); GL11.glVertex3f(x, y + s, z);
        }
        GL11.glEnd(); GL11.glDepthMask(true);
    }
    private static void wingEffects(JsonObject item,double time){
        String style=item.get("style").getAsString();int c=style.equals("dragon")?0xF5A06D:style.equals("ice")?0xD8F6FF:0xD3B4FF;
        GL11.glDepthMask(false);
        for(int i=0;i<7;i++){
            double life=(time*(style.equals("dragon")?.35:.18)+i/7d)%1;
            float px=.22f+(i%4)*.26f+(float)Math.sin(time+i)*.04f;
            float py=style.equals("ice")?(float)(-.5+life*1.7):(float)(.9-life*1.4);
            float pz=.1f+(float)Math.sin(time*.7+i)*.13f;
            float size=(float)Math.sin(life*Math.PI)*.026f;
            if(style.equals("astral")){px=.65f+(float)Math.cos(time*.65+i)*.48f;py=.18f+(float)Math.sin(time*.65+i)*.72f;size=.018f;}
            GL11.glColor4f((c>>16&255)/255f,(c>>8&255)/255f,(c&255)/255f,(float)Math.sin(life*Math.PI)*.75f);
            GL11.glBegin(GL11.GL_QUADS);GL11.glVertex3f(px-size,py,pz);GL11.glVertex3f(px,py-size*2,pz);GL11.glVertex3f(px+size,py,pz);GL11.glVertex3f(px,py+size*2,pz);GL11.glEnd();
        }
        GL11.glDepthMask(true);
    }
    private static void star(float x,float y,float z,float size,int color){
        box(x-size/5,y-size,z,size*.4f,size*2,.03f,color);box(x-size,y-size/5,z,size*2,size*.4f,.03f,color);
    }
    private static void crystal(float x,float y,float z,float width,float height,int c){
        float[][] v={{x,y-height,z},{x-width,y,z},{x,y,z-width},{x+width,y,z},{x,y,z+width},{x,y+height,z}};
        int[][] f={{0,1,2},{0,2,3},{0,3,4},{0,4,1},{5,2,1},{5,3,2},{5,4,3},{5,1,4}};
        GL11.glBegin(GL11.GL_TRIANGLES);for(int i=0;i<f.length;i++){float shade=.55f+(i%4)*.12f;GL11.glColor4f((c>>16&255)/255f*shade,(c>>8&255)/255f*shade,(c&255)/255f*shade,1);for(int j:f[i])GL11.glVertex3f(v[j][0],v[j][1],v[j][2]);}GL11.glEnd();
    }
    private static void bone(float x1,float y1,float x2,float y2,int color,float width){
        GlStateManager.pushMatrix();GlStateManager.translate(x1,y1,-.01);GlStateManager.rotate((float)Math.toDegrees(Math.atan2(y2-y1,x2-x1)),0,0,1);box(0,-width/2,0,(float)Math.hypot(x2-x1,y2-y1),width,.05f,color);GlStateManager.popMatrix();
    }
    private static int shade(int c, float factor) { return ((int) ((c >> 16 & 255) * factor) << 16) | ((int) ((c >> 8 & 255) * factor) << 8) | (int) ((c & 255) * factor); }
    private static void box(float x, float y, float z, float w, float h, float d, int color) {
        float[][] v = {{x,y,z},{x+w,y,z},{x+w,y+h,z},{x,y+h,z},{x,y,z+d},{x+w,y,z+d},{x+w,y+h,z+d},{x,y+h,z+d}};
        int[][] faces = {{0,1,2,3},{5,4,7,6},{4,0,3,7},{1,5,6,2},{4,5,1,0},{3,2,6,7}};
        GL11.glBegin(GL11.GL_QUADS);
        for (int i = 0; i < faces.length; i++) { float light = i == 4 ? 1 : i == 5 ? .55f : i < 2 ? .82f : .68f;
            GL11.glColor4f((color >> 16 & 255) / 255f * light, (color >> 8 & 255) / 255f * light, (color & 255) / 255f * light, 1);
            for (int vertex : faces[i]) GL11.glVertex3f(v[vertex][0], v[vertex][1], v[vertex][2]);
        }
        GL11.glEnd();
    }
}
