import {describe,it,expect,vi,afterEach,beforeAll,afterAll} from 'vitest'
import {mount,flushPromises} from '@vue/test-utils'
import EchoQuarterPipes from '../game/echo/EchoQuarterPipes.vue'
import EchoHiddenQuarter from '../game/echo/EchoHiddenQuarter.vue'
const state=()=>({title:'Затопленный квартал',revision:0,visited:[],pipes:Array(9).fill(0),water:{cells:[],reaches_exit:false},places:[{key:'dock',title:'Нижняя пристань',x:14,y:65,locked:false,visited:false}],drained:false,choice:null,scene:null})
const nativeClose=HTMLDialogElement.prototype.close,nativeShow=HTMLDialogElement.prototype.showModal
beforeAll(()=>{HTMLDialogElement.prototype.close=function(){this.open=false};HTMLDialogElement.prototype.showModal=function(){this.open=true}})
afterAll(()=>{if(nativeClose)HTMLDialogElement.prototype.close=nativeClose;else delete HTMLDialogElement.prototype.close;if(nativeShow)HTMLDialogElement.prototype.showModal=nativeShow;else delete HTMLDialogElement.prototype.showModal})
afterEach(()=>vi.unstubAllGlobals())
describe('Secret quarter',()=>{
 it('shows water only on connected pipes and disables an impossible pump launch',()=>{const w=mount(EchoQuarterPipes,{props:{pipes:Array(9).fill(0),water:{cells:[3],reaches_exit:false}}});expect(w.findAll('.has-water')).toHaveLength(1);expect(w.get('.quarter-pipes__start').attributes('disabled')).toBeDefined();w.unmount()})
 it('emits a single rotation and does not edit the authoritative pipe array',async()=>{const pipes=Array(9).fill(0),w=mount(EchoQuarterPipes,{props:{pipes,water:{cells:[],reaches_exit:false}}});await w.findAll('.quarter-pipes__grid button')[2].trigger('click');expect(w.emitted('rotate')).toEqual([[2]]);expect(pipes[2]).toBe(0);w.unmount()})
 it('keeps a restored system immutable',()=>{const w=mount(EchoQuarterPipes,{props:{pipes:Array(9).fill(0),water:{cells:[3],reaches_exit:true},drained:true}});expect(w.find('.quarter-pipes__start').exists()).toBe(false);expect(w.findAll('.quarter-pipes__grid button').every(b=>b.attributes('disabled')!==undefined)).toBe(true);w.unmount()})
 it('does not render secret buildings when the server refuses access',async()=>{vi.stubGlobal('fetch',vi.fn(async()=>({ok:false,status:403,json:async()=>({message:'Вход ещё не найден.'})})));const w=mount(EchoHiddenQuarter,{global:{stubs:{Teleport:true,EchoQuarterScene:true}}});await flushPromises();expect(w.find('.echo-quarter__map').exists()).toBe(false);expect(w.text()).toContain('Вход ещё не найден.');w.unmount()})
 it('locks actions after an interrupted request until the map is reloaded',async()=>{let calls=0;vi.stubGlobal('fetch',vi.fn(async(url,options={})=>{if(options.method==='POST'){calls++;throw Error('offline')}return{ok:true,status:200,json:async()=>state()}}));const w=mount(EchoHiddenQuarter,{global:{stubs:{Teleport:true,EchoQuarterScene:true}}});await flushPromises();await w.find('.echo-quarter__nav button').trigger('click');await flushPromises();expect(w.find('.echo-quarter__nav button').attributes('disabled')).toBeDefined();expect(calls).toBe(1);w.unmount()})
})
