package ru.mcapex.tiertests;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Fish;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.ThrownPotion;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerPickupItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.util.Vector;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Тренировка с PvP-ботом на карте Waves.
 *
 * Бой идёт в отдельной копии арены (миры botw_1..botw_4, копируются из pr_waves), поэтому настоящие блоки, лава и вода
 * никому не мешают, а дуэли Alley на самой Waves идут своим чередом. Бот - модель игрока из пакетов (Ghost), видна только
 * тренирующемуся. ИИ целиком наш: сближение, стрейф, удары с CPS и точностью, отбрасывание как у игроков, золотые яблоки,
 * а также то, что есть в выбранном ките: лук, удочка, паутина, блоки (стенка, ступени, прокопать путь), лава, вода, зелья.
 */
final class BotDuel implements Listener, CommandExecutor {
    private static final String SOURCE_WORLD = "pr_waves";
    private static final String POOL_PREFIX = "botw_";
    private static final int POOL = 4;
    /** Арена Waves: ровная площадка внутри барьерной клетки, пол на y=69, стоим на y=70. */
    private static final double FLOOR = 70.0;
    private static final double MIN_X = 155375.0, MAX_X = 155463.0, MIN_Z = 155449.0, MAX_Z = 155537.0;
    private static final double CX = 155419.5, PLAYER_Z = 155468.5, BOT_Z = 155486.5;
    private static final int BUILD_MIN_Y = 70, BUILD_MAX_Y = 112;
    private static final String TITLE_KIT = "§d§lБой с ботом";
    private static final String TITLE_LVL = "§d§lБот: уровень";
    private static final String EDITOR = "§d§lРаскладка: ";
    private static final String P = "§dБот: ";
    private static final String EXIT_NAME = "§cВыйти";
    /** Защита железной брони целиком: 15 очков, каждое срезает 4% урона. */
    private static final double ARMOR_FACTOR = 1.0 - 0.04 * 15;

    /* ------------------------------ уровни и киты ------------------------------ */

    /**
     * Пять тиров ботов: от слабого Тир 5 до сильного Тир 1. Параметры подобраны под критерии оценки Apex
     * (блокплейсмент, ротка, мувмент по шкале 1-20).
     * Порядок чисел: ближний бой (reach, cps, точность, скорость, урон) | мувмент (поворот за тик в градусах, задержка реакции в тиках,
     * разброс направления, шанс замереть, интервал стрейфа от-до, шанс прыжка на крит, плавность разгона) |
     * ротка (шанс попасть, частота, осознанность, пауза между бросками, тики до смены на меч, шанс рот-буста/крита, предсказание) |
     * блоки (пауза между постановками, осмысленность, использование кирки, блок-стоп, тики до прорубания паутины).
     */
    static final class Level {
        // КПС по тирам: E 6.5, D 8.5, C 11, B 14, A 17; бот кликает постоянно, пока не занят (удочка, блоки, еда)
        static final Level T5 = new Level(0, 1.0, "§aТир E", "E", "Блоки 3-6 · Ротка 3-6 · Мувмент 6", 2,
                3.1, /* дальность как у игрока */6.5, 0.62, 0.23, 6.0,
                14, 6, 18, 0.004, 16, 38, 0.0, 0.4,
                0.50, 0.30, 0.35, 80, 12, 0.0, 0.0,
                7, 0.12, 0.10, 0.2, 80);
        static final Level T4 = new Level(1, 2.0, "§fТир D", "D", "Блоки 7-10 · Ротка 7-10 · Мувмент 7-10", 3,
                3.1, /* дальность как у игрока */8.5, 0.78, 0.25, 7.5,
                18, 5, 11, 0.002, 12, 30, 0.004, 0.45,
                0.67, 0.55, 0.60, 45, 8, 0.10, 0.4,
                6, 0.55, 0.50, 0.30, 60);
        static final Level T3 = new Level(2, 3.0, "§dТир C", "C", "Блоки 11-14 · Ротка 11-14 · Мувмент 11-15", 4,
                3.1, /* дальность как у игрока */11.0, 0.88, 0.27, 8.5,
                24, 4, 4, 0.0, 9, 24, 0.008, 0.55,
                0.85, 0.75, 0.85, 28, 5, 0.50, 0.7,
                4, 0.85, 0.85, 0.70, 45);
        static final Level T2 = new Level(3, 4.0, "§cТир B", "B", "Блоки 15-20 · Ротка 15-20 · Мувмент 16-20", 4,
                3.1, /* дальность как у игрока */14.0, 0.94, 0.28, 9.5,
                32, 3, 3, 0.003, 6, 13, 0.012, 0.70,
                0.95, 1.0, 1.0, 18, 4, 1.0, 1.0,
                2, 1.0, 1.0, 1.0, 35);
        static final Level T1 = new Level(4, 5.0, "§4Тир A", "A", "Выше шкалы: всё максимум, реакция 150 мс, адаптация, лава и вода", 5,
                3.1, /* дальность как у игрока */17.0, 0.97, 0.29, 10.0,
                40, 3, 1, 0.004, 5, 11, 0.016, 0.8,
                0.97, 1.0, 1.0, 11, 3, 1.0, 1.0,
                2, 1.0, 1.0, 1.0, 28);

        private static final Level[] ALL = {T5, T4, T3, T2, T1};

        static Level[] values() {
            return ALL.clone();
        }

        /** Номер тира (0 - E ... 4 - A); у бесконечного бота всегда 4 (для повторов), настоящая сила хранится в power. */
        final int ord;
        /** Сила: 1 - E, 2 - D, 3 - C, 4 - B, 5 - A, дальше без потолка. У обычных тиров равна номеру. */
        final double power;

        int ordinal() {
            return ord;
        }

        /** Прежняя шкала логики (1..5): E ведёт себя как прежний D (1) ... A (5). У бесконечного бота выше A остаётся 5, дальше растут числа. */
        int idx() {
            return (int) Math.max(1, Math.min(5, Math.round(power)));
        }

        final String title, en, ratings;
        final int gapples;
        final double reach, cps, accuracy, speed, damage;
        final double turn, delay, jitter, stall, strafeMin, strafeMax, critJump, accel;
        final double rodHit, rodFreq, rodAware, rodCd, rodSwap, rodTech, predict;
        final double blockDelay, blockSkill, tool, blockStop, webCut;

        private Level(int ord, double power, String title, String en, String ratings, int gapples,
              double reach, double cps, double accuracy, double speed, double damage,
              double turn, double delay, double jitter, double stall, double strafeMin, double strafeMax, double critJump, double accel,
              double rodHit, double rodFreq, double rodAware, double rodCd, double rodSwap, double rodTech, double predict,
              double blockDelay, double blockSkill, double tool, double blockStop, double webCut) {
            this.ord = ord;
            this.power = power;
            this.title = title;
            this.en = en;
            this.ratings = ratings;
            this.gapples = gapples;
            this.reach = reach;
            this.cps = cps;
            this.accuracy = accuracy;
            this.speed = speed;
            this.damage = damage;
            this.turn = turn;
            this.delay = delay;
            this.jitter = jitter;
            this.stall = stall;
            this.strafeMin = strafeMin;
            this.strafeMax = strafeMax;
            this.critJump = critJump;
            this.accel = accel;
            this.rodHit = rodHit;
            this.rodFreq = rodFreq;
            this.rodAware = rodAware;
            this.rodCd = rodCd;
            this.rodSwap = rodSwap;
            this.rodTech = rodTech;
            this.predict = predict;
            this.blockDelay = blockDelay;
            this.blockSkill = blockSkill;
            this.tool = tool;
            this.blockStop = blockStop;
            this.webCut = webCut;
        }

        /** Тиры E (слабый), D, C, B, A (сильный): латиницей или кириллицей; цифры 5..1 и старые названия тоже понимаем. */
        static Level of(String s) {
            String x = s.toLowerCase().replace("tier", "").replace("тир", "").trim();
            if (x.equals("easy")) x = "e";
            else if (x.equals("normal")) x = "d";
            else if (x.equals("hard")) x = "c";
            else if (x.equals("insane")) x = "b";
            if (x.equals("e") || x.equals("е")) return T5;
            if (x.equals("d") || x.equals("д")) return T4;
            if (x.equals("c") || x.equals("с")) return T3;
            if (x.equals("b") || x.equals("в")) return T2;
            if (x.equals("a") || x.equals("а")) return T1;
            try {
                int n = Integer.parseInt(x.replace("t", ""));
                if (n >= 1 && n <= 5) return values()[5 - n];
            } catch (NumberFormatException ignored) {
            }
            return null;
        }

        /** Параметры одним списком (в порядке конструктора после gapples) для плавного перехода между уровнями. */
        private double[] vec() {
            return new double[]{reach, cps, accuracy, speed, damage, turn, delay, jitter, stall, strafeMin, strafeMax, critJump, accel,
                    rodHit, rodFreq, rodAware, rodCd, rodSwap, rodTech, predict, blockDelay, blockSkill, tool, blockStop, webCut};
        }

        /** Самый слабый «нулевой» бот: сила 0, дальше растёт до E (сила 1). */
        private static final double[] NOVICE = {3.15, 4.0, 0.45, 0.20, 4.5, 10, 6, 28, 0.008, 22, 50, 0.0, 0.3,
                0.3, 0.15, 0.15, 160, 14, 0.0, 0.0, 9, 0.05, 0.05, 0.0, 90};

        /** Название силы для игрока: Новичок, E, D, C, B, A, дальше «A+n». */
        static String label(double x) {
            if (x < 1) return "Новичок";
            if (x >= 5) return x >= 5.05 ? "A+" + String.format("%.1f", x - 5).replace(',', '.') : "A";
            return new String[]{"", "E", "D", "C", "B"}[(int) Math.floor(x)];
        }

        /** Запас здоровья сверх 20 в бесконечном режиме: после силы 6 растёт без предела (по 3 здоровья за единицу силы). */
        static double hpBonus(double x) {
            return x > 6 ? 3.0 * (x - 6) : 0;
        }

        /** Номер бота в бесконечном режиме: каждый следующий сильнее на полшага тира. */
        static int number(double x) {
            return (int) Math.round(2 * x);
        }

        /**
         * Бот произвольной силы x без потолка: 0 - новичок, 1 - E, 2 - D, 3 - C, 4 - B, 5 - A, дальше параметры продолжают расти
         * (КПС, меткость, урон, скорость поворота, скорость реакции и т.д.) и со временем доходят до нечеловеческих значений.
         */
        static Level endless(double x) {
            x = Math.max(0, x);
            double[] a = new double[25];
            int gap;
            if (x <= 5) {
                int lo = (int) Math.floor(x), hi = Math.min(5, lo + 1);
                double f = x - lo;
                double[] v0 = lo == 0 ? NOVICE : ALL[lo - 1].vec(), v1 = ALL[hi - 1].vec();
                if (hi == 0) v1 = NOVICE;
                for (int i = 0; i < a.length; i++) a[i] = v0[i] + (v1[i] - v0[i]) * f;
                gap = (int) Math.round((lo == 0 ? 1 : ALL[lo - 1].gapples) * (1 - f) + ALL[hi - 1].gapples * f);
            } else {
                double d = x - 5;
                a[0] = Math.min(3.5, 3.15 + 0.03 * d);
                a[1] = Math.min(55, 17 + 1.5 * d);
                a[2] = Math.min(0.998, 1 - 0.03 * Math.pow(0.82, d));
                a[3] = Math.min(0.42, 0.29 + 0.012 * d);
                a[4] = Math.min(26, 10 + 0.8 * d);
                a[5] = Math.min(120, 40 + 6 * d);
                a[6] = Math.max(0, 2 - 0.4 * d);
                a[7] = 0;
                a[8] = 0;
                a[9] = Math.max(3, 6 - 0.3 * d);
                a[10] = Math.max(8, 15 - 0.6 * d);
                a[11] = Math.min(0.08, 0.016 + 0.004 * d);
                a[12] = Math.min(1.0, 0.8 + 0.02 * d);
                a[13] = Math.min(0.995, 0.97 + 0.004 * d);
                a[14] = 1;
                a[15] = 1;
                a[16] = Math.max(4, 11 - 0.7 * d);
                a[17] = Math.max(1, 3 - 0.2 * d);
                a[18] = 1;
                a[19] = 1;
                a[20] = Math.max(1, 2 - 0.1 * d);
                a[21] = 1;
                a[22] = 1;
                a[23] = 1;
                a[24] = Math.max(12, 28 - 1.5 * d);
                gap = 5 + (int) (d / 2);
            }
            String col = x < 2 ? "§a" : x < 3 ? "§f" : x < 4 ? "§d" : x < 5 ? "§c" : x < 6 ? "§4" : x < 8 ? "§5" : "§d";
            String title = col + "Бот ур. " + number(x) + " §8(" + label(x) + "§8)";
            return new Level(4, x, title, "∞" + number(x), "Бесконечный режим: сила растёт после каждой вашей победы", gap,
                    a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7], a[8], a[9], a[10], a[11], a[12],
                    a[13], a[14], a[15], a[16], a[17], a[18], a[19], a[20], a[21], a[22], a[23], a[24]);
        }
    }

    enum Kit {
        CLASSIC("§bКлассика", "classic", "классика", Material.DIAMOND_SWORD, true, true, false, false, false, false,
                "§7Меч, лук, удочка и золотые яблоки.", "§7Как обычный кит Classic."),
        COBWEB("§fПаутинки", "cobweb", "паутинки", Material.WEB, true, true, true, true, false, true,
                "§7Меч, лук, удочка, паутина, блоки,", "§7зелья лечения и яблоки."),
        BUILD("§dUHC", "uhc", "uhc", Material.LAVA_BUCKET, true, true, false, true, true, false,
                "§7Меч, лук, удочка, блоки,", "§7вёдра с лавой и водой.");

        final String title, id, ru;
        final Material icon;
        final boolean bow, rod, web, blocks, lava, pots;
        final String[] desc;

        Kit(String title, String id, String ru, Material icon, boolean bow, boolean rod, boolean web, boolean blocks,
            boolean lava, boolean pots, String... desc) {
            this.title = title;
            this.id = id;
            this.ru = ru;
            this.icon = icon;
            this.bow = bow;
            this.rod = rod;
            this.web = web;
            this.blocks = blocks;
            this.lava = lava;
            this.pots = pots;
            this.desc = desc;
        }

        static Kit of(String s) {
            for (Kit k : values()) {
                if (k.id.equalsIgnoreCase(s) || k.ru.equalsIgnoreCase(s) || (k == BUILD && (s.equalsIgnoreCase("build") || s.equalsIgnoreCase("билд")))) return k;
            }
            return null;
        }
    }

    /** Предмет кита: ключ, материал, количество, слот по умолчанию. */
    private static final class KI {
        final String key;
        final Material mat;
        final int amount;
        final short data;
        final int def;

        KI(String key, Material mat, int amount, int data, int def) {
            this.key = key;
            this.mat = mat;
            this.amount = amount;
            this.data = (short) data;
            this.def = def;
        }

        ItemStack stack() {
            return new ItemStack(mat, amount, data);
        }
    }

    private static List<KI> items(Kit k) {
        List<KI> l = new ArrayList<KI>();
        l.add(new KI("sword", Material.DIAMOND_SWORD, 1, 0, 0));
        switch (k) {
            case CLASSIC:
                // как кит Classic в основных дуэлях
                l.add(new KI("bow", Material.BOW, 1, 0, 1));
                l.add(new KI("rod", Material.FISHING_ROD, 1, 0, 2));
                l.add(new KI("apple", Material.GOLDEN_APPLE, 4, 0, 3));
                l.add(new KI("arrows", Material.ARROW, 12, 0, 9));
                break;
            case COBWEB:
                l.add(new KI("bow", Material.BOW, 1, 0, 1));
                l.add(new KI("web", Material.WEB, 16, 0, 2));
                l.add(new KI("blocks", Material.SANDSTONE, 64, 0, 3));
                l.add(new KI("pots", Material.POTION, 4, 8229, 4));
                l.add(new KI("pick", Material.DIAMOND_PICKAXE, 1, 0, 5));
                l.add(new KI("rod", Material.FISHING_ROD, 1, 0, 6));
                l.add(new KI("apple", Material.GOLDEN_APPLE, 2, 0, 7));
                l.add(new KI("arrows", Material.ARROW, 16, 0, 9));
                l.add(new KI("blocks2", Material.SANDSTONE, 64, 0, 10));
                break;
            default:
                l.add(new KI("bow", Material.BOW, 1, 0, 1));
                l.add(new KI("lava", Material.LAVA_BUCKET, 1, 0, 2));
                l.add(new KI("water", Material.WATER_BUCKET, 1, 0, 3));
                l.add(new KI("blocks", Material.SANDSTONE, 64, 0, 4));
                l.add(new KI("rod", Material.FISHING_ROD, 1, 0, 5));
                l.add(new KI("apple", Material.GOLDEN_APPLE, 4, 0, 6));
                l.add(new KI("pick", Material.DIAMOND_PICKAXE, 1, 0, 7));
                l.add(new KI("arrows", Material.ARROW, 16, 0, 9));
                l.add(new KI("lava2", Material.LAVA_BUCKET, 1, 0, 10));
                l.add(new KI("water2", Material.WATER_BUCKET, 1, 0, 11));
                l.add(new KI("blocks2", Material.SANDSTONE, 64, 0, 12));
                break;
        }
        return l;
    }

    private static int kitAmount(Kit kit,Material material){int amount=0;for(KI item:items(kit))if(item.mat==material)amount+=item.amount;return amount;}
    private static ItemStack kitSword(Kit kit){for(KI item:items(kit))if(item.mat.name().endsWith("_SWORD"))return item.stack();throw new IllegalStateException("Bot kit has no sword: "+kit.id);}
    private static ItemStack[] kitArmor(Kit kit){
        boolean diamond=kit==Kit.COBWEB;
        return new ItemStack[]{new ItemStack(diamond?Material.DIAMOND_BOOTS:Material.IRON_BOOTS),new ItemStack(diamond?Material.DIAMOND_LEGGINGS:Material.IRON_LEGGINGS),new ItemStack(diamond?Material.DIAMOND_CHESTPLATE:Material.IRON_CHESTPLATE),new ItemStack(diamond?Material.DIAMOND_HELMET:Material.IRON_HELMET)};
    }
    private void resetBotSupplies(Sess s){
        s.gapplesLeft=kitAmount(s.kit,Material.GOLDEN_APPLE);s.arrows=kitAmount(s.kit,Material.ARROW);
        s.webs=kitAmount(s.kit,Material.WEB);s.blocks=kitAmount(s.kit,Material.SANDSTONE);s.pots=kitAmount(s.kit,Material.POTION);
        s.lavas=kitAmount(s.kit,Material.LAVA_BUCKET);s.waters=kitAmount(s.kit,Material.WATER_BUCKET);s.emptyBuckets=kitAmount(s.kit,Material.BUCKET);
        s.rodLimit=kitAmount(s.kit,Material.FISHING_ROD)*Material.FISHING_ROD.getMaxDurability();s.rodUses=0;
    }

    /* ------------------------------ сессия ------------------------------ */

    /**
     * Техники блокплейсмента из гайда. Операции в системе координат бота: df - вперёд (к игроку), dr - вправо, dh - вверх от клетки бота.
     * Виды: PLACE - поставить блок, BREAK - сломать, SWAY - покачаться влево-вправо за постройкой (n тиков),
     * BOOST - прыжок с ускорением и критами, WAIT - пауза, EXIT - выйти в комбо (давление n тиков).
     */
    private static final int PLACE = 0, BREAK = 1, SWAY = 2, EXIT = 3, BOOST = 4, WAIT = 5;

    private static int[] op(int kind, int df, int dr, int dh, int n) {
        return new int[]{kind, df, dr, dh, n};
    }

    enum Script {
        /** God method: два блока в высоту перед собой, качаемся влево-вправо за ними, потом выходим в комбо. */
        GOD("god method"),
        /** Free build tap: god method без остановки + блок сверху, дальше сразу другая техника (блок-стоп). */
        FREE_TAP("free build tap"),
        /** Middle exit easy: god method + два блока сбоку на уровне второго, ломаем средний и выходим в комбо. */
        EXIT_EASY("middle exit easy"),
        /** Block boosting: столб в 3 блока рядом, блок сбоку на верхнем уровне, прыжок об него с ускорением и критами. */
        BOOST_BLOCK("block boosting"),
        /** Middle exit normal: столб в 3 блока, блоки сбоку и сверху, ломаем центральный блок и прыгаем с ускорением. */
        EXIT_NORMAL("middle exit normal");

        final String title;

        Script(String title) {
            this.title = title;
        }
    }

    private static int[][] ops(Script sc) {
        switch (sc) {
            case GOD:
                return new int[][]{op(PLACE, 1, 0, 0, 0), op(PLACE, 1, 0, 1, 0), op(SWAY, 0, 0, 0, 30), op(EXIT, 0, 0, 0, 30)};
            case FREE_TAP:
                return new int[][]{op(PLACE, 1, 0, 0, 0), op(PLACE, 1, 0, 1, 0), op(PLACE, 1, 0, 2, 0), op(WAIT, 0, 0, 0, 3), op(EXIT, 0, 0, 0, 24)};
            case EXIT_EASY:
                return new int[][]{op(PLACE, 1, 0, 0, 0), op(PLACE, 1, 0, 1, 0), op(PLACE, 1, 1, 1, 0), op(PLACE, 1, -1, 1, 0),
                        op(BREAK, 1, 0, 1, 0), op(BOOST, 0, 0, 0, 0), op(EXIT, 0, 0, 0, 26)};
            case BOOST_BLOCK:
                return new int[][]{op(PLACE, 0, 1, 0, 0), op(PLACE, 0, 1, 1, 0), op(PLACE, 0, 1, 2, 0), op(PLACE, 1, 1, 2, 0),
                        op(BOOST, 0, 0, 0, 0), op(EXIT, 0, 0, 0, 30)};
            default:
                return new int[][]{op(PLACE, 0, 1, 0, 0), op(PLACE, 0, 1, 1, 0), op(PLACE, 0, 1, 2, 0), op(PLACE, 1, 1, 2, 0),
                        op(PLACE, 0, 2, 1, 0), op(PLACE, 0, 2, 0, 0), op(PLACE, 0, 1, 3, 0), op(BREAK, 0, 1, 1, 0), op(BOOST, 0, 0, 0, 0),
                        op(EXIT, 0, 0, 0, 30)};
        }
    }

    /** Этапы предварительного тир-теста: боты от слабого к сильному, на разных китах (блоки проверяем с тира C). */
    private static final Level[] G_LEVELS = {Level.T5, Level.T4, Level.T3, Level.T2, Level.T1};
    private static final Kit[] G_KITS = {Kit.CLASSIC, Kit.CLASSIC, Kit.COBWEB, Kit.BUILD, Kit.COBWEB};
    /** Раундов до победы на этапе. */
    private static final int G_WIN_ROUNDS = 3;

    private static final class Gauntlet {
        int stage;
        Level best;
        /** Раунды за весь тест: выиграно и проиграно (для итоговой доли), счёт на лучшем пройденном этапе. */
        int roundsWon, roundsLost, bestWon, bestLost;
        final StringBuilder log = new StringBuilder();
        final long started = System.currentTimeMillis();
    }

    private static final class ShotEvidence {
        final Arrow arrow;final TacticMemory.Trial trial;
        ShotEvidence(Arrow arrow,TacticMemory.Trial trial){this.arrow=arrow;this.trial=trial;}
    }
    private static final class GroundEvidence {
        final Block block; final TacticMemory.Trial trial; final double taken; int hidden;
        GroundEvidence(Block b,TacticMemory.Trial t,double taken){block=b;trial=t;this.taken=taken;}
    }

    private final class Sess {
        final Player p;
        /** Уровень бота. В бесконечном режиме меняется после каждой вашей победы. */
        Level lv;
        /** Бесконечный режим: бот сильнее после каждой победы игрока, до первого поражения. wins - сколько ботов побеждено, power - сила текущего бота. */
        boolean endless, lastWon, endlessSaved, endlessBest, noTop;
        int wins;
        double power;
        final Kit kit;final ItemStack sword;final ItemStack[] armor;int rodLimit;
        final World world;
        final Ghost bot;
        final Random rnd = new Random();
        final Set<String> placed = new LinkedHashSet<String>();
        double x, y = FLOOR, z, vx, vy, vz, yaw, pitch, mvx, mvz, lastPx, lastPz, pvx, pvz;
        double hp = 20, abs = 0, maxHp = 20;
        int gapplesLeft, hurtTicks, atkCd = 15, strafeDir = 1, strafeT, pause, eatCd, ticks;
        int scoreP, scoreB;
        int swings, hits, combo, bestCombo, crits, retreat, jumpCd, tookHits;
        int actCd, bowCd, rodCd, webCd, lavaCd, waterCd, shieldCd, holdT, webStuck, mineCd;
        int arrows, webs, blocks, lavas, waters, pots;
        /** Идёт питьё или еда: через consumeT тиков бот получит лечение (1 - яблоко, 2 - зелье). */
        int consumeT, consumeType, bowDraw, pressure, detour, rodUses, gotHit, lastGot, stallT, blockT, stopCd;
        double jit;
        boolean inWebNow,webFighting,webCovering;
        int webCoverCd,webCoverBudget;Block webCutBlock;
        /** Горение бота (тики), ломание блока с прогрессом, паттерн обхода для тира C. */
        int fireT, mineLeft, mineTotal, flankStage, flankCd, dodgeT, panicCd, wtapT, blockHitT, lavaSeenT, comboT, comboHits, regenT;
        /** Боубуст бота: план, ожидание возврата стрелы, направление рывка, номера стрел-ускорителей. Воронка из блоков, форс блок-стопа. */
        boolean boostPlan;
        int boostWait, boostCd, funnelCd, forceStop;
        double boostDx, boostDz, pillarBase, pillarX, pillarZ;
        final Set<Integer> boostArrows = new HashSet<Integer>();
        Block mineBlock, flankBlock;
        /** Запись боя для повтора. */
        final BotReplay.Rec rec = new BotReplay.Rec();
        boolean pSwing;
        Material botHand = Material.DIAMOND_SWORD;
        int botSwingSeen;
        /** Исполняемая техника блокплейсмента: операции, текущая, паузы, якорная клетка и оси (вперёд, вправо), таймер покачивания. */
        Script script;
        int[][] scriptOps;
        int scriptIdx, scriptWait, scriptTicks, scriptCd, scriptFail, swayT, stopFollow;
        int ax, ay, az, fxa, fza, rxa, rza;
        /** Предварительный тир-тест: прохождение ботов подряд. null - обычный бой. */
        Gauntlet g;
        int stageResult;   // 1 - этап пройден, -1 - провален, 0 - идёт
        boolean silent;    // закрыть сессию без возврата в лобби (переход между этапами)
        /** Паттерны блокплейсмента: столб (высота), его таймер, паузы для ловушки и срезания стрейфа. */
        int pillarLeft, pillarT, pillarCd, trapCd, cutCd, pillarTicks;
        boolean pillarJump, highGround;
        int barrierN, barrierT, barrierX, barrierY, barrierZ;   // барьер: паутина уже стоит, по бокам достраиваем блоки
        double myWeapon;   // урон меча бота (такой же меч, как у игрока)
        boolean lookAway;  // бежит прочь, отвернувшись от врага
        double barrierLx, barrierLz;
        final double[][] php = new double[8][2];
        double lastFlat, closing;
        org.bukkit.entity.ArmorStand shooter;
        /** Прошлые позиции ваших снарядов: стрела за тик пролетает больше размера бота, проверяем отрезок. */
        final Map<Integer, double[]> prev = new HashMap<Integer, double[]>();
        double lastDmg, dealt, taken;
        boolean sprint, dead, jumped;
        /** Последние позиции бота: игрок бьёт по картинке, устаревшей на пинг. */
        final double[][] hist = new double[8][3];

        /** Человеческие мелочи: ник бота, фаза "усталости" кликов, сдвиг предпочитаемой дистанции, приседание, фраза после раунда. */
        final String nick;
        final String skinUuid;
        final BotSocial.State chat = new BotSocial.State();
        final double phase;
        double distBias;
        int sneakT, antiHeal;
        /** Привыкание к стенам игрока, пауза между учётом, пустые вёдра и поставленные жидкости (x, y, z, тип 1 лава / 2 вода, тик постановки). */
        int wallCount, wallBumpT, emptyBuckets, style, styleT, mistakeCd, blockUseCd, switchCd;
        /** Придуманная ботом постройка: план, шаг, паузы, неудачи, время разгона головой о потолок. */
        BlockPlanner.Plan bp;
        int bpStep, bpWait, bpAge, bpFail, bpCd, hopT, bpReplan;
        double latEma;
        /** Профиль игрока (что он делает в бою), личность бота, уверенность (тильт), учебный режим, предметы лечения у игрока. */
        /** Планировщик боя: оценка размена, намерение, архетип врага; наблюдения за врагом для него. */
        CombatBrain brain;
        /** Человеческий ввод: прицел, клики, провалы внимания, пинг (задержка видимой картинки в тиках). */
        HumanInput.Aim aim = new HumanInput.Aim();
        final HumanMovement.Keyboard keyboard=new HumanMovement.Keyboard();
        final HumanMovement.Recovery recovery=new HumanMovement.Recovery();
        final TacticMemory memory=new TacticMemory();
        final Map<Integer,ShotEvidence> shotEvidence=new HashMap<Integer,ShotEvidence>();
        final List<GroundEvidence> groundEvidence=new ArrayList<GroundEvidence>();
        HumanInput.Click clicks;
        int lapseT, nextLapse, pingTicks, rodFollow, spacingT, spacingCd;
        double lapseWant;
        final CombatBrain.Obs obs = new CombatBrain.Obs();
        double closeEma = 0.5;
        int flips, lastLatSign;
        CombatBrain.Intent lastIntent;
        int pBlocks, pRods, pBows, pHeals, pSwings, persona, pHealItems;
        double pvy, lastPy, tilt;
        final Map<String, Integer> decisions = new java.util.LinkedHashMap<String, Integer>();
        // куда бот смотрит, пока ставит блок, и сколько тиков осталось смотреть; сколько тиков ждёт доворота; реакция на паутину
        int lookT, bpAlign, webTotal;
        double webProg;
        double lookX, lookY, lookZ;
        String drill;
        double[] prior;
        final List<int[]> fluids = new ArrayList<int[]>();

        Sess(Player p, Level lv, Kit kit, World world) {
            this.p = p;
            this.lv = lv;
            this.kit = kit;this.sword=kitSword(kit);this.armor=kitArmor(kit);
            this.world = world;
            BotSocial.Identity identity = social.pick(p);
            this.nick = identity.name;
            this.skinUuid = identity.skinUuid;
            this.phase = rnd.nextDouble() * Math.PI * 2;
            this.bot = new Ghost(plugin, p, world, nick, skinUuid);
        }
    }

    private final JavaPlugin plugin;
    private BotSocial social;
    private final java.util.function.Consumer<Player> toHub;
    private final Map<UUID, Sess> sessions = new HashMap<UUID, Sess>();
    private final Map<String, Sess> byWorld = new HashMap<String, Sess>();
    private final Map<UUID, Kit> pending = new HashMap<UUID, Kit>();
    private final Set<String> prepared = new HashSet<String>();

    BotDuel(JavaPlugin plugin, java.util.function.Consumer<Player> toHub) {
        this.plugin = plugin;
        this.toHub = toHub;
    }

    void start() {
        social = new BotSocial(plugin);
        Bukkit.getPluginManager().registerEvents(this, plugin);
        plugin.getCommand("bot").setExecutor(this);
        plugin.getCommand("pretier").setExecutor(this);
        Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            public void run() {
                tick();
            }
        }, 1L, 1L);
    }

    void stop() {
        for (Sess s : new ArrayList<Sess>(sessions.values())) end(s, false);
        for (Watch w : new ArrayList<Watch>(watchers.values())) endWatch(w, false);
    }

    boolean active(Player p) {
        return sessions.containsKey(p.getUniqueId()) || watchers.containsKey(p.getUniqueId());
    }

    /* ------------------------------ миры ------------------------------ */

    /** Свободная копия арены; при первом использовании после запуска сервера копируем заново (чистая карта). */
    private World acquireWorld() {
        for (int i = 1; i <= POOL; i++) {
            String name = POOL_PREFIX + i;
            if (byWorld.containsKey(name) || watchWorlds.contains(name)) continue;
            World w = Bukkit.getWorld(name);
            if (w == null) {
                w = createWorld(name);
                if (w == null) continue;
            } else {
                clearBox(w);   // каждый бой начинается на чистой арене, даже если прошлый закончился аварийно
            }
            prepared.add(name);
            return w;
        }
        return null;
    }

    private World createWorld(String name) {
        try {
            File base = Bukkit.getWorldContainer();
            File src = new File(base, SOURCE_WORLD);
            File dst = new File(base, name);
            if (dst.exists()) deleteDir(dst);
            new File(dst, "region").mkdirs();
            Files.copy(new File(src, "level.dat").toPath(), new File(dst, "level.dat").toPath(), StandardCopyOption.REPLACE_EXISTING);
            File[] regions = new File(src, "region").listFiles();
            if (regions != null) {
                for (File f : regions) {
                    if (f.getName().startsWith("r.303.")) {
                        Files.copy(f.toPath(), new File(new File(dst, "region"), f.getName()).toPath(), StandardCopyOption.REPLACE_EXISTING);
                    }
                }
            }
            World w = Bukkit.createWorld(new WorldCreator(name));
            if (w == null) return null;
            w.setKeepSpawnInMemory(false);
            w.setSpawnFlags(false, false);
            w.setAutoSave(false);
            w.setGameRuleValue("doMobSpawning", "false");
            w.setGameRuleValue("doDaylightCycle", "false");
            w.setGameRuleValue("doFireTick", "false");
            w.setGameRuleValue("mobGriefing", "false");
            w.setTime(6000L);
            w.setStorm(false);
            w.setSpawnLocation((int) CX, (int) FLOOR, (int) PLAYER_Z);
            clearBox(w);
            return w;
        } catch (Throwable t) {
            plugin.getLogger().warning("BotDuel: не удалось создать мир " + name + ": " + t);
            return null;
        }
    }

    private void deleteDir(File d) {
        File[] fs = d.listFiles();
        if (fs != null) {
            for (File f : fs) {
                if (f.isDirectory()) deleteDir(f);
                else f.delete();
            }
        }
        d.delete();
    }

    /** Убрать всё лишнее внутри клетки выше пола (остатки матчей в исходной карте). Барьеры (166) оставляем. */
    private void clearBox(World w) {
        for (int cx = 155372 >> 4; cx <= 155466 >> 4; cx++) {
            for (int cz = 155446 >> 4; cz <= 155540 >> 4; cz++) w.loadChunk(cx, cz, true);
        }
        for (int y = 70; y <= 120; y++) {
            for (int x = 155372; x <= 155466; x++) {
                for (int z = 155446; z <= 155540; z++) {
                    int id = w.getBlockTypeIdAt(x, y, z);
                    if (id != 0 && id != 166) w.getBlockAt(x, y, z).setTypeIdAndData(0, (byte) 0, false);
                }
            }
        }
    }

    /* ------------------------------ меню ------------------------------ */

    void open(Player p) {
        Inventory inv = Bukkit.createInventory(null, 27, TITLE_KIT);
        for (int i = 0; i < 27; i++) inv.setItem(i, glass(i % 2 == 0 ? 1 : 4));
        int[] slots = {11, 13, 15};
        Kit[] ks = Kit.values();
        for (int i = 0; i < ks.length; i++) {
            Kit k = ks[i];
            List<String> lore = new ArrayList<String>(Arrays.asList(k.desc));
            lore.add("");
            lore.add("§fНажмите, чтобы выбрать");
            inv.setItem(slots[i], item(k.icon, 0, "§l" + k.title, lore.toArray(new String[0])));
        }
        inv.setItem(18, item(Material.NETHER_STAR, 0, "§d§lПредварительный тир-тест",
                "§7Боты от тира E до A подряд.", "§7По результату получите", "§7предварительный тир.", "", "§fНажмите, чтобы начать"));
        inv.setItem(26, item(Material.BOOK, 0, "§d§lМои повторы", "§7Последние бои с ботами:", "§7смотрите со всех сторон.", "", "§fНажмите, чтобы открыть"));
        List<String> topLore = new ArrayList<String>(Arrays.asList("§7Слабый бот, который становится", "§7сильнее после каждой вашей победы.", "§7Потолка силы нет.", "", "§dЛучшие:"));
        List<String> top3 = endlessTop(3, null, null);
        if (top3.isEmpty()) topLore.add("§8пока никого");
        else topLore.addAll(top3);
        topLore.add("");
        topLore.add("§fНажмите, чтобы начать §8(топ: /bot top)");
        inv.setItem(24, item(Material.DRAGON_EGG, 0, "§5§lБесконечный бот", topLore.toArray(new String[0])));
        inv.setItem(22, item(Material.BARRIER, 0, EXIT_NAME, "§7Закрыть меню."));
        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.CHEST_OPEN, 0.6f, 1.4f);
    }

    private void openLevels(Player p, Kit kit) {
        pending.put(p.getUniqueId(), kit);
        Inventory inv = Bukkit.createInventory(null, 27, TITLE_LVL);
        for (int i = 0; i < 27; i++) inv.setItem(i, glass(i % 2 == 0 ? 1 : 4));
        Level[] ls = Level.values();
        int[] slots = {10, 11, 13, 15, 16};
        Material[] icons = {Material.WOOD_SWORD, Material.STONE_SWORD, Material.IRON_SWORD, Material.DIAMOND_SWORD, Material.GOLD_SWORD};
        String[] hint = {
                "§7Новичок: путается и часто промахивается.", "§7Знает основы, действует нечётко.",
                "§7Уверенный игрок, понимает бой.", "§7Сильный игрок: быстрый и точный.",
                "§7Почти идеальный соперник."};
        for (int i = 0; i < ls.length; i++) {
            Level l = ls[i];
            inv.setItem(slots[i], item(icons[i], 0, l.title, hint[i], "",
                    "§7Кит: " + kit.title,
                    "§8" + l.ratings,
                    "§7Скорость ударов: §f" + (int) l.cps + " §7в секунду",
                    "§7Точность: §f" + (int) (l.accuracy * 100) + "%", "",
                    "§fНажмите, чтобы начать"));
        }
        inv.setItem(18, item(Material.ARROW, 0, "§7Назад", "§7К выбору кита."));
        inv.setItem(22, item(Material.CHEST, 0, "§d§lРаскладка кита", "§7Расставьте предметы кита", "§7по своим слотам.", "", "§fНажмите, чтобы открыть"));
        inv.setItem(26, item(Material.BARRIER, 0, EXIT_NAME, "§7Закрыть меню."));
        p.openInventory(inv);
    }

    private ItemStack glass(int data) {
        ItemStack it = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) data);
        ItemMeta im = it.getItemMeta();
        im.setDisplayName(" ");
        it.setItemMeta(im);
        return it;
    }

    private ItemStack item(Material m, int data, String name, String... lore) {
        ItemStack it = new ItemStack(m, 1, (short) data);
        ItemMeta im = it.getItemMeta();
        im.setDisplayName(name);
        if (lore.length > 0) im.setLore(Arrays.asList(lore));
        it.setItemMeta(im);
        return it;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        final Player p = (Player) e.getWhoClicked();
        String title = e.getInventory() == null ? null : e.getInventory().getTitle();
        if (TITLE_KIT.equals(title) || TITLE_LVL.equals(title)) {
            e.setCancelled(true);
            if (e.getClickedInventory() == null || e.getClickedInventory() != e.getInventory()) return;
            int raw = e.getRawSlot();
            if (TITLE_KIT.equals(title)) {
                int[] slots = {11, 13, 15};
                for (int i = 0; i < slots.length; i++) {
                    if (slots[i] == raw) {
                        final Kit k = Kit.values()[i];
                        p.playSound(p.getLocation(), Sound.CLICK, 0.7f, 1.6f);
                        Bukkit.getScheduler().runTask(plugin, new Runnable() {
                            public void run() {
                                openLevels(p, k);
                            }
                        });
                        return;
                    }
                }
                if (raw == 22) p.closeInventory();
                else if (raw == 18 || raw == 26 || raw == 24) {
                    final String cmd = raw == 18 ? "pretier" : raw == 24 ? "bot endless" : "bot replays";
                    p.closeInventory();
                    Bukkit.getScheduler().runTask(plugin, new Runnable() {
                        public void run() {
                            p.performCommand(cmd);
                        }
                    });
                }
            } else {
                final Kit kit = pending.containsKey(p.getUniqueId()) ? pending.get(p.getUniqueId()) : Kit.CLASSIC;
                int[] slots = {10, 11, 13, 15, 16};
                for (int i = 0; i < slots.length; i++) {
                    if (slots[i] == raw) {
                        final Level lv = Level.values()[i];
                        p.playSound(p.getLocation(), Sound.CLICK, 0.7f, 1.6f);
                        p.closeInventory();
                        Bukkit.getScheduler().runTask(plugin, new Runnable() {
                            public void run() {
                                join(p, kit, lv);
                            }
                        });
                        return;
                    }
                }
                if (raw == 18) {
                    Bukkit.getScheduler().runTask(plugin, new Runnable() {
                        public void run() {
                            open(p);
                        }
                    });
                } else if (raw == 22) {
                    p.closeInventory();
                    Bukkit.getScheduler().runTask(plugin, new Runnable() {
                        public void run() {
                            openEditor(p, kit);
                        }
                    });
                } else if (raw == 26) p.closeInventory();
            }
            return;
        }
        // в бою можно переставлять предметы хотбара, но не трогать броню
        if (active(p) && e.getSlotType() == org.bukkit.event.inventory.InventoryType.SlotType.ARMOR) e.setCancelled(true);
    }

    /* ------------------------------ вход и выход ------------------------------ */

    private boolean busyInAlley(Player p) {
        try {
            dev.revere.alley.core.profile.Profile pr = dev.revere.alley.AlleyPlugin.getInstance()
                    .getService(dev.revere.alley.core.profile.ProfileService.class).getProfile(p.getUniqueId());
            return pr != null && pr.getState() != dev.revere.alley.core.profile.enums.ProfileState.LOBBY;
        } catch (Throwable t) {
            return false;
        }
    }

    void join(Player p, Kit kit, Level lv) {
        begin(p, kit, lv, null);
    }

    private void begin(Player p, Kit kit, Level lv, Gauntlet g) {
        Sess old = sessions.get(p.getUniqueId());
        if (old != null) {
            old.silent = g != null;   // между этапами теста игрока в лобби не возвращаем
            end(old, false);
        }
        if (busyInAlley(p)) {
            p.sendMessage("§cСначала выйдите из очереди или матча: §f/l");
            return;
        }
        if (SOURCE_WORLD != null && Bukkit.getWorld(SOURCE_WORLD) == null) {
            p.sendMessage("§cКарта Waves сейчас недоступна.");
            return;
        }
        World w = acquireWorld();
        if (w == null) {
            p.sendMessage("§cВсе арены для боёв с ботами заняты, зайдите чуть позже.");
            return;
        }
        if (plugin instanceof ApexTierTests) {
            ((ApexTierTests) plugin).fastBridge().leave(p);
        }
        Sess s = new Sess(p, lv, kit, w);
        s.g = g;
        s.rec.nick = p.getName();
        s.rec.botNick = s.nick;
        s.rec.botSkinUuid = s.skinUuid;
        s.rec.uuid = p.getUniqueId();
        s.rec.kitOrd = kit.ordinal();
        s.rec.levelOrd = lv.ordinal();
        s.rec.label = g == null ? "" : "тир-тест, этап " + (g.stage + 1);
        sessions.put(p.getUniqueId(), s);
        byWorld.put(w.getName(), s);
        s.gapplesLeft = kitAmount(s.kit,Material.GOLDEN_APPLE);
        s.brain = new CombatBrain(Math.min(1.9, lv.cps * lv.accuracy / 9.0));
        s.clicks = new HumanInput.Click(HumanInput.styleFor(lv.idx(), s.rnd));
        s.pingTicks = lv.idx() <= 2 ? s.rnd.nextInt(3) + 1 : s.rnd.nextInt(2 + (lv.idx() >= 4 ? 0 : 1));   // у слабых пинг хуже: 1-3 тика, у сильных 0-1
        s.nextLapse = 120 + s.rnd.nextInt(200);
        s.prior = PROFILES.get(p.getUniqueId());
        s.drill = pendingDrill.remove(p.getUniqueId());
        Double startPower = pendingEndless.remove(p.getUniqueId());
        if (startPower != null) {
            s.endless = true;
            s.power = startPower;
            s.noTop = startPower > 0.5;   // тестовый старт с высокого уровня в топ не идёт
            s.lv = Level.endless(s.power);
            s.brain = new CombatBrain(Math.min(1.9, s.lv.cps * s.lv.accuracy / 9.0));
            s.gapplesLeft = kitAmount(s.kit,Material.GOLDEN_APPLE);
        }
        // личность бота: в каждом бою свой характер
        double pr = s.rnd.nextDouble();
        s.persona = s.drill != null ? 0 : (pr < 0.4 ? 0 : pr < 0.6 ? 1 : pr < 0.75 ? 2 : (pr < 0.85 && kit.bow) ? 3 : kit.blocks ? 4 : 0);
        if (s.prior != null) s.wallCount = (int) Math.round(Math.min(10, s.prior[0]) / 3.0);   // знает, что вы любите блоки
        p.setGameMode(GameMode.SURVIVAL);
        p.setAllowFlight(false);
        p.setFlying(false);
        p.closeInventory();
        resetRound(s, true);
        p.sendMessage(P + "§7Тренировочный бот: §f" + s.nick + "§7. Его чат: §f/bot chat off");
        say(s, BotSocial.Event.HELLO, true);
        if (g == null) {
            if (s.endless) {
                p.sendMessage(P + "§5Бесконечный бот. §7Кит " + kit.title + "§7. Бот слабый, но после каждой вашей победы становится сильнее, потолка нет. "
                        + "Первое поражение завершает забег, результат идёт в топ: §f/bot top§7. Выход: §f/l");
                PracticeMenu.title(p, "§5§lБесконечный бот", s.lv.title, 5, 40, 10);
            } else {
                p.sendMessage(P + "§7кит " + kit.title + "§7, уровень " + lv.title + "§7. Выход: §f/leave §7(или §f/l§7).");
            }
            FbHud.actionBar(p, "§7Бой с ботом: " + kit.title + " §8| " + s.lv.title);
        } else {
            p.sendMessage(P + "§dТир-тест, этап §f" + (g.stage + 1) + "§7/§f" + G_LEVELS.length + "§7: бот " + lv.title + "§7, кит " + kit.title
                    + "§7. До §f" + G_WIN_ROUNDS + " §7побед в раундах.");
            PracticeMenu.title(p, "§d§lЭтап " + (g.stage + 1), lv.title + " §8• " + kit.title, 5, 40, 10);
        }
    }

    // ------------------------------ книжка /pretier ------------------------------

    private static com.google.gson.JsonObject bt(String text, String color, boolean bold, String cmd) {
        com.google.gson.JsonObject o = new com.google.gson.JsonObject();
        o.addProperty("text", text);
        if (color != null) o.addProperty("color", color);
        if (bold) o.addProperty("bold", true);
        if (cmd != null) {
            com.google.gson.JsonObject ce = new com.google.gson.JsonObject();
            ce.addProperty("action", "run_command");
            ce.addProperty("value", cmd);
            o.add("clickEvent", ce);
        }
        return o;
    }

    private static String bookPage(com.google.gson.JsonObject... parts) {
        com.google.gson.JsonObject root = new com.google.gson.JsonObject();
        root.addProperty("text", "");
        com.google.gson.JsonArray extra = new com.google.gson.JsonArray();
        for (com.google.gson.JsonObject o : parts) extra.add(o);
        root.add("extra", extra);
        return root.toString();
    }

    /** Книжка предварительного тир-теста: что это, как проходит, напоминание и кнопки раскладки китов. Клики работают в клиентах 1.8+. */
    void openPretierBook(Player p) {
        List<String> pages = new ArrayList<String>();
        pages.add(bookPage(
                bt("Предварительный\nтир-тест\n\n", "gold", true, null),
                bt("Быстрая проверка уровня на ботах: тестер сразу видит, с чего с тобой начинать.\n\n", "black", false, null),
                bt("Как проходит:\n", "dark_red", true, null),
                bt("• 5 этапов подряд, боты от E до A\n• на каждом нужно выиграть " + G_WIN_ROUNDS + " раунда раньше бота\n"
                        + "• киты: Классика, Паутина, UHC\n• проиграл этап — тест окончен", "black", false, null)));
        pages.add(bookPage(
                bt("Итог\n\n", "gold", true, null),
                bt("Твой тир — это последний бот, которого ты победил.\n\n", "black", false, null),
                bt("Результат и повторы боёв сохраняются, тестеры могут их посмотреть: ", "black", false, null),
                bt("/pretier replays", "dark_aqua", false, null),
                bt("\n\nВыйти из боя в любой момент: ", "black", false, null),
                bt("/l", "dark_aqua", false, null)));
        pages.add(bookPage(
                bt("Напоминание\n\n", "dark_red", true, null),
                bt("• Тест нельзя поставить на паузу\n• Играй так, как играешь обычно: тест оценивает именно это\n"
                        + "• Раскладка предметов запоминается отдельно для каждого кита — настрой её до начала\n\n", "black", false, null),
                bt("Раскладка кита:\n", "gold", true, null),
                bt("[Классика]\n", "dark_aqua", false, "/bot kit classic"),
                bt("[Паутина]\n", "dark_aqua", false, "/bot kit cobweb"),
                bt("[UHC]\n", "dark_aqua", false, "/bot kit uhc")));
        pages.add(bookPage(
                bt("Готов?\n\n", "gold", true, null),
                bt("Когда будешь готов, жми кнопку. Первый бот — самый слабый.\n\n", "black", false, null),
                bt("[ НАЧАТЬ ТЕСТ ]\n\n", "dark_green", true, "/pretier start"),
                bt("Эту книжку можно открыть снова командой ", "black", false, null),
                bt("/pretier", "dark_aqua", false, null)));
        try {
            net.minecraft.server.v1_8_R3.NBTTagCompound tag = new net.minecraft.server.v1_8_R3.NBTTagCompound();
            tag.setString("title", "Предтир");
            tag.setString("author", "APEX");
            net.minecraft.server.v1_8_R3.NBTTagList list = new net.minecraft.server.v1_8_R3.NBTTagList();
            for (String pg : pages) list.add(new net.minecraft.server.v1_8_R3.NBTTagString(pg));
            tag.set("pages", list);
            net.minecraft.server.v1_8_R3.ItemStack book = org.bukkit.craftbukkit.v1_8_R3.inventory.CraftItemStack.asNMSCopy(new ItemStack(Material.WRITTEN_BOOK));
            book.setTag(tag);
            net.minecraft.server.v1_8_R3.EntityPlayer ep = ((org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer) p).getHandle();
            int slot = p.getInventory().getHeldItemSlot();
            // книга подставляется только клиенту (пакетами), инвентарь на сервере не меняется
            ep.playerConnection.sendPacket(new net.minecraft.server.v1_8_R3.PacketPlayOutSetSlot(0, 36 + slot, book));
            ep.playerConnection.sendPacket(new net.minecraft.server.v1_8_R3.PacketPlayOutCustomPayload("MC|BOpen",
                    new net.minecraft.server.v1_8_R3.PacketDataSerializer(io.netty.buffer.Unpooled.buffer())));
            ep.playerConnection.sendPacket(new net.minecraft.server.v1_8_R3.PacketPlayOutSetSlot(0, 36 + slot,
                    org.bukkit.craftbukkit.v1_8_R3.inventory.CraftItemStack.asNMSCopy(p.getInventory().getItem(slot))));
        } catch (Throwable t) {
            p.sendMessage(P + "§7Предварительный тир-тест: бои с ботами E→A, до " + G_WIN_ROUNDS + " побед в раундах на этапе. Раскладка: §f/bot kit <кит>§7. Начать: §f/pretier start");
        }
    }

    /** Предварительный тир-тест: бои с ботами подряд, результат - последний побеждённый тир. */
    void startGauntlet(Player p) {
        Gauntlet g = new Gauntlet();
        p.sendMessage(P + "§dПредварительный тир-тест. §7Вас ждут боты от §aE §7до §4A§7: на каждом этапе нужно выиграть "
                + G_WIN_ROUNDS + " раунда раньше бота. Проиграли этап - тест окончен, тир = последний пройденный бот.");
        begin(p, G_KITS[0], G_LEVELS[0], g);
    }

    private void end(Sess s, boolean toLobby) {
        cancelEvidence(s);
        logDecisions(s);
        sessions.remove(s.p.getUniqueId());
        byWorld.remove(s.world.getName());
        s.bot.remove();
        saveRec(s);
        saveProfile(s);
        cleanWorld(s);
        if (s.endless) saveEndless(s);   // результат забега в топ сохраняем всегда: и при поражении, и при выходе
        Player p = s.p;
        if (!p.isOnline()) return;
        p.removePotionEffect(org.bukkit.potion.PotionEffectType.ABSORPTION);
        p.removePotionEffect(org.bukkit.potion.PotionEffectType.REGENERATION);
        try {
            if (s.silent) {
                // переход на следующий этап: в лобби не возвращаем
            } else if (toLobby) {
                toHub.accept(p);
                if (s.endless) endlessSummary(s);
                else if (s.g == null) summary(s);
                else p.sendMessage(P + "§7тир-тест прерван, результат не засчитан.");
            } else if (p.getWorld().equals(s.world)) {
                toHub.accept(p);
            }
        } catch (Throwable t) {
            plugin.getLogger().warning("BotDuel: не удалось вернуть игрока в лобби: " + t);
        }
    }

    /* ------------------------------ бесконечный режим ------------------------------ */

    /** Победа над ботом: следующий бот сильнее на полшага тира. Потолка нет: параметры растут дальше уровня A. */
    private void advanceEndless(Sess s) {
        s.wins++;
        s.power += 0.5;
        s.lv = Level.endless(s.power);
        s.brain = new CombatBrain(Math.min(1.9, s.lv.cps * s.lv.accuracy / 9.0));
        s.clicks = new HumanInput.Click(HumanInput.styleFor(s.lv.idx(), s.rnd));
        s.pingTicks = s.lv.idx() <= 2 ? s.rnd.nextInt(3) + 1 : s.rnd.nextInt(2 + (s.lv.idx() >= 4 ? 0 : 1));
        s.tilt = 0;
        s.p.sendMessage(P + "§aПобеда! §7Следующий бот: " + s.lv.title + (Level.hpBonus(s.power) > 0 ? " §8(здоровье " + (int) (20 + Level.hpBonus(s.power)) + ")" : ""));
        PracticeMenu.title(s.p, "§a§lПобеда, бот побеждён: " + s.wins, "§7Дальше: " + s.lv.title, 3, 40, 10);
        trace(s, "бесконечный режим: бот ур. " + Level.number(s.power));
    }

    private File endlessFile() {
        return new File(plugin.getDataFolder(), "endless.yml");
    }

    /** Сохранить результат забега в топ: лучший результат игрока (сколько ботов побеждено подряд). */
    private void saveEndless(Sess s) {
        if (s.endlessSaved || s.noTop) return;
        s.endlessSaved = true;
        try {
            File f = endlessFile();
            YamlConfiguration c = YamlConfiguration.loadConfiguration(f);
            String k = "players." + s.p.getUniqueId();
            int old = c.getInt(k + ".best", 0);
            c.set(k + ".nick", s.p.getName());
            c.set(k + ".runs", c.getInt(k + ".runs", 0) + 1);
            if (s.wins > old) {
                c.set(k + ".best", s.wins);
                c.set(k + ".kit", s.kit.id);
                c.set(k + ".when", System.currentTimeMillis());
                s.endlessBest = true;
            }
            c.save(f);
        } catch (Exception ex) {
            plugin.getLogger().warning("endless.yml: " + ex);
        }
    }

    /** Строки топа: ник, сколько ботов побеждено, сила последнего побеждённого и кит. */
    private List<String> endlessTop(int n, UUID mine, int[] myRank) {
        YamlConfiguration c = YamlConfiguration.loadConfiguration(endlessFile());
        List<String[]> rows = new ArrayList<String[]>();
        if (c.getConfigurationSection("players") != null) {
            for (String id : c.getConfigurationSection("players").getKeys(false)) {
                String k = "players." + id;
                int best = c.getInt(k + ".best", 0);
                if (best <= 0) continue;
                rows.add(new String[]{id, c.getString(k + ".nick", "?"), String.valueOf(best), c.getString(k + ".kit", ""), String.valueOf(c.getLong(k + ".when", 0))});
            }
        }
        java.util.Collections.sort(rows, new java.util.Comparator<String[]>() {
            public int compare(String[] a, String[] b) {
                int d = Integer.parseInt(b[2]) - Integer.parseInt(a[2]);
                return d != 0 ? d : Long.compare(Long.parseLong(a[4]), Long.parseLong(b[4]));   // при равенстве выше тот, кто дошёл раньше
            }
        });
        List<String> out = new ArrayList<String>();
        for (int i = 0; i < rows.size(); i++) {
            String[] r = rows.get(i);
            if (mine != null && r[0].equals(mine.toString()) && myRank != null) myRank[0] = i + 1;
            if (i >= n) continue;
            int best = Integer.parseInt(r[2]);
            Kit kit = Kit.of(r[3]);
            String medal = i == 0 ? "§d§l" : i == 1 ? "§f§l" : i == 2 ? "§c§l" : "§7";
            out.add(medal + (i + 1) + ". §f" + r[1] + " §8| §7побеждён бот ур. §f" + best + " §8(" + Level.label(best / 2.0) + "§8)"
                    + (kit == null ? "" : " §8| " + kit.title));
        }
        return out;
    }

    private void endlessSummary(Sess s) {
        Player p = s.p;
        int[] rank = {0};
        List<String> top = endlessTop(10, p.getUniqueId(), rank);
        String line = "§8§m                                        ";
        p.sendMessage(line);
        p.sendMessage("§5§l  БЕСКОНЕЧНЫЙ БОТ §7— забег окончен");
        p.sendMessage("§7Побеждено ботов: §a" + s.wins + (s.wins > 0 ? " §8(последний: " + Level.endless(0.5 * s.wins).title + "§8)" : ""));
        p.sendMessage("§7Вас остановил: " + s.lv.title);
        if (s.noTop) {
            p.sendMessage("§8Тестовый забег со стартом выше первого бота: в топ не идёт.");
        } else p.sendMessage(s.endlessBest ? "§a§lНовый личный рекорд!" + (rank[0] > 0 ? " §7Место в топе: §f#" + rank[0] : "")
                : "§7Ваш рекорд ещё выше" + (rank[0] > 0 ? "; место в топе: §f#" + rank[0] : ""));
        p.sendMessage("§dТоп бесконечного бота:");
        for (String t : top.subList(0, Math.min(5, top.size()))) p.sendMessage("  " + t);
        p.sendMessage("§8Полный топ: §f/bot top §8| §7ещё раз: §f/bot endless");
        p.sendMessage(line);
        if (s.endlessBest && rank[0] > 0 && rank[0] <= 3 && s.wins >= 3) {
            Bukkit.broadcastMessage(P + "§d" + p.getName() + " §7в топ-" + rank[0] + " бесконечного бота: побеждён бот ур. §f" + s.wins
                    + " §8(" + Level.label(s.wins / 2.0) + "§8)");
        }
    }

    /** Этап теста решён: либо следующий бот, либо итог. */
    private void stageEnd(Sess s) {
        Gauntlet g = s.g;
        Player p = s.p;
        // этап пройден только если игрок выиграл БОЛЬШИНСТВО раундов серии: 3 победы раньше, чем бот выиграет 3
        // (минимум 60% раундов), то есть двумя везучими раундами тир не получить
        boolean passed = s.scoreP >= G_WIN_ROUNDS && s.scoreP > s.scoreB;
        g.roundsWon += s.scoreP;
        g.roundsLost += s.scoreB;
        g.log.append(s.lv.en).append(passed ? "✓" : "✗").append(' ').append(s.scoreP).append(':').append(s.scoreB).append("  ");
        if (passed) {
            g.best = s.lv;
            g.bestWon = s.scoreP;
            g.bestLost = s.scoreB;
        }
        if (passed && g.stage + 1 < G_LEVELS.length) {
            g.stage++;
            PracticeMenu.title(p, "§a§lЭтап пройден", "§7Дальше: " + G_LEVELS[g.stage].title, 5, 30, 10);
            begin(p, G_KITS[g.stage], G_LEVELS[g.stage], g);
            return;
        }
        finishGauntlet(s);
    }

    private final YamlConfiguration prelimCfg(boolean reload) {
        File f = new File(plugin.getDataFolder(), "prelim.yml");
        return YamlConfiguration.loadConfiguration(f);
    }

    /** Итог теста: тир = последний побеждённый бот. Сохраняем, показываем и отправляем на сайт (если там есть приём). */
    private void finishGauntlet(Sess s) {
        Gauntlet g = s.g;
        Player p = s.p;
        final String tier = g.best == null ? "" : g.best.en;
        s.silent = true;
        end(s, false);
        try {
            toHub.accept(p);
        } catch (Throwable ignored) {
        }
        long sec = (System.currentTimeMillis() - g.started) / 1000;
        try {
            File f = new File(plugin.getDataFolder(), "prelim.yml");
            YamlConfiguration c = YamlConfiguration.loadConfiguration(f);
            c.set(p.getUniqueId() + ".nick", p.getName());
            c.set(p.getUniqueId() + ".tier", tier);
            c.set(p.getUniqueId() + ".stages", g.log.toString().trim());
            c.set(p.getUniqueId() + ".when", System.currentTimeMillis());
            c.save(f);
        } catch (IOException ex) {
            plugin.getLogger().warning("prelim.yml: " + ex);
        }
        String line = "§8§m                                        ";
        p.sendMessage(line);
        p.sendMessage("§d§l  ПРЕДВАРИТЕЛЬНЫЙ ТИР: " + (tier.isEmpty() ? "§7не определён" : g.best.title));
        p.sendMessage("§7Этапы: §f" + g.log.toString().trim());
        int total = g.roundsWon + g.roundsLost;
        if (total > 0) {
            p.sendMessage("§7Раундов выиграно: §f" + g.roundsWon + " §7из §f" + total + " §8(§f" + Math.round(100.0 * g.roundsWon / total) + "%§8)"
                    + (!tier.isEmpty() && g.bestLost >= G_WIN_ROUNDS - 1 ? " §8| §fтир на грани: лучший этап пройден с минимальным перевесом" : ""));
        }
        p.sendMessage("§7Время теста: §f" + (sec / 60) + ":" + (sec % 60 < 10 ? "0" : "") + (sec % 60)
                + (tier.isEmpty() ? " §8| §7Не победили даже бота E, потренируйтесь в §f/bot" : " §8| §7Это предварительная оценка, финальный тир ставит тестер"));
        p.sendMessage(line);
        PracticeMenu.title(p, tier.isEmpty() ? "§7Тир не определён" : g.best.title, "§7Предварительный тир-тест завершён", 5, 60, 20);
        p.playSound(p.getLocation(), tier.isEmpty() ? Sound.VILLAGER_NO : Sound.LEVEL_UP, 1f, 1f);
        // сайт: если там уже есть приём предварительных тиров, он запишет результат; если нет - просто пропустим
        if (plugin instanceof ApexTierTests && !tier.isEmpty()) {
            final ApexTierTests at = (ApexTierTests) plugin;
            final com.google.gson.JsonObject body = new com.google.gson.JsonObject();
            body.addProperty("nick", p.getName());
            body.addProperty("tier", tier);
            body.addProperty("stages", g.log.toString().trim());
            Bukkit.getScheduler().runTaskAsynchronously(plugin, new Runnable() {
                public void run() {
                    try {
                        at.api().post("/prelim-tier", body);
                    } catch (Throwable ignored) {
                    }
                }
            });
        }
    }

    private void summary(Sess s) {
        Player p = s.p;
        int acc = s.swings == 0 ? 0 : (int) Math.min(100, Math.round(100.0 * s.hits / s.swings));
        String c = acc >= 70 ? "§a" : acc >= 45 ? "§f" : "§c";
        String line = "§8§m                                        ";
        p.sendMessage(line);
        p.sendMessage("§d§l  ИТОГИ БОЯ §7с ботом " + s.lv.title + " §8(" + s.kit.title + "§8, счёт §a" + s.scoreP + "§8:§c" + s.scoreB + "§8)");
        p.sendMessage("§7Точность ударов: " + c + acc + "% §8(§f" + s.hits + " §7из §f" + s.swings + " §7взмахов§8)");
        p.sendMessage("§7Нанесено: §a" + String.format("%.1f", s.dealt / 2).replace(',', '.') + " §c❤ §8│ §7Получено: §c"
                + String.format("%.1f", s.taken / 2).replace(',', '.') + " §c❤ §8│ §7Ударов получено: §f" + s.tookHits);
        p.sendMessage("§7Лучшая серия: §f" + s.bestCombo + " §8│ §7Криты: §f" + s.crits);
        p.sendMessage(line);
    }

    void leave(Player p) {
        Watch w = watchers.get(p.getUniqueId());
        if (w != null) endWatch(w, true);
        Sess s = sessions.get(p.getUniqueId());
        if (s != null) end(s, true);
    }

    /* ------------------------------ раунды ------------------------------ */

    private String pos(int x, int y, int z) {
        return x + "," + y + "," + z;
    }

    /** Вернуть арену в чистое состояние: всё построенное и вылитое, стрелы, предметы, поплавки. */
    private void cleanWorld(Sess s) {
        World w = s.world;
        for (String key : new ArrayList<String>(s.placed)) {
            String[] c = key.split(",");
            Block b = w.getBlockAt(Integer.parseInt(c[0]), Integer.parseInt(c[1]), Integer.parseInt(c[2]));
            if (b.getTypeId() != 0) b.setTypeIdAndData(0, (byte) 0, false);
        }
        s.placed.clear();
        s.fluids.clear();
        // страховка: то, что не попало в учёт (растёкшаяся лава и вода, остатки), чистим по области вокруг боя
        double[][] centers = {{s.x, s.z}, {s.p.getLocation().getX(), s.p.getLocation().getZ()}, {CX, (PLAYER_Z + BOT_Z) / 2}};
        for (double[] c : centers) {
            int cx0 = (int) Math.floor(c[0]), cz0 = (int) Math.floor(c[1]);
            for (int y = 70; y <= 100; y++) {
                for (int x = Math.max(155372, cx0 - 22); x <= Math.min(155466, cx0 + 22); x++) {
                    for (int z = Math.max(155446, cz0 - 22); z <= Math.min(155540, cz0 + 22); z++) {
                        int id = w.getBlockTypeIdAt(x, y, z);
                        if (id != 0 && id != 166) w.getBlockAt(x, y, z).setTypeIdAndData(0, (byte) 0, false);
                    }
                }
            }
        }
        for (Entity e : new ArrayList<Entity>(w.getEntities())) {
            if (e instanceof Arrow || e instanceof Item || e instanceof Fish || e instanceof ThrownPotion
                    || e instanceof org.bukkit.entity.ArmorStand) e.remove();
        }
        s.shooter = null;
        clearHook(s.p);
    }

    private void clearHook(Player p) {
        try {
            ((org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer) p).getHandle().hookedFish = null;
        } catch (Throwable ignored) {
        }
    }

    private void giveKit(Player p, Kit kit) {
        p.getInventory().clear();
        p.getInventory().setArmorContents(null);
        Map<String, Integer> lay = layout(p.getUniqueId(), kit);
        for (KI ki : items(kit)) {
            p.getInventory().setItem(lay.get(ki.key), ki.stack());
        }
        p.getInventory().setArmorContents(kitArmor(kit));
        int swordSlot=lay.get("sword");p.getInventory().setHeldItemSlot(swordSlot<9?swordSlot:0);
        p.updateInventory();
    }

    private void resetRound(Sess s, boolean first) {
        Player p = s.p;
        World w = s.world;
        cleanWorld(s);
        for (PotionEffect e : new ArrayList<PotionEffect>(p.getActivePotionEffects())) p.removePotionEffect(e.getType());
        giveKit(p, s.kit);
        p.setHealth(p.getMaxHealth());
        p.setFoodLevel(20);
        p.setSaturation(20f);
        p.setFireTicks(0);
        p.setFallDistance(0f);
        p.setNoDamageTicks(0);
        p.setVelocity(new Vector(0, 0, 0));
        p.teleport(new Location(w, CX, FLOOR, PLAYER_Z, 0f, 0f));
        s.x = CX;
        s.z = BOT_Z;
        s.y = FLOOR;
        s.vx = s.vy = s.vz = s.mvx = s.mvz = 0;
        s.lastPx = CX;
        s.lastPz = PLAYER_Z;
        for (int i = 0; i < s.hist.length; i++) s.hist[i] = new double[]{s.x, s.y, s.z};
        // в бесконечном режиме после силы A у бота растёт и запас здоровья (параметры боя упираются в предел ядра, здоровье - нет)
        s.maxHp = s.endless ? 20 + Level.hpBonus(s.power) : 20;
        s.hp = s.maxHp;
        s.abs = 0;
        s.hurtTicks = 0;
        cancelEvidence(s);
        s.keyboard.reset();s.recovery.reset();s.rodFollow=0;s.spacingT=s.spacingCd=0;
        s.lastDmg = 0;
        s.atkCd = 20;
        s.eatCd = 0;
        s.actCd = 20;
        s.bowCd = 40;
        s.rodCd = 60;
        s.webCd = 60;
        s.lavaCd = 120;
        s.waterCd = 0;
        s.shieldCd = 0;
        s.mineCd = 0;
        s.holdT = 0;
        s.webStuck = 0;
        s.retreat = 0;
        resetBotSupplies(s);s.gotHit=0;s.fluids.clear();
        s.consumeT = 0;
        s.regenT = 0;
        s.boostPlan = false;
        s.boostWait = 0;
        s.boostCd = 20;
        s.boostArrows.clear();
        s.funnelCd = 0;
        s.forceStop = 0;
        s.jit = 0;
        s.script = null;
        s.swayT = 0;
        s.scriptCd = 10;
        s.stopFollow = 0;
        if (s.mineBlock != null) crack(s, s.mineBlock, -1);
        s.mineBlock = null;
        s.fireT = 0;
        s.flankStage = 0;
        s.flankCd = 60;
        s.pillarLeft = 0;
        s.pillarCd = 100;
        s.trapCd = 0;
        s.cutCd = 0;
        s.stopCd = 0;
        s.highGround = false;
        s.stallT = 0;
        s.inWebNow = false;s.webFighting=s.webCovering=false;s.webCoverCd=s.webCoverBudget=0;
        if(s.webCutBlock!=null){crack(s,s.webCutBlock,-1);s.webCutBlock=null;}s.webProg=0;
        s.blockT = 0;
        for (int i = 0; i < s.php.length; i++) s.php[i] = new double[]{CX, PLAYER_Z};
        s.bowDraw = 0;
        s.bot.use(false);
        s.prev.clear();
        s.pause = 0;
        s.bot.remove();
        s.bot.spawn(s.x, s.y, s.z, 180f, s.sword);
        for(int slot=0;slot<s.armor.length;slot++)s.bot.equip(slot+1,s.armor[slot]);
        if (!first) p.playSound(p.getLocation(), Sound.ORB_PICKUP, 0.8f, 1.2f);
    }

    /** All NPC speech stays private and uses its own RNG, independent of combat. */
    private void say(final Sess s, final BotSocial.Event event, boolean force) {
        final long now = System.currentTimeMillis();
        if (!social.enabled(s.p.getUniqueId()) || s.chat.pending || now - s.chat.lastSent < 9000L) return;
        if (!force && s.chat.random.nextDouble() > 0.6) return;
        final String phrase = social.phrase(s.chat, event);
        s.chat.pending = true;
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            public void run() {
                s.chat.pending = false;
                if (!s.p.isOnline() || sessions.get(s.p.getUniqueId()) != s
                        || !s.world.equals(s.p.getWorld()) || !social.enabled(s.p.getUniqueId())) return;
                s.chat.lastSent = System.currentTimeMillis();
                s.p.sendMessage(BotSocial.format(s.nick, phrase));
            }
        }, 22L + s.chat.random.nextInt(35));
    }

    @org.bukkit.event.EventHandler(priority = org.bukkit.event.EventPriority.MONITOR, ignoreCancelled = true)
    public void onBotChat(org.bukkit.event.player.AsyncPlayerChatEvent event) {
        final Player player = event.getPlayer();
        final BotSocial.Event reply = BotSocial.reply(event.getMessage());
        if (reply == null || !plugin.isEnabled()) return;
        Bukkit.getScheduler().runTask(plugin, new Runnable() {
            public void run() {
                Sess s = sessions.get(player.getUniqueId());
                if (s != null && s.world.equals(player.getWorld())) say(s, reply, true);
            }
        });
    }

    private void roundEnd(final Sess s, boolean playerWon) {
        if (s.pause > 0) return;
        cancelEvidence(s);
        s.pause = 50;
        say(s, playerWon ? BotSocial.Event.LOSE : BotSocial.Event.WIN, false);
        s.lastWon = playerWon;
        // уверенность бота: проиграл раунд - злится и ошибается чаще, выиграл - играет спокойнее и чище
        s.tilt = playerWon ? Math.max(-1, s.tilt - 0.35) : Math.min(1, s.tilt + 0.3);
        if (playerWon) {
            s.scoreP++;
            s.bot.status(3);
            PracticeMenu.title(s.p, "§a§lПОБЕДА", "§7Счёт §a" + s.scoreP + "§7:§c" + s.scoreB, 2, 30, 8);
            s.p.playSound(s.p.getLocation(), Sound.LEVEL_UP, 1f, 1.2f);
        } else {
            s.scoreB++;
            PracticeMenu.title(s.p, "§c§lПОРАЖЕНИЕ", "§7Счёт §a" + s.scoreP + "§7:§c" + s.scoreB, 2, 30, 8);
            s.p.playSound(s.p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            // игрока не убиваем: оставляем 1 сердце на время паузы
            s.p.setHealth(Math.max(1.0, Math.min(s.p.getHealth(), 2.0)));
            s.p.setFireTicks(0);
        }
    }

    /* ------------------------------ ИИ бота ------------------------------ */

    private void tick() {
        if (!watchers.isEmpty()) {
            for (Watch w : new ArrayList<Watch>(watchers.values())) watchTick(w);
        }
        if (sessions.isEmpty()) return;
        for (Sess s : new ArrayList<Sess>(sessions.values())) {
            if (!s.p.isOnline()) {
                end(s, false);
                continue;
            }
            if (!s.world.equals(s.p.getWorld())) {
                end(s, false);
                continue;
            }
            step(s);
            if (sessions.get(s.p.getUniqueId()) == s) {
                record(s);
                long now = System.currentTimeMillis();
                if (now >= s.chat.nextBanter) {
                    s.chat.nextBanter = now + 30000L + s.chat.random.nextInt(30000);
                    if (s.pause > 0 || s.p.getLocation().distanceSquared(new Location(s.world, s.x, s.y, s.z)) > 36)
                        say(s, BotSocial.Event.BANTER, false);
                }
            }
        }
    }

    /** Кадр повтора: позиции игрока и бота, флаги, предметы, здоровье и изменения блоков. */
    private void record(Sess s) {
        BotReplay.Rec r = s.rec;
        if (r.frames.size() >= BotReplay.MAX_FRAMES) return;
        Player p = s.p;
        Location l = p.getLocation();
        ItemStack hand = p.getItemInHand();
      float pf = (p.isSneaking() ? 1 : 0) + (p.isSprinting() ? 2 : 0) + (s.pSwing ? 4 : 0);
        s.pSwing = false;
        int sw = s.bot.swings();
        float bf = (s.sprint ? 2 : 0) + (sw != s.botSwingSeen ? 4 : 0);
        s.botSwingSeen = sw;
        double abs = ((org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer) p).getHandle().getAbsorptionHearts();
        r.frames.add(new float[]{
                (float) l.getX(), (float) l.getY(), (float) l.getZ(), l.getYaw(), l.getPitch(), pf,
                hand == null ? 0 : hand.getTypeId(),
                (float) s.x, (float) s.y, (float) s.z, (float) s.yaw, (float) s.pitch, bf, s.botHand.getId(),
                (float) (p.getHealth() + abs), (float) (Math.max(0, s.hp) + s.abs), s.scoreP + s.scoreB});
        // блоки: следим за всем, что поставлено в бою, и пишем каждое изменение
        int tick = r.frames.size() - 1;
        if (r.watch.size() < 4000) {
            for (String k : s.placed) {
                if (!r.watch.containsKey(k)) {
                    String[] c = k.split(",");
                    r.watch.put(k, new int[]{Integer.parseInt(c[0]), Integer.parseInt(c[1]), Integer.parseInt(c[2])});
                }
            }
        }
        // летящие стрелы и поплавок игрока (поплавки бота дописываются при броске)
        int cnt = 0;
        for (Entity en : s.world.getEntities()) {
            boolean arrow = en instanceof Arrow, hook = en instanceof Fish;
            if (!arrow && !hook) continue;
            if (arrow && en.isOnGround()) continue;   // воткнувшиеся стрелы не пишем
            Location pl2 = en.getLocation();
            float owner = hook && ((Fish) en).getShooter() == s.p ? 0 : 1;
            r.projs.add(new float[]{tick, en.getEntityId(), arrow ? 0 : 1, (float) pl2.getX(), (float) pl2.getY(), (float) pl2.getZ(),
                    pl2.getYaw(), pl2.getPitch(), owner});
            if (++cnt >= 12) break;
        }
        for (Map.Entry<String, int[]> e : r.watch.entrySet()) {
            int[] c = e.getValue();
            Block b = s.world.getBlockAt(c[0], c[1], c[2]);
            int cur = b.getTypeId() * 16 + b.getData();
            Integer prev = r.last.get(e.getKey());
            if ((prev == null ? 0 : prev) != cur) {
                r.blocks.add(new int[]{tick, c[0], c[1], c[2], b.getTypeId(), b.getData()});
                r.last.put(e.getKey(), cur);
            }
        }
    }

    private void saveRec(final Sess s) {
        final BotReplay.Rec r = s.rec;
        r.scoreP = s.scoreP;
        r.scoreB = s.scoreB;
        if (r.frames.size() < 60) return;
        if (plugin.isEnabled()) {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, new Runnable() {
                public void run() {
                    BotReplay.save(plugin, r);
                }
            });
        } else {
            BotReplay.save(plugin, r);
        }
        if (s.p.isOnline() && s.g == null && !s.silent) s.p.sendMessage(P + "§7повтор боя сохранён: §f/bot replay last");
    }

    private static boolean hazard(Material m) {
        return m == Material.LAVA || m == Material.STATIONARY_LAVA || m == Material.FIRE || m == Material.WEB;
    }

    private Block cell(Sess s, double x, double y, double z) {
        return s.world.getBlockAt((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
    }

    private void step(Sess s) {
        Player p = s.p;
        s.ticks++;
        if (s.hurtTicks > 0) s.hurtTicks--;
        if (s.atkCd > 0) s.atkCd--;
        if (s.eatCd > 0) s.eatCd--;
        if (s.bowCd > 0) s.bowCd--;
        if (s.rodCd > 0) s.rodCd--;
        if (s.rodFollow > 0) s.rodFollow--;
        if (s.webCoverCd > 0) s.webCoverCd--;
        if (s.spacingCd > 0) s.spacingCd--;
        if (s.webCd > 0) s.webCd--;
        if (s.lavaCd > 0) s.lavaCd--;
        if (s.waterCd > 0) s.waterCd--;
        if (s.shieldCd > 0) s.shieldCd--;
        if (s.mineCd > 0) s.mineCd--;
        if (s.stopCd > 0) s.stopCd--;
        if (s.pillarCd > 0) s.pillarCd--;
        if (s.trapCd > 0) s.trapCd--;
        if (s.cutCd > 0) s.cutCd--;
        if (s.wallBumpT > 0) s.wallBumpT--;
        if (s.switchCd > 0) s.switchCd--;
        if (s.flankCd > 0) s.flankCd--;
        if (s.scriptCd > 0) s.scriptCd--;
        if (s.comboT > 0 && --s.comboT == 0) s.comboHits = 0;
        if (s.regenT > 0) {   // Регенерация II от яблока: 1 hp раз в 12 тиков (около 8 hp за 5 секунд)
            s.regenT--;
            if (s.regenT % 12 == 0) s.hp = Math.min(s.maxHp, s.hp + 1);
        }
        if (s.holdT > 0 && --s.holdT == 0) {
            s.bot.equip(0, s.sword);
            s.botHand = Material.DIAMOND_SWORD;
        }

        if (s.pause > 0) {
            s.pause--;
            if (s.pause == 0) {
                if (s.endless) {
                    if (s.lastWon) {
                        advanceEndless(s);
                        resetRound(s, false);
                    } else {
                        end(s, true);   // первое поражение: забег окончен, результат попадёт в топ
                    }
                } else if (s.g != null && (s.scoreP >= G_WIN_ROUNDS || s.scoreB >= G_WIN_ROUNDS)) stageEnd(s);
                else resetRound(s, false);
            }
            return;
        }
        Location pl = p.getLocation();
        if (pl.getY() < FLOOR - 12 || pl.getX() < MIN_X - 8 || pl.getX() > MAX_X + 8 || pl.getZ() < MIN_Z - 8 || pl.getZ() > MAX_Z + 8) {
            roundEnd(s, false);
            return;
        }
        observeEvidence(s);
        s.pvx = pl.getX() - s.lastPx;
        s.pvz = pl.getZ() - s.lastPz;
        s.lastPx = pl.getX();
        s.lastPz = pl.getZ();
        s.pvy = Math.max(-1, Math.min(1, pl.getY() - s.lastPy));   // вертикальная скорость игрока (для упреждения стрел и удочки)
        s.lastPy = pl.getY();
        if (s.ticks % 20 == 0) {   // бот видит, чем игрок может лечиться
            int n = 0;
            for (ItemStack it : p.getInventory().getContents()) {
                if (it != null && (it.getType() == Material.GOLDEN_APPLE || it.getType() == Material.POTION)) n += it.getAmount();
            }
            s.pHealItems = n;
        }

        // слабые боты реагируют с задержкой: видят игрока там, где он был несколько тиков назад
        for (int i = s.php.length - 1; i > 0; i--) s.php[i] = s.php[i - 1];
        s.php[0] = new double[]{pl.getX(), pl.getZ()};
        double[] tp = s.php[Math.min(s.php.length - 1, (int) s.lv.delay + s.pingTicks)];   // реакция тира и пинг: видит игрока там, где он был чуть раньше
        double dx = tp[0] - s.x, dz = tp[1] - s.z;
        double flat = Math.sqrt(dx * dx + dz * dz);
        if (flat > 1.0) {
            double skill = (s.lv.idx() - 1) / 4.0;
            // внимание: изредка бот теряет цель из виду на несколько тиков (целится туда, где игрок был до провала)
            if (s.lapseT > 0) s.lapseT--;
            else if (s.ticks >= s.nextLapse) {
                s.lapseT = 5 + (int) ((1.0 - skill) * 10);
                s.nextLapse = s.ticks + (int) ((160 + 240 * skill) * (0.6 + s.rnd.nextDouble() * 0.8));   // у людей A/B ошибка прицела 7-12°, провалы чаще
            }
            double live = Math.toDegrees(Math.atan2(-dx, dz));
            double want = s.lapseT > 0 ? s.lapseWant : live+(s.hp+s.abs<9?s.recovery.viewOffset(s.ticks):0);
            if (s.lapseT == 0) s.lapseWant = live;
            // отход: человек не пятится лицом к врагу (в спринте назад бежать нельзя), а разворачивается и бежит, оглядываясь.
            // В реплеях люди смотрят в сторону от врага 14% боя, бот - 3%.
            s.lookAway = s.retreat > 0 && flat > 3.4 && s.bowDraw == 0 && s.lookT == 0 && (s.ticks % 26) >= 4;
            if (s.lookAway) want = live + 180 - 25 * s.strafeDir;
            // прицел - пружина с перелётом у слабых и микрокоррекциями; в упор к игроку поворот ограничен, чтобы не вертеться волчком
            double cap = flat < 2.0 ? Math.min(s.lv.turn, 12.0) : s.lv.turn;
            // ставит блок: сначала взгляд на нужную клетку (как игрок, который целится в грань), потом клик
            if (s.lookT > 0) {
                if(Math.hypot(s.lookX-s.x,s.lookZ-s.z)>.15)want = Math.toDegrees(Math.atan2(-(s.lookX - s.x), s.lookZ - s.z));
                else want=s.yaw;
                cap = Math.max(cap, 45.0);
            }
            // игрок стоит на блок выше: бот не лезет к нему наверх, а бьёт по ногам снизу (они в зоне досягаемости), целится ниже
            double dyOpp0 = pl.getY() - s.y;
            boolean oppUp0 = dyOpp0 > 0.8 && dyOpp0 < 1.4 && flat < 3.8;
            double wantPitch = Math.toDegrees(-Math.atan2((pl.getY() + (oppUp0 ? 0.3 : 1.0)) - (s.y + 1.62), Math.max(0.01, flat)));
            if (s.lookAway) wantPitch = 4;   // бежит - смотрит перед собой
            if (s.lookT > 0) wantPitch = Math.toDegrees(-Math.atan2(s.lookY - (s.y + 1.62), Math.max(0.3, Math.hypot(s.lookX - s.x, s.lookZ - s.z))));
            // голова двигается рывками с паузами, как рука с мышью (см. HumanInput.Aim.head)
            double[] hd = s.aim.head(s.yaw, s.pitch, want, wantPitch, skill, cap, s.rnd);
            s.yaw = hd[0];
            s.pitch = hd[1];
        }
        if(flat<3.6&&s.hp+s.abs>8&&s.consumeT==0&&s.bowDraw==0&&s.mineBlock==null&&s.bp==null&&!s.botHand.name().endsWith("_SWORD")&&s.holdT>0){
            s.holdT=Math.min(s.holdT,s.lv.idx()>=4?2:3);s.actCd=Math.max(s.actCd,3);
        }
        double dyOpp = pl.getY() - s.y;
        boolean oppUp1 = dyOpp > 0.8 && dyOpp < 1.4 && flat < 3.8;
        if (s.lookT > 0) s.lookT--;

        // игрок завяз в паутине или ест/пьёт: самое время давить
        boolean playerStuck = cell(s, pl.getX(), pl.getY() + 0.1, pl.getZ()).getType() == Material.WEB;
        if (s.pressure > 0) s.pressure--;
        // бот знает ваше здоровье: с тира C, когда у вас мало сердец, он не лечится и не даёт лечиться вам, а добивает
        double playerHp = p.getHealth();
        // ---- планировщик боя: наблюдения за игроком и оценка размена ----
        double fl0 = Math.max(0.001, flat);
        double latV0 = s.pvx * (-dz / fl0) + s.pvz * (dx / fl0);
        int sg = Math.abs(latV0) > 0.05 ? (latV0 > 0 ? 1 : -1) : 0;
        if (sg != 0) {
            if (s.lastLatSign != 0 && sg != s.lastLatSign) s.flips++;   // игрок сменил сторону стрейфа
            s.lastLatSign = sg;
        }
        s.closeEma = s.closeEma * 0.995 + (flat < 3.4 ? 0.005 : 0);
        double minutes = Math.max(0.5, s.ticks / 1200.0);
        double playerAbs = 0;
        try {
            playerAbs = ((org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer) p).getHandle().getAbsorptionHearts();
        } catch (Throwable ignored) {
        }
        CombatBrain.Obs ob = s.obs;
        ob.myHp = s.hp;
        ob.myAbs = s.abs;
        ob.oppHp = playerHp;
        ob.oppAbs = playerAbs;
        if (s.ticks % 20 == 1 || s.myWeapon == 0) s.myWeapon = botWeapon(s);
        ob.myDmg = s.myWeapon * (1.0 - 0.04 * Math.min(20, armorPoints(p)));
        ob.dist = flat;
        ob.skill = (s.lv.idx() - 1) / 4.0;
        ob.myHeals = (s.kit.pots ? s.pots : 0) + s.gapplesLeft;
        ob.oppHeals = s.pHealItems;
        ob.tick = s.ticks;
        ob.oppBusy = playerStuck || s.antiHeal > 0;
        ob.closeRatio = s.closeEma;
        ob.flipsPerMin = s.flips / minutes;
        ob.blocksPerMin = rate(s, 0, s.pBlocks);
        ob.rodsPerMin = rate(s, 1, s.pRods);
        ob.bowsPerMin = rate(s, 2, s.pBows);
        tactics(s, p, pl, flat, playerStuck, ob);
        ob.uRod*=s.memory.weight(TacticMemory.Action.ROD,flat,s.ticks,s.lv.idx());
        ob.uBow*=s.memory.weight(TacticMemory.Action.BOW,flat,s.ticks,s.lv.idx());
        ob.uWeb*=s.memory.weight(TacticMemory.Action.WEB,flat,s.ticks,s.lv.idx());
        ob.uLava*=s.memory.weight(TacticMemory.Action.LAVA,flat,s.ticks,s.lv.idx());
        if(s.retreat>0)ob.uBlock*=s.memory.weight(TacticMemory.Action.COVER,flat,s.ticks,s.lv.idx());
        ob.uRod=clamp01(ob.uRod);ob.uBow=clamp01(ob.uBow);ob.uWeb=clamp01(ob.uWeb);ob.uLava=clamp01(ob.uLava);ob.uBlock=clamp01(ob.uBlock);
        s.brain.update(ob);
        if (s.brain.intent != s.lastIntent) {
            s.lastIntent = s.brain.intent;
            trace(s, "план: " + s.brain.why());
        }
        // добиваем, когда враг на 1-2 удара или мы выигрываем гонку; начатое поедание бросаем, если хватит одного удара
        boolean finishThem = s.brain.finishNow;
        boolean oneHit = playerHp + playerAbs <= ob.myDmg * 1.05;
        if (finishThem && oneHit && s.consumeT > 10 && s.consumeT < 31) {
            s.consumeT = 0;
            s.bot.use(false);
            s.holdT = 1;
            s.retreat = 0;
        }
        if (s.brain.pressure > 0) s.pressure = Math.max(s.pressure, s.brain.pressure);
        // решение планировщика могло устареть на несколько тиков: проверяем текущее здоровье, при почти полном яблоко не едим
        boolean needHeal = !finishThem && !s.inWebNow && s.eatCd == 0 && s.brain.healNow && s.hp + s.abs <= 15 && (s.kit.pots && s.pots > 0 || s.gapplesLeft > 0);
        if (finishThem && s.consumeT == 0) {
            s.pressure = Math.max(s.pressure, 8);
            s.comboT = Math.max(s.comboT, 6);   // никаких блоков и ловушек, только добить
            s.retreat = 0;
        }
        if (s.antiHeal > 0) s.antiHeal--;

        double gy = groundBelow(s, s.x, s.y, s.z);
        boolean ground = s.y <= gy + 1e-6;
        if (ground) s.jumped = false;
        if (s.y <= FLOOR + 0.01) s.highGround = false;   // вернулись на пол арены
        if (s.jumpCd > 0) s.jumpCd--;

        // стоим в паутине или горим: замедление, лава, вода
        Block feet = cell(s, s.x, s.y + 0.1, s.z);
        // как в игре: бот в паутине, если его хитбокс (0.6 x 1.8) касается блока паутины хотя бы одним углом на уровне ног или пояса
        List<Block> webs = new ArrayList<Block>();
        for (double ox : new double[]{-0.3, 0.3}) {
            for (double oz : new double[]{-0.3, 0.3}) {
                for (double oy : new double[]{0.1, 1.0, 1.7}) {
                    Block wb = cell(s, s.x + ox, s.y + oy, s.z + oz);
                    if (wb.getType() == Material.WEB && !webs.contains(wb)) webs.add(wb);
                }
            }
        }
        boolean inWeb = !webs.isEmpty();
        s.inWebNow = inWeb;
        s.webFighting=s.webCovering=false;
        if(inWeb){
            if(s.webStuck==0){
                s.webProg=0;s.webCoverBudget=2;s.webCoverCd=0;s.blockHitT=0;
                s.bowDraw=0;s.consumeT=0;s.boostPlan=false;s.boostWait=0;s.mineBlock=null;s.bp=null;s.bot.use(false);
                hold(s,Material.DIAMOND_SWORD,0);
            }
            s.webStuck++;
            Block target=webs.get(0);
            for(Block wb:webs)if(wb.getY()<target.getY()||(wb.getY()==target.getY()&&Math.hypot(wb.getX()+.5-s.x,wb.getZ()+.5-s.z)<Math.hypot(target.getX()+.5-s.x,target.getZ()+.5-s.z)))target=wb;
            if(s.webCutBlock==null||!s.webCutBlock.equals(target)){if(s.webCutBlock!=null)crack(s,s.webCutBlock,-1);s.webCutBlock=target;s.webProg=0;}
            int reaction=Math.max(2,7-s.lv.idx());
            boolean threat=flat<s.lv.reach+.6&&sight(s,s.x,s.y+1.5,s.z,pl.getX(),pl.getY()+1,pl.getZ());
            boolean defend=s.webStuck>=reaction&&threat&&p.getNoDamageTicks()<=10;
            if(s.webStuck>=reaction&&s.webCoverBudget>0&&s.webCoverCd==0&&flat>2.3&&flat<7&&(s.hurtTicks>0||s.hp+s.abs<13))s.webCovering=webCover(s,dx,dz,flat);
            if(!s.webCovering&&s.botHand.name().endsWith("_SWORD")){
                s.webFighting=defend;
                if(defend)s.lookT=0;
                else if(s.switchCd==0&&s.blockHitT==0){
                    s.webProg+=1.0/40;s.lookX=target.getX()+.5;s.lookY=target.getY()+.5;s.lookZ=target.getZ()+.5;s.lookT=2;
                    if(s.webStuck%4==0){crack(s,target,Math.min(9,(int)(s.webProg*10)));s.bot.swing();}
                    if(s.webProg>=1-1e-9){crack(s,target,-1);target.setTypeIdAndData(0,(byte)0,false);s.webCutBlock=null;s.webProg=0;}
                }
            }
            s.vy=Math.min(s.vy,0);s.vx*=.25;s.vz*=.25;
        }else{
            s.webStuck=s.webTotal=s.webCoverBudget=0;s.webProg=0;
            if(s.webCutBlock!=null){crack(s,s.webCutBlock,-1);s.webCutBlock=null;}
        }
        // вода и лава: любым углом хитбокса, как у игрока
        boolean inWater = false, inLava = false;
        for (double ox : new double[]{-0.3, 0.3}) {
            for (double oz : new double[]{-0.3, 0.3}) {
                for (double oy : new double[]{0.1, 1.0}) {
                    Material cm = cell(s, s.x + ox, s.y + oy, s.z + oz).getType();
                    if (cm == Material.LAVA || cm == Material.STATIONARY_LAVA || cm == Material.FIRE) inLava = true;
                    else if (cm == Material.WATER || cm == Material.STATIONARY_WATER) inWater = true;
                }
            }
        }
        if (inLava) {
            // лава: 4 урона раз в полсекунды и поджог на 5 секунд
            if (s.ticks % 10 == 0) {
                s.hp -= 4;
                s.bot.status(2);
            }
            s.fireT = 100;
        } else if (inWater) {
            s.fireT = 0;   // вода тушит
        }
        if (s.fireT > 0) {
            s.fireT--;
            if (s.ticks % 20 == 0) {
                s.hp -= 1;
                s.bot.status(2);
            }
        }
        s.bot.fire(s.fireT > 0);
        if (inWater) s.vy = Math.max(s.vy, -0.1);   // плывёт, а не падает
        if (s.hp <= 0) {
            roundEnd(s, true);
            return;
        }

        // еда и питьё занимают время (1.6 с), лечение приходит в конце; во время него бот отступает и не бьёт
        // лук натягивается около секунды, потом выстрел по свежему положению игрока
        if (s.bowDraw > 0 && --s.bowDraw == 0) {
            s.bot.use(false);
            if (s.boostPlan) {
                s.boostPlan = false;
                if (ground && !s.jumped) shootBoost(s);   // боубуст: выстрел вперёд почти без натяжения; в воздухе невозможен
            } else if (flat > 3.0 || pl.getY() > s.y + 2.2) shoot(s, pl, flat);   // выстрел снизу вверх по игроку на башне тоже
        }
        if (s.boostCd > 0) s.boostCd--;
        if (s.funnelCd > 0) s.funnelCd--;
        if (s.forceStop > 0) s.forceStop--;
        if (s.boostWait > 0 && --s.boostWait == 0) s.boostArrows.clear();
        if (s.consumeT > 0) {
            s.consumeT--;
            if (s.consumeT % 6 == 0) p.playSound(p.getLocation(), s.consumeType == 1 ? Sound.EAT : Sound.DRINK, 0.5f, 1f);
            if (s.consumeT == 0) {
                s.bot.use(false);
                if (s.consumeType == 1) {
                    // золотое яблоко как в игре: поглощение (2 сердца) сразу, а лечение - Регенерация II на 5 секунд, по сердцу за ~0.6 с
                    s.abs = 4;
                    s.regenT = 100;
                } else {
                    s.hp = Math.min(s.maxHp, s.hp + 8);   // мгновенное лечение II: 4 сердца сразу
                }
                s.eatCd = 20;
            }
        } else if (needHeal && s.bowDraw == 0 && !HumanMovement.safeHeal(flat,playerStuck,s.lv.idx()) && s.brain.hitsToDie > 1.2 && s.hp > 5 && s.retreat == 0) {
            // рядом игрок: сперва отходим, чтобы не есть под ударами
            s.retreat = s.kit.blocks ? 24 : 14;   // с блоками отходим подольше: успеем построить укрытие
        } else if (needHeal && s.bowDraw == 0 && (HumanMovement.safeHeal(flat,playerStuck,s.lv.idx()) || s.brain.hitsToDie <= 1.2 || s.hp <= 5)) {
            boolean pot = s.kit.pots && s.pots > 0;
            if (pot) s.pots--;
            else s.gapplesLeft--;
            s.consumeType = pot ? 2 : 1;
            s.consumeT = 32;
            trace(s, "лечится: " + (pot ? "зелье" : "яблоко") + ", hp=" + String.format("%.1f", s.hp) + ", у игрока " + String.format("%.1f", playerHp));
            s.bot.use(true);
            s.retreat = Math.max(s.retreat, 34);
            hold(s, pot ? Material.POTION : Material.GOLDEN_APPLE, 34);
        }

        // стрейф: направление держим дольше, чтобы не дёргаться; иногда уходим с линии прицела
        double fx = flat > 0.001 ? dx / flat : 0, fz = flat > 0.001 ? dz / flat : 0;
        // привычки игрока: куда он чаще стрейфится относительно бота (скользящее среднее), бот подстраивается
        double latV = s.pvx * (-fz) + s.pvz * fx;
        if (Math.abs(latV) > 0.05) s.latEma = 0.97 * s.latEma + 0.03 * Math.signum(latV);
        // стиль боя меняется сам: напористый, обычный, осторожный (после неудач и при малом здоровье чаще осторожный)
        if (--s.styleT <= 0) {
            s.styleT = 200 + s.rnd.nextInt(220);
            double r = s.rnd.nextDouble();
            boolean weak = s.hp < 8 || s.tookHits > s.hits + 3;
            double aggr = (s.persona == 1 ? 0.35 : 0) + Math.max(0, -s.tilt) * 0.4;   // агрессор и злой после проигрыша бот лезут напролом
            s.style = r < aggr ? 1 : (weak ? (r < 0.6 ? 2 : 0) : (r < 0.4 ? 1 : (r < 0.7 ? 0 : 2)));
            trace(s, "стиль боя: " + new String[]{"обычный", "напористый", "осторожный"}[s.style]);
        }
        if (--s.strafeT <= 0) {
            Vector look = pl.getDirection();
            double cross = look.getX() * (-dz) - look.getZ() * (-dx);
            double change = look.getX() * fx - look.getZ() * (-fz);
            int away = change * cross >= 0 ? 1 : -1;
            double smart = 0.4 + 0.1 * s.lv.idx();
            s.strafeDir = s.rnd.nextDouble() < smart ? away : (s.rnd.nextBoolean() ? 1 : -1);
            if (Math.abs(s.latEma) > 0.35 && s.rnd.nextDouble() < 0.12 * s.lv.idx() + (s.brain.mirror ? 0.3 : 0)) s.strafeDir = s.latEma > 0 ? 1 : -1;   // идём по его кругу
            s.strafeT = (int) (s.lv.strafeMin + s.rnd.nextInt((int) Math.max(1, s.lv.strafeMax - s.lv.strafeMin)));
            s.jit = (s.rnd.nextDouble() * 2 - 1) * s.lv.jitter;   // неточность направления: у новичка большая, у топа нет
        }
        if (s.ticks % 50 == 0) s.distBias = (s.rnd.nextDouble() - 0.5) * 0.6;   // дистанция чуть "плавает", как у человека
        double wantDist = s.lv.reach - 0.7 + s.distBias + s.memory.approach(flat,s.ticks,s.lv.idx()) + (s.style == 1 ? -0.18 : (s.style == 2 ? 0.22 : 0)) + s.brain.distBias
                + (s.persona == 3 ? 0.3 : 0) - 0.25 * bowLove(s)
                + ("bow".equals(s.drill) ? 6.0 : 0);   // сидит в зоне удара, а не держится на краю
        double forward;
        if (s.retreat > 0) {
            s.retreat--;
            forward = -1.0;
        } else if ((s.pressure > 0 || playerStuck) && flat > 1.3) forward = 1.0;
        else if (flat > wantDist + 0.4) forward = 1.0;
        else if (flat < wantDist - 0.7) forward = -0.3;
        else forward = 0.7;   // в зоне удара продолжаем давить, а не кружим на месте
        if (flat < 0.5) forward = 0;
        double sx = -fz * s.strafeDir, sz = fx * s.strafeDir;
        double lateral = flat > 7 ? 0.0 : (s.retreat > 0 ? 0.4 : 0.8);
        if (s.detour > 0) {   // упёрлись в стену, а ломать нечем: обходим сбоку
            s.detour--;
            forward *= 0.35;
            lateral = 1.0;
        }
        // god method: качаемся влево-вправо за постройкой, обманывая игрока (не уходим вперёд и не отходим далеко)
        if (s.swayT > 0) {
            s.swayT--;
            forward = flat < 1.8 ? -0.4 : (flat > 3.2 ? 0.3 : 0);
            lateral = 1.0;
            if (s.swayT % 11 == 0) s.strafeDir = -s.strafeDir;
        }
        // уклонение от летящей стрелы или поплавка: резкий шаг в сторону
        if (s.dodgeT > 0) {
            s.dodgeT--;
            forward = 0;
            lateral = 1.0;
        }
        // паника: бот видит, что его бьют серией, и отскакивает; добивание: игрок на последних сердцах - давим
        if (s.lv.idx() >= 2) {
            // паника (отскок при серии ударов) только у B и A и только когда здоровья уже мало: тир C не отступает из-за каждого комбо
            if (s.lv.idx() >= 3 && !finishThem && s.hp < 12 && s.gotHit >= 3 && s.ticks - s.lastGot < 20 && s.panicCd == 0 && s.consumeT == 0) {
                s.retreat = Math.max(s.retreat, 8);
                s.panicCd = 50;
            }
            if (p.getHealth() <= 6) s.pressure = Math.max(s.pressure, 4);
        }
        if (s.panicCd > 0) s.panicCd--;
        boolean recovering=s.recovery.active(s.ticks)&&flat<6.0&&s.consumeT==0&&s.mineBlock==null&&s.boostWait==0;
        if(recovering){forward=HumanMovement.recoveryForward(s.hp+s.abs,s.brain.advantage);lateral=forward>0?.65:1.0;sx=-fz*s.recovery.side();sz=fx*s.recovery.side();}
        if(s.spacingCd==0&&!inWeb&&s.retreat==0&&!recovering&&s.consumeT==0&&s.bowDraw==0&&HumanMovement.spacing(flat,s.closing,s.comboHits,s.hurtTicks>0)
                && !blocked(s,s.x-fx*.6,s.y,s.z-fz*.6)&&s.x-fx*.6>MIN_X+.5&&s.x-fx*.6<MAX_X-.5&&s.z-fz*.6>MIN_Z+.5&&s.z-fz*.6<MAX_Z-.5){s.spacingT=2;s.spacingCd=12;}
        boolean spacing=s.spacingT>0&&flat<3.1&&!inWeb&&!recovering;
        if(spacing){s.spacingT--;forward=-.7;lateral=.25;}else s.spacingT=0;
        double mx = fx * forward + sx * lateral, mz = fz * forward + sz * lateral;
        double ml = Math.sqrt(mx * mx + mz * mz);
        // разброс направления (новичок "виляет") и редкие замирания
        double ja = Math.toRadians(s.jit);
        double rmx = mx * Math.cos(ja) - mz * Math.sin(ja), rmz = mx * Math.sin(ja) + mz * Math.cos(ja);
        mx = rmx;
        mz = rmz;
        if (s.stallT > 0) s.stallT--;
        else if (s.lv.stall > 0 && s.rnd.nextDouble() < s.lv.stall) s.stallT = 8 + s.rnd.nextInt(8);
        // человеческие ошибки: замешкался, пошёл не в ту сторону, пропустил взмах; чем слабее тир, тем чаще
        if (s.mistakeCd > 0) s.mistakeCd--;
        else if (s.comboT == 0 && !finishThem
                && s.rnd.nextDouble() < 0.0022 * (6 - s.lv.idx()) * (1 + Math.max(0, -s.tilt)) * (s.tilt > 0.3 ? 0.7 : 1.0)) {
            s.mistakeCd = 140;
            int kind = s.rnd.nextInt(3);
            if (kind == 0) s.stallT = 5 + s.rnd.nextInt(7);
            else if (kind == 1) {
                s.strafeDir = -s.strafeDir;
                s.strafeT = 10 + s.rnd.nextInt(10);
            } else s.atkCd = Math.max(s.atkCd, 6 + s.rnd.nextInt(5));
        }
        // бег с прыжками: в воздухе скорость выше (как bunny hop игрока), поэтому сильный бот не уступает игроку в сближении
        // погоня за отброшенным игроком идёт чуть быстрее обычного бега (спринт-прыжки), иначе серия рвётся
        double chase = (s.pressure > 0 && forward > 0.5 && s.lv.idx() >= 1) ? 1.15 : 1.0;
        chase *= (1.0 + 0.08 * bowLove(s)) * s.brain.chaseMul;   // против любителя лука сближаемся быстрее
        // люди бьют на бегу в 18-40% ударов (бот 66-83%): вблизи бег выключается раньше
        s.sprint = HumanMovement.sprint(flat,forward,s.consumeT>0||s.bowDraw>0||inWeb||spacing,recovering&&forward<0,s.pressure>0||s.comboHits>0);   // удар на бегу сильнее отбрасывает
        // W-tap: после удара сильный бот на миг сбрасывает спринт, чтобы не выбивать игрока из комбо; в прыжке для крита спринта нет
        boolean tapping=s.wtapT>0;
        if(tapping){
            s.wtapT--;s.sprint=false;
            if(flat<s.lv.reach+.6&&!inWeb){double a=Math.toRadians(s.yaw),wx=-Math.sin(a),wz=Math.cos(a),w=mx*wx+mz*wz;if(w>0){mx-=w*wx;mz-=w*wz;}}
        }
        if (s.jumped && s.y > gy + 0.05) s.sprint = false;
        // спринт в игре возможен только вперёд по взгляду: пятясь или шагая вбок, бот идёт шагом, как любой игрок
        if (s.sprint && ml > 0.001) {
            double yr = Math.toRadians(s.yaw);
            if ((mx * -Math.sin(yr) + mz * Math.cos(yr)) / Math.max(0.001, Math.hypot(mx, mz)) < 0.3) s.sprint = false;
        }
        HumanMovement.Keys keys=s.keyboard.resolve(mx,mz,s.yaw,s.sprint,tapping||spacing||recovering||s.detour>0||s.dodgeT>0,s.rnd);
        mx=keys.x;mz=keys.z;ml=Math.hypot(mx,mz);s.sprint=keys.sprint;

        // Движение по ванильным правилам 1.8 (VanillaMove): ускорение от клавиш, трение блока, инерция в воздухе.
        // «Нажатие» клавиш бот берёт от тира: слабые не выжимают полную скорость, сильные бегут как игрок (0.28 блока/тик).
        // Приседание, еда и лук замедляют так же, как у игрока (x0.3 и x0.2).
        double skill = Math.min(1.0, s.lv.speed * chase / VanillaMove.SPRINT_STEADY);
        double input = (ml > 0.001 && s.stallT == 0) ? Math.min(1.0, ml) * skill : 0;
        double slow = (s.sneakT > 0 ? VanillaMove.SNEAK : 1.0) * ((s.consumeT > 0 || s.bowDraw > 0) ? VanillaMove.USING_ITEM : 1.0);
        double slip = VanillaMove.slipperiness(cell(s, s.x, s.y - 0.5, s.z).getType());
        double[] mot = {s.mvx, s.mvz};
        VanillaMove.accelerate(mot, mx, mz, input, ground, s.sprint && s.sneakT == 0, slip, inWater, slow);
        if (inWeb) {   // паутина гасит скорость целиком
            mot[0] *= 0.25;
            mot[1] *= 0.25;
        }
        s.mvx = mot[0];
        s.mvz = mot[1];
        // на длинной дистанции бот бежит с прыжками (с тира D): быстрее и по-человечески
        // разгон головой о потолок: бот построил потолок над собой и быстро подпрыгивает, ударяясь головой, - каждый прыжок добавляет скорости
        if (s.hopT > 0) {
            s.hopT--;
            boolean roof = cell(s, s.x, s.y + 2.1, s.z).getType().isSolid();
            if (!roof || flat < 3.5 || s.consumeT > 0) s.hopT = 0;
            else if (ground && !inWeb && s.jumpCd == 0 && s.vy == 0) {
                s.jumpCd = 2;
                s.vy = vanillaJump(s, mx, mz);   // каждый прыжок о потолок даёт рывок спринт-прыжка
            }
        }
        // прыжок на бегу только чтобы сократить дистанцию (далеко и мы реально сближаемся), а не постоянно
        if (s.lv.idx() >= 1 && ground && s.sprint && forward > 0.5 && flat > 6.0 && s.closing > -0.02 && s.jumpCd == 0 && !inWeb && !inWater
                && s.pillarLeft == 0 && s.mineBlock == null && s.boostWait == 0 && s.consumeT == 0 && s.bowDraw == 0
                && s.rnd.nextDouble() < 0.12) {
            s.jumpCd = 18;
            s.vy = vanillaJump(s, mx, mz);   // прыжок на бегу: +0.2 вперёд, дальше летит по инерции
        }
        if (s.blockHitT > 0 && --s.blockHitT == 0 && s.consumeT == 0 && s.bowDraw == 0 && s.boostWait == 0) s.bot.use(false);

        // после блок-стопа: прыжок на игрока (крит) и сброс спринта
        if (s.stopFollow > 0) {
            s.stopFollow--;
            if (ground && flat > 2.6 && flat < 4.6 && !s.jumped && !inWeb) {
                s.vy = vanillaJump(s, fx, fz);
                s.jumped = true;
                s.wtapT = 4;
            }
        }
        // боты посильнее прыгают для критов
        if (s.lv.critJump > 0 && ground && !inWeb && s.jumpCd == 0 && flat < s.lv.reach + 1.2 && flat > 1.8 && s.retreat == 0
                && s.hurtTicks == 0 && s.rnd.nextDouble() < s.lv.critJump) {
            s.vy = 0.42;
            s.jumped = true;
            s.jumpCd = 28;
        }

        // возможности кита: лук, удочка, паутина, блоки, лава и вода, зелья
        s.closing = s.lastFlat - flat;   // > 0: игрок сближается
        s.lastFlat = flat;
        abilities(s, pl, dx, dz, flat, fx, fz);

        // ждёт возвращения стрелы для боубуста: стоит на месте
        if (s.boostWait > 0) {
            s.mvx = 0;
            s.mvz = 0;
        }
        // пока ломает блок, стоит на месте
        if (s.mineBlock != null) {
            s.mvx = 0;
            s.mvz = 0;
            miningTick(s);
        }
        // движение с учётом блоков: ступенька в 1 блок - прыжок, глухая стена - прокопать
        double dxm = s.mvx + s.vx;
        double dzm = s.mvz + s.vz;
        boolean blockedAhead = false;
        // шагаем не больше чем по 0.2 блока за раз: быстрый рывок или отбрасывание не должны перепрыгнуть тонкую стену
        int moveSteps = Math.max(1, (int) Math.ceil(Math.max(Math.abs(dxm), Math.abs(dzm)) / 0.2));
        double stx = dxm / moveSteps, stz = dzm / moveSteps;
        for (int ms = 0; ms < moveSteps; ms++) {
            if (Math.abs(stx) > 1e-9) {
                if (!blocked(s, s.x + stx, s.y, s.z)) s.x += stx;
                else {
                    blockedAhead = true;
                    s.vx = 0;
                    s.mvx = 0;   // как в игре: упёрся в стену - скорость по этой оси пропадает
                    stx = 0;
                }
            }
            if (Math.abs(stz) > 1e-9) {
                if (!blocked(s, s.x, s.y, s.z + stz)) s.z += stz;
                else {
                    blockedAhead = true;
                    s.vz = 0;
                    s.mvz = 0;
                    stz = 0;
                }
            }
        }
        if (blockedAhead && ground) {
            double ml2 = Math.max(1e-6, Math.hypot(dxm, dzm));
            double ndx = dxm / ml2, ndz = dzm / ml2;
            if (!blocked(s, s.x + ndx * 0.5, s.y + 1.0, s.z + ndz * 0.5) && !oppUp1) {
                s.vy = 0.42;   // ступенька в 1 блок: запрыгнуть
            } else {
                // стена: быстрее обойти или пробить? (узкую стенку обходим, широкую пробиваем, к постройкам игрока привыкаем)
                int[] plan = wallPlan(s, ndx, ndz);
                if (s.wallBumpT == 0) {
                    s.wallBumpT = 40;
                    s.wallCount++;   // нарвались на очередную стену
                }
                if (plan[2] == 1) {
                    if (s.mineCd == 0 && s.hurtTicks == 0) mine(s, ndx, ndz);
                } else if (s.detour == 0) {
                    s.detour = 14 + plan[1] * 6;   // обходим со стороны, где стена уже
                    s.strafeDir = plan[0];
                    s.strafeT = s.detour;
                }
            }
        }
        s.vx *= ground ? 0.546 : 0.91;
        s.vz *= ground ? 0.546 : 0.91;
        // трение собственного движения бота — по ванильным правилам: блок под ногами, вода, лава
        double[] mfr = {s.mvx, s.mvz};
        VanillaMove.friction(mfr, ground, slip, inWater, inLava);
        s.mvx = mfr[0];
        s.mvz = mfr[1];
        if (s.vy > 0 && cell(s, s.x, s.y + 1.85 + s.vy, s.z).getType().isSolid()) s.vy = 0;   // удар головой о потолок: подъём обрывается
        if (s.vy > 0.42) s.vy = 0.42;   // выше обычного прыжка (около 1,25 блока) подпрыгнуть нельзя: так ограничен и толчок от стрелы и удочки
        // падение проверяем по шагам: быстрое падение не должно пролетать сквозь пол в один блок толщиной
        double fallY = s.y, fallStep = s.vy / Math.max(1, (int) Math.ceil(Math.abs(s.vy) / 0.25));
        int fallSteps = Math.max(1, (int) Math.ceil(Math.abs(s.vy) / 0.25));
        boolean landed = false;
        for (int fs = 0; fs < fallSteps; fs++) {
            fallY += fallStep;
            if (fallStep < 0) {
                double gs = groundBelow(s, s.x, fallY, s.z);
                if (fallY <= gs) {
                    fallY = gs;
                    landed = true;
                    break;
                }
            } else if (cell(s, s.x, fallY + 1.85, s.z).getType().isSolid()) {
                fallY -= fallStep;   // голова упёрлась в потолок
                s.vy = 0;
                break;
            }
        }
        s.y = fallY;
        s.vy = landed ? 0 : (s.vy - 0.08) * 0.98;
        double g2 = groundBelow(s, s.x, s.y, s.z);
        if (s.y <= g2) {
            s.y = g2;
            s.vy = 0;
        }
        if (s.y < FLOOR - 10) {
            roundEnd(s, true);
            return;
        }
        s.x = Math.max(MIN_X, Math.min(MAX_X, s.x));
        s.z = Math.max(MIN_Z, Math.min(MAX_Z, s.z));
        for (int i = s.hist.length - 1; i > 0; i--) s.hist[i] = s.hist[i - 1];
        s.hist[0] = new double[]{s.x, s.y, s.z};

        // человеческие мелочи: лёгкое "плавание" прицела и редкие приседания в ближнем бою
        double wob = 0;   // прежнее синусоидальное покачивание убрано: у людей голова 30% тиков неподвижна, неточность теперь в самом прицеле
        if (s.sneakT > 0) s.sneakT--;
        else if (s.lv.idx() >= 1 && ground && flat > 2.0 && flat < 5.0 && s.consumeT == 0 && s.bowDraw == 0 && s.rnd.nextDouble() < 0.004) {
            s.sneakT = 5 + s.rnd.nextInt(4);
        }
        s.bot.move(s.x, s.y, s.z, (float) (s.yaw + wob), (float) (s.pitch + wob * 0.4), s.sneakT > 0, s.sprint && s.sneakT == 0);

        // ваши стрелы и поплавок попадают в бота (бот - не настоящая сущность)
        projectiles(s);

        // удар бота
        // Те же правила, что для ударов игрока по боту: хитбокс с запасом клиента 0.1 (у игрока 0.45) и попадание по позиции,
        // которую бот видит с задержкой реакции (игроку так же засчитывают удар по позициям бота за время пинга).
        // Раньше бот бил строго по текущей позиции и узкому хитбоксу 0.3, а игрок - с запасом: в серии игрок доставал бота
        // на 3.5 блока, бот игрока - только на 3.0.
        double reach = boxDist(s.x, s.y + 1.62, s.z, pl.getX(), pl.getY(), pl.getZ());
        // увиденная позиция годится, только если игрок реально мог пройти это расстояние за время реакции
        // (после телепорта или начала раунда в истории лежат старые точки - по ним бить нельзя)
        if (Math.hypot(tp[0] - pl.getX(), tp[1] - pl.getZ()) < 1.3) reach = Math.min(reach, boxDist(s.x, s.y + 1.62, s.z, tp[0], pl.getY(), tp[1]));
        // пока бот копает блок, он занят киркой и не бьёт (иначе он "бьёт через стену", пока ещё не докопал)
        // подгоняем клик под окно неуязвимости: сильные боты бьют ровно когда оно открывается, а не мимо
        if (s.lv.idx() >= 4) {
            int nd = p.getNoDamageTicks();
            if (nd > 10 && nd <= 14 && s.atkCd > nd - 10) s.atkCd = nd - 10;
        }
        // бот кликает постоянно с КПС своего тира (E 6.5 ... A 17), пока не занят едой, луком, киркой; попадает, если навёлся и достаёт
        // в паутине чередует рубку и ответные удары, одновременно оба действия не выполняет
        boolean canClick = s.botHand.name().endsWith("_SWORD") && reach <= s.lv.reach + 2.5 && s.atkCd == 0 && s.consumeT == 0 && s.bowDraw == 0 && s.mineBlock == null && s.boostWait == 0
                && (!s.inWebNow||s.webFighting);
        double cpsNow = s.lv.cps * 0.88 * (s.pressure > 0 ? 1.06 : 1.0) * (s.persona == 1 ? 1.04 : 1.0) * (s.tilt > 0.3 ? 1.02 : 1.0);
        int clicksNow = s.clicks.tick(cpsNow, s.rnd, canClick);   // клики ритмом своего стиля; на высоких КПС бывает больше одного клика за тик
        if (canClick && clicksNow > 0) {
            for (int ci = 0; ci < clicksNow; ci++) s.bot.swing();
            if (reach <= s.lv.reach) {
            // блок-хиттинг: удар - короткий блок мечом - удар (режет входящий урон вдвое)
            // (только сильные боты и не каждый удар: иначе бот постоянно "в блоке" и кажется неуязвимым)
            // блок-хит: до тира C нет совсем, C изредка, B почаще, A почти всегда
            double blockHitChance = s.lv.idx() == 2 ? 0.15 : (s.lv.idx() == 3 ? 0.45 : (s.lv.idx() >= 4 ? 0.9 : 0));
            if (s.rnd.nextDouble() < blockHitChance && s.consumeT == 0 && s.bowDraw == 0 && s.boostWait == 0) {
                s.blockHitT = 3;
                s.bot.use(true);
            }
            // метко, когда игрок стоит или завяз, хуже, когда он быстро двигается
            double acc = s.lv.accuracy * (1.0 - Math.min(0.25, Math.hypot(s.pvx, s.pvz) * 0.7)) + (playerStuck ? 0.15 : 0) + (s.antiHeal > 0 ? 0.1 : 0);
            acc = Math.min(0.98, acc);
            boolean falling = (s.jumped || s.highGround) && s.vy < -0.05 && s.y > g2 + 0.05;
            // сквозь стены, блоки и паутину бот не бьёт: видна середина тела и ещё голова или ноги
            boolean visible = sight(s, s.x, s.y + 1.5, s.z, pl.getX(), pl.getY() + 1.0, pl.getZ())
                    && (sight(s, s.x, s.y + 1.5, s.z, pl.getX(), pl.getY() + 1.7, pl.getZ()) || sight(s, s.x, s.y + 1.5, s.z, pl.getX(), pl.getY() + 0.2, pl.getZ()));
            // прицел неидеален: удар проходит, только если бот реально смотрит на игрока (с поправкой на реакцию тира и покачивание прицела)
            double toP = Math.toDegrees(Math.atan2(-(pl.getX() - s.x), pl.getZ() - s.z));
            double toSeen = Math.toDegrees(Math.atan2(-(tp[0] - s.x), tp[1] - s.z));   // куда бот видит игрока (с задержкой реакции)
            double aimErr = Math.min(Math.abs(((toP - (s.yaw + wob) + 540) % 360) - 180), Math.abs(((toSeen - (s.yaw + wob) + 540) % 360) - 180));
            double aimTol = Math.toDegrees(Math.atan2(0.42, Math.max(1.0, Math.hypot(pl.getX() - s.x, pl.getZ() - s.z) + 0.3)))
                    + new double[]{0, 7, 5, 3.5, 2.5, 2.0}[s.lv.idx()] + Math.max(0, -s.tilt) * 3.0;   // после проигрыша прицел хуже
            if (aimErr <= aimTol && visible && (!s.inWebNow||s.webFighting) && s.rnd.nextDouble() < acc && p.getNoDamageTicks() <= 10) {   // окно неуязвимости: следующий удар проходит, когда осталось 10 тиков из 20
                botHits(s, dx, dz, flat, falling);
                // КОМБО: после удара бот не отходит и не занимается блоками, а бежит за отброшенным игроком и бьёт ровно когда кончится
                // окно неуязвимости (через 10 тиков). Так получается серия ударов, а не "один удар и пауза".
                s.comboT = 16;
                s.comboHits++;
                s.pressure = Math.max(s.pressure, 14);
                s.retreat = 0;
                s.strafeT = Math.max(s.strafeT, 6);
            }
            }
        }
        // взмахи издалека: люди машут мечом и на подходе (2.6 взмаха в секунду дальше 6 блоков), сериями с паузами
        if (!canClick && reach > s.lv.reach + 2.5 && reach < 16 && s.atkCd == 0 && s.consumeT == 0 && s.bowDraw == 0 && s.mineBlock == null
                && s.boostWait == 0 && !s.inWebNow && s.switchCd == 0 && (s.botHand == null || s.botHand.name().endsWith("_SWORD"))
                && (s.ticks / 16) % 3 != 0 && s.rnd.nextDouble() < 0.19) {
            s.bot.swing();
        }
        if (s.ticks % 10 == 0) hud(s);
        if (s.ticks % 40 == 0) {
            p.setFoodLevel(20);
            p.setSaturation(20f);
        }
    }

    /** Время ломания блока алмазной киркой и разрезания паутины мечом, тики: общее для всех тиров (инструмент у всех один). */
    private static final int MINE_TICKS = 5, WEB_CUT_TICKS = 12;
    /** Тактика «столб вверх и прыжок» убрана: бот так не делает. */
    private static final boolean PILLAR = false;
    /** Заготовленные техники блокплейсмента (god method и т.п.) отключены: блоки используются по ситуации (blockBrain). */
    private static final boolean SCRIPTS = false;
    /** Профили игроков между боями: блоков, удочек, луков, лечений в минуту и КПС (скользящее среднее). */
    private static final Map<UUID, double[]> PROFILES = new HashMap<UUID, double[]>();
    /** Учебный режим, выбранный командой, ждёт начала боя. */
    private final Map<UUID, String> pendingDrill = new HashMap<UUID, String>();
    /** Игроки, которые запускают бесконечный режим (ждут начала боя). */
    private final Map<UUID, Double> pendingEndless = new HashMap<UUID, Double>();
    private static final String[] DRILLS = {"rod", "blocks", "web", "lava", "bow", "combo"};

    private static double clamp01(double v) {
        return Math.max(0, Math.min(1, v));
    }

    /** Сколько раз в минуту игрок делал действие (с учётом прошлых боёв: сначала верим прошлому, через минуту - текущему). */
    private double rate(Sess s, int idx, int count) {
        double minutes = Math.max(0.4, s.ticks / 1200.0);
        double cur = count / minutes;
        double w = clamp01(s.ticks / 1200.0);
        return s.prior == null ? cur : s.prior[idx] * (1 - w) + cur * w;
    }

    private double blockLove(Sess s) {
        return clamp01(rate(s, 0, s.pBlocks) / 10.0);
    }

    private double rodLove(Sess s) {
        return clamp01(rate(s, 1, s.pRods) / 6.0);
    }

    private double bowLove(Sess s) {
        return clamp01(rate(s, 2, s.pBows) / 4.0);
    }

    private double healLove(Sess s) {
        return clamp01(rate(s, 3, s.pHeals) / 3.0);
    }

    /** Запомнить привычки игрока после боя. */
    private void saveProfile(Sess s) {
        if (s.ticks < 300) return;
        double minutes = Math.max(0.5, s.ticks / 1200.0);
        double[] cur = {s.pBlocks / minutes, s.pRods / minutes, s.pBows / minutes, s.pHeals / minutes, s.pSwings / minutes / 60.0};
        double[] old = PROFILES.get(s.p.getUniqueId());
        if (old != null) for (int i = 0; i < cur.length; i++) cur[i] = old[i] * 0.5 + cur[i] * 0.5;
        PROFILES.put(s.p.getUniqueId(), cur);
    }
    private static final boolean TRACE = Boolean.getBoolean("apex.bottrace");
    /** Для тестов: принудительно запускать одну технику (-Dapex.botscript=GOD и т.п.). */
    private static final Script FORCE_SCRIPT = forced();

    private static Script forced() {
        String v = System.getProperty("apex.botscript");
        if (v == null) return null;
        try {
            return Script.valueOf(v);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Отладочный след приёмов бота (включается флагом -Dapex.bottrace=true на тестовом сервере). */
    private void trace(Sess s, String what) {
        if (TRACE) plugin.getLogger().info("BOTTRACE " + s.lv.en + " t=" + s.ticks + " " + what);
        // счётчик решений бота за бой: без флага трассировки по нему видно, что бот реально делал (итог пишется в конце боя)
        String key = what.length() > 40 ? what.substring(0, 40) : what;
        Integer n = s.decisions.get(key);
        s.decisions.put(key, n == null ? 1 : n + 1);
    }

    /** Одна строка в лог в конце боя: сколько раз и какие тактики применил бот. */
    private void logDecisions(Sess s) {
        if (s.decisions.isEmpty()) return;
        List<Map.Entry<String, Integer>> list = new ArrayList<Map.Entry<String, Integer>>(s.decisions.entrySet());
        java.util.Collections.sort(list, new java.util.Comparator<Map.Entry<String, Integer>>() {
            public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) {
                return b.getValue() - a.getValue();
            }
        });
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(14, list.size()); i++) sb.append(i == 0 ? "" : "; ").append(list.get(i).getKey()).append(" x").append(list.get(i).getValue());
        plugin.getLogger().info("BotDuel итог: " + s.p.getName() + " vs " + s.lv.en + " (" + s.kit.id + "), " + s.ticks / 20 + " с. Тактики: " + sb);
    }

    private void hold(Sess s, Material m, int ticks) {
        // смена предмета в руке занимает время: пока рука не перестроилась, следующее действие (лук после удочки и т.п.) невозможно
        if (s.botHand != m) s.switchCd = new int[]{0, 8, 6, 4, 3, 2}[s.lv.idx()];
        s.bot.equip(0, m==s.sword.getType()?s.sword:m == Material.POTION ? new ItemStack(m, 1, (short) 8229) : new ItemStack(m));
        s.holdT = ticks;
        s.botHand = m;
    }

    private double skill(Sess s) {
        return 0.03 + 0.03 * s.lv.idx();   // шанс применить умение на тик, когда оно доступно
    }

    /** Бот ставит блок как игрок: в пределах вытянутой руки, к соседнему твёрдому блоку, без стены на линии. */
    private boolean canPlace(Sess s, Block t, double maxDist) {
        double cx = t.getX() + 0.5, cy = t.getY() + 0.5, cz = t.getZ() + 0.5;
        double ex = s.x, ey = s.y + 1.62, ez = s.z;
        double dist = Math.sqrt((cx - ex) * (cx - ex) + (cy - ey) * (cy - ey) + (cz - ez) * (cz - ez));
        if (dist > maxDist) return false;
        // опора как у игрока: блок ставится на твёрдый блок под ним или на бок соседнего блока, который сам стоит на опоре.
        // Висящие в воздухе цепочки (блок, пустота, блок) так не получаются.
        boolean support = t.getRelative(0, -1, 0).getType().isSolid();
        if (!support) {
            int[][] side = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            for (int[] n : side) {
                Block nbk = t.getRelative(n[0], 0, n[1]);
                if (nbk.getType().isSolid() && nbk.getRelative(0, -1, 0).getType().isSolid()) {
                    support = true;
                    break;
                }
            }
        }
        return support && sight(s, ex, ey, ez, cx, cy, cz);
    }

    /** Пересекается ли клетка с хитбоксом игрока (он стоит в этой клетке или касается её). */
    private boolean overlapsPlayer(Sess s, Block b) {
        Location l = s.p.getLocation();
        double x0 = l.getX() - 0.35, x1 = l.getX() + 0.35, z0 = l.getZ() - 0.35, z1 = l.getZ() + 0.35;
        double y0 = l.getY() - 0.05, y1 = l.getY() + 1.85;
        return b.getX() < x1 && b.getX() + 1 > x0 && b.getZ() < z1 && b.getZ() + 1 > z0 && b.getY() < y1 && b.getY() + 1 > y0;
    }

    private void put(Sess s, Block b, Material m) {
        // как в игре: твёрдый блок нельзя поставить туда, где стоит игрок (иначе он застрянет внутри)
        if (m.isSolid() && overlapsPlayer(s, b)) return;
        // и нельзя ставить его рядом с игроком, который движется или летит: сервер и клиент по-разному видят коллизию, сервер пишет
        // "moved wrongly!" и откатывает игрока назад. Со стороны это выглядит как будто бот "притягивает" к себе после удочки или боубуста.
        if (m.isSolid()) {
            // блок не ставим туда, где игрок окажется в ближайшие тики (иначе откат позиции). Раньше проверка была по расстоянию
            // и отказывала почти всегда, когда игрок рядом и бежит; теперь отказ только если блок реально попадает на его траекторию.
            Location pl = s.p.getLocation();
            boolean airborne = !s.p.isOnGround();
            double hw = 0.55 + (airborne ? 0.25 : 0);
            double y0 = pl.getY() - 0.2 - (airborne ? 0.6 : 0), y1 = pl.getY() + 2.0 + (airborne ? 0.6 : 0);
            boolean clash = false;
            for (int k = 0; k <= 3 && !clash; k++) {
                double qx = pl.getX() + s.pvx * k, qz = pl.getZ() + s.pvz * k;
                clash = b.getX() < qx + hw && b.getX() + 1 > qx - hw && b.getZ() < qz + hw && b.getZ() + 1 > qz - hw
                        && b.getY() < y1 && b.getY() + 1 > y0;
            }
            if (clash) {
                trace(s, "блок не ставлю: попадёт на траекторию игрока (риск отката позиции)");
                return;
            }
        }
        boolean coverHadSight=m==Material.SANDSTONE&&(s.retreat>0||s.inWebNow)
                &&sight(s,s.x,s.y+1.5,s.z,s.p.getLocation().getX(),s.p.getLocation().getY()+1,s.p.getLocation().getZ());
        s.lookX = b.getX() + 0.5;
        s.lookY = b.getY() + 0.5;
        s.lookZ = b.getZ() + 0.5;
        s.lookT = Math.max(s.lookT, 2);
        if (m == Material.STATIONARY_LAVA || m == Material.STATIONARY_WATER) {
            // жидкость ставим "текучим" блоком-источником, как из ведра: так она растекается; "стационарный" тип сам не растекается
            b.setTypeIdAndData((m == Material.STATIONARY_LAVA ? Material.LAVA : Material.WATER).getId(), (byte) 0, true);
        } else {
            b.setType(m);
        }
        s.placed.add(pos(b.getX(), b.getY(), b.getZ()));
        if (m == Material.STATIONARY_LAVA || m == Material.STATIONARY_WATER) {
            // ведро опустело: его можно подобрать обратно, пока жидкость не растеклась далеко
            s.fluids.add(new int[]{b.getX(), b.getY(), b.getZ(), m == Material.STATIONARY_LAVA ? 1 : 2, s.ticks, 1});
            s.emptyBuckets++;
        }
        groundAttempt(s,b,m,coverHadSight);
        s.world.playSound(b.getLocation(), m == Material.WEB ? Sound.DIG_GRASS : Sound.DIG_STONE, 1f, 1f);
    }

    /**
     * Забрать лаву или воду обратно в пустое ведро: и свою, и вылитую игроком. Реакция по тиру: E ~2 с, D ~1.3 с, C ~0.8 с, B ~0.4 с, A ~0.2 с.
     * Своя жидкость сначала успевает поработать (лава жжёт), потом собирается.
     */
    private boolean pickupFluid(Sess s) {
        if (s.emptyBuckets <= 0 || s.fluids.isEmpty() || s.actCd > 0) return false;
        int react = new int[]{0, 40, 26, 16, 8, 4}[s.lv.idx()];
        for (java.util.Iterator<int[]> it = s.fluids.iterator(); it.hasNext(); ) {
            int[] f = it.next();
            Block fb = s.world.getBlockAt(f[0], f[1], f[2]);
            Material fm = fb.getType();
            boolean lava = fm == Material.LAVA || fm == Material.STATIONARY_LAVA;
            boolean water = fm == Material.WATER || fm == Material.STATIONARY_WATER;
            if (!lava && !water) {
                it.remove();
                continue;
            }
            if (fb.getData() != 0) continue;   // растекается, не источник
            double dd = Math.sqrt((f[0] + 0.5 - s.x) * (f[0] + 0.5 - s.x) + (f[1] + 0.5 - (s.y + 1.5)) * (f[1] + 0.5 - (s.y + 1.5))
                    + (f[2] + 0.5 - s.z) * (f[2] + 0.5 - s.z));
            int minAge = react + (f[5] == 1 ? 24 : 0);
            if (s.ticks - f[4] < minAge || dd > 4.5) continue;
            fb.setTypeIdAndData(0, (byte) 0, false);
            s.placed.remove(pos(f[0], f[1], f[2]));
            it.remove();
            s.emptyBuckets--;
            if (lava) s.lavas++;
            else s.waters++;
            hold(s, Material.BUCKET, 10);
            s.bot.swing();
            s.world.playSound(fb.getLocation(), lava ? Sound.LAVA_POP : Sound.SPLASH, 0.8f, 1f);
            s.actCd = 6;
            trace(s, "забрал " + (lava ? "лаву" : "воду") + " в ведро");
            return true;
        }
        return false;
    }

    private boolean inBounds(int x, int y, int z) {
        return x >= (int) MIN_X && x <= (int) MAX_X && z >= (int) MIN_Z && z <= (int) MAX_Z && y >= BUILD_MIN_Y && y <= BUILD_MAX_Y;
    }

    /* ------------------------------ блоки: бот сам придумывает постройку ------------------------------ */

    private BlockPlanner.Grid gridOf(final World w) {
        return new BlockPlanner.Grid() {
            public boolean solid(int x, int y, int z) {
                return w.getBlockAt(x, y, z).getType().isSolid();
            }
        };
    }

    private boolean hasNeighborSolid(Block t) {
        return t.getRelative(0, -1, 0).getType().isSolid() || t.getRelative(1, 0, 0).getType().isSolid() || t.getRelative(-1, 0, 0).getType().isSolid()
                || t.getRelative(0, 0, 1).getType().isSolid() || t.getRelative(0, 0, -1).getType().isSolid() || t.getRelative(0, 1, 0).getType().isSolid();
    }

    /**
     * Бот сам решает, зачем ему блоки, и сам придумывает постройку: по обстановке выбирается цель (укрыться, остановить игрока,
     * ускориться, ловушка), а BlockPlanner перебором находит самую короткую расстановку, которая цель достигает. Готовых узоров нет.
     * Возвращает true, если в этот тик бот занят постройкой.
     */
    private boolean plannerTick(Sess s, Location pl, double flat, double fx, double fz) {
        if (!s.kit.blocks || s.blocks <= 0 || s.bowDraw > 0 || s.boostWait > 0 || s.consumeT > 0 || s.mineBlock != null) {
            s.bp = null;
            return false;
        }
        if (s.bp != null) return runPlan(s, pl);
        if (s.bpCd > 0) {
            s.bpCd--;
            return false;
        }
        if (s.hurtTicks > 0 || (s.comboT > 0 && flat < 3.6)) return false;
        int idx = s.lv.idx();
        boolean drill = "blocks".equals(s.drill);
        if (!drill && s.brain.block() <= 0.05) return false;
        ItemStack hand = s.p.getItemInHand();
        boolean bowDrawn = hand != null && hand.getType() == Material.BOW && flat > 6;
        boolean stuck = cell(s, pl.getX(), pl.getY() + 0.1, pl.getZ()).getType() == Material.WEB;
        boolean rusher = s.brain.arch == CombatBrain.Arch.RUSHER;
        double uStop = 0, uCover = 0, uSpeed = 0, uTrap = 0, uStep = 0;
        // игрок выше (башня, мост, чужая лестница): строим к нему ступени, а не стоим внизу
        double rise = pl.getY() - s.y;
        if (rise >= 1.2 && rise <= 3.6 && flat < 5.5 && idx >= 2) uStep = 0.8;
        if (s.closing > 0.12 && Math.hypot(s.pvx, s.pvz) > 0.12 && flat > 3.0 && flat < 6.0) uStop = 0.6 + (rusher ? 0.25 : 0);
        else if (flat > 3.2 && flat < 8.0 && s.closing > 0.02) uStop = 0.52;   // игрок приближается: заранее перекрыть путь, а не ждать вплотную
        if ((s.retreat > 3 && flat > 2.0 && flat < 9.0) || bowDrawn) uCover = 0.85;
        if (flat > 8.0 && s.closing < 0.2 && s.brain.intent != CombatBrain.Intent.RESET) uSpeed = 0.5 + (idx >= 5 ? 0.15 : 0);
        if (stuck && flat > 2.0 && flat < 4.4) uTrap = 0.75;
        if(!drill){uCover*=s.memory.weight(TacticMemory.Action.COVER,flat,s.ticks,s.lv.idx());
            if(!tacticAvailable(s,TacticMemory.Action.COVER,flat))uCover=0;}
        BlockPlanner.Goal goal = null;
        double best = 0.45;
        double[] us = {uStop, uCover, uSpeed, uTrap, uStep};
        BlockPlanner.Goal[] gs = BlockPlanner.Goal.values();   // STOP, COVER, SPEED, TRAP, STEP
        for (int i = 0; i < gs.length; i++) {
            double u = us[i] + s.rnd.nextDouble() * 0.05;
            if (u > best) {
                best = u;
                goal = gs[i];
            }
        }
        if (goal == null) return false;
        double eager = drill ? 0.9 : Math.min(0.97, (0.5 + 0.09 * idx) * (s.persona == 4 ? 1.4 : 1.0) * s.brain.block());   // доп. предметы бот использует охотно, а не «только мечом»
        if (s.rnd.nextDouble() > eager) return false;
        BlockPlanner.Plan plan = makePlan(s, goal, pl);
        if (plan == null) {
            s.bpCd = 14;
            return false;
        }
        s.bp = plan;
        s.bpStep = 0;
        s.bpWait = 0;
        s.bpAge = 0;
        s.bpFail = 0;
        s.bpReplan = 0;
        trace(s, "блоки: придумал " + goal + " из " + plan.cells.size() + " блоков");
        return true;
    }

    /** Придумать постройку под цель с учётом тира: чем сильнее бот, тем глубже и шире перебор. */
    private BlockPlanner.Plan makePlan(Sess s, BlockPlanner.Goal goal, Location pl) {
        int idx = s.lv.idx();
        int depth = new int[]{0, 2, 3, 3, 4, 5}[idx], beam = new int[]{0, 4, 6, 8, 14, 16}[idx];
        BlockPlanner.Plan plan = BlockPlanner.plan(goal, gridOf(s.world), s.x, s.y, s.z, pl.getX(), pl.getY(), pl.getZ(), depth, beam, idx >= 4, s.rnd);
        if (plan == null || plan.cells.isEmpty() || plan.cells.size() > s.blocks) return null;
        return plan;
    }

    private boolean runPlan(Sess s, Location pl) {
        BlockPlanner.Plan plan = s.bp;
        if (++s.bpAge > 100) {
            endPlan(s, "устарел");
            return false;
        }
        if (s.bpWait > 0) {
            s.bpWait--;
            return true;
        }
        if (s.bpStep >= plan.cells.size()) {
            finishPlan(s, pl);
            return true;
        }
        int[] c = plan.cells.get(s.bpStep);
        Block t = s.world.getBlockAt(c[0], c[1], c[2]);
        if (t.getType().isSolid()) {
            s.bpStep++;
            return true;
        }
        double d = Math.sqrt((c[0] + 0.5 - s.x) * (c[0] + 0.5 - s.x) + (c[1] + 0.5 - (s.y + 1.62)) * (c[1] + 0.5 - (s.y + 1.62))
                + (c[2] + 0.5 - s.z) * (c[2] + 0.5 - s.z));
        if (d > 4.3 && s.bpReplan < 2) {   // игрок или бот сдвинулись: обстановка другая, придумываем заново
            BlockPlanner.Plan np = makePlan(s, plan.goal, pl);
            s.bpReplan++;
            if (np == null) {
                endPlan(s, "обстановка изменилась");
                return false;
            }
            s.bp = np;
            s.bpStep = 0;
            s.bpFail = 0;
            return true;
        }
        if (t.getType() != Material.AIR || d > 4.5 || !inBounds(t.getX(), t.getY(), t.getZ()) || !hasNeighborSolid(t)) {
            if (++s.bpFail > 3) {
                endPlan(s, "не вышло поставить: " + (t.getType() != Material.AIR ? "занято " + t.getType() : d > 4.5 ? "далеко " + String.format("%.1f", d)
                        : !inBounds(t.getX(), t.getY(), t.getZ()) ? "вне арены y=" + t.getY() : "нет опоры y=" + t.getY()));
            }
            return true;
        }
        // сначала поворачиваемся к клетке (до ~8 тиков), и только потом ставим: блок идёт туда, куда бот смотрит
        s.lookX = c[0] + 0.5;
        s.lookY = c[1] + 0.5;
        s.lookZ = c[2] + 0.5;
        s.lookT = 3;
        double wantYaw = Math.toDegrees(Math.atan2(-(s.lookX - s.x), s.lookZ - s.z));
        double yawDiff = Math.abs(((wantYaw - s.yaw + 540) % 360) - 180);
        // сильные боты доворачиваются мгновенно: ждут только при большом развороте и не дольше пары тиков
        int alignMax = new int[]{0, 8, 6, 4, 2, 1}[s.lv.idx()];
        if (yawDiff > (s.lv.idx() >= 4 ? 55 : 30) && s.bpAlign++ < alignMax) return true;
        s.bpAlign = 0;
        put(s, t, Material.SANDSTONE);
        if (t.getType() == Material.AIR) {   // put отказал (слишком близко к игроку): чуть ждём
            if (++s.bpFail > 8) endPlan(s, "мешает игрок");
            s.bpWait = 2;
            return true;
        }
        s.blocks--;
        hold(s, Material.SANDSTONE, 8);
        s.bot.swing();
        s.bpStep++;
        // сильные боты ставят блоки каждый тик-два, как игроки с быстрым кликом; слабые медленнее
        // Паузы между блоками (тиков): E 8, D 5, C 3, B 2, A 1 - тир A заметно быстрее D (около 10 блоков/с против 3-4)
        s.bpWait = new int[]{0, 8, 5, 3, 2, 1}[s.lv.idx()];
        return true;
    }

    private void finishPlan(Sess s, Location pl) {
        BlockPlanner.Plan plan = s.bp;
        switch (plan.goal) {
            case SPEED:
                s.hopT = 90;   // потолок готов: быстро прыгаем, ударяясь головой, и разгоняемся
                break;
            case TRAP:
                if (plan.breakIdx >= 0) {
                    int[] c = plan.cells.get(plan.breakIdx);
                    mineBlock(s, s.world.getBlockAt(c[0], c[1], c[2]));   // ломаем середину столба и бьём через проём
                }
                s.pressure = Math.max(s.pressure, 14);
                break;
            case STOP:
                s.pressure = Math.max(s.pressure, 8);
                break;
            case STEP:
                s.pressure = Math.max(s.pressure, 12);   // лестница готова: поднимаемся и бьём сверху вниз
                break;
            default:
                break;
        }
        trace(s, "блоки: " + plan.goal + " построена");
        endPlan(s, null);
    }

    private void endPlan(Sess s, String why) {
        if (why != null) trace(s, "блоки: план оборван (" + why + ")");
        s.bp = null;
        s.bpCd = Math.max(10, 46 - 7 * s.lv.idx());   // новая постройка может начаться уже через ~0,5-2 с
    }

    /**
     * Понимание обстановки: насколько сейчас полезен каждый инструмент (0..1), исходя из того, что реально происходит на арене:
     * дистанция, летит ли игрок, видна ли цель, бежит ли он на бота, застрял ли в паутине, горит ли, натянул ли лук, есть ли у бота
     * блоки, стрелы и вёдра. Эти оценки входят в планировщик боя и меняют, чем бот пользуется чаще, а чем реже.
     */
    private void tactics(Sess s, Player p, Location pl, double flat, boolean playerStuck, CombatBrain.Obs ob) {
        boolean los = sight(s, s.x, s.y + 1.5, s.z, pl.getX(), pl.getY() + 1.0, pl.getZ());
        boolean air = !p.isOnGround();
        double spd = Math.hypot(s.pvx, s.pvz);
        boolean closing = s.closing > 0.12;
        boolean high = pl.getY() > s.y + 1.3;
        ItemStack hand = p.getItemInHand();
        boolean bowDrawn = hand != null && hand.getType() == Material.BOW && flat > 6;
        Material under = cell(s, pl.getX(), pl.getY() + 0.1, pl.getZ()).getType();
        boolean inLava = under == Material.LAVA || under == Material.STATIONARY_LAVA;
        ob.oppDot = inLava ? 8 : (p.getFireTicks() > 0 ? 2 : 0);
        ob.myDot = s.fireT > 0 ? 2 : 0;
        // удочка: хороша на средней дистанции, особенно по летящему и набегающему игроку
        double r = 0.3;
        if (flat > 3.0 && flat < 6.8) r += 0.3;
        else if (flat < 2.4 && s.lv.idx() < 4) r -= 0.2;
        if (air) r += 0.35;
        if (closing && spd > 0.2) r += 0.2;
        ob.uRod = los ? clamp01(r) : 0;
        // лук: издалека по тому, кто не бежит на нас; по башне и стоящему ещё лучше
        double b = 0.05;
        if (los && flat > 6 && s.arrows > 0) {
            b = clamp01((flat - 5) / 12.0) * (spd < 0.12 ? 1.0 : 0.6) * (closing ? 0.5 : 1.0);
            if (high) b += 0.2;
        }
        ob.uBow = clamp01(b);
        // блоки: нужнее всего против набега и против лучника; мало блоков - берегём
        double bl = 0.5;
        if (closing && flat > 3.0 && flat < 5.6) bl += 0.4;
        if (bowDrawn) bl += 0.3;
        if (high) bl += 0.2;
        if (s.blocks < 8) bl -= 0.25;
        ob.uBlock = clamp01(bl);
        // лава: игрок в паутине - лучший момент; бежит прямо на бота - лава на пути; в воздухе и без вёдер - нет
        double lv = 0.25;
        if (playerStuck) lv = 1.0;
        else if (closing && flat > 3.0 && flat < 4.4 && Math.abs(s.latEma) < 0.3) lv = 0.5;
        if (air) lv *= 0.5;
        if (inLava || s.lavas <= 0) lv = 0;
        if (lv > 0 && nearbyLava(s) != null) lv *= 0.3;   // своя лава рядом: осторожно
        ob.uLava = clamp01(lv);
        // паутина: полезна по прыгающему (приземлится в неё) и набегающему игроку
        double w = 0.4;
        if (air) w += 0.35;
        if (closing) w += 0.25;
        if (playerStuck || s.webs <= 0) w = 0;
        ob.uWeb = clamp01(w);
    }

    /** Куда смотрит бот (единичный вектор по yaw): блоки ставим туда, куда он реально смотрит, а не «в никуда». */
    private double[] look(Sess s) {
        double r = Math.toRadians(s.yaw);
        return new double[]{-Math.sin(r), Math.cos(r)};
    }

    /** Смотрит ли бот на игрока (отклонение взгляда от направления на игрока меньше ~25 градусов). */
    private boolean lookAt(Sess s, double fx, double fz) {
        double[] lk = look(s);
        return lk[0] * fx + lk[1] * fz >= 0.9;
    }

    /** Поставить блок в конкретную клетку (проверки как у placeFront: свободна, опора, не в боте). */
    private boolean placeAt(Sess s, Block t) {
        if (t.getType() != Material.AIR || !inBounds(t.getX(), t.getY(), t.getZ()) || !canPlace(s, t, 4.0)) return false;
        if (Math.hypot(t.getX() + 0.5 - s.x, t.getZ() + 0.5 - s.z) < 0.8) return false;
        put(s, t, Material.SANDSTONE);
        if (t.getType() == Material.AIR) return false;
        s.blocks--;
        hold(s, Material.SANDSTONE, 8);
        s.bot.swing();
        return true;
    }

    /**
     * Поставить блок перед собой по взгляду: dist вперёд, lat вбок, up вверх. Только если бот смотрит на игрока (до ~25 градусов),
     * клетка свободна, есть опора и она не внутри самого бота.
     */
    private boolean placeFront(Sess s, double dist, double lat, int up, double fx, double fz) {
        double[] lk = look(s);
        if (lk[0] * fx + lk[1] * fz < 0.9) return false;
        double px = -lk[1], pz = lk[0];
        Block t = cell(s, s.x + lk[0] * dist + px * lat, s.y + 0.1 + up, s.z + lk[1] * dist + pz * lat);
        if (t.getType() != Material.AIR || !inBounds(t.getX(), t.getY(), t.getZ()) || !canPlace(s, t, 3.6)) return false;
        if (Math.hypot(t.getX() + 0.5 - s.x, t.getZ() + 0.5 - s.z) < 0.8) return false;
        put(s, t, Material.SANDSTONE);
        if (t.getType() == Material.AIR) return false;   // put отказал (слишком близко к движущемуся игроку)
        s.blocks--;
        hold(s, Material.SANDSTONE, 8);
        s.bot.swing();
        return true;
    }

    /**
     * Блоки по делу и часто: 1) укрытие стенкой перед собой на отходе перед едой; 2) блок-стоп - игрок набегает, ставим на его пути;
     * 3) срезаем стрейф - блок сбоку в сторону, куда он бежит; 4) в начале боя встречаем набег стенкой в два блока;
     * 5) ступенька, если игрок выше. Всё строго перед собой и только когда бот смотрит на игрока.
     * Чем выше тир, тем чаще и тем больше слоёв. Возвращает true, если в этот тик что-то поставил.
     */
    private boolean blockBrain(Sess s, Location pl, double flat, double fx, double fz) {
        if (!s.kit.blocks || s.blocks <= 0 || s.bowDraw > 0 || s.mineBlock != null || s.boostWait > 0 || s.consumeT > 0 || s.hurtTicks > 0) return false;
        if (s.blockUseCd > 0) {
            s.blockUseCd--;
            return false;
        }
        int idx = s.lv.idx();
        boolean drill = "blocks".equals(s.drill);
        if (!drill && s.brain.blockMul <= 0) return false;   // сейчас важнее добить, чем строить
        double eager = drill ? 0.9 : Math.min(0.95, (0.25 + 0.1 * idx) * (s.persona == 4 ? 1.5 : 1.0) * s.brain.block());   // E ~0.35 ... A ~0.75, поправка на план
        int cd = drill ? 3 : Math.max(3, 12 - 2 * idx);
        boolean busyCombo = s.comboT > 0 && flat < 3.6;
        if (busyCombo) return false;

        // 1. укрытие на отходе (перед едой): стенка 3 в ширину и 2 в высоту перед собой
        if (s.retreat > 3 && flat > 2.0 && flat < 8.0 && (drill||tacticAvailable(s,TacticMemory.Action.COVER,flat))) {
            int[][] parts = {{0, 0}, {0, 1}, {1, 0}, {-1, 0}, {1, 1}, {-1, 1}};
            for (int[] pt : parts) {
                if (placeFront(s, 1.4, pt[0], pt[1], fx, fz)) {
                    s.blockUseCd = 2;
                    trace(s, "блоки: укрытие перед отходом/едой");
                    return true;
                }
            }
            return false;
        }
        // 2. БЛОК-СТОП: игрок набегает - блок ему под ноги/на путь, прямо перед его бегом (в точке, куда он прибежит), чтобы сорвать спринт.
        //    C и выше - в два слоя (не перепрыгнет), A и B ещё и боковые блоки: коридор, из которого не свернуть.
        double pspd = Math.hypot(s.pvx, s.pvz);
        if (s.closing > 0.12 && pspd > 0.12 && flat > 3.0 && flat < 5.6 && s.rnd.nextDouble() < eager && lookAt(s, fx, fz)) {
            double bx = pl.getX() + s.pvx * 5, bz = pl.getZ() + s.pvz * 5;   // где игрок будет примерно через 5 тиков
            double ux = s.x - bx, uz = s.z - bz, ul = Math.max(0.001, Math.hypot(ux, uz));
            ux /= ul;
            uz /= ul;
            double sx = bx + ux * 1.5, sz = bz + uz * 1.5;   // чуть впереди него, на линии к боту
            Block t = cell(s, sx, pl.getY() + 0.1, sz);
            if (placeAt(s, t)) {
                if (idx >= 3) placeAt(s, t.getRelative(0, 1, 0));
                if (idx >= 4) {   // коридор: по блоку слева и справа от упора
                    placeAt(s, cell(s, sx - uz * 1.0, pl.getY() + 0.1, sz + ux * 1.0));
                    placeAt(s, cell(s, sx + uz * 1.0, pl.getY() + 0.1, sz - ux * 1.0));
                }
                s.blockUseCd = cd + 2;
                s.stopFollow = Math.max(s.stopFollow, idx >= 3 ? 14 : 0);
                trace(s, "блоки: блок-стоп на пути игрока" + (idx >= 4 ? " с коридором" : ""));
                return true;
            }
        }
        // 2б. игрок летит на бота в прыжке: блок на уровне груди и головы перед собой, чтобы не получить удар сверху
        if (idx >= 3 && !s.p.isOnGround() && s.closing > 0.12 && flat > 1.8 && flat < 4.2 && s.rnd.nextDouble() < eager * 0.6) {
            boolean a = placeFront(s, 1.3, 0, 1, fx, fz);
            boolean b = placeFront(s, 1.3, 0, 0, fx, fz);
            if (a || b) {
                s.blockUseCd = cd + 4;
                trace(s, "блоки: заслон от прыжка игрока");
                return true;
            }
        }
        // 3. срезаем стрейф: игрок бежит вбок, ставим блок сбоку на его пути
        double latV = s.pvx * (-fz) + s.pvz * fx;
        if (Math.abs(latV) > 0.1 && flat > 2.8 && flat < 5.5 && s.rnd.nextDouble() < eager * 0.6) {
            if (placeFront(s, 2.0, Math.signum(latV) * 1.6, 0, fx, fz)) {
                s.blockUseCd = cd + 4;
                trace(s, "блоки: срезаю стрейф");
                return true;
            }
        }
        // 4. начало боя: встречаем набег стенкой в два блока
        if (idx >= 2 && s.ticks < 240 && flat > 5.0 && flat < 10.0 && s.closing > 0.12 && s.rnd.nextDouble() < eager) {
            boolean a = placeFront(s, 1.6, 0, 0, fx, fz);
            boolean b = a && placeFront(s, 1.6, 0, 1, fx, fz);
            if (a) {
                s.blockUseCd = cd * 2;
                trace(s, "блоки: стенка на встречу набегу" + (b ? " (2 блока)" : ""));
                return true;
            }
        }
        // 5. игрок выше: ступень перед собой, чтобы дотянуться
        if (pl.getY() > s.y + 1.3 && flat < 5.0 && s.rnd.nextDouble() < eager) {
            if (placeFront(s, 1.2, 0, 0, fx, fz)) {
                s.blockUseCd = cd;
                trace(s, "блоки: ступень к игроку");
                return true;
            }
        }
        return false;
    }

    private boolean webCover(Sess s,double dx,double dz,double distance){
        if(!s.kit.blocks||s.blocks<=0||s.switchCd>0||s.webCoverBudget<=0||distance<.001)return false;
        double fx=dx/distance,fz=dz/distance;
        for(int up:new int[]{0,1})if(placeFront(s,1.3,0,up,fx,fz)){
            s.webCoverBudget--;s.webCoverCd=up==0?Math.max(3,7-s.lv.idx()):24;s.holdT=Math.max(2,7-s.lv.idx());
            s.webFighting=false;trace(s,"паутина: прикрылся блоком, затем меч или рубка");return true;
        }
        s.webCoverCd=5;return false;
    }

    private boolean rodOpening(Sess s,double distance){
        if(!HumanMovement.followRod(distance,s.hp+s.abs,s.brain.healNow,s.lv.idx())||s.consumeT>0||s.bowDraw>0||s.mineBlock!=null)return false;
        s.rodFollow=12;s.pressure=Math.max(s.pressure,16);s.recovery.reset();s.retreat=0;
        if(!s.botHand.name().endsWith("_SWORD"))s.holdT=Math.min(Math.max(1,s.holdT),Math.max(2,7-s.lv.idx()));
        trace(s,"удочка: короткое окно для смены на меч и захода");return true;
    }

    private void abilities(Sess s, Location pl, double dx, double dz, double flat, double fx, double fz) {
        Kit k = s.kit;
        Player p = s.p;
        // Защита и рубка в паутине выполняются отдельным обработчиком выше.
        if (s.inWebNow) return;
        if(s.rodFollow>0&&flat<=6.5&&s.consumeT==0&&s.mineBlock==null)return;

        // Столб (pillar up): прыжок и блок под ноги на верхней точке, до 3 раз. Потом бот прыгает на игрока сверху с критом.
        if (s.pillarLeft > 0) {
            if (++s.pillarTicks > 90) {   // не получилось построить (нет опоры, помешали): отменяем
                trace(s, "столб: таймаут (grounded=" + (s.y <= groundBelow(s, s.x, s.y, s.z) + 1e-6) + ", y=" + String.format("%.2f", s.y)
                        + ", base=" + String.format("%.2f", s.pillarBase) + ")");
                s.pillarLeft = 0;
                s.pillarCd = 240;
                return;
            }
            s.mvx = s.mvz = 0;   // сами не двигаемся, но отбрасывание от ударов работает как обычно
            if (Math.hypot(s.x - s.pillarX, s.z - s.pillarZ) > 0.5) {   // сбили со столба - стройку бросаем
                s.pillarLeft = 0;
                s.pillarCd = 160;
                trace(s, "столб: сбит ударом, стройка отменена");
                return;
            }
            double gnow = groundBelow(s, s.x, s.y, s.z);
            boolean grounded = s.y <= gnow + 1e-6;
            if (grounded) {
                s.pillarBase = gnow;   // верх опоры, на которой стоим
                if (s.pillarT > 0) s.pillarT--;
                else {
                    s.vy = 0.42;       // настоящий прыжок
                    s.pillarJump = true;
                }
            } else if (s.pillarJump && s.y >= s.pillarBase + 1.0 && s.vy < 0.2) {
                // блок строго в клетку над опорой и только когда ноги уже выше неё: никаких висящих блоков
                Block target = cell(s, s.x, s.pillarBase + 0.01, s.z);
                if (target.getType() == Material.AIR && inBounds(target.getX(), target.getY(), target.getZ())
                        && target.getRelative(0, -1, 0).getType().isSolid()) {
                    put(s, target, Material.SANDSTONE);
                    trace(s, "столб: блок на y=" + target.getY() + ", осталось " + (s.pillarLeft - 1));
                    s.blocks--;
                    s.pillarLeft--;
                    s.pillarT = 2;
                    hold(s, Material.SANDSTONE, 6);
                    s.bot.swing();
                    s.highGround = true;
                }
                s.pillarJump = false;
            }
            if (s.pillarLeft == 0) s.pillarCd = 240;
            return;
        }
        // идёт техника блокплейсмента (god method и другие): она ведёт бота сама
        if (scriptTick(s, pl, flat)) return;
        if (s.actCd > 0) {
            s.actCd--;
            return;
        }
        double sk = skill(s);
        if (s.switchCd > 0) return;   // рука ещё меняет предмет
        if ("combo".equals(s.drill)) return;   // учебный режим «комбо»: бот только дерётся мечом
        if (plannerTick(s, pl, flat, fx, fz)) {
            s.actCd = 0;   // постройка идёт каждый тик: скорость задают паузы между блоками (bpWait), а не общая пауза действий
            return;
        }
        // идёт комбо: никаких блоков, лавы, паутины и прочего - только бить (удочка против вашего комбо работает отдельно ниже)
        if (s.comboT > 0 && flat < 5.0 && s.hp > 7) return;

        // пока бот ест, пьёт или натягивает лук, больше ничего не делает
        if (s.consumeT > 0 || s.bowDraw > 0) return;

        // забрать жидкость обратно (и свою, и вылитую игроком)
        if (k.lava && pickupFluid(s)) return;

        // вода: только чтобы потушить себя (горим или стоим в лаве). Чужую и свою лаву рядом не заливаем: лава в ведре дорога, её цель - поджечь игрока
        if (k.lava && s.waters > 0 && s.waterCd == 0) {
            Block feet = cell(s, s.x, s.y + 0.1, s.z);
            boolean inLavaNow = feet.getType() == Material.LAVA || feet.getType() == Material.STATIONARY_LAVA;
            if (s.fireT > 15 || inLavaNow) {
                // реакция по тиру: слабый бот замечает пожар и достаёт воду долго, сильный почти сразу
                s.lavaSeenT++;
                int need = new int[]{60, 35, 18, 8, 3, 2}[s.lv.idx()];
                if (s.lavaSeenT >= need && (s.lv.idx() >= 3 || inLavaNow || s.rnd.nextDouble() < 0.02 + 0.04 * s.lv.idx())) {
                    s.lavaSeenT = 0;
                    if (inLavaNow || feet.getType() == Material.AIR) {
                        s.waters--;
                        s.waterCd = 20;
                        put(s, feet, Material.STATIONARY_WATER);
                        hold(s, Material.WATER_BUCKET, 12);
                        s.bot.swing();
                        s.actCd = 8;
                        trace(s, "тушу себя водой");
                        return;
                    }
                }
            } else s.lavaSeenT = 0;
        }

        // вода под ноги игроку: замедляет его (вода тянет вниз и гасит скорость). Рядом с нашей лавой не льём - она превратится в камень
        if (k.lava && s.waters > 0 && s.waterCd == 0 && s.fireT == 0 && flat > 1.8 && flat < 3.9 && s.lv.idx() >= 2
                && s.rnd.nextDouble() < 0.02 + 0.015 * s.lv.idx()) {
            Block t = cell(s, pl.getX(), pl.getY() + 0.1, pl.getZ());
            if (t.getType() == Material.AIR && inBounds(t.getX(), t.getY(), t.getZ()) && !ownFluidNear(s, t, 1, 3) && canPlace(s, t, 3.8)) {
                s.waters--;
                s.waterCd = 140 - 10 * s.lv.idx();
                put(s, t, Material.STATIONARY_WATER);
                hold(s, Material.WATER_BUCKET, 12);
                s.bot.swing();
                s.actCd = 8;
                trace(s, "вода под игрока: замедлить");
                return;
            }
        }

        // лава под ноги игроку
        // A-тир: игрок завяз в паутине - сразу лава на ту же клетку (паутина держит, лава жжёт)
        if (k.lava && s.lv.idx() >= 5 && s.lavas > 0 && s.lavaCd < 60 && flat > 1.5 && flat < 4.2
                && cell(s, pl.getX(), pl.getY() + 0.1, pl.getZ()).getType() == Material.WEB) {
            Block t = cell(s, pl.getX(), pl.getY() + 0.1, pl.getZ());
            if (inBounds(t.getX(), t.getY(), t.getZ()) && canPlace(s, t, 4.2)) {
                s.lavas--;
                s.lavaCd = 80;
                put(s, t, Material.STATIONARY_LAVA);
                hold(s, Material.LAVA_BUCKET, 12);
                s.bot.swing();
                s.actCd = 8;
                trace(s, "A: лава на игрока в паутине");
                return;
            }
        }
        if (k.lava && s.lavas > 0 && s.lavaCd == 0 && tacticAvailable(s,TacticMemory.Action.LAVA,flat) && flat > 1.8 && flat < 3.9 && s.lv.idx() >= 1
                && s.rnd.nextDouble() < Math.min(1.0, Math.max(sk * 2, Math.max("lava".equals(s.drill) ? 0.5 : 0,
                        s.lv.idx() >= 5 ? 0.5 : (s.lv.idx() >= 4 ? 0.3 : (s.lv.idx() >= 3 ? 0.12 : (s.lv.idx() >= 2 ? 0.05 : 0))))) * s.brain.lava())) {
            Block t = cell(s, pl.getX(), pl.getY() + 0.1, pl.getZ());
            if (t.getType() == Material.AIR && inBounds(t.getX(), t.getY(), t.getZ()) && !ownFluidNear(s, t, 2, 3) && canPlace(s, t, 3.8)) {
                s.lavas = "lava".equals(s.drill) ? Math.max(2, s.lavas) : s.lavas - 1;
                s.lavaCd = "lava".equals(s.drill) ? 40 : Math.max(70, 290 - 50 * s.lv.idx());   // люди B льют лаву вдвое реже бота
                put(s, t, Material.STATIONARY_LAVA);
                hold(s, Material.LAVA_BUCKET, 12);
                s.bot.swing();
                s.actCd = 10;
                return;
            }
        }

        // паутина под ноги игроку
        if (k.web && s.webs > 0 && s.webCd == 0 && tacticAvailable(s,TacticMemory.Action.WEB,flat) && flat > 1.5 && flat < 3.9 && s.lv.idx() >= 1
                && s.rnd.nextDouble() < ("web".equals(s.drill) ? 0.5 : (s.hp <= 10 ? 0.5 : sk * 2.8) * s.brain.web())) {
            Block t = cell(s, pl.getX(), pl.getY() + 0.1, pl.getZ());
            if (t.getType() == Material.AIR && inBounds(t.getX(), t.getY(), t.getZ()) && canPlace(s, t, 3.8)) {
                s.webs = "web".equals(s.drill) ? 16 : s.webs - 1;
                s.webCd = "web".equals(s.drill) ? 20 : 56 - 7 * s.lv.idx();
                put(s, t, Material.WEB);
                hold(s, Material.WEB, 10);
                s.bot.swing();
                s.actCd = 8;
                return;
            }
        }

        // достройка барьера: люди A/B через 0,5-1,5 с ставят блоки по бокам от паутины на том же уровне (стена с паутиной внутри)
        if (s.barrierN > 0) {
            if (s.barrierT > 0) s.barrierT--;
            else if (k.blocks && s.blocks > 0 && s.actCd == 0 && s.consumeT == 0 && s.bowDraw == 0 && !s.inWebNow) {
                int sg = s.barrierN % 2 == 0 ? 1 : -1;
                Block t = cell(s, s.barrierX + 0.5 + s.barrierLx * sg, s.barrierY + 0.1, s.barrierZ + 0.5 + s.barrierLz * sg);
                s.barrierN--;
                s.barrierT = 6 + s.rnd.nextInt(8);
                if (t.getType() == Material.AIR && inBounds(t.getX(), t.getY(), t.getZ()) && canPlace(s, t, 3.8)) {
                    put(s, t, Material.SANDSTONE);
                    s.blocks--;
                    hold(s, Material.SANDSTONE, 6);
                    s.bot.swing();
                    s.actCd = (int) Math.max(2, s.lv.blockDelay);
                    trace(s, "барьер: блок рядом с паутиной");
                    return;
                }
            }
        }

        // ---- ещё тактики паутины ----
        if (k.web && s.webs > 0 && s.webCd == 0 && tacticAvailable(s,TacticMemory.Action.WEB,flat) && s.lv.idx() >= 2 && s.actCd == 0 && s.consumeT == 0 && s.bowDraw == 0 && !s.inWebNow) {
            Block wt = null;
            String why = null;
            boolean barrier = false;
            double ux =flat > 0.001 ? dx / flat : 0, uz = flat > 0.001 ? dz / flat : 0;

            // 1) защитная паутина: бот отходит лечиться, а игрок бежит следом - ставим паутину у него на пути
            if ((s.retreat > 6 || (s.brain.healNow && s.hp <= 10)) && flat > 2.4 && flat < 5.5 && s.rnd.nextDouble() < 0.5 + 0.1 * s.lv.idx()) {
                Block b = cell(s, s.x + ux * 1.6, s.y + 0.1, s.z + uz * 1.6);
                if (b.getType() == Material.AIR && b.getRelative(0, -1, 0).getType().isSolid()) {
                    wt = b;
                    why = "защитная паутина на пути врага (отхожу лечиться)";
                }
            }
            // 2) игрок в воздухе (рывок, боубуст, прыжок): паутина в точке приземления, он завязнет сразу при падении
            if (wt == null && !p.isOnGround() && s.pvy < -0.05 && flat > 2.0 && flat < 5.0 && s.rnd.nextDouble() < 0.45 + 0.08 * s.lv.idx()) {   // люди кидают паутину, когда враг в воздухе, в 56% случаев (бот в 26%)
                double lx = pl.getX() + s.pvx * 4, lz = pl.getZ() + s.pvz * 4;   // где он будет через ~4 тика
                double gyp = groundBelow(s, lx, pl.getY(), lz);
                Block b = cell(s, lx, gyp + 0.1, lz);
                if (b.getType() == Material.AIR && b.getRelative(0, -1, 0).getType().isSolid() && Math.abs(gyp - pl.getY()) < 4) {
                    wt = b;
                    why = "паутина в точке приземления игрока";
                }
            }
            // 3) игрок убегает от нас (разрыв растёт, мы давим): паутина впереди него по ходу бега
            if (wt == null && (s.brain.intent == CombatBrain.Intent.PRESS || s.brain.intent == CombatBrain.Intent.FINISH) && s.closing < -0.05
                    && flat > 2.5 && flat < 5.0 && Math.hypot(s.pvx, s.pvz) > 0.12 && s.rnd.nextDouble() < 0.2 + 0.06 * s.lv.idx()) {
                double sp = Math.hypot(s.pvx, s.pvz);
                Block b = cell(s, pl.getX() + s.pvx / sp * 1.4, pl.getY() + 0.1, pl.getZ() + s.pvz / sp * 1.4);
                if (b.getType() == Material.AIR && b.getRelative(0, -1, 0).getType().isSolid()) {
                    wt = b;
                    why = "паутина на пути убегающего игрока";
                }
            }
            // 4) барьер (как у людей A/B): паутина в 2-3 блоках перед собой на линии к врагу, затем блоки по бокам
            if (wt == null && s.lv.idx() >= 3 && s.blocks >= 2 && s.barrierN == 0 && s.closing > 0.05 && flat > 3.0 && flat < 5.0
                    && s.rnd.nextDouble() < 0.05 + 0.02 * s.lv.idx()) {
                Block b = cell(s, s.x + ux * 1.5, s.y + 0.1, s.z + uz * 1.5);   // у людей 90% паутин лежат вплотную к ним, у бота 48%
                if (b.getType() == Material.AIR && b.getRelative(0, -1, 0).getType().isSolid()) {
                    wt = b;
                    why = "барьер: паутина перед собой";
                    barrier = true;
                }
            }
            if (wt != null && inBounds(wt.getX(), wt.getY(), wt.getZ()) && canPlace(s, wt, 4.2)) {
                s.webs--;
                s.webCd = 62 - 7 * s.lv.idx();
                put(s, wt, Material.WEB);
                hold(s, Material.WEB, 10);
                s.bot.swing();
                s.actCd = 6;
                if (barrier) {
                    s.barrierN = 2;
                    s.barrierT = 10 + s.rnd.nextInt(16);
                    s.barrierX = wt.getX();
                    s.barrierY = wt.getY();
                    s.barrierZ = wt.getZ();
                    s.barrierLx = -uz;
                    s.barrierLz = ux;
                }
                trace(s, why);
                return;
            }
        }

        // удочка: отбрасывает игрока, ломает комбо
        // Удочка по приёмам из PvP-гайдов 1.8:
        //  1) открытие боя: стан удочкой на подходе, потом быстро меч (быстрая смена);
        //  2) удочка против разбегающегося игрока: тормозит его подход, пока он бежит на нас;
        //  3) удочка, чтобы ломать комбо, когда нас бьют серией;
        //  4) удочка, чтобы выиграть пространство перед лечением;
        //  и сразу после неё бот бежит вплотную и бьёт, пока игрок оглушён.
        // Параметры по тиру (критерии "Ротка"): шанс попасть 20% -> 95%+, частота и осознанность, скорость смены, рот-буст/крит, предсказание стрейфа.
        // По гайду 1.8: удочка не наносит урон и не притягивает. Один чёткий бросок с 4-6 блоков: отброс и сброс спринта, сразу меч.
        // Попадание изнашивает удочку на 5 единиц (прочность 65), поэтому бот бережёт её.
        if (k.rod && s.rodCd == 0 && tacticAvailable(s,TacticMemory.Action.ROD,flat) && s.rodUses < s.rodLimit && flat > 2.0 && flat < 7.5 && s.consumeT == 0 && s.bowDraw == 0
                && sight(s, s.x, s.y + 1.5, s.z, pl.getX(), pl.getY() + 1.0, pl.getZ())) {
            Level L = s.lv;
            boolean window = flat > (L.rodFreq >= 1.0 ? 2.4 : 3.8) && flat < 6.8;   // топы кидают и вблизи
            boolean comboBreak = s.gotHit >= 2 && s.ticks - s.lastGot < 20 && flat < 5.0;
            boolean stunApproach = s.closing > 0.15 && window;
            boolean opener = s.ticks < 100 && window;
            boolean wantsHeal = s.eatCd == 0 && s.hp <= 10 && (k.pots && s.pots > 0 || s.gapplesLeft > 0) && flat > 2.0;
            // игрок в воздухе и летит на бота (прыжок, боубуст, рывок): в воздухе он не управляется, поплавок почти наверняка попадёт
            boolean airThreat = !p.isOnGround() && (s.closing > 0.08 || Math.hypot(s.pvx, s.pvz) > 0.35) && flat < 7.5;
            // топы вставляют удочку и в ближнем бою: ударили - рот - ударили (так свапают почти каждые полсекунды)
            boolean closeRod = L.rodFreq >= 1.0 && flat <= 3.6 && s.comboHits >= 1 && s.rnd.nextDouble() < 0.05;
            boolean smart = (comboBreak || stunApproach || opener || wantsHeal || closeRod)
                    && (closeRod || s.rnd.nextDouble() < Math.min(1.0, L.rodAware * (0.25 + L.rodFreq * 0.75) * s.brain.rod()));
            boolean predictive = airThreat && s.rnd.nextDouble() < Math.min(0.9, 0.25 + 0.6 * L.predict + 0.15 * L.rodAware);
            boolean random = window && s.rnd.nextDouble() < (0.004 + 0.03 * L.rodFreq) * (s.persona == 2 ? 1.8 : 1.0) * s.brain.rod()
                    + ("rod".equals(s.drill) ? 0.25 : 0);   // кидают часто: топы свапают удочку почти каждые полсекунды
            if (smart || random || predictive) {
                s.rodCd = "rod".equals(s.drill) ? 12 : (int) (L.rodCd * (s.persona == 2 ? 0.7 : 1.0));
                s.rodUses++;
                trace(s, "удочка: бросок " + (predictive ? "по летящему игроку" : comboBreak ? "против комбо" : stunApproach ? "на подходе" : opener ? "в начале" : wantsHeal ? "перед лечением" : "просто так") + ", flat=" + String.format("%.1f", flat));
                hold(s, Material.FISHING_ROD, (int) L.rodSwap);   // скорость смены на меч
                s.bot.swing();
                // Честный бросок: бот целится в точку, где игрок будет через время полёта (упреждение по его скорости, в воздухе
                // полное), с ошибкой руки по тиру. Попадание решает не кубик, а то, окажется ли игрок у поплавка к моменту
                // приземления: сменил направление или остановился - поплавок мимо, как у живого игрока.
                final int flight = (int) Math.max(3, flat / 1.1);
                final TacticMemory.Trial rodTrial=s.memory.begin(TacticMemory.Action.ROD,flat,s.ticks,flight+8);
                double lead = (airThreat ? 1.0 : 0.6) * L.predict;
                double handErr = (1.0 - L.rodHit) * 2.2 + 0.08;   // A ~0.15 блока, E ~1.2 блока
                final double hx = pl.getX() + s.pvx * flight * lead + s.rnd.nextGaussian() * handErr;
                final double hz = pl.getZ() + s.pvz * flight * lead + s.rnd.nextGaussian() * handErr;
                s.bot.hook(hx, pl.getY() + 1.0, hz, flight);
                s.rec.addHook(s.rec.frames.size(), s.x, s.y + 1.5, s.z, hx, pl.getY() + 1.0, hz, flight);
                {
                    final Player target = p;
                    final double nx = flat > 0.001 ? dx / flat : 0, nz = flat > 0.001 ? dz / flat : 0;
                    Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
                        public void run() {
                            Sess cur = sessions.get(target.getUniqueId());
                            if (cur != s || cur.pause > 0 || !s.memory.pending(rodTrial)) {s.memory.cancel(rodTrial);return;}
                            Location now = target.getLocation();
                            double ddx = now.getX() - cur.x, ddz = now.getZ() - cur.z;
                            if (Math.sqrt(ddx * ddx + ddz * ddz) > 8.5) {cur.memory.finish(rodTrial,false,cur.ticks);return;}   // игрок успел убежать, поплавок не достал
                            // поплавок цепляет, только если игрок там, куда он прилетел (хитбокс 0.6 + поплавок 0.25)
                            if (Math.hypot(now.getX() - hx, now.getZ() - hz) > 0.75) {
                                cur.memory.finish(rodTrial,false,cur.ticks);
                                trace(cur, "удочка: мимо, игрок ушёл с траектории");
                                return;
                            }
                            // отброс ОТ бота и сброс спринта; никакого притягивания. Направление берём по ТЕКУЩЕМУ положению, а не по моменту броска
                            double awx = now.getX() - cur.x, awz = now.getZ() - cur.z;
                            double awl = Math.max(0.001, Math.hypot(awx, awz));
                            push(target, new Vector(awx / awl * 0.4, 0.4, awz / awl * 0.4));   // профиль mmc: удочка 0.4 / 0.4
                            target.setSprinting(false);
                            cur.memory.finish(rodTrial,true,cur.ticks);
                            cur.rodUses += 4;   // попадание изнашивает удочку на 5
                            plugin.getLogger().info("BotDuel: удочка бота " + cur.lv.en + " попала, отброс (" + String.format("%.2f", awx / awl * 0.4)
                                    + ", " + String.format("%.2f", awz / awl * 0.4) + ") от бота");
                            target.playSound(now, Sound.HURT_FLESH, 0.8f, 1.3f);
                            cur.pressure = Math.max(cur.pressure, 16);   // оглушён: давим
                            if(rodOpening(cur,awl))return;
                            // A и B: лавовая стенка на пути возврата игрока (потом соберём ведром)
                            if (cur.kit.lava && cur.lavas > 0 && cur.lv.idx() >= 4 && cur.lavaCd < 80 && tacticAvailable(cur,TacticMemory.Action.LAVA,awl)
                                    && cur.rnd.nextDouble() < (cur.lv.idx() >= 5 ? 0.45 : 0.2)) {
                                Block lt = cell(cur, cur.x + awx / awl * 2.3, cur.y + 0.1, cur.z + awz / awl * 2.3);
                                if (lt.getType() == Material.AIR && inBounds(lt.getX(), lt.getY(), lt.getZ()) && canPlace(cur, lt, 3.8)) {
                                    cur.lavas--;
                                    cur.lavaCd = 100;
                                    put(cur, lt, Material.STATIONARY_LAVA);
                                    hold(cur, Material.LAVA_BUCKET, 10);
                                    cur.bot.swing();
                                    trace(cur, "лавовая стенка после удочки");
                                }
                            }
                            // рот + блок: отбросили - сразу блок на пути возврата игрока
                            if (cur.kit.blocks && cur.lv.idx() >= 2) cur.forceStop = 14;
                            // рот + лук: отбросили далеко - быстро натягиваем лук и добавляем стрелу
                            // после удочки сразу стрела невозможна: нужно сменить предмет в руке и натянуть лук - минимум около полусекунды
                            if (cur.kit.bow && cur.arrows > 0 && cur.lv.idx() >= 3 && Math.hypot(ddx, ddz) > 4.5
                                    && cur.rnd.nextDouble() < (cur.lv.idx() >= 4 ? 0.75 : 0.45)) {
                                final Sess fs = cur;
                                long wait = 8L + new int[]{0, 10, 8, 6, 5, 4}[cur.lv.idx()];
                                Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
                                    public void run() {
                                        if (sessions.get(target.getUniqueId()) != fs || fs.pause > 0 || fs.bowDraw > 0 || fs.consumeT > 0
                                                || fs.arrows <= 0 || fs.mineBlock != null || fs.rodFollow>0 || fs.comboT>0
                                                || !tacticAvailable(fs,TacticMemory.Action.BOW,Math.hypot(target.getLocation().getX()-fs.x,target.getLocation().getZ()-fs.z))
                                                || Math.hypot(target.getLocation().getX()-fs.x,target.getLocation().getZ()-fs.z)<5.5) return;
                                        fs.bowDraw = fs.lv.idx() >= 5 ? 9 : 12;   // полный натяг быстрее одной секунды не бывает; урон от слабого натяга мал
                                        fs.bowCd = 30;
                                        hold(fs, Material.BOW, 20);
                                        fs.bot.use(true);
                                    }
                                }, wait);
                            }
                            // рот-буст и рот-крит: бот сразу прыгает и бьёт сверху, а паутина добивает ловушку
                            if (cur.rnd.nextDouble() < cur.lv.rodTech) {
                                cur.pressure = Math.max(cur.pressure, 24);
                                if (cur.y <= groundBelow(cur, cur.x, cur.y, cur.z) + 1e-6) {
                                    cur.vy = 0.42;
                                    cur.jumped = true;
                                    cur.jumpCd = 20;
                                }
                                if (cur.kit.web && cur.lv.rodTech >= 0.5) cur.webCd = 0;
                            }
                        }
                    }, (long) Math.max(3, flat / 1.1));
                }
                s.actCd = 6;
                return;
            }
        }

        // боубуст (тиры B и A): сближение рывком издалека или рывок прочь, когда плохо
        // в начале раунда игроки далеко друг от друга: бот с Тира C охотно сближается боубустом, дальше - реже
        // ---- ЛУК: только осмысленные выстрелы ----
        // Лук нужен для четырёх вещей: боубуст прочь (отойти и вылечиться), боубуст вперёд (быстро сблизиться),
        // добивающий выстрел издалека (у врага почти не осталось хп) и выстрел по тому, кто не может уклониться (завяз в паутине,
        // ест). Случайная стрельба «просто так» убрана: такие стрелки без импакта.
        boolean groundOk = !s.jumped && s.vy == 0 && s.y <= groundBelow(s, s.x, s.y, s.z) + 1e-6;
        boolean boostFree = k.bow && s.lv.idx() >= 2 && s.arrows >= 2 && s.boostCd == 0 && s.boostWait == 0 && groundOk
                && s.bowDraw == 0 && s.consumeT == 0 && s.mineBlock == null;
        boolean canHeal = (s.kit.pots && s.pots > 0) || s.gapplesLeft > 0;
        // 1) боубуст прочь: плохо, враг рядом, а вылечиться можно только отойдя
        boolean needEscape = canHeal && (s.brain.healNow || s.hp <= 8) && flat > 2.0 && flat < 14 && !s.brain.safeToEat;
        if (boostFree && needEscape && s.rnd.nextDouble() < 0.35 + 0.1 * s.lv.idx()) {
            s.boostPlan = true;
            s.boostDx = -fx;
            s.boostDz = -fz;
            s.bowDraw = 3;   // боубуст - выстрел почти без натяжения
            hold(s, Material.BOW, 12);
            s.bot.use(true);
            trace(s, "лук: боубуст прочь, чтобы вылечиться");
            return;
        }
        // 2) боубуст вперёд: начало раунда или игрок убегает/лечится далеко - быстро сокращаем дистанцию
        boolean boostOpen = s.ticks < 140 && flat > 10;
        boolean chaseFar = flat > 11 && flat < 30 && (s.brain.intent == CombatBrain.Intent.PRESS || s.brain.intent == CombatBrain.Intent.FINISH);
        if (boostFree && s.retreat == 0 && (boostOpen || chaseFar) && flat > 8
                && s.rnd.nextDouble() < (boostOpen ? 0.06 * (s.lv.idx() - 1) : 0.02 + 0.01 * s.lv.idx())) {
            s.boostPlan = true;
            s.boostDx = fx;
            s.boostDz = fz;
            s.bowDraw = 3;
            hold(s, Material.BOW, 12);
            s.bot.use(true);
            trace(s, "лук: боубуст вперёд, сокращаю дистанцию");
            return;
        }
        // 3) добивающий выстрел издалека и 4) выстрел по тому, кто не уклонится
        double oppEffHp = p.getHealth() + ((org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer) p).getHandle().getAbsorptionHearts();
        boolean oppPinned = cell(s, pl.getX(), pl.getY() + 0.1, pl.getZ()).getType() == Material.WEB;
        boolean finishShot = oppEffHp <= 6.5 && flat > 7.0 && flat < 40;
        boolean pinnedShot = oppPinned && flat > 5.0 && flat < 28;
        boolean drillShot = "bow".equals(s.drill) && flat > 4.0 && flat < 32;
        if (k.bow && s.arrows > 0 && s.bowCd == 0 && tacticAvailable(s,TacticMemory.Action.BOW,flat) && s.bowDraw == 0 && s.consumeT == 0 && (finishShot || pinnedShot || drillShot)
                && sight(s, s.x, s.y + 1.5, s.z, pl.getX(), pl.getY() + 1.0, pl.getZ())
                && s.rnd.nextDouble() < (drillShot ? 0.3 : (finishShot ? 0.25 + 0.1 * s.lv.idx() : 0.12 + 0.05 * s.lv.idx()))) {
            s.bowDraw = (int) Math.round(26 - 2.5 * s.lv.idx());
            s.bowCd = 45 - 5 * s.lv.idx() + s.bowDraw;
            hold(s, Material.BOW, s.bowDraw + 8);
            s.bot.use(true);
            trace(s, finishShot ? "лук: добивающий выстрел издалека" : (pinnedShot ? "лук: выстрел по завязшему в паутине" : "лук: тренировка"));
            return;
        }

        // ступеньки к игроку, который выше
        // Блокплейсмент по тирам: Тир 5-4 ставят блоки быстро или медленно, но бессмысленно и почти без кирки;
        // с Тира 3 появляются паттерны, блок-стоп и кирка; Тир 2-1 строят чётко, ломают чужие паттерны и предугадывают движение.
        // (бессмысленная раскидка блоков вокруг себя убрана: слабые тиры ставят только осмысленно - блок-стоп, укрытие на отходе, ступень к игроку)
        // Укрытие от лука: игрок натягивает лук издалека - встаём за блок
        if (SCRIPTS && k.blocks && s.blocks > 0 && s.lv.idx() >= 2 && s.shieldCd == 0 && flat > 8 && flat < 30
                && p.getItemInHand() != null && p.getItemInHand().getType() == Material.BOW && s.rnd.nextDouble() < 0.05) {
            boolean placedAny = false;
            for (int up = 0; up <= 1; up++) {
                Block t = cell(s, s.x + fx * 1.2, s.y + 0.1 + up, s.z + fz * 1.2);
                if (t.getType() == Material.AIR && inBounds(t.getX(), t.getY(), t.getZ()) && canPlace(s, t, 3.2)) {
                    put(s, t, Material.SANDSTONE);
                    s.blocks--;
                    placedAny = true;
                }
            }
            if (placedAny) {
                trace(s, "укрытие от лука: блоки перед собой");
                hold(s, Material.SANDSTONE, 8);
                s.bot.swing();
                s.shieldCd = 80;
                s.actCd = 4;
                return;
            }
        }
        // Игрок высоко (построил башню): бот не стоит внизу, а действует - стреляет из лука, ломает основание башни, строит столб вверх.
        boolean playerHigh = pl.getY() > s.y + 2.2;
        if (playerHigh && s.pillarLeft == 0) {
            // 1) лук: стрела сбивает с башни (отброс 0.4 / 0.4) и ранит
            if (k.bow && s.arrows > 0 && s.bowCd == 0 && tacticAvailable(s,TacticMemory.Action.BOW,flat) && s.lv.idx() >= 1 && flat < 30
                    && sight(s, s.x, s.y + 1.5, s.z, pl.getX(), pl.getY() + 1.0, pl.getZ()) && s.rnd.nextDouble() < 0.1 + 0.08 * s.lv.idx()) {
                s.bowDraw = (int) Math.round(26 - 2.5 * s.lv.idx());
                s.bowCd = 45 - 5 * s.lv.idx() + s.bowDraw;
                hold(s, Material.BOW, s.bowDraw + 8);
                s.bot.use(true);
                trace(s, "игрок на башне: лук снизу вверх");
                return;
            }
            // 2) кирка: выбиваем самый нижний поставленный блок под игроком - башня падает вместе с ним
            if (k.blocks && s.lv.tool > 0 && s.mineBlock == null && s.mineCd == 0 && flat < 4.0 && s.rnd.nextDouble() < 0.2 + 0.4 * s.lv.tool) {
                for (int yy = (int) FLOOR; yy < (int) pl.getY(); yy++) {
                    Block b = s.world.getBlockAt((int) Math.floor(pl.getX()), yy, (int) Math.floor(pl.getZ()));
                    if (b.getType().isSolid() && b.getTypeId() != 166 && s.placed.contains(pos(b.getX(), b.getY(), b.getZ()))) {
                        double dd = Math.sqrt((b.getX() + 0.5 - s.x) * (b.getX() + 0.5 - s.x) + (b.getY() + 0.5 - (s.y + 1.62)) * (b.getY() + 0.5 - (s.y + 1.62))
                                + (b.getZ() + 0.5 - s.z) * (b.getZ() + 0.5 - s.z));
                        if (dd <= 3.4) {
                            trace(s, "игрок на башне: ломаю основание на y=" + yy);
                            mineBlock(s, b);
                            return;
                        }
                        break;
                    }
                }
            }
            // 3) столб вверх рядом с башней, чтобы дотянуться ударом
            if (PILLAR && k.blocks && s.blocks >= 3 && s.lv.blockSkill >= 0.5 && s.pillarCd == 0 && flat < 6.5 && s.retreat == 0 && s.consumeT == 0
                    && s.rnd.nextDouble() < 0.12) {
                s.pillarLeft = Math.max(2, Math.min(6, (int) Math.round(pl.getY() - s.y - 1)));
                s.pillarX = s.x;
                s.pillarZ = s.z;
                s.pillarT = 0;
                s.pillarTicks = 0;
                s.pillarJump = false;
                trace(s, "игрок на башне: строю столб вверх на " + s.pillarLeft);
                return;
            }
        }
        // Техники блокплейсмента из гайда: C знает только god method, B ещё free build tap и middle exit easy, A знает все.
        // В начале раунда (игроки далеко друг от друга) бот сразу строится; в бою техника чаще, чем раньше
        boolean buildOpen = s.ticks < 260 && flat > 6.0;
        if (SCRIPTS && k.blocks && s.script == null && s.scriptCd == 0 && s.blocks >= 8 && (s.lv.idx() >= 2 || "blocks".equals(s.drill)) && flat > 2.6 && flat < 10.0
                && s.comboT == 0 && s.consumeT == 0 && s.retreat == 0 && !playerHigh && s.mineBlock == null
                && s.y <= groundBelow(s, s.x, s.y, s.z) + 1e-6   // стартуем только с земли: якорь постройки - клетка над опорой
                && (FORCE_SCRIPT != null || "blocks".equals(s.drill)
                    || s.rnd.nextDouble() < (buildOpen ? 0.14 : 0.06 * (0.5 + s.lv.blockSkill)) * (s.persona == 4 ? 1.7 : 1.0))) {
            Script[] pool = "blocks".equals(s.drill) ? Script.values() : s.lv.idx() == 2 ? new Script[]{Script.GOD}
                    : s.lv.idx() == 3 ? new Script[]{Script.GOD, Script.FREE_TAP, Script.EXIT_EASY}
                    : Script.values();
            Script pick = FORCE_SCRIPT != null ? FORCE_SCRIPT : pool[s.rnd.nextInt(pool.length)];
            startScript(s, pick, pl);
            return;
        }
        // Паттерн Тира C "стенка и обход": два блока вверх между собой и игроком, потом заходим сбоку и бьём.
        // Сам бот на эти блоки не встаёт, они нужны как заслон и отвлечение.
        if (k.blocks && s.flankStage > 0) {
            Block up = s.flankBlock.getRelative(0, 1, 0);
            if (up.getType() == Material.AIR && inBounds(up.getX(), up.getY(), up.getZ()) && canPlace(s, up, 3.4)) {
                put(s, up, Material.SANDSTONE);
                s.blocks--;
                hold(s, Material.SANDSTONE, 6);
                s.bot.swing();
            }
            s.flankStage = 0;
            s.flankCd = 150;
            s.detour = 34;                    // обходим сбоку
            s.strafeDir = s.rnd.nextBoolean() ? 1 : -1;
            s.strafeT = 34;
            s.pressure = Math.max(s.pressure, 26);   // и бьём, как только зашли
            s.actCd = 4;
            return;
        }
        if (k.blocks && s.blocks >= 2 && s.lv == Level.T3 && false && s.flankCd == 0 && s.retreat == 0 && s.consumeT == 0
                && flat > 3.0 && flat < 5.5 && s.rnd.nextDouble() < 0.05) {
            Block low = cell(s, s.x + fx * 1.7, s.y + 0.1, s.z + fz * 1.7);
            if (low.getType() == Material.AIR && inBounds(low.getX(), low.getY(), low.getZ()) && canPlace(s, low, 3.4)) {
                trace(s, "стенка и обход: нижний блок");
                put(s, low, Material.SANDSTONE);
                s.blocks--;
                s.flankBlock = low;
                s.flankStage = 1;
                hold(s, Material.SANDSTONE, 8);
                s.bot.swing();
                s.actCd = 3;
                return;
            }
        }
        // Паттерны (с Тира C): чем сильнее тир, тем чаще и точнее.
        if (SCRIPTS && k.blocks && s.blocks > 3 && s.lv.blockSkill >= 0.5) {
            boolean stuck = cell(s, pl.getX(), pl.getY() + 0.1, pl.getZ()).getType() == Material.WEB;
            // 1) ловушка: игрок завяз в паутине, обкладываем его блоками по сторонам (кроме Тира C)
            if (stuck && s.lv.blockSkill >= 0.8 && s.trapCd == 0 && flat < 4.6) {
                int[][] sides = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                for (int[] sd : sides) {
                    Block t = cell(s, pl.getX() + sd[0], pl.getY() + 0.1, pl.getZ() + sd[1]);
                    if (t.getType() == Material.AIR && inBounds(t.getX(), t.getY(), t.getZ()) && canPlace(s, t, 3.8)) {
                        put(s, t, Material.SANDSTONE);
                        s.blocks--;
                        hold(s, Material.SANDSTONE, 6);
                        s.bot.swing();
                        s.actCd = (int) Math.max(2, s.lv.blockDelay);
                        return;
                    }
                }
                s.trapCd = 80;
            }
            // 2) срезание стрейфа: блок сбоку от игрока в ту сторону, куда он стрейфится
            if (SCRIPTS && s.cutCd == 0 && flat > 2.4 && flat < 4.6 && Math.hypot(s.pvx, s.pvz) > 0.08
                    && s.rnd.nextDouble() < 0.10 * s.lv.blockSkill) {
                double ldx = -(pl.getZ() - s.z), ldz = pl.getX() - s.x;
                double ll = Math.max(0.001, Math.hypot(ldx, ldz));
                ldx /= ll;
                ldz /= ll;
                double sgn = (s.pvx * ldx + s.pvz * ldz) >= 0 ? 1 : -1;
                double lead = s.lv.predict * 2.0;
                Block t = cell(s, pl.getX() + s.pvx * lead + ldx * sgn * 2.8, pl.getY() + 0.1, pl.getZ() + s.pvz * lead + ldz * sgn * 2.8);
                if (t.getType() == Material.AIR && inBounds(t.getX(), t.getY(), t.getZ()) && canPlace(s, t, 3.6)) {
                    put(s, t, Material.SANDSTONE);
                    s.blocks--;
                    s.cutCd = (int) (45 - 20 * s.lv.blockSkill);
                    hold(s, Material.SANDSTONE, 6);
                    s.bot.swing();
                    s.actCd = (int) Math.max(2, s.lv.blockDelay);
                    return;
                }
            }
            // 2б) воронка (тиры B и A): два блока по бокам от игрока, когда он бежит на бота, - зажимаем стрейф
            if (SCRIPTS && s.funnelCd == 0 && s.lv.idx() >= 3 && s.closing > 0.15 && flat > 3.2 && flat < 5.2 && s.rnd.nextDouble() < 0.15) {
                double ldx = -(pl.getZ() - s.z), ldz = pl.getX() - s.x;
                double ll = Math.max(0.001, Math.hypot(ldx, ldz));
                ldx /= ll;
                ldz /= ll;
                for (int sg = -1; sg <= 1; sg += 2) {
                    Block t = cell(s, pl.getX() + ldx * sg * 2.7, pl.getY() + 0.1, pl.getZ() + ldz * sg * 2.7);
                    if (t.getType() == Material.AIR && inBounds(t.getX(), t.getY(), t.getZ()) && canPlace(s, t, 3.8)) {
                        trace(s, "воронка: блок сбоку от игрока");
                        put(s, t, Material.SANDSTONE);
                        s.blocks--;
                        hold(s, Material.SANDSTONE, 6);
                        s.bot.swing();
                        s.actCd = (int) Math.max(2, s.lv.blockDelay);
                        return;   // второй блок поставим следующим вызовом
                    }
                }
                s.funnelCd = 110;
            }
            // 3) высота: столб в 2-3 блока, потом прыжок на игрока сверху с критом
            if (PILLAR && s.pillarCd == 0 && s.lv.blockSkill >= 0.8 && s.blocks >= 4 && flat > 2.5 && flat < 6.0 && s.retreat == 0
                    && s.consumeT == 0 && !stuck && s.rnd.nextDouble() < 0.0012 + 0.004 * s.lv.blockSkill) {   // люди колонн не строят
                s.pillarLeft = s.lv.blockSkill >= 1.0 ? 3 : 2;
                s.pillarX = s.x;
                s.pillarZ = s.z;
                s.pillarT = 0;
                s.pillarTicks = 0;
                s.pillarJump = false;
                return;
            }
        }
        // блок-стоп: пока игрок разгоняется на бота, ставим блок у него на пути и срываем его спринт
        if (SCRIPTS && k.blocks && s.blocks > 0 && s.lv.blockStop > 0 && s.stopCd == 0 && (s.closing > 0.2 || s.forceStop > 0) && flat > 2.4 && flat < 4.4
                && (s.rnd.nextDouble() < s.lv.blockStop || s.forceStop > 0)) {
            double lead = s.lv.predict * 2.0;
            double bx = pl.getX() + s.pvx * lead, bz = pl.getZ() + s.pvz * lead;
            double ddx = s.x - bx, ddz = s.z - bz, dl = Math.max(0.001, Math.hypot(ddx, ddz));
            Block t = cell(s, bx + ddx / dl * 2.6, pl.getY() + 0.1, bz + ddz / dl * 2.6);   // не вплотную: иначе клиент и сервер расходятся в коллизии
            if (t.getType() == Material.AIR && inBounds(t.getX(), t.getY(), t.getZ()) && canPlace(s, t, 3.4)) {
                trace(s, "блок-стоп" + (s.forceStop > 0 ? " после удочки" : ""));
                s.stopFollow = 22;   // блок-стоп: остановили на расстоянии - аккуратный хит, прыжок и W-tap на игрока
                s.blocks--;
                s.stopCd = (int) (50 - 30 * s.lv.blockStop);
                put(s, t, Material.SANDSTONE);
                hold(s, Material.SANDSTONE, 6);
                s.bot.swing();
                s.actCd = (int) Math.max(2, s.lv.blockDelay);
                return;
            }
        }
        // кирка: пробиваем чужие блоки между нами, открываем линию и даём хит
        // между нами стена (игрок отгородился блоками): пробить и сразу ударить, если это быстрее обхода; иначе обходим
        boolean wallBetween = flat > 1.0 && flat < 5.0 && !sight(s, s.x, s.y + 1.5, s.z, pl.getX(), pl.getY() + 1.0, pl.getZ());
        if (k.blocks && s.lv.tool > 0 && s.mineCd == 0 && flat > 1.3 && flat < 5.0 && s.hurtTicks == 0
                && s.rnd.nextDouble() < (wallBetween ? 0.5 + 0.4 * s.lv.tool : s.lv.tool * 0.3)) {
            for (double d : new double[]{1.0, 1.9}) {
                Block hi = cell(s, s.x + fx * d, s.y + 1.1, s.z + fz * d);
                Block lo = cell(s, s.x + fx * d, s.y + 0.1, s.z + fz * d);
                Block t = hi.getType().isSolid() ? hi : (lo.getType().isSolid() ? lo : null);
                if (t != null && t.getTypeId() != 166 && t.getY() >= (int) FLOOR) {
                    int[] plan = wallPlan(s, fx, fz);
                    if (wallBetween && s.wallBumpT == 0) {
                        s.wallBumpT = 40;
                        s.wallCount++;
                    }
                    if (plan[2] == 0 && wallBetween) {   // обойти быстрее
                        if (s.detour == 0) {
                            s.detour = 14 + plan[1] * 6;
                            s.strafeDir = plan[0];
                            s.strafeT = s.detour;
                        }
                        return;
                    }
                    mineBlock(s, t);
                    s.pressure = Math.max(s.pressure, 12);   // проход открыт: давим
                    return;
                }
            }
        }
        if (SCRIPTS && k.blocks && s.blocks > 0 && s.lv.blockSkill >= 0.3 && pl.getY() > s.y + 1.3 && flat < 6 && s.shieldCd == 0) {
            Block t = cell(s, s.x + fx * 0.9, s.y + 0.1, s.z + fz * 0.9);
            if (t.getType() == Material.AIR && inBounds(t.getX(), t.getY(), t.getZ()) && canPlace(s, t, 3.2)) {
                s.blocks--;
                s.shieldCd = 12;
                put(s, t, Material.SANDSTONE);
                hold(s, Material.SANDSTONE, 10);
                s.bot.swing();
                s.actCd = 6;
                return;
            }
        }

        // стенка перед собой, пока отходим лечиться или перезаряжаться
        // Приёмы с блоками из PvP-гайдов:
        //  1) укрытие для лечения: стенка 3 на 2 между собой и игроком, лечимся за ней (блок ставится раз в 3 тика, как у человека);
        //  2) блок-спам на отходе: по ходу бегства кидаем блок за спину, игрок спотыкается о него и теряет разгон;
        //  3) лавовая стена (UHC): на отходе выливаем лаву в проход, потом тушим её водой у себя.
        if (SCRIPTS && k.blocks && s.blocks > 0 && s.lv.blockSkill >= 0.1 && flat > 1.6 && flat < 6.0) {
            double lx = -fz, lz = fx;   // боковое направление
            if (s.retreat > 6 && s.shieldCd == 0) {
                double[][] parts = {{1.4, 0, 0}, {1.4, 0, 1}, {1.4, 1, 0}, {1.4, -1, 0}, {1.4, 1, 1}, {1.4, -1, 1}};
                for (double[] part : parts) {
                    Block t = cell(s, s.x + fx * part[0] + lx * part[1], s.y + 0.1 + part[2], s.z + fz * part[0] + lz * part[1]);
                    if (t.getType() == Material.AIR && inBounds(t.getX(), t.getY(), t.getZ()) && canPlace(s, t, 3.2)) {
                        // не знают паттерн до конца: промахиваются мимо нужной клетки с шансом 1 - осмысленность
                        if (s.rnd.nextDouble() > Math.max(0.6, s.lv.blockSkill)) {   // изредка мешкает, но укрытие всё же достраивает
                            s.actCd = (int) Math.max(2, s.lv.blockDelay);
                            return;
                        }
                        put(s, t, Material.SANDSTONE);
                        s.blocks--;
                        hold(s, Material.SANDSTONE, 10);
                        s.bot.swing();
                        s.actCd = (int) Math.max(2, s.lv.blockDelay * 0.6);
                        return;
                    }
                }
                s.shieldCd = 90;   // стенка достроена (или некуда ставить)
            } else if (s.retreat > 0 && s.retreat <= 6 && s.shieldCd == 0 && s.lv.blockSkill >= 0.5 && flat < 3.8) {
                Block gap = cell(s, s.x + fx * 1.3, s.y + 0.1, s.z + fz * 1.3);
                if (gap.getType() == Material.AIR && inBounds(gap.getX(), gap.getY(), gap.getZ()) && canPlace(s, gap, 3.2)) {
                    if (k.lava && s.lavas > 0 && s.lv.blockSkill >= 0.8 && s.rnd.nextDouble() < 0.35) {
                        s.lavas--;
                        put(s, gap, Material.STATIONARY_LAVA);
                        hold(s, Material.LAVA_BUCKET, 10);
                        s.shieldCd = 60;
                    } else {
                        s.blocks--;
                        put(s, gap, Material.SANDSTONE);
                        hold(s, Material.SANDSTONE, 8);
                        s.shieldCd = 14;
                    }
                    s.bot.swing();
                    s.actCd = 4;
                }
            }
        }
    }

    /** Есть ли рядом (в радиусе r блоков) жидкость нашего бота данного типа: 1 - лава, 2 - вода. Лава с водой портят друг друга. */
    private boolean ownFluidNear(Sess s, Block b, int type, int r) {
        for (int[] f : s.fluids) {
            if (f[3] != type) continue;
            if (Math.abs(f[0] - b.getX()) <= r && Math.abs(f[1] - b.getY()) <= r && Math.abs(f[2] - b.getZ()) <= r) return true;
        }
        return false;
    }

    private Block nearbyLava(Sess s) {
        for (int ox = -2; ox <= 2; ox++) {
            for (int oz = -2; oz <= 2; oz++) {
                for (int oy = 0; oy <= 1; oy++) {
                    Block b = cell(s, s.x + ox, s.y + oy + 0.1, s.z + oz);
                    if (b.getType() == Material.LAVA || b.getType() == Material.STATIONARY_LAVA) return b;
                }
            }
        }
        return null;
    }

    private void shoot(Sess s, Location pl, double flat) {
        s.arrows--;
        hold(s, Material.BOW, 8);
        double speed = 2.0 + 0.2 * s.lv.idx();
        // упреждение: время полёта уточняем несколько раз, цель двигаем по горизонтальной скорости, а в прыжке ещё и по дуге
        boolean air = !s.p.isOnGround();
        double lead = 0.5 + 0.5 * s.lv.predict;   // E 0.5 ... A 1.0
        double t = flat / speed, tx = pl.getX(), tz = pl.getZ(), py = pl.getY() + 1.1;
        for (int i = 0; i < 4; i++) {
            tx = pl.getX() + s.pvx * t * lead;
            tz = pl.getZ() + s.pvz * t * lead;
            py = pl.getY() + 1.1;
            if (air) {
                py += lead * (s.pvy * t - 0.5 * 0.08 * t * t);   // дуга прыжка или падения
                py = Math.max(py, groundBelow(s, tx, pl.getY(), tz) + 0.9);
            }
            t = Math.hypot(tx - s.x, tz - s.z) / speed;
        }
        double ty = py + 0.5 * 0.05 * t * t;   // поправка на падение стрелы
        Vector dir = new Vector(tx - s.x, ty - (s.y + 1.5), tz - s.z).normalize();
        float spread = (float) Math.max(1.0, 10.0 - 2.4 * s.lv.idx());   // 1.0 - разброс ванильного лука, точнее не бывает
        Location from = new Location(s.world, s.x, s.y + 1.5, s.z).add(dir.clone().multiply(0.9));
        // стрела без стрелка ломает другие плагины (BowBooster): стрелком делаем невидимую подставку
        if (s.shooter == null || s.shooter.isDead()) {
            org.bukkit.entity.ArmorStand st = s.world.spawn(from, org.bukkit.entity.ArmorStand.class);
            st.setVisible(false);
            st.setGravity(false);
            st.setMarker(true);
            st.setSmall(true);
            s.shooter = st;
        }
        s.shooter.teleport(from);
        Arrow ar = s.world.spawnArrow(from, dir, (float) speed, spread);
        ar.setShooter(s.shooter);
        double distance=Math.hypot(s.p.getLocation().getX()-s.x,s.p.getLocation().getZ()-s.z);
        s.shotEvidence.put(ar.getEntityId(),new ShotEvidence(ar,s.memory.begin(TacticMemory.Action.BOW,distance,s.ticks,60)));
        s.world.playSound(from, Sound.SHOOT_ARROW, 1f, 1f);
        s.actCd = 10;
    }

    /**
     * Боубуст бота (как у плагина BowBooster): стреляет стрелой почти вертикально вверх, а когда она возвращается и попадает в него,
     * получает рывок в нужную сторону (к игроку, чтобы быстро сблизиться, или от него, чтобы убежать) и небольшой урон.
     */
    private void shootBoost(Sess s) {
        if (s.arrows <= 0) return;
        s.arrows--;
        hold(s, Material.BOW, 8);
        // настоящий боубуст: выстрел вперёд почти без натяжения, стрела и стрелок получают толчок по направлению взгляда
        Vector dir = new Vector(s.boostDx, 0.08, s.boostDz).normalize();
        Location from = new Location(s.world, s.x, s.y + 1.62, s.z).add(dir.clone().multiply(0.6));
        s.yaw = Math.toDegrees(Math.atan2(-s.boostDx, s.boostDz));
        s.vx = s.boostDx * 0.8;
        s.vz = s.boostDz * 0.8;
        s.vy = 0.3;
        s.hp -= 1.5 * (1.0 - 0.04 * (s.kit == Kit.COBWEB ? 20 : 15));   // стрела бьёт стрелка
        s.bot.status(2);
        s.pressure = Math.max(s.pressure, 18);
        s.y += 0.01;
        trace(s, "боубуст: выстрел вперёд без натяжения, рывок " + String.format("%.2f,%.2f", s.boostDx, s.boostDz));
        s.boostWait = 0;
        s.boostCd = 240;
        if (s.shooter == null || s.shooter.isDead()) {
            org.bukkit.entity.ArmorStand st = s.world.spawn(from, org.bukkit.entity.ArmorStand.class);
            st.setVisible(false);
            st.setGravity(false);
            st.setMarker(true);
            st.setSmall(true);
            s.shooter = st;
        }
        s.shooter.teleport(from);
        Arrow ar = s.world.spawnArrow(from, dir, 1.2f, 0f);
        ar.setShooter(s.shooter);
        s.world.playSound(from, Sound.SHOOT_ARROW, 1f, 1f);
    }

    /* ------------------------------ техники блокплейсмента ------------------------------ */

    private void startScript(Sess s, Script sc, Location pl) {
        s.script = sc;
        s.scriptOps = ops(sc);
        s.scriptIdx = 0;
        s.scriptWait = 0;
        s.scriptTicks = 0;
        s.scriptFail = 0;
        s.swayT = 0;
        s.ax = (int) Math.floor(s.x);
        s.ay = (int) Math.floor(groundBelow(s, s.x, s.y, s.z) + 0.01);   // клетка прямо над опорой
        s.az = (int) Math.floor(s.z);
        double dx = pl.getX() - s.x, dz = pl.getZ() - s.z;
        if (Math.abs(dx) >= Math.abs(dz)) {
            s.fxa = dx >= 0 ? 1 : -1;
            s.fza = 0;
        } else {
            s.fxa = 0;
            s.fza = dz >= 0 ? 1 : -1;
        }
        s.rxa = -s.fza;
        s.rza = s.fxa;
        trace(s, "техника: " + sc.title);
    }

    private Block scriptCell(Sess s, int df, int dr, int dh) {
        return s.world.getBlockAt(s.ax + df * s.fxa + dr * s.rxa, s.ay + dh, s.az + df * s.fza + dr * s.rza);
    }

    private void endScript(Sess s, String why) {
        trace(s, "техника " + (s.script == null ? "" : s.script.title) + " закончена: " + why);
        s.script = null;
        s.swayT = 0;
        s.scriptCd = "blocks".equals(s.drill) ? 40 : (int) ((320 - 160 * s.lv.blockSkill) * (s.persona == 4 ? 0.6 : 1.0));   // пауза между техниками: C около 11 с, B около 9 с, A около 8 с
    }

    /** Один шаг выполняемой техники. true - тик занят техникой, остальные умения в этот тик не нужны. */
    private boolean scriptTick(Sess s, Location pl, double flat) {
        if (s.script == null) return false;
        s.scriptTicks++;
        if (s.scriptTicks > 300 || s.consumeT > 0 || s.hp <= 7) {
            endScript(s, "прервана");
            return false;
        }
        // техника имеет смысл, только пока игрок стоит впереди (по оси постройки) и на нормальной дистанции: ушёл вбок или назад - бросаем
        double adx = pl.getX() - (s.ax + 0.5), adz = pl.getZ() - (s.az + 0.5), al = Math.max(0.001, Math.hypot(adx, adz));
        double align = (adx * s.fxa + adz * s.fza) / al;
        if (align < 0.35 || flat < 1.6 || flat > 12.5) {
            endScript(s, "игрок ушёл с линии, блоки уже не нужны");
            return false;
        }
        if (s.mineBlock != null || s.swayT > 0) return true;   // копаем или качаемся (движение задаёт step)
        if (s.scriptWait > 0) {
            s.scriptWait--;
            return true;
        }
        int[] o = s.scriptOps[s.scriptIdx];
        boolean advance = true;
        switch (o[0]) {
            case PLACE: {
                Block t = scriptCell(s, o[1], o[2], o[3]);
                if (t.getType() != Material.AIR) break;   // уже стоит
                if (s.blocks <= 0) {
                    endScript(s, "кончились блоки");
                    return false;
                }
                if (s.rnd.nextDouble() > 0.55 + 0.45 * s.lv.blockSkill) {   // менее опытный бот не сразу попадает куда нужно
                    s.scriptWait = 2;
                    advance = false;
                    break;
                }
                if (inBounds(t.getX(), t.getY(), t.getZ()) && canPlace(s, t, 3.9)) {
                    put(s, t, Material.SANDSTONE);
                    if (t.getType() == Material.AIR) {   // put отказал (слишком близко к движущемуся игроку): ждём, пока отойдёт
                        s.scriptWait = 2;
                        advance = false;
                        break;
                    }
                    s.blocks--;
                    hold(s, Material.SANDSTONE, 6);
                    s.bot.swing();
                    trace(s, "техника " + s.script.title + ": блок (" + o[1] + "," + o[2] + "," + o[3] + ") на y=" + t.getY());
                    s.scriptWait = (int) Math.max(2, s.lv.blockDelay * (0.6 + s.rnd.nextDouble() * 0.6));
                } else if (++s.scriptFail > 8) {
                    endScript(s, "не получилось поставить");
                    return false;
                } else {
                    s.scriptWait = 3;
                    advance = false;
                }
                break;
            }
            case BREAK: {
                Block t = scriptCell(s, o[1], o[2], o[3]);
                if (t.getType().isSolid()) mineBlock(s, t);
                break;
            }
            case SWAY:
                s.swayT = o[4];
                s.strafeDir = s.rnd.nextBoolean() ? 1 : -1;
                break;
            case WAIT:
                s.scriptWait = o[4];
                break;
            case BOOST: {
                double dx = pl.getX() - s.x, dz = pl.getZ() - s.z, l = Math.max(0.001, Math.hypot(dx, dz));
                if (s.y <= groundBelow(s, s.x, s.y, s.z) + 1e-6) {
                    s.vy = 0.5;
                    s.mvx = dx / l * 0.42;
                    s.mvz = dz / l * 0.42;
                    s.jumped = true;
                    s.pressure = Math.max(s.pressure, 22);
                    s.wtapT = 0;
                }
                break;
            }
            default: {   // EXIT
                s.pressure = Math.max(s.pressure, o[4]);
                s.retreat = 0;
                if (s.script == Script.FREE_TAP) s.forceStop = 14;   // free build tap: после постройки сразу блок-стоп
                endScript(s, "выход в комбо");
                return true;
            }
        }
        if (advance && ++s.scriptIdx >= s.scriptOps.length) endScript(s, "готово");
        return true;
    }

    /** Глухая стена на пути: бьём блок, пока не пробьём (стрелы и свои конструкции тоже). */
    private void mine(Sess s, double fx, double fz) {
        Block a = cell(s, s.x + fx * 0.8, s.y + 0.1, s.z + fz * 0.8);
        Block b = cell(s, s.x + fx * 0.8, s.y + 1.1, s.z + fz * 0.8);
        // сначала верхний блок, потом нижний: пройти нужно в полный рост
        Block t = b.getType().isSolid() ? b : (a.getType().isSolid() ? a : null);
        if (t == null) return;
        mineBlock(s, t);
    }

    /**
     * Стена на пути: считаем, сколько клеток до обхода слева и справа (по высоте бота) и что быстрее - обойти или пробить.
     * Возвращает {сторона обхода (+1/-1), ширина до прохода, 1 если пробить дешевле}.
     * Чем больше стен игрока бот уже видел (wallCount), тем охотнее он ломает и сразу бьёт, а не топчется у стены.
     */
    private int[] wallPlan(Sess s, double fx, double fz) {
        double lx = -fz, lz = fx;
        int[] w = new int[2];
        for (int si = 0; si < 2; si++) {
            int side = si == 0 ? 1 : -1;
            int width = 7;
            for (int i = 1; i <= 6; i++) {
                double cx = s.x + fx * 0.8 + lx * side * i, cz = s.z + fz * 0.8 + lz * side * i;
                if (!cell(s, cx, s.y + 0.1, cz).getType().isSolid() && !cell(s, cx, s.y + 1.1, cz).getType().isSolid()) {
                    width = i - 1;
                    break;
                }
            }
            w[si] = width;
        }
        int side = w[0] <= w[1] ? 1 : -1;
        int width = Math.min(w[0], w[1]);
        int around = width * 5 + 8;                                   // тиков на обход стены
        int dig = MINE_TICKS + 4;                                     // тиков на пролом блока (у всех одинаково)
        int learn = Math.min(4, s.wallCount) * 4 + (int) (8 * blockLove(s)) + (s.brain.mineEager ? 6 : 0);   // привыкание к постройкам игрока
        return new int[]{side, width, (s.kit.blocks && s.lv.tool > 0 && dig <= around + learn) ? 1 : 0};
    }

    /** Бот бьёт кирку по конкретному блоку и ломает его (барьеры и пол арены не трогаем). */
    private void mineBlock(Sess s, Block t) {
        if (t.getY() < (int) FLOOR || t.getTypeId() == 166 || s.mineBlock != null) return;
        // ломание занимает время: слабый бот копает долго (около 1,5 с), сильный быстро (около 0,3 с)
        s.mineBlock = t;
        s.mineTotal = s.mineLeft = MINE_TICKS;   // у всех алмазная кирка: скорость ломания одинакова на любом тире
    }

    /** Идёт ломание блока: бот стоит, машет киркой, на блоке видны трещины; в конце блок исчезает. */
    private void miningTick(Sess s) {
        Block t = s.mineBlock;
        if (t == null) return;
        if (t.getType() == Material.AIR || Math.hypot(t.getX() + 0.5 - s.x, t.getZ() + 0.5 - s.z) > 3.6) {
            crack(s, t, -1);
            s.mineBlock = null;
            return;
        }
        if (s.mineLeft % 4 == 0) {
            hold(s, Material.DIAMOND_PICKAXE, 8);
            s.bot.swing();
            s.world.playSound(t.getLocation(), Sound.DIG_STONE, 0.7f, 0.9f);
        }
        crack(s, t, Math.min(9, (int) (10.0 * (1.0 - (double) s.mineLeft / Math.max(1, s.mineTotal)))));
        if (--s.mineLeft <= 0) {
            crack(s, t, -1);
            t.setTypeIdAndData(0, (byte) 0, false);
            s.placed.remove(pos(t.getX(), t.getY(), t.getZ()));
            s.world.playSound(t.getLocation(), Sound.DIG_STONE, 1f, 0.8f);
            s.mineBlock = null;
            s.mineCd = 4;
        }
    }

    /** Трещины на ломаемом блоке (стадия 0-9, -1 убирает). */
    private void crack(Sess s, Block t, int stage) {
        try {
            ((org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer) s.p).getHandle().playerConnection.sendPacket(
                    new net.minecraft.server.v1_8_R3.PacketPlayOutBlockBreakAnimation(9000 + s.p.getEntityId(),
                            new net.minecraft.server.v1_8_R3.BlockPosition(t.getX(), t.getY(), t.getZ()), stage));
        } catch (Throwable ignored) {
        }
    }

    /** Ваши стрелы и поплавок: бот - пакетная модель, поэтому попадания считаем сами. */
    private void projectiles(Sess s) {
        // боубуст: наша же стрела вернулась и попала в бота - рывок
        if (!s.boostArrows.isEmpty()) {
            for (Entity e : s.world.getEntities()) {
                if (!(e instanceof Arrow) || !s.boostArrows.contains(e.getEntityId())) continue;
                Location l = e.getLocation();
                double[] last = s.prev.get(e.getEntityId());
                s.prev.put(e.getEntityId(), new double[]{l.getX(), l.getY(), l.getZ()});
                if (last == null) last = new double[]{l.getX(), l.getY(), l.getZ()};
                if (e.getVelocity().getY() > 0) continue;   // ещё летит вверх
                if (segmentHitsBox(last, new double[]{l.getX(), l.getY(), l.getZ()},
                        s.x - 0.65, s.y - 0.25, s.z - 0.65, s.x + 0.65, s.y + 2.05, s.z + 0.65)) {
                    s.boostArrows.remove(e.getEntityId());
                    trace(s, "боубуст: стрела вернулась, рывок");
                    e.remove();
                    // направление рывка: сначала смотрим, куда хотели (к игроку или от него) в момент выстрела
                    s.vx = s.boostDx * 0.95;
                    s.vz = s.boostDz * 0.95;
                    s.vy = 0.55;
                    s.hp -= 2.0 * (1.0 - 0.04 * (s.kit == Kit.COBWEB ? 20 : 15));
                    s.bot.status(2);
                    s.world.playSound(l, Sound.HURT_FLESH, 1f, 1f);
                    s.boostWait = 0;
                    s.pressure = Math.max(s.pressure, 22);
                    s.y += 0.01;
                }
            }
        }
        Set<Integer> seen = new HashSet<Integer>();
        for (Entity e : s.world.getEntities()) {
            if (!(e instanceof Arrow) && !(e instanceof Fish)) continue;
            org.bukkit.entity.Projectile pr = (org.bukkit.entity.Projectile) e;
            if (pr.getShooter() != s.p) continue;
            Location l = e.getLocation();
            double[] last = s.prev.get(e.getEntityId());
            s.prev.put(e.getEntityId(), new double[]{l.getX(), l.getY(), l.getZ()});
            seen.add(e.getEntityId());
            if (last == null) last = new double[]{l.getX(), l.getY(), l.getZ()};
            // умный бот видит летящий в него снаряд и уходит в сторону
            if (s.lv.idx() >= 2 && s.dodgeT == 0 && s.lapseT == 0) {   // во время провала внимания снаряд не замечает
                double tx = s.x - l.getX(), tz = s.z - l.getZ();
                double dist = Math.hypot(tx, tz);
                Vector vel = e.getVelocity();
                if (dist < 11 && dist > 2.5 && vel.getX() * tx + vel.getZ() * tz > 0 && s.rnd.nextDouble() < 0.35 + 0.15 * s.lv.idx() + 0.3 * rodLove(s)) {
                    s.dodgeT = 7;
                    s.strafeDir = s.rnd.nextBoolean() ? 1 : -1;
                }
            }
            // снаряд за тик пролетает несколько блоков: проверяем весь отрезок пути, а не только конечную точку
            if (!segmentHitsBox(last, new double[]{l.getX(), l.getY(), l.getZ()},
                    s.x - 0.65, s.y - 0.25, s.z - 0.65, s.x + 0.65, s.y + 2.05, s.z + 0.65)) continue;
            if (e instanceof Arrow) {
                if (s.hurtTicks > 0) {
                    e.remove();
                    continue;
                }
                double v = e.getVelocity().length();
                double raw = Math.max(2.0, Math.ceil(v * 2.0));
                Vector from = e.getVelocity().clone();
                e.remove();
                damageBot(s, raw, from.getX(), from.getZ(), 0.4, 0.4, false);   // профиль mmc: стрела 0.4 / 0.4
            } else {
                // поплавок: отбрасывание без урона; убрав его, сбрасываем и ссылку у игрока, иначе первый клик "смотает" несуществующий
                e.remove();
                clearHook(s.p);
                double len = Math.max(0.001, Math.sqrt((s.x - s.p.getLocation().getX()) * (s.x - s.p.getLocation().getX())
                        + (s.z - s.p.getLocation().getZ()) * (s.z - s.p.getLocation().getZ())));
                s.vx = s.vx / 2 + (s.x - s.p.getLocation().getX()) / len * 0.4;
                s.vz = s.vz / 2 + (s.z - s.p.getLocation().getZ()) / len * 0.4;
                s.vy = 0.4;   // профиль mmc: удочка 0.4 / 0.4
                s.mvx = 0;
                s.mvz = 0;
                s.y += 0.01;
                s.bot.status(2);
                s.p.playSound(s.p.getLocation(), Sound.HURT_FLESH, 0.8f, 1.3f);
            }
        }
        seen.addAll(s.boostArrows);
        s.prev.keySet().retainAll(seen);
    }

    private static boolean segmentHitsBox(double[] a, double[] b, double x0, double y0, double z0, double x1, double y1, double z1) {
        double[] min = {x0, y0, z0}, max = {x1, y1, z1};
        double tmin = 0, tmax = 1;
        for (int i = 0; i < 3; i++) {
            double d = b[i] - a[i];
            if (Math.abs(d) < 1e-9) {
                if (a[i] < min[i] || a[i] > max[i]) return false;
            } else {
                double t1 = (min[i] - a[i]) / d, t2 = (max[i] - a[i]) / d;
                if (t1 > t2) {
                    double t = t1;
                    t1 = t2;
                    t2 = t;
                }
                tmin = Math.max(tmin, t1);
                tmax = Math.min(tmax, t2);
                if (tmin > tmax) return false;
            }
        }
        return true;
    }

    /** Прыжок по правилам игры: 0.42 вверх и в спринте +0.2 вперёд по направлению движения. */
    private double vanillaJump(Sess s, double dirX, double dirZ) {
        double[] m = {s.mvx, s.mvz};
        if (Math.hypot(dirX, dirZ) < 1e-6) {   // стоял на месте: рывок по текущему движению, если оно есть
            dirX = m[0];
            dirZ = m[1];
        }
        if(s.sprint&&s.sneakT==0){double yaw=Math.toRadians(s.yaw);dirX=-Math.sin(yaw);dirZ=Math.cos(yaw);}
        double vy = VanillaMove.jump(m, dirX, dirZ, s.sprint && s.sneakT == 0);
        s.mvx = m[0];
        s.mvz = m[1];
        return vy;
    }

    /** Есть ли твёрдый блок или опасность в точке (ноги, пояс и голова бота, четыре угла хитбокса). */
    private boolean blocked(Sess s, double x, double y, double z) {
        double[] ys = {y + 0.05, y + 1.0, y + 1.75};
        double[] ox = {-0.3, 0.3};
        for (double h : ys) {
            for (double a : ox) {
                for (double b : ox) {
                    Material m = s.world.getBlockAt((int) Math.floor(x + a), (int) Math.floor(h), (int) Math.floor(z + b)).getType();
                    // паутину обходят только сильные боты и только пока не завязли в ней сами
                    if (m == Material.WEB) {
                        if (s.lv.idx() >= 2 && !s.inWebNow) return true;
                    } else if (m.isSolid() || hazard(m)) return true;
                }
            }
        }
        return false;
    }

    /** Верх ближайшего твёрдого блока под ботом (до 5 блоков вниз); если опоры нет - очень низко (бот падает). */
    private double groundBelow(Sess s, double x, double y, double z) {
        int top = (int) Math.floor(y + 0.01);
        double best = -1000;
        double[] ox = {-0.3, 0.3};
        for (double a : ox) {
            for (double b : ox) {
                for (int by = top; by >= top - 5; by--) {
                    if (s.world.getBlockAt((int) Math.floor(x + a), by, (int) Math.floor(z + b)).getType().isSolid()) {
                        // блок выше ступеньки (поставили в клетку бота, потолок, блоки вокруг): наверх не выталкиваем, смотрим глубже
                        if (by + 1.0 > y + 0.6) continue;
                        best = Math.max(best, by + 1.0);
                        break;
                    }
                }
            }
        }
        return best;
    }

    /** Расстояние от глаз до хитбокса игрока с запасом клиента 0.1 (половина ширины 0.4, как у ванильного луча атаки). */
    private static double boxDist(double ex, double ey, double ez, double x, double y, double z) {
        double dx = Math.max(Math.max(x - 0.4 - ex, 0), ex - (x + 0.4));
        double dy = Math.max(Math.max(y - 0.1 - ey, 0), ey - (y + 1.9));
        double dz = Math.max(Math.max(z - 0.4 - ez, 0), ez - (z + 0.4));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** Защита надетой брони в очках (каждое очко срезает 4% урона). */
    private int armorPoints(Player p) {
        return armorPoints(p.getInventory().getArmorContents());
    }
    private int armorPoints(ItemStack[] ar){
        int pts = 0;
        for (ItemStack it : ar) {
            if (it == null) continue;
            switch (it.getType()) {
                case LEATHER_HELMET: case LEATHER_BOOTS: pts += 1; break;
                case LEATHER_LEGGINGS: pts += 2; break;
                case LEATHER_CHESTPLATE: pts += 3; break;
                case CHAINMAIL_HELMET: case GOLD_HELMET: case IRON_HELMET: pts += 2; break;
                case CHAINMAIL_BOOTS: pts += 1; break;
                case GOLD_BOOTS: pts += 1; break;
                case IRON_BOOTS: pts += 2; break;
                case DIAMOND_HELMET: case DIAMOND_BOOTS: pts += 3; break;
                case CHAINMAIL_LEGGINGS: pts += 4; break;
                case GOLD_LEGGINGS: pts += 3; break;
                case IRON_LEGGINGS: pts += 5; break;
                case DIAMOND_LEGGINGS: pts += 6; break;
                case CHAINMAIL_CHESTPLATE: case GOLD_CHESTPLATE: pts += 5; break;
                case IRON_CHESTPLATE: pts += 6; break;
                case DIAMOND_CHESTPLATE: pts += 8; break;
                default: break;
            }
        }
        return pts;
    }

    private void botHits(Sess s, double dx, double dz, double flat, boolean jumpCrit) {
        Player p = s.p;
        double dmg = botWeapon(s);
        if (jumpCrit) {
            dmg *= 1.5;
            s.bot.crit();
        }
        // в 1.8 обычный урон из кода броню игнорирует: срезаем её сами
        dmg *= 1.0 - 0.04 * Math.min(20, armorPoints(p));
        trace(s, "удар по игроку " + String.format("%.1f", dmg) + (jumpCrit ? " (крит)" : "") + ", flat=" + String.format("%.1f", flat));
        p.damage(dmg);
        if (s.brain != null) s.brain.onDealt(dmg, s.ticks);
        s.taken += dmg;
        s.tookHits++;
        s.combo = 0;
        // отбрасывание как у игроков: от бота, 0.4 по горизонтали (0.9 в спринте), подброс 0.36
        double nx = flat > 0.001 ? dx / flat : 0, nz = flat > 0.001 ? dz / flat : 0;
        // отбрасывание ровно как на сервере (профиль mmc): прежняя скорость вдвое меньше, плюс 0.5274 от бота, подброс 0.35; спринт жертвы сбивается
        double h = 0.5274 * (s.lv.idx() >= 2 ? 0.9 : 1.0);   // сильные боты бьют с W-tap: игрок остаётся ближе, комбо держится
        if (s.lv.idx() >= 2) s.wtapT = s.lv.idx()>=4?2:3;
        // прежнюю скорость игрока сервер не знает (getVelocity хранит последний заданный толчок, например от боубуста, и при делении
        // пополам на каждом ударе копится до двойной силы) - поэтому задаём толчок целиком и без накопления
        double vyk = p.isOnGround() ? 0.35 : 0.22;   // в воздухе подбрасываем слабее, чтобы бот не мог "жонглировать" игроком
        push(p, new Vector(nx * h, vyk, nz * h));
        p.setSprinting(false);
        p.playSound(p.getLocation(), Sound.HURT_FLESH, 1f, 1f);
    }

    /* ------------------------------ ваш удар ------------------------------ */

    private double weapon(ItemStack it) {
        if (it == null) return 1.0;
        double base;
        switch (it.getType()) {
            case DIAMOND_SWORD: base = 7.0; break;
            case IRON_SWORD: base = 6.0; break;
            case STONE_SWORD: base = 5.0; break;
            case WOOD_SWORD:
            case GOLD_SWORD: base = 4.0; break;
            case DIAMOND_AXE: base = 6.0; break;
            case DIAMOND_PICKAXE: base = 5.0; break;
            default: return 1.0;
        }
        // острота в 1.8: +1.25 за уровень
        return base + 1.25 * it.getEnchantmentLevel(org.bukkit.enchantments.Enchantment.DAMAGE_ALL);
    }

    /**
     * Урон меча бота: тот же меч, что у игрока в этом ките (кит у обоих одинаковый). Раньше урон задавался тиром
     * (E 6 ... A 10), и сильный бот бил сильнее любого настоящего меча; теперь тир влияет только на мастерство.
     */
    private double botWeapon(Sess s) {
        return weapon(s.sword);
    }

    /** Попадает ли луч взгляда в хитбокс бота не дальше reach (по текущей позиции и по позициям за время пинга). */
    /** Расстояние до бота по лучу взгляда или -1, если не попадает или между вами стена. */
    private double rayHits(Sess s, double reach) {
        // клиент видит бота там, где он был ping/2 + ~2 тика назад: проверяем удар по этим прошлым положениям, а не по текущему.
        // Дальность считается от глаз до хитбокса именно в том месте, где бот был на экране, так что "дальних" ударов не возникает.
        int back = Math.min(s.hist.length - 1, LagComp.ping(s.p) / 50 + 3);
        double best = rayHitsAt(s, reach, s.x, s.y, s.z);
        for (int i = 0; i <= back; i++) {
            double d = rayHitsAt(s, reach, s.hist[i][0], s.hist[i][1], s.hist[i][2]);
            if (d >= 0 && (best < 0 || d < best)) best = d;
        }
        if (best < 0) return -1;
        Location eye = s.p.getEyeLocation();
        Vector dir = eye.getDirection();
        // сквозь стены не бьём: ни один твёрдый блок не должен стоять на луче до бота
        for (double t = 0.1; t < best; t += 0.1) {
            Material m = s.world.getBlockAt((int) Math.floor(eye.getX() + dir.getX() * t), (int) Math.floor(eye.getY() + dir.getY() * t),
                    (int) Math.floor(eye.getZ() + dir.getZ() * t)).getType();
            if (m.isSolid() && m != Material.BARRIER) return -1;
        }
        return best;
    }

    /** Нет ли твёрдых блоков между двумя точками (для ударов бота). */
    private boolean sight(Sess s, double x0, double y0, double z0, double x1, double y1, double z1) {
        double dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        for (double t = 0.1; t < len; t += 0.1) {   // частый шаг: углы стен тоже перекрывают линию
            double k = t / len;
            Material m = s.world.getBlockAt((int) Math.floor(x0 + dx * k), (int) Math.floor(y0 + dy * k), (int) Math.floor(z0 + dz * k)).getType();
            if (m.isSolid()) return false;   // паутина удар не перекрывает: игрок бьёт сквозь неё (и того, кто в ней застрял), бот тоже
        }
        return true;
    }

    private double rayHitsAt(Sess s, double reach, double bx, double by, double bz) {
        Location eye = s.p.getEyeLocation();
        Vector d = eye.getDirection();
        double[] min = {bx - 0.45, by - 0.1, bz - 0.45};   // 0.3 ширины хитбокса + 0.1 запас клиента + небольшой запас на неточность прицела
        double[] max = {bx + 0.45, by + 1.95, bz + 0.45};
        double[] o = {eye.getX(), eye.getY(), eye.getZ()};
        double[] dir = {d.getX(), d.getY(), d.getZ()};
        double tmin = 0, tmax = reach;
        for (int i = 0; i < 3; i++) {
            if (Math.abs(dir[i]) < 1e-9) {
                if (o[i] < min[i] || o[i] > max[i]) return -1;
            } else {
                double t1 = (min[i] - o[i]) / dir[i], t2 = (max[i] - o[i]) / dir[i];
                if (t1 > t2) {
                    double t = t1;
                    t1 = t2;
                    t2 = t;
                }
                tmin = Math.max(tmin, t1);
                tmax = Math.min(tmax, t2);
                if (tmin > tmax) return -1;
            }
        }
        return tmin;
    }

    /**
     * Урон по боту: броня, поглощение, окно неуязвимости как у игроков (в окне проходит только более сильный удар, на разницу).
     * (ax, az) - направление ОТ атакующего к боту, kbH - сила отбрасывания.
     */
    /**
     * Толчок игроку. Перед ним последний урон заменяем обычным (не от стрелы): плагины вроде BowBooster смотрят на последнюю причину урона
     * и могут подменить скорость на направление взгляда, если там осталась стрела самого игрока (после его боубуста).
     */
    private void push(Player p, Vector v) {
        p.setLastDamageCause(new EntityDamageEvent(p, EntityDamageEvent.DamageCause.CUSTOM, 0.0));
        p.setVelocity(v);
    }

    private boolean damageBot(Sess s, double raw, double ax, double az, double kbH, double kbY, boolean crit) {
        double dmg = raw * (1.0 - 0.04 * Math.min(20,armorPoints(s.armor))) * (s.blockHitT > 0 ? 0.7 : 1.0);
        // jump reset: сильный бот прыгает в момент получения удара и почти остаётся на месте (рано или поздно - наоборот, улетает дальше)
        boolean groundNow = s.y <= groundBelow(s, s.x, s.y, s.z) + 1e-6;
        if (groundNow && s.lv.idx() >= 2 && s.hurtTicks == 0) {
            double skillJr = s.lv.idx() == 2 ? 0.35 : (s.lv.idx() == 3 ? 0.55 : 0.82);   // честная техника топов; в реплеях после удара бот в воздухе 97%, человек 80%
            if (s.rnd.nextDouble() < skillJr) {
                kbH *= 0.45;
                kbY = 0.42;
            } else if (s.rnd.nextDouble() < 0.3) {
                kbH *= 1.25;   // прыгнул не вовремя
            }
        }
        if (s.hurtTicks > 0) {
            if (dmg <= s.lastDmg) return false;
            double diff = dmg - s.lastDmg;
            s.lastDmg = dmg;
            dmg = diff;
        } else {
            s.lastDmg = dmg;
            s.hurtTicks = 10;
        }
        if (s.brain != null) s.brain.onTaken(dmg, s.ticks);   // планировщик считает полный урон удара (до поглощения)
        if (s.abs > 0) {
            double take = Math.min(s.abs, dmg);
            s.abs -= take;
            dmg -= take;
        }
        s.hp -= dmg;
        s.dealt += dmg;
        if (s.lv.idx() >= 1) s.pressure = Math.max(s.pressure, 10 + 2 * s.lv.idx());   // получил удар - сразу догоняет, а не стоит
        if (s.ticks - s.lastGot > 25) s.gotHit = 0;   // серия ударов по боту: считаем для удочки против комбо
        s.gotHit++;
        s.lastGot = s.ticks;
        // выход из серии, как у топов: после второго удара подряд бот не бежит по прямой под следующий удар,
        // а на приземлении уходит шагом в сторону со смены стрейфа - игрок теряет линию и бьёт мимо
        int escape=s.strafeDir;
        double awayX=az/Math.max(.001,Math.hypot(ax,az)),awayZ=-ax/Math.max(.001,Math.hypot(ax,az));
        if(blocked(s,s.x+awayX*escape*.8,s.y,s.z+awayZ*escape*.8))escape=-escape;
        s.recovery.hit(s.ticks,s.lv.idx(),s.gotHit,escape,s.rnd);
        if(s.gotHit>=2)s.rodFollow=0;
        s.bot.status(2);
        // удар сбивает прицел на пару тиков (у людей после попадания ошибка прицела 22-25°, у бота была 3-6°)
        if (s.lv.idx() >= 2 && s.lv.idx() <= 3 && s.lapseT == 0) {   // у B и A прицел после удара не сбивается: в серии он должен отвечать
            s.lapseT = 2 + s.rnd.nextInt(3);
            s.lapseWant = s.yaw + s.rnd.nextGaussian() * 12.0;
        }
        s.p.playSound(s.p.getLocation(), Sound.HURT_FLESH, 1f, 1f);
        double l = Math.sqrt(ax * ax + az * az);
        if (l < 0.001) {
            ax = 0;
            az = 1;
            l = 1;
        }
        // как в игре: половина прежней скорости плюс импульс от атакующего, подброс не больше 0.4
        s.vx = (s.mvx+s.vx) / 2 + ax / l * kbH;
        s.vz = (s.mvz+s.vz) / 2 + az / l * kbH;
        s.vy = Math.min(0.4, s.vy / 2 + kbY);
        s.mvx = 0;
        s.mvz = 0;
        s.y += 0.01;
        if (s.hp <= 0) roundEnd(s, true);
        return true;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onSwing(PlayerAnimationEvent e) {
        Sess s = sessions.get(e.getPlayer().getUniqueId());
        if (s == null) return;
        s.pSwing = true;   // для записи повтора
        if (s.pause > 0) return;
        Player p = e.getPlayer();
        double weapon = weapon(p.getItemInHand());
        if (weapon <= 1.0) return;
        s.swings++;
        double rayD = rayHits(s, 3.1);   // максимум 3 блока до хитбокса, как в игре
        if (rayD < 0) {
            trace(s, "мимо: взмах не попал в бота (ping " + LagComp.ping(p) + ")");
            return;
        }
        double dmg = weapon;
        boolean crit = !p.isOnGround() && p.getFallDistance() > 0f;
        if (crit) {
            dmg *= 1.5;
            s.bot.crit();
        }
        Location pl = p.getLocation();
        double h = 0.5274;   // профиль mmc, как у игроков
        // попадание по модельке считаем всегда, даже если урон не прошёл (окно неуязвимости, слабый удар)
        s.hits++;
        if (damageBot(s, dmg, s.x - pl.getX(), s.z - pl.getZ(), h, 0.35, crit)) {
            s.combo++;
            s.bestCombo = Math.max(s.bestCombo, s.combo);
            if (crit) s.crits++;
        }
    }

    private void cancelEvidence(Sess s){
        s.memory.newRound();s.shotEvidence.clear();s.groundEvidence.clear();
    }

    private boolean tacticAvailable(Sess s,TacticMemory.Action action,double distance){
        // Survival and explicit practice take precedence over a temporary preference.
        return s.hp+s.abs<=6||action.name().equalsIgnoreCase(s.drill)
                ||s.memory.available(action,distance,s.ticks);
    }

    private void groundAttempt(Sess s,Block b,Material material,boolean coverHadSight){
        TacticMemory.Action action=material==Material.WEB?TacticMemory.Action.WEB:
                material==Material.STATIONARY_LAVA?TacticMemory.Action.LAVA:
                coverHadSight?TacticMemory.Action.COVER:null;
        if(action==null)return;
        if(action==TacticMemory.Action.COVER)for(GroundEvidence old:s.groundEvidence)
            if(old.trial.action==action&&s.memory.pending(old.trial))return; // one wall, one observation
        double distance=Math.hypot(s.p.getLocation().getX()-s.x,s.p.getLocation().getZ()-s.z);
        TacticMemory.Trial trial=s.memory.begin(action,distance,s.ticks,action==TacticMemory.Action.COVER?20:40);
        s.groundEvidence.add(new GroundEvidence(b,trial,s.taken));
    }

    private void observeEvidence(Sess s){
        Location p=s.p.getLocation();
        for(java.util.Iterator<GroundEvidence> it=s.groundEvidence.iterator();it.hasNext();){
            GroundEvidence e=it.next();
            if(!s.memory.pending(e.trial)){it.remove();continue;}
            Material type=e.block.getType();boolean success=false;
            if(e.trial.action==TacticMemory.Action.COVER){
                if(s.taken>e.taken){s.memory.finish(e.trial,false,s.ticks);it.remove();continue;}
                boolean hidden=type.isSolid()&&!sight(s,s.x,s.y+1.5,s.z,p.getX(),p.getY()+1,p.getZ());
                e.hidden=hidden?e.hidden+1:0;success=e.hidden>=3;
            }else{
                boolean overlap=e.block.getX()<p.getX()+.3&&e.block.getX()+1>p.getX()-.3
                        &&e.block.getZ()<p.getZ()+.3&&e.block.getZ()+1>p.getZ()-.3
                        &&e.block.getY()<p.getY()+1.8&&e.block.getY()+1>p.getY();
                success=overlap&&(e.trial.action==TacticMemory.Action.WEB?type==Material.WEB:
                        type==Material.LAVA||type==Material.STATIONARY_LAVA);
            }
            if(success){s.memory.finish(e.trial,true,s.ticks);it.remove();}
        }
        for(java.util.Iterator<ShotEvidence> it=s.shotEvidence.values().iterator();it.hasNext();){
            ShotEvidence e=it.next();
            if(!s.memory.pending(e.trial)){it.remove();continue;}
            if(e.arrow.isDead()||e.arrow.isOnGround()){s.memory.finish(e.trial,false,s.ticks);it.remove();}
        }
        s.memory.expire(s.ticks);
    }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void onTacticArrow(org.bukkit.event.entity.EntityDamageByEntityEvent e){
        if(e.isCancelled()||e.getFinalDamage()<=0||!(e.getEntity() instanceof Player)||!(e.getDamager() instanceof Arrow))return;
        Sess s=sessions.get(e.getEntity().getUniqueId());if(s==null||s.pause>0)return;
        ShotEvidence evidence=s.shotEvidence.remove(e.getDamager().getEntityId());
        if(evidence!=null)s.memory.finish(evidence.trial,true,s.ticks);
    }

    /* ------------------------------ защита и служебное ------------------------------ */

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        if (watchers.containsKey(e.getEntity().getUniqueId())) {   // зритель повтора неуязвим
            e.setCancelled(true);
            return;
        }
        Sess s = sessions.get(e.getEntity().getUniqueId());
        if (s == null) return;
        Player p = (Player) e.getEntity();
        if (s.pause > 0 || e.getCause() == EntityDamageEvent.DamageCause.VOID) {
            e.setCancelled(true);
            if (e.getCause() == EntityDamageEvent.DamageCause.VOID) roundEnd(s, false);
            return;
        }
        // finalDamage уже учитывает поглощение, поэтому сравниваем только с сердцами
        if (p.getHealth() - e.getFinalDamage() <= 0.5) {
            e.setCancelled(true);
            roundEnd(s, false);
        }
    }

    /** Если всё же умерли (не должны): ничего не теряем и возвращаемся на арену, а не в хаб. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent e) {
        final Sess s = sessions.get(e.getEntity().getUniqueId());
        if (s == null) return;
        e.setKeepInventory(true);
        e.getDrops().clear();
        e.setDroppedExp(0);
        e.setDeathMessage(null);
        s.dead = true;
        Bukkit.getScheduler().runTask(plugin, new Runnable() {
            public void run() {
                if (s.p.isOnline() && s.p.isDead()) s.p.spigot().respawn();
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent e) {
        final Sess s = sessions.get(e.getPlayer().getUniqueId());
        if (s == null || !s.dead) return;
        s.dead = false;
        e.setRespawnLocation(new Location(s.world, CX, FLOOR, PLAYER_Z, 0f, 0f));
        s.scoreB++;
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            public void run() {
                if (sessions.get(s.p.getUniqueId()) == s) resetRound(s, false);
            }
        }, 2L);
    }

    private Sess sessAt(Block b) {
        return byWorld.get(b.getWorld().getName());
    }

    /** Ставить блоки можно внутри клетки, всё поставленное запоминаем для уборки. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlace(BlockPlaceEvent e) {
        Sess s = sessions.get(e.getPlayer().getUniqueId());
        if (s == null) return;
        Block b = e.getBlock();
        if (!inBounds(b.getX(), b.getY(), b.getZ()) || s.pause > 0) {
            e.setCancelled(true);
            return;
        }
        e.setCancelled(false);
        s.placed.add(pos(b.getX(), b.getY(), b.getZ()));
        s.pBlocks++;
    }

    /** Взмахи игрока: по ним бот оценивает ваш КПС. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerSwing(org.bukkit.event.player.PlayerAnimationEvent e) {
        Sess s = sessions.get(e.getPlayer().getUniqueId());
        if (s != null) s.pSwings++;
    }

    /** Ломать можно только то, что поставлено в этом бою; ничего не выпадает. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBreak(BlockBreakEvent e) {
        Sess s = sessions.get(e.getPlayer().getUniqueId());
        if (s == null) return;
        Block b = e.getBlock();
        String key = pos(b.getX(), b.getY(), b.getZ());
        e.setCancelled(true);
        if (s.placed.contains(key) && s.pause == 0) {
            b.setTypeIdAndData(0, (byte) 0, false);
            s.placed.remove(key);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBucket(PlayerBucketEmptyEvent e) {
        Sess s = sessions.get(e.getPlayer().getUniqueId());
        if (s == null) return;
        Block t = e.getBlockClicked().getRelative(e.getBlockFace());
        if (!inBounds(t.getX(), t.getY(), t.getZ()) || s.pause > 0) {
            e.setCancelled(true);
            return;
        }
        e.setCancelled(false);
        s.placed.add(pos(t.getX(), t.getY(), t.getZ()));
        s.pBlocks++;
        // игрок вылил лаву или воду: бот постарается забрать её в ведро (если у него есть пустое)
        if (e.getBucket() == Material.LAVA_BUCKET) s.fluids.add(new int[]{t.getX(), t.getY(), t.getZ(), 1, s.ticks, 0});
        else if (e.getBucket() == Material.WATER_BUCKET) s.fluids.add(new int[]{t.getX(), t.getY(), t.getZ(), 2, s.ticks, 0});
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBucketFill(PlayerBucketFillEvent e) {
        Sess s = sessions.get(e.getPlayer().getUniqueId());
        if (s == null) return;
        Block b = e.getBlockClicked();
        boolean mine = s.placed.contains(pos(b.getX(), b.getY(), b.getZ()));
        e.setCancelled(!mine);
        if (mine) s.placed.remove(pos(b.getX(), b.getY(), b.getZ()));
    }

    /** Растекающаяся жидкость - тоже наша, убираем её в конце раунда. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFlow(BlockFromToEvent e) {
        Sess s = sessAt(e.getBlock());
        if (s == null || s.placed.size() > 6000) return;
        Block to = e.getToBlock();
        s.placed.add(pos(to.getX(), to.getY(), to.getZ()));
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrop(PlayerDropItemEvent e) {
        if (active(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPickup(PlayerPickupItemEvent e) {
        if (active(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        if (!active(p)) return;
        ItemStack it = p.getItemInHand();
        Sess ps = sessions.get(p.getUniqueId());
        if (ps != null && it != null) {
            if (it.getType() == Material.FISHING_ROD) ps.pRods++;
            else if (it.getType() == Material.BOW) ps.pBows++;
        }
        if (it == null || !it.hasItemMeta()) return;
        String name = it.getItemMeta().getDisplayName();
        if (it.getType() == Material.BARRIER && EXIT_NAME.equals(name)) {
            e.setCancelled(true);
            leave(p);
            return;
        }
        Watch w = watchers.get(p.getUniqueId());
        if (w == null || name == null) return;
        e.setCancelled(true);
        if (name.equals(W_PAUSE)) {
            w.paused = !w.paused;
        } else if (name.equals(W_SLOW)) {
            w.speed = Math.max(0.25, w.speed / 2);
        } else if (name.equals(W_FAST)) {
            w.speed = Math.min(8.0, w.speed * 2);
        } else if (name.equals(W_RESTART)) {
            watchRestart(w);
        }
        p.playSound(p.getLocation(), Sound.CLICK, 0.6f, 1.5f);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (!active(p)) return;
        String m = e.getMessage().toLowerCase().trim();
        String c = m.split(" ")[0];
        if (c.equals("/l") || c.equals("/leave") || c.equals("/hub") || c.equals("/lobby") || c.equals("/spawnhub")
                || m.equals("/bot leave") || m.equals("/bot exit")) {
            e.setCancelled(true);
            leave(p);
        }
    }

    /** Игрок ест или пьёт: бот это видит и давит. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerConsume(org.bukkit.event.player.PlayerItemConsumeEvent e) {
        Sess s = sessions.get(e.getPlayer().getUniqueId());
        if (s != null) s.pHeals++;
        if (s != null && s.lv.idx() >= 1) {
            s.pressure = s.lv.idx() >= 2 ? 70 : 50;   // игрок лечится: C и выше бросаются добивать, не дают доесть
            if (s.lv.idx() >= 2) {
                s.antiHeal = 60 + (int) (40 * healLove(s));   // кто лечится часто, того бот прижимает дольше
                s.retreat = 0;
                s.comboT = Math.max(s.comboT, 10);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Watch w = watchers.get(e.getPlayer().getUniqueId());
        if (w != null) endWatch(w, false);
        Sess s = sessions.get(e.getPlayer().getUniqueId());
        if (s != null) end(s, false);
        pending.remove(e.getPlayer().getUniqueId());
    }

    private void hud(Sess s) {
        double abs = ((org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer) s.p).getHandle().getAbsorptionHearts();
        String you = String.format("%.1f", s.p.getHealth() + abs).replace(',', '.');
        String bot = String.format("%.1f", Math.max(0, s.hp) + s.abs).replace(',', '.');
        String stage = s.g == null ? "" : "§dЭтап " + (s.g.stage + 1) + "/" + G_LEVELS.length + "   §8|   ";
        FbHud.actionBar(s.p, stage + "§aВы §f" + you + " §c❤   §8|   §7Счёт §a" + s.scoreP + "§7:§c" + s.scoreB
                + "   §8|   §c❤ §f" + bot + " §7" + s.lv.title);
    }

    /* ------------------------------ раскладка кита ------------------------------ */

    private final Map<UUID, Kit> editing = new HashMap<UUID, Kit>();
    private File layoutFile;
    private YamlConfiguration layoutCfg;

    private YamlConfiguration cfg() {
        if (layoutCfg == null) {
            layoutFile = new File(plugin.getDataFolder(), "botkit.yml");
            layoutCfg = YamlConfiguration.loadConfiguration(layoutFile);
        }
        return layoutCfg;
    }

    /** Слоты предметов кита у игрока: сохранённые или по умолчанию; конфликты и слот 8 (выход) разруливаем. */
    private Map<String, Integer> layout(UUID id, Kit kit) {
        Map<String, Integer> res = new HashMap<String, Integer>();
        Set<Integer> used = new HashSet<Integer>();   // 9-й слот свободен: выход из боя командой /leave
        List<KI> list = items(kit);
        for (KI ki : list) {
            int slot = cfg().getInt(id + "." + kit.id + "." + ki.key, ki.def);
            if (slot < 0 || slot > 35 || used.contains(slot)) slot = -1;
            if (slot >= 0) {
                res.put(ki.key, slot);
                used.add(slot);
            }
        }
        for (KI ki : list) {
            if (res.containsKey(ki.key)) continue;
            int slot = ki.def;
            if (used.contains(slot)) {
                for (int i = 0; i < 36; i++) {
                    if (!used.contains(i)) {
                        slot = i;
                        break;
                    }
                }
            }
            res.put(ki.key, slot);
            used.add(slot);
        }
        return res;
    }

    private static int toGui(int slot) {
        return slot < 9 ? 27 + slot : slot - 9;
    }

    private static int fromGui(int gui) {
        return gui >= 27 ? gui - 27 : gui + 9;
    }

    void openEditor(Player p, Kit kit) {
        if(active(p)){p.sendMessage(P+"§7Редактор раскладки доступен из лобби. В бою можно переставлять свои предметы в инвентаре.");return;}
        editing.put(p.getUniqueId(), kit);
        Inventory inv = Bukkit.createInventory(null, 36, EDITOR + kit.title);
        Map<String, Integer> lay = layout(p.getUniqueId(), kit);
        for (KI ki : items(kit)) inv.setItem(toGui(lay.get(ki.key)), ki.stack());
        p.openInventory(inv);
        p.sendMessage(P + "§7перетащите предметы кита " + kit.title + " §7в удобные слоты (нижний ряд - хотбар). Закройте окно, чтобы сохранить.");
    }

    private boolean isEditor(String title) {
        return title != null && title.startsWith(EDITOR);
    }

    @EventHandler
    public void onEditorClose(InventoryCloseEvent e) {
        if (e.getInventory() == null || !isEditor(e.getInventory().getTitle()) || !(e.getPlayer() instanceof Player)) return;
        Player p = (Player) e.getPlayer();
        Kit kit = editing.remove(p.getUniqueId());
        if (kit == null) return;
        ItemStack cur = p.getItemOnCursor();
        if (cur != null && cur.getType() != Material.AIR) p.setItemOnCursor(null);
        Map<String, Integer> old = layout(p.getUniqueId(), kit);
        Set<String> done = new HashSet<String>();
        List<KI> list = items(kit);
        for (int i = 0; i < 36; i++) {
            ItemStack it = e.getInventory().getItem(i);
            if (it == null) continue;
            // одинаковые предметы взаимозаменяемы: отдаём первому ещё не размещённому с тем же материалом
            for (KI ki : list) {
                if (!done.contains(ki.key) && ki.mat == it.getType()) {
                    old.put(ki.key, fromGui(i));
                    done.add(ki.key);
                    break;
                }
            }
        }
        for (KI ki : list) cfg().set(p.getUniqueId() + "." + kit.id + "." + ki.key, old.get(ki.key));
        try {
            cfg().save(layoutFile);
        } catch (IOException ex) {
            plugin.getLogger().warning("botkit.yml: " + ex);
        }
        p.sendMessage(P + "§aраскладка кита " + kit.title + " §aсохранена.");
        Sess s = sessions.get(p.getUniqueId());
        if (s != null && s.kit == kit) p.sendMessage(P+"§7Новая раскладка применится в следующем раунде.");
    }

    /** Перестановки внутри редактора разрешены явно: обработчики лобби Alley иначе запретили бы любые клики. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEditorClick(InventoryClickEvent e) {
        if (e.getInventory() == null || !isEditor(e.getInventory().getTitle())) return;
        InventoryAction ac = e.getAction();
        boolean top = e.getClickedInventory() != null && e.getClickedInventory() == e.getInventory();
        boolean bad = !top || ac == InventoryAction.MOVE_TO_OTHER_INVENTORY || ac == InventoryAction.HOTBAR_SWAP
                || ac == InventoryAction.HOTBAR_MOVE_AND_READD || ac == InventoryAction.CLONE_STACK
                || ac == InventoryAction.COLLECT_TO_CURSOR || ac == InventoryAction.DROP_ALL_SLOT
                || ac == InventoryAction.DROP_ONE_SLOT || ac == InventoryAction.DROP_ALL_CURSOR
                || ac == InventoryAction.DROP_ONE_CURSOR;
        e.setCancelled(bad);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEditorDrag(InventoryDragEvent e) {
        if (e.getInventory() == null || !isEditor(e.getInventory().getTitle())) return;
        boolean bad = false;
        for (int raw : e.getRawSlots()) {
            if (raw >= 36) bad = true;
        }
        e.setCancelled(bad);
    }

    /* ------------------------------ просмотр повтора ------------------------------ */

    private static final String W_PAUSE = "§f⏯ Пауза / продолжить";
    private static final String W_SLOW = "§7Медленнее";
    private static final String W_FAST = "§7Быстрее";
    private static final String W_RESTART = "§bСначала";

    /** Зритель повтора: летает по арене, видит двух призраков (игрока и бота) и блоки, как они были. */
    private final class Watch {
        final Player v;
        final BotReplay.Rec rec;
        final World world;
        final Ghost pg, bg;
        int idx, blockIdx, lastRound = -1, ticks;
        double acc, speed = 1.0;
        boolean paused;
        int pHand = -1, bHand = -1;
        boolean ended;
        int projIdx;
        /** Показанные зрителю снаряды: id в записи -> сущность (только пакеты, в мир не добавляется). */
        final Map<Integer, net.minecraft.server.v1_8_R3.Entity> shown = new HashMap<Integer, net.minecraft.server.v1_8_R3.Entity>();

        Watch(Player v, BotReplay.Rec rec, World world) {
            this.v = v;
            this.rec = rec;
            this.world = world;
            this.pg = new Ghost(plugin, v, world, rec.nick, rec.uuid.toString());
            this.bg = new Ghost(plugin, v, world, rec.botNick.isEmpty() ? "Bot " + Level.values()[rec.levelOrd].en : rec.botNick, rec.botSkinUuid.isEmpty() ? null : rec.botSkinUuid);
        }
    }

    private final Map<UUID, Watch> watchers = new HashMap<UUID, Watch>();
    private final Set<String> watchWorlds = new HashSet<String>();

    void startWatch(Player p, BotReplay.Rec rec) {
        if (sessions.containsKey(p.getUniqueId())) {
            p.sendMessage("§cСначала выйдите из боя: §f/l");
            return;
        }
        Watch old = watchers.get(p.getUniqueId());
        if (old != null) endWatch(old, false);
        World w = acquireWorld();
        if (w == null) {
            p.sendMessage("§cВсе арены сейчас заняты, зайдите чуть позже.");
            return;
        }
        watchWorlds.add(w.getName());
        Watch k = new Watch(p, rec, w);
        watchers.put(p.getUniqueId(), k);
        p.closeInventory();
        p.setGameMode(GameMode.ADVENTURE);
        p.setAllowFlight(true);
        p.setFlying(true);
        p.getInventory().clear();
        p.getInventory().setArmorContents(null);
        p.getInventory().setItem(0, item(Material.WATCH, 0, W_PAUSE, "§7Пауза и продолжение."));
        p.getInventory().setItem(1, item(Material.REDSTONE_TORCH_ON, 0, W_SLOW, "§7Скорость повтора /2."));
        p.getInventory().setItem(2, item(Material.TORCH, 0, W_FAST, "§7Скорость повтора x2."));
        p.getInventory().setItem(4, item(Material.PAPER, 0, W_RESTART, "§7Начать повтор заново."));
        p.getInventory().setItem(8, item(Material.BARRIER, 0, EXIT_NAME, "§7Выйти из повтора."));
        p.getInventory().setHeldItemSlot(0);
        p.updateInventory();
        p.teleport(new Location(w, CX, FLOOR + 6, PLAYER_Z - 8, 0f, 25f));
        p.setFlying(true);
        for (Player o : Bukkit.getOnlinePlayers()) {
            if (o != p && o.getWorld().equals(w)) p.hidePlayer(o);
        }
        p.sendMessage(P + "§7повтор боя §f" + rec.nick + " §7против бота " + Level.values()[rec.levelOrd].title
                + "§7. Предметы: пауза, скорость, заново, выход.");
        if (!rec.frames.isEmpty()) watchApply(k, 0);
        k.idx = 1;
    }

    private void endWatch(Watch w, boolean toLobby) {
        if (w.ended) return;
        w.ended = true;
        watchers.remove(w.v.getUniqueId());
        watchWorlds.remove(w.world.getName());
        w.pg.remove();
        w.bg.remove();
        clearProjectiles(w);
        if (!w.v.isOnline()) return;
        // вернуть клиенту настоящие блоки арены
        for (int[] b : w.rec.blocks) {
            w.v.sendBlockChange(new Location(w.world, b[1], b[2], b[3]), 0, (byte) 0);
        }
        w.v.setAllowFlight(false);
        w.v.setFlying(false);
        try {
            if (toLobby || w.v.getWorld().equals(w.world)) toHub.accept(w.v);
        } catch (Throwable t) {
            plugin.getLogger().warning("BotDuel: не удалось вернуть зрителя в лобби: " + t);
        }
    }

    private void watchTick(Watch w) {
        if (!w.v.isOnline() || !w.world.equals(w.v.getWorld())) {
            endWatch(w, false);
            return;
        }
        w.ticks++;
        if (!w.paused && w.idx < w.rec.frames.size()) {
            w.acc += w.speed;
            while (w.acc >= 1 && w.idx < w.rec.frames.size()) {
                watchApply(w, w.idx++);
                w.acc -= 1;
            }
            if (w.idx >= w.rec.frames.size()) {
                w.paused = true;
                w.v.sendMessage(P + "§7повтор закончился. §f«Сначала» §7- ещё раз, барьер - выход.");
            }
        }
        if (w.ticks % 10 == 0) {
            float[] f = w.rec.frames.isEmpty() ? new float[BotReplay.F] : w.rec.frames.get(Math.max(0, Math.min(w.idx, w.rec.frames.size()) - 1));
            FbHud.actionBar(w.v, "§7Повтор §8| §fРаунд " + ((int) f[16] + 1) + " §8| §a" + String.format("%.1f", f[14]).replace(',', '.')
                    + " §c❤ §8| §c❤ §f" + String.format("%.1f", f[15]).replace(',', '.') + " §8| §f" + (w.paused ? "пауза" : "x" + w.speed)
                    + " §8| §7" + (w.idx / 20) + "/" + (w.rec.frames.size() / 20) + " с");
        }
    }

    private void watchApply(Watch w, int i) {
        float[] f = w.rec.frames.get(i);
        boolean dia = Kit.values()[w.rec.kitOrd] == Kit.COBWEB;
        int round = (int) f[16];
        if (round != w.lastRound) {
            // новый раунд: призраки появляются заново на своих местах
            w.pg.remove();
            w.bg.remove();
            w.pg.spawn(f[0], f[1], f[2], f[3], new ItemStack(Material.DIAMOND_SWORD));
            w.bg.spawn(f[7], f[8], f[9], f[10], new ItemStack(Material.DIAMOND_SWORD));
            Material[] armor = dia
                    ? new Material[]{Material.DIAMOND_BOOTS, Material.DIAMOND_LEGGINGS, Material.DIAMOND_CHESTPLATE, Material.DIAMOND_HELMET}
                    : new Material[]{Material.IRON_BOOTS, Material.IRON_LEGGINGS, Material.IRON_CHESTPLATE, Material.IRON_HELMET};
            for (int a = 0; a < 4; a++) {
                w.pg.equip(1 + a, new ItemStack(armor[a]));
                w.bg.equip(1 + a, new ItemStack(armor[a]));
            }
            w.lastRound = round;
            w.pHand = Material.DIAMOND_SWORD.getId();
            w.bHand = Material.DIAMOND_SWORD.getId();
        }
        int pf = (int) f[5], bf = (int) f[12];
        w.pg.move(f[0], f[1], f[2], f[3], f[4], (pf & 1) != 0, (pf & 2) != 0);
        w.bg.move(f[7], f[8], f[9], f[10], f[11], false, (bf & 2) != 0);
        if ((pf & 4) != 0) w.pg.swing();
        if ((bf & 4) != 0) w.bg.swing();
        if ((int) f[6] != w.pHand) {
            w.pHand = (int) f[6];
            Material m = Material.getMaterial(w.pHand);
            w.pg.equip(0, m == null || m == Material.AIR ? new ItemStack(Material.AIR) : new ItemStack(m));
        }
        if ((int) f[13] != w.bHand) {
            w.bHand = (int) f[13];
            Material m = Material.getMaterial(w.bHand);
            w.bg.equip(0, m == null ? new ItemStack(Material.AIR) : (m == Material.POTION ? new ItemStack(m, 1, (short) 8229) : new ItemStack(m)));
        }
        while (w.blockIdx < w.rec.blocks.size() && w.rec.blocks.get(w.blockIdx)[0] <= i) {
            int[] b = w.rec.blocks.get(w.blockIdx++);
            w.v.sendBlockChange(new Location(w.world, b[1], b[2], b[3]), b[4], (byte) b[5]);
        }
        watchProjectiles(w, i);
    }

    private void sendPacket(Player v, net.minecraft.server.v1_8_R3.Packet<?> pk) {
        ((org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer) v).getHandle().playerConnection.sendPacket(pk);
    }

    /** Летящие стрелы и поплавки кадра: создаём пакетные сущности, двигаем, а пропавшие убираем. */
    private void watchProjectiles(Watch w, int i) {
        Set<Integer> seen = new HashSet<Integer>();
        net.minecraft.server.v1_8_R3.WorldServer ws = ((org.bukkit.craftbukkit.v1_8_R3.CraftWorld) w.world).getHandle();
        while (w.projIdx < w.rec.projs.size() && w.rec.projs.get(w.projIdx)[0] <= i) {
            float[] q = w.rec.projs.get(w.projIdx++);
            if ((int) q[0] < i) continue;
            int rid = (int) q[1];
            seen.add(rid);
            boolean arrow = (int) q[2] == 0;
            net.minecraft.server.v1_8_R3.Entity ne = w.shown.get(rid);
            try {
                if (ne == null) {
                    ne = arrow ? new net.minecraft.server.v1_8_R3.EntityArrow(ws) : new net.minecraft.server.v1_8_R3.EntityFishingHook(ws);
                    ne.setLocation(q[3], q[4], q[5], q[6], q[7]);
                    // хозяин поплавка - модель того, кто бросил (иначе клиент его не покажет и не нарисует леску)
                    int owner = arrow ? 0 : ((int) q[8] == 0 ? w.pg.id() : w.bg.id());
                    sendPacket(w.v, new net.minecraft.server.v1_8_R3.PacketPlayOutSpawnEntity(ne, arrow ? 60 : 90, owner));
                    w.shown.put(rid, ne);
                } else {
                    ne.setLocation(q[3], q[4], q[5], q[6], q[7]);
                    sendPacket(w.v, new net.minecraft.server.v1_8_R3.PacketPlayOutEntityTeleport(ne));
                }
            } catch (Throwable ignored) {
            }
        }
        for (java.util.Iterator<Map.Entry<Integer, net.minecraft.server.v1_8_R3.Entity>> it = w.shown.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, net.minecraft.server.v1_8_R3.Entity> en = it.next();
            if (!seen.contains(en.getKey())) {
                sendPacket(w.v, new net.minecraft.server.v1_8_R3.PacketPlayOutEntityDestroy(en.getValue().getId()));
                it.remove();
            }
        }
    }

    private void clearProjectiles(Watch w) {
        for (net.minecraft.server.v1_8_R3.Entity ne : w.shown.values()) {
            if (w.v.isOnline()) sendPacket(w.v, new net.minecraft.server.v1_8_R3.PacketPlayOutEntityDestroy(ne.getId()));
        }
        w.shown.clear();
        w.projIdx = 0;
    }

    private void watchRestart(Watch w) {
        for (int[] b : w.rec.blocks) w.v.sendBlockChange(new Location(w.world, b[1], b[2], b[3]), 0, (byte) 0);
        clearProjectiles(w);
        w.idx = 0;
        w.blockIdx = 0;
        w.lastRound = -1;
        w.acc = 0;
        w.paused = false;
    }

    private String watchLabel(File f, int n) {
        try {
            BotReplay.Rec r = BotReplay.load(f);
            long sec = r.frames.size() / 20;
            return "§f" + n + ". §f" + new java.text.SimpleDateFormat("dd.MM HH:mm").format(new java.util.Date(r.started)) + " §8| "
                    + Kit.values()[r.kitOrd].title + " §8| " + Level.values()[r.levelOrd].title + " §8| §a" + r.scoreP + "§7:§c" + r.scoreB
                    + " §8| §7" + (sec / 60) + ":" + (sec % 60 < 10 ? "0" : "") + (sec % 60) + (r.label.isEmpty() ? "" : " §8| §7" + r.label);
        } catch (Throwable t) {
            return "§f" + n + ". §cповреждён";
        }
    }

    /** Команды: /bot replays - список, /bot replay [last|номер]. */
    private void replayCommand(final Player p, String[] a) {
        // поделиться: /bot replay share [номер|last] [all]; открыть чужой по коду: /bot replay watch <код>
        if (a.length >= 2 && (a[1].equalsIgnoreCase("share") || a[1].equalsIgnoreCase("поделиться"))) {
            shareReplay(p, a.length > 2 ? a[2] : "last", a.length > 3 && a[3].equalsIgnoreCase("all"));
            return;
        }
        if (a.length >= 2 && (a[1].equalsIgnoreCase("watch") || a[1].equalsIgnoreCase("code") || a[1].equalsIgnoreCase("код"))) {
            final File f = a.length > 2 ? BotReplay.shared(plugin, a[2]) : null;
            if (f == null) {
                p.sendMessage(P + "§7повтор с таким кодом не найден: §f/bot replay watch <код>");
                return;
            }
            Bukkit.getScheduler().runTaskAsynchronously(plugin, new Runnable() {
                public void run() {
                    try {
                        final BotReplay.Rec rec = BotReplay.load(f);
                        Bukkit.getScheduler().runTask(plugin, new Runnable() {
                            public void run() {
                                if (p.isOnline()) startWatch(p, rec);
                            }
                        });
                    } catch (Throwable t) {
                        p.sendMessage(P + "§cне удалось открыть повтор.");
                    }
                }
            });
            return;
        }
        replayFor(p, p.getUniqueId(), null, a[0].equalsIgnoreCase("replays") || a.length < 2 ? null : a[1]);
    }

    private void shareReplay(final Player p, String which, final boolean everyone) {
        final List<File> files = BotReplay.list(plugin, p.getUniqueId());
        int n = 1;
        if (!which.equalsIgnoreCase("last")) {
            try {
                n = Integer.parseInt(which);
            } catch (NumberFormatException ex) {
                p.sendMessage(P + "§7укажите номер повтора из §f/bot replays §7или last.");
                return;
            }
        }
        if (n < 1 || n > files.size()) {
            p.sendMessage(P + "§7такого повтора нет: §f/bot replays");
            return;
        }
        final File src = files.get(n - 1);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, new Runnable() {
            public void run() {
                try {
                    final String code = BotReplay.share(plugin, src);
                    final BotReplay.Rec head = BotReplay.load(src);
                    Bukkit.getScheduler().runTask(plugin, new Runnable() {
                        public void run() {
                            p.sendMessage(P + "§aповтор опубликован. Код: §f" + code + " §7- смотреть: §f/bot replay watch " + code);
                            String line = "§d" + p.getName() + " §7делится повтором боя с ботом " + Level.values()[head.levelOrd].title + " §7("
                                    + Kit.values()[head.kitOrd].title + "§7, счёт §a" + head.scoreP + "§7:§c" + head.scoreB + "§7) ";
                            if (everyone) {
                                for (Player o : Bukkit.getOnlinePlayers()) sendClickable(o, line + "§f[Смотреть]", "Открыть повтор " + code, "/bot replay watch " + code);
                            } else {
                                sendClickable(p, "§7Показать всем в чате: §f[отправить]", "Отправить ссылку всем", "/bot replay share " + which(src, p) + " all");
                            }
                        }
                    });
                } catch (Throwable t) {
                    p.sendMessage(P + "§cне удалось опубликовать повтор.");
                }
            }
        });
    }

    /** Номер повтора в списке игрока (для кнопки "показать всем"). */
    private String which(File f, Player p) {
        List<File> files = BotReplay.list(plugin, p.getUniqueId());
        int i = files.indexOf(f);
        return i < 0 ? "last" : String.valueOf(i + 1);
    }

    /** Строка чата с кликом по команде (через пакет, как в игре). */
    private void sendClickable(Player to, String text, String hover, String command) {
        try {
            String json = "{\"text\":\"" + jsonEsc(text) + "\",\"clickEvent\":{\"action\":\"run_command\",\"value\":\"" + jsonEsc(command)
                    + "\"},\"hoverEvent\":{\"action\":\"show_text\",\"value\":\"" + jsonEsc(hover) + "\"}}";
            net.minecraft.server.v1_8_R3.IChatBaseComponent comp = net.minecraft.server.v1_8_R3.IChatBaseComponent.ChatSerializer.a(json);
            ((org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer) to).getHandle().playerConnection.sendPacket(
                    new net.minecraft.server.v1_8_R3.PacketPlayOutChat(comp));
        } catch (Throwable t) {
            to.sendMessage(text + " §8(" + command + ")");
        }
    }

    private static String jsonEsc(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private boolean staff(Player p) {
        return p.isOp() || p.hasPermission("apextier.use") || p.hasPermission("apextier.admin");
    }

    /** Повторы игрока owner: which == null - список, иначе номер или last. Для чужих - только персонал. */
    private void replayFor(final Player p, UUID owner, String ownerNick, String which) {
        final List<File> files = BotReplay.list(plugin, owner);
        String who = ownerNick == null ? "ваши повторы" : "повторы игрока §f" + ownerNick + "§7";
        if (which == null) {
            if (files.isEmpty()) {
                p.sendMessage(P + (ownerNick == null ? "§7повторов пока нет: проведите бой с ботом." : "§7у игрока нет повторов."));
                return;
            }
            p.sendMessage(P + "§7" + who + " (последние " + BotReplay.KEEP + "):");
            for (int i = 0; i < files.size() && i < BotReplay.KEEP; i++) p.sendMessage(watchLabel(files.get(i), i + 1));
            p.sendMessage(ownerNick == null ? "§7Смотреть: §f/bot replay <номер> §7или §f/bot replay last"
                    : "§7Смотреть: §f/pretier watch " + ownerNick + " <номер|last>");
            return;
        }
        int n = 1;
        if (!which.equalsIgnoreCase("last")) {
            try {
                n = Integer.parseInt(which);
            } catch (NumberFormatException ex) {
                p.sendMessage(P + "§7укажите номер из списка.");
                return;
            }
        }
        if (n < 1 || n > files.size()) {
            p.sendMessage(P + "§7такого повтора нет: §f/bot replays");
            return;
        }
        final File file = files.get(n - 1);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, new Runnable() {
            public void run() {
                try {
                    final BotReplay.Rec rec = BotReplay.load(file);
                    Bukkit.getScheduler().runTask(plugin, new Runnable() {
                        public void run() {
                            if (p.isOnline()) startWatch(p, rec);
                        }
                    });
                } catch (Throwable t) {
                    p.sendMessage(P + "§cне удалось открыть повтор.");
                }
            }
        });
    }

    /** Сводка по сохранённым боям игроков с ботами: сколько боёв и кто чаще выигрывает на каждом тире (для подстройки баланса). */
    private void printStats(Player p) {
        File root = new File(plugin.getDataFolder(), "botreplays");
        File[] dirs = root.listFiles();
        if (dirs == null) {
            p.sendMessage(P + "§7сохранённых боёв пока нет.");
            return;
        }
        int[][] agg = new int[Level.values().length][3];
        for (File d : dirs) {
            UUID id;
            try {
                id = UUID.fromString(d.getName());
            } catch (IllegalArgumentException e) {
                continue;
            }
            for (File f : BotReplay.list(plugin, id)) {
                try {
                    BotReplay.Rec r = BotReplay.load(f);
                    if (r.levelOrd < 0 || r.levelOrd >= agg.length) continue;
                    agg[r.levelOrd][0]++;
                    if (r.scoreP > r.scoreB) agg[r.levelOrd][1]++;
                    else if (r.scoreB > r.scoreP) agg[r.levelOrd][2]++;
                } catch (Throwable ignored) {
                }
            }
        }
        p.sendMessage(P + "§7бои игроков с ботами (последние повторы каждого игрока):");
        for (int i = agg.length - 1; i >= 0; i--) {
            int n = agg[i][0];
            String wr = n == 0 ? "§8нет данных" : "§fигроки выиграли §a" + Math.round(100.0 * agg[i][1] / n) + "%§7, бот §c" + Math.round(100.0 * agg[i][2] / n) + "%";
            p.sendMessage("§7" + Level.values()[i].title + " §8| §7боёв §f" + n + " §8| " + wr);
        }
        p.sendMessage("§8Бои до сдвига тиров считались по старой шкале: цифры по ним приблизительные.");
    }

    /* ------------------------------ команда ------------------------------ */

    public boolean onCommand(CommandSender sender, Command c, String label, String[] a) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Только для игрока.");
            return true;
        }
        Player p = (Player) sender;
        if (c.getName().equalsIgnoreCase("bot") && a.length > 0 && a[0].equalsIgnoreCase("chat")) {
            if (a.length != 2 || !(a[1].equalsIgnoreCase("on") || a[1].equalsIgnoreCase("off"))) {
                p.sendMessage(P + "§7Чат ботов: §f/bot chat on §7или §f/bot chat off");
                return true;
            }
            boolean enabled = a[1].equalsIgnoreCase("on");
            social.enabled(p.getUniqueId(), enabled);
            p.sendMessage(P + "§7Чат ботов " + (enabled ? "§fвключён" : "§fвыключен") + "§7.");
            return true;
        }
        if (c.getName().equalsIgnoreCase("pretier")) {
            // персонал (тестеры, админы, опка): список всех предварительных тестов и повторы любого игрока
            if (a.length > 0 && (a[0].equalsIgnoreCase("list") || a[0].equalsIgnoreCase("список")
                    || a[0].equalsIgnoreCase("replays") || a[0].equalsIgnoreCase("watch") || a[0].equalsIgnoreCase("смотреть"))) {
                if (!staff(p)) {
                    p.sendMessage("§cТолько для тестеров и администрации.");
                    return true;
                }
                if (a[0].equalsIgnoreCase("list") || a[0].equalsIgnoreCase("список")) {
                    YamlConfiguration cfg = YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "prelim.yml"));
                    List<String> keys = new ArrayList<String>(cfg.getKeys(false));
                    final YamlConfiguration cf = cfg;
                    java.util.Collections.sort(keys, new java.util.Comparator<String>() {
                        public int compare(String x, String y) {
                            return Long.compare(cf.getLong(y + ".when", 0), cf.getLong(x + ".when", 0));
                        }
                    });
                    if (keys.isEmpty()) {
                        p.sendMessage(P + "§7предварительных тир-тестов ещё не было.");
                        return true;
                    }
                    p.sendMessage(P + "§7предварительные тиры (новые сверху):");
                    int shown = 0;
                    for (String key : keys) {
                        if (shown++ >= 25) break;
                        Level lv = Level.of(cf.getString(key + ".tier", ""));
                        String nick = cf.getString(key + ".nick", "?");
                        p.sendMessage("§f" + nick + " §8| " + (lv == null ? "§7не определён" : lv.title) + " §8| §7" + cf.getString(key + ".stages", "")
                                + " §8| §7" + new java.text.SimpleDateFormat("dd.MM HH:mm").format(new java.util.Date(cf.getLong(key + ".when", 0))));
                    }
                    p.sendMessage("§7Повторы игрока: §f/pretier replays <ник> §7, смотреть: §f/pretier watch <ник> <номер|last>");
                    return true;
                }
                if (a.length < 2) {
                    p.sendMessage(P + "§7укажите ник: §f/pretier " + a[0].toLowerCase() + " <ник>");
                    return true;
                }
                UUID owner = Bukkit.getOfflinePlayer(a[1]).getUniqueId();
                replayFor(p, owner, a[1], a[0].equalsIgnoreCase("replays") ? null : (a.length > 2 ? a[2] : "last"));
                return true;
            }
            if (a.length > 0 && (a[0].equalsIgnoreCase("info") || a[0].equalsIgnoreCase("инфо"))) {
                String nick = a.length > 1 ? a[1] : p.getName();
                YamlConfiguration cfg = YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "prelim.yml"));
                for (String key : cfg.getKeys(false)) {
                    if (nick.equalsIgnoreCase(cfg.getString(key + ".nick", ""))) {
                        Level lv = Level.of(cfg.getString(key + ".tier", ""));
                        p.sendMessage(P + "§7предварительный тир §f" + nick + "§7: " + (lv == null ? "§7не определён" : lv.title)
                                + " §8(" + cfg.getString(key + ".stages", "") + "§8)");
                        return true;
                    }
                }
                p.sendMessage(P + "§7у игрока §f" + nick + " §7нет предварительного тира.");
                return true;
            }
            if (a.length > 0 && (a[0].equalsIgnoreCase("start") || a[0].equalsIgnoreCase("go") || a[0].equalsIgnoreCase("старт"))) {
                if (active(p)) {
                    p.sendMessage("§cСначала выйдите из текущего боя: §f/l");
                    return true;
                }
                startGauntlet(p);
                return true;
            }
            // без аргументов: книжка с описанием, напоминанием и настройкой раскладки китов
            openPretierBook(p);
            return true;
        }
        if (a.length == 0) {
            open(p);
            return true;
        }
        if (a[0].equalsIgnoreCase("leave") || a[0].equalsIgnoreCase("exit")) {
            if (active(p)) leave(p);
            else p.sendMessage(P + "§7вы не в бою с ботом.");
            return true;
        }
        if (a[0].equalsIgnoreCase("replays") || a[0].equalsIgnoreCase("replay") || a[0].equalsIgnoreCase("повтор")
                || a[0].equalsIgnoreCase("повторы")) {
            replayCommand(p, a);
            return true;
        }
        if(a[0].equalsIgnoreCase("memory")||a[0].equalsIgnoreCase("память")){
            Sess current=sessions.get(p.getUniqueId());
            p.sendMessage(P+"§7Попадания/попытки: §f"+(current==null?"начните бой с ботом":current.memory.report()));
            return true;
        }
        if (a[0].equalsIgnoreCase("kit") || a[0].equalsIgnoreCase("layout") || a[0].equalsIgnoreCase("раскладка")) {
            Kit k = a.length > 1 ? Kit.of(a[1]) : null;
            openEditor(p, k == null ? Kit.CLASSIC : k);
            return true;
        }
        // бесконечный бот: слабый, после каждой вашей победы сильнее, потолка нет; топ тех, кто дошёл дальше всех
        if (a[0].equalsIgnoreCase("endless") || a[0].equalsIgnoreCase("бесконечный") || a[0].equalsIgnoreCase("inf")) {
            Kit ek = a.length > 1 ? Kit.of(a[1]) : Kit.CLASSIC;
            if (ek == null) ek = Kit.CLASSIC;
            // тестеры могут стартовать с любого уровня (проверка сильных ботов): /bot endless <кит> <номер бота>
            double start = 0.5;
            if (a.length > 2 && staff(p)) {
                try {
                    start = Math.max(1, Math.min(400, Integer.parseInt(a[2]))) / 2.0;
                } catch (NumberFormatException ignored) {
                }
            }
            pendingEndless.put(p.getUniqueId(), start);
            join(p, ek, Level.endless(start));
            if (!sessions.containsKey(p.getUniqueId())) pendingEndless.remove(p.getUniqueId());
            return true;
        }
        if (a[0].equalsIgnoreCase("top") || a[0].equalsIgnoreCase("топ")) {
            int[] rank = {0};
            List<String> top = endlessTop(10, p.getUniqueId(), rank);
            if (top.isEmpty()) {
                p.sendMessage(P + "§7в топе бесконечного бота пока никого. Начните: §f/bot endless");
                return true;
            }
            p.sendMessage(P + "§dТоп бесконечного бота §8(сколько ботов подряд побеждено):");
            for (String t : top) p.sendMessage("  " + t);
            p.sendMessage(rank[0] > 0 ? "§7Ваше место: §f#" + rank[0] : "§7Вас в топе нет. Начните: §f/bot endless");
            return true;
        }
        // учебные режимы: бот тренирует один приём (удочка, блоки, паутина, лава, лук, ближний бой)
        if (a[0].equalsIgnoreCase("drill") || a[0].equalsIgnoreCase("тренировка")) {
            String d = a.length > 1 ? a[1].toLowerCase() : "";
            if (!Arrays.asList(DRILLS).contains(d)) {
                p.sendMessage(P + "§7тренировка: §f/bot drill <rod|blocks|web|lava|bow|combo> [тир] [кит]");
                p.sendMessage(P + "§7rod - удочка, blocks - блоки, web - паутина, lava - лава и вода, bow - лук, combo - только ближний бой.");
                return true;
            }
            Kit dk = a.length > 3 ? Kit.of(a[3]) : (d.equals("web") ? Kit.COBWEB : d.equals("lava") || d.equals("blocks") ? Kit.BUILD : Kit.CLASSIC);
            Level dl = a.length > 2 ? Level.of(a[2]) : Level.T3;
            if (dk == null || dl == null) {
                p.sendMessage(P + "§cне понял кит или тир.");
                return true;
            }
            pendingDrill.put(p.getUniqueId(), d);
            join(p, dk, dl);
            return true;
        }
        // для тестеров: проверка баланса тиров (симуляция бота против бота) и сводка по реальным боям
        if (a[0].equalsIgnoreCase("sim") || a[0].equalsIgnoreCase("stats")) {
            if (!staff(p)) {
                p.sendMessage("§cТолько для тестеров и администрации.");
                return true;
            }
            if (a[0].equalsIgnoreCase("sim")) {
                int n = 100;
                try {
                    if (a.length > 3) n = Math.max(10, Math.min(2000, Integer.parseInt(a[3])));
                    else if (a.length == 2) n = Math.max(10, Math.min(2000, Integer.parseInt(a[1])));
                } catch (NumberFormatException ignored) {
                }
                if (a.length > 1 && a[1].equalsIgnoreCase("brain")) {
                    p.sendMessage(P + BotSim.brainReport(Math.max(100, Math.min(2000, n * 5))));
                    return true;
                }
                Level la = a.length > 2 ? Level.of(a[1]) : null, lb = a.length > 2 ? Level.of(a[2]) : null;
                if (la != null && lb != null) {
                    double[] r = BotSim.run(la, lb, n);
                    p.sendMessage(P + la.title + " §7против " + lb.title + "§7: победы первого §f" + Math.round(r[0] * 100) + "%§7, бой в среднем §f"
                            + String.format("%.1f", r[1]) + " §7с (" + n + " боёв).");
                } else {
                    p.sendMessage(P + BotSim.matrix(n));
                }
                return true;
            }
            printStats(p);
            return true;
        }
        Kit kit = Kit.of(a[0]);
        Level lv = null;
        if (kit != null) {
            lv = a.length > 1 ? Level.of(a[1]) : Level.T4;
        } else {
            kit = Kit.CLASSIC;
            lv = Level.of(a[0]);
        }
        if (lv == null) {
            p.sendMessage(P + "§7киты: §bclassic§7, §fcobweb§7, §duhc§7; тиры: §aE§7 (слабый), §fD§7, §dC§7, §cB§7, §4A§7 (сильный).");
            p.sendMessage(P + "§7пример: §f/bot cobweb B§7. Без аргументов - меню, §f/bot kit <кит> §7- раскладка.");
            return true;
        }
        join(p, kit, lv);
        return true;
    }
}
