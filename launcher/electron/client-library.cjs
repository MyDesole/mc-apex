const {t:__t}=require('./i18n.cjs');
const fs=require('node:fs/promises');
const path=require('node:path');
const {clientPreferences,applyClientPreferences}=require('./settings.cjs');
const validName=name=>typeof name==='string'&&name.length<=150&&path.basename(name)===name&&!/[\\/\0\r\n]/.test(name);
async function contained(root,name){if(!validName(name))throw new Error(__t("Некорректное имя файла"));const base=await fs.realpath(root),target=await fs.realpath(path.join(base,name));if(path.dirname(target)!==base)throw new Error(__t("Файл за пределами папки"));return target;}
async function library(gameRoot,kind){const dir=path.join(gameRoot,kind==='packs'?'resourcepacks':kind==='clips'?'clips':'screenshots');await fs.mkdir(dir,{recursive:true});const rows=[];for(const e of await fs.readdir(dir,{withFileTypes:true})){if(e.isSymbolicLink()||!(kind==='packs'?e.isDirectory()||/\.zip$/i.test(e.name):e.isFile()&&(kind==='clips'?/\.webm$/i:/\.png$/i).test(e.name)))continue;const stat=await fs.stat(path.join(dir,e.name));rows.push({name:e.name,size:stat.size,modified:stat.mtimeMs});}return rows.sort((a,b)=>b.modified-a.modified).slice(0,500);}
async function screenshot(gameRoot,name){const file=await contained(path.join(gameRoot,'screenshots'),name);if(!/\.png$/i.test(file)||(await fs.stat(file)).size>25*1024*1024)throw new Error(__t("Изображение слишком большое"));return file;}
async function loadProfiles(root){try{const data=JSON.parse(await fs.readFile(path.join(root,'client-profiles.json'),'utf8'));return data&&typeof data==='object'&&!Array.isArray(data)?data:{};}catch{return {};}}
async function saveProfile(root,id,settings,packNames=[]){if(!['duels','bedwars','gemrush'].includes(id))throw new Error(__t("Неизвестный профиль"));const profiles=await loadProfiles(root);const {revision,...preferences}=clientPreferences(settings);profiles[id]={...preferences,packs:packNames.filter(validName).slice(0,10)};await fs.writeFile(path.join(root,'client-profiles.json.tmp'),JSON.stringify(profiles),{mode:0o600});await fs.rename(path.join(root,'client-profiles.json.tmp'),path.join(root,'client-profiles.json'));return profiles;}
async function applyProfile(root,id,current){const profile=(await loadProfiles(root))[id];if(!profile)throw new Error(__t("Сначала сохраните этот профиль"));const {packs,...prefs}=profile;return {settings:applyClientPreferences(current,{...prefs,appearance:{...prefs.appearance,language:current.appearance.language}}),packs:packs||[]};}
module.exports={contained,library,screenshot,loadProfiles,saveProfile,applyProfile};
async function packIcon(gameRoot,name){
 const file=await contained(path.join(gameRoot,'resourcepacks'),name),stat=await fs.stat(file),limit=2*1024*1024;
 if(stat.isDirectory()){try{const icon=await contained(file,'pack.png');return (await fs.stat(icon)).size<=limit?fs.readFile(icon):null}catch{return null}}
 if(stat.size>1024*1024*1024)return null;
 const zipReader=require('node:module').createRequire(require.resolve('@xmcl/installer'))('@xmcl/yauzl');
 return new Promise(resolve=>{zipReader.open(file,{lazyEntries:true,autoClose:true,validateEntrySizes:true},(error,archive)=>{if(error)return resolve(null);let count=0,done=false;const finish=value=>{if(done)return;done=true;archive.close();resolve(value)};archive.on('error',()=>finish(null));archive.on('end',()=>finish(null));archive.on('entry',entry=>{if(++count>50000)return finish(null);if(entry.fileName!=='pack.png'){archive.readEntry();return}if(entry.uncompressedSize>limit)return finish(null);archive.openReadStream(entry,(error,stream)=>{if(error)return finish(null);const chunks=[];let size=0;stream.on('data',chunk=>{size+=chunk.length;if(size>limit){stream.destroy();finish(null)}else chunks.push(chunk)});stream.on('error',()=>finish(null));stream.on('end',()=>finish(Buffer.concat(chunks)));});});archive.readEntry();});});
}
module.exports.packIcon=packIcon;
