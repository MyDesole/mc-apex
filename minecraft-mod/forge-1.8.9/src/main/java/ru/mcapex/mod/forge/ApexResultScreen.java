package ru.mcapex.mod.forge;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.*;
import java.io.IOException;
import java.util.Locale;
final class ApexResultScreen extends ApexScreen {
 private final JsonObject data;private int x,y,w,h;
 ApexResultScreen(JsonObject data){this.data=data;}
 public void initGui(){super.initGui();w=Math.min(370,width-24);h=Math.min(280,height-20);x=(width-w)/2;y=(height-h)/2;buttonList.clear();buttonList.add(new ApexButton(0,x+12,y+h-34,80,22,ApexI18n.tr("Закрыть")));String nick=LauncherBridge.value(data,"opponent","");if(nick.matches("[a-zA-Z0-9_]{3,16}"))buttonList.add(new ApexButton(1,x+98,y+h-34,116,22,ApexI18n.tr("Ещё дуэль")));buttonList.add(new ApexButton(2,x+w-142,y+h-34,130,22,ApexI18n.tr("Позвать друга")));}
 public void drawScreen(int mx,int my,float partial){backdrop();ApexTheme.panel(x,y,w,h);ApexTheme.BOLD.draw(LauncherBridge.value(data,"result",ApexI18n.tr("Матч завершён")),x+18,y+18,0xEEE5FA);ApexTheme.TEXT.draw(LauncherBridge.value(data,"kit","")+" · "+LauncherBridge.value(data,"duration",""),x+18,y+44,0xB9A6CF);String[] rows={ApexI18n.tr("Соперник: ")+LauncherBridge.value(data,"opponent","—"),ApexI18n.tr("Попаданий: ")+LauncherBridge.value(data,"hits","0"),String.format(Locale.ROOT,ApexI18n.tr("Точность ближних атак: %.1f%%"),number("accuracy")),ApexI18n.tr("Лучшая серия: ")+LauncherBridge.value(data,"bestCombo","0"),String.format(Locale.ROOT,ApexI18n.tr("Нанесено урона: %.1f"),number("damage"))};for(int i=0;i<rows.length;i++)ApexTheme.TEXT.draw(ApexTheme.TEXT.trim(rows[i],w-36),x+18,y+77+i*25,0xD5C7E4);super.drawScreen(mx,my,partial);}
 private double number(String key){try{return data.get(key).getAsDouble();}catch(Exception e){return 0;}}
 protected void actionPerformed(GuiButton b)throws IOException{mc.displayGuiScreen(null);if(b.id==1&&ApexClientFeatures.onApex()){String nick=LauncherBridge.value(data,"opponent","");if(nick.matches("[a-zA-Z0-9_]{3,16}"))mc.thePlayer.sendChatMessage("/d "+nick);}if(b.id==2)mc.displayGuiScreen(new ApexSocialScreen(null));}
}
