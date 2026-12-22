package ru.mcapex.tiertests;
public final class MemoryTest {
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 public static void main(String[] args){
  TacticMemory m=new TacticMemory();
  check(m.weight(TacticMemory.Action.ROD,5,0,5)==1,"neutral prior");
  TacticMemory.Trial stale=m.begin(TacticMemory.Action.ROD,5,0,5);
  check(m.outcomes(TacticMemory.Action.ROD,false)==0,"attempt is not failure");
  m.newRound();check(!m.finish(stale,false,1)&&m.pendingCount()==0,"round cancels pending neutrally");
  for(int i=0;i<3;i++){TacticMemory.Trial t=m.begin(TacticMemory.Action.ROD,5,10+i,5);check(m.finish(t,false,10+i),"first finish");check(!m.finish(t,true,10+i),"idempotent finish");}
  check(!m.available(TacticMemory.Action.ROD,5,13),"three failures pause tactic");
  check(m.available(TacticMemory.Action.ROD,2,13)&&m.available(TacticMemory.Action.BOW,5,13),"distance and tool isolation");
  double penalized=m.weight(TacticMemory.Action.ROD,5,13,5);check(penalized<.8,"failure changes preference");
  check(m.approach(5,13,5)<0,"failed range prompts closer approach");
  check(m.available(TacticMemory.Action.ROD,5,73),"bounded pause allows retry");
  check(m.weight(TacticMemory.Action.ROD,5,4000,5)>penalized+.15,"old evidence decays");
  TacticMemory.Trial hit=m.begin(TacticMemory.Action.ROD,5,4001,5);m.finish(hit,true,4002);
  check(m.available(TacticMemory.Action.ROD,5,4002),"success clears failed streak");
  m.newRound();check(m.outcomes(TacticMemory.Action.ROD,false)==3&&m.outcomes(TacticMemory.Action.ROD,true)==1,"same opponent learning survives round");
  TacticMemory next=new TacticMemory();check(next.weight(TacticMemory.Action.ROD,5,0,5)==1,"new opponent starts neutral");
  for(int i=0;i<40;i++)next.begin(TacticMemory.Action.BOW,10,0,5);
  check(next.pendingCount()==32,"bounded pending observations");next.expire(5);next.expire(6);
  check(next.pendingCount()==0&&next.outcomes(TacticMemory.Action.BOW,false)==32,"expiry resolves only once");
  TacticMemory successes=new TacticMemory();for(int i=0;i<5;i++)successes.finish(successes.begin(TacticMemory.Action.WEB,2,i,5),true,i);
  check(successes.weight(TacticMemory.Action.WEB,2,5,5)>1&&successes.weight(TacticMemory.Action.WEB,2,5,5)<=1.3,"success rewards bounded");
  TacticMemory decay=new TacticMemory();for(int i=0;i<2;i++)decay.finish(decay.begin(TacticMemory.Action.LAVA,2,i,1),false,i);
  for(int tick=2;tick<800;tick++)decay.weight(TacticMemory.Action.LAVA,2,tick,5);
  decay.finish(decay.begin(TacticMemory.Action.LAVA,2,800,1),false,800);
  check(decay.available(TacticMemory.Action.LAVA,2,800),"old failure streak decays even when inspected every tick");
  System.out.println("BOT_MEMORY_UNIT_PASS: outcomes, isolation, retry, decay, bounded storage, idempotency and round lifecycle");
 }
}
