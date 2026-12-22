const {t:__t}=require('./i18n.cjs');
const fs=require('node:fs/promises');
const path=require('node:path');
const os=require('node:os');
const {createHash}=require('node:crypto');
const {minecraftDirectory,syncResourcepacks}=require('./resourcepacks.cjs');
const LEGACY='0562c53b8f4149b71a39638005de11608bc1c0c951f368682a1b92ed84b12c83';
async function retireLegacyFreelook(root){
 const file=path.join(root,'mods','freelook.jar');let bytes;try{bytes=await fs.readFile(file)}catch(e){if(e.code==='ENOENT')return;throw e}
 if(createHash('sha256').update(bytes).digest('hex')!==LEGACY)return;
 const backup=path.join(root,'.apex-retired');await fs.mkdir(backup,{recursive:true});
 const target=path.join(backup,'freelook-oneconfig-'+Date.now()+'.jar');await fs.rename(file,target);
}
function unlockVideo(text){return text.split(/\r?\n/).filter(l=>l&&!/^(enableVsync|maxFps):/.test(l)).concat(['enableVsync:false','maxFps:260']).join('\n')+'\n';}
async function migrateUnlockedVideo(root){
 const marker=path.join(root,'.apex-unlocked-fps-v1');try{await fs.access(marker);return}catch{}
 await fs.mkdir(root,{recursive:true});const file=path.join(root,'options.txt');let text='';try{text=await fs.readFile(file,'utf8')}catch(e){if(e.code!=='ENOENT')throw e}
 await fs.writeFile(file,unlockVideo(text));await fs.writeFile(marker,'1');
}
function candidates({minecraft=minecraftDirectory(),home=os.homedir()}={}){
 return [{id:'minecraft',title:'Minecraft · .minecraft',directory:minecraft},...['1.8','vanilla-1.8'].map(version=>({id:'lunar-'+version,title:'Lunar Client · '+version,directory:path.join(home,'.lunarclient','profiles',version)}))];
}
async function listSources(locations){const result=[];for(const source of candidates(locations)){try{const info=await fs.lstat(path.join(source.directory,'options.txt'));if(info.isFile()&&!info.isSymbolicLink()&&info.size<1024*1024)result.push({id:source.id,title:source.title})}catch{}}return result;}
async function importSettings(root,id,preset='balanced',locations){
 const source=candidates(locations).find(s=>s.id===id);if(!source)throw new Error(__t("Неизвестный источник настроек"));
 const file=path.join(source.directory,'options.txt'),info=await fs.lstat(file);if(!info.isFile()||info.isSymbolicLink()||info.size>1024*1024)throw new Error(__t("Недопустимый файл настроек"));
 const text=await fs.readFile(file,'utf8');if(text.includes('\0'))throw new Error(__t("Неверный формат настроек"));
 // Only Minecraft's options file is imported. Accounts, launcher tokens and mod executables stay in their source.
 const lines=text.split(/\r?\n/).filter(line=>/^[a-zA-Z0-9_.-]+:/.test(line)&&line.length<16000&&!/^version:/.test(line));
 if(!lines.length)throw new Error(__t("Игровые настройки не найдены"));
 await fs.mkdir(root,{recursive:true});const destination=path.join(root,'options.txt');let backup=null;
 try{await fs.access(destination);const dir=path.join(root,'.apex-settings-backups');await fs.mkdir(dir,{recursive:true});backup=path.join(dir,Date.now()+'-options.txt');await fs.copyFile(destination,backup)}catch(e){if(e.code!=='ENOENT')throw e}
 await fs.writeFile(destination+'.import',unlockVideo(lines.join('\n')));await fs.rename(destination+'.import',destination);
 await fs.writeFile(path.join(root,'.apex-performance'),preset);await fs.writeFile(path.join(root,'.apex-unlocked-fps-v1'),'1');
 const packs=await syncResourcepacks(root,path.join(source.directory,'resourcepacks'));
 return {source:source.title,backup,resourcepacks:packs.imported};
}
module.exports={retireLegacyFreelook,migrateUnlockedVideo,unlockVideo,listSources,importSettings};
