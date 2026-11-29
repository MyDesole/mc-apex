import {describe,it,expect,vi,afterEach} from 'vitest'
import {mount,flushPromises} from '@vue/test-utils'
import EchoQuarterPipes from '../game/echo/EchoQuarterPipes.vue'
import EchoHiddenQuarter from '../game/echo/EchoHiddenQuarter.vue'
const state=()=>({title:'Затопленный квартал',revision:0,visited:[],pipes:Array(9).fill(0),water:{cells:[],reaches_exit:false},places:[{key:'dock',title:'Нижняя пристань',x:14,y:65,locked:false,visited:false}],drained:false,choice:null,scene:null})
afterEach(()=>vi.unstubAllGlobals())
describe('Secret quarter',()=>{
 it('opens a world interior instead of a native floating dialog and supports returning to the map',async()=>{
  const data=state();vi.stubGlobal('fetch',vi.fn(async(url,options={})=>({ok:true,status:200,json:async()=>options.method==='POST'?{...data,revision:1,scene:{key:'dock',title:'Нижняя пристань',lines:[{speaker:'Рассказчик',text:'У пристани стоит старый почтовый ящик.'}]}}:data})))
  const w=mount(EchoHiddenQuarter,{attachTo:document.body,global:{stubs:{Teleport:true,PixelSprite:true}}});await flushPromises();await w.find('.quarter-building').trigger('click');await vi.waitFor(()=>expect(w.find('.quarter-room').exists()).toBe(true));await flushPromises();expect(w.find('dialog').exists()).toBe(false);expect(w.get('.quarter-room').attributes('role')).toBe('dialog');expect(w.get('.room__sign').text()).toBe('Нижняя пристань');expect(w.find('.quarter-room__picture').exists()).toBe(false);await w.find('.room__exit').trigger('click');await flushPromises();expect(w.find('.quarter-room').exists()).toBe(false);w.unmount()
 })

 it('shows water only on connected pipes and disables an impossible pump launch',()=>{const w=mount(EchoQuarterPipes,{props:{pipes:Array(9).fill(0),water:{cells:[3],reaches_exit:false}}});expect(w.findAll('.has-water')).toHaveLength(1);expect(w.get('.quarter-pipes__start').attributes('disabled')).toBeDefined();w.unmount()})
 it('emits a single rotation and does not edit the authoritative pipe array',async()=>{const pipes=Array(9).fill(0),w=mount(EchoQuarterPipes,{props:{pipes,water:{cells:[],reaches_exit:false}}});await w.findAll('.quarter-pipes__grid button')[2].trigger('click');expect(w.emitted('rotate')).toEqual([[2]]);expect(pipes[2]).toBe(0);w.unmount()})
 it('keeps a restored system immutable',()=>{const w=mount(EchoQuarterPipes,{props:{pipes:Array(9).fill(0),water:{cells:[3],reaches_exit:true},drained:true}});expect(w.find('.quarter-pipes__start').exists()).toBe(false);expect(w.findAll('.quarter-pipes__grid button').every(b=>b.attributes('disabled')!==undefined)).toBe(true);w.unmount()})
 it('does not render secret buildings when the server refuses access',async()=>{vi.stubGlobal('fetch',vi.fn(async()=>({ok:false,status:403,json:async()=>({message:'Вход ещё не найден.'})})));const w=mount(EchoHiddenQuarter,{global:{stubs:{Teleport:true,PixelSprite:true}}});await flushPromises();expect(w.find('.quarter-building').exists()).toBe(false);expect(w.text()).toContain('Вход ещё не найден.');w.unmount()})
 it('locks actions after an interrupted request until the map is reloaded',async()=>{let calls=0;vi.stubGlobal('fetch',vi.fn(async(url,options={})=>{if(options.method==='POST'){calls++;throw Error('offline')}return{ok:true,status:200,json:async()=>state()}}));const w=mount(EchoHiddenQuarter,{global:{stubs:{Teleport:true,PixelSprite:true}}});await flushPromises();await w.find('.quarter-building').trigger('click');await vi.waitFor(()=>expect(calls).toBe(1));await flushPromises();expect(w.find('.quarter-building').attributes('disabled')).toBeDefined();w.unmount()})
})
