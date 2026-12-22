package ru.mcapex.tiertests;
import java.util.Random;
public final class MovementTest {
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 public static void main(String[] args){
  Random r=new Random(42);HumanMovement.Keyboard k=new HumanMovement.Keyboard();
  HumanMovement.Keys key=k.resolve(0,1,0,true,true,r);check(key.forward==1&&key.sprint&&Math.abs(key.x)<1e-8&&key.z>0,"forward input follows view");
  key=k.resolve(0,1,180,true,true,r);check(key.forward==-1&&!key.sprint&&key.z>0,"moving toward target while facing away is backward walking, never sprint");
  key=k.resolve(1,0,0,true,true,r);check(key.forward==0&&!key.sprint&&key.x>0,"sideways movement cannot sprint");
  k.reset();k.resolve(0,1,0,true,true,r);key=k.resolve(0,1,30,true,false,r);check(key.forward==1&&key.x<-.1,"held key rotates with camera instead of sliding toward arbitrary world direction");
  key=k.resolve(0,0,30,true,false,r);check(key.x==0&&key.z==0&&!key.sprint,"releasing movement stops input immediately");
  for(int yaw=-180;yaw<180;yaw+=7)for(int wish=0;wish<360;wish+=13){key=k.resolve(Math.sin(Math.toRadians(wish)),Math.cos(Math.toRadians(wish)),yaw,true,true,r);check(!key.sprint||key.forward==1,"sprint always requires W");check(key.forward>=-1&&key.forward<=1&&key.strafe>=-1&&key.strafe<=1,"only real keyboard states");}
  HumanMovement.Recovery recovery=new HumanMovement.Recovery();recovery.hit(100,5,1,1,r);check(!recovery.active(105),"one hit does not trigger scripted panic");
  recovery.hit(110,5,2,-1,r);check(!recovery.active(110)&&recovery.active(115)&&recovery.side()==-1,"combo response has reaction delay and stable side");
  recovery.hit(116,5,3,1,r);check(recovery.side()==-1,"next hit does not randomize active escape");check(!recovery.active(140),"escape is bounded");recovery.reset();check(!recovery.active(115),"round reset clears recovery");
  check(!HumanMovement.safeHeal(4,false,5)&&HumanMovement.safeHeal(6.5,false,5),"retreat before normal healing");check(HumanMovement.safeHeal(3.6,true,5),"trapped opponent provides a genuine healing window");
  check(HumanMovement.followRod(4,14,false,3),"nearby hook hit creates sword opening");check(!HumanMovement.followRod(7,14,false,3)&&!HumanMovement.followRod(4,6,false,3)&&!HumanMovement.followRod(4,14,true,3),"do not chase beyond range or sacrifice needed healing");
  check(HumanMovement.sprint(3.3,.7,false,false,true),"keep sprint pressure inside engagement range");
  check(HumanMovement.recoveryForward(20,0)>0&&HumanMovement.recoveryForward(6,0)<0,"healthy counter-strafe keeps advancing, low health may disengage");
  check(HumanMovement.spacing(2.4,.15,3,false),"S tap creates space in established combo");check(!HumanMovement.spacing(4,.15,3,false)&&!HumanMovement.spacing(2.4,.15,0,false)&&!HumanMovement.spacing(2.4,.15,3,true),"do not S tap away from distant opponent, during opening or while taking hits");
  System.out.println("BOT_MOVEMENT_UNIT_PASS keyboard states, camera-relative motion, sprint rules, combo reaction and healing distance");
 }
}
