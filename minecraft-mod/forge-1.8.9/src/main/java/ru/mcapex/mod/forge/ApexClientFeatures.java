package ru.mcapex.mod.forge;
import com.google.gson.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.util.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraftforge.client.event.*;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.eventhandler.*;
import net.minecraftforge.fml.common.gameevent.*;
import org.lwjgl.input.Keyboard;
import java.util.*;

final class ApexClientFeatures {
 static ApexClientFeatures instance;
 final ApexHud hud;
 final double[] frames=new double[600];int frameCount,frameIndex;long previousFrame,lastPoll,lastReport,lastModeScan,cursor,lastMatch=-1;boolean polling;String mode="",status="";
 JsonArray invites=new JsonArray(),matches=new JsonArray();private JsonObject metrics;private long metricsAt;
 final KeyBinding saveClip=new KeyBinding("Сохранить клип APEX",Keyboard.KEY_F8,"APEX");
 private JsonObject pendingResult;private long resultAt,lastCustomResult;private final java.util.LinkedHashMap<String,Long> clips=new java.util.LinkedHashMap<String,Long>();private final java.util.Set<String> clipped=new java.util.LinkedHashSet<String>();
 void matchClip(String id){if(!hud.preferences.enabled("autoClips")||id.length()>100||!id.matches("[a-zA-Z0-9:_-]+")||!clipped.add(id))return;while(clipped.size()>128)clipped.remove(clipped.iterator().next());if(clips.size()<6)clips.put(id,System.currentTimeMillis()+2500);}

 ApexClientFeatures(ApexHud hud){net.minecraftforge.fml.common.network.NetworkRegistry.INSTANCE.newEventDrivenChannel("APEX|result").register(this);this.hud=hud;instance=this;ClientRegistry.registerKeyBinding(saveClip);}
 static boolean onApex(){Minecraft mc=Minecraft.getMinecraft();return mc.getCurrentServerData()!=null&&mc.getCurrentServerData().serverIP.toLowerCase(Locale.ROOT).matches("(apexpvp\\.pro|mc-apex\\.ru)(:[0-9]+)?");}
 @SubscribeEvent public void result(net.minecraftforge.fml.common.network.FMLNetworkEvent.ClientCustomPacketEvent event){if(!event.packet.channel().equals("APEX|result")||event.packet.payload().readableBytes()>16000)return;byte[] bytes=new byte[event.packet.payload().readableBytes()];event.packet.payload().getBytes(event.packet.payload().readerIndex(),bytes);try{JsonObject data=new JsonParser().parse(new String(bytes,"UTF-8")).getAsJsonObject();Minecraft.getMinecraft().addScheduledTask(()->{if(onApex()){lastCustomResult=System.currentTimeMillis();matchClip("result:"+LauncherBridge.value(data,"id",""));pendingResult=data;resultAt=System.currentTimeMillis()+1500;}});}catch(Exception ignored){}}
 @SubscribeEvent public void frame(TickEvent.RenderTickEvent e){if(e.phase!=TickEvent.Phase.START)return;long now=System.nanoTime();Minecraft mc=Minecraft.getMinecraft();if(previousFrame!=0&&mc.theWorld!=null&&mc.currentScreen==null){frames[frameIndex++%frames.length]=(now-previousFrame)/1e6;frameCount=Math.min(frames.length,frameCount+1);}previousFrame=now;}
 JsonObject report(){if(metrics!=null&&System.currentTimeMillis()-metricsAt<1000)return metrics;metricsAt=System.currentTimeMillis();JsonObject out=new JsonObject();double[] sorted=new double[frameCount];for(int i=0;i<frameCount;i++)sorted[i]=frames[i];Arrays.sort(sorted);for(String key:new String[]{"median","p95","p99","worst"})out.addProperty(key,sorted.length==0?0:sorted[(int)Math.min(sorted.length-1,Math.floor(sorted.length*(key.equals("median")?.5:key.equals("p95")?.95:key.equals("p99")?.99:1)))]);out.addProperty("frames",frameCount);Runtime r=Runtime.getRuntime();out.addProperty("memoryUsed",(r.totalMemory()-r.freeMemory())/1048576d);out.addProperty("memoryMax",r.maxMemory()/1048576d);metrics=out;return out;}
 @SubscribeEvent public void key(InputEvent.KeyInputEvent e){checkClip();}
 void checkClip(){if(saveClip.isPressed())request("saveClip",null,(data,error)->say(error==null?ApexI18n.tr("Клип сохранён"):error));}
 static void say(String text){Minecraft mc=Minecraft.getMinecraft();if(mc.thePlayer!=null)mc.thePlayer.addChatMessage(new ChatComponentText("§dAPEX §8» §f"+text));}
 interface Done{void done(JsonObject data,String error);}
 void request(String action,JsonObject args,Done callback){LauncherBridge.request(action,args,(data,error)->Minecraft.getMinecraft().addScheduledTask(()->callback.done(data,error)));}
 @SubscribeEvent public void tick(TickEvent.ClientTickEvent e){if(e.phase!=TickEvent.Phase.END||!LauncherBridge.available())return;Minecraft mc=Minecraft.getMinecraft();long now=System.currentTimeMillis();
  if(!hud.preferences.enabled("autoClips"))clips.clear();if(!clips.isEmpty()){java.util.Map.Entry<String,Long> clip=clips.entrySet().iterator().next();if(now>=clip.getValue()){String id=clip.getKey();clips.remove(id);JsonObject input=new JsonObject();input.addProperty("id",id);request("autoClip",input,(data,error)->{if(error!=null)say(error);else if(data!=null&&data.has("saved")&&!data.get("saved").isJsonNull()&&!data.get("saved").getAsString().equals("false"))say(ApexI18n.tr("Конец матча сохранён в клипы"));});}}
  if(pendingResult!=null&&now>=resultAt&&mc.currentScreen==null&&onApex()){mc.displayGuiScreen(new ApexResultScreen(pendingResult));pendingResult=null;}
  if(now-lastReport>15000&&frameCount>0){lastReport=now;LauncherBridge.request("frameReport",report(),(d,error)->{});}
  if(now-lastModeScan>2000){lastModeScan=now;String next="";if(onApex()&&mc.theWorld!=null){ScoreObjective objective=mc.theWorld.getScoreboard().getObjectiveInDisplaySlot(1);String title=objective==null?"":EnumChatFormatting.getTextWithoutFormattingCodes(objective.getDisplayName()).toLowerCase(Locale.ROOT);next=title.contains("gemrush")?"gemrush":title.contains("bedwars")||title.contains("bed wars")?"bedwars":title.contains("дуэл")||title.contains("practice")?"duels":"";}if(!next.equals(mode)){mode=next;JsonObject args=new JsonObject();args.addProperty("mode",mode);request("modeChanged",args,(d,error)->{});}}
  if(polling||now-lastPoll<4000)return;lastPoll=now;polling=true;JsonObject args=new JsonObject();args.addProperty("after",cursor);
  request("clientEvents",args,(data,error)->{polling=false;if(error!=null)return;invites=LauncherBridge.array(data,"invites");matches=LauncherBridge.array(data,"matches");
   for(JsonElement value:LauncherBridge.array(data,"commands")){JsonObject command=value.getAsJsonObject();String commandType=LauncherBridge.value(command,"type","");if(commandType.equals("packs"))applyPacks(LauncherBridge.array(command,"names"));
    if((commandType.equals("invite")||commandType.equals("acceptInvite"))&&onApex()&&mc.thePlayer!=null){String nick=LauncherBridge.value(command,"nickname","");if(nick.matches("[a-zA-Z0-9_]{3,16}")){boolean party=LauncherBridge.value(command,"kind","").equals("party");mc.thePlayer.sendChatMessage(commandType.equals("invite")?(party?"/party invite ":"/d ")+nick:(party?"/party accept ":"/accept ")+nick);}}}
   if(data.has("cursor"))cursor=data.get("cursor").getAsLong();
   if(matches.size()>0){JsonObject latest=matches.get(0).getAsJsonObject();long id=latest.get("id").getAsLong();if(lastMatch>=0&&id>lastMatch&&onApex()&&mc.thePlayer!=null){say((latest.get("won").getAsBoolean()?ApexI18n.tr("Победа"):ApexI18n.tr("Поражение"))+" · "+LauncherBridge.value(latest,"kit","")+ApexI18n.tr(" · результаты в меню APEX → Инструменты"));}lastMatch=id;}
   for(JsonElement value:invites){JsonObject invite=value.getAsJsonObject();String id=LauncherBridge.value(invite,"id","");if(seen.add(id)){if(seen.size()>256)seen.remove(seen.iterator().next());say(LauncherBridge.value(invite,"username",ApexI18n.tr("Друг"))+ApexI18n.tr(" приглашает ")+(LauncherBridge.value(invite,"kind","").equals("party")?ApexI18n.tr("в группу"):ApexI18n.tr("на дуэль"))+ApexI18n.tr(". Right Shift → Инструменты → Приглашения"));}}
  });
 }
 private final Set<String> seen=new LinkedHashSet<String>();
 private void applyPacks(JsonArray names){Minecraft mc=Minecraft.getMinecraft();List<net.minecraft.client.resources.ResourcePackRepository.Entry> selected=new ArrayList<net.minecraft.client.resources.ResourcePackRepository.Entry>();mc.getResourcePackRepository().updateRepositoryEntriesAll();for(JsonElement name:names)for(net.minecraft.client.resources.ResourcePackRepository.Entry pack:mc.getResourcePackRepository().getRepositoryEntriesAll())if(pack.getResourcePackName().equals(name.getAsString()))selected.add(pack);mc.getResourcePackRepository().setRepositories(selected);mc.gameSettings.resourcePacks.clear();for(net.minecraft.client.resources.ResourcePackRepository.Entry pack:selected)mc.gameSettings.resourcePacks.add(pack.getResourcePackName());mc.gameSettings.saveOptions();mc.refreshResources();say(ApexI18n.tr("Ресурспаки обновлены"));}
 @SubscribeEvent public void overlay(RenderBlockOverlayEvent e){if(hud.preferences.enabled("visualNoise")&&e.overlayType==RenderBlockOverlayEvent.OverlayType.FIRE&&hud.preferences.option("fireHeight")==0){e.setCanceled(true);return;}if(!hud.preferences.enabled("visualNoise")||e.overlayType!=RenderBlockOverlayEvent.OverlayType.WATER||hud.preferences.option("waterOpacity")>=100)return;e.setCanceled(true);Minecraft mc=Minecraft.getMinecraft();GlStateManager.disableAlpha();GlStateManager.enableBlend();GlStateManager.tryBlendFuncSeparate(770,771,1,0);mc.getTextureManager().bindTexture(new ResourceLocation("textures/misc/underwater.png"));GlStateManager.color(1,1,1,(float)(hud.preferences.option("waterOpacity")/200));Tessellator t=Tessellator.getInstance();WorldRenderer w=t.getWorldRenderer();w.begin(7,DefaultVertexFormats.POSITION_TEX);w.pos(-1,-1,-.5).tex(4,4).endVertex();w.pos(1,-1,-.5).tex(0,4).endVertex();w.pos(1,1,-.5).tex(0,0).endVertex();w.pos(-1,1,-.5).tex(4,0).endVertex();t.draw();GlStateManager.color(1,1,1,1);GlStateManager.disableBlend();GlStateManager.enableAlpha();}
 @SubscribeEvent public void graph(RenderGameOverlayEvent.Post e){if(e.type!=RenderGameOverlayEvent.ElementType.ALL||!hud.preferences.enabled("frameTimes")||Minecraft.getMinecraft().gameSettings.hideGUI)return;int x=8,y=e.resolution.getScaledHeight()-68;ApexTheme.round(x,y,180,48,3,0xAA15111D);int count=Math.min(170,frameCount);for(int i=0;i<count;i++){int index=Math.floorMod(frameIndex-count+i,frames.length);double value=frames[index];int h=(int)Math.min(28,value/2);ApexTheme.rect(x+5+i,y+37-h,1,h,value>50?0xFFE59AA9:0xFFB5A0E2);}JsonObject data=report();Minecraft.getMinecraft().fontRendererObj.drawString(String.format(Locale.ROOT,"p95 %.1f · p99 %.1f ms",data.get("p95").getAsDouble(),data.get("p99").getAsDouble()),x+5,y+5,0xDDD3ED);}
}
