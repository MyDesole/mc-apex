package ru.mcapex.mod.forge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
final class ApexSlider extends GuiButton {
 private final ClientPreferences preferences;private final String key,label;private boolean dragging;
 ApexSlider(int id,int x,int y,int width,String label,String key,ClientPreferences preferences){super(id,x,y,width,43,label);this.preferences=preferences;this.key=key;this.label=label;}
 private void update(int mouseX){preferences.option(key,Math.round(Math.max(0,Math.min(1,(mouseX-xPosition-5d)/(width-10)))*100));}
 public void drawButton(Minecraft mc,int mouseX,int mouseY){if(!visible)return;if(dragging)update(mouseX);double value=preferences.option(key);ApexTheme.TEXT.draw(label,xPosition,yPosition+3,0xD5C7E4);ApexTheme.TEXT.draw((int)value+"%",xPosition+width-32,yPosition+3,0xCDB4F4);ApexTheme.round(xPosition+5,yPosition+height-12,width-10,3,1,0x885B4B6D);ApexTheme.round(xPosition+5,yPosition+height-12,(float)((width-10)*value/100),3,1,0xFFB098DA);ApexTheme.round((float)(xPosition+2+(width-10)*value/100),yPosition+height-16,7,11,3,0xFFE5D7F9);}
 public boolean mousePressed(Minecraft mc,int mouseX,int mouseY){if(super.mousePressed(mc,mouseX,mouseY)){dragging=true;update(mouseX);return true;}return false;}
 public void mouseReleased(int mouseX,int mouseY){dragging=false;}
}
