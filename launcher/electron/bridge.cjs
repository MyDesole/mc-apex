const {t:__t}=require('./i18n.cjs');
const http = require('node:http');
const { clientPreferences } = require('./settings.cjs');
const { randomBytes, timingSafeEqual } = require('node:crypto');
async function createBridge(call, getSettings, updatePreferences, notificationHub, clientRuntime) {
  const token = randomBytes(32).toString('hex');
  let busy = 0;
  let sent = [];
  const server = http.createServer(async (req, res) => {
    res.setHeader('Cache-Control', 'no-store');
    res.setHeader('Content-Type', 'application/json; charset=utf-8');
    const reject = (status, error) => { res.writeHead(status); res.end(JSON.stringify({ error })); };
    const provided = req.headers.authorization || '';
    const expected = 'Bearer ' + token;
    if (req.headers.origin || !/^127\.0\.0\.1:\d+$/.test(req.headers.host || '') || !/^Bearer [a-f0-9]{64}$/.test(provided) || !timingSafeEqual(Buffer.from(provided), Buffer.from(expected))) return reject(403, __t("Доступ запрещён"));
    if (req.method !== 'POST' || req.url !== '/rpc') return reject(404, __t("Не найдено"));
    if (busy >= 4) return reject(429, __t("Слишком много запросов"));
    busy++;
    try {
      let body = '';
      for await (const chunk of req) {
        body += chunk;
        if (Buffer.byteLength(body) > 500000) { reject(413, __t("Слишком большой запрос")); return; }
      }
      const input = JSON.parse(body);
      if (!['workshopModels','cosmetics','cosmeticPurchase','cosmeticEquip','clientHeartbeat','clientPlayers','account', 'friends', 'conversations', 'history', 'send', 'direct', 'openMessenger', 'settings', 'clientPreferences', 'updateClientPreferences', 'notificationEvents','clientTool','clientEvents','modeChanged','frameReport','saveClip','autoClip','musicStatus','musicControl','musicSelect','musicOpen','invite','invites','acceptInvite','matches'].includes(input.action)) return reject(403, __t("Недоступная операция"));
      if(Buffer.byteLength(body)>16000)return reject(413,__t("Слишком большой запрос"));
      if (input.action === 'send') {
        sent = sent.filter(t => Date.now() - t < 60000);
        if (sent.length >= 15) return reject(429, __t("Подождите перед отправкой"));
        sent.push(Date.now());
      }
      let result;
      if(['clientTool','clientEvents','modeChanged','frameReport','saveClip','autoClip','musicStatus','musicControl','musicSelect','musicOpen'].includes(input.action)){if(!clientRuntime)return reject(403,__t("Клиент недоступен"));result=await clientRuntime.rpc(input.action,input.args);}
      else if(input.action==='notificationEvents'){if(!notificationHub)return reject(403,__t("Уведомления недоступны"));const after=input.args?.after??0;if(!Number.isSafeInteger(after)||after<0)return reject(400,__t("Некорректный курсор"));result=notificationHub.snapshot(after);}
      else if(input.action==='settings') result=getSettings().hud;
      else if(input.action==='clientPreferences') result=clientPreferences(getSettings());
      else if(input.action==='updateClientPreferences') { if(!updatePreferences)return reject(403,__t("Изменение настроек недоступно")); result=clientPreferences(await updatePreferences(input.args)); }
      else result=await call(input.action,input.args);
      res.end(JSON.stringify(result));
    } catch (e) { if (!res.headersSent) reject(400, e.message); }
    finally { busy--; }
  });
  server.requestTimeout = 15000;
  server.headersTimeout = 10000;
  await new Promise((resolve, reject) => { server.once('error', reject); server.listen(0, '127.0.0.1', resolve); });
  return { port: server.address().port, token, close: () => server.close() };
}
module.exports = { createBridge };
