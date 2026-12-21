package ru.mcapex.mod.core;
import java.util.*;
public final class CombatSession {
 private final Set<String> seen=new LinkedHashSet<String>();public int combo,best,target=-1;public double reach=-1;public long lastHit,lastMelee;public boolean estimated;
 public boolean confirm(String id,int entity,boolean melee,double distance,long now,boolean estimate,int timeout){if(id==null||id.isEmpty()||!seen.add(id))return false;while(seen.size()>128)seen.remove(seen.iterator().next());lastHit=now;if(melee){if(now-lastMelee>timeout||target!=entity)combo=0;target=entity;lastMelee=now;combo++;best=Math.max(best,combo);if(Double.isFinite(distance)&&distance>=0&&distance<=20)reach=distance;estimated=estimate;}return true;}
 public void hurt(){combo=0;}public void tick(long now,int timeout){if(now-lastMelee>timeout)combo=0;}public void reset(){seen.clear();combo=best=0;target=-1;reach=-1;lastHit=lastMelee=0;estimated=false;}
}
