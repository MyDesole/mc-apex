package ru.mcapex.mod.forge;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;

final class ApexMainButton extends GuiButton {
    private final boolean primary;
    ApexMainButton(int id, int x, int y, int width, String text, boolean primary) { super(id, x, y, width, 20, text); this.primary = primary; }
    public void drawButton(Minecraft mc, int mx, int my) {
        hovered = ApexTheme.inside(mx, my, xPosition, yPosition, width, height);
        if(!visible)return;
        int border=!enabled?0x223A3048:primary?0x997D689A:hovered?0x667F6D96:0x3D776785;
        int fill=!enabled?0x991B1721:primary?hovered?0xDD61487E:0xDD503B6A:hovered?0xED24212D:0xE0131319;
        ApexTheme.round(xPosition,yPosition,width,height,3,border);
        ApexTheme.round(xPosition+.5f,yPosition+.5f,width-1,height-1,2.5f,fill);
        (primary?ApexTheme.BOLD:ApexTheme.TEXT).centered(displayString,xPosition+width/2f,yPosition+4.5f,!enabled?0x746A80:primary?0xE8DDF5:hovered?0xE0D5ED:0xE1DDE9);
    }
}
