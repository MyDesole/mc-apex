import {describe,it,expect,vi,beforeEach,afterEach} from 'vitest'
import {mount,flushPromises} from '@vue/test-utils'
import {createPinia} from 'pinia'
import {createRouter,createMemoryHistory} from 'vue-router'
import ForumView from '../views/forum/ForumView.vue'
const mocks=vi.hoisted(()=>({index:vi.fn(),topics:vi.fn()}))
vi.mock('../services/forum/forum.js',()=>({forumApi:mocks}))
const category={id:1,slug:'ideas',name:'Идеи',topics_count:0}
const result=(title='Привет',extra={})=>({data:[{id:1,title,author:{username:'Автор'},last_reply_user:null,replies_count:0,created_at:'2026-11-30',...extra}],current_page:1,last_page:3,total:50})
let wrapper
beforeEach(()=>{mocks.index.mockReset().mockResolvedValue({categories:[category],stats:{topics:50}});mocks.topics.mockReset().mockResolvedValue(result())})
afterEach(()=>{wrapper?.unmount();vi.useRealTimers()})
async function start(path='/forum'){const router=createRouter({history:createMemoryHistory(),routes:[{path:'/forum',name:'forum',component:ForumView},{path:'/forum/new',name:'forum-new',component:{template:'<div/>'}},{path:'/forum/:id',name:'forum-topic',component:{template:'<div/>'}},{path:'/login',name:'login',component:{template:'<div/>'}}]});await router.push(path);await router.isReady();wrapper=mount(ForumView,{global:{plugins:[router,createPinia()],stubs:{AppIcon:true,UserName:{props:['user'],template:'<span>{{user.username}}</span>'}}}});await flushPromises();return router}
describe('Forum navigation and fetching',()=>{
 it('shows empty categories and tolerates a topic with no last reply',async()=>{await start();expect(wrapper.text()).toContain('Идеи');expect(wrapper.text()).toContain('Пока без ответов');expect(wrapper.get('.ff-topic h3').text()).toBe('Привет')})
 it('reads shared links and resets pagination with one request per filter change',async()=>{const router=await start('/forum?category=ideas&q=мост&sort=new&page=3');expect(mocks.topics).toHaveBeenLastCalledWith({category:'ideas',search:'мост',sort:'new',page:3,perPage:20});mocks.topics.mockClear();await wrapper.findAll('.ff-toolbar nav button')[2].trigger('click');await flushPromises();expect(router.currentRoute.value.query).toEqual({category:'ideas',q:'мост',sort:'popular'});expect(mocks.topics).toHaveBeenCalledTimes(1);await router.back();await flushPromises();expect(wrapper.get('input').element.value).toBe('мост')})
 it('debounces typing and clears immediately pending searches on unmount',async()=>{await start();vi.useFakeTimers();mocks.topics.mockClear();await wrapper.get('input').setValue('а');await wrapper.get('input').setValue('апекс');await vi.advanceTimersByTimeAsync(349);expect(mocks.topics).not.toHaveBeenCalled();await vi.advanceTimersByTimeAsync(1);await flushPromises();expect(mocks.topics).toHaveBeenCalledTimes(1);expect(mocks.topics.mock.calls[0][0].search).toBe('апекс');await wrapper.get('input').setValue('ещё');wrapper.unmount();wrapper=null;await vi.advanceTimersByTimeAsync(500);expect(mocks.topics).toHaveBeenCalledTimes(1)})
 it('applies pending search text when a category is chosen before debounce',async()=>{const router=await start();mocks.topics.mockClear();await wrapper.get('input').setValue('арена');await wrapper.findAll('.ff-sections button')[1].trigger('click');await flushPromises();expect(router.currentRoute.value.query).toEqual({category:'ideas',q:'арена'});expect(mocks.topics).toHaveBeenCalledTimes(1)})
 it('does not let a late response overwrite newer results',async()=>{let resolveOld;mocks.topics.mockImplementationOnce(()=>new Promise(r=>resolveOld=r)).mockResolvedValue(result('Новые результаты'));await start();await wrapper.findAll('.ff-toolbar nav button')[1].trigger('click');await flushPromises();expect(wrapper.text()).toContain('Новые результаты');resolveOld(result('Устаревшие результаты'));await flushPromises();expect(wrapper.text()).not.toContain('Устаревшие результаты')})
 it('shows the actual last reply author returned as a string',async()=>{mocks.topics.mockResolvedValue(result('Ответ',{last_reply_user:'Собеседник',replies_count:4}));await start();expect(wrapper.get('.ff-topic-last').text()).toContain('Собеседник')})
})
