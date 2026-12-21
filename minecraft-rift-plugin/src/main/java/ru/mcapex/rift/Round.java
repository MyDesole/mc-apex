package ru.mcapex.rift;

/** Pure match rules; durations are seconds, independent of server objects. */
final class Round {
    static final int GOAL=10, HOLD=15, LIMIT=600;
    int seconds, holding=-1, remaining=HOLD, winner=-2;
    boolean finished(){return winner!=-2;}
    void tick(int red,int blue){
        if(finished())return;
        seconds++;
        if(seconds>=LIMIT){winner=red==blue?-1:red>blue?0:1;return;}
        int leader=red>=GOAL&&red>blue?0:blue>=GOAL&&blue>red?1:-1;
        if(leader!=holding){holding=leader;remaining=HOLD;}
        else if(leader>=0&&--remaining==0){winner=leader;return;}
    }
}
