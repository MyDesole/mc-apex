const {t:__t}=require('./i18n.cjs');
const ORIGIN = 'https://mc-apex.ru';
function id(value) {
  const n = Number(value);
  if (!Number.isSafeInteger(n) || n < 1) throw new Error(__t("Некорректный ID"));
  return n;
}
function text(value) {
  if (typeof value !== 'string' || !value.trim() || value.length > 2000) throw new Error(__t("Сообщение: от 1 до 2000 символов"));
  return value.trim();
}
function route(action, args = {}) {
  switch (action) {
    case 'diagnosticSend': return ['POST','/api/launcher/diagnostics',args];
    case 'workshop': return ['GET','/api/launcher/workshop'];
    case 'workshopOpen': if(!/^[a-f0-9-]{36}$/.test(args.id||''))throw new Error(__t("Некорректный проект"));return ['GET','/api/launcher/workshop/'+args.id];
    case 'workshopSave': if(!/^[a-f0-9-]{36}$/.test(args.id||''))throw new Error(__t("Некорректный проект"));return ['PUT','/api/launcher/workshop/'+args.id,{title:args.title,revision:args.revision,document:args.document,expected_user_id:id(args.ownerId)}];
    case 'workshopDelete': if(!/^[a-f0-9-]{36}$/.test(args.id||''))throw new Error(__t("Некорректный проект"));return ['DELETE','/api/launcher/workshop/'+args.id,{expected_user_id:id(args.ownerId),expected_revision:args.revision}];
    case 'workshopSubmit': if(!/^[a-f0-9-]{36}$/.test(args.id||''))throw new Error(__t("Некорректный проект"));return ['POST','/api/launcher/workshop/'+args.id+'/submit',{expected_user_id:id(args.ownerId),expected_revision:args.revision}];
    case 'workshopModels': return ['POST','/api/mod/workshop-models',{slugs:args.slugs}];
    case 'microsoftConfig': return ['GET','/api/launcher/auth-config'];
    case 'microsoftLink': if(typeof args.access_token!=='string'||args.access_token.length>4096)throw new Error(__t("Некорректная лицензия"));return ['POST','/api/launcher/accounts/microsoft-link',{access_token:args.access_token,expected_user_id:id(args.ownerId)}];
    case 'claimNickname': if(!/^[a-zA-Z0-9_]{3,16}$/.test(args.nickname||''))throw new Error(__t("Некорректный ник"));return ['POST','/api/launcher/accounts/nickname',{nickname:args.nickname,expected_user_id:id(args.ownerId)}];
    case 'cosmetics': return ['GET','/api/launcher/cosmetics'];
    case 'cosmeticPurchase': if(!/^[a-z0-9_]{1,64}$/.test(args.slug||'')||!Number.isSafeInteger(args.expected_price)||args.expected_price<1)throw new Error(__t("Некорректный предмет"));return ['POST','/api/launcher/cosmetics/purchase',{slug:args.slug,expected_price:args.expected_price}];
    case 'cosmeticEquip': if(!['wings','hat','aura','cape'].includes(args.category)||!(args.slug===null||/^[a-z0-9_]{1,64}$/.test(args.slug||'')))throw new Error(__t("Некорректный предмет"));return ['PUT','/api/launcher/cosmetics/equip',{category:args.category,slug:args.slug}];
    case 'clientHeartbeat': return ['POST','/api/launcher/cosmetics/heartbeat',{}];
    case 'clientPlayers': if(!Array.isArray(args.nicks)||args.nicks.length>80||args.nicks.some(n=>typeof n!=='string'||!/^[a-zA-Z0-9_]{3,16}$/.test(n)))throw new Error(__t("Некорректные ники"));return ['POST','/api/mod/client-players',{nicks:args.nicks}];
    case 'cloudPreferences': return ['GET','/api/launcher/preferences'];
    case 'cloudSave': if(!args.preferences||JSON.stringify(args.preferences).length>100000)throw new Error(__t("Настройки слишком большие"));return ['PUT','/api/launcher/preferences',{preferences:args.preferences}];
    case 'invites': return ['GET','/api/launcher/invites'];
    case 'invite': if(!['party','duel'].includes(args.kind))throw new Error(__t("Неизвестный тип приглашения"));return ['POST','/api/launcher/invites',{user_id:id(args.userId),kind:args.kind}];
    case 'acceptInvite': if(!/^[a-f0-9-]{36}$/i.test(args.id||''))throw new Error(__t("Некорректное приглашение"));return ['POST',`/api/launcher/invites/${args.id}/accept`,{}];
    case 'matches': return ['GET','/api/launcher/matches'];
    case 'notifications': return ['GET','/api/notifications'];
    case 'notificationRead': if(!/^[a-zA-Z0-9-]{1,100}$/.test(args.id||''))throw new Error(__t("Некорректное уведомление"));return ['POST',`/api/notifications/${args.id}/read`,{}];
    case 'account': return ['GET', '/api/auth/me'];
    case 'accountIdentity': return ['GET', '/api/auth/me?view=identity'];
    case 'friends': return ['GET', '/api/friends'];
    case 'conversations': return ['GET', '/api/chat/conversations'];
    case 'presence': return ['GET', '/api/chat/presence'];
    case 'news': return ['GET', '/api/news'];
    case 'online': return ['GET', '/api/minecraft/online'];
    case 'history': {
      const cursor = args.before ? '&before_id=' + id(args.before) : '';
      return ['GET', '/api/chat/conversations/' + id(args.id) + '?limit=50&messages_only=1' + cursor];
    }
    case 'chatImage': return ['GET', '/api/chat/attachments/'+id(args.id)+'/download'];
    case 'forward': return ['POST', '/api/chat/messages/'+id(args.message)+'/forward',{conversation_id:id(args.id)}];
    case 'uploadImage': {
      const ext = new Map([['image/png','png'],['image/jpeg','jpg'],['image/webp','webp'],['image/gif','gif']]).get(args.type)
      if(!ext || !(args.bytes instanceof Uint8Array) || !args.bytes.length || args.bytes.length>12582912) throw Error('PNG, JPEG, GIF, WebP · 12 MB')
      const data=new FormData()
      data.append('file',new Blob([args.bytes],{type:args.type}),'image.'+ext)
      return ['POST','/api/chat/attachments',data]
    }
    case 'send': return ['POST', `/api/chat/conversations/${id(args.id)}/messages`, { body: args.image && !args.body?.trim() ? '' : text(args.body), ...(args.image?{attachments:[id(args.image)]}:{}), ...(args.reply?{reply_to_id:id(args.reply)}:{}) }];
    case 'direct': return ['POST', '/api/chat/start-direct', { user_id: id(args.userId) }];
    case 'accept': return ['POST', `/api/friends/${id(args.userId)}/accept`, {}];
    case 'addFriend': return ['POST', `/api/friends/${id(args.userId)}`, {}];
    default: throw new Error(__t("Недоступная операция"));
  }
}
function createSocial(session) {
  const pending = new Map();
  let refreshingCsrf;
  async function refreshCsrf(headers) {
    if (!refreshingCsrf) {
      refreshingCsrf = session.fetch(ORIGIN + '/sanctum/csrf-cookie', {headers, credentials:'include', signal:AbortSignal.timeout(20000), redirect:'error'})
        .then(response => {if (!response.ok) throw new Error(__t("Не удалось получить защитный токен"));})
        .finally(() => {refreshingCsrf = null;});
    }
    await refreshingCsrf;
  }
  return async (action, args) => {
    const [method, path, body] = route(action, args);
    if (method === 'GET' && pending.has(path)) return pending.get(path);
    async function perform(retry = false) {
      const headers = {Accept:'application/json', Origin:ORIGIN, Referer:ORIGIN+'/', 'X-Requested-With':'XMLHttpRequest'};
      if (method !== 'GET') {
        let cookies = await session.cookies.get({url:ORIGIN, name:'XSRF-TOKEN'});
        if (retry || !cookies[0]) {await refreshCsrf(headers);cookies = await session.cookies.get({url:ORIGIN, name:'XSRF-TOKEN'});}
        if (!cookies[0]) throw new Error(__t("Войдите в аккаунт APEX"));
        headers['X-XSRF-TOKEN'] = decodeURIComponent(cookies[0].value);
        if(!(body instanceof FormData)) headers['Content-Type'] = 'application/json';
      }
      const response = await session.fetch(ORIGIN + path, {method, headers, credentials:'include', signal:AbortSignal.timeout(20000), body:body instanceof FormData?body:body?JSON.stringify(body):undefined, redirect:'error'}).catch(cause=>{const error=new Error(__t("Не удалось связаться с сайтом APEX. Проверьте подключение и попробуйте ещё раз."));error.code='APEX_NETWORK';error.cause=cause;error.stack+='\nCaused by: '+String(cause?.stack||cause);throw error;});
      if (response.status === 419 && method !== 'GET' && !retry) return perform(true);
      if(action==='chatImage' && response.ok){
        const type=response.headers.get('content-type')?.split(';')[0]
        if(!['image/png','image/jpeg','image/webp','image/gif'].includes(type)) throw Error('Unsupported image')
        return 'data:'+type+';base64,'+Buffer.from(await response.arrayBuffer()).toString('base64')
      }
      const data = await response.json().catch(() => ({}));
      if (!response.ok) {const error=new Error(response.status===401?__t("Войдите в аккаунт APEX"):data.message||__t("Ошибка сайта ({0})",[response.status]));error.message=__t(error.message);error.status=response.status;throw error;}
      return data;
    }
    const result = perform();
    if (method !== 'GET') return result;
    const shared = result.finally(() => pending.delete(path));
    pending.set(path, shared);
    return shared;
  };
}

function summarizeConversation(c, me) {
  const other = (c.users || []).find(u => u.id !== me);
  return { id: c.id, title: c.title || c.clan?.name || other?.username || __t("Диалог"), unread: c.unread_count || 0,
    preview: c.last_message?.body || (c.last_message ? __t("Вложение") : ''), users: c.users || [] };
}
async function authorizeBroadcast(session,socketId,userId){
 if(typeof socketId!=='string'||!/^\d+\.\d+$/.test(socketId)||!Number.isSafeInteger(userId)||userId<1)throw new Error(__t("Некорректная подписка"));
 const headers={Accept:'application/json',Origin:ORIGIN,Referer:ORIGIN+'/', 'X-Requested-With':'XMLHttpRequest'};
 await session.fetch(ORIGIN+'/sanctum/csrf-cookie',{headers,credentials:'include',redirect:'error'});
 const cookies=await session.cookies.get({url:ORIGIN,name:'XSRF-TOKEN'});if(!cookies[0])throw new Error(__t("Войдите в APEX"));
 headers['X-XSRF-TOKEN']=decodeURIComponent(cookies[0].value);headers['Content-Type']='application/json';
 const response=await session.fetch(ORIGIN+'/broadcasting/auth',{method:'POST',headers,credentials:'include',redirect:'error',signal:AbortSignal.timeout(15000),body:JSON.stringify({socket_id:socketId,channel_name:`private-App.Models.User.${userId}`})});
 if(!response.ok)throw new Error(__t("Не удалось подписаться на уведомления"));return response.json();
}
module.exports = { authorizeBroadcast, ORIGIN, route, createSocial, summarizeConversation };
