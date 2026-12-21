package ru.mcapex.mod.forge;

import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.renderer.*;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.*;
import net.minecraft.scoreboard.*;
import net.minecraft.util.*;
import net.minecraftforge.client.GuiIngameForge;
import net.minecraftforge.client.event.*;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.eventhandler.*;
import net.minecraftforge.fml.common.gameevent.*;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;
import java.text.SimpleDateFormat;
import java.util.*;

public final class ApexHud {
    static ApexHud instance;
    final ClientPreferences preferences;
    final KeyBinding menu=new KeyBinding("Меню модов APEX",Keyboard.KEY_RSHIFT,"APEX"),zoom=new KeyBinding("Приближение APEX",Keyboard.KEY_C,"APEX");
    private final Deque<Long> left=new ArrayDeque<Long>(),right=new ArrayDeque<Long>();
    private boolean previousObjective,restoreObjective;
    private float oldGamma=-1;
    private boolean bindingsChecked;
    private long joinedAt=System.currentTimeMillis();
    private Object connection;
    private final java.util.Map<String,KeyBinding> toggles=new java.util.LinkedHashMap<>();
    KeyBinding shortcut(String id){return toggles.get(id);}
    ApexHud(){instance=this;
        for(ClientPreferences.Module m:ClientPreferences.MODULES){
            KeyBinding key=new KeyBinding("APEX · "+m.id,0,"APEX • Mods");
            toggles.put(m.id,key);
            ClientRegistry.registerKeyBinding(key);
        }
        ClientHooks.register();ApexFreelook.register();preferences=new ClientPreferences(Minecraft.getMinecraft().mcDataDir);ClientRegistry.registerKeyBinding(menu);ClientRegistry.registerKeyBinding(zoom);}
    @SubscribeEvent public void onKey(InputEvent.KeyInputEvent event){
        Minecraft mc=Minecraft.getMinecraft();
        if(menu.isPressed()&&!(mc.currentScreen instanceof ApexScreen))mc.displayGuiScreen(new ApexMenuScreen(mc.currentScreen,this));
    }
    @SubscribeEvent public void onGui(GuiOpenEvent event){
        if(event.gui!=null&&event.gui.getClass()==GuiChat.class&&preferences.enabled("smoothChat")){String initial="";try{initial=net.minecraftforge.fml.relauncher.ReflectionHelper.getPrivateValue(GuiChat.class,(GuiChat)event.gui,"defaultInputFieldText","field_146409_v");}catch(Exception ignored){}event.gui=new ApexChatScreen(initial);}

        if(event.gui!=null&&event.gui.getClass()==GuiMainMenu.class)event.gui=new ApexMainMenu(this);
        else if(event.gui!=null&&event.gui.getClass()==GuiIngameMenu.class)event.gui=new ApexPauseScreen(this);
    }
    @SubscribeEvent public void onMouse(MouseEvent event){
        if(!event.buttonstate)return;Deque<Long> queue=event.button==0?left:event.button==1?right:null;if(queue==null)return;if(queue.size()>=256)queue.removeFirst();queue.addLast(System.currentTimeMillis());
    }
    @SubscribeEvent public void onTick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;Minecraft mc=Minecraft.getMinecraft();preferences.tick(mc.currentScreen instanceof ApexScreen);ApexFreelook.tick();
        if(!bindingsChecked&&mc.gameSettings!=null&&mc.thePlayer!=null){bindingsChecked=true;List<KeyBinding> bindings=new ArrayList<KeyBinding>(Arrays.asList(mc.gameSettings.keyBindings));for(KeyBinding own:new KeyBinding[]{menu,zoom,ApexFreelook.binding(),ApexSprint.binding()})if(!bindings.contains(own))bindings.add(own);mc.gameSettings.keyBindings=bindings.toArray(new KeyBinding[bindings.size()]);if(preferences.enabled("zoom")&&zoom.getKeyCode()==0)for(KeyBinding binding:bindings)if(binding.getKeyDescription().equals("of.key.zoom")&&binding.getKeyCode()==Keyboard.KEY_C)zoom.setKeyCode(Keyboard.KEY_C);for(KeyBinding binding:bindings)if(binding!=zoom&&binding.getKeyDescription().equals("of.key.zoom")&&binding.getKeyCode()==zoom.getKeyCode())binding.setKeyCode(0);KeyBinding.resetKeyBindingArrayAndHash();}
        if(mc.currentScreen==null && mc.thePlayer!=null){
            if(menu.isPressed())mc.displayGuiScreen(new ApexMenuScreen(null,this));
            if(ApexClientFeatures.instance!=null)ApexClientFeatures.instance.checkClip();
            for(java.util.Map.Entry<String,KeyBinding> entry:toggles.entrySet()){
                KeyBinding key=entry.getValue();
                if(key.getKeyCode()!=0 && key.isPressed())preferences.toggle(entry.getKey());
            }
        }
        long now=System.currentTimeMillis();while(!left.isEmpty()&&now-left.peekFirst()>1000)left.removeFirst();while(!right.isEmpty()&&now-right.peekFirst()>1000)right.removeFirst();
        if(connection!=mc.getNetHandler()){connection=mc.getNetHandler();joinedAt=now;}
        if(mc.thePlayer!=null&&preferences.enabled("fullbright")){if(oldGamma<0)oldGamma=mc.gameSettings.gammaSetting;mc.gameSettings.gammaSetting=1000;}
        else if(oldGamma>=0){mc.gameSettings.gammaSetting=oldGamma;oldGamma=-1;}
        ApexSprint.tick(mc,preferences);ApexMusic.tick(preferences.enabled("music")||mc.currentScreen instanceof ApexMusicScreen);
    }
    @SubscribeEvent public void fov(FOVUpdateEvent event){
        if(preferences.enabled("staticFov"))event.newfov=1;
        if(preferences.enabled("zoom")&&zoom.isKeyDown()&&Minecraft.getMinecraft().currentScreen==null)event.newfov/=preferences.option("zoomFactor");
    }
    @SubscribeEvent public void chat(ClientChatReceivedEvent event){
        if(event.type!=2&&preferences.enabled("timestamps"))event.message=new ChatComponentText("§8["+new SimpleDateFormat("HH:mm").format(new Date())+"] §r").appendSibling(event.message);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public void pre(RenderGameOverlayEvent.Pre event){
        Minecraft mc=Minecraft.getMinecraft();
        if(event.type==RenderGameOverlayEvent.ElementType.ALL&&preferences.enabled("scoreboard")){previousObjective=GuiIngameForge.renderObjective;restoreObjective=true;GuiIngameForge.renderObjective=false;}
        if(event.type==RenderGameOverlayEvent.ElementType.BOSSHEALTH&&preferences.enabled("hideBossbar"))event.setCanceled(true);
        if(event.type==RenderGameOverlayEvent.ElementType.CROSSHAIRS&&preferences.enabled("crosshair")&&mc.thePlayer!=null&&!mc.gameSettings.showDebugInfo&&!mc.gameSettings.hideGUI){event.setCanceled(true);if(mc.currentScreen==null)drawCrosshair(event.resolution.getScaledWidth()/2,event.resolution.getScaledHeight()/2);}
    }
    @SubscribeEvent public void render(RenderGameOverlayEvent.Post event){
        if(event.type!=RenderGameOverlayEvent.ElementType.ALL)return;
        if(restoreObjective){GuiIngameForge.renderObjective=previousObjective;restoreObjective=false;}
        Minecraft mc=Minecraft.getMinecraft();if(mc.thePlayer==null||mc.gameSettings.hideGUI||mc.gameSettings.showDebugInfo||mc.currentScreen instanceof ApexScreen)return;
        renderWidgets(event.resolution.getScaledWidth(),event.resolution.getScaledHeight(),false);
    }
    @SubscribeEvent public void block(DrawBlockHighlightEvent event){
        if(!preferences.enabled("blockOverlay")||event.target==null||event.target.typeOfHit!=MovingObjectPosition.MovingObjectType.BLOCK)return;
        Minecraft mc=Minecraft.getMinecraft();BlockPos pos=event.target.getBlockPos();AxisAlignedBB box=mc.theWorld.getBlockState(pos).getBlock().getSelectedBoundingBox(mc.theWorld,pos);if(box==null)return;
        ApexBlockOverlay.render(box,event.partialTicks,preferences);event.setCanceled(true);
    }
    private void drawCrosshair(int x,int y){
        int size=(int)preferences.option("crosshairSize"),gap=(int)preferences.option("crosshairGap"),t=(int)preferences.option("crosshairThickness"),color=((int)(preferences.option("crosshairOpacity")*255/100)<<24)|preferences.accent();
        Minecraft mc=Minecraft.getMinecraft();if(preferences.flag("crosshairTargetEnabled")&&mc.objectMouseOver!=null&&mc.objectMouseOver.entityHit instanceof EntityPlayer&&mc.objectMouseOver.entityHit!=mc.thePlayer)color=(color&0xFF000000)|Integer.parseInt(preferences.string("crosshairTarget").substring(1),16);
        String shape=preferences.string("crosshair");
        if(shape.equals("dot")){ApexTheme.round(x-t,y-t,t*2,t*2,t,color);return;}
        if(shape.equals("circle")){GlStateManager.disableTexture2D();GlStateManager.enableBlend();GlStateManager.color((color>>16&255)/255f,(color>>8&255)/255f,(color&255)/255f,(color>>>24)/255f);GL11.glLineWidth(t);GL11.glBegin(GL11.GL_LINE_LOOP);for(int i=0;i<32;i++){double a=i*Math.PI/16;GL11.glVertex2d(x+Math.cos(a)*size,y+Math.sin(a)*size);}GL11.glEnd();GL11.glLineWidth(1);GlStateManager.enableTexture2D();GlStateManager.color(1,1,1,1);return;}
        if(shape.equals("chevron")){for(int i=0;i<size;i++){ApexTheme.rect(x-i,y+i,t,t,color);ApexTheme.rect(x+i,y+i,t,t,color);}return;}
        ApexTheme.rect(x-gap-size,y,t+size,t,color);ApexTheme.rect(x+gap,y,t+size,t,color);ApexTheme.rect(x,y-gap-size,t,t+size,color);ApexTheme.rect(x,y+gap,t,t+size,color);
    }
    static final class Widget {
        final ClientPreferences.Module module;final int width,height;final List<String> lines;final List<ItemStack> items;final List<PotionEffect> effects;final float scale;int x,y;
        Widget(ClientPreferences.Module m,List<String> lines,List<ItemStack> items,List<PotionEffect> effects,int width,int height,float scale,int x,int y){module=m;this.lines=lines;this.items=items;this.effects=effects;this.width=width;this.height=height;this.scale=scale;this.x=x;this.y=y;}
        int screenWidth(){return Math.round(width*scale);}int screenHeight(){return Math.round(height*scale);}
    }
    List<Widget> widgets(int screenWidth,int screenHeight,boolean preview){
        List<Widget> list=new ArrayList<Widget>();Minecraft mc=Minecraft.getMinecraft();
        for(ClientPreferences.Module module:ClientPreferences.MODULES){
            if(!module.hud||!preferences.enabled(module.id))continue;
            List<String> lines=new ArrayList<String>();List<ItemStack> items=new ArrayList<ItemStack>();List<PotionEffect> effects=new ArrayList<PotionEffect>();String id=module.id;
            if(id.equals("fps"))lines.add((preview&&mc.thePlayer==null?"FPS":Minecraft.getDebugFPS()+" FPS"));
            else if(id.equals("music")){lines.add(ApexMusic.title().isEmpty()?ApexI18n.tr("Запустите музыку в своём плеере"):ApexMusic.title());lines.add(LauncherBridge.value(ApexMusic.state,"artist",""));}
            else if(Arrays.asList("combo","reach","consumables","bridgeCoach").contains(id)&&ApexPvp.instance!=null)lines.addAll(ApexPvp.instance.lines(id,preview));
            else if(id.equals("mlgHelper"))lines.addAll(ApexMlgHelper.lines(preview));
            else if(id.equals("ping")){NetworkPlayerInfo info=mc.thePlayer!=null&&mc.getNetHandler()!=null?mc.getNetHandler().getPlayerInfo(mc.thePlayer.getUniqueID()):null;lines.add(info==null?ApexI18n.tr("— мс"):info.getResponseTime()+ApexI18n.tr(" мс"));}
            else if(id.equals("cps"))lines.add(left.size()+" | "+right.size()+" CPS");
            else if(id.equals("coordinates")){if(mc.thePlayer!=null){lines.add("X: "+(int)Math.floor(mc.thePlayer.posX));lines.add("Y: "+(int)Math.floor(mc.thePlayer.posY));lines.add("Z: "+(int)Math.floor(mc.thePlayer.posZ));lines.add(ApexI18n.tr("Биом: ")+mc.theWorld.getBiomeGenForCoords(mc.thePlayer.getPosition()).biomeName);}else lines.addAll(Arrays.asList("X: —","Y: —","Z: —",ApexI18n.tr("Биом")));}
            else if(id.equals("direction")){String[] names={ApexI18n.tr("Юг · S"),ApexI18n.tr("Запад · W"),ApexI18n.tr("Север · N"),ApexI18n.tr("Восток · E")};lines.add(mc.thePlayer==null?ApexI18n.tr("Направление"):names[MathHelper.floor_double(mc.thePlayer.rotationYaw*4/360d+.5d)&3]);}
            else if(id.equals("speed")){double speed=mc.thePlayer==null?0:Math.hypot(mc.thePlayer.posX-mc.thePlayer.prevPosX,mc.thePlayer.posZ-mc.thePlayer.prevPosZ)*20;lines.add(String.format(Locale.ROOT,ApexI18n.tr("%.2f блок/с"),speed));}
            else if(id.equals("session")){long seconds=(System.currentTimeMillis()-joinedAt)/1000;lines.add(String.format(Locale.ROOT,ApexI18n.tr("Сессия %02d:%02d"),seconds/60,seconds%60));}
            else if(id.equals("clock"))lines.add(new SimpleDateFormat("HH:mm").format(new Date()));
            else if(id.equals("pack")){List<net.minecraft.client.resources.ResourcePackRepository.Entry> packs=mc.getResourcePackRepository().getRepositoryEntries();lines.add(packs.isEmpty()?ApexI18n.tr("Стандартный ресурспак"):packs.get(packs.size()-1).getResourcePackName());}
            else if(id.equals("arrows")){int count=0;if(mc.thePlayer!=null)for(ItemStack stack:mc.thePlayer.inventory.mainInventory)if(stack!=null&&stack.getItem()==Items.arrow)count+=stack.stackSize;lines.add(ApexI18n.tr("Стрелы: ")+count);}
            else if(id.equals("targetDistance")){MovingObjectPosition hit=mc.objectMouseOver;lines.add(mc.thePlayer!=null&&hit!=null&&hit.hitVec!=null&&hit.typeOfHit!=MovingObjectPosition.MovingObjectType.MISS?String.format(Locale.ROOT,ApexI18n.tr("Цель: %.2f бл."),mc.thePlayer.getPositionEyes(1).distanceTo(hit.hitVec)):ApexI18n.tr("Цель: —"));}
            else if(id.equals("sprint"))lines.add(ApexSprint.active()?ApexI18n.tr("Спринт включён"):ApexI18n.tr("Спринт выключен"));
            else if(id.equals("armor")){if(mc.thePlayer!=null){for(int i=3;i>=0;i--)if(mc.thePlayer.inventory.armorInventory[i]!=null)items.add(mc.thePlayer.inventory.armorInventory[i]);if(mc.thePlayer.getHeldItem()!=null)items.add(mc.thePlayer.getHeldItem());}if(items.isEmpty()&&preview)items.addAll(Arrays.asList(new ItemStack(Items.diamond_helmet),new ItemStack(Items.diamond_chestplate),new ItemStack(Items.diamond_leggings),new ItemStack(Items.diamond_boots)));if(items.isEmpty())continue;}
            else if(id.equals("potions")){if(mc.thePlayer!=null)effects.addAll(mc.thePlayer.getActivePotionEffects());Collections.sort(effects,(a,b)->Integer.compare(a.getPotionID(),b.getPotionID()));if(effects.isEmpty()&&preview)effects.add(new PotionEffect(Potion.moveSpeed.id,1200,1));if(effects.isEmpty())continue;}
            else if(id.equals("scoreboard")){lines.addAll(scoreboardLines());if(lines.isEmpty()&&preview)lines.addAll(Arrays.asList("§d§lAPEX",ApexI18n.tr("Компактный скорборд"),ApexI18n.tr("Без красных чисел")));if(lines.isEmpty())continue;}
            String rawValue=String.join("\n",lines);
            if(id.equals("music"))rawValue=ApexMusic.title();
            else if(id.equals("session")){long seconds=(System.currentTimeMillis()-joinedAt)/1000;rawValue=String.format(Locale.ROOT,"%02d:%02d",seconds/60,seconds%60);}
            else if(id.equals("fps"))rawValue=String.valueOf(Minecraft.getDebugFPS());
            else if(id.equals("ping")){NetworkPlayerInfo info=mc.thePlayer!=null&&mc.getNetHandler()!=null?mc.getNetHandler().getPlayerInfo(mc.thePlayer.getUniqueID()):null;rawValue=info==null?"—":String.valueOf(info.getResponseTime());}
            else if(id.equals("speed")){double speed=mc.thePlayer==null?0:Math.hypot(mc.thePlayer.posX-mc.thePlayer.prevPosX,mc.thePlayer.posZ-mc.thePlayer.prevPosZ)*20;rawValue=String.format(Locale.ROOT,"%.2f",speed);}
            else if(id.equals("arrows")){int count=0;if(mc.thePlayer!=null)for(ItemStack stack:mc.thePlayer.inventory.mainInventory)if(stack!=null&&stack.getItem()==Items.arrow)count+=stack.stackSize;rawValue=String.valueOf(count);}
            else if(id.equals("sprint"))rawValue=ApexSprint.active()?ApexI18n.tr("Включён"):ApexI18n.tr("Выключен");
            else if(id.equals("targetDistance")){MovingObjectPosition hit=mc.objectMouseOver;rawValue=mc.thePlayer!=null&&hit!=null&&hit.hitVec!=null&&hit.typeOfHit!=MovingObjectPosition.MovingObjectType.MISS?String.format(Locale.ROOT,"%.2f",mc.thePlayer.getPositionEyes(1).distanceTo(hit.hitVec)):"—";}
            String custom=preferences.style(id,"text","");
            if(!custom.isEmpty()&&!id.equals("keys")&&!id.equals("armor")&&!id.equals("potions")){String text=custom.replace("{value}",rawValue).replace("{fps}",String.valueOf(Minecraft.getDebugFPS())).replace("{player}",mc.thePlayer==null?ApexI18n.tr("Игрок"):mc.thePlayer.getName()).replace("{cps}",left.size()+" | "+right.size());lines.clear();lines.addAll(Arrays.asList(text.split("\n",-1)));if(lines.size()>16)lines=new ArrayList<String>(lines.subList(0,16));}
            activeStyle=id;
            int w=0,h=lines.size()*11+8;for(String line:lines)w=Math.max(w,Math.min(190,textWidth(line))+12);
            if(id.equals("music")){w=206;h=Math.max(50,lines.size()*11+17);}
            if(id.equals("keys")){w=64;h=84;}if(id.equals("armor")){w=86;h=items.size()*21+6;}if(id.equals("potions")){w=128;h=Math.min(6,effects.size())*24+6;}
            if(!custom.isEmpty()&&(id.equals("keys")||id.equals("armor")||id.equals("potions"))){w=Math.max(w,Math.min(190,textWidth(custom))+12);h+=14;}
            JsonObject pos=preferences.position(id);float scale=(float)(pos.get("scale").getAsDouble()*preferences.option("hudScale"));scale=Math.min(scale,Math.min(screenWidth/(float)(w+4),screenHeight/(float)(h+4)));int x=(int)Math.round(pos.get("x").getAsDouble()*screenWidth),y=(int)Math.round(pos.get("y").getAsDouble()*screenHeight);
            x=Math.max(0,Math.min(screenWidth-Math.round(w*scale),x));y=Math.max(0,Math.min(screenHeight-Math.round(h*scale),y));list.add(new Widget(module,lines,items,effects,w,h,scale,x,y));
        }
        return list;
    }
    private List<String> scoreboardLines(){
        Minecraft mc=Minecraft.getMinecraft();List<String> lines=new ArrayList<String>();if(mc.theWorld==null||mc.thePlayer==null)return lines;
        Scoreboard board=mc.theWorld.getScoreboard();ScoreObjective objective=null;ScorePlayerTeam own=board.getPlayersTeam(mc.thePlayer.getName());if(own!=null){int color=own.getChatFormat().getColorIndex();if(color>=0)objective=board.getObjectiveInDisplaySlot(3+color);}if(objective==null)objective=board.getObjectiveInDisplaySlot(1);if(objective==null)return lines;
        lines.add(objective.getDisplayName());List<Score> scores=new ArrayList<Score>();for(Score score:board.getSortedScores(objective))if(score.getPlayerName()!=null&&!score.getPlayerName().startsWith("#"))scores.add(score);Collections.reverse(scores);
        for(int i=0;i<Math.min(15,scores.size());i++){Score score=scores.get(i);String line=ScorePlayerTeam.formatPlayerName(board.getPlayersTeam(score.getPlayerName()),score.getPlayerName());if(preferences.flag("scoreboardNumbers"))line+=" §7"+score.getScorePoints();lines.add(line);}return lines;
    }
    private List<Widget> cachedWidgets=new ArrayList<Widget>();private long widgetsAt;private int widgetsWidth,widgetsHeight;
    void renderWidgets(int w,int h,boolean preview){ApexTheme.beginUi();try{long now=System.currentTimeMillis();if(preview||!preferences.enabled("hudCache")){for(Widget widget:widgets(w,h,preview))drawWidget(widget);return;}if(now-widgetsAt>100||w!=widgetsWidth||h!=widgetsHeight){cachedWidgets=widgets(w,h,false);widgetsAt=now;widgetsWidth=w;widgetsHeight=h;}for(Widget widget:cachedWidgets)drawWidget(widget);}finally{ApexTheme.endUi();}}
    void drawWidget(Widget widget){
        activeStyle=widget.module.id;Minecraft mc=Minecraft.getMinecraft();GlStateManager.pushMatrix();GlStateManager.translate(widget.x,widget.y,0);GlStateManager.scale(widget.scale,widget.scale,1);
        float radius=(float)preferences.radius(widget.module.id);int alpha=(int)(preferences.opacity(widget.module.id)*255/100),background=(alpha<<24)|preferences.color(activeStyle,"backgroundColor",0x15111D);
        if(!widget.module.id.equals("keys")){ApexTheme.round(0,0,widget.width,widget.height,radius,background);if(preferences.flag("glass")&&preferences.style(widget.module.id,"borderStyle","none").equals("none"))ApexTheme.rect(radius+1,0,widget.width-2*(radius+1),1,((int)(51*alpha/255f)<<24)|0x7F6797);}
        ApexHudBorder.draw(0,0,widget.width,widget.height,radius,preferences,widget.module.id);
        String id=widget.module.id;
        String custom=preferences.style(id,"text","");boolean header=!custom.isEmpty()&&(id.equals("keys")||id.equals("armor")||id.equals("potions"));if(header){drawText(trimText(custom,widget.width-12),6,4,0xEEE9F5);GlStateManager.translate(0,14,0);}
        if(id.equals("music")){ApexMusic.cover(6,7,32);for(int i=0;i<widget.lines.size();i++)drawText(trimText(widget.lines.get(i),widget.width-52),46,8+i*12,i==0?0xEEE9F5:0xB39EC5);ApexTheme.round(46,widget.height-10,widget.width-53,2,1,0x665E4C6F);ApexTheme.round(46,widget.height-10,(float)((widget.width-53)*ApexMusic.progress()),2,1,0xFF000000|preferences.color(activeStyle,"accentColor",preferences.accent()));}
        else if(id.equals("keys"))drawKeys(background,radius);
        else if(id.equals("armor")){
            for(int i=0;i<widget.items.size();i++){ItemStack stack=widget.items.get(i);int y=3+i*21;drawItem(stack,4,y);if(stack.isItemStackDamageable()){int remaining=Math.max(0,stack.getMaxDamage()-stack.getItemDamage());float ratio=(float)remaining/Math.max(1,stack.getMaxDamage());int color=ratio<.2f?0xEC8391:ratio<.5f?0xE2C28C:0xE8DFF1;drawText(remaining+" / "+stack.getMaxDamage(),25,y+1,color);ApexTheme.round(25,y+13,54,2,1,0x775C4B6D);ApexTheme.round(25,y+13,54*ratio,2,1,0xFF000000|preferences.color(activeStyle,"accentColor",preferences.accent()));}else drawText("×"+stack.stackSize,26,y+6,0xEEE9F5);}
        }else if(id.equals("potions")){
            for(int i=0;i<Math.min(6,widget.effects.size());i++){PotionEffect effect=widget.effects.get(i);Potion potion=Potion.potionTypes[effect.getPotionID()];if(potion==null)continue;int y=3+i*24;if(potion.hasStatusIcon()){int icon=potion.getStatusIconIndex();mc.getTextureManager().bindTexture(new ResourceLocation("textures/gui/container/inventory.png"));GlStateManager.color(1,1,1,1);Gui.drawScaledCustomSizeModalRect(5,y+2,icon%8*18,198+icon/8*18,18,18,16,16,256,256);}String[] levels={""," II"," III"," IV"," V"};String level=effect.getAmplifier()<levels.length?levels[effect.getAmplifier()]:" "+(effect.getAmplifier()+1);String name=net.minecraft.client.resources.I18n.format(potion.getName())+level;drawText(mc.fontRendererObj.trimStringToWidth(name,98),26,y+1,0xEEE9F5);drawText(Potion.getDurationString(effect),26,y+12,0xB39EC5);}
        }else{
            for(int i=0;i<widget.lines.size();i++){String line=trimText(widget.lines.get(i),widget.width-12);int color=id.equals("sprint")&&ApexSprint.active()?preferences.color(activeStyle,"accentColor",preferences.accent()):0xEEE9F5;drawText(line,6,5+i*11,color);}
        }
        GlStateManager.color(1,1,1,1);GlStateManager.popMatrix();
    }
    private void drawKeys(int background,float radius){
        Minecraft mc=Minecraft.getMinecraft();KeyBinding[] keys={mc.gameSettings.keyBindForward,mc.gameSettings.keyBindLeft,mc.gameSettings.keyBindBack,mc.gameSettings.keyBindRight};int[] xs={22,2,22,42},ys={2,22,22,22};String[] labels={"W","A","S","D"};
        for(int i=0;i<4;i++)key(xs[i],ys[i],18,18,labels[i],keys[i].isKeyDown(),background,radius);
        key(2,42,28,18,ApexI18n.tr("ЛКМ"),org.lwjgl.input.Mouse.isButtonDown(0),background,radius);key(32,42,28,18,ApexI18n.tr("ПКМ"),org.lwjgl.input.Mouse.isButtonDown(1),background,radius);key(2,62,58,18,"SPACE",mc.gameSettings.keyBindJump.isKeyDown(),background,radius);
    }
    private void key(int x,int y,int w,int h,String label,boolean down,int background,float radius){ApexTheme.round(x,y,w,h,radius,down?0xCC000000|preferences.color(activeStyle,"accentColor",preferences.accent()):background);int width=textWidth(label);drawText(label,x+(w-width)/2,y+(h-8)/2,down?0xFFFFFF:0xD4C7E0);}
    private String activeStyle="fps";
    private ApexFont hudFont(){String font=preferences.style(activeStyle,"font","minecraft");return font.equals("golos")?ApexTheme.TEXT:font.equals("bold")?ApexTheme.BOLD:null;}
    private int textWidth(String value){ApexFont font=hudFont();return font==null?Minecraft.getMinecraft().fontRendererObj.getStringWidth(value):(int)Math.ceil(font.width(value));}
    private String trimText(String value,int width){ApexFont font=hudFont();return font==null?Minecraft.getMinecraft().fontRendererObj.trimStringToWidth(value,width):font.trim(value,width);}
    private void drawText(String value,int x,int y,int color){boolean override=preferences.position(activeStyle).has("textColor");color=preferences.color(activeStyle,"textColor",color);if(override)value=net.minecraft.util.StringUtils.stripControlCodes(value);ApexFont font=hudFont();if(font!=null){if(preferences.flag("shadow"))font.draw(value,x+1,y-1,(color&0xFCFCFC)>>2);font.draw(value,x,y-2,color);}else if(preferences.flag("shadow"))Minecraft.getMinecraft().fontRendererObj.drawStringWithShadow(value,x,y,color);else Minecraft.getMinecraft().fontRendererObj.drawString(value,x,y,color);}

    private void drawItem(ItemStack stack,int x,int y){GlStateManager.enableRescaleNormal();RenderHelper.enableGUIStandardItemLighting();Minecraft.getMinecraft().getRenderItem().renderItemAndEffectIntoGUI(stack,x,y);RenderHelper.disableStandardItemLighting();GlStateManager.disableRescaleNormal();GlStateManager.color(1,1,1,1);}
}
