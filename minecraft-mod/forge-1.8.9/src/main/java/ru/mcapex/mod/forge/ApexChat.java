package ru.mcapex.mod.forge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.*;
import java.util.*;

public final class ApexChat extends GuiNewChat {
    private final Minecraft mc;
    private final List<Entry> history=new ArrayList<Entry>();
    private final List<Row> rows=new ArrayList<Row>();
    private final List<String> sent=new ArrayList<String>();
    private int scroll,cachedWidth=-1;
    private static class Entry{IChatComponent message;int id,tick;long created;Entry(IChatComponent m,int id,int tick){message=m.createCopy();this.id=id;this.tick=tick;created=System.currentTimeMillis();}}
    private static class Row{IChatComponent component;Entry entry;String formatted;Row(IChatComponent c,Entry e){component=c;entry=e;formatted=c.getFormattedText();}}
    public ApexChat(Minecraft mc){super(mc);this.mc=mc;}
    private boolean custom(){return ApexHud.instance!=null&&ApexHud.instance.preferences.enabled("smoothChat");}
    public void printChatMessageWithOptionalDeletion(IChatComponent message,int id){
        super.printChatMessageWithOptionalDeletion(message,id);if(id!=0)remove(id);Entry entry=new Entry(message,id,mc.ingameGUI==null?0:mc.ingameGUI.getUpdateCounter());history.add(entry);if(cachedWidth==chatWidth())append(entry);else rebuild();if(scroll>0)scroll+=Math.max(1,GuiUtilRenderComponents.splitText(message,chatWidth(),mc.fontRendererObj,false,false).size());
    }
    private int chatWidth(){return Math.max(40,MathHelper.floor_float(getChatWidth()/getChatScale()));}
    private void append(Entry entry){for(IChatComponent part:GuiUtilRenderComponents.splitText(entry.message,chatWidth(),mc.fontRendererObj,false,false))rows.add(new Row(part,entry));}
    private void rebuild(){cachedWidth=chatWidth();rows.clear();for(Entry entry:history)append(entry);scroll=Math.min(scroll,Math.max(0,rows.size()-getLineCount()));}
    private void remove(int id){Iterator<Entry> e=history.iterator();while(e.hasNext())if(e.next().id==id)e.remove();Iterator<Row> r=rows.iterator();while(r.hasNext())if(r.next().entry.id==id)r.remove();}
    public void clearChatMessages(){super.clearChatMessages();if(!custom()){history.clear();rows.clear();}scroll=0;}
    public void refreshChat(){super.refreshChat();rebuild();}
    public List<String> getSentMessages(){return sent;}
    public void addToSentMessages(String message){if(sent.isEmpty()||!sent.get(sent.size()-1).equals(message))sent.add(message);}
    public void resetScroll(){super.resetScroll();scroll=0;}
    public void scroll(int amount){if(!custom()){super.scroll(amount);return;}scroll=Math.max(0,Math.min(Math.max(0,rows.size()-getLineCount()),scroll+amount));}
    public void deleteChatLine(int id){super.deleteChatLine(id);remove(id);}
    public void drawChat(int tick){
        if(!custom()){super.drawChat(tick);return;}if(mc.gameSettings.chatVisibility==EntityPlayer.EnumChatVisibility.HIDDEN)return;if(cachedWidth!=chatWidth())rebuild();
        boolean open=getChatOpen();float scale=getChatScale();int width=chatWidth(),count=Math.max(1,getLineCount()*9/12);long now=System.currentTimeMillis();
        GlStateManager.pushMatrix();GlStateManager.translate(2,20,0);GlStateManager.scale(scale,scale,1);
        int drawn=0;float borderAlpha=0;
        for(int i=0;i<count&&i+scroll<rows.size();i++){
            Row row=rows.get(rows.size()-1-scroll-i);int age=tick-row.entry.tick;if(!open&&age>=200)continue;
            double ageAlpha=open?1:Math.min(1,Math.max(0,(200-age)/20d));double progress=open?1:Math.min(1,(now-row.entry.created)/180d);progress=1-Math.pow(1-progress,3);int alpha=(int)(255*ageAlpha*ApexHud.instance.preferences.option("chatTextOpacity")/100);
            drawn=i+1;borderAlpha=Math.max(borderAlpha,(float)ageAlpha);
            float y=-i*12-12+(float)((1-progress)*5);GlStateManager.pushMatrix();GlStateManager.translate((1-progress)*-12,0,0);
            int background=(int)(255*ageAlpha*ApexHud.instance.preferences.option("chatBackgroundOpacity")/100)<<24|0x17121F;ApexTheme.round(0,y,width+9,12,2,background);
            GlStateManager.enableBlend();GlStateManager.tryBlendFuncSeparate(770,771,1,0);String text=row.formatted;if(alpha>=4)mc.fontRendererObj.drawStringWithShadow(text,4,y+2,(alpha<<24)|0xF1E9F7);GlStateManager.popMatrix();
        }
        if(drawn>0)ApexHudBorder.draw(0,-drawn*12,width+9,drawn*12,(float)ApexHud.instance.preferences.radius("smoothChat"),ApexHud.instance.preferences,"smoothChat",ApexHud.instance.preferences.style("smoothChat","borderStyle","none"),borderAlpha);
        if(open&&rows.size()>count){float viewport=count*12f,total=rows.size()*12f,thumb=Math.max(8,viewport*viewport/total);ApexTheme.round(width+11,-viewport,2,viewport,1,0x443D2D4B);ApexTheme.round(width+11,-thumb-(viewport-thumb)*scroll/Math.max(1,rows.size()-count),2,thumb,1,0xBBA58ABD);}
        GlStateManager.color(1,1,1,1);GlStateManager.popMatrix();
    }
    private Row rowAt(int rawX,int rawY){if(!getChatOpen()||!custom())return null;if(cachedWidth!=chatWidth())rebuild();ScaledResolution res=new ScaledResolution(mc);float scale=getChatScale();int x=MathHelper.floor_float((rawX/(float)res.getScaleFactor()-2)/scale),y=MathHelper.floor_float((rawY/(float)res.getScaleFactor()-28)/scale);if(x<0||x>chatWidth()+9||y<0)return null;int row=y/12;if(row>=Math.max(1,getLineCount()*9/12)||row+scroll>=rows.size())return null;return rows.get(rows.size()-1-scroll-row);}
    public IChatComponent getChatComponent(int rawX,int rawY){if(!custom())return super.getChatComponent(rawX,rawY);Row row=rowAt(rawX,rawY);if(row==null)return null;ScaledResolution res=new ScaledResolution(mc);int x=MathHelper.floor_float((rawX/(float)res.getScaleFactor()-6)/getChatScale()),used=0;for(IChatComponent part:row.component){used+=mc.fontRendererObj.getStringWidth(part.getUnformattedTextForChat());if(used>x)return part;}return row.component;}
    String copyAt(int rawX,int rawY){Row row=rowAt(rawX,rawY);return row==null?null:row.entry.message.getUnformattedText();}
    int storedMessages(){return history.size();}
}
