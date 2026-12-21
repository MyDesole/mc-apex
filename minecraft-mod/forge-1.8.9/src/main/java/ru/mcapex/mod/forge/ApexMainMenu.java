package ru.mcapex.mod.forge;

import net.minecraft.client.gui.*;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.GuiConnecting;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.input.Keyboard;
import java.io.IOException;

final class ApexMainMenu extends ApexScreen {
    private final ApexHud client;
    private int center, top, uiWidth, uiHeight;
    private float uiScale;
    ApexMainMenu(ApexHud client) { this.client = client; }
    public void initGui() {
        super.initGui();
        // Keep this menu compact even when Minecraft's inventory GUI scale is large.
        uiScale = 2f / new ScaledResolution(mc).getScaleFactor();
        uiWidth = Math.round(width / uiScale); uiHeight = Math.round(height / uiScale);
        center = uiWidth / 2; top = Math.max(22, uiHeight / 2 - 105);
        int buttonWidth = Math.min(192, uiWidth - 32), left = center - buttonWidth / 2, start = top + 88;
        buttonList.clear();
        buttonList.add(new ApexMainButton(1, left, start, buttonWidth, ApexI18n.tr("Играть на APEX"), true));
        buttonList.add(new ApexMainButton(5, left, start + 28, buttonWidth, ApexI18n.tr("Список серверов"), false));
        buttonList.add(new ApexMainButton(4, left, start + 56, buttonWidth, ApexI18n.tr("Одиночная игра"), false));

        int bottom = uiHeight - 36;
        buttonList.add(new ApexIconButton(2, center - 67, bottom, "grid", ApexI18n.tr("Моды APEX")));
        buttonList.add(new ApexIconButton(3, center - 39, bottom, "users", ApexI18n.tr("Друзья и сообщения")));
        buttonList.add(new ApexIconButton(6, center - 11, bottom, "settings", ApexI18n.tr("Настройки Minecraft")));
        buttonList.add(new ApexIconButton(9, center + 17, bottom, "folder", ApexI18n.tr("Ресурспаки")));
        buttonList.add(new ApexIconButton(8,center+45,bottom,"gem",ApexI18n.tr("Косметика")));
        buttonList.add(new ApexIconButton(7, uiWidth - 34, 12, "close", ApexI18n.tr("Выйти из игры")));
        buttonList.add(new ApexIconButton(10, 12, 12, "users", ApexI18n.tr("Аккаунт APEX")));
    }
    public void drawScreen(int mouseX, int mouseY, float partial) {
        int mx = (int) (mouseX / uiScale), my = (int) (mouseY / uiScale);
        GlStateManager.disableDepth(); GlStateManager.depthMask(false); GlStateManager.pushMatrix(); GlStateManager.scale(uiScale, uiScale, 1);
        ApexMenuBackdrop.draw(uiWidth, uiHeight);
        ApexTheme.logo(center - 28, top, 56);
        ApexTheme.BOLD.centered("APEX", center, top + 66, 0xF0ECF5);
        ApexTheme.round(10,10,Math.min(170,ApexTheme.TEXT.width(mc.getSession().getUsername())+46),26,4,0xCC121118);
        ApexTheme.TEXT.draw(mc.getSession().getUsername(),42,17,0xDAD4E4);
        ApexTheme.TEXT.draw("1.8.9", 12, uiHeight - 14, 0x8B8298);
        ApexTheme.TEXT.draw("mc-apex.ru", uiWidth - ApexTheme.TEXT.width("mc-apex.ru") - 12, uiHeight - 14, 0x8B8298);
        super.drawScreen(mx, my, partial);
        for (GuiButton button : buttonList) if (button instanceof ApexIconButton && ApexTheme.inside(mx, my, button.xPosition, button.yPosition, button.width, button.height)) {
            String tip = ((ApexIconButton) button).label; int tw = (int) ApexTheme.TEXT.width(tip) + 14;
            int tx = Math.max(6, Math.min(uiWidth - tw - 6, button.xPosition + 11 - tw / 2)), ty = button.yPosition > uiHeight / 2 ? button.yPosition - 23 : button.yPosition + 28;
            ApexTheme.round(tx, ty, tw, 18, 3, 0xED211D2A); ApexTheme.TEXT.draw(tip, tx + 7, ty + 3, 0xDDD4E8);
        }
        GlStateManager.popMatrix();
    }
    protected void mouseClicked(int mx, int my, int button) throws IOException { super.mouseClicked((int) (mx / uiScale), (int) (my / uiScale), button); }
    protected void mouseReleased(int mx, int my, int button) { super.mouseReleased((int) (mx / uiScale), (int) (my / uiScale), button); }
    protected void actionPerformed(GuiButton b) throws IOException {
        if (b.id == 1) mc.displayGuiScreen(new GuiConnecting(this, mc, new ServerData("APEX", "apexpvp.pro", false)));
        else if (b.id == 2) mc.displayGuiScreen(new ApexMenuScreen(this, client));
        else if (b.id == 3) mc.displayGuiScreen(new ApexSocialScreen(this));
        else if (b.id == 4) mc.displayGuiScreen(new GuiSelectWorld(this));
        else if (b.id == 5) mc.displayGuiScreen(new GuiMultiplayer(this));
        else if (b.id == 6) mc.displayGuiScreen(new GuiOptions(this, mc.gameSettings));
        else if (b.id == 7) { client.preferences.flush(); mc.shutdown(); }
        else if (b.id == 8) mc.displayGuiScreen(new ApexCosmeticScreen(this));
        else if (b.id == 9) mc.displayGuiScreen(new GuiScreenResourcePacks(this));
        else if (b.id == 10) mc.displayGuiScreen(new ApexSocialScreen(this));
    }
    protected void keyTyped(char c, int key) throws IOException { if (key == Keyboard.KEY_RSHIFT) mc.displayGuiScreen(new ApexMenuScreen(this, client)); }
}
