package ru.mcapex.rift;
public final class BalanceTest {
 static void check(boolean value,String name){if(!value)throw new AssertionError(name);}
 public static void main(String[] args){
  check(Balance.passive(10,20,119,0,0)==0,"six seconds out of combat required");
  check(Balance.passive(10,20,120,0,0)==1,"half a heart after six seconds");
  check(Balance.passive(11,20,159,0,120)==0,"no healing before two more seconds");
  check(Balance.passive(11,20,160,0,120)==1,"half a heart every two seconds");
  check(Balance.passive(11,20,200,190,120)==0,"new damage restarts healing delay");
  check(Balance.passive(19.5,20,200,0,0)==0.5,"healing capped at class maximum");
  check(Balance.passive(20,20,200,0,0)==0,"full health does not waste healing ticks");
  check(Balance.passive(10,20,60,0,0,true)==2,"bushes heal a heart after three quiet seconds");
  check(Balance.passive(10,20,59,0,0,true)==0,"bush healing does not bypass recent damage");
  check(Balance.passive(10,20,99,0,60,true)==0,"bush healing respects interval");
  check(Balance.crystalInterval(2,0)==240,"duel crystal interval is twelve seconds");
  check(Balance.crystalInterval(2,150)==120,"late duel interval is six seconds");
  for(int players:new int[]{4,6}){
   check(Balance.crystalInterval(players,0)==120,"team match crystal pacing unchanged");
   check(Balance.crystalInterval(players,150)==60,"late team crystal pacing unchanged");
  }
  System.out.println("RIFT_BALANCE_PASS: delayed, slower and capped passive healing");
 }
}
