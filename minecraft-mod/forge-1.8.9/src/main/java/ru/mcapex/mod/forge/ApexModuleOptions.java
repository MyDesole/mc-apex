package ru.mcapex.mod.forge;
import net.minecraft.client.gui.*;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import java.io.IOException;
import java.util.*;
import java.util.function.Supplier;

final class ApexModuleOptions extends ApexScreen {
    private final GuiScreen previous;private final ApexHud client;private final ClientPreferences.Module module;
    private net.minecraft.client.settings.KeyBinding editing;private boolean reachEditing;private boolean capturingBind;private String bindNotice="";
    private GuiTextField colorInput;private String colorKey;
    private Row draggingSlider;private int x,y,w,h,scroll;private final List<Row> rows=new ArrayList<Row>();
    private static class Row {String key;double min,max,step;String title;Supplier<String> value;Runnable less,more,action;Row(String title,Supplier<String> value,Runnable less,Runnable more){this.title=title;this.value=value;this.less=less;this.more=more;this.action=less==more?less:null;}}
    ApexModuleOptions(GuiScreen previous,ApexHud client,ClientPreferences.Module module){this.previous=previous;this.client=client;this.module=module;}
    public void initGui(){
        super.initGui();w=Math.min(456,width-16);h=Math.min(364,height-16);x=(width-w)/2;y=(height-h)/2;buttonList.clear();buttonList.add(new ApexButton(0,x+12,y+h-30,76,21,ApexI18n.tr("Назад")));if(module!=null)buttonList.add(new ApexButton(1,x+w-105,y+12,92,21,client.preferences.enabled(module.id)?ApexI18n.tr("Включено"):ApexI18n.tr("Выключено"),client.preferences.enabled(module.id)));if(module==null||module.hud)buttonList.add(new ApexButton(2,x+w-173,y+h-30,160,21,module==null?ApexI18n.tr("Сбросить расположение"):ApexI18n.tr("Сбросить позицию")));
        rows.clear();ClientPreferences p=client.preferences;
        colorKey=module!=null&&module.id.equals("hitMarker")?"hitMarkerColor":module!=null&&module.id.equals("hitColor")?"hitColorValue":module!=null&&module.id.equals("packTweaks")?"rodColor":module!=null&&module.id.equals("fireballTrails")?"fireballTrailColor":module!=null&&module.id.equals("hitboxes")?(reachEditing?"hitboxReachColorValue":"hitboxColor"):module!=null&&module.id.equals("blockOverlay")?"blockOverlayColor":null;colorInput=null;if(colorKey!=null){Keyboard.enableRepeatEvents(true);colorInput=new GuiTextField(501,fontRendererObj,x+117,y+h-30,Math.min(102,w-254),20);colorInput.setMaxStringLength(7);colorInput.setText(p.string(colorKey));}
        if(module!=null&&module.id.equals("hitboxes"))buttonList.add(new ApexButton(206,x+w-110,y+h-30,97,21,reachEditing?ApexI18n.tr("Цвет цели"):ApexI18n.tr("Основной цвет")));
        if(module!=null&&module.id.equals("combo"))numeric(ApexI18n.tr("Пауза сброса комбо"),"comboTimeout",250,ApexI18n.tr(" мс"));
        if(module!=null&&module.id.equals("hitMarker")){numeric(ApexI18n.tr("Размер маркера"),"hitMarkerSize",1," px");flag(ApexI18n.tr("Звук попадания"),"hitSound");numeric(ApexI18n.tr("Громкость"),"hitSoundVolume",5,"%");}
        if(module!=null&&module.id.equals("hitColor")){numeric(ApexI18n.tr("Непрозрачность"),"hitColorOpacity",5,"%");flag(ApexI18n.tr("Только игроки"),"hitColorPlayersOnly");}
        if(module!=null&&module.id.equals("consumables")){flag(ApexI18n.tr("Блоки"),"counterBlocks");flag(ApexI18n.tr("Перлы"),"counterPearls");flag(ApexI18n.tr("Яблоки"),"counterApples");flag(ApexI18n.tr("Зелья"),"counterPotions");}
        if(module!=null&&module.id.equals("autoClips")){Runnable open=()->{com.google.gson.JsonObject input=new com.google.gson.JsonObject(),args=new com.google.gson.JsonObject();args.addProperty("tab","clips");input.addProperty("action","openLibrary");input.add("args",args);ApexClientFeatures.instance.request("clientTool",input,(data,error)->{if(error!=null)ApexClientFeatures.say(error);});};rows.add(new Row(ApexI18n.tr("Буфер записи и клипы"),()->ApexI18n.tr("Открыть"),open,open));}
        if(module!=null&&module.id.equals("bridgeCoach")){Runnable history=()->mc.displayGuiScreen(new ApexBridgeCoachScreen(this));rows.add(new Row(ApexI18n.tr("История попыток"),()->ApexI18n.tr("Открыть"),history,history));}
        if(module!=null&&module.id.equals("music")){Runnable open=()->mc.displayGuiScreen(new ApexMusicScreen(this));rows.add(new Row(ApexI18n.tr("Музыкальный плеер"),()->ApexI18n.tr("Открыть"),open,open));}
        if(module!=null&&module.id.equals("blockOverlay")){String[] styles={"outline","pulse","rainbow","scan"},names={ApexI18n.tr("Обычная"),ApexI18n.tr("Пульсация"),ApexI18n.tr("Радуга"),ApexI18n.tr("Сканирование")};rows.add(new Row(ApexI18n.tr("Стиль обводки"),()->names[Arrays.asList(styles).indexOf(p.string("blockOverlayStyle"))],()->cycle("blockOverlayStyle",styles,-1),()->cycle("blockOverlayStyle",styles,1)));numeric(ApexI18n.tr("Толщина обводки"),"blockOverlayWidth",.5," px");numeric(ApexI18n.tr("Заливка блока"),"blockOverlayFill",2,"%");numeric(ApexI18n.tr("Скорость анимации"),"blockOverlaySpeed",.25,"×");flag(ApexI18n.tr("Плавное перемещение"),"blockOverlaySmooth");numeric(ApexI18n.tr("Время перехода"),"blockOverlayDuration",20,ApexI18n.tr(" мс"));flag(ApexI18n.tr("Свечение"),"blockOverlayGlow");}
        if(module!=null&&module.id.equals("smoothChat")){buttonList.add(new ApexButton(207,x+w-173,y+h-30,160,21,ApexI18n.tr("Рамка HUD")));numeric(ApexI18n.tr("Непрозрачность фона"),"chatBackgroundOpacity",1,"%");numeric(ApexI18n.tr("Непрозрачность текста"),"chatTextOpacity",1,"%");}

        if(module!=null&&module.id.equals("sprint")){String[] modes={"toggle","hold","always"},labels={ApexI18n.tr("Переключать"),ApexI18n.tr("Удерживать"),ApexI18n.tr("Всегда")};rows.add(new Row(ApexI18n.tr("Режим спринта"),()->labels[Arrays.asList(modes).indexOf(p.string("sprintMode"))],()->cycle("sprintMode",modes,-1),()->cycle("sprintMode",modes,1)));rows.add(new Row(ApexI18n.tr("Включён при входе"),()->p.flag("sprintDefaultOn")?ApexI18n.tr("Да"):ApexI18n.tr("Нет"),()->p.toggleFlag("sprintDefaultOn"),()->p.toggleFlag("sprintDefaultOn")));}
        if(module!=null&&module.hud){Runnable customize=()->mc.displayGuiScreen(new ApexHudAppearance(this,client,module));rows.add(new Row(ApexI18n.tr("Цвета, шрифт и текст"),()->ApexI18n.tr("Настроить"),customize,customize));}
        if(module!=null&&module.hud){Runnable border=()->mc.displayGuiScreen(new ApexHudBorderScreen(this,client,module));rows.add(new Row(ApexI18n.tr("Рамка HUD"),()->ApexI18n.tr("Выбрать"),border,border));}
        if(module==null){Runnable language=()->{p.option("language",p.string("language").equals("ru")?"en":"ru");initGui();};rows.add(new Row(ApexI18n.tr("Язык интерфейса"),()->p.string("language").equals("en")?"English":ApexI18n.tr("Русский"),language,language));numeric(ApexI18n.tr("Плотность стекла"),"menuOpacity",5,"%");rows.add(new Row(ApexI18n.tr("Стекло / размытие"),()->p.flag("glass")?ApexI18n.tr("Вкл"):ApexI18n.tr("Выкл"),()->p.toggleFlag("glass"),()->p.toggleFlag("glass")));}
        if(module==null||module.hud){if(module!=null)rows.add(new Row(ApexI18n.tr("Размер элемента"),()->String.format(Locale.ROOT,"%.1f×",p.position(module.id).get("scale").getAsDouble()),()->p.scale(module.id,-.1),()->p.scale(module.id,.1)));else numeric(ApexI18n.tr("Масштаб всего HUD"),"hudScale",.1,"×");if(module==null)numeric(ApexI18n.tr("Непрозрачность фона"),"opacity",5,"%");else rows.add(new Row(ApexI18n.tr("Фон элемента"),()->(p.position(module.id).has("opacity")?"":ApexI18n.tr("Общий · "))+(int)p.opacity(module.id)+"%",()->p.opacity(module.id,p.opacity(module.id)-5),()->p.opacity(module.id,p.opacity(module.id)+5)));rows.add(new Row(ApexI18n.tr("Тень текста"),()->p.flag("shadow")?ApexI18n.tr("Вкл"):ApexI18n.tr("Выкл"),()->p.toggleFlag("shadow"),()->p.toggleFlag("shadow")));}
        if(module!=null&&module.hud)rows.add(new Row(ApexI18n.tr("Скругление углов"),()->(int)p.radius(module.id)+" px",()->p.radius(module.id,p.radius(module.id)-1),()->p.radius(module.id,p.radius(module.id)+1)));
        if(module!=null&&module.hud){Runnable inherit=()->{if(p.position(module.id).has("opacity"))p.inheritOpacity(module.id);else p.opacity(module.id,p.opacity(module.id));};rows.add(new Row(ApexI18n.tr("Использовать общий фон"),()->p.position(module.id).has("opacity")?ApexI18n.tr("Нет"):ApexI18n.tr("Да"),inherit,inherit));}
        if(module==null||module.id.equals("crosshair")){String[] colors={"#a78bfa","#ffffff","#7dd3fc","#86efac","#f9a8d4","#facc15"};rows.add(new Row(ApexI18n.tr("Цвет HUD / прицела"),()->p.string("accent").toUpperCase(Locale.ROOT),()->cycle("accent",colors,-1),()->cycle("accent",colors,1)));}
        if(module!=null&&module.id.equals("crosshair")){String[] shapes={"cross","dot","circle","chevron"};String[] labels={ApexI18n.tr("Крест"),ApexI18n.tr("Точка"),ApexI18n.tr("Кольцо"),ApexI18n.tr("Уголок")};rows.add(new Row(ApexI18n.tr("Форма"),()->labels[Math.max(0,Arrays.asList(shapes).indexOf(p.string("crosshair")))],()->cycle("crosshair",shapes,-1),()->cycle("crosshair",shapes,1)));numeric(ApexI18n.tr("Размер прицела"),"crosshairSize",1,"");numeric(ApexI18n.tr("Зазор"),"crosshairGap",1,"");numeric(ApexI18n.tr("Толщина"),"crosshairThickness",1,"");numeric(ApexI18n.tr("Непрозрачность"),"crosshairOpacity",5,"%");rows.add(new Row(ApexI18n.tr("Цвет при наведении"),()->p.flag("crosshairTargetEnabled")?ApexI18n.tr("Вкл"):ApexI18n.tr("Выкл"),()->p.toggleFlag("crosshairTargetEnabled"),()->p.toggleFlag("crosshairTargetEnabled")));String[] targetColors={"#ff8c9f","#86efac","#ffffff","#a78bfa","#facc15"};rows.add(new Row(ApexI18n.tr("Цвет цели"),()->p.string("crosshairTarget"),()->cycle("crosshairTarget",targetColors,-1),()->cycle("crosshairTarget",targetColors,1)));}
        if(module!=null&&module.id.equals("visualNoise")){numeric(ApexI18n.tr("Высота огня"),"fireHeight",10,"%");numeric(ApexI18n.tr("Видимость воды"),"waterOpacity",10,"%");numeric(ApexI18n.tr("Количество частиц"),"particleDensity",10,"%");rows.add(new Row(ApexI18n.tr("Скрывать свою броню"),()->p.flag("hideOwnArmor")?ApexI18n.tr("Да"):ApexI18n.tr("Нет"),()->p.toggleFlag("hideOwnArmor"),()->p.toggleFlag("hideOwnArmor")));}
        if(module!=null&&module.id.equals("menuAnimations"))numeric(ApexI18n.tr("Длительность появления"),"menuAnimationDuration",20,ApexI18n.tr(" мс"));
        if(module!=null&&module.id.equals("motionBlur"))numeric(ApexI18n.tr("Сила размытия"),"motionBlurStrength",1," / 3");
        if(module!=null&&module.id.equals("itemSize")){buttonList.add(new ApexButton(203,x+w-157,y+h-30,144,21,ApexI18n.tr("Сбросить предмет")));numeric(ApexI18n.tr("Предмет и рука"),"itemScale",.05,"×");numeric(ApexI18n.tr("Смещение X"),"itemX",.05,"");numeric(ApexI18n.tr("Смещение Y"),"itemY",.05,"");numeric(ApexI18n.tr("Смещение Z"),"itemZ",.05,"");numeric(ApexI18n.tr("Скорость взмаха"),"swingSpeed",.25,"×");}
        if(module!=null&&module.id.equals("packTweaks")){String[] colors={"#a78bfa","#ffffff","#141414","#86efac","#f9a8d4","#facc15","#7dd3fc"};rows.add(new Row(ApexI18n.tr("Цвет лески"),()->p.string("rodColor"),()->cycle("rodColor",colors,-1),()->cycle("rodColor",colors,1)));numeric(ApexI18n.tr("Толщина лески"),"rodWidth",.5," px");}
        if(module!=null&&module.id.equals("fireballTrails")){String[] colors={"#a78bfa","#ffffff","#f9a8d4","#facc15","#7dd3fc","#86efac"};rows.add(new Row(ApexI18n.tr("Цвет следа"),()->p.string("fireballTrailColor"),()->cycle("fireballTrailColor",colors,-1),()->cycle("fireballTrailColor",colors,1)));numeric(ApexI18n.tr("Длина следа"),"fireballTrailLength",2,ApexI18n.tr(" тиков"));numeric(ApexI18n.tr("Толщина следа"),"fireballTrailWidth",.5," px");rows.add(new Row(ApexI18n.tr("Направление впереди"),()->p.flag("fireballPrediction")?ApexI18n.tr("Показать"):ApexI18n.tr("Скрыть"),()->p.toggleFlag("fireballPrediction"),()->p.toggleFlag("fireballPrediction")));}
        if(module!=null&&module.id.equals("hitboxes")){
            flag(ApexI18n.tr("Игроки"),"hitboxPlayers");String[] filters={"all","enemies","allies"},labels={ApexI18n.tr("Все"),ApexI18n.tr("Противники"),ApexI18n.tr("Союзники")};rows.add(new Row(ApexI18n.tr("Какие игроки"),()->labels[Arrays.asList(filters).indexOf(p.string("hitboxPlayerFilter"))],()->cycle("hitboxPlayerFilter",filters,-1),()->cycle("hitboxPlayerFilter",filters,1)));
            flag(ApexI18n.tr("Мобы / монстры"),"hitboxHostiles");flag(ApexI18n.tr("Животные"),"hitboxAnimals");flag(ApexI18n.tr("Лежащие предметы"),"hitboxItems");flag(ApexI18n.tr("Стрелы и снаряды"),"hitboxProjectiles");flag(ApexI18n.tr("Другие сущности"),"hitboxOthers");flag(ApexI18n.tr("Свой (от третьего лица)"),"hitboxSelf");flag(ApexI18n.tr("Красный в зоне удара"),"hitboxReachColor");numeric(ApexI18n.tr("Толщина рамки"),"hitboxWidth",.5," px");
            String[] colors={"#ffffff","#a78bfa","#7dd3fc","#86efac","#f9a8d4"};rows.add(new Row(ApexI18n.tr("Цвет рамки"),()->p.string("hitboxColor"),()->cycle("hitboxColor",colors,-1),()->cycle("hitboxColor",colors,1)));
        }
        if(module!=null&&module.id.equals("mlgHelper")){numeric(ApexI18n.tr("Y места приземления"),"mlgTargetY",1,"");rows.add(new Row(ApexI18n.tr("Брать цель по прицелу"),()->p.flag("mlgAutoTarget")?ApexI18n.tr("Да"):ApexI18n.tr("Нет"),()->p.toggleFlag("mlgAutoTarget"),()->p.toggleFlag("mlgAutoTarget")));}
        if(module!=null&&module.id.equals("zoom"))numeric(ApexI18n.tr("Приближение"),"zoomFactor",1,"×");
        if(module!=null&&module.id.equals("scoreboard"))rows.add(new Row(ApexI18n.tr("Служебные числа"),()->p.flag("scoreboardNumbers")?ApexI18n.tr("Показать"):ApexI18n.tr("Скрыть"),()->p.toggleFlag("scoreboardNumbers"),()->p.toggleFlag("scoreboardNumbers")));
        if(module==null)shortcut("Меню модов",client.menu);
        else {
            if(module.id.equals("zoom"))shortcut("Приближение",client.zoom);
            if(module.id.equals("freelook"))shortcut("Свободный обзор",ApexFreelook.binding());
            if(module.id.equals("sprint"))shortcut("Спринт",ApexSprint.binding());
            if(module.id.equals("autoClips")&&ApexClientFeatures.instance!=null)shortcut("Сохранить клип",ApexClientFeatures.instance.saveClip);
            shortcut("Вкл / выкл модуля",client.shortcut(module.id));
        }
    }
    private void shortcut(String title,net.minecraft.client.settings.KeyBinding key){
        Runnable capture=()->{editing=key;capturingBind=true;bindNotice=ApexI18n.tr("Esc — отмена · Delete — убрать бинд");};
        rows.add(new Row(ApexI18n.tr(title),()->capturingBind&&editing==key?ApexI18n.tr("Нажмите…"):bindName(key),capture,capture));
    }
    private String bindName(net.minecraft.client.settings.KeyBinding key){int code=key.getKeyCode();return code==0?ApexI18n.tr("Не назначена"):code<0?ApexI18n.tr("Мышь ")+(code+101):org.lwjgl.input.Keyboard.getKeyName(code);}
    private void bind(int code){
        capturingBind=false;
        if(code!=0)for(net.minecraft.client.settings.KeyBinding other:mc.gameSettings.keyBindings){
            if(other!=editing&&other.getKeyCode()==code){
                bindNotice=ApexI18n.tr("Эту клавишу использует: ")+net.minecraft.client.resources.I18n.format(other.getKeyDescription());
                return;
            }
        }
        if(editing==client.menu&&code==0){bindNotice=ApexI18n.tr("Выберите клавишу меню");return;}
        editing.setKeyCode(code);
        net.minecraft.client.settings.KeyBinding.resetKeyBindingArrayAndHash();
        mc.gameSettings.saveOptions();
        bindNotice=ApexI18n.tr("Сохранено");
    }
    private void flag(String title,String key){ClientPreferences p=client.preferences;rows.add(new Row(title,()->p.flag(key)?ApexI18n.tr("Показать"):ApexI18n.tr("Скрыть"),()->p.toggleFlag(key),()->p.toggleFlag(key)));}
    private void numeric(String title,String key,double step,String suffix){
        Row row=new Row(title,()->{double n=client.preferences.option(key);return(step<1?String.format(Locale.ROOT,step<.1||key.equals("swingSpeed")?"%.2f":"%.1f",n):String.valueOf((int)n))+suffix;},()->client.preferences.option(key,client.preferences.option(key)-step),()->client.preferences.option(key,client.preferences.option(key)+step));
        row.key=key;row.step=step;row.min=0;row.max=100;
        if(key.equals("comboTimeout")){row.min=1000;row.max=6000;}else if(key.equals("hitMarkerSize")){row.min=2;row.max=12;}else if(key.equals("hitColorOpacity")){row.min=5;row.max=80;}else if(key.equals("blockOverlayDuration")){row.min=80;row.max=300;}else if(key.equals("blockOverlaySpeed")){row.min=.25;row.max=3;}else if(key.equals("blockOverlayFill")){row.max=50;}else if(key.equals("hudScale")){row.min=.6;row.max=1.8;}else if(key.equals("menuOpacity")){row.min=20;row.max=90;}else if(key.equals("opacity"))row.max=90;
        else if(key.equals("menuAnimationDuration")){row.min=80;row.max=240;}else if(key.equals("motionBlurStrength")){row.min=1;row.max=3;}
        else if(key.equals("itemScale")){row.min=.25;row.max=2.5;}else if(key.equals("swingSpeed")){row.min=.25;row.max=2;}
        else if(key.equals("itemX")||key.equals("itemY")){row.min=-.8;row.max=.8;}else if(key.equals("itemZ")){row.min=-1.5;row.max=1.5;}
        else if(key.equals("hitboxWidth")||key.equals("blockOverlayWidth")){row.min=.5;row.max=6;}else if(key.equals("rodWidth")){row.min=1;row.max=5;}else if(key.equals("fireballTrailWidth")){row.min=1;row.max=4;}else if(key.equals("fireballTrailLength")){row.min=6;row.max=40;}
        else if(key.equals("crosshairSize")){row.min=2;row.max=10;}else if(key.equals("crosshairGap"))row.max=5;else if(key.equals("crosshairThickness")){row.min=1;row.max=3;}else if(key.equals("zoomFactor")){row.min=2;row.max=6;}else if(key.equals("mlgTargetY"))row.max=255;else if(key.equals("particleDensity"))row.min=10;
        rows.add(row);
    }
    private void slider(Row row,int mouseX){double fraction=Math.max(0,Math.min(1,(mouseX-(x+w-164d))/140));double value=row.min+fraction*(row.max-row.min);value=row.min+Math.round((value-row.min)/row.step)*row.step;client.preferences.option(row.key,value);}

    private void cycle(String key,String[] values,int delta){int index=Arrays.asList(values).indexOf(client.preferences.string(key));client.preferences.option(key,values[(index+delta+values.length)%values.length]);}
    private int maxScroll(){return Math.max(0,rows.size()*36-(h-113));}
    protected void actionPerformed(GuiButton b)throws IOException{if(b.id==207){mc.displayGuiScreen(new ApexHudBorderScreen(this,client,module));return;}if(b.id==206){reachEditing=!reachEditing;initGui();return;}if(b.id==204){capturingBind=true;bindNotice=ApexI18n.tr("Esc — отмена · Delete — убрать бинд");initGui();return;}if(b.id==205){bind(module!=null&&module.id.equals("sprint")?Keyboard.KEY_LCONTROL:Keyboard.KEY_LMENU);return;}if(b.id==203){for(String key:new String[]{"itemX","itemY","itemZ"})client.preferences.option(key,0);client.preferences.option("itemScale",1);client.preferences.option("swingSpeed",1);}if(b.id==0)mc.displayGuiScreen(previous);if(b.id==1&&module!=null){client.preferences.toggle(module.id);initGui();}if(b.id==2){if(module==null)client.preferences.resetLayout();else client.preferences.resetPosition(module);}}
    public void drawScreen(int mx,int my,float partial){
        backdrop();ApexTheme.panel(x,y,w,h);ApexTheme.icon(module==null?"settings":module.icon,x+14,y+16,20,0xCBA7E9);ApexTheme.BOLD.draw(ApexTheme.BOLD.trim(module==null?ApexI18n.tr("Оформление HUD"):module.title,w-155),x+44,y+19,0xEBDEFA);ApexTheme.TEXT.draw(ApexTheme.TEXT.trim(!bindNotice.isEmpty()?bindNotice:module==null?ApexI18n.tr("Общие настройки игрового интерфейса"):module.description,w-30),x+14,y+49,0xA08AAD);ApexTheme.rect(x+12,y+68,w-24,1,0xFF37263E);
        int top=y+77,viewport=h-113;scroll=Math.min(scroll,maxScroll());ApexTheme.clip(x+12,top,w-24,viewport);
        for(int i=0;i<rows.size();i++){Row row=rows.get(i);int ry=top+i*36-scroll;
            boolean hover=ApexTheme.inside(mx,my,x+12,ry,w-24,32);
            ApexTheme.round(x+12,ry,w-24,31,5,hover?0x423F335F:0x282E293A);
            ApexTheme.TEXT.draw(ApexTheme.TEXT.trim(row.title,w-200),x+21,ry+10,0xCDBFD7);
            if(row.key!=null){if(draggingSlider==row)slider(row,mx);float fraction=(float)Math.max(0,Math.min(1,(client.preferences.option(row.key)-row.min)/(row.max-row.min)));ApexTheme.TEXT.draw(row.value.get(),x+w-24-ApexTheme.TEXT.width(row.value.get()),ry+2,0xD5C2EB);ApexTheme.round(x+w-164,ry+23,140,2,1,0x664A4356);ApexTheme.round(x+w-164,ry+23,140*fraction,2,1,0xFFAE91FF);ApexTheme.round(x+w-167+140*fraction,ry+20,6,8,2,0xFFE6DCF0);}
            else if(row.action!=null){ApexTheme.round(x+w-171,ry+1,158,24,3,hover?0xA5654FA0:0x60423860);ApexTheme.TEXT.centered(row.value.get(),x+w-92,ry+8,0xE2D6ED);}
            else{ApexTheme.round(x+w-171,ry+1,23,23,3,0x55382F42);ApexTheme.TEXT.centered("-",x+w-159,ry+7,0xC9ABDF);ApexTheme.TEXT.centered(row.value.get(),x+w-91,ry+8,0xE2D6ED);ApexTheme.round(x+w-36,ry+1,23,23,3,0x55382F42);ApexTheme.TEXT.centered("+",x+w-24,ry+7,0xC9ABDF);}
            
        }

        if(rows.isEmpty()&&(module==null||!module.id.equals("smoothChat")&&!module.id.equals("freelook"))){ApexTheme.TEXT.draw(module!=null&&module.id.equals("timestamps")?ApexI18n.tr("Время добавляется к новым сообщениям."):ApexI18n.tr("Настройка применяется сразу после переключения."),x+17,top+15,0xA28BB2);}
        ApexTheme.unclip();
        if(maxScroll()>0){
            float thumb=Math.max(16,viewport*(float)viewport/(viewport+maxScroll()));
            ApexTheme.round(x+w-8,top+(viewport-thumb)*scroll/maxScroll(),3,thumb,1,0xBBAC91E3);
        }
        if(colorInput!=null){ApexTheme.TEXT.draw("HEX",x+94,y+h-23,0xB9A6CF);colorInput.drawTextBox();ApexTheme.round(x+Math.min(225,w-137),y+h-28,16,16,3,0xFF000000|Integer.parseInt(client.preferences.string(colorKey).substring(1),16));}super.drawScreen(mx,my,partial);
    }
    protected void mouseClicked(int mx,int my,int button)throws IOException{if(capturingBind){bind(button-100);return;}super.mouseClicked(mx,my,button);if(colorInput!=null)colorInput.mouseClicked(mx,my,button);if(button!=0||my<y+77||my>=y+h-36)return;int index=(my-(y+77)+scroll)/36;if(index<0||index>=rows.size())return;if(rows.get(index).action!=null&&mx>=x+12&&mx<x+w-13){rows.get(index).action.run();return;}if(rows.get(index).key!=null&&mx>=x+w-176){draggingSlider=rows.get(index);slider(draggingSlider,mx);return;}int ry=y+77+index*36-scroll;if(ApexTheme.inside(mx,my,x+w-171,ry+1,23,23))rows.get(index).less.run();else if(ApexTheme.inside(mx,my,x+w-142,ry+1,129,23))rows.get(index).more.run();}
    protected void mouseReleased(int mx,int my,int button){draggingSlider=null;super.mouseReleased(mx,my,button);}
    public void handleMouseInput()throws IOException{super.handleMouseInput();int wheel=Mouse.getEventDWheel();if(wheel!=0)scroll=Math.max(0,Math.min(maxScroll(),scroll+(wheel>0?-30:30)));}
    protected void keyTyped(char c,int key)throws IOException{if(capturingBind){if(key==Keyboard.KEY_ESCAPE){capturingBind=false;bindNotice=ApexI18n.tr("Назначение отменено");initGui();}else bind(key==Keyboard.KEY_DELETE||key==Keyboard.KEY_BACK?0:key);return;}if(key==Keyboard.KEY_ESCAPE){mc.displayGuiScreen(previous);return;}if(colorInput!=null&&colorInput.textboxKeyTyped(c,key)){String text=colorInput.getText();boolean valid=text.matches("#[a-fA-F0-9]{6}");colorInput.setTextColor(valid?0xEEE9F5:0xDF9AAA);if(valid)client.preferences.option(colorKey,text);}}
    public void onGuiClosed(){if(colorInput!=null)Keyboard.enableRepeatEvents(false);client.preferences.flush();super.onGuiClosed();}
}
