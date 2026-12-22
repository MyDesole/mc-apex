package ru.mcapex.tiertests;

import com.mojang.authlib.properties.Property;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;

final class BwReplayFile {
    static final int STEP = 4;
    static final int MAX_FRAMES = 13500;
    static final int MAX_ACTORS = 32;
    static final int MAX_EDITS = 60000;
    static final int KEEP = 40;
    private static final int MAGIC_V1 = 0x41504257;
    private static final int MAGIC_V2 = 0x41504258;
    private static final int MAGIC = 0x41504259;
    static final int MAX_TNT = 60000;
    private static final String WORLD_FILE = "(?:level\\.dat|region/r\\.-?[0-9]+\\.-?[0-9]+\\.mca)";

    static final class Actor {
        final UUID id;
        final String name;
        final List<Property> textures;
        Actor(UUID id, String name, List<Property> textures) {
            this.id = id;
            this.name = name;
            this.textures = textures;
        }
    }

    static final class Pose {
        final float x, y, z, yaw, pitch;
        final int flags;
        final short[] gear;
        Pose(float x, float y, float z, float yaw, float pitch, int flags, short[] gear) {
            this.x=x; this.y=y; this.z=z; this.yaw=yaw; this.pitch=pitch; this.flags=flags; this.gear=gear;
        }
    }

    static final class Edit {
        final int frame, x, y, z, state;
        Edit(int frame, int x, int y, int z, int state) {
            this.frame=frame; this.x=x; this.y=y; this.z=z; this.state=state;
        }
    }

    static final class Tnt {
        final int frame, id;
        final float x, y, z;

        Tnt(int frame, int id, float x, float y, float z) {
            this.frame=frame; this.id=id; this.x=x; this.y=y; this.z=z;
        }
    }

    static final class WarRound {
        final int id, round;
        final String red, blue;

        WarRound(int id, int round, String red, String blue) {
            this.id=id; this.round=round; this.red=red; this.blue=blue;
        }

        String title() { return "КВ #" + id + " · " + red + " vs " + blue; }
    }

    final String id, arena;
    final long created;
    String map, winner = "";
    WarRound war;
    final List<Actor> actors = new ArrayList<>();
    final List<Pose[]> frames = new ArrayList<>();
    final List<Edit> edits = new ArrayList<>();
    final List<Tnt> tnt = new ArrayList<>();
    final NavigableMap<Integer,List<String>> scoreboards = new TreeMap<>();
    String seriesScore;
    static final int BLAST = -1;

    BwReplayFile(String id, String arena, long created) {
        this.id=id; this.arena=arena; this.created=created;
    }

    boolean owns(UUID id) {
        for (Actor actor : actors) if (actor.id.equals(id)) return true;
        return false;
    }

    void save(Path folder, Path template) throws IOException {
        Files.createDirectories(folder);
        Files.createDirectories(folder.resolve("maps"));
        byte[] zip = readFile(template, 32 * 1024 * 1024);
        map = hash(zip);
        Path snapshot = folder.resolve("maps").resolve(map + ".zip");
        if (!Files.isRegularFile(snapshot)) {
            Path temp = Files.createTempFile(snapshot.getParent(), "map-", ".part");
            try {
                Files.write(temp, zip);
                Files.move(temp, snapshot, StandardCopyOption.ATOMIC_MOVE);
            } finally { Files.deleteIfExists(temp); }
        }
        Path temp = Files.createTempFile(folder, "replay-", ".part");
        try {
            try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(temp)))) {
                out.writeInt(MAGIC); out.writeUTF(arena); out.writeLong(created); out.writeUTF(map); out.writeUTF(winner);
                out.writeBoolean(war!=null);
                if (war!=null) {
                    out.writeInt(war.id); out.writeInt(war.round);
                    out.writeUTF(war.red); out.writeUTF(war.blue);
                }
                out.writeInt(actors.size());
                for (Actor actor : actors) {
                    out.writeLong(actor.id.getMostSignificantBits()); out.writeLong(actor.id.getLeastSignificantBits());
                    out.writeUTF(actor.name); out.writeInt(actor.textures.size());
                    for (Property prop : actor.textures) {
                        out.writeUTF(prop.getValue()); out.writeUTF(prop.hasSignature() ? prop.getSignature() : "");
                    }
                }
                out.writeInt(frames.size());
                for (Pose[] frame : frames) {
                    out.writeInt(frame.length);
                    for (Pose pose : frame) {
                        out.writeBoolean(pose!=null);
                        if (pose==null) continue;
                        out.writeFloat(pose.x); out.writeFloat(pose.y); out.writeFloat(pose.z);
                        out.writeFloat(pose.yaw); out.writeFloat(pose.pitch); out.writeByte(pose.flags);
                        for (short gear : pose.gear) out.writeShort(gear);
                    }
                }
                out.writeInt(edits.size());
                for (Edit edit : edits) {
                    out.writeInt(edit.frame); out.writeInt(edit.x); out.writeInt(edit.y);
                    out.writeInt(edit.z); out.writeInt(edit.state);
                }
                out.writeInt(tnt.size());
                for (Tnt entity:tnt) {
                    out.writeInt(entity.frame); out.writeInt(entity.id);
                    out.writeFloat(entity.x); out.writeFloat(entity.y); out.writeFloat(entity.z);
                }
                out.writeInt(scoreboards.size());
                for (Map.Entry<Integer,List<String>> board:scoreboards.entrySet()) {
                    out.writeInt(board.getKey()); out.writeInt(board.getValue().size());
                    for (String line:board.getValue()) out.writeUTF(line);
                }
            }
            Files.move(temp, folder.resolve(id+".bwr"), StandardCopyOption.ATOMIC_MOVE);
        } finally { Files.deleteIfExists(temp); }
    }

    static BwReplayFile read(Path file, boolean frames) throws IOException {
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(Files.newInputStream(file)))) {
            int version=in.readInt();
            if (version!=MAGIC && version!=MAGIC_V2 && version!=MAGIC_V1) throw new IOException("Invalid replay format");
            String name=file.getFileName().toString();
            BwReplayFile record=new BwReplayFile(name.substring(0,name.length()-4),in.readUTF(),in.readLong());
            record.map=in.readUTF(); record.winner=in.readUTF();
            if (version!=MAGIC_V1 && in.readBoolean()) {
                int warId=in.readInt(), round=in.readInt();
                String red=in.readUTF(), blue=in.readUTF();
                if (warId<=0 || round<=0 || round>100 || red.length()>64 || blue.length()>64) throw new IOException("Invalid clan war replay metadata");
                record.war=new WarRound(warId,round,red,blue);
            }
            if (!record.map.matches("[a-f0-9]{64}")) throw new IOException("Invalid replay map identifier");
            int actors=count(in,MAX_ACTORS);
            for (int i=0;i<actors;i++) {
                UUID id=new UUID(in.readLong(),in.readLong());
                String nick=in.readUTF();
                List<Property> textures=new ArrayList<>();
                int entries=count(in,4);
                for (int j=0;j<entries;j++) {
                    String value=in.readUTF(), signature=in.readUTF();
                    textures.add(new Property("textures",value,signature.isEmpty()?null:signature));
                }
                record.actors.add(new Actor(id,nick,textures));
            }
            int size=count(in,MAX_FRAMES);
            if (!frames) {
                record.frameCount=size;
                return record;
            }
            for (int i=0;i<size;i++) {
                Pose[] frame=new Pose[count(in,actors)];
                for (int j=0;j<frame.length;j++) {
                    if (!in.readBoolean()) continue;
                    float x=in.readFloat(),y=in.readFloat(),z=in.readFloat(),yaw=in.readFloat(),pitch=in.readFloat();
                    int flags=in.readUnsignedByte();
                    short[] gear=new short[5];
                    for (int k=0;k<gear.length;k++) gear[k]=in.readShort();
                    frame[j]=new Pose(x,y,z,yaw,pitch,flags,gear);
                }
                record.frames.add(frame);
            }
            int edits=count(in,MAX_EDITS);
            for (int i=0;i<edits;i++) {
                int frame=in.readInt(), x=in.readInt(), y=in.readInt(), z=in.readInt(), data=in.readInt();
                if (y<0 || y>255 || frame<0 || frame>size || data<0 || data>65535
                        || i>0 && frame<record.edits.get(i-1).frame) throw new IOException("Invalid block replay data");
                record.edits.add(new Edit(frame,x,y,z,data));
            }
            if (version==MAGIC) {
                int samples=count(in,MAX_TNT);
                for (int i=0;i<samples;i++) {
                    int frame=in.readInt(), id=in.readInt();
                    float x=in.readFloat(), y=in.readFloat(), z=in.readFloat();
                    if (frame<0 || frame>=size || id<BLAST || !Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) {
                        throw new IOException("Invalid replay TNT sample");
                    }
                    record.tnt.add(new Tnt(frame,id,x,y,z));
                }
                int boards=count(in,MAX_FRAMES);
                for (int i=0;i<boards;i++) {
                    int frame=in.readInt();
                    if (frame<0 || frame>=size) throw new IOException("Invalid scoreboard frame");
                    List<String> rows=new ArrayList<>();
                    int lines=count(in,12);
                    for (int row=0;row<lines;row++) {
                        String line=in.readUTF();
                        if (line.length()>64) throw new IOException("Invalid scoreboard line");
                        rows.add(line);
                    }
                    record.scoreboards.put(frame,rows);
                }
            }
            return record;
        }
    }

    private int frameCount;
    int duration() { return Math.max(frameCount,frames.size()) * STEP / 20; }

    private static int count(DataInputStream in, int max) throws IOException {
        int n=in.readInt();
        if (n<0 || n>max) throw new IOException("Invalid replay count");
        return n;
    }

    static List<Path> recent(Path folder) throws IOException {
        List<Path> files=new ArrayList<>();
        if (!Files.isDirectory(folder)) return files;
        try (DirectoryStream<Path> stream=Files.newDirectoryStream(folder,"*.bwr")) {
            for (Path file : stream) if (file.getFileName().toString().matches("[0-9]+-[a-f0-9]{8}\\.bwr")) files.add(file);
        }
        files.sort(Comparator.comparing((Path file)->file.getFileName().toString()).reversed());
        return files;
    }

    static void prune(Path folder) throws IOException {
        List<Path> files=recent(folder);
        for (int i=KEEP;i<files.size();i++) Files.deleteIfExists(files.get(i));
        Set<String> maps=new HashSet<>();
        for (int i=0;i<Math.min(KEEP,files.size());i++) {
            try { maps.add(read(files.get(i),false).map+".zip"); }
            catch (IOException badReplay) { return; }
        }
        try (DirectoryStream<Path> stream=Files.newDirectoryStream(folder.resolve("maps"),"*.zip")) {
            for (Path p : stream) {
                String name=p.getFileName().toString();
                if (name.matches("[a-f0-9]{64}\\.zip") && !maps.contains(name)) Files.deleteIfExists(p);
            }
        }
    }

    static void unpack(Path archive, Path world) throws IOException {
        Files.createDirectory(world);
        Files.createFile(world.resolve(".apex-replay-world"));
        long bytes=0;
        int regions=0;
        boolean level=false;
        try (ZipInputStream zip=new ZipInputStream(Files.newInputStream(archive))) {
            for (ZipEntry entry; (entry=zip.getNextEntry())!=null;) {
                if (entry.isDirectory() || !entry.getName().matches(WORLD_FILE)) continue;
                Path target=world.resolve(entry.getName());
                Files.createDirectories(target.getParent());
                byte[] buffer=new byte[8192];
                try (OutputStream out=Files.newOutputStream(target,StandardOpenOption.CREATE_NEW)) {
                    for (int n; (n=zip.read(buffer))!=-1;) {
                        bytes+=n;
                        if (bytes>192L*1024*1024) throw new IOException("Replay world exceeds map limit");
                        out.write(buffer,0,n);
                    }
                }
                if (entry.getName().equals("level.dat")) level=true; else regions++;
            }
        }
        if (!level || regions==0) throw new IOException("Replay world template is incomplete");
    }

    static void deleteWorld(Path world) throws IOException {
        if (!world.getFileName().toString().matches("apex_bw_replay_[a-f0-9]{32}")
                || !Files.isRegularFile(world.resolve(".apex-replay-world"))) return;
        try (java.util.stream.Stream<Path> files=Files.walk(world)) {
            for (Path file : (Iterable<Path>)files.sorted(Comparator.reverseOrder())::iterator) Files.deleteIfExists(file);
        }
    }

    private static byte[] readFile(Path file, int maximum) throws IOException {
        if (Files.size(file)>maximum) throw new IOException("Map archive exceeds size limit");
        return Files.readAllBytes(file);
    }

    private static String hash(byte[] bytes) {
        try {
            StringBuilder out=new StringBuilder(64);
            for (byte b : MessageDigest.getInstance("SHA-256").digest(bytes)) out.append(String.format(Locale.ROOT,"%02x",b&255));
            return out.toString();
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
