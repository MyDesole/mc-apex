import { describe,it,expect } from 'vitest'
import { mount } from '@vue/test-utils'
import EchoGuardian from '../game/echo/EchoGuardian.vue'
const boss=()=>({name:'Смотритель',hp:3,mode:'charging',windup:2,exposed:0,pattern:'Полоса контроля',outcome:null,inside:true,can_strike:false,can_restore:false,ward_cooldown:0,dodge_cooldown:0,resonators:[]})
describe('Guardian controls',()=>{
 it('shows the attack warning and disables attacking closed armor',()=>{const w=mount(EchoGuardian,{props:{boss:boss()}});expect(w.text()).toContain('удар через 2');expect(w.findAll('button')[0].attributes('disabled')).toBeDefined();w.unmount()})
 it('emits a defensive action once when selected',async()=>{const w=mount(EchoGuardian,{props:{boss:boss()}});await w.findAll('button')[1].trigger('click');expect(w.emitted('action')).toEqual([['ward']]);w.unmount()})
 it('offers restoration only when the server confirms its prerequisites',async()=>{const w=mount(EchoGuardian,{props:{boss:{...boss(),can_restore:true,resonators:[0,1,2]}}});await w.findAll('button')[3].trigger('click');expect(w.emitted('action')).toEqual([['interact']]);w.unmount()})
 it('shows a completed peaceful outcome without active combat buttons',()=>{const w=mount(EchoGuardian,{props:{boss:{...boss(),outcome:'restored',mode:'stopped'}}});expect(w.text()).toContain('протокол восстановлен');expect(w.findAll('button')).toHaveLength(0);w.unmount()})
})
