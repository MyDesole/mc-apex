package ru.mcapex.tiertests;

import org.bukkit.plugin.java.JavaPlugin;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Запись и хранение повторов боёв с ботами. Кадр на каждый тик:
 * [0..6] игрок: x, y, z, поворот, наклон, флаги (1 - присед, 2 - бег, 4 - взмах), предмет в руке;
 * [7..13] бот: то же самое; [14] здоровье игрока, [15] здоровье бота (с поглощением), [16] номер раунда.
 * Изменения блоков записываем отдельно: {тик, x, y, z, id, data}. Файлы лежат в botreplays/<uuid>/, хранятся последние 10.
 */
final class BotReplay {
    static final int F = 17;
    static final int KEEP = 10;
    static final int MAX_FRAMES = 6000;   // 5 минут

    static final class Rec {
        String nick = "";
        String botNick = "", botSkinUuid = "";
        UUID uuid = new UUID(0, 0);
        int kitOrd, levelOrd, scoreP, scoreB;
        String label = "";
        long started = System.currentTimeMillis();
        final List<float[]> frames = new ArrayList<float[]>();
        final List<int[]> blocks = new ArrayList<int[]>();
        /** Снаряды: {тик, id, тип (0 стрела, 1 поплавок), x, y, z, поворот, наклон, хозяин (0 игрок, 1 бот)}. */
        final List<float[]> projs = new ArrayList<float[]>();
        int synId = -1;

        /** Поплавок бота (картинка из пакетов, настоящей сущности нет): рисуем дугу от бота к цели. */
        void addHook(int startTick, double fx, double fy, double fz, double tx, double ty, double tz, int life) {
            int id = synId--;
            for (int k = 0; k <= life; k++) {
                double t = (double) k / Math.max(1, life);
                projs.add(new float[]{startTick + k, id, 1,
                        (float) (fx + (tx - fx) * t), (float) (fy + (ty - fy) * t + 0.9 * Math.sin(Math.PI * t)), (float) (fz + (tz - fz) * t),
                        0, 0, 1});
            }
        }
        /** Клетки, за которыми следим, и их последнее записанное состояние (id * 16 + data). */
        final Map<String, int[]> watch = new LinkedHashMap<String, int[]>();
        final Map<String, Integer> last = new HashMap<String, Integer>();
    }

    private BotReplay() {
    }

    static File dir(JavaPlugin pl, UUID id) {
        return new File(new File(pl.getDataFolder(), "botreplays"), id.toString());
    }

    static void save(JavaPlugin pl, Rec r) {
        if (r.frames.size() < 60) return;
        File d = dir(pl, r.uuid);
        d.mkdirs();
        File f = new File(d, r.started + ".bin");
        try {
            DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(new FileOutputStream(f))));
            try {
                o.writeInt(2);
                o.writeLong(r.started);
                o.writeUTF(r.nick);
                o.writeLong(r.uuid.getMostSignificantBits());
                o.writeLong(r.uuid.getLeastSignificantBits());
                o.writeInt(r.kitOrd);
                o.writeInt(r.levelOrd);
                o.writeInt(r.scoreP);
                o.writeInt(r.scoreB);
                o.writeUTF(r.label);
                o.writeInt(r.frames.size());
                for (float[] fr : r.frames) {
                    for (int i = 0; i < F; i++) o.writeFloat(fr[i]);
                }
                o.writeInt(r.blocks.size());
                for (int[] b : r.blocks) {
                    for (int i = 0; i < 6; i++) o.writeInt(b[i]);
                }
                // снаряды по возрастанию тика (поплавки бота дописываются вперёд)
                List<float[]> ps = new ArrayList<float[]>(r.projs);
                java.util.Collections.sort(ps, new Comparator<float[]>() {
                    public int compare(float[] a, float[] b) {
                        return Float.compare(a[0], b[0]);
                    }
                });
                o.writeInt(ps.size());
                for (float[] q : ps) {
                    for (int i = 0; i < 9; i++) o.writeFloat(q[i]);
                }
                o.writeInt(0x42534944);
                o.writeUTF(r.botNick);
                o.writeUTF(r.botSkinUuid);
            } finally {
                o.close();
            }
        } catch (IOException ex) {
            pl.getLogger().warning("BotReplay: не удалось сохранить повтор: " + ex);
            return;
        }
        // оставляем последние KEEP
        File[] all = d.listFiles();
        if (all != null && all.length > KEEP) {
            Arrays.sort(all, new Comparator<File>() {
                public int compare(File a, File b) {
                    return a.getName().compareTo(b.getName());
                }
            });
            for (int i = 0; i < all.length - KEEP; i++) all[i].delete();
        }
    }

    private static final int SHARE_KEEP = 150;

    static File shareDir(JavaPlugin pl) {
        return new File(pl.getDataFolder(), "botreplays-shared");
    }

    /** Публикует копию повтора и возвращает короткий код, по которому его откроет кто угодно. */
    static String share(JavaPlugin pl, File src) throws IOException {
        File d = shareDir(pl);
        d.mkdirs();
        String alphabet = "abcdefghjkmnpqrstuvwxyz23456789";
        java.util.Random rnd = new java.util.Random();
        String code;
        File dst;
        do {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 6; i++) sb.append(alphabet.charAt(rnd.nextInt(alphabet.length())));
            code = sb.toString();
            dst = new File(d, code + ".bin");
        } while (dst.exists());
        java.nio.file.Files.copy(src.toPath(), dst.toPath());
        // не копим бесконечно: оставляем последние SHARE_KEEP
        File[] all = d.listFiles();
        if (all != null && all.length > SHARE_KEEP) {
            Arrays.sort(all, new Comparator<File>() {
                public int compare(File a, File b) {
                    return Long.compare(a.lastModified(), b.lastModified());
                }
            });
            for (int i = 0; i < all.length - SHARE_KEEP; i++) all[i].delete();
        }
        return code;
    }

    /** Файл опубликованного повтора по коду или null. */
    static File shared(JavaPlugin pl, String code) {
        if (code == null || !code.toLowerCase().matches("[a-z0-9]{6}")) return null;
        File f = new File(shareDir(pl), code.toLowerCase() + ".bin");
        return f.exists() ? f : null;
    }

    /** Повторы игрока, новые первыми. */
    static List<File> list(JavaPlugin pl, UUID id) {
        File[] all = dir(pl, id).listFiles();
        List<File> res = new ArrayList<File>();
        if (all == null) return res;
        Arrays.sort(all, new Comparator<File>() {
            public int compare(File a, File b) {
                return b.getName().compareTo(a.getName());
            }
        });
        res.addAll(Arrays.asList(all));
        return res;
    }

    static Rec load(File f) throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(new FileInputStream(f))));
        try {
            Rec r = new Rec();
            in.readInt();
            r.started = in.readLong();
            r.nick = in.readUTF();
            long msb = in.readLong(), lsb = in.readLong();
            r.uuid = new UUID(msb, lsb);
            r.kitOrd = in.readInt();
            r.levelOrd = in.readInt();
            r.scoreP = in.readInt();
            r.scoreB = in.readInt();
            r.label = in.readUTF();
            int n = in.readInt();
            for (int i = 0; i < n; i++) {
                float[] fr = new float[F];
                for (int j = 0; j < F; j++) fr[j] = in.readFloat();
                r.frames.add(fr);
            }
            int bn = in.readInt();
            for (int i = 0; i < bn; i++) {
                int[] b = new int[6];
                for (int j = 0; j < 6; j++) b[j] = in.readInt();
                r.blocks.add(b);
            }
            try {
                int pn = in.readInt();
                for (int i = 0; i < pn; i++) {
                    float[] q = new float[9];
                    for (int j = 0; j < 9; j++) q[j] = in.readFloat();
                    r.projs.add(q);
                }
            } catch (IOException old) {
                // повтор старого формата, без снарядов
            }
            try {
                if (in.readInt() == 0x42534944) {
                    String name = in.readUTF(), skin = in.readUTF();
                    if (name.matches("[A-Za-z0-9_]{3,16}")) {
                        UUID.fromString(skin);
                        r.botNick = name;
                        r.botSkinUuid = skin;
                    }
                }
            } catch (IOException | IllegalArgumentException old) {
                // Older recordings have no optional NPC identity.
            }
            return r;
        } finally {
            in.close();
        }
    }
}
