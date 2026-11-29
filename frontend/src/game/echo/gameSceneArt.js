const base='/images/world/game/'
const rooms={expeditions:'post',quests:'post',museum:'archive',hall:'archive',academy:'archive',bag:'archive',pets:'shelter',farm:'shelter',personal:'shelter',lavka:'shelter',auction:'post',market:'post',gear:'forge',miner:'forge',arena:'forge',dungeon:'prison',raid:'prison'}
export const gameRoomArt=place=>base+(rooms[place]||'post')+'-v1.webp'
export function gameSceneArt({film,art,actor}){
 const films={letters:'post',bowl:'shelter',evacuation:'archive',threshold:'prison',escape:'prison',wheel:'mill',light:'archive',release:'mill',guardian:'prison','guardian-rest':'mill'}
 const people={naya:'post',mart:'archive',ivar:'archive',lika:'shelter',tessa:'shelter',ruta:'shelter',bran:'forge',renar:'forge',vel:'prison',mira:'mill',oren:'mill',sava:'mill'}
 const arts={village:'shelter',archive:'archive',prison:'prison',rift:'prison',forge:'forge',mill:'mill'}
 return base+(films[film]||people[actor]||arts[art]||'post')+'-v1.webp'
}
