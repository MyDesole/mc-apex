package ru.mcapex.mod.forge;

import net.minecraft.client.gui.*;
import net.minecraft.util.ChatAllowedCharacters;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import java.io.IOException;
import java.util.*;

final class ApexMenuScreen extends ApexScreen {
    private final GuiScreen previous;
    final ApexHud client;
    private String category="all",query="";
    private boolean searching;
    private static final int CARD_HEIGHT=103, CARD_STEP=111;
    private int scroll,x,y,w,h,side=100,contentX,contentY,contentW,contentH,cardW,uiWidth,uiHeight;private float uiScale;
    ApexMenuScreen(GuiScreen previous,ApexHud client){this.previous=previous;this.client=client;}
    public void initGui(){
        super.initGui();Keyboard.enableRepeatEvents(true);uiScale=2f/new ScaledResolution(mc).getScaleFactor();uiWidth=Math.round(width/uiScale);uiHeight=Math.round(height/uiScale);w=Math.min(584,uiWidth-28);h=Math.min(344,uiHeight-28);x=(uiWidth-w)/2;y=(uiHeight-h)/2;contentX=x+side+12;contentY=y+86;contentW=w-side-24;contentH=h-100;cardW=(contentW-16)/3;
        buttonList.clear();String[] labels={ApexI18n.tr("Все"),"HUD",ApexI18n.tr("Игровые"),ApexI18n.tr("Визуальные"),"FPS"};int[] widths={36,36,64,76,34};int tabX=contentX;for(int i=0;i<5;i++){buttonList.add(new ApexButton(i+1,tabX,y+44,widths[i],20,labels[i],categoryIndex()==i));tabX+=widths[i]+4;}
        buttonList.add(new ApexButton(104,x+10,y+92,side-20,23,ApexI18n.tr("Инструменты")).quiet());buttonList.add(new ApexButton(101,x+10,y+63,side-20,23,ApexI18n.tr("Друзья")).quiet());buttonList.add(new ApexButton(103,x+10,y+121,side-20,23,ApexI18n.tr("Оформление")).quiet());buttonList.add(new ApexButton(100,x+10,y+h-33,side-20,23,ApexI18n.tr("Редактор HUD"),true));buttonList.add(new ApexButton(102,x+w-28,y+10,18,20,"×").quiet());

    }
    private int categoryIndex(){return Arrays.asList("all","hud","gameplay","visual","performance").indexOf(category);}
    private List<ClientPreferences.Module> filtered(){List<ClientPreferences.Module> list=new ArrayList<ClientPreferences.Module>();for(ClientPreferences.Module m:ClientPreferences.MODULES)if((category.equals("all")||(category.equals("hud")?m.hud:category.equals(m.category)))&&(m.title+" "+m.id).toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT)))list.add(m);return list;}
    private int maximumScroll(){return Math.max(0,((filtered().size()+2)/3)*CARD_STEP-8-contentH);}
    protected void actionPerformed(GuiButton b)throws IOException{
        if(b.id>=1&&b.id<=5){category=new String[]{"all","hud","gameplay","visual","performance"}[b.id-1];scroll=0;initGui();}
        else if(b.id==104)mc.displayGuiScreen(new ApexClientTools(this,client));else if(b.id==100)mc.displayGuiScreen(new ApexHudEditor(this,client));else if(b.id==101)mc.displayGuiScreen(new ApexSocialScreen(this));else if(b.id==102)mc.displayGuiScreen(previous);else if(b.id==103)mc.displayGuiScreen(new ApexModuleOptions(this,client,null));
    }
    public void drawScreen(int mouseX,int mouseY,float partial){
        int mx=(int)(mouseX/uiScale),my=(int)(mouseY/uiScale);net.minecraft.client.renderer.GlStateManager.pushMatrix();net.minecraft.client.renderer.GlStateManager.scale(uiScale,uiScale,1);if(mc.theWorld==null)ApexMenuBackdrop.draw(uiWidth,uiHeight);else ApexTheme.rect(0,0,uiWidth,uiHeight,0x5507060B);ApexTheme.panel(x,y,w,h);ApexTheme.rect(x,y+38,w,1,0x447F7889);ApexTheme.logo(x+12,y+9,20);ApexTheme.BOLD.draw("APEX",x+39,y+12,0xF1EFF5);ApexTheme.TEXT.draw(ApexI18n.tr("Моды клиента"),contentX,y+15,0xC8C1D2);ApexTheme.TEXT.draw(ApexI18n.tr("Клиент"),x+17,y+44,0x837C90);ApexTheme.rect(x+side,y+39,1,h-40,0x337F7889);
        int searchY=y+68;ApexTheme.round(contentX,searchY,contentW,15,2,searching?0x805B506F:0x553F3F46);ApexTheme.icon("search",contentX+7,searchY+1,11,0xB4ADB9);String search=query.isEmpty()&&!searching?ApexI18n.tr("Поиск модов"):query+(searching&&(System.currentTimeMillis()/500)%2==0?"|":"");ApexTheme.TEXT.draw(ApexTheme.TEXT.trim(search,contentW-32),contentX+25,searchY+1,query.isEmpty()?0x9C97A4:0xECE8F2);
        scroll=Math.min(scroll,maximumScroll());List<ClientPreferences.Module> mods=filtered();String tooltip="";clipContent();
        for(int i=0;i<mods.size();i++){
            ClientPreferences.Module m=mods.get(i);int cx=contentX+(i%3)*(cardW+8),cy=contentY+(i/3)*CARD_STEP-scroll;
            if(cy+CARD_HEIGHT<contentY||cy>contentY+contentH)continue;
            boolean hover=ApexTheme.inside(mx,my,cx,cy,cardW,CARD_HEIGHT)&&my>=contentY&&my<contentY+contentH;
            boolean enabled=client.preferences.enabled(m.id);
            ApexTheme.round(cx,cy,cardW,CARD_HEIGHT,8,hover?0xEEAF96F2:enabled?0x805F508B:0x454F4C5A);
            ApexTheme.round(cx+1,cy+1,cardW-2,CARD_HEIGHT-2,7,enabled?0xEF252035:0xEE191820);
            ApexTheme.round(cx+9,cy+9,28,28,8,enabled?0x544E38A1:0x503B3946);
            ApexTheme.icon(m.icon,cx+14,cy+14,18,enabled?0xCAB3FF:0xACA7BC);
            ApexTheme.icon("settings",cx+cardW-23,cy+14,12,hover?0xFFFFFF:0xA199B2);
            ApexTheme.BOLD.draw(ApexTheme.BOLD.trim(m.title,cardW-18),cx+9,cy+44,0xF5F1FC);
            ApexTheme.TEXT.draw(ApexTheme.TEXT.trim(m.description,cardW-18),cx+9,cy+60,0xADA6BF);
            ApexTheme.rect(cx+9,cy+77,cardW-18,1,0x22CDBBEE);
            ApexTheme.TEXT.draw(ApexI18n.tr(enabled?"Вкл":"Выкл"),cx+10,cy+84,enabled?0xCAB3FF:0xA39FAC);
            ApexTheme.round(cx+cardW-35,cy+83,25,13,6,enabled?0xFF9872EF:0xFF454152);
            ApexTheme.round(cx+cardW-(enabled?21:33),cy+85,9,9,4,0xFFF9F7FF);
            if(hover)tooltip=m.description;
        }
        ApexTheme.unclip();if(mods.isEmpty())ApexTheme.TEXT.centered(ApexI18n.tr("Ничего не найдено"),contentX+contentW/2f,contentY+36,ApexTheme.MUTED);
        int max=maximumScroll();if(max>0){float thumb=Math.max(15,contentH*(float)contentH/(contentH+max));ApexTheme.round(contentX+contentW+3,contentY,2,contentH,1,0xFF302238);ApexTheme.round(contentX+contentW+3,contentY+(contentH-thumb)*scroll/max,2,thumb,1,0xFF86619D);}
        super.drawScreen(mx,my,partial);
        if(!tooltip.isEmpty()&&my>=contentY&&my<contentY+contentH){int tw=Math.min(contentW,(int)Math.ceil(ApexTheme.TEXT.width(tooltip))+14),tx=Math.min(mx+9,x+w-tw-6),ty=Math.max(y+40,my-23);ApexTheme.round(tx,ty,tw,19,3,0xEE201E28);ApexTheme.TEXT.draw(ApexTheme.TEXT.trim(tooltip,tw-12),tx+6,ty+4,0xDCD6E5);}
        net.minecraft.client.renderer.GlStateManager.popMatrix();
    }
    private void clipContent(){org.lwjgl.opengl.GL11.glEnable(org.lwjgl.opengl.GL11.GL_SCISSOR_TEST);org.lwjgl.opengl.GL11.glScissor(contentX*2,mc.displayHeight-(contentY+contentH)*2,contentW*2,contentH*2);}
    protected void mouseClicked(int mx,int my,int button)throws IOException{
        mx=(int)(mx/uiScale);my=(int)(my/uiScale);super.mouseClicked(mx,my,button);if(button!=0&&button!=1)return;searching=ApexTheme.inside(mx,my,contentX,y+68,contentW,15);if(!ApexTheme.inside(mx,my,contentX,contentY,contentW,contentH))return;
        int col=(mx-contentX)/(cardW+8),row=(my-contentY+scroll)/CARD_STEP;if(col>=3)return;int index=row*3+col;List<ClientPreferences.Module> mods=filtered();if(index<0||index>=mods.size())return;int cx=contentX+col*(cardW+8),cy=contentY+row*CARD_STEP-scroll;if(!ApexTheme.inside(mx,my,cx,cy,cardW,CARD_HEIGHT))return;
        ClientPreferences.Module module=mods.get(index);if(button==0&&my>=cy+78)client.preferences.toggle(module.id);else mc.displayGuiScreen(new ApexModuleOptions(this,client,module));
    }
    protected void keyTyped(char character,int key)throws IOException{
        if(key==Keyboard.KEY_ESCAPE||key==client.menu.getKeyCode()){mc.displayGuiScreen(previous);return;}
        if(isKeyComboCtrlV(key)){String text=getClipboardString();for(char c:text.toCharArray())if(ChatAllowedCharacters.isAllowedCharacter(c)&&query.length()<48)query+=c;scroll=0;return;}
        if(key==Keyboard.KEY_BACK&&query.length()>0){query=query.substring(0,query.length()-1);scroll=0;return;}
        if(ChatAllowedCharacters.isAllowedCharacter(character)&&query.length()<48){query+=character;searching=true;scroll=0;}
    }
    public void handleMouseInput()throws IOException{super.handleMouseInput();int wheel=Mouse.getEventDWheel();if(wheel!=0)scroll=Math.max(0,Math.min(maximumScroll(),scroll+(wheel>0?-36:36)));}
    public void onGuiClosed(){client.preferences.flush();Keyboard.enableRepeatEvents(false);super.onGuiClosed();}
}
