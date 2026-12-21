package ru.mcapex.mod.forge;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.potion.Potion;

final class ApexSprint {
    private static Object world;
    private static boolean latched=true,previousDown,armed;
    private static String lastMode="";
    static KeyBinding binding(){return Minecraft.getMinecraft().gameSettings.keyBindSprint;}
    static boolean active(){return armed;}
    static void tick(Minecraft mc,ClientPreferences prefs){
        boolean down=binding().isKeyDown();String mode=prefs.string("sprintMode");
        if(world!=mc.theWorld){world=mc.theWorld;latched=prefs.flag("sprintDefaultOn");previousDown=down;}
        if(!mode.equals(lastMode)){lastMode=mode;previousDown=down;}
        if(!prefs.enabled("sprint")||mc.thePlayer==null||mc.currentScreen!=null){previousDown=down;armed=false;return;}
        if(mode.equals("toggle")&&down&&!previousDown)latched=!latched;
        previousDown=down;armed=mode.equals("always")||mode.equals("hold")&&down||mode.equals("toggle")&&latched;
        EntityPlayer player=mc.thePlayer;
        boolean allowed=mc.thePlayer.movementInput.moveForward>=.8f&&!player.isSneaking()&&!player.isCollidedHorizontally&&!player.isUsingItem()&&!player.isPotionActive(Potion.blindness)&&(player.getFoodStats().getFoodLevel()>6||player.capabilities.allowFlying);
        player.setSprinting(armed&&allowed);
    }
}
