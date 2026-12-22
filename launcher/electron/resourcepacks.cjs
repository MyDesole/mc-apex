const {t:__t}=require('./i18n.cjs');
const fs=require('node:fs/promises');
const path=require('node:path');
const {createHash}=require('node:crypto');
function minecraftDirectory(){if(process.platform==='win32')return path.join(process.env.APPDATA||path.join(require('node:os').homedir(),'AppData','Roaming'),'.minecraft');if(process.platform==='darwin')return path.join(require('node:os').homedir(),'Library','Application Support','minecraft');return path.join(require('node:os').homedir(),'.minecraft');}
async function fingerprint(root){const rows=[];async function walk(dir,base=''){for(const entry of await fs.readdir(dir,{withFileTypes:true})){const full=path.join(dir,entry.name),rel=path.join(base,entry.name),stat=await fs.lstat(full);if(stat.isSymbolicLink())continue;if(stat.isDirectory())await walk(full,rel);else if(stat.isFile())rows.push([rel,stat.size,stat.mtimeMs]);}}const s=await fs.stat(root);if(s.isFile())return `${s.size}:${s.mtimeMs}`;await walk(root);rows.sort((a,b)=>a[0].localeCompare(b[0]));return createHash('sha256').update(JSON.stringify(rows)).digest('hex');}
async function syncResourcepacks(gameRoot,source=path.join(minecraftDirectory(),'resourcepacks')){
 const destination=path.join(gameRoot,'resourcepacks');await fs.mkdir(destination,{recursive:true});
 let entries;try{entries=await fs.readdir(source,{withFileTypes:true})}catch(e){if(e.code==='ENOENT')return{imported:0,source};throw e}
 if(path.resolve(source)===path.resolve(destination))return{imported:0,source};
 const indexPath=path.join(gameRoot,'.apex-resourcepacks.json');let index={};try{index=JSON.parse(await fs.readFile(indexPath,'utf8'))}catch{}
 let imported=0;
 for(const e of entries){if(e.isSymbolicLink()||!(e.isDirectory()||e.isFile()&&e.name.toLowerCase().endsWith('.zip')))continue;const from=path.join(source,e.name);if(e.isDirectory()){try{await fs.access(path.join(from,'pack.mcmeta'))}catch{continue}}
 const signature=await fingerprint(from);let record=index[e.name];let name=record?.name;
 if(!name||path.basename(name)!==name){name=e.name;try{await fs.access(path.join(destination,name));name='[Minecraft] '+e.name;let n=2;while(true){try{await fs.access(path.join(destination,name));name=`[Minecraft ${n++}] ${e.name}`}catch{break}}}catch{}}
 const target=path.join(destination,name);let exists=true;try{const targetStat=await fs.lstat(target);if(targetStat.isSymbolicLink())throw new Error(__t("Импорт не может перезаписать ссылку"))}catch(error){if(error.code==='ENOENT')exists=false;else throw error}
 if(record?.signature===signature&&exists)continue;
 await fs.cp(from,target,{recursive:e.isDirectory(),force:true,dereference:false,filter:async p=>!(await fs.lstat(p)).isSymbolicLink()});index[e.name]={name,signature};imported++;
 }
 await fs.writeFile(indexPath+'.tmp',JSON.stringify(index),{mode:0o600});await fs.rename(indexPath+'.tmp',indexPath);return{imported,source};
}
module.exports={syncResourcepacks,minecraftDirectory};
