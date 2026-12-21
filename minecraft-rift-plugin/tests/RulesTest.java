package ru.mcapex.rift;
public final class RulesTest {
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 public static void main(String[] args){
  Round r=new Round();r.tick(9,0);check(r.holding==-1,"under goal");
  r.tick(10,0);check(r.holding==0&&r.remaining==15,"start hold");
  for(int i=0;i<14;i++)r.tick(10,0);check(!r.finished(),"not early");
  r.tick(10,0);check(r.winner==0,"hold wins");
  r=new Round();r.tick(10,0);r.tick(9,0);check(r.holding==-1&&r.remaining==15,"death resets");
  r.tick(10,0);r.tick(10,10);check(r.holding==-1,"tie resets");
  r.tick(10,11);check(r.holding==1&&r.remaining==15,"new leader fresh timer");
  r=new Round();for(int i=0;i<599;i++)r.tick(4,3);check(!r.finished(),"no early timeout");
  r.tick(4,3);check(r.winner==0,"red wins by crystals at ten minutes even below goal");
  r.tick(0,20);check(r.winner==0,"result immutable");
  r=new Round();r.seconds=599;r.tick(3,4);check(r.winner==1,"blue wins timeout");
  r=new Round();r.seconds=599;r.tick(10,10);check(r.winner==-1,"equal crystals at timeout draw");
  r=new Round();r.seconds=598;r.tick(12,11);check(!r.finished(),"hold does not bypass timeout");
  r.tick(12,11);check(r.winner==0,"timeout resolves a running hold");
  System.out.println("RIFT_RULES_PASS");
 }
}
