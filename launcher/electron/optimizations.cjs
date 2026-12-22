const {t:__t}=require('./i18n.cjs');
const fs=require('node:fs/promises');const path=require('node:path');const{createHash}=require('node:crypto');
const {fetchDependency}=require('./downloads.cjs');
const MODS=require('../resources/client/optimizations.json');
async function installOptimizations(root,notify){await fs.mkdir(path.join(root,'mods'),{recursive:true});for(const mod of MODS){const file=path.join(root,'mods',mod.file);try{const data=await fs.readFile(file);if(createHash('sha512').update(data).digest('hex')===mod.sha512)continue}catch{}notify({phase:'installing',message:__t("Оптимизация: ")+mod.name});const response=await fetchDependency(mod.url);if(!response.ok)throw new Error(__t("Не удалось загрузить ")+mod.name);const bytes=Buffer.from(await response.arrayBuffer());if(bytes.length>20000000||createHash('sha512').update(bytes).digest('hex')!==mod.sha512)throw new Error(__t("Не совпадает подпись ")+mod.name);await fs.writeFile(file+'.tmp',bytes);await fs.rename(file+'.tmp',file);}}
async function applyPerformance(root,preset='balanced'){
 await require('./game-settings.cjs').migrateUnlockedVideo(root);
 const marker=path.join(root,'.apex-performance');try{if((await fs.readFile(marker,'utf8'))===preset)return}catch{}
 const file=path.join(root,'options.txt');let lines=[];try{lines=(await fs.readFile(file,'utf8')).split(/\r?\n/)}catch{}
 const settings=preset==='fast'?{renderDistance:6,fancyGraphics:false,renderClouds:'false',particles:2,ao:0,mipmapLevels:0,useVbo:true,fboEnable:true}:preset==='quality'?{renderDistance:12,fancyGraphics:true,renderClouds:'true',particles:0,ao:2,mipmapLevels:4,useVbo:true,fboEnable:true}:{renderDistance:8,fancyGraphics:false,renderClouds:'false',particles:1,ao:1,mipmapLevels:2,useVbo:true,fboEnable:true};
 for(const[key,value]of Object.entries(settings)){lines=lines.filter(l=>!l.startsWith(key+':'));lines.push(key+':'+value)}await fs.writeFile(file,lines.filter(Boolean).join('\n')+'\n');await fs.writeFile(marker,preset);
}
module.exports={installOptimizations,applyPerformance,MODS};
