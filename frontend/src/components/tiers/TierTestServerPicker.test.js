import {mount} from '@vue/test-utils'
import {it,expect} from 'vitest'
import Picker from './TierTestServerPicker.vue'
const setup=()=>mount({components:{Picker},data:()=>({servers:[]}),template:'<Picker v-model="servers" />'})
const button=(w,text)=>w.findAll('button').find(b=>b.text()===text)
it('limits presets and custom servers to three, allows removing a choice',async()=>{
 const w=setup();await button(w,'ApexPvP').trigger('click');await button(w,'Minemen Club').trigger('click')
 await w.get('input').setValue('Своя арена');await button(w,'Добавить').trigger('click')
 expect(w.vm.servers).toEqual(['ApexPvP','Minemen Club','Своя арена']);expect(button(w,'MineBlaze').attributes('disabled')).toBeDefined()
 await w.get('[aria-label="Убрать сервер ApexPvP"]').trigger('click');expect(button(w,'MineBlaze').attributes('disabled')).toBeUndefined()
 await button(w,'MineBlaze').trigger('click');expect(w.vm.servers).toHaveLength(3)
})
it('does not add a duplicate through custom input',async()=>{
 const w=setup();await button(w,'ApexPvP').trigger('click');await w.get('input').setValue(' apexpvp ');await button(w,'Добавить').trigger('click')
 expect(w.vm.servers).toEqual(['ApexPvP']);expect(w.get('[role="alert"]').text()).toContain('уже выбран')
})
