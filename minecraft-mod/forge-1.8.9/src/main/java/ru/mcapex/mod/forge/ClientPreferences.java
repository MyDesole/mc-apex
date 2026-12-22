package ru.mcapex.mod.forge;

import com.google.gson.*;
import net.minecraft.client.Minecraft;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

final class ClientPreferences {
    static final class Module {
        final String id,category,icon;String title,description;private String rawTitle,rawDescription;
        final boolean hud,enabled;
        final double x,y;
        Module(JsonObject j) { id=j.get("id").getAsString();rawTitle=j.get("title").getAsString();rawDescription=j.get("description").getAsString();localize();category=j.get("category").getAsString();icon=j.get("icon").getAsString();hud=j.get("hud").getAsBoolean();enabled=j.get("enabled").getAsBoolean();x=j.get("x").getAsDouble();y=j.get("y").getAsDouble(); }
        void localize(){title=ApexI18n.tr(rawTitle);description=ApexI18n.tr(rawDescription);}
    }
    static final List<Module> MODULES=loadModules();
    private static List<Module> loadModules() {
        try(Reader reader=new InputStreamReader(ClientPreferences.class.getResourceAsStream("/modules.json"),StandardCharsets.UTF_8)) {
            List<Module> list=new ArrayList<Module>();for(JsonElement item:new JsonParser().parse(reader).getAsJsonArray())list.add(new Module(item.getAsJsonObject()));return Collections.unmodifiableList(list);
        }catch(Exception e){throw new IllegalStateException("APEX module catalog is missing",e);}
    }
    private final Path file;
    private final ExecutorService disk=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"apex-preferences");t.setDaemon(true);return t;});
    private JsonObject data;
    private long epoch,lastSaved=-1,lastChange,lastSync;
    private boolean dirty,syncing;
    private String revision="";
    ClientPreferences(File gameDirectory) {
        file=new File(gameDirectory,"config/apex-client.json").toPath();
        JsonObject saved=new JsonObject();
        try(Reader r=Files.newBufferedReader(file,StandardCharsets.UTF_8)){saved=new JsonParser().parse(r).getAsJsonObject();}catch(Exception ignored){}
        data=normalize(saved);refreshLanguage();lastChange=System.currentTimeMillis();
    }
    static JsonObject copy(JsonObject value){return new JsonParser().parse(value.toString()).getAsJsonObject();}
    static JsonObject object(JsonObject parent,String key){JsonElement v=parent.get(key);return v!=null&&v.isJsonObject()?v.getAsJsonObject():new JsonObject();}
    static double number(JsonObject o,String key,double fallback,double min,double max){try{double n=o.get(key).getAsDouble();return Double.isNaN(n)||Double.isInfinite(n)?fallback:Math.max(min,Math.min(max,n));}catch(Exception e){return fallback;}}
    private static boolean bool(JsonObject o,String key,boolean fallback){JsonElement v=o.get(key);return v!=null&&v.isJsonPrimitive()&&v.getAsJsonPrimitive().isBoolean()?v.getAsBoolean():fallback;}
    static JsonObject normalize(JsonObject source){
        JsonObject out=new JsonObject(),hud=new JsonObject(),layout=new JsonObject();
        for(Module m:MODULES){hud.addProperty(m.id,bool(object(source,"hud"),m.id,m.enabled));JsonObject p=object(object(source,"layout"),m.id),pos=new JsonObject();pos.addProperty("x",number(p,"x",m.x,0,1));pos.addProperty("y",number(p,"y",m.y,0,1));pos.addProperty("scale",number(p,"scale",1,.6,2));if(p.has("opacity")&&!p.get("opacity").isJsonNull()){double opacity=number(p,"opacity",-1,0,100);if(opacity>=0)pos.addProperty("opacity",opacity);}if(p.has("radius")&&!p.get("radius").isJsonNull()){double radius=number(p,"radius",-1,0,12);if(radius>=0)pos.addProperty("radius",radius);}for(String key:new String[]{"backgroundColor","textColor","accentColor","borderColor","borderColor2"}){String color=LauncherBridge.value(p,key,"");if(color.matches("#[a-fA-F0-9]{6}"))pos.addProperty(key,color.toLowerCase(Locale.ROOT));}String border=LauncherBridge.value(p,"borderStyle","");if(Arrays.asList(ApexHudBorder.STYLES).contains(border))pos.addProperty("borderStyle",border);for(String key:new String[]{"borderWidth","borderOpacity","borderSpeed"})if(p.has(key))pos.addProperty(key,number(p,key,key.equals("borderOpacity")?85:1,key.equals("borderOpacity")?0:key.equals("borderWidth")?.5:.25,key.equals("borderOpacity")?100:key.equals("borderWidth")?4:3));String font=LauncherBridge.value(p,"font","");if(Arrays.asList("minecraft","golos","bold").contains(font))pos.addProperty("font",font);if(p.has("text")&&p.get("text").isJsonPrimitive()){String text=p.get("text").getAsString().replaceAll("[\\x00-\\x08\\x0b-\\x1f\\x7f]","");pos.addProperty("text",text.substring(0,Math.min(240,text.length())));}layout.add(m.id,pos);}
        JsonObject a=object(source,"appearance"),appearance=new JsonObject();appearance.addProperty("language",LauncherBridge.value(a,"language","ru").equals("en")?"en":"ru");
        appearance.addProperty("glass",bool(a,"glass",true));appearance.addProperty("menuOpacity",number(a,"menuOpacity",55,20,90));appearance.addProperty("opacity",number(a,"opacity",24,0,90));appearance.addProperty("hudScale",number(a,"hudScale",1,.6,1.8));appearance.addProperty("shadow",bool(a,"shadow",true));appearance.addProperty("scoreboardNumbers",bool(a,"scoreboardNumbers",false));
        String accent=LauncherBridge.value(a,"accent","#a78bfa");appearance.addProperty("accent",accent.matches("#[a-fA-F0-9]{6}")?accent:"#a78bfa");
        String crosshair=LauncherBridge.value(a,"crosshair","cross");appearance.addProperty("crosshair",Arrays.asList("cross","dot","circle","chevron").contains(crosshair)?crosshair:"cross");
        String sprintMode=LauncherBridge.value(a,"sprintMode","toggle");appearance.addProperty("sprintMode",Arrays.asList("toggle","hold","always").contains(sprintMode)?sprintMode:"toggle");appearance.addProperty("sprintDefaultOn",bool(a,"sprintDefaultOn",true));
        appearance.addProperty("crosshairSize",number(a,"crosshairSize",5,2,10));appearance.addProperty("crosshairGap",number(a,"crosshairGap",2,0,5));appearance.addProperty("crosshairThickness",number(a,"crosshairThickness",1,1,3));appearance.addProperty("zoomFactor",number(a,"zoomFactor",3,2,6));
        appearance.addProperty("menuAnimationDuration",number(a,"menuAnimationDuration",140,80,240));appearance.addProperty("motionBlurStrength",Math.round(number(a,"motionBlurStrength",1,1,3)));
        appearance.addProperty("chatBackgroundOpacity",number(a,"chatBackgroundOpacity",18,0,100));appearance.addProperty("chatTextOpacity",number(a,"chatTextOpacity",100,0,100));
        appearance.addProperty("crosshairOpacity",number(a,"crosshairOpacity",100,0,100));appearance.addProperty("crosshairTargetEnabled",bool(a,"crosshairTargetEnabled",true));
        String target=LauncherBridge.value(a,"crosshairTarget","#ff8c9f");appearance.addProperty("crosshairTarget",target.matches("#[a-fA-F0-9]{6}")?target:"#ff8c9f");
        appearance.addProperty("fireHeight",number(a,"fireHeight",100,0,100));appearance.addProperty("waterOpacity",number(a,"waterOpacity",100,0,100));appearance.addProperty("particleDensity",number(a,"particleDensity",100,10,100));appearance.addProperty("hideOwnArmor",bool(a,"hideOwnArmor",false));
        for(String[] color:new String[][]{{"rodColor","#a78bfa"},{"fireballTrailColor","#a78bfa"}}){String value=LauncherBridge.value(a,color[0],color[1]);appearance.addProperty(color[0],value.matches("#[a-fA-F0-9]{6}")?value:color[1]);}
        appearance.addProperty("itemScale",number(a,"itemScale",1,.25,2.5));appearance.addProperty("itemX",number(a,"itemX",0,-.8,.8));appearance.addProperty("itemY",number(a,"itemY",0,-.8,.8));appearance.addProperty("itemZ",number(a,"itemZ",0,-1.5,1.5));appearance.addProperty("swingSpeed",Math.round(number(a,"swingSpeed",1,.25,2)*4)/4d);appearance.addProperty("rodWidth",number(a,"rodWidth",1,1,5));appearance.addProperty("fireballTrailLength",number(a,"fireballTrailLength",20,6,40));appearance.addProperty("fireballTrailWidth",number(a,"fireballTrailWidth",2,1,4));appearance.addProperty("fireballPrediction",bool(a,"fireballPrediction",true));appearance.addProperty("mlgTargetY",Math.round(number(a,"mlgTargetY",64,0,255)));appearance.addProperty("mlgAutoTarget",bool(a,"mlgAutoTarget",true));
        for(String[] flag:new String[][]{{"hitboxPlayers","true"},{"hitboxHostiles","false"},{"hitboxAnimals","false"},{"hitboxItems","false"},{"hitboxProjectiles","false"},{"hitboxOthers","false"},{"hitboxSelf","false"},{"hitboxReachColor","true"}})appearance.addProperty(flag[0],bool(a,flag[0],Boolean.parseBoolean(flag[1])));
        String playerFilter=LauncherBridge.value(a,"hitboxPlayerFilter","all");appearance.addProperty("hitboxPlayerFilter",Arrays.asList("all","enemies","allies").contains(playerFilter)?playerFilter:"all");
        appearance.addProperty("hitboxWidth",number(a,"hitboxWidth",1.5,.5,6));appearance.addProperty("blockOverlayWidth",number(a,"blockOverlayWidth",2,.5,6));String blockStyle=LauncherBridge.value(a,"blockOverlayStyle","outline");appearance.addProperty("blockOverlayStyle",Arrays.asList("outline","pulse","rainbow","scan").contains(blockStyle)?blockStyle:"outline");appearance.addProperty("blockOverlaySmooth",bool(a,"blockOverlaySmooth",true));appearance.addProperty("blockOverlayGlow",bool(a,"blockOverlayGlow",false));appearance.addProperty("blockOverlayFill",number(a,"blockOverlayFill",0,0,50));appearance.addProperty("blockOverlayDuration",number(a,"blockOverlayDuration",140,80,300));appearance.addProperty("blockOverlaySpeed",number(a,"blockOverlaySpeed",1,.25,3));String blockColor=LauncherBridge.value(a,"blockOverlayColor","#a78bfa");appearance.addProperty("blockOverlayColor",blockColor.matches("#[a-fA-F0-9]{6}")?blockColor:"#a78bfa");
        for(String[] color:new String[][]{{"hitboxColor","#ffffff"},{"hitboxReachColorValue","#ff4545"}}){String value=LauncherBridge.value(a,color[0],color[1]);appearance.addProperty(color[0],value.matches("#[a-fA-F0-9]{6}")?value:color[1]);}
        for(String[] flag:new String[][]{{"hitSound","true"},{"hitColorPlayersOnly","true"},{"counterBlocks","true"},{"counterPearls","true"},{"counterApples","true"},{"counterPotions","false"}})appearance.addProperty(flag[0],bool(a,flag[0],Boolean.parseBoolean(flag[1])));
        appearance.addProperty("comboTimeout",number(a,"comboTimeout",3000,1000,6000));appearance.addProperty("hitMarkerSize",number(a,"hitMarkerSize",5,2,12));appearance.addProperty("hitSoundVolume",number(a,"hitSoundVolume",30,0,100));appearance.addProperty("hitColorOpacity",number(a,"hitColorOpacity",30,5,80));appearance.addProperty("bridgeCoachBest",Math.round(number(a,"bridgeCoachBest",0,0,100000)));
        for(String[] color:new String[][]{{"hitMarkerColor","#ffffff"},{"hitColorValue","#b58be7"}}){String value=LauncherBridge.value(a,color[0],color[1]);appearance.addProperty(color[0],value.matches("#[a-fA-F0-9]{6}")?value:color[1]);}
        out.add("hud",hud);out.add("layout",layout);out.add("appearance",appearance);return out;
    }
    private void refreshLanguage(){ApexI18n.setLanguage(string("language"));for(Module module:MODULES)module.localize();}
    boolean enabled(String id){return bool(data.getAsJsonObject("hud"),id,false);}
    void toggle(String id){data.getAsJsonObject("hud").addProperty(id,!enabled(id));changed();}
    JsonObject position(String id){return data.getAsJsonObject("layout").getAsJsonObject(id);}
    String style(String id,String key,String fallback){return LauncherBridge.value(position(id),key,fallback);}
    int color(String id,String key,int fallback){try{return Integer.parseInt(style(id,key,"" ).substring(1),16);}catch(Exception e){return fallback;}}
    void setStyle(String id,String key,String value){position(id).addProperty(key,value);data=normalize(data);refreshLanguage();changed();}
    void resetStyle(String id){for(String key:new String[]{"backgroundColor","textColor","accentColor","font","text","borderStyle","borderColor","borderColor2","borderWidth","borderOpacity","borderSpeed"})position(id).remove(key);changed();}
    double borderNumber(String id,String key,double fallback){return number(position(id),key,fallback,key.equals("borderOpacity")?0:key.equals("borderWidth")?.5:.25,key.equals("borderOpacity")?100:key.equals("borderWidth")?4:3);}
    void styleNumber(String id,String key,double value){position(id).addProperty(key,value);data=normalize(data);changed();}
    double radius(String id){return number(position(id),"radius",3,0,12);}
    void radius(String id,double value){position(id).addProperty("radius",Math.max(0,Math.min(12,value)));changed();}
    double opacity(String id){return number(position(id),"opacity",option("opacity"),0,100);}
    void opacity(String id,double value){position(id).addProperty("opacity",Math.max(0,Math.min(100,value)));changed();}
    void inheritOpacity(String id){position(id).remove("opacity");changed();}
    JsonObject appearance(){return data.getAsJsonObject("appearance");}
    int accent(){return Integer.parseInt(appearance().get("accent").getAsString().substring(1),16);}
    double option(String key){return appearance().get(key).getAsDouble();}
    boolean flag(String key){return appearance().get(key).getAsBoolean();}
    String string(String key){return appearance().get(key).getAsString();}
    void option(String key,double value){appearance().addProperty(key,value);data=normalize(data);refreshLanguage();changed();}
    void option(String key,String value){appearance().addProperty(key,value);data=normalize(data);refreshLanguage();changed();}
    void toggleFlag(String key){appearance().addProperty(key,!flag(key));changed();}
    void position(String id,double x,double y){JsonObject p=position(id);p.addProperty("x",Math.max(0,Math.min(1,x)));p.addProperty("y",Math.max(0,Math.min(1,y)));changed();}
    void scale(String id,double delta){JsonObject p=position(id);p.addProperty("scale",number(p,"scale",1,.6,2)+delta);data=normalize(data);refreshLanguage();changed();}
    void resetPosition(Module m){JsonObject p=position(m.id);p.addProperty("x",m.x);p.addProperty("y",m.y);p.addProperty("scale",1);changed();}
    void resetLayout(){for(Module m:MODULES)resetPosition(m);}
    private void changed(){epoch++;dirty=true;lastChange=System.currentTimeMillis();}
    private void persist(){
        final String snapshot=new GsonBuilder().setPrettyPrinting().create().toJson(data);lastSaved=epoch;
        disk.execute(()->{try{Files.createDirectories(file.getParent());Path temp=file.resolveSibling(file.getFileName()+".tmp");Files.write(temp,snapshot.getBytes(StandardCharsets.UTF_8));try{Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}catch(AtomicMoveNotSupportedException e){Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);}}catch(IOException e){System.err.println("APEX: could not save client preferences: "+e.getMessage());}});
    }
    void flush(){if(lastSaved!=epoch)persist();}
    void tick(boolean editing){
        long now=System.currentTimeMillis();if(lastSaved!=epoch&&now-lastChange>250)persist();
        if(!LauncherBridge.available()||syncing||now-lastSync<3000||editing&&!dirty)return;
        lastSync=now;syncing=true;final long requested=epoch;final boolean writing=dirty;
        LauncherBridge.request(writing?"updateClientPreferences":"clientPreferences",writing?copy(data):null,(response,error)->Minecraft.getMinecraft().addScheduledTask(()->{
            syncing=false;if(error!=null||response==null||requested!=epoch)return;
            String next=LauncherBridge.value(response,"revision","");
            if(writing||!revision.equals(next)){data=normalize(response);refreshLanguage();epoch++;dirty=false;persist();}
            revision=next;
        }));
    }
}
