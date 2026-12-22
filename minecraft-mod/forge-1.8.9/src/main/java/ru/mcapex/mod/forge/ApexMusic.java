package ru.mcapex.mod.forge;
import com.google.gson.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;
import java.io.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.util.Base64;
final class ApexMusic {
 static JsonObject state=new JsonObject();static String error="";private static boolean busy;private static long next;private static String artwork="";private static ResourceLocation texture;
 static void tick(boolean wanted){if(!wanted||busy||System.currentTimeMillis()<next||!LauncherBridge.available())return;busy=true;next=System.currentTimeMillis()+1000;LauncherBridge.request("musicStatus",null,(data,problem)->Minecraft.getMinecraft().addScheduledTask(()->{busy=false;if(problem!=null){error=problem;next=System.currentTimeMillis()+10000;return;}state=data;error=LauncherBridge.value(data,"error","");updateArt(LauncherBridge.value(data,"cover",""));}));}
 static void command(String action,JsonObject args){LauncherBridge.request(action,args,(data,problem)->Minecraft.getMinecraft().addScheduledTask(()->{error=problem==null?"":problem;next=0;if(problem==null&&action.equals("musicSelect")&&data!=null){state=data;updateArt(LauncherBridge.value(data,"cover",""));}}));}
 static void control(String command,double position){JsonObject args=new JsonObject();args.addProperty("command",command);if(command.equals("seek"))args.addProperty("position",position);command("musicControl",args);}
 static boolean flag(String key){try{return state.has(key)&&state.get(key).getAsBoolean();}catch(Exception ignored){return false;}}
 static double number(String key){try{return Math.max(0,state.get(key).getAsDouble());}catch(Exception ignored){return 0;}}
 static String title(){return LauncherBridge.value(state,"title","");}
 static double progress(){return Math.min(1,number("position")/Math.max(1,number("duration")));}
 static String time(double s){return String.format(java.util.Locale.ROOT,"%d:%02d",(int)s/60,(int)s%60);}
 private static void updateArt(String value){if(value.equals(artwork))return;artwork=value;if(texture!=null){Minecraft.getMinecraft().getTextureManager().deleteTexture(texture);texture=null;}if(value.isEmpty()||value.length()>40000)return;try{BufferedImage image=ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(value)));if(image!=null&&image.getWidth()<=64&&image.getHeight()<=64)texture=Minecraft.getMinecraft().getTextureManager().getDynamicTextureLocation("apex-music",new DynamicTexture(image));}catch(Exception ignored){}}
 static void cover(int x,int y,int size){if(texture==null){ApexTheme.round(x,y,size,size,3,0x443E324E);ApexControlIcon.draw("music",x+size/2-8,y+size/2-8,16,0xCAB3E1);return;}Minecraft.getMinecraft().getTextureManager().bindTexture(texture);GlStateManager.color(1,1,1,1);Gui.drawModalRectWithCustomSizedTexture(x,y,0,0,size,size,size,size);}
}
