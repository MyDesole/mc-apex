package ru.mcapex.mod.forge;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;

final class ApexIconButton extends GuiButton {
    final String icon, label;
    ApexIconButton(int id, int x, int y, String icon, String label) { super(id, x, y, 22, 22, ""); this.icon = icon; this.label = label; }
    public void drawButton(Minecraft mc, int mx, int my) {
        if (!visible) return;
        hovered = ApexTheme.inside(mx, my, xPosition, yPosition, width, height);
        ApexTheme.round(xPosition, yPosition, width, height, 3, hovered ? 0xCC30263C : 0xAA1B1722);
        ApexControlIcon.draw(icon, xPosition + 5, yPosition + 5, 12, hovered ? 0xF0E9FA : 0xBFB5CF);
    }
}
