const {t:__t}=require('./i18n.cjs');
const fs=require('node:fs/promises'),path=require('node:path');
async function decodeTexture(base64,type){
 const bytes=Uint8Array.from(atob(base64),c=>c.charCodeAt(0)),decoder=new ImageDecoder({data:bytes,type});
 try{
  await decoder.tracks.ready;await decoder.completed;
  const count=decoder.tracks.selectedTrack.frameCount;if(!count||count>500)throw Error(__t("В GIF должно быть не больше 500 кадров"));
  const first=(await decoder.decode({frameIndex:0})).image;
  const maximum=count>1?64:128,ratio=Math.min(1,maximum/Math.max(first.displayWidth,first.displayHeight)),width=Math.max(1,Math.round(first.displayWidth*ratio)),height=Math.max(1,Math.round(first.displayHeight*ratio));first.close();
  const canvas=new OffscreenCanvas(width,height),ctx=canvas.getContext('2d',{willReadFrequently:true});ctx.imageSmoothingEnabled=false;
  const stride=Math.ceil(count/16),frames=[];let total=0;
  for(let i=0;i<count;i++){
   const image=(await decoder.decode({frameIndex:i})).image;const duration=Math.max(20,Math.min(1000,Math.round((image.duration||100000)/1000)));total+=duration;
   if(i%stride===0){ctx.clearRect(0,0,width,height);ctx.drawImage(image,0,0,width,height);const pixels=ctx.getImageData(0,0,width,height).data;let text='';for(let n=0;n<pixels.length;n++)text+=String.fromCharCode(pixels[n]);frames.push({duration,pixels:btoa(text)})}else frames[frames.length-1].duration+=duration;
   image.close();
  }
  if(total>60000)throw Error(__t("Анимация должна быть не длиннее минуты"));
  return {width,height,frames};
 }finally{decoder.close()}
}
function imageType(buffer){
 if(buffer.length>=24&&buffer.subarray(0,8).equals(Buffer.from([137,80,78,71,13,10,26,10]))){if(buffer.readUInt32BE(16)>2048||buffer.readUInt32BE(20)>2048)throw Error(__t("Изображение больше 2048 × 2048"));return 'image/png'}
 if(buffer.length>=10&&/^GIF8[79]a$/.test(buffer.subarray(0,6).toString())){if(buffer.readUInt16LE(6)>2048||buffer.readUInt16LE(8)>2048)throw Error(__t("Изображение больше 2048 × 2048"));return 'image/gif'}
 throw Error(__t("Выберите PNG или GIF"));
}
async function importTexture({dialog,BrowserWindow,window}){
 const selection=await dialog.showOpenDialog(window,{properties:['openFile'],filters:[{name:__t("Текстуры PNG / GIF"),extensions:['png','gif']}]});if(selection.canceled)return {canceled:true};
 const file=selection.filePaths[0];if((await fs.stat(file)).size>4*1024*1024)throw Error(__t("Изображение больше 4 МБ"));const bytes=await fs.readFile(file),type=imageType(bytes);
 const worker=new BrowserWindow({show:false,webPreferences:{sandbox:true,contextIsolation:true,nodeIntegration:false,offscreen:true,backgroundThrottling:false}});
 worker.webContents.setWindowOpenHandler(()=>({action:'deny'}));
 let timer;try{await worker.loadFile(path.join(__dirname,'texture-worker.html'));const result=await Promise.race([worker.webContents.executeJavaScript(`(${decodeTexture.toString()})(${JSON.stringify(bytes.toString('base64'))},${JSON.stringify(type)})`),new Promise((_,reject)=>timer=setTimeout(()=>reject(Error(__t("Не удалось декодировать текстуру за 20 секунд"))),20000))]);return {texture:{id:require('node:crypto').randomUUID(),name:path.basename(file).slice(0,64),...result}}}finally{clearTimeout(timer);if(!worker.isDestroyed())worker.destroy()}
}
module.exports={importTexture,imageType,decodeTexture};
