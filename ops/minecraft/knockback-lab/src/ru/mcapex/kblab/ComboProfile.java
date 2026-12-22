package ru.mcapex.kblab;
import com.windpvp.windspigot.knockback.*;import com.windpvp.windspigot.config.WindSpigotConfig;
public final class ComboProfile {
 public static final String NAME="apex_combo_verified";
 public static CraftKnockbackProfile install(){
  if(WindSpigotConfig.asyncKnockback)throw new IllegalStateException("Async KB must be disabled before applying this profile");
  if(KnockbackConfig.getKbProfileByName(NAME)!=null)throw new IllegalStateException("Profile already exists; refusing to overwrite");
  CraftKnockbackProfile p=new CraftKnockbackProfile(NAME);
  p.setStopSprint(true);p.setFrictionHorizontal(2);p.setFrictionVertical(2);p.setHorizontal(.4);p.setVertical(.34);p.setVerticalMin(0);p.setVerticalMax(.38);
  p.setExtraHorizontal(.36);p.setExtraVertical(0);p.setWTapExtraHorizontal(.36);p.setWTapExtraVertical(0);p.setAddHorizontal(0);p.setAddVertical(0);
  p.setRodHorizontal(.4);p.setRodVertical(.4);p.setArrowHorizontal(.4);p.setArrowVertical(.4);p.setPearlHorizontal(.4);p.setPearlVertical(.4);p.setSnowballHorizontal(.4);p.setSnowballVertical(.4);p.setEggHorizontal(.4);p.setEggVertical(.4);
  KnockbackConfig.getKbProfiles().add(p);p.save(true);KnockbackConfig.set("knockback.current",NAME);KnockbackConfig.save();KnockbackConfig.setCurrentKb(p);return p;
 }
}
