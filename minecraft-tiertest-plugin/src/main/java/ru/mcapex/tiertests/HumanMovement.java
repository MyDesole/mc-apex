package ru.mcapex.tiertests;
import java.util.Random;

/** Keyboard intent is resolved in the same coordinate system as the visible view direction. */
final class HumanMovement {
    static final class Keys {
        final int forward,strafe;final double x,z;final boolean sprint;
        Keys(int forward,int strafe,double yaw,boolean sprint){
            this.forward=forward;this.strafe=strafe;double a=Math.toRadians(yaw);
            x=-Math.sin(a)*forward-Math.cos(a)*strafe;z=Math.cos(a)*forward-Math.sin(a)*strafe;
            this.sprint=sprint&&forward>0;
        }
    }
    static final class Keyboard {
        private int forward,strafe,hold;
        Keys resolve(double x,double z,double yaw,boolean sprint,boolean urgent,Random random){
            double length=Math.hypot(x,z);
            if(length<.0001){reset();return new Keys(0,0,yaw,false);}
            double a=Math.toRadians(yaw),f=(x*-Math.sin(a)+z*Math.cos(a))/length,s=(x*-Math.cos(a)-z*Math.sin(a))/length;
            int nextF=axis(f,forward),nextS=axis(s,strafe);
            if(nextF==0&&nextS==0){if(Math.abs(f)>Math.abs(s))nextF=f>0?1:-1;else nextS=s>0?1:-1;}
            if(urgent||hold--<=0||forward*nextF<0||strafe*nextS<0){forward=nextF;strafe=nextS;hold=2+random.nextInt(3);}
            return new Keys(forward,strafe,yaw,sprint);
        }
        private int axis(double value,int old){double dead=old==0?.38:.23;return Math.abs(value)<dead?0:value>0?1:-1;}
        void reset(){forward=strafe=hold=0;}
    }
    static final class Recovery {
        private int start,end,next,side=1;
        void hit(int tick,int tier,int hits,int direction,Random random){
            if(hits<2||tick<next)return;
            start=tick+Math.max(3,8-tier)+random.nextInt(2);end=start+7+random.nextInt(4);next=end+16;side=direction>=0?1:-1;
        }
        boolean active(int tick){return start>0&&tick>=start&&tick<end;}
        int side(){return side;}
        double viewOffset(int tick){return active(tick)&&tick-start<4?side*16:0;}
        void reset(){start=end=next=0;side=1;}
    }
    static boolean spacing(double distance,double closing,int comboHits,boolean beingHit){return comboHits>=2&&distance<2.8&&distance>1.3&&closing>.03&&!beingHit;}
    static boolean sprint(double distance,double forward,boolean busy,boolean disengaging,boolean pressure){return !busy&&!disengaging&&(distance>3.1||(forward>.3&&distance>2.65&&pressure));}
    static double recoveryForward(double effectiveHp,double advantage){return effectiveHp<=8||(effectiveHp<13&&advantage<-.45)?-.35:.6;}
    static boolean followRod(double distance,double hp,boolean healing,int tier){return tier>=2&&distance>1.8&&distance<=5.5&&hp>8&&!healing;}
    static boolean safeHeal(double distance,boolean opponentStuck,int tier){
        return distance>=(tier>=3?5.0:4.5)||(opponentStuck&&distance>=3.5);
    }
    private HumanMovement(){}
}
