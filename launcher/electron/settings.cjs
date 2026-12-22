const {t:__t}=require('./i18n.cjs');
const fs = require('node:fs/promises');
const path = require('node:path');
const { createHash } = require('node:crypto');
const MODULES = require('../resources/client/modules.json');
const DEFAULT_APPEARANCE = { opacity:24, accent:'#a78bfa', shadow:true, hudScale:1, crosshair:'cross', crosshairSize:5, crosshairGap:2, crosshairThickness:1, zoomFactor:3, scoreboardNumbers:false,glass:true,menuOpacity:55,menuAnimationDuration:140,motionBlurStrength:1,chatBackgroundOpacity:18,chatTextOpacity:100,crosshairOpacity:100,crosshairTarget:'#ff8c9f',crosshairTargetEnabled:true,fireHeight:100,waterOpacity:100,particleDensity:100,hideOwnArmor:false };
const DEFAULTS = { memory:3072, javaPath:'', fullscreen:false, hud:Object.fromEntries(MODULES.map(m=>[m.id,m.enabled])), layout:Object.fromEntries(MODULES.map(m=>[m.id,{x:m.x,y:m.y,scale:1}])), appearance:DEFAULT_APPEARANCE };
function number(value,min,max,fallback) { return typeof value==='number' && Number.isFinite(value) ? Math.min(max,Math.max(min,value)) : fallback; }
function object(value) { return value && typeof value==='object' && !Array.isArray(value) ? value : {}; }
function validateSettings(input = {}) {
  input=object(input);
  const memory=Number(input.memory??DEFAULTS.memory);
  if(!Number.isInteger(memory)||memory<1024||memory>16384) throw new Error(__t("Память: от 1024 до 16384 МБ"));
  if(input.javaPath!==undefined&&(typeof input.javaPath!=='string'||input.javaPath.length>2048||/[\r\n\0]/.test(input.javaPath))) throw new Error(__t("Некорректный путь Java"));
  const hud=Object.fromEntries(MODULES.map(m=>[m.id,typeof input.hud?.[m.id]==='boolean'?input.hud[m.id]:m.enabled]));
  const layout=Object.fromEntries(MODULES.map(m=>{const p=object(input.layout?.[m.id]);return[m.id,{x:number(p.x,0,1,m.x),y:number(p.y,0,1,m.y),scale:number(p.scale,.6,2,1),...Object.fromEntries(['backgroundColor','textColor','accentColor','borderColor','borderColor2'].filter(k=>typeof p[k]==='string'&&/^#[a-f0-9]{6}$/i.test(p[k])).map(k=>[k,p[k].toLowerCase()])),...(['none','line','glow','gradient','rainbow','pulse','sweep'].includes(p.borderStyle)?{borderStyle:p.borderStyle}:{}),...Object.fromEntries([['borderWidth',.5,4,1],['borderOpacity',0,100,85],['borderSpeed',.25,3,1]].filter(([key])=>typeof p[key]==='number'&&Number.isFinite(p[key])).map(([key,min,max,fallback])=>[key,number(p[key],min,max,fallback)])),...(['minecraft','golos','bold'].includes(p.font)?{font:p.font}:{}),...(typeof p.text==='string'?{text:p.text.replace(/[\x00-\x08\x0b-\x1f\x7f]/g,'').slice(0,240)}:{}),...(typeof p.radius==='number'&&Number.isFinite(p.radius)?{radius:number(p.radius,0,12,3)}:{}),...(typeof p.opacity==='number'&&Number.isFinite(p.opacity)?{opacity:number(p.opacity,0,100,24)}:{})}]}));
  const a=object(input.appearance);
  const appearance={language:a.language==='en'?'en':'ru',opacity:number(a.opacity,0,90,24),accent:typeof a.accent==='string'&&/^#[a-f0-9]{6}$/i.test(a.accent)?a.accent.toLowerCase():'#a78bfa',shadow:typeof a.shadow==='boolean'?a.shadow:true,hudScale:number(a.hudScale,.6,1.8,1),crosshair:['cross','dot','circle','chevron'].includes(a.crosshair)?a.crosshair:'cross',crosshairSize:number(a.crosshairSize,2,10,5),crosshairGap:number(a.crosshairGap,0,5,2),crosshairThickness:number(a.crosshairThickness,1,3,1),zoomFactor:number(a.zoomFactor,2,6,3),scoreboardNumbers:a.scoreboardNumbers===true,glass:a.glass!==false,menuOpacity:number(a.menuOpacity,20,90,55)};
  Object.assign(appearance,{menuAnimationDuration:number(a.menuAnimationDuration,80,240,140),motionBlurStrength:Math.round(number(a.motionBlurStrength,1,3,1)),chatBackgroundOpacity:number(a.chatBackgroundOpacity,0,100,18),chatTextOpacity:number(a.chatTextOpacity,0,100,100),crosshairOpacity:number(a.crosshairOpacity,0,100,100),crosshairTarget:typeof a.crosshairTarget==='string'&&/^#[a-f0-9]{6}$/i.test(a.crosshairTarget)?a.crosshairTarget:'#ff8c9f',crosshairTargetEnabled:a.crosshairTargetEnabled!==false,fireHeight:number(a.fireHeight,0,100,100),waterOpacity:number(a.waterOpacity,0,100,100),particleDensity:number(a.particleDensity,10,100,100),hideOwnArmor:a.hideOwnArmor===true});
  Object.assign(appearance,{itemScale:number(a.itemScale,.25,2.5,1),itemX:number(a.itemX,-.8,.8,0),itemY:number(a.itemY,-.8,.8,0),itemZ:number(a.itemZ,-1.5,1.5,0),swingSpeed:Math.round(number(a.swingSpeed,.25,2,1)*4)/4,rodWidth:number(a.rodWidth,1,5,1),fireballTrailLength:number(a.fireballTrailLength,6,40,20),fireballTrailWidth:number(a.fireballTrailWidth,1,4,2),fireballPrediction:a.fireballPrediction!==false,mlgTargetY:Math.round(number(a.mlgTargetY,0,255,64)),mlgAutoTarget:a.mlgAutoTarget!==false});
  for(const key of ['rodColor','fireballTrailColor'])appearance[key]=typeof a[key]==='string'&&/^#[a-f0-9]{6}$/i.test(a[key])?a[key]:'#a78bfa';
  for(const [key,fallback] of Object.entries({hitboxPlayers:true,hitboxHostiles:false,hitboxAnimals:false,hitboxItems:false,hitboxProjectiles:false,hitboxOthers:false,hitboxSelf:false,hitboxReachColor:true}))appearance[key]=typeof a[key]==='boolean'?a[key]:fallback;
  appearance.hitboxPlayerFilter=['all','enemies','allies'].includes(a.hitboxPlayerFilter)?a.hitboxPlayerFilter:'all';
  appearance.hitboxWidth=number(a.hitboxWidth,.5,6,1.5);appearance.blockOverlayWidth=number(a.blockOverlayWidth,.5,6,2);Object.assign(appearance,{blockOverlayStyle:['outline','pulse','rainbow','scan'].includes(a.blockOverlayStyle)?a.blockOverlayStyle:'outline',blockOverlaySmooth:a.blockOverlaySmooth!==false,blockOverlayGlow:a.blockOverlayGlow===true,blockOverlayFill:number(a.blockOverlayFill,0,50,0),blockOverlayDuration:number(a.blockOverlayDuration,80,300,140),blockOverlaySpeed:number(a.blockOverlaySpeed,.25,3,1)});appearance.blockOverlayColor=typeof a.blockOverlayColor==='string'&&/^#[a-f0-9]{6}$/i.test(a.blockOverlayColor)?a.blockOverlayColor:'#a78bfa';
  for(const [key,fallback] of Object.entries({hitboxColor:'#ffffff',hitboxReachColorValue:'#ff4545'}))appearance[key]=typeof a[key]==='string'&&/^#[a-f0-9]{6}$/i.test(a[key])?a[key]:fallback;
  appearance.sprintMode=['toggle','hold','always'].includes(a.sprintMode)?a.sprintMode:'toggle';appearance.sprintDefaultOn=a.sprintDefaultOn!==false;
  Object.assign(appearance,{comboTimeout:number(a.comboTimeout,1000,6000,3000),hitMarkerSize:number(a.hitMarkerSize,2,12,5),hitSoundVolume:number(a.hitSoundVolume,0,100,30),hitColorOpacity:number(a.hitColorOpacity,5,80,30),bridgeCoachBest:Math.round(number(a.bridgeCoachBest,0,100000,0))});
  for(const [key,fallback] of Object.entries({hitSound:true,hitColorPlayersOnly:true,counterBlocks:true,counterPearls:true,counterApples:true,counterPotions:false}))appearance[key]=typeof a[key]==='boolean'?a[key]:fallback;
  for(const [key,fallback] of Object.entries({hitMarkerColor:'#ffffff',hitColorValue:'#b58be7'}))appearance[key]=typeof a[key]==='string'&&/^#[a-f0-9]{6}$/i.test(a[key])?a[key]:fallback;
  const performance=['balanced','fast','quality'].includes(input.performance)?input.performance:'balanced';
  return {autoProfile:input.autoProfile===true,optifine:input.optifine!==false,minimizeOnPlay:input.minimizeOnPlay!==false,performance,memory,javaPath:input.javaPath||'',fullscreen:input.fullscreen===true,hud,layout,appearance};
}
function clientPreferences(settings) {
  const {hud,layout,appearance}=validateSettings(settings);
  return {hud,layout,appearance,revision:createHash('sha256').update(JSON.stringify({hud,layout,appearance})).digest('hex').slice(0,20)};
}
function applyClientPreferences(current, input) {
  if(!input||typeof input!=='object'||Array.isArray(input)||Object.keys(input).some(k=>!['hud','layout','appearance'].includes(k))) throw new Error(__t("Можно изменять только настройки игровых модов"));
  return validateSettings({...current,hud:{...current.hud,...object(input.hud)},layout:{...current.layout,...object(input.layout)},appearance:{...current.appearance,...object(input.appearance)}});
}
async function readSettings(root) {
  try {return validateSettings(JSON.parse(await fs.readFile(path.join(root,'settings.json'),'utf8')));}catch{return validateSettings();}
}
async function saveSettings(root,input) {
  const settings=validateSettings(input);
  await fs.mkdir(root,{recursive:true});
  const file=path.join(root,'settings.json');
  await fs.writeFile(file+'.tmp',JSON.stringify(settings,null,2),{mode:0o600});
  await fs.rename(file+'.tmp',file);
  return settings;
}
module.exports={MODULES,DEFAULTS,validateSettings,clientPreferences,applyClientPreferences,readSettings,saveSettings};
