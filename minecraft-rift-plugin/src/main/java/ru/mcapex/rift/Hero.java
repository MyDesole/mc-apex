package ru.mcapex.rift;
import org.bukkit.Material;
enum Hero {
    BRUTE("Громила",Material.DIAMOND_AXE,30,13,140,"Удар перед собой · скорость −15%","Рывок с ударом · 7 сек","Ударная волна"),
    SPARK("Искра",Material.BLAZE_ROD,22,24,160,"Три фаербола","Взрывной заряд · 8 сек","Усиленный залп"),
    PHANTOM("Фантом",Material.IRON_SWORD,18,4,120,"Быстрый удар · скорость +20%","Жемчуг телепортации · 6 сек","Невидимость на 5 сек"),
    MEDIC("Хранитель",Material.GHAST_TEAR,24,14,160,"Луч: лечение союзника / урон врагу","Лечебный импульс · 8 сек","Лечебный купол на 6 сек"),
    WIND("Вихрь",Material.FEATHER,20,13,160,"Воздушный клинок","Высокий прыжок · 8 сек","Полёт на 4 сек"),
    BUILDER("Архитектор",Material.IRON_PICKAXE,24,16,160,"Луч-заклёпка","Стена на 5 сек · 8 сек","Башня с лестницей на 12 сек"),
    BOMBER("Подрывник",Material.TNT,22,26,180,"Дальнобойный бросок TNT","Усиленный TNT · 9 сек","Тройной залп TNT"),
    SWORD("Мечник",Material.DIAMOND_SWORD,24,0,120,"Обычный удар мечом","Отталкивающий удар · 6 сек","Круговой удар и ускорение"),
    ARCHER("Лучник",Material.BOW,20,0,140,"ПКМ — натянуть и отпустить лук","ЛКМ: тройной залп · 7 сек","Пробивающая стрела"),
    SUMMONER("Заклинатель",Material.BONE,22,14,240,"Магический снаряд · 2 урона","Стая из 12 мышей на 10 сек · КД 12 сек","Голем на 8 секунд"),
    GUARD("Страж",Material.IRON_SWORD,26,4,160,"Быстрый удар · 3 урона · КД 0,2 сек","Щит спереди на 2 сек · КД 8 сек","Защита союзников от дальних атак · 5 сек"),
    MONOLITH("Монолит",Material.IRON_BLOCK,60,16,180,"Тяжёлый удар · 1,5 урона · скорость −20%","Топот и замедление на 2 сек · КД 9 сек","Сопротивление урону и откидыванию · 6 сек");
    final String title,attack,skill,ultimate;final Material item;final int health,attackCd,skillCd;
    Hero(String title,Material item,int hp,int attackCd,int skillCd,String attack,String skill,String ultimate){
        this.title=title;this.item=item;health=hp;this.attackCd=attackCd;this.skillCd=skillCd;this.attack=attack;this.skill=skill;this.ultimate=ultimate;
    }
}
