package ru.mcapex.tiertests;

import org.bukkit.Material;

/**
 * Ванильная физика движения игрока Minecraft 1.8.8, по тикам.
 *
 * Здесь только сама математика (без привязки к боту), чтобы её можно было проверить отдельно:
 *  - ускорение по клавишам: на земле зависит от трения блока, в воздухе фиксированное 0.02 (0.026 в спринте);
 *  - трение: на земле скольжение блока x 0.91, в воздухе 0.91, в воде 0.8, в лаве 0.5;
 *  - прыжок: 0.42 вверх и +0.2 вперёд в спринте;
 *  - гравитация (vy - 0.08) x 0.98, порог остановки 0.005.
 *
 * Константы взяты из самой игры (Entity.moveFlying, EntityLivingBase.moveEntityWithHeading, jump);
 * те же значения использует предсказатель античита GrimAC, поэтому бот двигается по тем же правилам,
 * по которым античит проверяет живых игроков. Код GrimAC не копируется: он под GPL, а здесь повторены
 * только публичные механики игры.
 */
final class VanillaMove {
    private VanillaMove() {
    }

    /** Базовая скорость ходьбы (атрибут movementSpeed), спринт умножает её на 1.3. */
    static final double WALK = 0.1;
    static final double SPRINT_MUL = 1.3;
    /** Клавиша «вперёд» даёт 0.98, а не 1.0. */
    static final double KEY = 0.98;
    static final double AIR_ACCEL = 0.02;
    static final double AIR_ACCEL_SPRINT = 0.026;
    static final double AIR_FRICTION = 0.91;
    static final double WATER_FRICTION = 0.8;
    static final double LAVA_FRICTION = 0.5;
    static final double WATER_ACCEL = 0.02;
    static final double JUMP = 0.42;
    static final double SPRINT_JUMP_BOOST = 0.2;
    static final double GRAVITY = 0.08;
    static final double DRAG_Y = 0.98;
    static final double STOP = 0.005;
    static final double SNEAK = 0.3;
    static final double USING_ITEM = 0.2;
    /** Установившееся смещение за тик при беге на обычном блоке: ~5.61 блока/с. */
    static final double SPRINT_STEADY = 0.2806;
    static final double WALK_STEADY = 0.2159;

    /** Скольжение блока под ногами: обычный 0.6, лёд 0.98, слизь 0.8. */
    static double slipperiness(Material under) {
        if (under == null) return 0.6;
        switch (under) {
            case ICE:
            case PACKED_ICE:
                return 0.98;
            case SLIME_BLOCK:
                return 0.8;
            default:
                return 0.6;
        }
    }

    /**
     * Прибавляет к скорости m = {x, z} ускорение от нажатых клавиш (Entity.moveFlying).
     *
     * @param dirX, dirZ  направление движения (единичный вектор в мире)
     * @param input       сила нажатия 0..1 (1 - клавиша вперёд полностью)
     * @param slow        множитель замедления: 0.3 в приседе, 0.2 при еде и луке, иначе 1
     */
    static void accelerate(double[] m, double dirX, double dirZ, double input, boolean ground, boolean sprint,
                           double slip, boolean water, double slow) {
        double len = Math.sqrt(dirX * dirX + dirZ * dirZ);
        if (len < 1e-6 || input <= 0) return;
        dirX /= len;
        dirZ /= len;
        double power;
        if (water) {
            power = WATER_ACCEL;
        } else if (ground) {
            double f = slip * 0.91;
            double speed = WALK * (sprint ? SPRINT_MUL : 1.0);
            power = speed * 0.16277136 / (f * f * f);
        } else {
            power = sprint ? AIR_ACCEL_SPRINT : AIR_ACCEL;
        }
        // ввод 0.98 по одной клавише, до 1.0 по диагонали
        double mag = Math.min(1.0, input * KEY) * slow;
        m[0] += dirX * power * mag;
        m[1] += dirZ * power * mag;
    }

    /** Прыжок: возвращает новую вертикальную скорость; в спринте добавляет рывок вперёд. */
    static double jump(double[] m, double dirX, double dirZ, boolean sprint) {
        double len = Math.sqrt(dirX * dirX + dirZ * dirZ);
        if (sprint && len > 1e-6) {
            m[0] += dirX / len * SPRINT_JUMP_BOOST;
            m[1] += dirZ / len * SPRINT_JUMP_BOOST;
        }
        return JUMP;
    }

    /** Трение после движения; мелкая скорость обнуляется, как в игре. */
    static void friction(double[] m, boolean ground, double slip, boolean water, boolean lava) {
        double f;
        if (lava) f = LAVA_FRICTION;
        else if (water) f = WATER_FRICTION;
        else f = ground ? slip * 0.91 : AIR_FRICTION;
        m[0] *= f;
        m[1] *= f;
        if (Math.abs(m[0]) < STOP) m[0] = 0;
        if (Math.abs(m[1]) < STOP) m[1] = 0;
    }

    /** Вертикаль за тик: сначала смещение, затем гравитация и сопротивление. */
    static double nextVy(double vy) {
        return (vy - GRAVITY) * DRAG_Y;
    }

    /** Самопроверка математики: java -cp target/classes ru.mcapex.tiertests.VanillaMove */
    public static void main(String[] args) {
        // ходьба и бег по ровной земле до установившейся скорости
        System.out.printf("ходьба  %.4f (ожидаем %.4f)%n", steady(false), WALK_STEADY);
        System.out.printf("спринт  %.4f (ожидаем %.4f)%n", steady(true), SPRINT_STEADY);

        // высота прыжка
        double y = 0, vy = JUMP, top = 0;
        for (int t = 0; t < 40; t++) {
            y += vy;
            vy = nextVy(vy);
            top = Math.max(top, y);
        }
        System.out.printf("высота прыжка %.4f (ожидаем 1.2522)%n", top);

        // длина прыжка в спринте с разбега
        double[] m = {0, 0};
        for (int t = 0; t < 40; t++) {
            accelerate(m, 1, 0, 1, true, true, 0.6, false, 1);
            friction(m, true, 0.6, false, false);
        }
        double x = 0;
        vy = jump(m, 1, 0, true);
        y = 0;
        int air = 0;
        do {
            accelerate(m, 1, 0, 1, false, true, 0.6, false, 1);
            x += m[0];
            friction(m, false, 0.6, false, false);
            y += vy;
            vy = nextVy(vy);
            air++;
        } while (y > 0 && air < 60);
        System.out.printf("прыжок с разбега: %d тиков в воздухе, %.2f блока (ожидаем ~12 тиков, ~4 блока)%n", air, x);
    }

    private static double steady(boolean sprint) {
        double[] m = {0, 0};
        double step = 0;
        for (int t = 0; t < 80; t++) {
            accelerate(m, 1, 0, 1, true, sprint, 0.6, false, 1);
            step = m[0];
            friction(m, true, 0.6, false, false);
        }
        return step;
    }
}
