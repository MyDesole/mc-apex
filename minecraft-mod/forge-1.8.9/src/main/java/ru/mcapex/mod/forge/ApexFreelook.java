package ru.mcapex.mod.forge;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.util.MathHelper;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import org.lwjgl.input.Keyboard;

public final class ApexFreelook {
    private static final KeyBinding KEY=new KeyBinding("Свободная камера APEX (удерживать)",Keyboard.KEY_LMENU,"APEX");
    private static Entity player;
    private static boolean active;
    private static int previousView;
    private static float yaw,pitch;
    static KeyBinding binding(){return KEY;}
    static void register(){ClientRegistry.registerKeyBinding(KEY);}
    static void tick(){
        Minecraft mc=Minecraft.getMinecraft();
        boolean held=mc.thePlayer!=null&&mc.currentScreen==null&&mc.inGameHasFocus&&KEY.isKeyDown()&&ApexHud.instance.preferences.enabled("freelook");
        if(active&&(!held||player!=mc.thePlayer)){mc.gameSettings.thirdPersonView=previousView;active=false;player=null;}
        if(held&&!active){player=mc.thePlayer;yaw=player.rotationYaw;pitch=player.rotationPitch;previousView=mc.gameSettings.thirdPersonView;mc.gameSettings.thirdPersonView=1;active=true;}
    }
    public static void turn(Entity entity,float horizontal,float vertical){
        tick();
        if(active&&entity==player){yaw+=horizontal*.15f;pitch=MathHelper.clamp_float(pitch-vertical*.15f,-90,90);}
        else entity.setAngles(horizontal,vertical);
    }
    public static float yaw(Entity entity){return active&&entity==player?yaw:entity.rotationYaw;}
    public static float previousYaw(Entity entity){return active&&entity==player?yaw:entity.prevRotationYaw;}
    public static float pitch(Entity entity){return active&&entity==player?pitch:entity.rotationPitch;}
    public static float previousPitch(Entity entity){return active&&entity==player?pitch:entity.prevRotationPitch;}
}
