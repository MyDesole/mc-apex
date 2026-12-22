package ru.mcapex.rift;
import org.bukkit.*;
import org.bukkit.generator.ChunkGenerator;
import java.util.*;
final class Arena {
    static final String WORLD="apex_rift";
    static final int Y=64;
    static final int[] MATCH_ARENAS = {0, 1, 4, 8, 12, 16, 20, 24};
    final World world;
    final World lobby;
    final SpawnPad[][] pads = new SpawnPad[25][2];
    static final class SpawnPad {
        final int minX,maxX,minZ,maxZ,y;
        SpawnPad(int x1,int x2,int z1,int z2,int y){minX=x1;maxX=x2;minZ=z1;maxZ=z2;this.y=y;}
    }
    Arena(boolean buildMatches,boolean buildWaiting){
        World found=Bukkit.getWorld(WORLD);
        if(found==null)found=new WorldCreator(WORLD).generator(new ChunkGenerator(){
            @Override public byte[][] generateBlockSections(World w,Random random,int x,int z,BiomeGrid biome){return new byte[16][];}
            @Override public Location getFixedSpawnLocation(World w,Random random){return new Location(w,0.5,Y+2,0.5);}
        }).createWorld();
        world=found;
        if(world==null)throw new IllegalStateException("Rift world not created");
        world.setAutoSave(true);world.setPVP(true);world.setDifficulty(Difficulty.PEACEFUL);
        world.setGameRuleValue("naturalRegeneration","false");world.setGameRuleValue("doMobSpawning","false");world.setGameRuleValue("doDaylightCycle","false");
        world.setGameRuleValue("doWeatherCycle","false");world.setGameRuleValue("keepInventory","true");
        world.setStorm(false);world.setTime(18000);
        if(buildMatches)for(int arena=0;arena<2;arena++)build(arena);
        lobby = RiftLobbyWorld.open();
        copyExtraArenas();
        world.setSpawnLocation(0,Y+1,0);
        refreshSpawns();
    }
    private void copyExtraArenas() {
        for (int slot = 2; slot < MATCH_ARENAS.length; slot++) {
            int target = MATCH_ARENAS[slot] * 128;
            int source = (slot % 2) * 128;
            for (int x = -24; x <= 24; x++) for (int z = -30; z <= 30; z++) {
                for (int y = Y - 3; y < Y + 17; y++) {
                    org.bukkit.block.Block from = world.getBlockAt(source + x, y, z);
                    org.bukkit.block.Block to = world.getBlockAt(target + x, y, z);
                    if (from.getTypeId() != to.getTypeId() || from.getData() != to.getData()) {
                        to.setTypeIdAndData(from.getTypeId(), from.getData(), false);
                    }
                }
            }
        }
    }

    void block(int arena,int x,int y,int z,Material type,int data){
        world.getBlockAt(arena*128+x,y,z).setTypeIdAndData(type.getId(),(byte)data,false);
    }
    void box(int a,int x1,int x2,int y1,int y2,int z1,int z2,Material type,int data){
        for(int x=x1;x<=x2;x++)for(int y=y1;y<=y2;y++)for(int z=z1;z<=z2;z++)block(a,x,y,z,type,data);
    }
    private void build(int a){
        // Own symmetric, three-lane arena. Only this plugin's reserved world is touched.
        box(a,-25,25,Y,Y,-31,31,Material.STAINED_CLAY,15);
        box(a,-24,24,Y+1,Y+6,-30,-30,Material.STAINED_CLAY,10);
        box(a,-24,24,Y+1,Y+6,30,30,Material.STAINED_CLAY,10);
        box(a,-24,-24,Y+1,Y+6,-30,30,Material.STAINED_CLAY,10);
        box(a,24,24,Y+1,Y+6,-30,30,Material.STAINED_CLAY,10);
        for(int z=-27;z<=27;z++)for(int x:new int[]{-17,0,17})block(a,x,Y,z,Material.STAINED_CLAY,7);
        for(int sign:new int[]{-1,1}){
            box(a,-8,8,Y,Y,sign*26-2,sign*26+2,Material.STAINED_CLAY,sign<0?14:11);
            for(int side:new int[]{-1,1}){
                box(a,side*7-1,side*7+1,Y+1,Y+2,sign*11-2,sign*11+2,Material.QUARTZ_BLOCK,0);
                box(a,side*16-2,side*16+2,Y+1,Y+2,sign*5-1,sign*5+1,Material.STAINED_CLAY,7);
                box(a,side*6-1,side*6+1,Y+1,Y+2,sign*20-1,sign*20+1,Material.STAINED_CLAY,sign<0?14:11);
                block(a,side*22,Y+3,sign*27,Material.SEA_LANTERN,0);
            }
        }
        for(int x:new int[]{-13,13})for(int z:new int[]{-16,16})grass(a,x,z,1,2);
        for(int x:new int[]{-20,20})grass(a,x,0,1,3);
        box(a,-2,2,Y,Y,-2,2,Material.QUARTZ_BLOCK,0);
        block(a,0,Y,0,Material.BEACON,0);
        for(int x:new int[]{-23,23})for(int z=-27;z<=27;z+=6)block(a,x,Y+1,z,Material.SEA_LANTERN,0);
    }
    private void grass(int a,int cx,int cz,int width,int depth){
        for(int x=cx-width;x<=cx+width;x++)for(int z=cz-depth;z<=cz+depth;z++){
            block(a,x,Y,z,Material.GRASS,0);
            block(a,x,Y+1,z,Material.DOUBLE_PLANT,2);block(a,x,Y+2,z,Material.DOUBLE_PLANT,8);
        }
    }
    void refreshSpawns(){
        for(int a:MATCH_ARENAS)for(int team=0;team<2;team++){
            Set<String> cells=new HashSet<String>();
            for(int x=a*128-22;x<=a*128+22;x++)for(int z=-28;z<=28;z++){
                org.bukkit.block.Block b=world.getBlockAt(x,Y,z);
                if(b.getType()==Material.STAINED_CLAY&&b.getData()==(team==0?14:11))cells.add(x+":"+z);
            }
            List<int[]> best=new ArrayList<int[]>();
            while(!cells.isEmpty()){
                String seed=cells.iterator().next();cells.remove(seed);
                String[] parts=seed.split(":");List<int[]> group=new ArrayList<int[]>();group.add(new int[]{Integer.parseInt(parts[0]),Integer.parseInt(parts[1])});
                for(int n=0;n<group.size();n++){
                    int[] pos=group.get(n);
                    for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}){int x=pos[0]+d[0],z=pos[1]+d[1];if(cells.remove(x+":"+z))group.add(new int[]{x,z});}
                }
                if(group.size()>best.size())best=group;
            }
            if(best.size()>=3){
                int x1=Integer.MAX_VALUE,x2=Integer.MIN_VALUE,z1=Integer.MAX_VALUE,z2=Integer.MIN_VALUE;
                for(int[] pos:best){x1=Math.min(x1,pos[0]);x2=Math.max(x2,pos[0]);z1=Math.min(z1,pos[1]);z2=Math.max(z2,pos[1]);}
                pads[a][team]=new SpawnPad(x1,x2,z1,z2,Y);
            }else pads[a][team]=new SpawnPad(a*128-4,a*128+4,team==0?-27:24,team==0?-24:27,Y);
        }
    }
    SpawnPad pad(int a,int team){return pads[a][team];}
    Location spawn(int a,int team,int index){
        if (a == 2) {
            // The winter lobby's entrance is on a bottom quartz slab.
            return new Location(lobby, 106.5, 61.5, 72.5, 0, 4.1f);
        }
        SpawnPad p=pad(a,team);
        int width = p.maxX - p.minX + 1, depth = p.maxZ - p.minZ + 1;
        double x = p.minX + 0.5 + (width >= 4 ? index * (width - 1) / 3.0 : index % width);
        double z = width >= 4 ? (p.minZ + p.maxZ + 1) / 2.0 : p.minZ + 0.5 + Math.min(depth - 1, index / width);
        float yaw=(float)Math.toDegrees(Math.atan2(-(a*128+0.5-x),0.5-z));
        return new Location(world,x,p.y+1.1,z,yaw,0);
    }
    Location center(int a){return new Location(world,a*128+0.5,Y+1.6,0.5);}
    boolean inside(int a, Location l) {
        if (a == 2) {
            return l.getWorld() == lobby && l.getX() >= 82 && l.getX() < 138
                    && l.getZ() >= 58 && l.getZ() < 122
                    && l.getY() >= 51 && l.getY() < 84;
        }
        return l.getWorld() == world && Math.abs(l.getX() - a * 128) < 23.3 && Math.abs(l.getZ()) < 29.3
                && l.getY() >= Y && l.getY() < Y + 10;
    }
}
