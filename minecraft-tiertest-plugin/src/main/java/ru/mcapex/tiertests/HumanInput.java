package ru.mcapex.tiertests;

import java.util.Random;

/**
 * Человеческий ввод бота: прицел, клики, внимание.
 *
 * Прицел - пружина с демпфированием: у слабых бот перелетает цель и подстраивается, у сильных почти без перелёта; к цели
 * добавляется шум микрокоррекций (меняется раз в несколько тиков). Клики идут ритмом нужного стиля (ровный, бабочка, драг, джиттер)
 * с накопителем (больше одного клика за тик возможно, как у настоящих 15-20 КПС) и усталостью. Внимание: редкие провалы, когда
 * бот на миг теряет цель из виду. Класс не знает про Bukkit, его можно проверять отдельно.
 */
final class HumanInput {
    private HumanInput() {
    }

    /**
     * Прицел: поворот и наклон головы.
     *
     * По 87 реплеям людей A/B/C рука с мышью двигается рывками: 30% тиков голова совсем неподвижна (паузы до ~6 тиков),
     * затем короткий доворот в 2-4 тика с лёгким перелётом или недолётом. Медиана поворота 0.7°/тик, но 10% тиков быстрее 8°.
     * Прежняя пружина давала обратное: голова двигалась всегда (неподвижна 4% тиков), плавно и без рывков - по этому бота
     * и узнавали. Метод {@link #head} повторяет человеческий рисунок; старый {@link #step} оставлен для симулятора.
     */
    static final class Aim {
        private double vel, noise, noiseP;
        private int noiseT, holdT, burstT;

        /**
         * Один тик головы: возвращает {поворот, наклон}.
         * Состояния: пауза (мышь стоит), покой (цель в мёртвой зоне - не трогаем), доворот (2-5 тиков к цели).
         */
        double[] head(double yaw, double pitch, double wantYaw, double wantPitch, double skill, double cap, Random r) {
            if (--noiseT <= 0) {
                noiseT = 4 + r.nextInt(6);
                noise = r.nextGaussian() * (3.2 - 1.6 * skill);    // куда именно на модельке целится рука
                noiseP = r.nextGaussian() * (2.4 - 1.2 * skill);
            }
            double errY = ((wantYaw + noise - yaw + 540) % 360) - 180;
            double errP = wantPitch + noiseP - pitch;
            double mag = Math.max(Math.abs(errY), Math.abs(errP));
            if (burstT == 0) {
                if (holdT > 0) {
                    holdT--;
                    if (mag < 28) return new double[]{yaw, pitch};   // мышь стоит; большой уход цели паузу прерывает
                }
                double dead = 0.45 + 1.6 * (1.0 - skill);
                if (mag < dead) return new double[]{yaw, pitch};      // цель в мёртвой зоне: руку не трогаем
                burstT = 2 + (mag > 14 ? 1 : 0) + (mag > 45 ? 1 : 0) + (r.nextDouble() < 0.4 - 0.2 * skill ? 1 : 0);
            }
            // доворот: доля оставшейся ошибки растёт к концу (разгон и торможение руки), последний тик с перелётом или недолётом
            double f;
            if (burstT == 1) f = 1.0 + r.nextGaussian() * (0.13 - 0.07 * skill);
            else f = 1.0 / burstT + 0.12;
            burstT--;
            double dy = Math.max(-cap, Math.min(cap, errY * f));
            double dp = Math.max(-cap, Math.min(cap, errP * f));
            if (burstT == 0) holdT = r.nextInt(skill > 0.7 ? 3 : 5);   // после доворота рука на миг замирает
            double ny = ((yaw + dy + 540) % 360) - 180;
            return new double[]{ny, Math.max(-90, Math.min(90, pitch + dp))};
        }

        /** Один тик: новый угол (-180..180). skill 0..1, cap - максимум градусов за тик. */
        double step(double yaw, double want, double skill, double cap, Random r) {
            if (--noiseT <= 0) {
                noiseT = 3 + r.nextInt(4);
                // слабый: ±3°, сильный: ~2° (у людей тиров A/B медианная ошибка прицела 7-12°, у бота была 1-3°)
                noise = r.nextGaussian() * (3.2 - 1.2 * skill);
            }
            double err = ((want + noise - yaw + 540) % 360) - 180;
            double k = 0.22 + 0.2 * skill;                       // жёсткость пружины
            double zeta = 0.5 + 0.38 * skill;                    // слабый недодемпфирован (перелёт ~15%), сильный почти без перелёта
            double c = 2 * zeta * Math.sqrt(k);
            vel += k * err - c * vel;
            vel = Math.max(-cap, Math.min(cap, vel));
            double ny = yaw + vel;
            return ((ny + 540) % 360) - 180;
        }
    }

    enum Style {NORMAL, BUTTERFLY, DRAG, JITTER}

    /** Клики с ритмом выбранного стиля, накопителем и усталостью. */
    static final class Click {
        final Style style;
        private double acc, fatigue, noise;
        private int phase, phaseT;

        Click(Style style) {
            this.style = style;
        }

        /** Сколько кликов в этот тик (0..3). cps - целевая частота, clicking - бот сейчас может кликать. */
        int tick(double cps, Random r, boolean clicking) {
            if (!clicking) {
                fatigue = Math.max(0, fatigue - 0.01);
                acc = Math.min(acc, 0.4);
                return 0;
            }
            fatigue = Math.min(1, fatigue + 0.0016);   // около 12 секунд до полной усталости
            double rate = cps * (1 - 0.1 * fatigue);
            switch (style) {
                case BUTTERFLY:
                    if (++phaseT >= 2) {
                        phaseT = 0;
                        phase ^= 1;
                    }
                    rate *= phase == 0 ? 1.4 : 0.6;
                    break;
                case DRAG:
                    if (--phaseT <= 0) {
                        phase ^= 1;
                        phaseT = phase == 1 ? 8 + r.nextInt(7) : 3 + r.nextInt(3);
                    }
                    rate *= phase == 1 ? 1.3 : 0.15;
                    break;
                case JITTER:
                    noise = noise * 0.85 + r.nextGaussian() * 0.1;
                    rate *= Math.max(0.5, 1 + noise);
                    break;
                default:
                    noise = noise * 0.9 + r.nextGaussian() * 0.03;
                    rate *= Math.max(0.7, 1 + noise);
                    break;
            }
            acc += rate / 20.0;
            int n = (int) Math.floor(acc);
            acc -= n;
            return Math.min(3, n);
        }
    }

    /** Стиль кликов зависит от тира: слабые кликают ровно или дёргано, сильные - бабочкой, драгом, джиттером. */
    static Style styleFor(int idx, Random r) {
        double x = r.nextDouble();
        if (idx <= 1) return x < 0.6 ? Style.NORMAL : Style.JITTER;
        if (idx == 2) return x < 0.4 ? Style.NORMAL : (x < 0.7 ? Style.JITTER : Style.BUTTERFLY);
        if (idx == 3) return x < 0.25 ? Style.NORMAL : (x < 0.5 ? Style.JITTER : (x < 0.8 ? Style.BUTTERFLY : Style.DRAG));
        return x < 0.15 ? Style.NORMAL : (x < 0.4 ? Style.JITTER : (x < 0.7 ? Style.BUTTERFLY : Style.DRAG));
    }
}
