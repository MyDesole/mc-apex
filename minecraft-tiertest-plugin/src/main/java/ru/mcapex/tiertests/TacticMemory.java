package ru.mcapex.tiertests;
import java.util.*;

/** Bounded, per-opponent evidence. Distance buckets prevent a failed far shot poisoning close-range use. */
final class TacticMemory {
    enum Action { ROD, BOW, WEB, LAVA, COVER }
    static final class Trial {
        final long id;final Action action;final int band,start,until;
        Trial(long id,Action action,int band,int start,int until){this.id=id;this.action=action;this.band=band;this.start=start;this.until=until;}
    }
    static final class Score {
        double wins,losses;int success,failure,streak,last,lastOutcome,retry;
        void age(int tick){if(tick>last){double decay=Math.pow(.5,(tick-last)/600.0);wins*=decay;losses*=decay;if(tick-lastOutcome>600)streak=0;last=tick;}}
    }
    private final Score[][] scores=new Score[Action.values().length][3];
    private final LinkedHashMap<Long,Trial> pending=new LinkedHashMap<Long,Trial>();private long serial;
    TacticMemory(){for(int i=0;i<scores.length;i++)for(int j=0;j<3;j++)scores[i][j]=new Score();}
    private int band(double distance){return distance<3.5?0:distance<7.5?1:2;}
    private Score score(Action action,int band,int tick){Score s=scores[action.ordinal()][band];s.age(tick);return s;}
    Trial begin(Action action,double distance,int tick,int duration){
        if(pending.size()>=32)pending.remove(pending.keySet().iterator().next());
        Trial trial=new Trial(++serial,action,band(distance),tick,tick+Math.max(1,duration));pending.put(trial.id,trial);return trial;
    }
    boolean pending(Trial trial){return trial!=null&&pending.get(trial.id)==trial;}
    boolean finish(Trial trial,boolean success,int tick){
        if(!pending(trial))return false;pending.remove(trial.id);Score s=score(trial.action,trial.band,tick);
        s.lastOutcome=tick;
        if(success){s.wins++;s.success++;s.streak=0;s.retry=0;}
        else{s.losses++;s.failure++;if(++s.streak>=3)s.retry=Math.max(s.retry,tick+60);}
        return true;
    }
    void expire(int tick){for(Trial trial:new ArrayList<Trial>(pending.values()))if(tick>=trial.until)finish(trial,false,tick);}
    void cancel(Trial trial){if(pending(trial))pending.remove(trial.id);}
    void newRound(){pending.clear();}
    boolean available(Action action,double distance,int tick){return tick>=score(action,band(distance),tick).retry;}
    double weight(Action action,double distance,int tick,int tier){
        Score s=score(action,band(distance),tick);double confidence=Math.min(1,(s.wins+s.losses)/4),skill=.3+.14*Math.max(1,Math.min(5,tier));
        double estimate=(s.wins+2)/(s.wins+s.losses+4)*2;
        return Math.max(.45,Math.min(1.3,1+(estimate-1)*confidence*skill));
    }
    double approach(double distance,int tick,int tier){return Math.min(weight(Action.ROD,distance,tick,tier),weight(Action.BOW,distance,tick,tier))<.75?-.2:0;}
    int outcomes(Action action,boolean successes){int n=0;for(Score s:scores[action.ordinal()])n+=successes?s.success:s.failure;return n;}
    int pendingCount(){return pending.size();}
    String report(){StringBuilder out=new StringBuilder();for(Action a:Action.values()){int ok=outcomes(a,true),bad=outcomes(a,false);if(ok+bad>0){if(out.length()>0)out.append(" · ");out.append(new String[]{"Удочка","Лук","Паутина","Лава","Укрытие"}[a.ordinal()]).append(' ').append(ok).append('/').append(ok+bad);}}return out.length()==0?"нет завершённых попыток":out.toString();}
}
