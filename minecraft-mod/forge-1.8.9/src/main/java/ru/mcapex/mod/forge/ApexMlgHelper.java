package ru.mcapex.mod.forge;
import net.minecraft.client.Minecraft;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.potion.Potion;
import net.minecraft.util.*;
import java.util.*;
import ru.mcapex.mod.core.MlgPhysics;
final class ApexMlgHelper {
 static List<String> lines(boolean preview){Minecraft mc=Minecraft.getMinecraft();ClientPreferences p=ApexHud.instance.preferences;if(mc.thePlayer==null||mc.theWorld==null)return Arrays.asList(ApexI18n.tr("MLG: Сойти / Прыгнуть / Оба"),ApexI18n.tr("Цель: Y64"));double start=mc.thePlayer.posY,target=p.option("mlgTargetY");boolean automatic=false;
  if(p.flag("mlgAutoTarget")&&mc.thePlayer.rotationPitch>25){Vec3 eye=mc.thePlayer.getPositionEyes(1),look=mc.thePlayer.getLook(1);MovingObjectPosition hit=mc.theWorld.rayTraceBlocks(eye,eye.addVector(look.xCoord*128,look.yCoord*128,look.zCoord*128),false,true,false);if(hit!=null&&hit.typeOfHit==MovingObjectPosition.MovingObjectType.BLOCK){net.minecraft.block.Block block=mc.theWorld.getBlockState(hit.getBlockPos()).getBlock();double y=hit.getBlockPos().getY()+(block==Blocks.web||block==Blocks.ladder?0:1);if(y<start-.5){target=y;automatic=true;}}}
  double height=start-target;String aim=ApexI18n.tr("Цель: Y")+(int)target+(automatic?ApexI18n.tr(" · по прицелу"):ApexI18n.tr(" · вручную"));if(mc.thePlayer.getHeldItem()!=null&&mc.thePlayer.getHeldItem().getItem()==Item.getItemFromBlock(Blocks.slime_block))return Arrays.asList(mc.thePlayer.isSneaking()?ApexI18n.tr("§eСлайм: отпусти Shift"):ApexI18n.tr("§dСлайм: не зажимай Shift"),aim);
  if(height<=0)return Arrays.asList(ApexI18n.tr("MLG: цель должна быть ниже"),aim);
  if(!mc.thePlayer.onGround)return Arrays.asList(String.format(Locale.ROOT,ApexI18n.tr("MLG: падение · %.1f бл."),height),aim);
  double jump=.42;if(mc.thePlayer.isPotionActive(Potion.jump))jump+=.1*(mc.thePlayer.getActivePotionEffect(Potion.jump).getAmplifier()+1);
  return Arrays.asList("MLG: "+MlgPhysics.choice(height,jump),aim,String.format(Locale.ROOT,ApexI18n.tr("Паутина / лестница · %.1f бл."),height));
 }
}
