import { describe,it,expect } from 'vitest'
import { mount } from '@vue/test-utils'
import EchoDuo from '../game/echo/EchoDuo.vue'
const mission={map:['#####','#.p.#','#...#','#####'],duo:{gates:[],final_plate:[2,1]},objects:{exit:[3,2],fragment:[3,1],notes:[]},note_texts:[]}
const state=()=>({player:[1,1],echo:[2,2],active:'player',blocked:[],gates:[],tasks:[{label:'Парный затвор',done:false}],turn:1,notes:[],fragment:false,lamp:false,completed:false,message:''})
describe('Joint expedition',()=>{
 it('switches control without moving either actor locally',async()=>{const s=state(),w=mount(EchoDuo,{props:{mission,state:s},global:{stubs:{PixelSprite:true}}});await w.findAll('.echo-duo__crew button')[1].trigger('click');expect(w.emitted('action')).toEqual([['switch']]);expect(s.player).toEqual([1,1]);expect(s.echo).toEqual([2,2]);expect(w.findAll('.echo-duo__actor')).toHaveLength(2);w.unmount()})
 it('blocks every game action while waiting for authoritative state',async()=>{const w=mount(EchoDuo,{props:{mission,state:state(),busy:true},global:{stubs:{PixelSprite:true}}});await w.findAll('.echo-duo__controls button')[0].trigger('click');await w.find('.echo-duo__tile').trigger('click');expect(w.emitted('action')).toBeUndefined();w.unmount()})
 it('moves the active actor toward a neighboring cell only',async()=>{const w=mount(EchoDuo,{props:{mission,state:{...state(),active:'echo'}},global:{stubs:{PixelSprite:true}}});await w.find('[aria-label="Клетка 2, 1"]').trigger('click');expect(w.emitted('action')).toEqual([['up']]);w.unmount()})
 it('shows the ending and removes movement after completion',()=>{const w=mount(EchoDuo,{props:{mission:{...mission,outro:'Вы возвращаетесь вдвоём.'},state:{...state(),completed:true}},global:{stubs:{PixelSprite:true}}});expect(w.find('.echo-duo__controls').exists()).toBe(false);expect(w.text()).toContain('Вы возвращаетесь вдвоём.');w.unmount()})
})
