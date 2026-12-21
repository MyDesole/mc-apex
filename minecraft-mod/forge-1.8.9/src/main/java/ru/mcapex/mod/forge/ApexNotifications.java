package ru.mcapex.mod.forge;
import com.google.gson.*;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.*;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import java.util.*;

public final class ApexNotifications {
    private long checked,cursor;private boolean fetching,bootstrapped;private final Deque<Toast> queue=new ArrayDeque<Toast>();
    private static class Toast{String title,body;long shown;Toast(String title,String body){this.title=title;this.body=body;}}
    @SubscribeEvent public void tick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END||!LauncherBridge.available()||fetching||System.currentTimeMillis()-checked<1000)return;checked=System.currentTimeMillis();fetching=true;JsonObject args=new JsonObject();args.addProperty("after",cursor);
        LauncherBridge.request("notificationEvents",args,(data,error)->Minecraft.getMinecraft().addScheduledTask(()->{fetching=false;if(error!=null||data==null)return;long next=(long)ClientPreferences.number(data,"cursor",0,0,Long.MAX_VALUE);if(bootstrapped&&next>=cursor&&ApexHud.instance!=null&&ApexHud.instance.preferences.enabled("notifications"))for(JsonElement item:LauncherBridge.array(data,"events")){JsonObject n=item.getAsJsonObject();if(queue.size()>=8)queue.removeFirst();queue.addLast(new Toast(LauncherBridge.value(n,"title","APEX").replace('§',' '),LauncherBridge.value(n,"body","").replace('§',' ')));}cursor=next;bootstrapped=true;}));
    }
    @SubscribeEvent public void hud(RenderGameOverlayEvent.Post event){if(event.type==RenderGameOverlayEvent.ElementType.ALL&&Minecraft.getMinecraft().currentScreen==null)draw(event.resolution.getScaledWidth(),event.resolution.getScaledHeight());}
    @SubscribeEvent public void gui(GuiScreenEvent.DrawScreenEvent.Post event){draw(event.gui.width,event.gui.height);}
    private void draw(int width,int height){
        if(queue.isEmpty()||ApexHud.instance==null||!ApexHud.instance.preferences.enabled("notifications"))return;long now=System.currentTimeMillis();Toast n=queue.peekFirst();if(n.shown==0)n.shown=now;if(now-n.shown>6500){queue.removeFirst();return;}int w=Math.min(210,width-20),x=width-w-10,y=height-95;ApexTheme.panel(x,y,w,64);ApexTheme.icon("message",x+10,y+11,15,0xCBA7EF);ApexTheme.BOLD.draw(ApexTheme.BOLD.trim(n.title,w-47),x+33,y+12,0xF0E3FC);String text=ApexTheme.TEXT.trim(n.body,w-24);ApexTheme.TEXT.draw(text,x+12,y+34,0xD6BFEB);ApexTheme.round(x+10,y+57,(w-20)*(1-(now-n.shown)/6500f),2,1,0x887E5AAC);
    }
}
