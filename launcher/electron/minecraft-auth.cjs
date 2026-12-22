const {t:__t}=require('./i18n.cjs');
const {setTimeout:delay}=require('node:timers/promises');
const MS='https://login.microsoftonline.com/consumers/oauth2/v2.0';
const MC='https://api.minecraftservices.com';
function validClientId(value){return typeof value==='string'&&/^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/i.test(value)}
async function request(fetchImpl,url,options={},signal){
 const response=await fetchImpl(url,{redirect:'error',...options,signal:AbortSignal.any([AbortSignal.timeout(20000),...(signal?[signal]:[])])});
 const text=await response.text();if(text.length>1000000)throw new Error(__t("Слишком большой ответ авторизации"));
 let data;try{data=JSON.parse(text)}catch{throw new Error(__t("Сервис авторизации вернул некорректный ответ"))}
 return {ok:response.ok,status:response.status,data};
}
function form(body){return {method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded'},body:new URLSearchParams(body).toString()}}
function json(body,token){return {method:body?'POST':'GET',headers:{Accept:'application/json',...(body?{'Content-Type':'application/json'}:{}),...(token?{Authorization:'Bearer '+token}:{})},...(body?{body:JSON.stringify(body)}:{})}}
async function exchangeMicrosoft(tokens,{fetchImpl=fetch,signal,now=Date.now}={}){
 if(typeof tokens.access_token!=='string'||typeof tokens.refresh_token!=='string')throw new Error(__t("Microsoft не выдал токен входа"));
 const xbox=await request(fetchImpl,'https://user.auth.xboxlive.com/user/authenticate',json({Properties:{AuthMethod:'RPS',SiteName:'user.auth.xboxlive.com',RpsTicket:'d='+tokens.access_token},RelyingParty:'http://auth.xboxlive.com',TokenType:'JWT'}),signal);
 if(!xbox.ok||!xbox.data.Token)throw new Error(__t("Не удалось войти в Xbox Live"));
 const xsts=await request(fetchImpl,'https://xsts.auth.xboxlive.com/xsts/authorize',json({Properties:{SandboxId:'RETAIL',UserTokens:[xbox.data.Token]},RelyingParty:'rp://api.minecraftservices.com/',TokenType:'JWT'}),signal);
 if(!xsts.ok){if(xsts.data.XErr===2148916233)throw new Error(__t("Сначала создайте профиль Xbox на xbox.com"));if(xsts.data.XErr===2148916238)throw new Error(__t("Вход ограничен настройками семейного аккаунта Microsoft"));throw new Error(__t("Xbox не разрешил вход в Minecraft"))}
 const uhs=xsts.data.DisplayClaims?.xui?.[0]?.uhs;if(!uhs||!xsts.data.Token)throw new Error(__t("Некорректный ответ Xbox"));
 const login=await request(fetchImpl,MC+'/authentication/login_with_xbox',json({identityToken:`XBL3.0 x=${uhs};${xsts.data.Token}`}),signal);
 if(login.status===403)throw new Error(__t("Microsoft пока не разрешил приложению APEX доступ к Minecraft API"));
 if(!login.ok||typeof login.data.access_token!=='string')throw new Error(__t("Не удалось получить сессию Minecraft"));
 const accessToken=login.data.access_token;
 const ownership=await request(fetchImpl,MC+'/entitlements/mcstore',json(null,accessToken),signal);
 if(!ownership.ok||!Array.isArray(ownership.data.items)||ownership.data.items.length===0)throw new Error(__t("На этом аккаунте нет лицензии Minecraft Java Edition"));
 const profile=await request(fetchImpl,MC+'/minecraft/profile',json(null,accessToken),signal);
 if(!profile.ok||!/^[a-f0-9]{32}$/i.test(profile.data.id||'')||!/^[a-zA-Z0-9_]{3,16}$/.test(profile.data.name||''))throw new Error(__t("Создайте игровой профиль Minecraft Java на minecraft.net"));
 const skin=profile.data.skins?.find(s=>s.state==='ACTIVE');
 return {uuid:profile.data.id.toLowerCase(),name:profile.data.name,skinUrl:/^https:\/\/textures\.minecraft\.net\/texture\/[a-f0-9]+$/i.test(skin?.url||'')?skin.url:null,skinModel:skin?.variant==='SLIM'?'slim':'classic',accessToken,refreshToken:tokens.refresh_token,expiresAt:now()+Math.max(60,Math.min(86400*7,Number(login.data.expires_in)||86400))*1000};
}
async function deviceLogin(clientId,{fetchImpl=fetch,signal,open,onDevice=()=>{},wait=(ms,s)=>delay(ms,undefined,{signal:s}),now=Date.now}={}){
 if(!validClientId(clientId))throw new Error(__t("Вход Microsoft пока не подключён к APEX"));
 const start=await request(fetchImpl,MS+'/devicecode',form({client_id:clientId,scope:'XboxLive.signin offline_access'}),signal);
 if(!start.ok||!start.data.device_code||!start.data.user_code)throw new Error(__t("Не удалось начать вход Microsoft"));
 const uri=new URL(start.data.verification_uri_complete||start.data.verification_uri);
 if(uri.protocol!=='https:'||!['microsoft.com','www.microsoft.com','login.microsoftonline.com','login.live.com'].includes(uri.hostname)||uri.username||uri.password)throw new Error(__t("Microsoft вернул неизвестную страницу входа"));
 let interval=Math.max(1,Number(start.data.interval)||5)*1000;
 const expiresAt=now()+Math.min(900,Number(start.data.expires_in)||900)*1000;
 onDevice({phase:'device',code:start.data.user_code,url:uri.href,expiresAt});if(open)await open(uri.href);
 while(now()<expiresAt){
  await wait(interval,signal);
  const result=await request(fetchImpl,MS+'/token',form({grant_type:'urn:ietf:params:oauth:grant-type:device_code',client_id:clientId,device_code:start.data.device_code}),signal);
  if(result.ok)return exchangeMicrosoft(result.data,{fetchImpl,signal,now});
  if(result.data.error==='authorization_pending')continue;
  if(result.data.error==='slow_down'){interval+=5000;continue}
  if(['authorization_declined','access_denied'].includes(result.data.error))throw new Error(__t("Вход Microsoft отменён"));
  if(result.data.error==='expired_token')break;
  throw new Error(__t("Microsoft не завершил вход. Попробуйте ещё раз."));
 }
 throw new Error(__t("Время входа Microsoft истекло"));
}
async function refreshAccount(clientId,refreshToken,{fetchImpl=fetch,signal,now=Date.now}={}){
 if(!validClientId(clientId))throw new Error(__t("Вход Microsoft пока не подключён к APEX"));
 const result=await request(fetchImpl,MS+'/token',form({client_id:clientId,grant_type:'refresh_token',refresh_token:refreshToken,scope:'XboxLive.signin offline_access'}),signal);
 if(!result.ok)throw new Error(__t("Сессия Microsoft истекла. Добавьте лицензионный аккаунт заново."));
 return exchangeMicrosoft({...result.data,refresh_token:result.data.refresh_token||refreshToken},{fetchImpl,signal,now});
}
module.exports={validClientId,deviceLogin,refreshAccount,exchangeMicrosoft};
