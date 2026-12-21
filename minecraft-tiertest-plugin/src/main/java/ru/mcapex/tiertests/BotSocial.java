package ru.mcapex.tiertests;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.File;
import java.io.IOException;
import java.util.*;

/** Private, labelled NPC dialogue. Independent of combat RNG and real player chat delivery. */
final class BotSocial {
    enum Event { HELLO, WIN, LOSE, BANTER, GG, EZ, LAG, BOT, BYE }
    static final class Identity {
        final String name, skinUuid;
        Identity(String name, String skinUuid) { this.name=name;this.skinUuid=skinUuid; }
    }
    static final class State {
        final Random random=new Random();
        final ArrayDeque<String> recent=new ArrayDeque<String>();
        long lastSent, nextBanter=System.currentTimeMillis()+25000;
        boolean pending;
    }
    private final JavaPlugin plugin;
    private final List<Identity> identities=new ArrayList<Identity>();
    private final Set<UUID> muted=new HashSet<UUID>();
    private final EnumMap<Event,List<String>> phrases=new EnumMap<Event,List<String>>(Event.class);
    private final File preferences;
    BotSocial(JavaPlugin plugin) {
        this.plugin=plugin;preferences=new File(plugin.getDataFolder(),"bot-chat.yml");
        YamlConfiguration cfg=YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(),"bot-personas.yml"));
        Set<String> seen=new HashSet<String>();
        for(Map<?,?> entry:cfg.getMapList("identities")) {
            String name=String.valueOf(entry.get("name")),skin=String.valueOf(entry.get("skin-uuid"));
            if(!name.matches("[A-Za-z0-9_]{3,16}")||!seen.add(name.toLowerCase(Locale.ROOT)))continue;
            try{UUID.fromString(skin);identities.add(new Identity(name,skin));}catch(IllegalArgumentException ignored){}
        }
        for(String id:YamlConfiguration.loadConfiguration(preferences).getStringList("muted")) {
            try{muted.add(UUID.fromString(id));}catch(IllegalArgumentException ignored){}
        }
        defaults();
        for(Event event:Event.values()) {
            List<String> custom=cfg.getStringList("phrases."+event.name().toLowerCase(Locale.ROOT));
            if(!custom.isEmpty()) {
                List<String> safe=new ArrayList<String>();
                for(String s:custom){s=ChatColor.stripColor(s).replaceAll("[\\p{Cntrl}]","").trim();if(!s.isEmpty()&&s.length()<=120)safe.add(s);}
                if(!safe.isEmpty())phrases.put(event,safe);
            }
        }
        plugin.getLogger().info("BotSocial: "+identities.size()+" игровых образов со скинами; приватный NPC-чат включён");
    }
    Identity pick(Player viewer) {
        Set<String> online=new HashSet<String>();
        for(Player player:Bukkit.getOnlinePlayers())online.add(player.getName().toLowerCase(Locale.ROOT));
        List<Identity> available=new ArrayList<Identity>();
        for(Identity id:identities)if(!online.contains(id.name.toLowerCase(Locale.ROOT)))available.add(id);
        if(!available.isEmpty())return available.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(available.size()));
        return new Identity("ArenaBuddy",viewer.getUniqueId().toString());
    }
    boolean enabled(UUID viewer){return !muted.contains(viewer);}
    void enabled(UUID viewer,boolean value) {
        if(value)muted.remove(viewer);else muted.add(viewer);
        YamlConfiguration out=new YamlConfiguration();List<String> ids=new ArrayList<String>();for(UUID id:muted)ids.add(id.toString());out.set("muted",ids);
        try{out.save(preferences);}catch(IOException e){plugin.getLogger().warning("BotSocial: не удалось сохранить настройку чата: "+e.getClass().getSimpleName());}
    }
    String phrase(State state,Event event) {
        List<String> pool=phrases.get(event),available=new ArrayList<String>();
        for(String s:pool)if(!state.recent.contains(s))available.add(s);
        if(available.isEmpty())available.addAll(pool);
        String chosen=available.get(state.random.nextInt(available.size()));
        state.recent.addLast(chosen);while(state.recent.size()>8)state.recent.removeFirst();return chosen;
    }
    static Event reply(String text) {
        String s=text.toLowerCase(Locale.ROOT).replace('ё','е').replaceAll("[!?.]+"," ").trim();
        if(s.matches(".*(?:^|\\s)(gg|гг|wp|ггвп)(?:\\s|$).*"))return Event.GG;
        if(s.matches(".*(?:^|\\s)(ez|изи|легко)(?:\\s|$).*"))return Event.EZ;
        if(s.contains("лаг")||s.contains("пинг")||s.contains("фриз"))return Event.LAG;
        if(s.contains("бот")||s.contains("чит")||s.matches(".*(?:^|\\s)bot(?:\\s|$).*"))return Event.BOT;
        if(s.contains("пока")||s.contains("ухожу"))return Event.BYE;
        if(s.matches(".*(?:^|\\s)(ку|привет|прив|hi|hello)(?:\\s|$).*"))return Event.HELLO;
        return null;
    }
    static String format(String nickname,String phrase) {return "§8[§dБОТ§8] §f"+nickname+" §8» §f"+phrase;}
    private void add(Event e,String... lines){phrases.put(e,Arrays.asList(lines));}
    private void defaults() {
        add(Event.HELLO,"ку, погнали","привет, разминайся","ну что, проверим дистанцию?","готов? я уже размялся","удачного боя, но не слишком удачного","давай без разминки на полчаса","ну всё, мышку на стол и поехали","погнали, покажешь свой лучший заход?","сначала дружим, потом дерёмся","ку, сегодня без оправданий?");
        add(Event.WIN,"это был прогрев?","ну сейчас-то попадёшь?","ты меня или воздух проверяешь?","план «подставиться» выполнен","давай ещё, только без экскурсии по арене","кнопка вперёд ещё работает?","не пиши пока про пинг, ещё раунд есть","так, этот размен мне понравился","мышку не сломай, она не виновата","этот раунд в папку «разминка»?","погоди, это был главный заход?","дистанция передаёт привет","главное — уверенно промахиваться","ещё один? я начинаю привыкать","ну ладно, следующий даю красиво начать","вот теперь точно можно разогреваться","не делай вид, что так и хотел","сейчас скажешь, что проверял мой урон");
        add(Event.LOSE,"ладно, красиво","это я дистанцию проверял","ну всё, теперь серьёзно","этот момент можешь в ленту","ещё раз так сможешь?","gg, этот раунд твой","отыграюсь, не радуйся раньше времени","я уже придумал оправдание, но промолчу","это не слив, это сбор информации","до этого раунда кнопки были холодные","ладно, попал. дальше что?","запоминай счёт, он ещё поменяется","ну такой размен я бы тоже сохранил","на один красивый раунд договорились","перестань попадать, я тут план строю","поймал меня, признаю","я сейчас официально объявлю лаги","нормально, реванш всё исправит");
        add(Event.BANTER,"ты арену изучаешь или дерёмся?","ну что, следующий заход?","я уже почти придумал тактику","главное не забудь потом написать gg","вот сейчас было близко","с этой дистанцией у нас сложные отношения","не тормози, мы ещё рекорд не поставили","ещё чуть-чуть — и это будет красиво","пока что самый сложный соперник — таймер","сначала попадаем, потом празднуем","этот обход был ради вида на арену?","тактику держишь в секрете даже от себя?","ладно, этот заход я понял","давай без паузы на совещание","ещё раунд — и точно разомнёмся","жду тот самый легендарный заход");
        add(Event.GG,"gg, ещё раунд?","gg wp","вот это уже было близко","хороший бой","gg, нормальные размены","wp, этот момент запомнил","в следующий раз без разминки","gg, держи мышку целой");
        add(Event.EZ,"зафиксировал. теперь повтори","один раунд — уже автобиография?","ты главное после следующего не закрывай","это сообщение сохраню для реванша","ну всё, ставка на следующий раунд","сначала счёт, потом громкие заявления","как уверенно. проверим ещё раз?","ну вот и мотивация появилась");
        add(Event.LAG,"пинг пусть отдыхает, ещё раунд есть","ладно, следующий считаем без оправданий","проверим на следующем размене","у пинга сегодня тяжёлая смена","так и запишем: виноват интернет","ну давай ещё один, для чистоты эксперимента");
        add(Event.BOT,"я тренировочный бот, но этот размен ты сам выбрал","бот — не повод отдавать дистанцию","да, бот. теперь попробуй меня переиграть","у меня тренировка, у тебя — шанс на реванш","всё честно: ты против тренировочного бота","тут без интриг, я бот. погнали ещё?");
        add(Event.BYE,"gg, увидимся на следующей тренировке","пока, реванш остаётся за тобой","удачи, заходи ещё","мышке тоже нужен отдых","gg, на сегодня размялся");
    }
}
