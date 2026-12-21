package ru.mcapex.rift;
import org.bukkit.util.Vector;
public class KnockbackTest {
 static void check(boolean b,String text){if(!b)throw new AssertionError(text);}
 public static void main(String[] args){
  Vector normal=CombatKnockback.velocity(new Vector(),new Vector(0,0,2),0.12,false);
  check(Math.abs(normal.getZ()-.4)<.0001&&Math.abs(normal.getY()-.4)<.0001,"ordinary hit lifts and knocks back normally");
  Vector brute=CombatKnockback.velocity(new Vector(),new Vector(0,0,2),.12,true);
  check(brute.getZ()<normal.getZ()&&brute.getY()<normal.getY(),"brute resists knockback");
  Vector skill=CombatKnockback.velocity(new Vector(),new Vector(0,0,2),1.15,false);
  check(skill.getZ()>normal.getZ(),"knockback skill keeps its stronger push");
  check(Hero.SWORD.attackCd==0&&Hero.ARCHER.attackCd==0,"ordinary weapons do not get click cooldowns");
  check(BattleFeedback.cooldown(13).contains("0.7"),"cooldown displays fractional seconds");
  System.out.println("RIFT_COMBAT_RULES_PASS");
 }
}
