import {api} from '@/services/core/api.js';
import {factions,neutral,colors,finds,sites,links,roads,weekdays,orderNames,patrons,prizes,supply,defense,approach} from './rules.mjs';

export function mountFrontier(root){
  const $=selector=>root.querySelector(selector);
  const $$=selector=>[...root.querySelectorAll(selector)];
  let state=null, selected=7, tab='map', showSupply=false, actor=null, prizeWeek=0, people={};
  let busy=false, latestRequest=0, disposed=false;
  const squad=id=>state.squads.find(group=>group.id===id);
  const membership=who=>state.memberships[who]??null;
  const personalOrders=()=>state.orders.filter(order=>order.actor===actor);
  const canOrder=()=>!busy&&!state.upcoming&&!state.finished&&personalOrders().length<3;
  const operationAt=target=>state.operations.find(op=>op.target===target);
  const operationById=id=>state.operations.find(op=>op.id===id);
  const insideOp=op=>op?.inside===true;
  const visibleOp=()=>true;
  const faction=id=>factions[id]??neutral;
  const tint=sector=>colors[squad(sector.squad)?.color]??faction(sector.owner);
  const format=n=>new Intl.NumberFormat('ru-RU').format(n);
  const safe=value=>String(value??'').replace(/[&<>"']/g,char=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'})[char]);
  const save=()=>{};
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
  const ctx=$('canvas').getContext('2d'), w=840, h=510;
  const terrain=new Path2D();
  const elevation=(x,y)=>
    .7*Math.sin(x/w*7+y/h*3)+.54*Math.cos(y/h*8-x/w*2)+.18*Math.cos(x/w*29+y/h*15)+.07*Math.sin(y/h*35+x/w*25);
  for(let y=0;y<h;y+=6)for(let x=0;x<w;x+=6){
    const corners=[[x,y],[x+6,y],[x+6,y+6],[x,y+6]], values=corners.map(([a,b])=>elevation(a,b));
    for(let k=Math.ceil(Math.min(...values)*9);k<=Math.floor(Math.max(...values)*9);k++){
      const threshold=k/9, hits=[];
      for(let i=0;i<4;i++){
        const j=(i+1)%4, a=values[i],b=values[j];
        if((a>=threshold)===(b>=threshold))continue;
        const t=(threshold-a)/(b-a);
        hits.push([corners[i][0]+(corners[j][0]-corners[i][0])*t,corners[i][1]+(corners[j][1]-corners[i][1])*t]);
      }
      for(let i=0;i+1<hits.length;i+=2){terrain.moveTo(...hits[i]);terrain.lineTo(...hits[i+1]);}
    }
  }
  const tiles=[];
  for(let y=0;y<h;y+=3)for(let x=0;x<w;x+=3){
    const u=x/w*100,v=y/h*100,dx=2.2*Math.sin(v*.24)+1.4*Math.cos(u*.28+v*.26),dy=2.3*Math.cos(u*.25)+1.1*Math.sin(u*.39-v*.23);
    let id=0,first=Infinity,second=Infinity;
    for(const p of sites){
      const d=(u+dx-p.x)**2+1.6*(v+dy-p.y)**2;
      if(d<first){second=first;first=d;id=p.id;}else if(d<second)second=d;
    }
    tiles.push({x,y,id,border:second-first<7});
  }
  function stroke(a,b,color,width,dash=[],arrow=false) {
    const p=sites[a],q=sites[b],x=p.x*w/100,y=p.y*h/100,ex=q.x*w/100,ey=q.y*h/100;
    ctx.beginPath();ctx.setLineDash(dash);ctx.strokeStyle=color;ctx.lineWidth=width;ctx.moveTo(x,y);ctx.lineTo(ex,ey);ctx.stroke();
    if(!arrow)return;
    const angle=Math.atan2(ey-y,ex-x),mx=(x+ex)/2,my=(y+ey)/2;
    ctx.beginPath();ctx.moveTo(mx,my);
    ctx.lineTo(mx-12*Math.cos(angle-.46),my-12*Math.sin(angle-.46));
    ctx.lineTo(mx-12*Math.cos(angle+.46),my-12*Math.sin(angle+.46));
    ctx.closePath();ctx.fillStyle=color;ctx.fill();
  }
  function draw(network,planned) {
    const paint=state.sectors.map((p,i)=>showSupply?(p.owner<0?'#455054':network[i]!==undefined?'#41605c':'#77564f'):tint(p).fill);
    for(const t of tiles){ctx.fillStyle=t.border?'#748079':paint[t.id];ctx.fillRect(t.x,t.y,3,3);}
    ctx.setLineDash([]);ctx.strokeStyle='#e2e2cf31';ctx.lineWidth=1;ctx.stroke(terrain);
    for(const [a,b] of roads){
      const connected=network[a]===b||network[b]===a;
      stroke(a,b,connected&&showSupply?'#e1e9c6':'#e0ddca80',connected&&showSupply?3:1.15,connected?[]:[4,4]);
    }
    for(const order of planned.filter(o=>!o.blocked))stroke(order.source,order.target,'#ffe4b9',3,[],true);
    ctx.setLineDash([]);
  }

  const markers=sites.map(p=>{
    const btn=document.createElement('button');
    btn.className='af-marker cursor-interaction';
    btn.type='button';
    btn.dataset.site=p.id;
    btn.style.left=p.x+'%';
    btn.style.top=p.y+'%';
    if(p.base)btn.dataset.hq='';
    btn.innerHTML='<i aria-hidden="true"></i><b>'+p.name+'</b>';
    btn.addEventListener('click',()=>{selected=p.id;$('[data-operation]').open=Boolean(operationAt(p.id));render();save();});
    $('[data-markers]').append(btn);
    return btn;
  });
  function regionInfo(network,planned) {
    const p=sites[selected],s=state.sectors[selected],own=s.owner===0;
    const op=operationAt(p.id), scope=op&&insideOp(op)?taskOrder(op,'claim'):personalClaim();
    const claim=planned.find(o=>o.target===selected&&(o.actor===actor||o.op===scope.op&&scope.op!=null));
    const prediction=!own&&!p.base?(claim??forecast(scope).at(-1)):null;
    const scoutable=available({...scope,kind:'scout'},network);
    const open=canOrder();
    const lore=p.find&&!state.discovered[p.find]?'Есть след находки.':'';
    const meta=[squad(s.squad)?.name??faction(s.owner).name,p.terrain,p.base?'Штаб':p.points+' очк./день'].join(' · ');
    $('[data-place]').textContent=p.name;
    $('[data-owner]').textContent=meta;
    $('[data-owner]').style.color=tint(s).color;
    const stats=[];
    if(own&&network[selected]===undefined)stats.push('<p><b>В окружении.</b> Осталось дней: '+(2-s.cut)+'.</p>');
    else if(own&&s.fort)stats.push('<p>Укреплённый район поддерживает соседей.</p>');
    else if(p.base)stats.push('<p>Штаб снабжает соединённые с ним районы.</p>');
    if(lore)stats.push('<p>'+lore+'</p>');
    if(!op&&prediction&&!prediction.blocked){
      const combos=[prediction.recon?'Разведка':null,prediction.flanking?'Клещи':null,prediction.item?finds[prediction.item].name:null].filter(Boolean);
      const observed=marked(scope);
      stats.push('<p><b>Натиск '+prediction.power+'</b> · '+(observed?'защита '+defense(selected,state.sectors,network):'защита неизвестна')+'</p>');
      if(combos.length)stats.push('<p>'+combos.join(' + ')+'</p>');
      else if(scoutable)stats.push('<p>Разведка перед захватом даст +2.</p>');
    }else if(!op&&!own&&!p.base)stats.push('<p>Нужен свободный отряд на соседней дороге.</p>');
    if(!stats.length&&!op)stats.push('<p>Удерживает путь снабжения.</p>');
    $('[data-status]').innerHTML=stats.join('');
    $('[data-status]').hidden=!stats.length;
    $('.af-actions').hidden=Boolean(op);
    const locks=Boolean(op);
    $('[data-order=scout]').disabled=locks||!scoutable;
    $('[data-order=claim]').disabled=locks||!available(personalClaim(),network,prediction);
    $('[data-order=fort]').disabled=!available({...personalClaim(),kind:'fort'},network);
    const recommendScout=!locks&&open&&scoutable&&(lore||(!claim&&prediction&&!prediction.blocked&&!prediction.recon));
    $('[data-order=scout]').classList.toggle('af-primary',Boolean(recommendScout));
    $('[data-order=claim]').classList.toggle('af-primary',!recommendScout&&!own);
    $('[data-order=fort]').classList.toggle('af-primary',own&&!recommendScout);
  }
  function operationUI(network) {
    const panel=$('[data-operation]'), op=operationAt(selected), p=sites[selected];
    const body=$('[data-operation-body]');
    const canStart=!state.finished&&!state.upcoming&&membership(actor)!=null&&available(personalClaim(),network);
    panel.hidden=op?!visibleOp(op):!canStart;
    if(panel.hidden){body.replaceChildren();return;}
    if(!op){
      $('[data-operation-title]').textContent='Создать операцию';
      body.innerHTML='<form data-open-op><label><span>Доступ</span><select name="access"><option value="allies">Все союзники</option><option value="squad">Только сквад</option></select></label><button class="af-primary" type="submit">Открыть задачи</button></form>';
      return;
    }
    const tasks=['scout','claim',...(op.fort==null?[]:['fort'])];
    const assigned=op.tasks;
    const insider=insideOp(op);
    $('[data-operation-title]').textContent='Операция · '+assigned.length+'/'+tasks.length+' задач';
    const attack=state.orders.find(o=>o.kind==='claim'&&o.op===op.id)??taskOrder(op,'claim');
    const known=insider&&marked(attack);
    const projected=insider&&(assigned.some(o=>o.kind==='claim')?forecast().find(o=>o.op===op.id):forecast(attack).at(-1));
    const ownIntel=ownEntry(p.id);
    const item=Object.keys(finds).find(key=>state.packs[actor][key]==='ready'&&finds[key].terrain===p.terrain&&
      !state.operations.some(o=>o.offer?.from===actor&&o.offer.key===key));
    body.innerHTML='<p><b>'+safe(squad(op.squad).name)+'</b> · '+(op.open?'Задачи открыты союзникам':'Задачи только для сквада')+'</p>'+
      tasks.map(kind=>{
        const order=taskOrder(op,kind), taken=assigned.find(o=>o.kind===kind);
        const label=orderNames[kind]+' '+sites[order.target].name;
        const lead=kind==='claim'&&assigned.some(o=>o.kind==='scout');
        const btn=taken?(taken.actor===actor?'<button data-drop-task="'+kind+'" aria-label="Снять задачу «'+label+'»">Снять</button>':''):
          '<button '+(lead?'class="af-primary" ':'')+'data-take-task="'+kind+'" aria-label="Взять задачу «'+label+'»" '+(!available(order,network)?'disabled':'')+'>Взять</button>';
        return '<div class="af-task"><div><b>'+label+'</b><small>'+safe(taken?people[taken.actor]:'Свободно')+'</small></div>'+btn+'</div>';
      }).join('')+
      (projected&&!projected.blocked?'<p>Натиск '+projected.power+' · '+(known?'защита '+defense(p.id,state.sectors,network):'защита пока неизвестна')+'</p>':'')+
      (ownIntel&&insider&&ownIntel.op!==op.id&&!ownIntel.shared.includes(op.id)?'<button data-share-intel>Передать донесение</button>':'')+
      (op.offer&&insider?'<p>'+safe(people[op.offer.from])+' выделил «'+finds[op.offer.key].name+'».</p>'+
        (op.offer.from===actor?'<button data-release-item>Отозвать находку</button>':''):
        item&&insider?'<button data-offer-item="'+item+'">Выделить «'+finds[item].name+'»</button>':'')+
      (insider?'<details><summary>Заметки'+(op.notes.length?' · '+op.notes.length:'')+'</summary><div class="af-note-box">'+op.notes.map(note=>'<p><b>'+safe(people[note.actor])+'</b> '+safe(note.text)+'</p>').join('')+
        '<form data-note><input name="note" aria-label="Заметка для операции" maxlength="120" required placeholder="Заметка для операции"><button type="submit">Добавить</button></form></div></details>':'')+
      (op.creator===actor?'<button data-cancel-op>Отменить операцию</button>':'');
  }
  function row(title,body,button=''){
    return '<div class="af-row"><div><h3>'+title+'</h3><p>'+body+'</p></div>'+button+'</div>';
  }
  function otherPanels() {
    $('[data-roster]').innerHTML=state.squads.map(s=>{
      const title='<span class="af-swatch" style="--region:'+colors[s.color].color+'"></span>'+safe(s.name);
      const members=[...s.members,...Object.keys(people).filter(who=>membership(who)===s.id).map(who=>people[who])].map(safe).join(', ');
      const count=state.sectors.filter(p=>p.squad===s.id).length;
      return row(title,count+' на карте · '+(members||'Открыт для вступления'),'<button data-join="'+s.id+'">'+(s.id===membership(actor)?'Выйти':'Вступить')+'</button>');
    }).join('');
    const picker=$('[data-create] select'), prior=picker.value;
    const available=Object.keys(colors);
    picker.replaceChildren(...available.map(key=>new Option(colors[key].name,key)));
    if(available.includes(prior))picker.value=prior;
    $('[data-create] button').disabled=!available.length;
    $('[data-form-status]').textContent=available.length?'':'Все цвета в этой партии заняты.';
    const discovered=Object.keys(state.packs[actor]);
    $('[data-findings]').innerHTML=discovered.length?discovered.map(key=>
      row(finds[key].name,finds[key].description+' '+(state.packs[actor][key]==='used'?'Использовано.':
        state.operations.some(o=>o.offer?.from===actor&&o.offer.key===key)?'Выделено операции.':'Сработает автоматически.'))
    ).join(''):'<p>Ищи следы на карте и отправляй разведку.</p>';
    $('[data-patrons]').innerHTML='<p>'+format(state.funds)+' ₳</p>'+
      Object.entries(patrons).map(([key,p])=>row(p.title,p.body+(state.sponsors[key]?.done?' Контракт выполнен.':'')+(state.sponsors[key]?(' Спонсор — '+safe(people[state.sponsors[key].actor])+'.'):''),
        '<button data-patron="'+key+'" '+(state.sponsors[key]||state.funds<p.price||state.finished||state.upcoming?'disabled':'')+'>'+(state.sponsors[key]?'Открыто':format(p.price)+' ₳')+'</button>'
      )).join('');
    const visible=state.operations.filter(visibleOp);
    $('[data-op-list]').innerHTML=visible.length?visible.map(op=>{
      const count=op.tasks.length;
      return row(sites[op.target].name,safe(squad(op.squad).name)+' · '+count+'/'+(op.fort==null?2:3)+' задач · '+(op.open?'Все союзники':'Только сквад'),
        '<button data-open-region="'+op.target+'">На карту</button>');
    }).join(''):'<p>Доступных операций сегодня нет. Участник сквада может открыть задачи из района на карте.</p>';
  }
  const canSeeOrder=()=>true;
  const prizeCanvas=$('[data-prize-art]');
  function drawPrize(week) {
    const art=prizeCanvas.getContext('2d');
    const rect=(color,x,y,a,b)=>{art.fillStyle=color;art.fillRect(x,y,a,b);};
    const polygon=(color,points)=>{
      art.beginPath();
      points.forEach(([x,y],i)=>i?art.lineTo(x,y):art.moveTo(x,y));
      art.closePath();art.fillStyle=color;art.fill();
    };
    const edge=(x,y,a,b,color,width)=>{
      art.beginPath();art.moveTo(x,y);art.lineTo(a,b);art.strokeStyle=color;art.lineWidth=width;art.stroke();
    };
    rect(week===0?'#252d30':'#333b34',0,0,460,230);
    for(let i=0;i<420;i++){
      const x=(i*93+11*i*i)%459,y=(i*57+3*i*i)%229;
      rect(i%3?'#d8c69b10':'#061c301c',x,y,i%2?1:2,1);
    }
    if(week===0){
      rect('#171f24',26,44,408,143);
      rect('#a8906b',36,53,388,125);
      rect('#313f42',38,55,384,121);
      polygon('#3b4b4d',[[39,147],[116,73],[183,129],[274,63],[422,149],[422,175],[39,175]]);
      polygon('#283435',[[39,167],[131,99],[221,148],[292,94],[422,157],[422,175],[39,175]]);
      for(const x of [324,347,370,393])edge(x-49,175,x+27,55,'#8c77502c',10);
      const shield=(color,x,y,size)=>polygon(color,[[x,y],[x+size,y],[x+size,y+size*.7],[x+size*.5,y+size],[x,y+size*.7]]);
      shield('#151d22',63,65,112);
      shield('#c2a277',68,69,102);
      shield('#514c40',72,73,94);
      shield('#29373a',78,79,82);
      polygon('#e1c393',[[88,121],[118,98],[149,121],[149,132],[118,109],[88,132]]);
      polygon('#b99b6f',[[93,137],[118,118],[144,137],[144,146],[118,127],[93,146]]);
      edge(204,144,394,144,'#bc9e72',1);
      art.fillStyle='#eee0c8';art.font='700 25px system-ui';art.fillText('Командир',202,124);
      prizeCanvas.setAttribute('aria-label','Набор Командир: бронзовая рамка с шевроном и горное знамя');
    }else{
      polygon('#414c3d',[[0,186],[90,163],[171,171],[270,157],[360,166],[460,150],[460,230],[0,230]]);
      rect('#262e2a',99,181,261,8);rect('#28322b',126,189,208,6);
      rect('#1f2926',127,131,199,49);rect('#1f2926',137,122,177,62);
      rect('#48534b',136,134,182,41);rect('#2f3932',145,141,166,21);
      for(const x of [153,182,211,240,269,298]){
        rect('#68736a',x,148,17,17);rect('#39463f',x+4,151,9,10);
      }
      polygon('#1f2824',[[130,136],[130,119],[153,95],[283,95],[316,121],[316,143],[139,143]]);
      polygon('#87916a',[[141,119],[161,101],[282,101],[307,121],[307,133],[141,133]]);
      rect('#596647',142,128,165,11);
      rect('#a4a977',159,103,116,8);rect('#aeb681',147,119,124,5);
      rect('#253128',173,77,104,35);rect('#253128',183,68,80,10);
      rect('#788761',179,81,93,26);rect('#a1ad7f',187,75,71,7);
      rect('#26312a',266,84,86,17);rect('#939d72',271,87,73,10);rect('#46513c',335,82,16,19);
      rect('#e7c995',195,92,9,8);rect('#e7c995',222,92,9,8);
      rect('#333d31',203,95,5,7);rect('#333d31',230,95,5,7);
      rect('#cfb78e',199,41,3,33);
      polygon('#dfa683',[[203,41],[229,41],[223,49],[230,57],[203,57]]);
      rect('#c2a16d',293,123,7,5);rect('#d5b584',305,125,4,7);
      for(const [x,y] of [[144,68],[309,58],[112,99],[342,117]]){rect('#ead29b',x,y-4,2,10);rect('#ead29b',x-4,y,10,2);}
      prizeCanvas.setAttribute('aria-label','Питомец Танк: маленький зелёный танк с глазами и персиковым флажком');
    }
  }
  function renderPrizes() {
    const reward=prizes[prizeWeek], result=state.results[prizeWeek];
    $('[data-calendar]').innerHTML=prizes.map((p,week)=>{
      const outcome=state.results[week];
      const status=outcome?outcome.awarded.includes(actor)?'Приз получен':'Завершена':week===state.week&&!state.upcoming?'Идёт сейчас':'Предстоит';
      const weekdaysShort=['Пн','Вт','Ср','Чт','Пт','Сб'];
      const cells=weekdaysShort.map((day,i)=>{
        const past=Boolean(outcome)||week===state.week&&i<state.day;
        const current=!state.upcoming&&!outcome&&week===state.week&&i===state.day;
        return '<span class="af-date '+(past?'af-past':'')+'" '+(current?'aria-current="date"':'')+'>'+day+'</span>';
      }).join('');
      return '<div class="af-week"><div><h3>Неделя '+(week+1)+'</h3><p>'+status+'</p></div><div class="af-days" aria-label="Неделя '+(week+1)+'">'+cells+
        '<button aria-label="Воскресный приз недели '+(week+1)+' — '+p.name+'" data-prize="'+week+'" aria-pressed="'+(week===prizeWeek)+'">Вс <span>'+p.calendar+'</span></button></div></div>';
    }).join('');
    $('[data-prize-kind]').textContent=reward.kind;
    $('[data-prize-name]').textContent=reward.name;
    $('[data-prize-summary]').textContent=reward.summary+' Только в «Войне за хребет».';
    $('[data-prize-status]').textContent=result
      ? result.awarded.includes(actor)?'Получено · '+people[actor]
        : result.winners.includes(0)?'Аметисты победили. У '+people[actor]+' за неделю нет исполненных приказов.'
        : 'Победители: '+result.winners.map(i=>factions[i].name).join(', ')
      : prizeWeek===state.week?'Финал в воскресенье':'Финал следующей недели';
    drawPrize(prizeWeek);
  }
  function render() {
    const network=supply(state.sectors), planned=forecast();
    $('[data-day]').textContent='Неделя '+(state.week+1)+' · '+(state.upcoming?'старт '+new Date(state.opensAt).toLocaleDateString('ru-RU',{timeZone:'Europe/Moscow'}):state.finished?'завершена':weekdays[state.day]+' · день '+(state.day+1)+' из 7');
    $('[data-turn]').textContent=state.closed?'Кампания завершена':state.finished?'Следующая неделя в понедельник':state.upcoming?'Старт в понедельник':'Расчёт в 21:00 МСК';
    $('[data-turn]').disabled=true;
    $('[data-ap]').textContent=people[actor]+' · '+(3-personalOrders().length)+'/3 приказа';
    $('[data-mapstatus]').textContent=squad(membership(actor))?.name??'Без сквада';
    $('[data-supply]').setAttribute('aria-pressed',String(showSupply));
    $$('[data-panel]').forEach(p=>{p.hidden=p.dataset.panel!==tab;});
    $$('[data-tab]').forEach(p=>p.setAttribute('aria-pressed',String(p.dataset.tab===tab)));
    draw(network,planned.filter(canSeeOrder));
    sites.forEach(p=>{
      const s=state.sectors[p.id], btn=markers[p.id];
      const trail=p.find&&!state.discovered[p.find];
      const op=operationAt(p.id), publicMark=op&&visibleOp(op);
      const queued=state.orders.filter(o=>o.target===p.id&&canSeeOrder(o)).length;
      const paint=showSupply?(s.owner<0?neutral.color:network[p.id]!==undefined?'#c5dfca':'#f1bcac'):tint(s).color;
      btn.style.setProperty('--region',paint);
      btn.setAttribute('aria-pressed',String(p.id===selected));
      btn.setAttribute('aria-label',[p.name,squad(s.squad)?.name??faction(s.owner).name,trail?'след находки':'',publicMark?'есть операция':'',queued?'приказов '+queued:''].filter(Boolean).join(', '));
      btn.firstChild.textContent=publicMark?'◎':queued?String(queued):p.base?'⌂':trail?'◇':s.fort?'▣':p.points>1?String(p.points):'·';
    });
    const keys=showSupply?[{name:'Со штабом',color:'#c5dfca'},{name:'В окружении',color:'#f1bcac'}]:
      [...factions.map((f,i)=>({...f,score:state.score[i]})),...state.squads.filter(s=>state.sectors.some(p=>p.squad===s.id)).map(s=>({name:s.name,color:colors[s.color].color}))];
    $('[data-legend]').innerHTML=keys.map(f=>'<span><span class="af-swatch" aria-hidden="true" style="--region:'+f.color+'"></span>'+safe(f.name)+(f.score!==undefined?' '+f.score:'')+'</span>').join('');
    regionInfo(network,planned);
    operationUI(network);
    const ownOrders=personalOrders();
    $('[data-plan]').innerHTML=ownOrders.length?ownOrders.map(o=>{
      const i=o.id;
      const move=planned.find(p=>p.target===o.target);
      const suffix=o.kind==='claim'?(move?.blocked?' · нет свободного отряда':move?' · '+sites[move.source].name+' →':''):'';
      const label=orderNames[o.kind]+suffix+' '+sites[o.target].name;
      return '<div class="af-order"><span>'+label+'</span><button data-remove="'+i+'" aria-label="Снять приказ '+label+'">Снять</button></div>';
    }).join(''):'<p>Приказов пока нет.</p>';
    $('[data-report-title]').textContent=state.finished?'Итоги недели':'Сводка'+(state.report.length?' · '+weekdays[state.day-1]:'');
    $('[data-report]').innerHTML=state.report.length?state.report.map(line=>'<p>'+safe(line)+'</p>').join(''):'<p>Первый расчёт ещё впереди.</p>';
    otherPanels();
    renderPrizes();
    $$('button,summary').forEach(el=>el.classList.add('cursor-interaction'));
  }
  function receive(next){
    if(!state)root.querySelectorAll('button').forEach(button=>button.disabled=false);
    const changed=!state||next.week!==state.week||next.finished!==state.finished;
    actor=next.actor;
    state=next;
    people=state.people;
    if(changed)prizeWeek=next.week;
    render();
  }

  async function load(){
    if(busy||disposed)return;
    const token=++latestRequest;
    try{
      const data=await api.get('/frontier');
      if(!disposed&&token===latestRequest){
        receive(data);
        $('[data-sync]').textContent='';
      }
    }catch(error){
      if(!disposed&&token===latestRequest)$('[data-sync]').textContent=error.message||'Не удалось загрузить кампанию.';
    }
  }

  async function send(action,fields={}){
    if(!state||busy||disposed)return false;
    busy=true;
    ++latestRequest;
    try{
      const data=await api.post('/frontier',{action,week:state.week,day:state.day,...fields});
      if(!disposed){
        busy=false;
        receive(data);
        $('[data-sync]').textContent='';
      }
      return true;
    }catch(error){
      if(!disposed){
        busy=false;
        if(error.data?.campaign)receive(error.data.campaign);
        $('[data-sync]').textContent=error.message||'Не удалось отправить приказ.';
      }
      return false;
    }finally{
      busy=false;
    }
  }

  $('[data-create]').addEventListener('submit',async event=>{
    event.preventDefault();
    const form=event.currentTarget;
    if(await send('create',{text:form.elements.name.value,kind:form.elements.color.value})&&!disposed){
      form.reset();
      $('.af-create').open=false;
    }
  });
  $('[data-operation]').addEventListener('submit',async event=>{
    event.preventDefault();
    const form=event.target;
    if(form.matches('[data-open-op]')){
      await send('open',{target:selected,open:form.elements.access.value==='allies'});
    }else if(form.matches('[data-note]')){
      if(await send('note',{target:selected,text:form.elements.note.value})&&!disposed){
        $('[data-note]')?.closest('details').setAttribute('open','');
        $('[data-note] input')?.focus();
      }
    }
  });

  root.addEventListener('click',event=>{
    const button=event.target.closest('button');
    if(!state||!button||button.disabled||button.matches('[data-site]'))return;
    if(button.dataset.tab){tab=button.dataset.tab;render();return;}
    if(button.dataset.prize!==undefined){
      prizeWeek=Number(button.dataset.prize);
      renderPrizes();
      $('[data-prize="'+prizeWeek+'"]').focus();
      return;
    }
    if(button.matches('[data-guide-map]')){tab='map';render();markers[selected].focus();return;}
    if(button.dataset.openRegion){
      selected=Number(button.dataset.openRegion);tab='map';$('[data-operation]').open=true;render();return;
    }
    if(button.matches('[data-supply]')){showSupply=!showSupply;render();return;}
    if(button.dataset.order){send('order',{target:selected,kind:button.dataset.order});return;}
    if(button.dataset.takeTask){send('order',{target:selected,kind:button.dataset.takeTask,operation:true});return;}
    if(button.dataset.remove!==undefined){send('remove',{id:Number(button.dataset.remove)});return;}
    if(button.dataset.dropTask){
      const order=personalOrders().find(o=>o.op===operationAt(selected)?.id&&o.kind===button.dataset.dropTask);
      if(order)send('remove',{id:order.id});
      return;
    }
    if(button.matches('[data-cancel-op]')){send('close',{target:selected});return;}
    if(button.matches('[data-share-intel]')){send('share',{target:selected});return;}
    if(button.dataset.offerItem){send('offer',{target:selected,kind:button.dataset.offerItem});return;}
    if(button.matches('[data-release-item]')){send('release',{target:selected});return;}
    if(button.dataset.join){send('join',{id:Number(button.dataset.join)});return;}
    if(button.dataset.patron){
      const kind=button.dataset.patron;
      if(window.confirm('Потратить '+format(patrons[kind].price)+' ApexCoin?'))send('sponsor',{kind});
    }
  });

  $('[data-sync]').textContent='Загружаем кампанию…';
  root.querySelectorAll('button').forEach(button=>button.disabled=true);
  const observer=new IntersectionObserver(entries=>{
    if(entries.some(entry=>entry.isIntersecting))load();
  });
  observer.observe(root);
  const timer=setInterval(()=>{if(!document.hidden)load();},20000);
  return ()=>{
    disposed=true;
    observer.disconnect();
    clearInterval(timer);
  };
}
