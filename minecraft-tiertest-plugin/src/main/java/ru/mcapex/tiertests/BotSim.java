package ru.mcapex.tiertests;

import java.util.Random;

/**
 * Упрощённая модель боя «бот против бота» без игрока и без мира: те же параметры тиров (КПС, меткость, реакция, поворот, урон,
 * лечение, удочка), 20 тиков в секунду. Нужна для проверки баланса тиров и для проверки планировщика боя (CombatBrain):
 * быстро прогоняет тысячи боёв и показывает винрейты.
 * Это не точная копия живого ИИ (нет блоков, лавы, лука), а честная проверка «кто сильнее по базовым параметрам и по решениям».
 */
final class BotSim {
    private BotSim() {
    }

    private static final class F {
        final BotDuel.Level lv;
        final CombatBrain brain;
        double x, z, yaw, hp = 20, abs, vx, vz, mvx, mvz;
        int atkCd, nd, eatT, eatCd, regenT, rodCd, gaps, strafeT, strafeDir = 1, blk, stall, tick;
        final double[][] hist = new double[8][2];

        F(BotDuel.Level lv, double x, double yaw, boolean smart) {
            this.lv = lv;
            this.x = x;
            this.yaw = yaw;
            this.gaps = lv.gapples;
            this.brain = smart ? new CombatBrain(Math.min(1.9, lv.cps * lv.accuracy / 9.0)) : null;
            for (double[] h : hist) {
                h[0] = -x;
                h[1] = 0;
            }
        }

        double effHp() {
            return hp + abs;
        }
    }

    /** 0 - победил a, 1 - победил b; в res[2] пишется длительность в тиках. */
    private static int duel(BotDuel.Level a, BotDuel.Level b, boolean smartA, boolean smartB, Random r, int[] res) {
        F[] f = {new F(a, -6, -90, smartA), new F(b, 6, 90, smartB)};
        for (int t = 0; t < 4000; t++) {
            for (int i = 0; i < 2; i++) step(f[i], f[1 - i], r);
            boolean d0 = f[0].hp <= 0, d1 = f[1].hp <= 0;
            if (d0 || d1) {
                res[2] = t;
                return d0 && d1 ? (f[0].hp >= f[1].hp ? 0 : 1) : (d0 ? 1 : 0);
            }
        }
        res[2] = 4000;
        return f[0].effHp() >= f[1].effHp() ? 0 : 1;
    }

    private static void step(F me, F o, Random r) {
        BotDuel.Level lv = me.lv;
        int idx = lv.idx();
        me.tick++;
        for (int i = me.hist.length - 1; i > 0; i--) me.hist[i] = me.hist[i - 1];
        me.hist[0] = new double[]{o.x, o.z};
        double[] tp = me.hist[Math.min(me.hist.length - 1, (int) lv.delay)];
        double dx = tp[0] - me.x, dz = tp[1] - me.z, flat = Math.max(0.001, Math.hypot(dx, dz));
        double want = Math.toDegrees(Math.atan2(-dx, dz));
        double diff = ((want - me.yaw + 540) % 360) - 180;
        me.yaw += Math.max(-lv.turn, Math.min(lv.turn, diff));
        if (me.nd > 0) me.nd--;
        if (me.atkCd > 0) me.atkCd--;
        if (me.rodCd > 0) me.rodCd--;
        if (me.eatCd > 0) me.eatCd--;
        if (me.blk > 0) me.blk--;
        if (me.regenT > 0 && --me.regenT % 12 == 0) me.hp = Math.min(20, me.hp + 1);

        // решения: планировщик или фиксированные правила
        double ohp = o.effHp();
        boolean finish, wantHeal, safe;
        double distBias = 0, rodMul = 1;
        int pressure = 0;
        if (me.brain != null) {
            CombatBrain.Obs ob = new CombatBrain.Obs();
            ob.myHp = me.hp;
            ob.myAbs = me.abs;
            ob.oppHp = o.hp;
            ob.oppAbs = o.abs;
            ob.myDmg = lv.damage;
            ob.dist = flat;
            ob.skill = (idx - 1) / 4.0;
            ob.myHeals = me.gaps;
            ob.oppHeals = o.gaps;
            ob.tick = me.tick;
            ob.oppBusy = o.eatT > 0;
            ob.closeRatio = 0.5;
            me.brain.update(ob);
            finish = me.brain.finishNow;
            wantHeal = me.brain.healNow && me.eatCd == 0 && me.gaps > 0;
            safe = me.brain.safeToEat || me.effHp() <= 5;
            distBias = me.brain.distBias;
            rodMul = me.brain.rodMul;
            pressure = me.brain.pressure;
        } else {
            finish = idx >= 2 && ohp <= 4.5 && me.hp > 2.5;
            wantHeal = !finish && me.eatCd == 0 && me.hp <= 7.5 + 0.7 * idx && me.gaps > 0;
            safe = flat > 3.2 || me.hp <= 8;
        }
        if (me.eatT > 0) {
            if (--me.eatT == 0) {
                me.abs = 4;
                me.regenT = 100;
                me.eatCd = 20;
            }
        } else if (wantHeal && safe) {
            me.gaps--;
            me.eatT = 32;
        }

        // движение: сближение, стрейф, откат от ударов
        if (--me.strafeT <= 0) {
            me.strafeDir = r.nextBoolean() ? 1 : -1;
            me.strafeT = (int) (lv.strafeMin + r.nextInt((int) Math.max(1, lv.strafeMax - lv.strafeMin)));
        }
        double wantDist = lv.reach - 0.7 + distBias;
        double fwd = me.eatT > 0 ? -1.0 : (flat > wantDist + 0.4 ? 1.0 : (flat < wantDist - 0.7 ? -0.7 : 0.7));
        if (me.eatT == 0 && wantHeal && !safe) fwd = -0.8;           // нужно вылечиться, но рядом враг: отходим
        else if (me.eatT == 0 && pressure > 0 && flat > 1.3) fwd = 1.0;   // давим
        double fx = dx / flat, fz = dz / flat;
        double lat = flat > 7 ? 0 : 0.8;
        double mx = fx * fwd - fz * me.strafeDir * lat, mz = fz * fwd + fx * me.strafeDir * lat;
        double ml = Math.max(1e-6, Math.hypot(mx, mz));
        double sp = lv.speed * (me.eatT > 0 ? 0.4 : 1.0);
        if (me.stall > 0) me.stall--;
        else if (lv.stall > 0 && r.nextDouble() < lv.stall) me.stall = 8 + r.nextInt(8);
        double tvx = me.stall > 0 ? 0 : mx / ml * sp * Math.min(1.0, ml), tvz = me.stall > 0 ? 0 : mz / ml * sp * Math.min(1.0, ml);
        me.mvx += (tvx - me.mvx) * lv.accel;
        me.mvz += (tvz - me.mvz) * lv.accel;
        me.x += me.mvx + me.vx;
        me.z += me.mvz + me.vz;
        me.vx *= 0.546;
        me.vz *= 0.546;

        double d = Math.max(0, Math.hypot(o.x - me.x, o.z - me.z) - 0.3);
        // клики: постоянно, пока не ест
        if (d <= lv.reach + 2.5 && me.atkCd == 0 && me.eatT == 0) {
            me.atkCd = Math.max(2, (int) Math.round(20.0 / lv.cps * (0.88 + r.nextDouble() * 0.24)));
            double bh = idx == 2 ? 0.15 : (idx == 3 ? 0.45 : (idx >= 4 ? 0.9 : 0));
            if (r.nextDouble() < bh) me.blk = 3;
            if (d <= lv.reach) {
                double toO = Math.toDegrees(Math.atan2(-(o.x - me.x), o.z - me.z));
                double err = Math.abs(((toO - me.yaw + 540) % 360) - 180);
                double tol = Math.toDegrees(Math.atan2(0.42, Math.max(1.0, d + 0.3))) + new double[]{0, 7, 5, 3.5, 2.5, 2.0}[idx];
                double ovel = Math.hypot(o.mvx, o.mvz);
                double acc = Math.min(0.98, lv.accuracy * (1.0 - Math.min(0.25, ovel * 0.7)));
                if (err <= tol && r.nextDouble() < acc && o.nd <= 10) {
                    double dmg = lv.damage * (o.blk > 0 ? 0.5 : 1.0);
                    double take = Math.min(o.abs, dmg);
                    o.abs -= take;
                    o.hp -= dmg - take;
                    o.nd = 20;
                    if (me.brain != null) me.brain.onDealt(dmg, me.tick);
                    if (o.brain != null) o.brain.onTaken(dmg, o.tick);
                    double kb = 0.5274 * (idx >= 2 ? 0.9 : 1.0);
                    o.vx += (o.x - me.x) / Math.max(0.3, Math.hypot(o.x - me.x, o.z - me.z)) * kb;
                    o.vz += (o.z - me.z) / Math.max(0.3, Math.hypot(o.x - me.x, o.z - me.z)) * kb;
                }
            }
        }
        // удочка: отброс 0.4, сбивает набег
        boolean window = flat > (lv.rodFreq >= 1.0 ? 2.4 : 3.8) && flat < 6.8;
        if (me.rodCd == 0 && window && me.eatT == 0 && r.nextDouble() < (0.004 + 0.03 * lv.rodFreq) * rodMul) {
            me.rodCd = (int) lv.rodCd;
            if (r.nextDouble() < lv.rodHit) {
                double n = Math.max(0.3, Math.hypot(o.x - me.x, o.z - me.z));
                o.vx += (o.x - me.x) / n * 0.4;
                o.vz += (o.z - me.z) / n * 0.4;
                o.mvx *= 0.3;
                o.mvz *= 0.3;
            }
        }
    }

    /** Винрейт a против b (доля побед a), средняя длительность боя в секундах. */
    static double[] run(BotDuel.Level a, BotDuel.Level b, int n) {
        return run(a, b, n, false, false);
    }

    static double[] run(BotDuel.Level a, BotDuel.Level b, int n, boolean smartA, boolean smartB) {
        Random r = new Random(12345);
        int[] res = new int[3];
        int wa = 0;
        long ticks = 0;
        for (int i = 0; i < n; i++) {
            boolean swap = (i & 1) == 1;   // стороны меняем: у арены нет «лучшей» стороны
            int w = swap ? 1 - duel(b, a, smartB, smartA, r, res) : duel(a, b, smartA, smartB, r, res);
            if (w == 0) wa++;
            ticks += res[2];
        }
        return new double[]{(double) wa / n, ticks / 20.0 / n};
    }

    /** Таблица винрейтов всех тиров друг против друга. */
    static String matrix(int n) {
        BotDuel.Level[] ls = BotDuel.Level.values();
        StringBuilder sb = new StringBuilder("§7винрейт строки против столбца (" + n + " боёв на пару):\n§8      ");
        for (int j = ls.length - 1; j >= 0; j--) sb.append("§f").append(ls[j].en).append("§8     ");
        sb.append('\n');
        for (int i = ls.length - 1; i >= 0; i--) {
            sb.append("§f").append(ls[i].en).append("§8  ");
            for (int j = ls.length - 1; j >= 0; j--) {
                if (i == j) {
                    sb.append("§8 --   ");
                    continue;
                }
                double w = run(ls[i], ls[j], n)[0];
                sb.append(w > 0.55 ? "§a" : (w < 0.45 ? "§c" : "§f")).append(String.format("%3d%%", Math.round(w * 100))).append("  ");
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    /** Планировщик против фиксированных правил того же тира: должен выигрывать больше половины. */
    static String brainReport(int n) {
        BotDuel.Level[] ls = BotDuel.Level.values();
        StringBuilder sb = new StringBuilder("§7планировщик против фиксированных правил того же тира (" + n + " боёв):\n");
        for (int i = ls.length - 1; i >= 0; i--) {
            double w = run(ls[i], ls[i], n, true, false)[0];
            sb.append("§f").append(ls[i].en).append("§7: ").append(w > 0.52 ? "§a" : (w < 0.48 ? "§c" : "§f")).append(Math.round(w * 100)).append("%  ");
        }
        return sb.toString();
    }
}
