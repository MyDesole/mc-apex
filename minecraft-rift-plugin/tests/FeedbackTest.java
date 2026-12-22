package ru.mcapex.rift;
public final class FeedbackTest {
 static void check(boolean value,String name){if(!value)throw new AssertionError(name);}
 public static void main(String[] args){
  check(BattleFeedback.hearts(3).equals("1.5"),"actual HP converted to hearts");
  check(BattleFeedback.hearts(20).equals("10"),"integer heart counts");
  String full=BattleFeedback.healthText(30,30);
  check(full.contains("15§7/15"),"class health maximum");
  String low=BattleFeedback.healthText(3,30);
  check(low.contains("1.5§7/15"),"real heart count");
  check(full.equals("§f15§7/15 §c❤")&&!full.contains("■"),"hearts only without bar");
  check(MatchBar.title(0).contains("10:00"),"boss bar starts at ten minutes");
  check(MatchBar.title(541).contains("00:59"),"boss bar final minute countdown");
  check(MatchBar.title(600).contains("00:00"),"boss bar reaches zero");
  System.out.println("RIFT_FEEDBACK_FORMAT_PASS");
 }
}
