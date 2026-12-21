package ru.mcapex.mod.forge;
import net.minecraft.client.gui.GuiChat;
import org.lwjgl.input.Mouse;
import java.io.IOException;

final class ApexChatScreen extends GuiChat {
    private long copied;
    ApexChatScreen(String text){super(text);}
    protected void mouseClicked(int x,int y,int button)throws IOException{
        if(button==1&&mc.ingameGUI.getChatGUI() instanceof ApexChat){String text=((ApexChat)mc.ingameGUI.getChatGUI()).copyAt(Mouse.getX(),Mouse.getY());if(text!=null){setClipboardString(text);copied=System.currentTimeMillis();return;}}
        super.mouseClicked(x,y,button);
    }
    public void drawScreen(int x,int y,float partial){super.drawScreen(x,y,partial);ApexTheme.TEXT.draw(System.currentTimeMillis()-copied<1800?ApexI18n.tr("Сообщение скопировано"):ApexI18n.tr("ПКМ по сообщению — скопировать"),8,height-29,0xBA9CD4);}
}
