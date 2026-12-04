  const factions=[
    {name:'Аметисты',color:'#cdbfdf',fill:'#594e68',base:5},
    {name:'Дозор',color:'#b2d8ca',fill:'#3c5a57',base:4},
    {name:'Угли',color:'#e4b7a3',fill:'#68504a',base:14}
  ];
  const neutral={name:'Нейтрально',color:'#d2d3cb',fill:'#454e50'};
  const colors={
    amber:{name:'Медовый',color:'#eed29b',fill:'#6a593b'},
    blue:{name:'Лазурный',color:'#bccee7',fill:'#495d76'},
    lilac:{name:'Вересковый',color:'#e2b9d1',fill:'#6b4c62'},
    sage:{name:'Шалфейный',color:'#d0dfae',fill:'#526141'},
    peach:{name:'Персиковый',color:'#fac5af',fill:'#7a5750'}
  };
  const finds={
    ferry:{name:'Понтон',description:'+3 к первому приказу занять район у реки.',terrain:'Река'},
    chart:{name:'Карта тоннелей',description:'+3 к первому приказу занять горный район.',terrain:'Горы'},
    cache:{name:'Аварийный паёк',description:'Спасает один ваш район, когда тот должен пасть от окружения.'}
  };
  const sites=[
    ['Тихая бухта',12,16,'Берег',0,2],
    ['Кедровый бор',31,23,'Лес',0,3],
    ['Белый перевал',51,17,'Горы',1,5,'chart'],
    ['Соколий пик',70,24,'Горы',1,4],
    ['Верхнегорск',88,15,'Столица',1,6],
    ['Лазурный порт',10,49,'Столица',0,6],
    ['Старый завод',29,50,'Город',0,4],
    ['Ключевая',49,49,'Город',2,5],
    ['Олений брод',69,53,'Река',1,5,'ferry'],
    ['Озёрная ГЭС',89,48,'Река',1,4],
    ['Луговое',12,82,'Равнина',0,3],
    ['Каменный мост',32,76,'Река',0,4],
    ['Красные рудники',51,83,'Равнина',2,5,'cache'],
    ['Медногорск',71,77,'Равнина',2,5],
    ['Рыжий форт',88,84,'Столица',2,6]
  ].map(([name,x,y,terrain,owner,guard,find],id)=>({
    id,name,x,y,terrain,owner,guard,find,base:factions.some(f=>f.base===id),points:id===7?3:id===13?2:1
  }));
  const roads=[[0,1],[0,5],[1,2],[1,6],[2,3],[2,7],[3,4],[3,8],[4,9],[5,6],[5,10],[6,7],[6,11],[7,8],[7,12],[7,13],[8,9],[9,14],[10,11],[11,12],[12,13],[13,14]];
  const links=sites.map(({id})=>roads.flatMap(([a,b])=>a===id?[b]:b===id?[a]:[]));
  const weekdays=['Понедельник','Вторник','Среда','Четверг','Пятница','Суббота','Воскресенье'];
  const orderNames={scout:'Разведать',claim:'Занять',fort:'Укрепить'};
  const patrons={
    challenge:{price:75000,title:'Контракт недели',body:'Проведите операцию с двумя сквадами у Ключевой и удержите её вместе с Каменным мостом два вечера.'},
    cup:{price:200000,title:'Воскресный кубок',body:'Отдельный трофей за лучший результат последнего дня.'}
  };
  const prizes=[
    {name:'Командир',calendar:'Командир',kind:'Эксклюзивный набор косметики',summary:'Полевой китель стал основой оформления профиля: бронзовая рамка, знамя и титул «Командир».'},
    {name:'Танк',calendar:'Танк',kind:'Легендарный питомец',summary:'Карманный танк на гусеницах с подвижной башенкой и флажком.'}
  ];
  function supply(sectors) {
    const parents=sectors.map(()=>undefined);
    for(const [owner,f] of factions.entries()){
      const visited=new Set([f.base]);
      parents[f.base]=null;
      for(const from of visited){
        for(const to of links[from]){
          if(sectors[to].owner!==owner||visited.has(to))continue;
          visited.add(to);
          parents[to]=from;
        }
      }
    }
    return parents;
  }
  function defense(target,sectors,network) {
    const sector=sectors[target], p=sites[target];
    if(sector.owner<0)return 2;
    const support=links[target].some(i=>sectors[i].owner===sector.owner&&sectors[i].fort&&network[i]!==undefined);
    return (network[target]===undefined?Math.max(1,p.guard-2):p.guard)+(sector.fort?2:0)+(support?1:0);
  }
  function approach(target,owner,sectors,network,used) {
    const routes=links[target].filter(id=>sectors[id].owner===owner&&network[id]!==undefined);
    const source=routes.filter(id=>!used.has(id)).sort((a,b)=>Number(sectors[b].fort)-Number(sectors[a].fort)||a-b)[0];
    if(source===undefined)return null;
    const flanking=routes.length>=2;
    return {source,flanking,power:4+(sectors[source].fort?1:0)+(flanking?2:0)};
  }
  function opponentPlan(owner,sectors,network) {
    const targets=sites.flatMap(p=>{
      if(p.base||sectors[p.id].owner===owner)return [];
      const path=approach(p.id,owner,sectors,network,new Set());
      if(!path)return [];
      const weak=defense(p.id,sectors,network);
      const choke=links[p.id].filter(i=>network[i]===p.id&&sectors[i].owner!==owner).length;
      const value=p.points*2+Math.min(3,choke*2)+path.power-weak;
      return path.power>=weak-1?[{target:p.id,owner,...path,value}]:[];
    });
    targets.sort((a,b)=>b.value-a.value||a.target-b.target);
    return targets[0];
  }

export {factions,neutral,colors,finds,sites,links,roads,weekdays,orderNames,patrons,prizes,supply,defense,approach,opponentPlan};
