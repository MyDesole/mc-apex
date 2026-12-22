import {describe,it,expect,vi,beforeEach,afterEach} from 'vitest'
import {mount,flushPromises} from '@vue/test-utils'
import {createRouter,createMemoryHistory} from 'vue-router'
import {createPinia,setActivePinia} from 'pinia'
import {useAuthStore} from '../stores/core/auth.js'
import TopicView from '../views/forum/ForumTopicView.vue'
import Attachments from '../components/forum/ForumAttachmentsInput.vue'
const mocks=vi.hoisted(()=>({topic:vi.fn(),reply:vi.fn(),updateReply:vi.fn(),upload:vi.fn()}))
vi.mock('../services/forum/forum.js',()=>({forumApi:mocks}))
let wrapper
const fixture=()=>({topic:{id:3,title:'Обсуждение',body:'Первое сообщение',author:{id:1,username:'Автор'},created_at:'2026-11-30',views:10},replies:[{id:10,body:'Ответ',author:{id:1,username:'Автор'},created_at:'2026-11-30',depth:0,can_edit:true,children:[]}],replies_count:1,can_reply:true})
beforeEach(()=>{Object.values(mocks).forEach(m=>m.mockReset());mocks.topic.mockResolvedValue(fixture());HTMLElement.prototype.scrollIntoView=vi.fn()})
afterEach(()=>wrapper?.unmount())
async function start(user=true){const pinia=createPinia();setActivePinia(pinia);useAuthStore().user=user?{id:1,username:'Автор',role:'user'}:null;const router=createRouter({history:createMemoryHistory(),routes:[{path:'/forum/:id',name:'forum-topic',component:TopicView},{path:'/forum',name:'forum',component:{template:'<div/>'}},{path:'/login',name:'login',component:{template:'<div/>'}},{path:'/user/:id',name:'player',component:{template:'<div/>'}}]});await router.push('/forum/3');wrapper=mount(TopicView,{attachTo:document.body,global:{plugins:[pinia,router],stubs:{AppIcon:true,UserName:{props:['user'],template:'<span>{{user?.username}}</span>'},ImageLightbox:true,FileDropOverlay:true}}});await flushPromises();return wrapper}
describe('Forum reply composer',()=>{
 it('requires login even when the server marks an unlocked thread as replyable',async()=>{const w=await start(false);expect(w.find('#reply-input').exists()).toBe(false);expect(w.text()).toContain('Войди, чтобы ответить')})
 it('blocks keyboard submission while uploading or after a failed upload and prevents duplicate sends',async()=>{const w=await start();const input=w.get('#reply-input');await input.setValue('Текст ответа');const upload=w.getComponent(Attachments);upload.vm.$emit('state-change',{uploading:true,errors:false});await flushPromises();await input.trigger('keydown',{key:'Enter',ctrlKey:true});expect(mocks.reply).not.toHaveBeenCalled();upload.vm.$emit('state-change',{uploading:false,errors:true});await flushPromises();await input.trigger('keydown',{key:'Enter',ctrlKey:true});expect(mocks.reply).not.toHaveBeenCalled();let finish;mocks.reply.mockImplementation(()=>new Promise(r=>finish=r));upload.vm.$emit('state-change',{uploading:false,errors:false});await flushPromises();await input.trigger('keydown',{key:'Enter',ctrlKey:true});await input.trigger('keydown',{key:'Enter',ctrlKey:true});expect(mocks.reply).toHaveBeenCalledTimes(1);finish({reply:{id:11}});await flushPromises();expect(w.get('#reply-input').element.value).toBe('')})
 it('edits a reply inline without clearing a composer draft on refresh',async()=>{const w=await start();await w.get('#reply-input').setValue('Мой черновик');const edit=w.findAll('.forum-reply__footer button').find(b=>b.text()==='Изменить');await edit.trigger('click');expect(w.get('.forum-reply .ft-reply-editor').exists()).toBe(true);await w.get('.ft-reply-editor textarea').setValue('Исправленный ответ');mocks.updateReply.mockResolvedValue({});await w.get('.ft-reply-editor').trigger('submit');await flushPromises();expect(mocks.updateReply).toHaveBeenCalledWith(10,{body:'Исправленный ответ'});expect(w.get('#reply-input').element.value).toBe('Мой черновик')})
})
