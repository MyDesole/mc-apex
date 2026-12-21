<script setup>
import {computed} from 'vue'
import {t,locale} from '../i18n.js'
const props=defineProps({mod:Object,settings:Object})
const emit=defineEmits(['save'])
const label=(v)=>v.split('|')[locale()==='en-US'?1:0]||v.split('|')[0]
const controls={
 itemSize:[['itemScale','Предмет и рука|Hand and item',.25,2.5,.05],['swingSpeed','Взмах|Swing speed',.25,2,.25],['itemX','X',-.8,.8,.05],['itemY','Y',-.8,.8,.05],['itemZ','Z',-1.5,1.5,.05]],
 zoom:[['zoomFactor','Приближение|Zoom',2,6]],
 smoothChat:[['chatBackgroundOpacity','Фон|Background',0,100],['chatTextOpacity','Текст|Text',0,100]],
 sprint:[['sprintMode','Спринт|Sprint',['toggle','hold','always']],['sprintDefaultOn','При входе|Start enabled']],
 scoreboard:[['scoreboardNumbers','Числа|Numbers']],
 combo:[['comboTimeout','Пауза · ms|Timeout · ms',1000,6000,250]],
 motionBlur:[['motionBlurStrength','Сила|Strength',1,3]],
 menuAnimations:[['menuAnimationDuration','Время · ms|Duration · ms',80,240,10]],
 packTweaks:[['rodColor','Леска|Fishing line','color'],['rodWidth','Толщина|Width',1,5,.5]],
 hitMarker:[['hitMarkerColor','Цвет|Color','color'],['hitMarkerSize','Размер|Size',2,12],['hitSound','Звук|Sound'],['hitSoundVolume','Громкость|Volume',0,100]],
 hitColor:[['hitColorValue','Цвет|Color','color'],['hitColorOpacity','Плотность|Opacity',5,80],['hitColorPlayersOnly','Только игроки|Players only']],
 fireballTrails:[['fireballTrailColor','Цвет|Color','color'],['fireballTrailLength','Длина|Length',6,40],['fireballTrailWidth','Толщина|Width',1,4,.5],['fireballPrediction','Направление|Prediction']],
 visualNoise:[['fireHeight','Огонь|Fire',0,100],['waterOpacity','Вода|Water',0,100],['particleDensity','Частицы|Particles',10,100],['hideOwnArmor','Скрыть броню|Hide armor']],
 consumables:[['counterBlocks','Блоки|Blocks'],['counterApples','Яблоки|Apples'],['counterPearls','Перлы|Pearls'],['counterPotions','Зелья|Potions']],
 mlgHelper:[['mlgTargetY','Y',0,255],['mlgAutoTarget','Автоцель|Auto target']],
 crosshair:[['crosshair','Форма|Shape',['cross','dot','circle','chevron']],['accent','Акцент|Accent','color'],['crosshairSize','Размер|Size',2,10],['crosshairThickness','Толщина|Width',1,3],['crosshairGap','Зазор|Gap',0,5],['crosshairOpacity','Плотность|Opacity',0,100],['crosshairTargetEnabled','При наведении|On target'],['crosshairTarget','Цель|Target','color']],
 blockOverlay:[['blockOverlayStyle','Эффект|Effect',['outline','pulse','rainbow','scan']],['blockOverlayColor','Цвет|Color','color'],['blockOverlayWidth','Толщина|Width',.5,6,.5],['blockOverlayFill','Заливка|Fill',0,50],['blockOverlayGlow','Свечение|Glow'],['blockOverlaySmooth','Плавность|Smoothing'],['blockOverlayDuration','Время · ms|Duration · ms',80,300,10],['blockOverlaySpeed','Скорость|Speed',.25,3,.25]],
 hitboxes:[['hitboxColor','Цвет|Color','color'],['hitboxWidth','Толщина|Width',.5,6,.5],['hitboxReachColor','В зоне удара|In reach'],['hitboxReachColorValue','Цель|Target','color'],['hitboxPlayers','Игроки|Players'],['hitboxPlayerFilter','Фильтр|Filter',['all','enemies','allies']],['hitboxSelf','Свой|Self'],['hitboxHostiles','Мобы|Mobs'],['hitboxAnimals','Животные|Animals'],['hitboxItems','Предметы|Items'],['hitboxProjectiles','Снаряды|Projectiles'],['hitboxOthers','Прочие|Others']]
}
const hud=[['text','Текст|Text','text'],['font','Шрифт|Font',['minecraft','golos','bold']],['scale','Размер|Scale',.6,2,.05],['opacity','Фон · %|Opacity · %',0,100],['radius','Углы|Radius',0,12],['backgroundColor','Подложка|Background','color'],['textColor','Текст|Text','color'],['accentColor','Акцент|Accent','color'],['borderStyle','Рамка|Border',['none','line','glow','gradient','rainbow','pulse','sweep']],['borderColor','Цвет 1|Color 1','color'],['borderColor2','Цвет 2|Color 2','color'],['borderWidth','Толщина|Width',.5,4,.25],['borderOpacity','Рамка · %|Border · %',0,100],['borderSpeed','Скорость|Speed',.25,3,.25]]
const layout=computed(()=>props.settings.layout[props.mod.id])
const rows=computed(()=>[...(controls[props.mod.id]||[]),...(props.mod.hud?hud:[])])
function value(k){
 return layout.value[k]??props.settings.appearance[k]??({font:'minecraft',radius:3,borderStyle:'none',borderWidth:1,borderOpacity:85,borderSpeed:1,textColor:'#eee9f5',backgroundColor:'#15111d',accentColor:'#a78bfa',borderColor:'#a78bfa',borderColor2:'#ffffff'})[k]
}
function change(row,e){
 const input=e.target,v=input.type==='checkbox'?input.checked:input.type==='range'?+input.value:input.value
 emit('save',hud.includes(row)?{layout:{[props.mod.id]:{...layout.value,[row[0]]:v}}}:{appearance:{[row[0]]:v}})
}
</script>
<template>
<aside class="inspector">
<small>APEX / {{mod.category.toUpperCase()}}</small>
<h2>{{mod.title}}</h2><label>{{t("Включено")}}<input type="checkbox" :checked="settings.hud[mod.id]" @change="emit('save',{hud:{[mod.id]:$event.target.checked}})"></label><p>{{mod.description}}</p>
<label v-for="r in rows" :key="r[0]">{{label(r[1])}}
<select v-if="Array.isArray(r[2])" :value="value(r[0])" @change="change(r,$event)"><option v-for="v in r[2]" :key="v">{{v}}</option></select>
<input v-else-if="r[2]==='text'" type="text" maxlength="240" placeholder="{value}" :value="value(r[0])" @change="change(r,$event)">
<input v-else-if="r[2]==='color'" type="color" :value="value(r[0])" @change="change(r,$event)">
<input v-else-if="r[2]===undefined" type="checkbox" :checked="value(r[0])" @change="change(r,$event)">
<template v-else><output>{{value(r[0])}}</output><input type="range" :min="r[2]" :max="r[3]" :step="r[4]||1" :value="value(r[0])" @input="$event.target.previousElementSibling.textContent=$event.target.value" @change="change(r,$event)"></template>
</label>
<p>{{label('Клавиши назначаются в игровом меню модов.|Set keybinds in the in-game mods menu.')}}</p>
</aside>
</template>
<style scoped>
.inspector{overflow:auto;min-height:0;padding:30px 19px;background:linear-gradient(#1b1725,#111017 290px);border-left:1px solid #ffffff0f;color:#e5e2ef}
small,output{color:#bea1ff;font-size:11px;font-weight:600;letter-spacing:.06em}
h2{font-size:18px;margin:12px 0 6px}
p{font-size:12px;color:#aca5bd;line-height:1.55;margin:10px 0 20px}
label{display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;font-size:12px;gap:8px;padding:12px 0;border-top:1px solid #ffffff0e}
input,select{accent-color:#ae8aff;max-width:100%;margin:0}
input[type=range],input[type=text]{width:100%;padding:0}
input[type=text],select{padding:7px 10px;background:#24202d;border:1px solid #403748;color:#eee9ff;border-radius:6px}
input[type=color]{height:24px;width:42px;padding:0;border:none;background:none}
input[type=checkbox]{width:16px;height:16px}
</style>
