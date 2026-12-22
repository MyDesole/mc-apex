const base='/images/world/game/'
const rooms={expeditions:'camp-room',quests:'quest-room',museum:'museum-room',hall:'hall-room',academy:'academy-room',bag:'warehouse-room',pets:'shelter',farm:'farm-yard',personal:'greenhouse-room',lavka:'shop-room',auction:'auction-room',market:'market-room',gear:'forge',miner:'mine-room',arena:'arena-room',dungeon:'dungeon-room',raid:'rift-room'}
export const gameRoomArt=place=>base+(rooms[place]||'camp-room')+'-edition.webp'
export function gameSceneArt({film,art,actor,place}){
 const films={letters:'post',bowl:'shelter',evacuation:'archive',threshold:'prison',escape:'prison',wheel:'mill',light:'archive',release:'mill',guardian:'prison','guardian-rest':'mill'}
 if(!films[film]&&rooms[place])return gameRoomArt(place)
 const people={naya:'post',mart:'archive',ivar:'archive',lika:'shelter',tessa:'shelter',ruta:'shelter',bran:'forge',renar:'forge',vel:'prison',mira:'mill',oren:'mill',sava:'mill'}
 const arts={village:'shelter',archive:'archive',prison:'prison',rift:'rift-room',forge:'forge',mill:'mill'}
 return base+(films[film]||people[actor]||arts[art]||'post')+'-edition.webp'
}
