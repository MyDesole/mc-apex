package ru.mcapex.tiertests;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.Set;

/**
 * Бот сам придумывает постройку из блоков, а не берёт готовый узор.
 *
 * Ему задаётся ЦЕЛЬ как результат, который нужно получить, а блоки подбираются перебором (лучевой поиск): на каждом шаге
 * рассматриваются все клетки рядом, куда можно поставить блок (свободна, рядом есть опора, достаёт рука), оценивается, насколько
 * расстановка приближает к цели, и остаются лучшие варианты. Лишнее потом выбрасывается: остаётся самая короткая последовательность.
 * Порядок учитывает опору (столб рядом появляется раньше потолка, который к нему крепится).
 *
 * Оценка опирается на настоящую геометрию, а не на заготовки: по сетке считается кратчайший путь игрока до бота (с учётом того, что
 * он перепрыгивает блок высотой в один, но не в два), линия обзора и сам потолок. Поэтому столб, стенка, воронка и укрытие получаются сами.
 *
 * Цели:
 *  STOP  - сделать так, чтобы игроку пришлось идти до бота заметно дольше (столб на его пути в два блока, а если нужно, то шире);
 *  COVER - закрыться от стрел и ударов (перекрыть линию головы и груди) и заодно удлинить игроку путь;
 *  SPEED - ускориться: потолок над собой на пару клеток вперёд, чтобы быстро прыгать и биться головой (разгон);
 *  TRAP  - ловушка: столб из трёх блоков перед игроком; середину потом ломают и бьют через проём;
 *  STEP  - лестница к игроку, который стоит выше (башня, мост): ступени по прямой до его высоты, каждая с опорой снизу.
 */
final class BlockPlanner {
    private BlockPlanner() {
    }

    interface Grid {
        boolean solid(int x, int y, int z);
    }

    enum Goal {STOP, COVER, SPEED, TRAP, STEP}

    /** Готовый план: клетки по порядку и клетка (индекс), которую после постройки нужно сломать (-1 - не ломать). */
    static final class Plan {
        Goal goal;
        final List<int[]> cells = new ArrayList<int[]>();
        int breakIdx = -1;
        double score;
    }

    /** Исходные расстояния (до постройки) и клетки для оценки пути. */
    private static final class Ctx {
        int bx, by, bz, ox, oy, oz;
        double baseOpp;
        boolean tall;
    }

    private static long key(int x, int y, int z) {
        return (((long) x) & 0x3FFFFFFL) << 38 | (((long) z) & 0x3FFFFFFL) << 12 | (y & 0xFFFL);
    }

    private static final class State {
        final Set<Long> ov = new HashSet<Long>();
        final List<int[]> order = new ArrayList<int[]>();
        double score;
    }

    private static boolean solid(Grid w, Set<Long> ov, int x, int y, int z) {
        return ov.contains(key(x, y, z)) || w.solid(x, y, z);
    }

    private static boolean attach(Grid w, Set<Long> ov, int[] c) {
        return solid(w, ov, c[0], c[1] - 1, c[2]) || solid(w, ov, c[0] + 1, c[1], c[2]) || solid(w, ov, c[0] - 1, c[1], c[2])
                || solid(w, ov, c[0], c[1], c[2] + 1) || solid(w, ov, c[0], c[1], c[2] - 1) || solid(w, ov, c[0], c[1] + 1, c[2]);
    }

    private static boolean blocked(Grid w, Set<Long> ov, double x0, double y0, double z0, double x1, double y1, double z1) {
        double dx = x1 - x0, dy = y1 - y0, dz = z1 - z0, len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        for (double t = 0.15; t < len - 0.15; t += 0.2) {
            double k = t / len;
            if (solid(w, ov, (int) Math.floor(x0 + dx * k), (int) Math.floor(y0 + dy * k), (int) Math.floor(z0 + dz * k))) return true;
        }
        return false;
    }

    /**
     * Кратчайший путь по земле от клетки (sx,sz) до (tx,tz) на высоте y (Дейкстра по 8 соседям). Блок высотой в один игрок перепрыгивает
     * (дороже на 1,5), в два - нет, потолок на высоте головы не пройти. Цель окружена - возвращаем большое число.
     */
    private static double pathCost(Grid w, Set<Long> ov, int y, int sx, int sz, int tx, int tz) {
        int r = 7;
        int minX = Math.min(sx, tx) - r, maxX = Math.max(sx, tx) + r, minZ = Math.min(sz, tz) - r, maxZ = Math.max(sz, tz) + r;
        Map<Long, Double> dist = new HashMap<Long, Double>();
        PriorityQueue<double[]> pq = new PriorityQueue<double[]>(64, new java.util.Comparator<double[]>() {
            public int compare(double[] a, double[] b) {
                return Double.compare(a[0], b[0]);
            }
        });
        dist.put(key(sx, y, sz), 0.0);
        pq.add(new double[]{0, sx, sz});
        while (!pq.isEmpty()) {
            double[] cur = pq.poll();
            int cx = (int) cur[1], cz = (int) cur[2];
            Double known = dist.get(key(cx, y, cz));
            if (known != null && cur[0] > known + 1e-9) continue;
            if (cx == tx && cz == tz) return cur[0];
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    int nx = cx + dx, nz = cz + dz;
                    if (nx < minX || nx > maxX || nz < minZ || nz > maxZ) continue;
                    boolean feet = solid(w, ov, nx, y, nz), head = solid(w, ov, nx, y + 1, nz), above = solid(w, ov, nx, y + 2, nz);
                    double step = (dx != 0 && dz != 0) ? 1.41 : 1.0;
                    if (feet && head) continue;                      // стена в два блока
                    if (!feet && head) continue;                     // потолок на высоте головы
                    if (feet) {
                        if (above) continue;                         // перепрыгнуть негде
                        step += 0.4;                                 // прыжок через блок почти ничего не стоит
                    }
                    // по диагонали не режем угол сплошной стены
                    if (dx != 0 && dz != 0 && (solid(w, ov, cx + dx, y, cz) && solid(w, ov, cx + dx, y + 1, cz)
                            || solid(w, ov, cx, y, cz + dz) && solid(w, ov, cx, y + 1, cz + dz))) continue;
                    double nd = cur[0] + step;
                    Long k = key(nx, y, nz);
                    Double old = dist.get(k);
                    if (old == null || nd < old - 1e-9) {
                        dist.put(k, nd);
                        pq.add(new double[]{nd, nx, nz});
                    }
                }
            }
        }
        return 60;
    }

    /**
     * Найти план. (bx,by,bz) - ноги бота, (ox,oy,oz) - ноги игрока, depth - сколько блоков максимум, beam - ширина перебора,
     * tall - сильный бот (строит увереннее и шире). Возвращает null, если цель уже достигнута или за depth блоков недостижима.
     */
    static Plan plan(Goal goal, Grid w, double bx, double by, double bz, double ox, double oy, double oz, int depth, int beam, boolean tall, Random r) {
        w = new BlockGridCache(w);
        Ctx ctx = new Ctx();
        ctx.bx = (int) Math.floor(bx);
        ctx.by = (int) Math.floor(by + 0.01);
        ctx.bz = (int) Math.floor(bz);
        ctx.ox = (int) Math.floor(ox);
        ctx.oy = (int) Math.floor(oy + 0.01);
        ctx.oz = (int) Math.floor(oz);
        ctx.tall = tall;
        double dx = ox - bx, dz = oz - bz, dist = Math.max(0.5, Math.hypot(dx, dz));
        double ux = dx / dist, uz = dz / dist;   // от бота к игроку
        Set<Long> none = new HashSet<Long>();
        if (goal == Goal.STOP) {
            ctx.baseOpp = pathCost(w, none, ctx.oy, ctx.ox, ctx.oz, ctx.bx, ctx.bz);
        }
        // кандидаты: клетки рядом с ботом, куда достаёт рука; для STOP и COVER - вдоль линии между ним и игроком
        List<int[]> cand = new ArrayList<int[]>();
        double ex = bx, ey = by + 1.62, ez = bz;
        for (int x = ctx.bx - 4; x <= ctx.bx + 4; x++) {
            for (int z = ctx.bz - 4; z <= ctx.bz + 4; z++) {
                for (int y = ctx.by - 1; y <= ctx.by + 3; y++) {
                    if (w.solid(x, y, z)) continue;
                    if (x == ctx.bx && z == ctx.bz && (y == ctx.by || y == ctx.by + 1)) continue;          // тело бота
                    if (x == ctx.ox && z == ctx.oz && (y == ctx.oy || y == ctx.oy + 1)) continue;          // тело игрока
                    double d = Math.sqrt((x + 0.5 - ex) * (x + 0.5 - ex) + (y + 0.5 - ey) * (y + 0.5 - ey) + (z + 0.5 - ez) * (z + 0.5 - ez));
                    if (d > 3.9) continue;   // с запасом: игрок и бот успевают сдвинуться, пока строится
                    if (goal == Goal.STOP || goal == Goal.COVER) {
                        // клетка должна быть вблизи линии бот-игрок, иначе блок ни на что не влияет
                        double t = ((x + 0.5 - bx) * ux + (z + 0.5 - bz) * uz);
                        double lat = Math.abs((x + 0.5 - bx) * -uz + (z + 0.5 - bz) * ux);
                        if (t < 0.8 || t > dist - 0.8 || lat > 1.6) continue;
                    }
                    if (goal == Goal.STEP) {
                        // лестница идёт по оси к игроку: только клетки этого ряда и до трёх ступеней в высоту
                        int sx = Math.abs(ux) >= Math.abs(uz) ? (ux >= 0 ? 1 : -1) : 0, sz = sx == 0 ? (uz >= 0 ? 1 : -1) : 0;
                        int i = (x - ctx.bx) * sx + (z - ctx.bz) * sz;
                        int lat = Math.abs((x - ctx.bx) * sz) + Math.abs((z - ctx.bz) * sx);
                        if (lat != 0 || i < 1 || i > 3 || y < ctx.by || y > ctx.by + i - 1) continue;
                    }
                    cand.add(new int[]{x, y, z});
                }
            }
        }
        State start = new State();
        double base = score(goal, w, start.ov, bx, by, bz, ox, oy, oz, ux, uz, dist, ctx);
        if (base >= 0.999) return null;   // цель уже достигнута
        start.score = base;
        List<State> front = new ArrayList<State>();
        front.add(start);
        State best = null;
        for (int step = 0; step < depth; step++) {
            List<State> next = new ArrayList<State>();
            for (State st : front) {
                for (int[] c : cand) {
                    long k = key(c[0], c[1], c[2]);
                    if (st.ov.contains(k) || !attach(w, st.ov, c)) continue;
                    State ns = new State();
                    ns.ov.addAll(st.ov);
                    ns.ov.add(k);
                    ns.order.addAll(st.order);
                    ns.order.add(c);
                    ns.score = score(goal, w, ns.ov, bx, by, bz, ox, oy, oz, ux, uz, dist, ctx);
                    next.add(ns);
                }
            }
            if (next.isEmpty()) break;
            // лучшие по оценке (с шумом: каждый бот придумывает чуть по-своему), короткие предпочтительнее
            final Random rr = r;
            for (State s2 : next) s2.score += rr.nextDouble() * 0.006 - 0.02 * s2.order.size();
            java.util.Collections.sort(next, new java.util.Comparator<State>() {
                public int compare(State a, State b) {
                    return Double.compare(b.score, a.score);
                }
            });
            front = new ArrayList<State>(next.subList(0, Math.min(beam, next.size())));
            for (State s2 : front) {
                double real = score(goal, w, s2.ov, bx, by, bz, ox, oy, oz, ux, uz, dist, ctx);
                if (real >= 0.999 && (best == null || s2.order.size() < best.order.size())) best = s2;
            }
            if (best != null) break;   // нашли самую короткую
        }
        if (best == null) return null;
        // выбрасываем лишнее: остаются только блоки, без которых цель уже не достигается
        List<int[]> order = new ArrayList<int[]>(best.order);
        for (int i = order.size() - 1; i >= 0; i--) {
            List<int[]> trial = new ArrayList<int[]>(order);
            trial.remove(i);
            Set<Long> ov = new HashSet<Long>();
            boolean ok = true;
            for (int[] c : trial) {
                if (!attach(w, ov, c)) {
                    ok = false;
                    break;
                }
                ov.add(key(c[0], c[1], c[2]));
            }
            if (ok && score(goal, w, ov, bx, by, bz, ox, oy, oz, ux, uz, dist, ctx) >= 0.999) order = trial;
        }
        Plan p = new Plan();
        p.goal = goal;
        p.cells.addAll(order);
        p.score = best.score;
        if (goal == Goal.TRAP) {   // потом ломаем середину столба
            int mid = -1, minY = Integer.MAX_VALUE;
            for (int[] c : p.cells) minY = Math.min(minY, c[1]);
            for (int i = 0; i < p.cells.size(); i++) if (p.cells.get(i)[1] == minY + 1) mid = i;
            p.breakIdx = mid;
        }
        return p;
    }

    /** Оценка расстановки относительно цели: 1.0 - цель достигнута. */
    private static double score(Goal goal, Grid w, Set<Long> ov, double bx, double by, double bz, double ox, double oy, double oz,
                                double ux, double uz, double dist, Ctx c) {
        switch (goal) {
            case STOP: {
                // игроку должно быть идти до бота заметно дольше: столб в два блока на пути даёт обход, перепрыгнуть его нельзя
                double extra = pathCost(w, ov, c.oy, c.ox, c.oz, c.bx, c.bz) - c.baseOpp;
                double need = c.tall ? 1.2 : 0.7;
                return Math.min(1.0, Math.max(0, extra) / need);
            }
            case COVER: {
                // закрыться: линия от головы игрока до головы бота и до груди бота перекрыта, и пути до бота стало длиннее
                double ey = oy + 1.62;
                boolean headB = blocked(w, ov, ox, ey, oz, bx, by + 1.6, bz);
                boolean chestB = blocked(w, ov, ox, ey, oz, bx, by + 0.7, bz);
                return (headB ? 0.5 : 0) + (chestB ? 0.5 : 0);
            }
            case SPEED: {
                // потолок над собой и вперёд (в сторону игрока) на две клетки на высоте головы + 1
                int len = 2, have = 0, near = 0;
                for (int i = 0; i < len; i++) {
                    int x = (int) Math.floor(bx + ux * i), z = (int) Math.floor(bz + uz * i);
                    if (solid(w, ov, x, c.by + 2, z)) have++;
                }
                // опорный столб рядом с будущим потолком чуть приближает к цели (иначе перебор не видел бы смысла в первом блоке)
                for (int dx2 = -2; dx2 <= 2; dx2++) {
                    for (int dz2 = -2; dz2 <= 2; dz2++) {
                        for (int dy2 = 0; dy2 <= 1; dy2++) {
                            int x = c.bx + dx2, z = c.bz + dz2;
                            if (ov.contains(key(x, c.by + dy2, z)) && Math.abs(x - bx - ux * 0.5) <= 1.6 && Math.abs(z - bz - uz * 0.5) <= 1.6) near++;
                        }
                    }
                }
                return Math.min(1.0, have / (double) len + (have < len ? 0.05 * Math.min(near, 4) : 0));
            }
            case STEP: {
                // лестница к игроку выше: i-я ступень имеет высоту i, под ней всё заполнено
                int rise = (int) Math.min(3, Math.floor(oy - by + 0.3));
                if (rise < 1) return 1.0;
                int sx = Math.abs(ux) >= Math.abs(uz) ? (ux >= 0 ? 1 : -1) : 0, sz = sx == 0 ? (uz >= 0 ? 1 : -1) : 0;
                int need = rise * (rise + 1) / 2, have = 0;
                for (int i = 1; i <= rise; i++) {
                    for (int h = 0; h < i; h++) if (solid(w, ov, c.bx + sx * i, c.by + h, c.bz + sz * i)) have++;
                }
                return have / (double) need;
            }
            default: {
                // ловушка: столб из трёх блоков в двух клетках от бота в сторону игрока
                int tx = (int) Math.floor(bx + ux * 1.8), tz = (int) Math.floor(bz + uz * 1.8);
                int h = 0;
                for (int dy = 0; dy < 3; dy++) if (solid(w, ov, tx, c.by + dy, tz)) h++;
                return h / 3.0;
            }
        }
    }
}
