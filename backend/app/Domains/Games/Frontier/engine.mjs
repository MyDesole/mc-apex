import {readFileSync} from 'node:fs';
import {factions,neutral,colors,finds,sites,links,patrons,prizes,supply,defense,approach,opponentPlan} from '../../../../../frontend/src/game/frontier/rules.mjs';

const input=JSON.parse(readFileSync(0,'utf8'));
const actor=input.actor?.id==null?null:String(input.actor.id);
const selected=input.command?.target;
function initial(week=0){
  return {
    week,day:0,results:[],acted:{},squads:[],memberships:{},people:{},operations:[],orders:[],intel:[],
    packs:{},discovered:{},sponsors:{},score:[0,0,0],report:[],finished:false,nextOp:1,nextOrder:1,streak:0,
    sectors:sites.map(p=>({owner:week===1&&p.id===7?1:week===1&&p.id===9?2:p.owner,fort:false,squad:null,cut:0}))
  };
}
let state=input.state??initial();
for(const key of ['people','memberships','acted','packs','discovered','sponsors']){
  state[key]=Object.assign(Object.create(null),state[key]);
}
for(const who of Object.keys(state.packs))state.packs[who]={...state.packs[who]};
if(actor!==null){
  state.people[actor]=input.actor.name;
  state.packs[actor]??={};
}
const squad=id=>state.squads.find(group=>group.id===id);
const people=state.people;
const faction=id=>factions[id]??neutral;
const membership=who=>state.memberships[who]??null;
const operationAt=target=>state.operations.find(op=>op.target===target);
const operationById=id=>state.operations.find(op=>op.id===id);
const insideOp=op=>op!=null&&(op.creator===actor||membership(actor)===op.squad||state.orders.some(o=>o.op===op.id&&o.actor===actor));
const visibleOp=op=>op.open||insideOp(op);
const canOrder=()=>!input.upcoming&&!state.finished&&state.orders.filter(order=>order.actor===actor).length<3;
  function moves(orders,sectors,network,getIntel,packs) {
    const used=new Set();
    return orders.map(order=>{
      const path=approach(order.target,0,sectors,network,used);
      if(!path)return {...order,blocked:true};
      used.add(path.source);
      const recon=getIntel(order);
      const terrain=sites[order.target].terrain, offer=operationById(order.op)?.offer;
      const offered=offer&&finds[offer.key].terrain===terrain&&packs[offer.from][offer.key]==='ready';
      const item=offered?offer.key:Object.keys(finds).find(key=>packs[order.actor][key]==='ready'&&finds[key].terrain===terrain&&
        !state.operations.some(op=>op.offer?.key===key&&op.offer?.from===order.actor));
      const lender=offered?offer.from:null;
      if(item)packs[lender??order.actor][item]='used';
      return {...order,...path,owner:0,recon,item,lender,power:path.power+(recon?2:0)+(item?3:0)};
    });
  }
  const hasIntel=(entry,order)=>entry.actor===order.actor||(entry.squad!==null&&entry.squad===order.squad)||
    (order.op!=null&&(entry.op===order.op||entry.shared?.includes(order.op)));
  const marked=order=>state.intel.some(entry=>entry.target===order.target&&entry.until>=state.day&&hasIntel(entry,order));
  const ownEntry=target=>state.intel.find(entry=>entry.actor===actor&&entry.target===target&&entry.until>=state.day);
  const personalClaim=(target=selected)=>({kind:'claim',target,actor,squad:membership(actor)});
  function taskOrder(op,kind) {
    return {kind,target:kind==='fort'?op.fort:op.target,actor,squad:kind==='claim'?op.squad:membership(actor),memberSquad:membership(actor),op:op.id};
  }
  const nearby=(target,sectors)=>[target,...links[target],...links[target].flatMap(i=>links[i])].some(i=>sectors[i].owner===0);
  function forecast(extra) {
    const staged=state.sectors.map(p=>({...p}));
    state.orders.filter(o=>o.kind==='fort').forEach(o=>{staged[o.target].fort=true;});
    const orders=state.orders.filter(o=>o.kind==='claim');
    if(extra)orders.push(extra);
    const intel=order=>marked(order)||state.orders.some(o=>o.kind==='scout'&&o.target===order.target&&hasIntel(o,order));
    const packs=Object.fromEntries(Object.entries(state.packs).map(([who,pack])=>[who,{...pack}]));
    return moves(orders,staged,supply(staged),intel,packs);
  }
  function available(order,network,planned) {
    if(!canOrder()||order.target==null||state.orders.some(o=>o.kind===order.kind&&o.target===order.target))return false;
    const p=sites[order.target], sector=state.sectors[order.target];
    if(order.kind==='scout')return nearby(p.id,state.sectors)&&!marked(order);
    if(order.kind==='fort')return sector.owner===0&&!sector.fort&&network[p.id]!==undefined;
    return sector.owner!==0&&!p.base&&!(planned??forecast(order).at(-1)).blocked;
  }
  function resolve() {
    const events=[];
    const staged=state.sectors.map(p=>({...p}));
    for(const order of state.orders){
      const p=sites[order.target];
      if(order.kind==='fort'){
        staged[order.target].fort=true;
        events.push(p.name+' · укрепление готово');
      }
      if(order.kind==='scout'){
        state.intel.push({...order,until:state.day+1,shared:[]});
        events.push(p.name+' · цель отмечена до конца следующего дня');
        if(p.find&&!state.discovered[p.find]){
          state.discovered[p.find]=true;
          state.packs[order.actor][p.find]='ready';

        }
      }
    }
    const network=supply(staged);
    const ours=moves(state.orders.filter(o=>o.kind==='claim'),staged,network,marked,state.packs);
    for(const order of [...state.orders.filter(o=>o.kind!=='claim'),...ours.filter(o=>!o.blocked)]){
      state.acted[order.actor]=true;
    }
    const victories=new Set();
    const attacks=[...ours,...[1,2].map(owner=>opponentPlan(owner,staged,network)).filter(Boolean)];
    const next=staged.map(p=>({...p}));
    for(const o of ours.filter(o=>o.blocked))events.push(sites[o.target].name+' · отряд занят другим приказом');
    for(const target of new Set(attacks.filter(o=>!o.blocked).map(o=>o.target))){
      const ranked=attacks.filter(o=>o.target===target&&!o.blocked).sort((a,b)=>b.power-a.power);
      const best=ranked[0], p=sites[target], hold=defense(target,staged,network);
      const player=ranked.find(o=>o.owner===0);
      const effects=player?[player.recon?'разведка':null,player.flanking?'клещи':null,player.item?finds[player.item].name:null].filter(Boolean):[];
      if(best.power>hold&&best.power>(ranked[1]?.power??0)){
        next[target]={owner:best.owner,fort:false,squad:best.squad??null,cut:0};
        if(best.op!=null)victories.add(best.op);
        const winner=squad(best.squad)?.name??faction(best.owner).name;
        events.push(p.name+' · захват: '+winner+(effects.length?' · '+effects.join(' + '):''));
      }else if(player){
        events.push(p.name+' · захват сорвался · натиск '+player.power+', защита '+hold+(ranked.length>1?', точку оспаривал соперник':''));
      }
      if(player?.lender)events.push(people[player.lender]+' помог с находкой «'+finds[player.item].name+'»');
    }
    for(const op of state.operations){
      const orders=state.orders.filter(o=>o.op===op.id);
      const executed=orders.filter(o=>o.kind!=='claim'||ours.some(move=>move.op===op.id&&!move.blocked));
      if(!executed.length)continue;
      const contributions=executed.map(o=>people[o.actor]+' — '+({scout:'разведка',claim:'наступление',fort:'укрепление'})[o.kind]).join(' · ');
      events.push('Операция «'+sites[op.target].name+'» · '+(victories.has(op.id)?'выполнена':'итог задач')+': '+contributions);
      if(state.sponsors.challenge&&op.target===7&&victories.has(op.id)&&new Set(executed.map(o=>o.memberSquad).filter(id=>id!=null)).size>=2){
        state.sponsors.challenge.coalition=true;
        state.streak=0;
      }
    }
    const routed=supply(next);
    for(const p of sites){
      const sector=next[p.id];
      if(sector.owner<0||routed[p.id]!==undefined){sector.cut=0;continue;}
      sector.cut+=1;
      if(sector.cut===1&&sector.owner===0)events.push(p.name+' · снабжение прервано');
      if(sector.cut<2)continue;
      const relief=sector.owner===0?Object.keys(people).find(who=>state.packs[who].cache==='ready'&&membership(who)===sector.squad):undefined;
      if(relief){
        state.packs[relief].cache='used';
        sector.cut=1;
        events.push(p.name+' · аварийный паёк дал ещё день');
      }else{
        next[p.id]={owner:-1,squad:null,fort:false,cut:0};
        events.push(p.name+' · гарнизон ушёл из окружения');
      }
    }
    const points=[0,0,0];
    sites.forEach(p=>{
      const owner=next[p.id].owner;
      if(!p.base&&owner>=0&&routed[p.id]!==undefined)points[owner]+=p.points;
    });
    state.score=state.score.map((n,i)=>n+points[i]);
    state.streak=[7,11].every(i=>next[i].owner===0&&routed[i]!==undefined)?state.streak+1:0;
    if(state.sponsors.challenge?.coalition&&!state.sponsors.challenge.done&&state.streak>=2){
      state.sponsors.challenge.done=true;
      events.push('Контракт выполнен · знак «Связной»');
    }
    const leader=totals=>factions.filter((_,i)=>totals[i]===Math.max(...totals)).map(f=>f.name).join(' и ');
    if(state.day===6){
      state.finished=true;
      const winners=state.score.flatMap((score,owner)=>score===Math.max(...state.score)?[owner]:[]);
      const awarded=winners.includes(0)?Object.keys(people).filter(who=>state.acted[who]):[];
      state.results[state.week]={winners,awarded};
      events.unshift('Победители недели · '+leader(state.score));
      if(awarded.length)events.splice(1,0,'Награда «'+prizes[state.week].name+'» · '+awarded.map(who=>people[who]).join(', '));

      if(state.sponsors.cup)events.unshift('Воскресный кубок · '+leader(points));
    }else state.day+=1;
    state.sectors=next;
    state.orders=[];
    state.operations=[];
    state.intel=state.intel.filter(entry=>entry.until>=state.day);
    state.report=events.length?events:['Границы остались прежними.'];

  }

function advance(elapsed){
  while(state.week*7+state.day+Number(state.finished)<elapsed){
    if(state.finished){
      const next=initial(state.week+1);
      const permanent=['people','squads','memberships','results'];
      for(const field of permanent)next[field]=state[field];
      for(const who of Object.keys(state.people))next.packs[who]={};
      state=next;
    }
    resolve();
  }
  if(state.finished&&state.week===0&&input.week>=1){
    const next=initial(1);
    for(const field of ['people','squads','memberships','results'])next[field]=state[field];
    for(const who of Object.keys(state.people))next.packs[who]={};
    state=next;
  }
}
class RuleError extends Error {}
function requireRule(valid,message){
  if(!valid)throw new RuleError(message);
}
function command(action){
  requireRule(actor!==null&&!input.upcoming&&!state.finished,'Сейчас приказы не принимаются.');
  requireRule(action.week===state.week&&action.day===state.day,'День уже сменился. Проверьте обновлённую карту.');
  const network=supply(state.sectors);
  const op=operationAt(action.target);
  const kind=action.kind;
  switch(action.action){
    case 'order': {
      requireRule(['scout','claim','fort'].includes(kind),'Неизвестный приказ.');
      const current=action.operation?op:null;
      requireRule(action.operation?current&&visibleOp(current):!op||kind==='fort','У задачи другой доступ.');
      const order=current?taskOrder(current,kind):{...personalClaim(),kind};
      requireRule(available(order,network),'Задача уже занята или приказ недоступен.');
      state.orders.push({...order,id:state.nextOrder++});
      break;
    }
    case 'remove': {
      const index=state.orders.findIndex(o=>o.id===action.id&&o.actor===actor);
      requireRule(index>=0,'Этот приказ уже снят.');
      state.orders.splice(index,1);
      break;
    }
    case 'open': {
      const owner=membership(actor);
      requireRule(owner!==null&&!op&&available(personalClaim(),network),'Сначала вступите в сквад и выберите доступный для атаки район.');
      const fort=links[selected].find(target=>available({kind:'fort',target},network))??null;
      state.operations.push({id:state.nextOp++,target:selected,fort,squad:owner,creator:actor,open:action.open,notes:[],offer:null});
      break;
    }
    case 'close':
      requireRule(op?.creator===actor,'Операцию может отменить только автор.');
      state.operations=state.operations.filter(o=>o.id!==op.id);
      state.orders=state.orders.filter(o=>o.op!==op.id);
      break;
    case 'note':
      requireRule(op&&insideOp(op),'Сначала вступите в операцию.');
      op.notes=[...op.notes,{actor,text:action.text}].slice(-5);
      break;
    case 'share': {
      const entry=ownEntry(selected);
      requireRule(op&&insideOp(op)&&entry,'Сначала разведайте район.');
      if(!entry.shared.includes(op.id))entry.shared.push(op.id);
      break;
    }
    case 'offer':
      requireRule(op&&insideOp(op)&&!op.offer,'Операция уже получила находку или вам недоступна.');
      requireRule(state.packs[actor][kind]==='ready'&&finds[kind]?.terrain===sites[selected]?.terrain,'Находка недоступна.');
      requireRule(!state.operations.some(o=>o.offer?.from===actor&&o.offer.key===kind),'Находка уже выделена другой операции.');
      op.offer={from:actor,key:kind};
      break;
    case 'release':
      requireRule(op?.offer?.from===actor,'Эту находку оставил другой игрок.');
      op.offer=null;
      break;
    case 'create': {
      requireRule(!state.squads.some(s=>s.founder===actor),'Вы уже создали сквад.');
      requireRule(!state.squads.some(s=>s.name.toLocaleLowerCase('ru')===action.text.toLocaleLowerCase('ru')),'Сквад с таким названием уже есть.');
      requireRule(Object.hasOwn(colors,kind),'Цвет недоступен.');
      const id=(state.squads.at(-1)?.id??0)+1;
      state.squads.push({id,name:action.text,color:kind,founder:actor,members:[]});
      state.memberships[actor]=id;
      break;
    }
    case 'join':
      requireRule(Boolean(squad(action.id)),'Сквад не найден.');
      state.memberships[actor]=membership(actor)===action.id?null:action.id;
      break;
    case 'sponsor':
      requireRule(Object.hasOwn(patrons,kind)&&!state.sponsors[kind],'Это событие уже открыто или недоступно.');
      requireRule(input.funds>=patrons[kind].price,'Не хватает ApexCoin.');
      state.sponsors[kind]={done:false,actor};
      return patrons[kind].price;
  }
  return 0;
}

function view(funds){
  const privateOrders=state.orders.filter(o=>o.actor===actor||(o.op!=null&&insideOp(operationById(o.op))));
  const operations=state.operations.filter(visibleOp).map(op=>({
    ...op,notes:insideOp(op)?op.notes:[],offer:insideOp(op)?op.offer:null,inside:insideOp(op),
    tasks:state.orders.filter(o=>o.op===op.id).map(({kind,actor})=>({kind,actor}))
  }));
  const intel=state.intel.filter(entry=>hasIntel(entry,personalClaim(entry.target))||operations.some(op=>op.inside&&
    op.target===entry.target&&hasIntel(entry,taskOrder(op,'claim'))));
  const usablePacks={[actor]:state.packs[actor]??{}};
  for(const op of operations)if(op.offer)usablePacks[op.offer.from]={...usablePacks[op.offer.from],[op.offer.key]:state.packs[op.offer.from][op.offer.key]};
  return {
    ...state,people:state.people,orders:privateOrders,operations,intel,packs:usablePacks,acted:{},
    results:state.results.map(r=>({...r,awarded:r.awarded.filter(who=>who===actor)})),
    funds,actor,upcoming:input.upcoming,closed:state.week===1&&state.finished
  };
}

advance(input.elapsed);
let charge=0,error=null;
if(input.command){
  try{charge=command(input.command);}
  catch(e){if(!(e instanceof RuleError))throw e;error=e.message;}
}
process.stdout.write(JSON.stringify({state,charge,error,view:actor===null?null:view(input.funds-charge)}));
