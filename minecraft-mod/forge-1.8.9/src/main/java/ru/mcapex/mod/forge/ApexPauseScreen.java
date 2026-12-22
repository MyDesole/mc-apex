package ru.mcapex.mod.forge;

import net.minecraft.client.gui.*;
import org.lwjgl.input.Keyboard;
import java.io.IOException;

final class ApexPauseScreen extends ApexScreen {
    private final ApexHud client;
    private int x,y,w,h;
    ApexPauseScreen(ApexHud client){this.client=client;}
    public void initGui(){
        super.initGui();w=Math.min(256,width-24);h=Math.min(260,height-20);x=(width-w)/2;y=(height-h)/2;buttonList.clear();
        int inner=w-32,gap=8,half=(inner-gap)/2,top=y+62,row=Math.max(24,(h-116)/4);
        buttonList.add(new ApexButton(0,x+16,top,inner,25,ApexI18n.tr("Продолжить игру"),true));
        buttonList.add(new ApexButton(1,x+16,top+row+5,half,25,ApexI18n.tr("Моды клиента")));
        buttonList.add(new ApexButton(6,x+16+half+gap,top+row+5,half,25,ApexI18n.tr("Редактор HUD")));
        buttonList.add(new ApexButton(2,x+16,top+row*2+5,half,25,ApexI18n.tr("Друзья и чат")));
        buttonList.add(new ApexButton(5,x+16+half+gap,top+row*2+5,half,25,ApexI18n.tr("Косметика")));
        buttonList.add(new ApexButton(3,x+16,top+row*3+5,inner,25,ApexI18n.tr("Настройки Minecraft")));
        buttonList.add(new ApexButton(4,x+16,y+h-36,inner,25,mc.isIntegratedServerRunning()?ApexI18n.tr("Сохранить и выйти"):ApexI18n.tr("Отключиться")).quiet());
    }
    public void drawScreen(int mx,int my,float partial){
        backdrop();ApexTheme.panel(x,y,w,h);ApexTheme.logo(x+17,y+18,24);ApexTheme.BOLD.draw("APEX",x+52,y+20,0xEEE9F5);
        String location=mc.isIntegratedServerRunning()?ApexI18n.tr("Одиночная игра"):mc.getCurrentServerData()==null?ApexI18n.tr("В игре"):mc.getCurrentServerData().serverIP;
        ApexTheme.TEXT.draw(ApexTheme.TEXT.trim(location,w-72),x+52,y+37,0xA59AB3);
        ApexTheme.rect(x+16,y+52,w-32,1,0x283C334B);
        super.drawScreen(mx,my,partial);
    }
    protected void actionPerformed(GuiButton b)throws IOException{
        if(b.id==0){mc.displayGuiScreen(null);mc.setIngameFocus();}
        else if(b.id==1)mc.displayGuiScreen(new ApexMenuScreen(this,client));
        else if(b.id==6)mc.displayGuiScreen(new ApexHudEditor(this,client));
        else if(b.id==2)mc.displayGuiScreen(new ApexSocialScreen(this));
        else if(b.id==3)mc.displayGuiScreen(new GuiOptions(this,mc.gameSettings));
        else if(b.id==5)mc.displayGuiScreen(new ApexCosmeticScreen(this));
        else if(b.id==4&&mc.theWorld!=null){mc.theWorld.sendQuittingDisconnectingPacket();mc.loadWorld(null);mc.displayGuiScreen(new ApexMainMenu(client));}
    }
    protected void keyTyped(char c,int key)throws IOException{if(key==Keyboard.KEY_ESCAPE){mc.displayGuiScreen(null);mc.setIngameFocus();}}
    public boolean doesGuiPauseGame(){return true;}
}
