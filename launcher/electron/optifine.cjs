const {t:__t}=require('./i18n.cjs');
const fs=require('node:fs/promises');
const path=require('node:path');
const {createHash}=require('node:crypto');
const NAME='OptiFine_1.8.9_HD_U_M5.jar';
const HASH='2739760a70fca6ae5c7dc817bcc6283f18f55e38fa23778da7f387a6b724b2c4';
function officialLink(html){
 const match=html.match(/href=['"]([^'"]*downloadx\?[^'"]+)['"]/);
 if(!match)throw new Error(__t("Сайт OptiFine временно недоступен"));
 const url=new URL(match[1].replace(/&amp;/g,'&'),'https://optifine.net/');
 if(url.origin!=='https://optifine.net'||url.pathname!=='/downloadx'||url.searchParams.get('f')!==NAME||url.username||url.password)throw new Error(__t("Недопустимая ссылка OptiFine"));
 return url.href;
}
async function installOptifine(root,enabled,notify,fetchImpl=fetch){
 const mods=path.join(root,'mods'),file=path.join(mods,NAME),cache=path.join(root,'cache',NAME);
 async function valid(p){try{const bytes=await fs.readFile(p);return createHash('sha256').update(bytes).digest('hex')===HASH}catch{return false}}
 await fs.mkdir(mods,{recursive:true});
 if(!enabled){if(await valid(file)){await fs.mkdir(path.dirname(cache),{recursive:true});await fs.rename(file,cache)}return {installed:false};}
 if(await valid(file))return {installed:true};
 if(await valid(cache)){await fs.copyFile(cache,file);return {installed:true};}
 try{
  notify({phase:'installing',message:__t("Оптимизация: OptiFine · официальный сайт")});
  const page=await fetchImpl('https://optifine.net/adloadx?f='+NAME,{signal:AbortSignal.timeout(15000)});if(!page.ok)throw new Error('HTTP '+page.status);
  const response=await fetchImpl(officialLink(await page.text()),{signal:AbortSignal.timeout(60000)});if(!response.ok)throw new Error('HTTP '+response.status);
  const bytes=Buffer.from(await response.arrayBuffer());if(bytes.length>10000000||createHash('sha256').update(bytes).digest('hex')!==HASH)throw new Error(__t("Не совпала контрольная сумма OptiFine"));
  await fs.writeFile(file+'.tmp',bytes);await fs.rename(file+'.tmp',file);return {installed:true};
 }catch(error){
  // Optional renderer must never block Minecraft if the author's site is unavailable.
  return {installed:false,warning:__t("OptiFine не загрузился. Игра запустится с остальными оптимизациями.")};
 }
}
async function applyOptifinePreset(root,preset){
 const marker=path.join(root,'.apex-optifine-profile');try{if(await fs.readFile(marker,'utf8')===preset)return}catch{}
 const file=path.join(root,'optionsof.txt');let lines=[];try{lines=(await fs.readFile(file,'utf8')).split(/\r?\n/)}catch{}
 const fast=preset==='fast',quality=preset==='quality';
 const options={ofRenderRegions:true,ofSmartAnimations:true,ofFastRender:false,ofFastMath:false,ofSmoothFps:false,ofSmoothWorld:false,ofChunkUpdates:1,ofChunkLoading:0,ofLazyChunkLoading:true,ofDynamicUpdates:false,ofDynamicLights:3,ofShowGlErrors:false,ofAnimatedTerrain:!fast,ofAnimatedTextures:!fast,ofAnimatedWater:fast?2:0,ofAnimatedLava:fast?2:0,ofRain:quality?0:3,ofFogType:quality?1:3};
 for(const[key,value]of Object.entries(options)){lines=lines.filter(line=>!line.startsWith(key+':'));lines.push(key+':'+value)}
 await fs.writeFile(file,lines.filter(Boolean).join('\n')+'\n');await fs.writeFile(marker,preset);
}
module.exports={installOptifine,applyOptifinePreset,officialLink,NAME,HASH};
