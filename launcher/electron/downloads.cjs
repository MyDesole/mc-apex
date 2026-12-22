const {t:__t}=require('./i18n.cjs');
const {createHash}=require('node:crypto');
const ALLOWED=new Set(['piston-meta.mojang.com','piston-data.mojang.com','launchermeta.mojang.com','launcher.mojang.com','libraries.minecraft.net','resources.download.minecraft.net','maven.minecraftforge.net','cdn.modrinth.com','github.com','repo1.maven.org']);
const BASE='https://mc-apex.ru/launcher/dependencies/';
function mirrorUrl(value){try{const url=new URL(value);if(!['http:','https:'].includes(url.protocol)||!ALLOWED.has(url.hostname)||url.username||url.password)return null;return BASE+createHash('sha256').update(value).digest('hex')}catch{return null}}
function downloadUrls(urls){return [...new Set([...urls.map(mirrorUrl).filter(Boolean),...urls])];}
function networkMessage(error){const code=error?.cause?.code||error?.code;return ['ENOTFOUND','EAI_AGAIN'].includes(code)?__t("Не удалось найти сервер загрузки (DNS)"):code==='CERT_HAS_EXPIRED'||code==='UNABLE_TO_VERIFY_LEAF_SIGNATURE'?__t("Не удалось проверить сертификат сервера"):code==='UND_ERR_CONNECT_TIMEOUT'||error?.name==='TimeoutError'?__t("Сервер загрузки не ответил вовремя"):code==='ECONNRESET'?__t("Соединение с сервером загрузки прервано"):__t("Не удалось подключиться к серверу загрузки");}
async function fetchDependency(url,{fetchImpl=fetch,attempts=2,timeout=30000}={}){
 let last;
 for(const candidate of downloadUrls([url]))for(let n=0;n<attempts;n++)try{
  const response=await fetchImpl(candidate,{signal:AbortSignal.timeout(timeout)});
  if(response.ok)return response;
  last=new Error('HTTP '+response.status);await response.body?.cancel();if(response.status<500)break;
 }catch(error){last=error;}
 const error=new Error(networkMessage(last)+' · '+new URL(url).hostname);error.cause=last;throw error;
}
function mirrorRuntime(runtime){const original=runtime.download.bind(runtime);return {...runtime,download:files=>original(files.map(file=>({...file,urls:downloadUrls(file.urls)})))};}
function launchError(error,stage){
 const raw=String(error?.message||error);
 const detail=/fetch failed|ECONN|ENOTFOUND|EAI_AGAIN|UND_ERR|AggregateError/i.test(raw)?networkMessage(error):raw.slice(0,600);
 return __t("Этап «")+stage+'»: '+detail;
}
module.exports={mirrorUrl,downloadUrls,fetchDependency,mirrorRuntime,launchError};
