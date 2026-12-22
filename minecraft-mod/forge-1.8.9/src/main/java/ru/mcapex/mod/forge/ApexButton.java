package ru.mcapex.mod.forge;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;

final class ApexButton extends GuiButton {
    private final boolean primary;
    private String icon;
    String hint;
    private boolean quiet;
    private float hover;
    private long lastFrame;
    ApexButton(int id,int x,int y,int w,int h,String text){this(id,x,y,w,h,text,false);}
    ApexButton(int id,int x,int y,int w,int h,String text,boolean primary){super(id,x,y,w,h,text);this.primary=primary;}
    ApexButton icon(String value,String tooltip){icon=value;hint=tooltip;return this;}
    ApexButton quiet(){quiet=true;return this;}
    public void drawButton(Minecraft mc,int mx,int my){
        if(!visible)return;
        hovered=enabled&&ApexTheme.inside(mx,my,xPosition,yPosition,width,height);
        long now=System.nanoTime();float delta=lastFrame==0?1:Math.min(1,(now-lastFrame)/120000000f);lastFrame=now;hover+=(hovered?1-hover:-hover)*delta;
        int border=!enabled?0x183E3748:primary?0x887D689B:mix(0x285F5B69,0x557F748E,hover);
        int fill=!enabled?0x991B1821:primary?mix(0xDA604780,0xED70538F,hover):quiet?mix(0x001E1926,0xCC2B2435,hover):mix(0xCE17171C,0xE025232C,hover);
        if(!quiet||hover>.01f||primary)ApexTheme.round(xPosition,yPosition,width,height,3,border);
        ApexTheme.round(xPosition+.5f,yPosition+.5f,width-1,height-1,2.5f,fill);
        int color=!enabled?0x6E6579:primary?0xE9DEF8:mix(0xD3CFDC,0xF0E8F8,hover);
        ApexFont font=primary?ApexTheme.BOLD:ApexTheme.TEXT;
        String label=font.trim(displayString,Math.max(0,width-(icon==null?12:30)));
        if(icon!=null){int ix=displayString.isEmpty()?xPosition+(width-11)/2:xPosition+9;ApexControlIcon.draw(icon,ix,yPosition+(height-11)/2,11,color);}
        if(!label.isEmpty())font.centered(label,xPosition+(icon==null?width/2f:(width+15)/2f),yPosition+(height-11)/2f+.5f,color);
    }
    private static int mix(int a,int b,float t){int result=0;for(int shift:new int[]{0,8,16,24})result|=(Math.round((a>>>shift&255)*(1-t)+(b>>>shift&255)*t)&255)<<shift;return result;}
}
