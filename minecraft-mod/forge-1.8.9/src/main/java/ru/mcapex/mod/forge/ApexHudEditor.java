package ru.mcapex.mod.forge;
import net.minecraft.client.gui.*;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import java.io.IOException;
import java.util.*;

final class ApexHudEditor extends ApexScreen {
    private static final int GRID_STEP = 8;
    private static boolean gridVisible = true;
    private static boolean gridSnap = false;
    private GuiButton gridButton, snapButton;
    private final GuiScreen previous;private final ApexHud client;private String selected;private boolean dragging,resizing;private int offsetX,offsetY,startMouseX,startMouseY,anchorX,anchorY,startWidth,startHeight,edgeX,edgeY;private double startScale;
    ApexHudEditor(GuiScreen previous,ApexHud client){this.previous=previous;this.client=client;}
    public void initGui() {
        super.initGui();
        buttonList.clear();
        buttonList.add(new ApexButton(0, 10, height - 30, 70, 21, ApexI18n.tr("Готово"), true));
        buttonList.add(new ApexButton(1, 88, height - 30, 94, 21, ApexI18n.tr("Сбросить HUD")));
        gridButton = new ApexButton(2, 10, 40, 88, 21, "");
        snapButton = new ApexButton(3, 104, 40, 96, 21, "");
        buttonList.add(gridButton);
        buttonList.add(snapButton);
        updateGridButtons();
    }

    private void updateGridButtons() {
        gridButton.displayString = ApexI18n.tr(gridVisible ? "Сетка: вкл." : "Сетка: выкл.");
        snapButton.displayString = ApexI18n.tr(gridSnap ? "Привязка: вкл." : "Привязка: выкл.");
    }

    protected void actionPerformed(GuiButton button) throws IOException {
        if (button.id == 0) mc.displayGuiScreen(previous);
        else if (button.id == 1) client.preferences.resetLayout();
        else if (button.id == 2) {
            gridVisible = !gridVisible;
            updateGridButtons();
        } else if (button.id == 3) {
            gridSnap = !gridSnap;
            updateGridButtons();
        }
    }

    private void drawGrid() {
        for (int x = GRID_STEP; x < width; x += GRID_STEP) {
            drawRect(x, 38, x + 1, height - 34, x % 32 == 0 ? 0x34B99ADB : 0x16B99ADB);
        }
        for (int y = 40; y < height - 34; y += GRID_STEP) {
            drawRect(0, y, width, y + 1, y % 32 == 0 ? 0x34B99ADB : 0x16B99ADB);
        }
        drawRect(width / 2, 38, width / 2 + 1, height - 34, 0x54C8A6EF);
        drawRect(0, height / 2, width, height / 2 + 1, 0x54C8A6EF);
    }

    private int snap(int coordinate) {
        return gridSnap && !isShiftKeyDown() ? Math.round(coordinate / (float) GRID_STEP) * GRID_STEP : coordinate;
    }

    private void handles(ApexHud.Widget w){int[] xs={w.x,w.x+w.screenWidth()/2,w.x+w.screenWidth()},ys={w.y,w.y+w.screenHeight()/2,w.y+w.screenHeight()};for(int ix=0;ix<3;ix++)for(int iy=0;iy<3;iy++)if(ix!=1||iy!=1){ApexTheme.round(xs[ix]-2,ys[iy]-2,5,5,1,0xFFE5D0FA);}}
    public void drawScreen(int mx,int my,float partial){backdrop();if(gridVisible&&height>74)drawGrid();ApexTheme.BOLD.centered(ApexI18n.tr("Редактор HUD"),width/2f,9,0xF0E2FC);ApexTheme.TEXT.centered(ApexI18n.tr("Потяни край — размер · центр — позиция · ПКМ — настройки"),width/2f,23,0xBAA3CC);
        for(ApexHud.Widget widget:client.widgets(width,height,true)){boolean hover=ApexTheme.inside(mx,my,widget.x-4,widget.y-4,widget.screenWidth()+8,widget.screenHeight()+8);boolean active=hover||widget.module.id.equals(selected);if(active){ApexTheme.round(widget.x-2,widget.y-2,widget.screenWidth()+4,widget.screenHeight()+4,4,0x778A64B4);if(widget.y>14)ApexTheme.TEXT.draw(widget.module.title,widget.x,widget.y-13,0xE4CEF5);}client.drawWidget(widget);if(active)handles(widget);}ApexTheme.TEXT.draw(ApexTheme.TEXT.trim(ApexI18n.tr("Tab — выбрать · стрелки — переместить"),width-200),190,height-23,0xB39AC8);super.drawScreen(mx,my,partial);}
    private ApexHud.Widget find(String id){for(ApexHud.Widget w:client.widgets(width,height,true))if(w.module.id.equals(id))return w;return null;}
    protected void mouseClicked(int mx,int my,int button)throws IOException{
        for(Object raw:buttonList){GuiButton b=(GuiButton)raw;if(ApexTheme.inside(mx,my,b.xPosition,b.yPosition,b.width,b.height)){super.mouseClicked(mx,my,button);return;}}
        List<ApexHud.Widget> widgets=client.widgets(width,height,true);Collections.reverse(widgets);for(ApexHud.Widget w:widgets)if(ApexTheme.inside(mx,my,w.x-4,w.y-4,w.screenWidth()+8,w.screenHeight()+8)){selected=w.module.id;if(button==1){mc.displayGuiScreen(new ApexModuleOptions(this,client,w.module));return;}if(button==0){edgeX=Math.abs(mx-w.x)<=5?-1:Math.abs(mx-w.x-w.screenWidth())<=5?1:0;edgeY=Math.abs(my-w.y)<=5?-1:Math.abs(my-w.y-w.screenHeight())<=5?1:0;resizing=edgeX!=0||edgeY!=0;dragging=!resizing;offsetX=mx-w.x;offsetY=my-w.y;startMouseX=mx;startMouseY=my;anchorX=w.x;anchorY=w.y;startWidth=w.screenWidth();startHeight=w.screenHeight();startScale=client.preferences.position(selected).get("scale").getAsDouble();}return;}selected=null;
    }
    protected void mouseClickMove(int mx,int my,int button,long elapsed){if(selected==null)return;if(dragging)client.preferences.position(selected,snap(mx-offsetX)/(double)width,snap(my-offsetY)/(double)height);else if(resizing){double rx=edgeX==0?1:Math.max(.1,(startWidth+(mx-startMouseX)*edgeX)/(double)startWidth),ry=edgeY==0?1:Math.max(.1,(startHeight+(my-startMouseY)*edgeY)/(double)startHeight),ratio=edgeX==0?ry:edgeY==0?rx:Math.max(rx,ry);double desired=Math.max(.6,Math.min(2,startScale*ratio));client.preferences.scale(selected,desired-client.preferences.position(selected).get("scale").getAsDouble());double actual=desired/startScale;client.preferences.position(selected,(edgeX<0?anchorX+startWidth-startWidth*actual:anchorX)/(double)width,(edgeY<0?anchorY+startHeight-startHeight*actual:anchorY)/(double)height);}}
    protected void mouseReleased(int mx,int my,int button){dragging=false;resizing=false;client.preferences.flush();super.mouseReleased(mx,my,button);}
    public void handleMouseInput()throws IOException{super.handleMouseInput();int wheel=Mouse.getEventDWheel();if(wheel!=0&&selected!=null)client.preferences.scale(selected,wheel>0?.05:-.05);}
    protected void keyTyped(char c,int key)throws IOException{if(key==Keyboard.KEY_ESCAPE){mc.displayGuiScreen(previous);return;}List<ApexHud.Widget> list=client.widgets(width,height,true);if(key==Keyboard.KEY_TAB&&!list.isEmpty()){int index=-1;for(int i=0;i<list.size();i++)if(list.get(i).module.id.equals(selected))index=i;selected=list.get((index+1)%list.size()).module.id;return;}ApexHud.Widget widget=find(selected);if(widget==null)return;int step=isShiftKeyDown()?10:1,dx=key==Keyboard.KEY_LEFT?-step:key==Keyboard.KEY_RIGHT?step:0,dy=key==Keyboard.KEY_UP?-step:key==Keyboard.KEY_DOWN?step:0;if(dx!=0||dy!=0)client.preferences.position(selected,(widget.x+dx)/(double)width,(widget.y+dy)/(double)height);}
    public void onGuiClosed(){client.preferences.flush();super.onGuiClosed();}
}
