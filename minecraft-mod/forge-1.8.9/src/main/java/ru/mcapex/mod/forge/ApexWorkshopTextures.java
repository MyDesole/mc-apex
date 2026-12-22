package ru.mcapex.mod.forge;

import com.google.gson.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;
import java.util.*;

final class ApexWorkshopTextures {
    private static final IdentityHashMap<JsonObject,String> KEYS=new IdentityHashMap<JsonObject,String>();
    private static final LinkedHashMap<String,Sprite> CACHE=new LinkedHashMap<String,Sprite>(16,.75f,true);
    private static final class Sprite {DynamicTexture texture;ResourceLocation location;int frame=-1;}
    static boolean bind(JsonObject doc,JsonObject surface,double time){
        if(surface==null)return false;
        JsonObject texture=null;for(JsonElement value:LauncherBridge.array(doc,"textures")){JsonObject t=value.getAsJsonObject();if(t.get("id").equals(surface.get("texture"))){texture=t;break;}}
        if(texture==null)return false;JsonArray frames=texture.getAsJsonArray("frames");if(frames.size()==0)return false;
        int width=texture.get("width").getAsInt(),height=texture.get("height").getAsInt();if(width<1||height<1||width>128||height>128||frames.size()>16)return false;
        long total=0;for(JsonElement f:frames)total+=f.getAsJsonObject().get("duration").getAsInt();if(total<=0)return false;
        double t=(time*1000*surface.get("speed").getAsDouble())%total;int frame=0;while(frame<frames.size()-1&&t>=frames.get(frame).getAsJsonObject().get("duration").getAsInt()){t-=frames.get(frame).getAsJsonObject().get("duration").getAsInt();frame++;}
        String key=KEYS.get(texture);if(key==null){if(KEYS.size()>=128)KEYS.clear();key=texture.get("id").getAsString()+":"+texture.toString().hashCode();KEYS.put(texture,key);}Sprite sprite=CACHE.get(key);
        if(sprite==null){sprite=new Sprite();sprite.texture=new DynamicTexture(width,height);sprite.location=Minecraft.getMinecraft().getTextureManager().getDynamicTextureLocation("workshop-texture",sprite.texture);CACHE.put(key,sprite);while(CACHE.size()>32){String oldest=CACHE.keySet().iterator().next();Minecraft.getMinecraft().getTextureManager().deleteTexture(CACHE.remove(oldest).location);}}
        if(sprite.frame!=frame){byte[] rgba=Base64.getDecoder().decode(frames.get(frame).getAsJsonObject().get("pixels").getAsString());if(rgba.length!=width*height*4)return false;int[] pixels=sprite.texture.getTextureData();for(int i=0;i<width*height;i++)pixels[i]=(rgba[i*4+3]&255)<<24|(rgba[i*4]&255)<<16|(rgba[i*4+1]&255)<<8|(rgba[i*4+2]&255);sprite.texture.updateDynamicTexture();sprite.frame=frame;}
        Minecraft.getMinecraft().getTextureManager().bindTexture(sprite.location);return true;
    }
}
