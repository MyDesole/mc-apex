import { beforeEach, afterEach, describe, expect, it, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import EchoExpeditions from '../game/echo/EchoExpeditions.vue'
import { routeTo } from '../game/echo/echoField.js'
const { get, post } = vi.hoisted(() => ({get:vi.fn(),post:vi.fn()}))
vi.mock('@/services/core/api.js',()=>({api:{get,post}}))
let wrapper
const field = () => ({mission:{key:'mill',title:'Под мельницей',intro:'Спуск',art:'mill',map:['#####','#...#','#.p.#','#...#','#####'],objects:{key:[3,3],fragment:[3,1],exit:[1,3],notes:[]},note_texts:[],plate:true,mirror:false},state:{player:[1,1],phase:'present',crate:null,turn:0,hearts:3,pulse_ready:0,frozen_until:0,seen:['1,1','2,1','3,1','1,2','2,2','3,2','1,3','2,3','3,3'],patrols:[],beam:[],notes:[],completed:false},revision:0})
const button = name => wrapper.findAll('button').find(b=>b.text().includes(name))
async function open(){wrapper=mount(EchoExpeditions,{attachTo:document.body});await flushPromises();await button('Под мельницей').trigger('click');await button('Начать вылазку').trigger('click');await flushPromises()}
beforeEach(()=>{get.mockReset();post.mockReset();get.mockResolvedValue({missions:[{key:'mill',title:'Под мельницей',intro:'Спуск',art:'mill',unlocked:true}]});post.mockResolvedValue(field());vi.stubGlobal('matchMedia',()=>({matches:true}))})
afterEach(()=>{wrapper?.unmount();wrapper=null;document.body.innerHTML='';vi.unstubAllGlobals()})
describe('Echo exploration',()=>{
 it('finds a route only through revealed passable floor',()=>{const f=field();expect(routeTo(f.mission.map,f.state,[3,1])).toEqual(['right','right']);f.state.seen=['1,1'];expect(routeTo(f.mission.map,f.state,[3,1])).toEqual([])})
 it('does not route through a closed door or a crate',()=>{const f=field();f.mission.map=['#####','#.D.#','#####'];expect(routeTo(f.mission.map,f.state,[3,1])).toEqual([]);f.state.door=true;expect(routeTo(f.mission.map,f.state,[3,1])).toEqual(['right','right']);f.state.crate=[2,1];expect(routeTo(f.mission.map,f.state,[3,1])).toEqual([])})
 it('sends versioned moves and displays authoritative progress',async()=>{await open();const next=field();next.state.player=[2,1];next.state.turn=1;next.revision=1;post.mockResolvedValue(next);await wrapper.get('[aria-label="Шаг вправо"]').trigger('click');await flushPromises();expect(post).toHaveBeenLastCalledWith('/world/echo/expeditions/command',expect.objectContaining({mission:'mill',revision:0,commands:['right'],request_id:expect.any(String)}));expect(wrapper.get('.echo-field__status').text()).toContain('Ход 1')})
 it('locks further commands after a failed save until resynchronization',async()=>{await open();post.mockRejectedValueOnce(new Error('Связь прервалась'));await wrapper.get('[aria-label="Шаг вправо"]').trigger('click');await flushPromises();expect(wrapper.get('[aria-label="Шаг вправо"]').attributes('disabled')).toBeDefined();post.mockResolvedValue(field());await button('Синхронизировать').trigger('click');await flushPromises();expect(wrapper.get('[aria-label="Шаг вправо"]').attributes('disabled')).toBeUndefined()})
 it('blocks repeated moves while the first request is pending',async()=>{await open();let resolve;post.mockImplementationOnce(()=>new Promise(r=>resolve=r));await wrapper.get('[aria-label="Шаг вправо"]').trigger('click');document.dispatchEvent(new KeyboardEvent('keydown',{key:'ArrowRight',bubbles:true}));expect(post).toHaveBeenCalledTimes(2);resolve(field());await flushPromises()})
 it('allows returning for hidden notes after completion',async()=>{const done=field();done.state.completed=true;post.mockResolvedValue(done);await open();await button('Вернуться за скрытыми записями').trigger('click');await flushPromises();expect(post).toHaveBeenLastCalledWith('/world/echo/expeditions/command',expect.objectContaining({commands:['explore']}))})
 it('routes around server-declared closed gates in a larger map',()=>{const f=field();f.state.blocked=[[2,1],[1,2]];expect(routeTo(f.mission.map,f.state,[3,1])).toEqual([])})
 it('opens an illustrated mission without moving until its scene is dismissed',async()=>{const f=field();f.mission.film='bowl';post.mockResolvedValue(f);await open();expect(wrapper.find('.echo-route-film').exists()).toBe(true);document.dispatchEvent(new KeyboardEvent('keydown',{key:'ArrowRight',bubbles:true}));expect(post).toHaveBeenCalledTimes(1);await wrapper.get('[data-echo-dismiss]').trigger('click');expect(wrapper.find('.echo-route-film').exists()).toBe(false)})

})
