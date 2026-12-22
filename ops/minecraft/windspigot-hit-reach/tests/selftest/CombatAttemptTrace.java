package net.minecraft.server.v1_8_R3;
public final class CombatAttemptTrace {
 public static void attack(EntityPlayer a,Entity target) {
  if(!(target instanceof EntityLiving)){a.attack(target);return;}
  EntityLiving v=(EntityLiving)target;
  float before=v.getHealth();int ticks=v.noDamageTicks;float last=v.lastDamage;
  int spawnProtection=v instanceof EntityPlayer?((EntityPlayer)v).invulnerableTicks:0;
  a.attack(target);
  System.out.println("ATTEMPT_TRACE attacker="+a.getName()+" target="+v.getName()
   +" spawnProtectionTicks="+spawnProtection+" tick="+MinecraftServer.currentTick+" noDamageTicks="+ticks+" lastDamage="+last
   +" healthBefore="+before+" healthAfter="+v.getHealth()
   +" attackerZ="+a.locZ+" targetServerZ="+v.locZ+" velocityChanged="+v.velocityChanged);
 }
}
