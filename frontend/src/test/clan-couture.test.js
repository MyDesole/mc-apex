import {describe,it,expect,vi,beforeEach,afterEach} from 'vitest'
import {mount,flushPromises} from '@vue/test-utils'
import ClanStyleDialog from '@/components/clan/dialogs/ClanStyleDialog.vue'
import ClanEditModal from '@/components/clan/dialogs/ClanEditModal.vue'
import ClanStudioShell from '@/components/clan/dialogs/ClanStudioShell.vue'
import {myClanApi} from '@/services/clan/myClan.js'
import {clansApi} from '@/services/clan/clans.js'
import {confirm,dialogState} from '@/utils/dialog.js'
vi.mock('@/services/clan/myClan.js',()=>({myClanApi:{style:vi.fn(),buyCosmetic:vi.fn(),equipCosmetics:vi.fn(),updateStyle:vi.fn()}}))
vi.mock('@/services/clan/clans.js',()=>({clansApi:{update:vi.fn(),removeAvatar:vi.fn(),removeCover:vi.fn()}}))
vi.mock('@/utils/dialog.js',()=>({confirm:vi.fn(),dialogState:{current:null}}))
const clan={id:1,name:'APEX',tag:'APX',banner_color:'#8b5cf6',is_open:true}
const product={key:'observatory',slot:'banner',title:'Лунная обсерватория',price:90000,owned:false}
let wrappers=[]
const render=(component,props)=>{const w=mount(component,{props,attachTo:document.body,global:{stubs:{teleport:true}}});wrappers.push(w);return w}
beforeEach(()=>{vi.clearAllMocks();dialogState.current=null;myClanApi.style.mockResolvedValue({level:1,balance:200000,premium:[product],current:{cosmetics:{}},catalog:{emblems:[],themes:[],motto_max:100,recruit_max:200}});myClanApi.updateStyle.mockResolvedValue({});myClanApi.equipCosmetics.mockResolvedValue({})})
afterEach(()=>{wrappers.forEach(w=>w.unmount());wrappers=[];document.body.innerHTML=''})
describe('Clan workshop',()=>{
 it('tries on unowned art locally and never saves it as equipped',async()=>{const w=render(ClanStyleDialog,{clan});await flushPromises();await w.get('[aria-label="Примерить Лунная обсерватория"]').trigger('click');expect(myClanApi.buyCosmetic).not.toHaveBeenCalled();expect(document.body.textContent).toContain('ПРИМЕРКА');await w.findAll('button').find(b=>b.text()==='Сохранить оформление').trigger('click');await flushPromises();expect(myClanApi.equipCosmetics).toHaveBeenCalledWith({banner:null,crest_effect:null,finish:null})})
 it('requires confirmation, buys once then equips only when saved',async()=>{const w=render(ClanStyleDialog,{clan});await flushPromises();const buy=()=>w.findAll('button').find(b=>b.text()==='Купить');confirm.mockResolvedValueOnce(false);await buy().trigger('click');await flushPromises();expect(myClanApi.buyCosmetic).not.toHaveBeenCalled();confirm.mockResolvedValueOnce(true);myClanApi.buyCosmetic.mockResolvedValue({balance:110000,premium:[{...product,owned:true}]});await buy().trigger('click');await flushPromises();expect(myClanApi.buyCosmetic).toHaveBeenCalledWith('observatory');expect(myClanApi.equipCosmetics).not.toHaveBeenCalled();await w.findAll('button').find(b=>b.text()==='Сохранить оформление').trigger('click');await flushPromises();expect(myClanApi.equipCosmetics).toHaveBeenCalledWith({banner:'observatory',crest_effect:null,finish:null});expect(w.emitted('close')).toHaveLength(1)})
 it('keeps edit payloads and social contact fields intact',async()=>{clansApi.update.mockResolvedValue({});const w=render(ClanEditModal,{clan:{...clan,socials:{discord:'player123'}}});await w.get('#clan-edit-form').trigger('submit');await flushPromises();expect(clansApi.update).toHaveBeenCalledWith(1,expect.objectContaining({name:'APEX',socials:expect.objectContaining({discord:'player123'})}));expect(w.emitted('updated')).toHaveLength(1)})
 it('does not close workshop with Escape while purchase confirmation is open',async()=>{const w=render(ClanStudioShell,{title:'Test'});dialogState.current={};document.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape',bubbles:true}));expect(w.emitted('close')).toBeUndefined();dialogState.current=null;document.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape',bubbles:true}));expect(w.emitted('close')).toHaveLength(1)})
})
