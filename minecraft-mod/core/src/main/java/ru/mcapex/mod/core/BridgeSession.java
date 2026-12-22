package ru.mcapex.mod.core;
import java.util.*;
public final class BridgeSession {
 public static final class Run {public final int blocks;public final double seconds,rate,pitch,regularity;Run(int n,double s,double p,double cv){blocks=n;seconds=s;rate=n>1?(n-1)/Math.max(.05,s):0;pitch=p;regularity=cv;}}
 private final Deque<Long> window=new ArrayDeque<Long>();private final List<Run> history=new ArrayList<Run>();private final Set<Long> positions=new HashSet<Long>();private long began,last;private int blocks;private double sumPitch,sumGap,sumGapSquared;public int best;
 public boolean placed(long position,long now,double pitch){tick(now);if(!positions.add(position))return false;if(blocks==0)began=now;else{double gap=(now-last)/1000d;sumGap+=gap;sumGapSquared+=gap*gap;}last=now;blocks++;sumPitch+=pitch;window.addLast(now);while(window.size()>64)window.removeFirst();return true;}
 public void tick(long now){while(!window.isEmpty()&&now-window.peekFirst()>2000)window.removeFirst();if(blocks>0&&now-last>3000)finish();}
 public void finish(){if(blocks>0){int gaps=blocks-1;double mean=gaps>0?sumGap/gaps:0,variance=gaps>0?Math.max(0,sumGapSquared/gaps-mean*mean):0;Run run=new Run(blocks,Math.max(.05,(last-began)/1000d),sumPitch/blocks,mean>0?Math.sqrt(variance)/mean:0);history.add(0,run);if(history.size()>10)history.remove(history.size()-1);best=Math.max(best,blocks);}blocks=0;positions.clear();window.clear();sumPitch=sumGap=sumGapSquared=0;began=last=0;}
 public int blocks(){return blocks;}public double rate(long now){if(blocks<2)return 0;long span=Math.min(2000,Math.max(100,now-began));return Math.max(0,window.size()-(now-began<2000?1:0))*1000d/span;}public List<Run> history(){return Collections.unmodifiableList(history);}public void reset(){finish();history.clear();best=0;}
}
