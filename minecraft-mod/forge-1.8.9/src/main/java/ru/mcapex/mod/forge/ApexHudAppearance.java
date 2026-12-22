package ru.mcapex.mod.forge;

import net.minecraft.client.gui.*;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.input.Keyboard;
import java.io.IOException;

final class ApexHudAppearance extends ApexScreen {
    private final GuiScreen previous;
    private final ApexHud client;
    private final ClientPreferences.Module module;
    private GuiTextField[] fields;
    private final String[] keys={"backgroundColor","textColor","accentColor","text"};
    private final String[] labels={ApexI18n.tr("Цвет фона"),ApexI18n.tr("Цвет текста"),ApexI18n.tr("Цвет акцента"),ApexI18n.tr("Свой текст")};
    private int x,y,w,h,row,fontY;
    ApexHudAppearance(GuiScreen previous,ApexHud client,ClientPreferences.Module module){this.previous=previous;this.client=client;this.module=module;}
    public void initGui(){
        super.initGui();Keyboard.enableRepeatEvents(true);w=Math.min(410,width-20);h=Math.min(326,height-16);x=(width-w)/2;y=(height-h)/2;row=h<300?28:32;fontY=y+51+4*row;buttonList.clear();
        fields=new GuiTextField[4];String[] defaults={"#15111d","#eee9f5",client.preferences.string("accent"),""};
        for(int i=0;i<4;i++){fields[i]=new GuiTextField(100+i,fontRendererObj,x+138,y+57+i*row,w-160,12);fields[i].setEnableBackgroundDrawing(false);fields[i].setMaxStringLength(i==3?240:7);fields[i].setText(client.preferences.style(module.id,keys[i],defaults[i]));}
        buttonList.add(new ApexButton(3,x+w-111,y+12,95,21,ApexI18n.tr("Рамка HUD")));
        buttonList.add(new ApexButton(1,x+132,fontY,w-148,23,fontLabel()));
        buttonList.add(new ApexButton(0,x+16,y+h-31,78,21,ApexI18n.tr("Готово"),true));
        buttonList.add(new ApexButton(2,x+w-130,y+h-31,114,21,ApexI18n.tr("Сбросить стиль")));
    }
    private String fontLabel(){String f=client.preferences.style(module.id,"font","minecraft");return f.equals("bold")?ApexI18n.tr("Golos · жирный"):f.equals("golos")?ApexI18n.tr("Golos · обычный"):"Minecraft";}
    public void drawScreen(int mx,int my,float partial){
        backdrop();ApexTheme.panel(x,y,w,h);ApexTheme.BOLD.draw(ApexTheme.BOLD.trim(module.title,w-140),x+16,y+17,0xEEE9F5);
        for(int i=0;i<4;i++){ApexTheme.TEXT.draw(labels[i],x+16,y+57+i*row,0xBFB1CE);ApexTheme.round(x+132,y+51+i*row,w-148,21,3,fields[i].isFocused()?0xAA544264:0x552D2537);ApexTheme.round(x+133,y+52+i*row,w-150,19,2,0xCC15121B);fields[i].drawTextBox();if(i<3)ApexTheme.round(x+115,y+57+i*row,9,9,2,0xFF000000|client.preferences.color(module.id,keys[i],i==0?0x15111D:i==1?0xEEE9F5:client.preferences.accent()));}
        ApexTheme.TEXT.draw(ApexI18n.tr("Шрифт"),x+16,fontY+7,0xBFB1CE);
        ApexTheme.TEXT.draw(ApexTheme.TEXT.trim(ApexI18n.tr("{value} — только значение, без подписи"),w-32),x+16,fontY+33,0xA296B2);
        ApexTheme.TEXT.draw(ApexTheme.TEXT.trim(ApexI18n.tr("Например: Играю уже: {value}. Пусто — стандартный текст."),w-32),x+16,fontY+48,0xA296B2);
        int previewY=fontY+65,available=y+h-40-previewY;
        if(available>12)for(ApexHud.Widget widget:client.widgets(width,height,true))if(widget.module.id.equals(module.id)){
            float factor=Math.min(1,Math.min((w-32)/(float)Math.max(1,widget.screenWidth()),available/(float)Math.max(1,widget.screenHeight())));
            GlStateManager.pushMatrix();GlStateManager.translate(x+16-widget.x*factor,previewY-widget.y*factor,0);GlStateManager.scale(factor,factor,1);client.drawWidget(widget);GlStateManager.popMatrix();break;
        }
        super.drawScreen(mx,my,partial);
    }
    protected void actionPerformed(GuiButton b)throws IOException{
        if(b.id==3)mc.displayGuiScreen(new ApexHudBorderScreen(this,client,module));
        if(b.id==0)mc.displayGuiScreen(previous);
        if(b.id==1){String current=client.preferences.style(module.id,"font","minecraft");client.preferences.setStyle(module.id,"font",current.equals("minecraft")?"golos":current.equals("golos")?"bold":"minecraft");b.displayString=fontLabel();}
        if(b.id==2){client.preferences.resetStyle(module.id);initGui();}
    }
    protected void mouseClicked(int mx,int my,int button)throws IOException{super.mouseClicked(mx,my,button);for(GuiTextField field:fields)field.mouseClicked(mx,my,button);}
    protected void keyTyped(char c,int key)throws IOException{
        if(key==Keyboard.KEY_ESCAPE){mc.displayGuiScreen(previous);return;}
        if(key==Keyboard.KEY_TAB){int index=-1;for(int i=0;i<fields.length;i++)if(fields[i].isFocused())index=i;for(GuiTextField field:fields)field.setFocused(false);fields[(index+1)%fields.length].setFocused(true);return;}
        for(int i=0;i<fields.length;i++)if(fields[i].textboxKeyTyped(c,key)){String text=fields[i].getText();boolean valid=i==3||text.matches("#[a-fA-F0-9]{6}");fields[i].setTextColor(valid?0xEEE9F5:0xDF9AAA);if(valid)client.preferences.setStyle(module.id,keys[i],text);}
    }
    public void updateScreen(){for(GuiTextField field:fields)field.updateCursorCounter();}
    public void onGuiClosed(){Keyboard.enableRepeatEvents(false);client.preferences.flush();super.onGuiClosed();}
}
