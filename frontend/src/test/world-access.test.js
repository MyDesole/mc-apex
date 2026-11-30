import {describe,it,expect,vi} from 'vitest'
import {mount,flushPromises} from '@vue/test-utils'
import {createPinia,setActivePinia} from 'pinia'
import {useAuthStore} from '../stores/core/auth.js'
import WorldAccessView from '../views/pets/WorldAccessView.vue'
vi.mock('../views/pets/WorldView.vue',()=>({__esModule:true,default:{template:'<div data-test="world-game">Игра</div>'}}))
describe('World development access',()=>{
 for(const role of [null,'user','tester','moderator','server_admin']){
  it('shows development notice without mounting the game for '+role,async()=>{const pinia=createPinia();setActivePinia(pinia);const auth=useAuthStore();auth.user=role?{role}:null;const w=mount(WorldAccessView,{global:{plugins:[pinia],stubs:{RouterLink:true}}});await flushPromises();expect(w.get('[role=status]').text()).toBe('В разработке');expect(w.find('[data-test=world-game]').exists()).toBe(false);w.unmount()})
 }
 for(const role of ['admin','curator'])it('lets '+role+' open the world and removes it after role loss',async()=>{const pinia=createPinia();setActivePinia(pinia);const auth=useAuthStore();auth.user={role};const w=mount(WorldAccessView,{global:{plugins:[pinia],stubs:{RouterLink:true}}});await flushPromises();expect(w.find('[data-test=world-game]').exists()).toBe(true);auth.user={role:'user'};await flushPromises();expect(w.find('[data-test=world-game]').exists()).toBe(false);expect(w.get('[role=status]').text()).toBe('В разработке');w.unmount()})
})
