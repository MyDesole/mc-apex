package ru.mcapex.rift;

/** Shared damage and passive regeneration settings. Health is measured in HP, time in ticks. */
final class Balance {
    static final double BRUTE_ATTACK=4,BRUTE_DASH=3,BRUTE_ULT=5;
    static final double TNT_ATTACK=7,TNT_SKILL=10,TNT_ULT=9;
    static final int REGEN_DELAY=120,REGEN_INTERVAL=40;
    static double passive(double health,double maximum,int now,int lastHurt,int lastRegen){
        if(now-lastHurt<REGEN_DELAY||now-lastRegen<REGEN_INTERVAL||health>=maximum)return 0;
        return Math.min(1,maximum-health);
    }
    static double passive(double health,double maximum,int now,int lastHurt,int lastRegen,boolean bush){
        if(!bush)return passive(health,maximum,now,lastHurt,lastRegen);
        if(now-lastHurt<60||now-lastRegen<REGEN_INTERVAL||health>=maximum)return 0;
        return Math.min(2,maximum-health);
    }
    static int crystalInterval(int players,int seconds){
        int normal=seconds>=150?60:120;
        return players==2?normal*2:normal;
    }
    private Balance(){}
}
