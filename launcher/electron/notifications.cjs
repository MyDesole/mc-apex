const {t:__t}=require('./i18n.cjs');
const {createHash}=require('node:crypto');
const CONFIG=require('../resources/client/realtime.json');
function clean(value,max){return typeof value==='string'?value.replace(/[\x00-\x08\x0b\x0c\x0e-\x1f]/g,'').slice(0,max):'';}
function sitePath(value){try{const u=new URL(value||'/notifications','https://mc-apex.ru');return u.origin==='https://mc-apex.ru'&&!u.username&&!u.password?u.pathname+u.search:'/notifications'}catch{return'/notifications'}}
function normalizeNotification(row){const data=row?.data&&typeof row.data==='object'?row.data:row||{};return{id:clean(row?.id||data.id,100),type:clean(data.type||'notification',80),title:clean(data.title||data.from||__t("Уведомление APEX"),140),body:clean(data.body||data.message||data.text||'',700),url:sitePath(data.url||data.link),read_at:row?.read_at||null,created_at:row?.created_at||new Date().toISOString()};}
class NotificationHub{
 constructor({call,authorize,emit,WebSocketImpl=WebSocket,setTimer=setTimeout,clearTimer=clearTimeout}){this.call=call;this.authorize=authorize;this.emit=emit;this.WS=WebSocketImpl;this.setTimer=setTimer;this.clearTimer=clearTimer;this.userId=null;this.generation=0;this.socket=null;this.items=[];this.events=[];this.sequence=0;this.known=new Set();this.fingerprints=new Map();this.unread=0;this.connected=false;this.retries=0;this.timers={};}
 snapshot(after=0){return{notifications:this.items,unread_count:this.unread,connected:this.connected,cursor:this.sequence,events:this.events.filter(e=>e.sequence>after)};}
 sendState(){this.emit({notification:null,notificationSequence:this.sequence,notificationSnapshot:this.snapshot(),notificationChanged:Date.now()});}
 timer(key,fn,ms){this.clearTimer(this.timers[key]);this.timers[key]=this.setTimer(fn,ms);this.timers[key]?.unref?.();}
 stop(){this.generation++;for(const t of Object.values(this.timers))this.clearTimer(t);this.timers={};if(this.socket){try{this.socket.close()}catch{}}this.socket=null;this.userId=null;this.connected=false;this.items=[];this.events=[];this.sequence=0;this.known.clear();this.fingerprints.clear();this.unread=0;this.sendState();}
 async start(userId){if(!Number.isSafeInteger(userId)||userId<1)return this.stop();if(this.userId===userId)return;this.stop();this.userId=userId;const epoch=this.generation;await this.refresh(true,epoch);if(epoch!==this.generation)return;this.connect(epoch);this.poll(epoch);}
 async refresh(baseline=false,epoch=this.generation){try{const response=await this.call('notifications');if(epoch!==this.generation||!this.userId)return;const incoming=(response.notifications?.data||[]).map(normalizeNotification);if(!baseline){for(const item of [...incoming].reverse())if(item.id&&!this.known.has(item.id)&&!item.read_at)this.accept(item,false)}for(const item of incoming)if(item.id)this.known.add(item.id);this.items=incoming;this.unread=Number(response.unread_count)||0;this.prune();this.sendState();}catch{} }
 prune(){if(this.known.size>1000)this.known=new Set([...this.known].slice(-500));const now=Date.now();for(const[k,v]of this.fingerprints)if(now-v>60000)this.fingerprints.delete(k);}
 accept(raw,refresh=true){if(!this.userId)return;const item=normalizeNotification(raw);if(item.id&&this.known.has(item.id))return;const key=createHash('sha256').update(JSON.stringify([item.type,item.title,item.body,item.url])).digest('hex');if(Date.now()-(this.fingerprints.get(key)||0)<3500){if(item.id)this.known.add(item.id);return}this.fingerprints.set(key,Date.now());if(item.id)this.known.add(item.id);this.sequence++;this.events.push({sequence:this.sequence,...item});this.events=this.events.slice(-100);this.items=[item,...this.items].slice(0,40);this.unread++;this.prune();this.emit({notification:item,notificationSequence:this.sequence,notificationSnapshot:this.snapshot()});if(refresh)this.timer('refresh',()=>this.refresh(),1200);}
 poll(epoch){this.timer('poll',async()=>{if(epoch!==this.generation||!this.userId)return;await this.refresh(false,epoch);this.poll(epoch)},this.connected?60000:10000);}
 connect(epoch){if(epoch!==this.generation||!this.userId)return;const socket=new this.WS(`wss://${CONFIG.host}:${CONFIG.port}/app/${CONFIG.key}?protocol=7&client=apex-launcher&version=0.4.0&flash=false`);this.socket=socket;
  const send=(event,data)=>{if(this.socket===socket&&socket.readyState===1)socket.send(JSON.stringify({event,data}))};
  this.timer('connect',()=>{if(!this.connected)socket.close()},20000);
  socket.addEventListener('message',async event=>{if(epoch!==this.generation||this.socket!==socket)return;try{const packet=JSON.parse(String(event.data));const data=typeof packet.data==='string'?JSON.parse(packet.data):packet.data;
   if(packet.event==='pusher:connection_established'){const auth=await this.authorize(data.socket_id,this.userId);if(epoch!==this.generation||this.socket!==socket)return;send('pusher:subscribe',{channel:`private-App.Models.User.${this.userId}`,auth:auth.auth});this.timer('ping',()=>send('pusher:ping',{}),25000);}
   else if(packet.event==='pusher_internal:subscription_succeeded'){this.connected=true;this.retries=0;this.clearTimer(this.timers.connect);this.sendState();this.refresh(false,epoch);}
   else if(packet.event==='notification.created'&&packet.channel===`private-App.Models.User.${this.userId}`)this.accept(data);
   else if(packet.event==='pusher:ping')send('pusher:pong',{});
   else if(packet.event==='pusher:pong')this.timer('ping',()=>{send('pusher:ping',{});this.timer('pong',()=>socket.close(),15000)},25000);
   if(packet.event==='pusher:pong')this.clearTimer(this.timers.pong);
  }catch{socket.close()}});
  socket.addEventListener('close',()=>{if(epoch!==this.generation||this.socket!==socket)return;this.connected=false;this.sendState();this.timer('reconnect',()=>this.connect(epoch),Math.min(30000,1500*Math.pow(2,this.retries++)));});socket.addEventListener('error',()=>socket.close());
 }
 async read(id){if(!/^[a-zA-Z0-9-]{1,100}$/.test(id))throw new Error(__t("Некорректное уведомление"));await this.call('notificationRead',{id});await this.refresh();}
}
module.exports={NotificationHub,normalizeNotification,sitePath};
