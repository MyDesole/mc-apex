export const STORY_PLACES = {museum:'Питомцедекс',pets:'Дом питомцев',farm:'Общая ферма',miner:'Шахта',expeditions:'Лагерь экспедиций',arena:'Арена',academy:'Академия',gear:'Кузница',dungeon:'Подземелья',lavka:'Лавка'}
export function nextStoryTask(state) {
 if(!state)return null
 if(!state.started)return {kind:'start',title:'Незваный гость',hint:'Познакомьтесь с Эхо и начните историю.',button:'Начать историю'}
 if(state.completed)return state.can_release?{kind:'release',title:'Вернуться за Эхо',hint:'Все станции готовы. Можно снять последнюю печать.',button:'Освободить Эхо'}:{kind:'epilogue',title:state.ending?.title||'История пройдена',hint:'Можно навестить Эхо или пересмотреть найденные истории.',button:'После истории'}
 if(!state.intro_seen)return {kind:'intro',title:state.title,hint:'Посмотрите начало главы, чтобы узнать следующую задачу.',button:'Продолжить сцену'}
 const objective=state.objectives?.find(o=>!o.collected)
 if(objective)return {kind:'objective',...objective,location:STORY_PLACES[objective.place]||objective.place}
 if(state.ready)return {kind:state.chapter===state.total?'ending':'outro',title:state.chapter===state.total?'Последнее решение':'Глава готова к завершению',hint:state.decision?.prompt||'Все основные находки собраны. Посмотрите продолжение истории.',button:state.chapter===state.total?'Выбрать финал':state.decision?'Продолжить после выбора':'Завершить главу'}
 return {kind:'refresh',title:'Проверить текущую задачу',hint:'Обновите журнал, чтобы сверить прогресс.',button:'Обновить'}
}
