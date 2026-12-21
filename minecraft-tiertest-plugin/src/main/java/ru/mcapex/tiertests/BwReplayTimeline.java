package ru.mcapex.tiertests;

import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.util.BlockVector;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class BwReplayTimeline {
    private static final int WRITES_PER_TICK=192;
    private final List<BwReplayFile.Edit> edits;
    private final int[] trackAtEdit;
    private final List<Track> tracks=new ArrayList<>();
    private final BitSet dirty=new BitSet();
    private int plannedCursor;

    private static final class Track {
        final BlockVector location;
        final List<BwReplayFile.Edit> history=new ArrayList<>();
        int original=-1;

        Track(BlockVector location) { this.location=location; }

        int stateAt(int frame) {
            int left=0, right=history.size();
            while (left<right) {
                int middle=(left+right)>>>1;
                if (history.get(middle).frame<=frame) left=middle+1;
                else right=middle;
            }
            return left==0 ? original : history.get(left-1).state;
        }
    }

    BwReplayTimeline(List<BwReplayFile.Edit> edits) {
        this.edits=edits;
        trackAtEdit=new int[edits.size()];
        Map<BlockVector,Integer> keys=new HashMap<>();
        for (int i=0;i<edits.size();i++) {
            BwReplayFile.Edit edit=edits.get(i);
            BlockVector location=new BlockVector(edit.x,edit.y,edit.z);
            int index=keys.computeIfAbsent(location,key->{tracks.add(new Track(key));return tracks.size()-1;});
            trackAtEdit[i]=index;
            tracks.get(index).history.add(edit);
        }
    }

    boolean show(World world,int frame) {
        while (plannedCursor>0 && edits.get(plannedCursor-1).frame>frame) dirty.set(trackAtEdit[--plannedCursor]);
        while (plannedCursor<edits.size() && edits.get(plannedCursor).frame<=frame) dirty.set(trackAtEdit[plannedCursor++]);
        int left=WRITES_PER_TICK;
        for (int index=dirty.nextSetBit(0);index>=0 && left>0;index=dirty.nextSetBit(index+1)) {
            Track track=tracks.get(index);
            BlockVector position=track.location;
            Block block=world.getBlockAt(position.getBlockX(),position.getBlockY(),position.getBlockZ());
            int current=block.getTypeId()*16+(block.getData()&15);
            if (track.original<0) track.original=current;
            int target=track.stateAt(frame);
            if (target!=current) block.setTypeIdAndData(target>>>4,(byte)(target&15),false);
            dirty.clear(index);
            left--;
        }
        return dirty.isEmpty();
    }
}
