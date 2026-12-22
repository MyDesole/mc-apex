const fs=require('node:fs/promises');
const path=require('node:path');
const THEME={rotate:'false',logoOffset:'0',background:'0x0D0C11',font:'0xE6DFF0',barBorder:'0x342B42',bar:'0xA78BFA',barBackground:'0x201A29',logoTexture:'apex:textures/gui/loading-logo.png',forgeTexture:'apex:textures/gui/loading-corner.png',resourcePackPath:'.apex/splash'};
function themeProperties(text){const lines=text.split(/\r?\n/).filter(line=>line&&!Object.keys(THEME).some(key=>new RegExp('^\\s*'+key+'\\s*[:=]').test(line)));return lines.concat(Object.entries(THEME).map(([key,value])=>key+'='+value)).join('\n')+'\n';}
async function prepareSplash(root,resourceRoot=path.join(__dirname,'../resources/client/splash')){
 await fs.mkdir(path.join(root,'config'),{recursive:true});
 const destination=path.join(root,'.apex/splash');await fs.mkdir(destination,{recursive:true});
 for(const name of ['pack.mcmeta','assets/apex/textures/gui/loading-logo.png','assets/apex/textures/gui/loading-corner.png']){const target=path.join(destination,name);await fs.mkdir(path.dirname(target),{recursive:true});await fs.copyFile(path.join(resourceRoot,name),target);}
 const config=path.join(root,'config/splash.properties');let old='';try{old=await fs.readFile(config,'utf8')}catch(error){if(error.code!=='ENOENT')throw error}
 const next=themeProperties(old);if(next!==old){try{await fs.copyFile(config,config+'.before-apex')}catch(error){if(error.code!=='ENOENT')throw error}await fs.writeFile(config+'.tmp',next);await fs.rename(config+'.tmp',config);}
}
module.exports={THEME,themeProperties,prepareSplash};
