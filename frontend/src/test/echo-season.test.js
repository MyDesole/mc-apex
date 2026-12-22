import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import EchoCampaign from '@/game/echo/EchoCampaign.vue'

let wrapper, state, requests
function initial(chapter=1) { return { edition:'season', started:true, available:true, total:10, chapter, completed:false, intro_seen:false, title:'История', subtitle:'Город', art:'village', seals:5, ready:false, chapters:Array.from({length:10},(_,i)=>({id:i+1,title:i<chapter?'История '+(i+1):'Глава '+(i+1),unlocked:i<chapter,completed:i<chapter-1})), objectives:[], journal:[], side_quests:[{key:'tessa',title:'Пустой загон',npc:'Тесса',summary:'История Тессы',unlocked:true,step:0,total:3,done:false,ready:true,current:{title:'Лишние припасы',hint:'Поговорить',place:'farm'},memories:[]}],preparation:{count:0,ready:false,stations:[]},endings:[], ending:null, ending_history:[],legacy_available:true } }
function button(text) { return wrapper.findAll('button').find(b=>b.text().includes(text)) }
async function open() {
  wrapper=mount(EchoCampaign,{attachTo:document.body,global:{stubs:{Teleport:true}}});await flushPromises()
  await wrapper.get('.echo-launch').trigger('click');await flushPromises()
}
beforeEach(()=>{
 state=initial();requests=[]
 vi.stubGlobal('fetch',vi.fn(async(url,options={})=>{
  const parsed=new URL(url,'https://mc-apex.ru');const path=parsed.pathname;const payload=options.body?JSON.parse(options.body):null
  requests.push({url:String(url),body:payload,method:options.method})
  if(path==='/api/world/echo') return {ok:true,status:200,json:async()=>({...initial(3),edition:undefined,total:6,chapters:initial(3).chapters.slice(0,6)})}
  if(path.endsWith('/scene')) {
   const part=parsed.searchParams.get('part'),chapter=Number(parsed.searchParams.get('chapter'))
   const valid=chapter===state.chapter&&['intro','outro','side','release'].includes(part)
   const scene={chapter,part,title:'Сцена',art:'village',lines:[{speaker:'Эхо',text:'Я здесь.'}],replay:false}
   if(part==='side'){scene.activity=state.side_quests[0].current?.activity;scene.quest=parsed.searchParams.get('quest');scene.step=Number(parsed.searchParams.get('step'));scene.replay=state.side_quests[0].step>scene.step}
   if(part==='outro')scene.ending=parsed.searchParams.get('ending')
   return {ok:valid,status:valid?200:422,json:async()=>valid?scene:{message:'Ошибка параметров сцены'}}
  }
  if(path.endsWith('/activity')) state.side_quests[0].current.activity.solved=true
  if(path.endsWith('/side')) {state.side_quests[0].step=1;state.side_quests[0].ready=false;state.side_quests[0].memories=[{step:0,title:'Лишние припасы'}]}
  if(path.endsWith('/release')) {state.ending={key:'morning',title:'Утро у мельницы',world:'Эхо свободен',memento:'Застёжка'};state.can_release=false}
  return {ok:true,status:200,json:async()=>structuredClone(state)}
 }))
})
afterEach(()=>{wrapper?.unmount();wrapper=null;document.body.innerHTML='';vi.unstubAllGlobals()})
describe('Expanded Echo season',()=>{
 it('requests a ten-chapter scene with real query serialization',async()=>{
  await open();await button('Продолжить историю').trigger('click');await flushPromises()
  expect(requests.some(r=>r.url==='/api/world/echo/season/scene?chapter=1&part=intro')).toBe(true)
  expect(wrapper.get('.echo-dialogue__text').text()).toBe('Я здесь.')
 })
 it('stores a side encounter through its own endpoint',async()=>{
  state.intro_seen=true;await open();await button('Жители').trigger('click');await button('Продолжить встречу').trigger('click');await flushPromises()
  expect(requests.some(r=>r.url.includes('part=side&quest=tessa&step=0'))).toBe(true)
  await button('Сохранить встречу').trigger('click');await flushPromises()
  expect(requests).toContainEqual({url:'/api/world/echo/season/side',body:{quest:'tessa',step:0},method:'POST'})
  expect(wrapper.text()).toContain('1/3')
 })
 it('does not acknowledge an already recorded side scene again',async()=>{
  state.side_quests[0].step=1;state.side_quests[0].ready=false;state.side_quests[0].memories=[{step:0,title:'Лишние припасы'}]
  await open();await button('Жители').trigger('click');await button('Лишние припасы').trigger('click');await flushPromises();await button('Вернуться в журнал').trigger('click');await flushPromises()
  expect(requests.some(r=>r.method==='POST'&&r.url.endsWith('/side'))).toBe(false)
 })
 it('requires an explicit phrase for the destructive story ending and submits it',async()=>{
  state=initial(10);state.intro_seen=true;state.ready=true;state.endings=[{key:'silence',title:'Час тишины',summary:'Потеря памяти',available:true,dangerous:true,requirement:'Эхо забудет вас'}]
  await open();await button('Час тишины').trigger('click')
  expect(button('Посмотреть выбранный финал').attributes('disabled')).toBeDefined()
  await wrapper.get('.echo-silence input').setValue('да')
  expect(button('Посмотреть выбранный финал').attributes('disabled')).toBeDefined()
  await wrapper.get('.echo-silence input').setValue('Я выбираю Час тишины')
  await button('Посмотреть выбранный финал').trigger('click');await flushPromises()
  await button('Завершить историю').trigger('click');await flushPromises()
  expect(requests).toContainEqual({url:'/api/world/echo/season/act',body:{action:'complete',chapter:10,ending:'silence',confirmation:'Я выбираю Час тишины'},method:'POST'})
 })
 it('allows a keeper to be released after completion instead of treating it as a replay',async()=>{
  state=initial(10);state.completed=true;state.ending={key:'keeper',title:'Хранитель',world:'Пост',memento:'Ключ'};state.can_release=true;state.preparation={count:5,ready:true,stations:[]}
  await open();await button('Состояние мира').trigger('click');await button('Вернуться за Эхо').trigger('click');await flushPromises();await button('Освободить Эхо').trigger('click');await flushPromises()
  expect(requests).toContainEqual({url:'/api/world/echo/season/release',body:{},method:'POST'})
  expect(wrapper.text()).toContain('Эхо свободен')
 })
 it('can open the saved legacy edition and return to the season',async()=>{
  await open();await button('Первое прохождение').trigger('click');await flushPromises()
  expect(wrapper.get('#echo-heading').text()).toContain('первая версия')
  expect(wrapper.text()).toContain('Глава 3 из 6')
  await button('Новый сезон').trigger('click');await flushPromises()
  expect(wrapper.get('#echo-heading').text()).toContain('Город, которого не было')
  expect(wrapper.text()).toContain('Глава 1 из 10')
 })
 it('shows the task before its outcome and only completes the encounter after the outcome scene',async()=>{
  state.intro_seen=true
  state.side_quests[0].current.activity={title:'Порядок испытания',prompt:'Сначала линия, потом пластина, затем импульс',type:'order',solved:false,options:[{key:'cut',title:'Линия',text:'Перекрыть'},{key:'plate',title:'Пластина',text:'Поставить'},{key:'pulse',title:'Импульс',text:'Проверить'}]}
  await open();await button('Жители').trigger('click');await button('Продолжить встречу').trigger('click');await flushPromises()
  expect(wrapper.get('.echo-activity h2').text()).toBe('Порядок испытания')
  expect(wrapper.find('.echo-dialogue').exists()).toBe(false)
  expect(requests.some(r=>r.url.endsWith('/side'))).toBe(false)
  for(const text of ['Линия','Пластина','Импульс'])await wrapper.findAll('.echo-activity__options button').find(b=>b.text().includes(text)).trigger('click')
  await button('Проверить результат').trigger('click');await flushPromises()
  expect(requests).toContainEqual({url:'/api/world/echo/season/activity',body:{kind:'side',key:'tessa',chapter:1,step:0,answers:['cut','plate','pulse']},method:'POST'})
  expect(wrapper.find('.echo-dialogue').exists()).toBe(true)
  expect(requests.some(r=>r.url.endsWith('/side'))).toBe(false)
  await button('Сохранить встречу').trigger('click');await flushPromises()
  expect(requests.some(r=>r.method==='POST'&&r.url.endsWith('/side'))).toBe(true)
 })
 it('offers a ready side encounter instead of hiding it behind an unready main task for the same NPC',async()=>{
  state.intro_seen=true
  state.objectives=[{key:'reserve',title:'Основной резерв',place:'gear',npc:'Бран',portrait:'bran',ready:false,collected:false}]
  state.side_quests[0]={...state.side_quests[0],key:'bran',npc:'Бран',portrait:'bran',title:'Чужое клеймо',current:{title:'Резерв',hint:'Собрать',place:'gear'}}
  wrapper=mount(EchoCampaign,{props:{place:'gear'},attachTo:document.body,global:{stubs:{Teleport:true}}});await flushPromises()
  const payload=wrapper.emitted('world-change').at(-1)[0]
  expect(payload.encounters).toHaveLength(1)
  expect(payload.encounters[0]).toMatchObject({kind:'side',key:'bran',ready:true})
 })

})
