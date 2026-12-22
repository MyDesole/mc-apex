package ru.mcapex.tiertests;

import java.util.ArrayDeque;
import java.util.Iterator;

/**
 * Планировщик боя: вместо россыпи вероятностей бот оценивает размен и выбирает намерение.
 *
 * 1) Модель размена. По здоровью, поглощению, урону ударов, наблюдаемой частоте попаданий и запасу лечения
 *    считаем, за какое время каждый убьёт другого (с учётом того, что лечение стоит времени). Отсюда «преимущество» от -1 до 1.
 * 2) Намерение: ДОБИВАТЬ (враг на 1-2 удара), ВЫЛЕЧИТЬСЯ (мы на грани и лечение безопасно или иначе не выжить), ДАВИТЬ (выигрываем гонку),
 *    КОНТРОЛЬ (проигрываем или далеко: удочка, блоки, лук, дистанция), ОБМЕН (обычная драка). Намерение держится не меньше ~1 с,
 *    кроме срочных (добить, вылечиться).
 * 3) Модель врага: по привычкам (набегает, стрейфится, строит, кидает удочку, стреляет) выбирается архетип и контр-ходы.
 * 4) Качество решений зависит от тира (skill): слабый бот решает реже и поздно.
 *
 * Класс не знает про Bukkit: его используют и живой бот, и симулятор баланса.
 */
final class CombatBrain {
    enum Intent {PRESS, TRADE, CONTROL, RESET, FINISH}

    enum Arch {UNKNOWN, RUSHER, STRAFER, BUILDER, RODDER, KITER}

    /** Наблюдения одного тика. */
    static final class Obs {
        double myHp, myAbs, oppHp, oppAbs, myDmg, dist, skill;
        int myHeals, oppHeals, tick;
        boolean oppBusy;   // враг ест, в паутине или оглушён
        double closeRatio, flipsPerMin, blocksPerMin, rodsPerMin, bowsPerMin;   // привычки врага
        /** Урон в секунду от лавы и огня: по врагу и по нам (входит в оценку гонки). */
        double oppDot, myDot;
        /** Полезность инструментов в этой ситуации (0..1): удочка, лук, блоки, лава, паутина. Считает бот по обстановке на арене. */
        double uRod = 0.5, uBow = 0.5, uBlock = 0.5, uLava = 0.5, uWeb = 0.5;
    }

    private final ArrayDeque<double[]> dealtLog = new ArrayDeque<double[]>();
    private final ArrayDeque<double[]> takenLog = new ArrayDeque<double[]>();
    double myHitRate, oppHitRate = 1.0, oppDmg = 7.0;
    private int lastDealtTick = -999, lastTakenTick = -999, nextDecision, hold, nextArch;
    int comboMe, comboOpp;
    Intent intent = Intent.TRADE;
    Arch arch = Arch.UNKNOWN;

    // выводы для бота
    double advantage, hitsToDie, dealt, taken;
    boolean healNow, safeToEat, finishNow, mirror, mineEager;
    double distBias, rodMul = 1, blockMul = 1, bowMul = 1, chaseMul = 1;
    int pressure;

    CombatBrain(double myHitRatePrior) {
        this.myHitRate = myHitRatePrior;
    }

    void onDealt(double dmg, int tick) {
        int dt = Math.max(1, tick - lastDealtTick);
        if (lastDealtTick > -900 && dt < 60) myHitRate = myHitRate * 0.75 + Math.min(2.0, 20.0 / dt) * 0.25;
        lastDealtTick = tick;
        comboMe++;
        comboOpp = 0;
        dealtLog.add(new double[]{tick, dmg});
    }

    void onTaken(double dmg, int tick) {
        int dt = Math.max(1, tick - lastTakenTick);
        if (lastTakenTick > -900 && dt < 60) oppHitRate = oppHitRate * 0.75 + Math.min(2.0, 20.0 / dt) * 0.25;
        if (dmg > 0.5) oppDmg = clamp(oppDmg * 0.7 + Math.min(dmg, 14) * 0.3, 3.0, 11.0);   // разовый крит или подсчёт стрелы не должен раздувать оценку урона
        lastTakenTick = tick;
        comboOpp++;
        comboMe = 0;
        takenLog.add(new double[]{tick, dmg});
    }

    private static double sum(ArrayDeque<double[]> log, int now) {
        double s = 0;
        for (Iterator<double[]> it = log.iterator(); it.hasNext(); ) {
            double[] e = it.next();
            if (now - e[0] > 80) it.remove();
            else s += e[1];
        }
        return s;
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    // полезность инструментов в текущей обстановке (обновляется каждый тик)
    private double uRod = 0.5, uBow = 0.5, uBlock = 0.5, uLava = 0.5, uWeb = 0.5;

    /**
     * Таблица людей: во сколько раз человек A/B держит предмет в руке чаще или реже бота на разной дистанции до врага
     * (304 реплея с прода, 35 боёв A/B). Корзины дистанции: до 3, 3-5, 5-8, от 8 блоков. Значения сглажены и ограничены.
     * Люди играют предметами издалека (удочка, блоки, паутина), а вблизи почти не достают лук и паутину.
     */
    private static final double[] T_ROD = {0.8, 1.0, 1.8, 2.2};
    private static final double[] T_BOW = {0.55, 0.65, 0.8, 0.9};
    private static final double[] T_BLOCK = {0.6, 1.0, 2.0, 2.2};
    private static final double[] T_WEB = {0.5, 0.8, 1.8, 1.0};
    private double lastDist = 4;

    private double tbl(double[] t) {
        return t[lastDist < 3 ? 0 : (lastDist < 5 ? 1 : (lastDist < 8 ? 2 : 3))];
    }

    /** Итоговые множители инструментов: намерение боя x полезность в этой обстановке (нейтральная полезность 0,5 даёт множитель 1) x таблица людей. */
    double rod() {
        return rodMul * (0.35 + 1.3 * uRod) * tbl(T_ROD);
    }

    double bow() {
        return bowMul * (0.35 + 1.3 * uBow) * tbl(T_BOW);
    }

    double block() {
        return blockMul * (0.35 + 1.3 * uBlock) * tbl(T_BLOCK);
    }

    double lava() {
        return 0.35 + 1.3 * uLava;
    }

    double web() {
        return (0.35 + 1.3 * uWeb) * tbl(T_WEB);
    }

    void update(Obs o) {
        uRod = o.uRod;
        uBow = o.uBow;
        uBlock = o.uBlock;
        uLava = o.uLava;
        uWeb = o.uWeb;
        lastDist = o.dist;
        dealt = sum(dealtLog, o.tick) / 4.0;   // урон в секунду за последние ~4 с
        taken = sum(takenLog, o.tick) / 4.0;
        if (o.tick - lastDealtTick > 50) myHitRate = Math.max(0.5, myHitRate * 0.998);
        if (o.tick - lastTakenTick > 50) oppHitRate = Math.max(0.5, oppHitRate * 0.998);
        if (hold > 0) hold--;
        // слабый бот решает реже и с запозданием
        if (o.tick < nextDecision) return;
        nextDecision = o.tick + 2 + (int) ((1.0 - o.skill) * 12);

        // горение и лава сокращают здоровье ещё до следующих ударов: учитываем около полутора секунд такого урона
        double myEff = Math.max(0.5, o.myHp + o.myAbs - o.myDot * 1.5), oppEff = Math.max(0.5, o.oppHp + o.oppAbs - o.oppDot * 1.5);
        double myDmg = Math.max(1, o.myDmg);
        hitsToDie = myEff / Math.max(1, oppDmg);
        int hitsMe = (int) Math.ceil(oppEff / myDmg);
        double myRate = Math.max(0.4, myHitRate), oppRate = Math.max(0.4, oppHitRate);
        // время до победы без лечения и с ним (еда даёт ~9 эффективных хп, но стоит ~1,6 с)
        double tMe = hitsMe / myRate;
        double tOpp = Math.ceil(myEff / Math.max(1, oppDmg)) / oppRate;
        double tMeH = Math.ceil((oppEff + 9 * o.oppHeals) / myDmg) / myRate + 1.6 * o.oppHeals;
        double tOppH = Math.ceil((myEff + 9 * o.myHeals) / Math.max(1, oppDmg)) / oppRate + 1.6 * o.myHeals;
        double race = Math.log(Math.max(0.3, tOppH) / Math.max(0.3, tMeH));   // > 0: мы выигрываем гонку
        double mom = (dealt - taken) / 8.0;
        advantage = clamp(0.7 * Math.tanh(race) + 0.3 * Math.tanh(mom), -1, 1);

        // по 35 реальным боям A/B люди едят яблоко на дистанции 7-9 блоков (бот ел на 4-5 и получал удары по еде)
        safeToEat = o.dist > (o.skill > 0.8 ? 5.5 : 3.4) || o.oppBusy || (comboOpp == 0 && o.dist > 2.8 && o.tick - lastTakenTick > 12);
        boolean oppCanHeal = o.oppHeals > 0 && !o.oppBusy;
        finishNow = hitsMe <= 1 || (hitsMe <= 2 && tMe < tOpp) || (hitsMe <= 3 && !oppCanHeal && tMe < tOpp * 0.8);
        // не самоубийство: ещё один удар врага убивает нас, а врага надо бить минимум дважды - лучше отойти и вылечиться
        if (hitsToDie <= 1.0 && hitsMe >= 2 && o.myHeals > 0 && o.dist > 2.5) finishNow = false;
        boolean can = o.myHeals > 0 && myEff <= 15;   // при почти полном здоровье яблоко не едят
        boolean healNeed = can && !finishNow
                && (hitsToDie <= 1.6 || (advantage < -0.3 && myEff < 11) || (myEff < 9 && advantage < 0.25)
                || (o.skill > 0.6 && myEff < 11 && advantage < 0));
        healNow = healNeed;

        Intent next;
        if (finishNow) next = Intent.FINISH;
        else if (healNeed) next = Intent.RESET;
        else if (advantage > 0.35) next = Intent.PRESS;
        else if (advantage < -0.1 || o.dist > 4.5) next = Intent.CONTROL;
        else next = Intent.TRADE;
        boolean urgent = next == Intent.FINISH || next == Intent.RESET || intent == Intent.FINISH || intent == Intent.RESET;
        if (next != intent && (hold == 0 || urgent)) {
            intent = next;
            hold = 24;
        }

        classify(o);
        plan();
    }

    /** Архетип врага по привычкам (раз в ~3 с, когда накопились данные). */
    private void classify(Obs o) {
        if (o.tick < 200 || o.tick < nextArch) return;
        nextArch = o.tick + 60;
        if (o.blocksPerMin >= 8) arch = Arch.BUILDER;
        else if (o.rodsPerMin >= 6) arch = Arch.RODDER;
        else if (o.bowsPerMin >= 3 || o.closeRatio < 0.3) arch = Arch.KITER;
        else if (o.flipsPerMin >= 14) arch = Arch.STRAFER;
        else if (o.closeRatio > 0.6) arch = Arch.RUSHER;
        else arch = Arch.UNKNOWN;
    }

    /** Из намерения и архетипа получаем настройки для низкого уровня (дистанция, давление, охота на инструменты). */
    private void plan() {
        distBias = 0;
        // по реальным боям тиров A/B: бросков удочки у людей 15 в минуту, у бота было 18 - частоту не поднимаем; лук люди достают реже
        rodMul = 1.0;
        bowMul = 0.75;
        blockMul = chaseMul = 1;
        pressure = 0;
        mirror = false;
        mineEager = false;
        switch (intent) {
            case PRESS:
                pressure = 10;
                distBias = -0.35;
                rodMul = 0.9;
                blockMul = 0.4;
                bowMul = 0.2;
                break;
            case CONTROL:
                distBias = 0.25;
                rodMul = 1.8;
                blockMul = 1.6;
                bowMul = 1.4;
                break;
            case RESET:
                distBias = 0.35;
                rodMul = 2.0;
                blockMul = 2.0;
                bowMul = 0.5;
                break;
            case FINISH:
                pressure = 14;
                distBias = -0.5;
                rodMul = 0.5;
                blockMul = 0;
                bowMul = 0;
                break;
            default:
                break;
        }
        // контр-ходы по архетипу врага (на добивании и вылечивании не мешаем главному)
        boolean free = intent != Intent.FINISH && intent != Intent.RESET;
        switch (arch) {
            case RUSHER:
                blockMul *= 1.5;
                rodMul *= 1.3;
                if (free) distBias += 0.25;
                break;
            case STRAFER:
                mirror = true;
                if (free) distBias -= 0.15;
                break;
            case BUILDER:
                mineEager = true;
                blockMul *= 0.8;
                break;
            case RODDER:
                rodMul *= 0.9;
                break;
            case KITER:
                bowMul *= 0.6;
                blockMul *= 1.4;
                chaseMul = 1.1;
                if (free) distBias -= 0.4;
                break;
            default:
                break;
        }
    }

    String why() {
        return intent + " прев=" + String.format("%.2f", advantage) + " до смерти ударов=" + String.format("%.1f", hitsToDie)
                + " враг:" + arch + (finishNow ? " добивать" : "") + (healNow ? " лечиться" : "");
    }
}
