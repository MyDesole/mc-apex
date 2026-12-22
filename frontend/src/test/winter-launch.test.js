import { beforeEach, afterEach, describe, it, expect, vi } from 'vitest'
import { mount, flushPromises, RouterLinkStub } from '@vue/test-utils'
import { reactive } from 'vue'
import LaunchAnnouncementsDialog from '@/components/core/LaunchAnnouncementsDialog.vue'

const mocks = vi.hoisted(() => ({ auth:null, get:vi.fn(), post:vi.fn(), csrf:vi.fn(), push:vi.fn(), dialog:{current:null} }))
vi.mock('@/stores/core/auth.js', () => ({ useAuthStore: () => mocks.auth }))
vi.mock('@/services/core/api.js', () => ({ api:{get:mocks.get,post:mocks.post}, getCsrfCookie:mocks.csrf }))
vi.mock('@/utils/dialog.js', () => ({ dialogState:mocks.dialog }))
vi.mock('vue-router', () => ({ useRouter:() => ({push:mocks.push}) }))
let wrapper
const winter = {kind:'winter',id:'winter-2026-v1',starts_at:'2026-01-01T00:00:00Z',ends_at:'2027-01-08T00:00:00+03:00',first_prize_rubles:1000}
async function setup() { wrapper = mount(LaunchAnnouncementsDialog, {attachTo:document.body,global:{stubs:{teleport:true,RouterLink:RouterLinkStub}}}); await flushPromises() }
beforeEach(() => {
  mocks.auth = reactive({initialized:true,user:{id:1}}); mocks.dialog.current = null
  for (const name of ['get','post','csrf','push']) mocks[name].mockReset()
  mocks.get.mockResolvedValue({announcement:{kind:'feed',id:'feed-launch-2026-v1'}})
  mocks.post.mockResolvedValue({acknowledged:true}); mocks.push.mockResolvedValue(undefined)
  HTMLDialogElement.prototype.showModal = function () { this.setAttribute('open','') }
  HTMLDialogElement.prototype.close = function () { this.removeAttribute('open') }
})
afterEach(() => {wrapper?.unmount();document.body.innerHTML='';vi.restoreAllMocks()})
describe('authorized announcement queue', () => {
  it('does not request or show anything for a guest', async () => {
    mocks.auth.user=null;await setup()
    expect(mocks.get).not.toHaveBeenCalled();expect(wrapper.find('dialog').attributes('open')).toBeUndefined()
  })
  it('shows feed with only a navigation button and prevents Escape dismissal', async () => {
    await setup();expect(wrapper.find('dialog').attributes()).toHaveProperty('open')
    expect(wrapper.text()).toContain('Встречайте, лента!')
    expect(wrapper.findAll('button')).toHaveLength(1)
    const event=new Event('cancel',{cancelable:true});wrapper.find('dialog').element.dispatchEvent(event)
    expect(event.defaultPrevented).toBe(true);expect(wrapper.find('dialog').attributes()).toHaveProperty('open')
    expect(mocks.post).not.toHaveBeenCalled()
    await wrapper.find('button').trigger('click');await flushPromises()
    expect(mocks.push).toHaveBeenCalledWith('/feed')
    expect(mocks.post).toHaveBeenCalledWith('/launch-announcements/acknowledge',{kind:'feed'})
    expect(wrapper.find('dialog').attributes('open')).toBeUndefined()
    expect(wrapper.text()).not.toContain('Встречайте, лента!')
  })
  it('reload repeats the feed until server acknowledgement', async () => {
    await setup();wrapper.unmount();await setup()
    expect(wrapper.find('dialog').attributes()).toHaveProperty('open')
    expect(mocks.post).not.toHaveBeenCalled()
  })
  it('keeps the announcement open on failure without acknowledging implicitly', async () => {
    mocks.post.mockRejectedValueOnce({message:'Нет связи'});await setup()
    await wrapper.find('button').trigger('click');await flushPromises()
    expect(wrapper.find('dialog').attributes()).toHaveProperty('open');expect(wrapper.find('[role="alert"]').text()).toBe('Нет связи')
  })
  it('shows winter only when chosen by the server, with close and event navigation', async () => {
    mocks.get.mockResolvedValue({announcement:winter});await setup()
    expect(wrapper.text()).toContain('Встречайте новогоднее восхождение!')
    expect(wrapper.text()).not.toContain('Встречайте, лента!')
    await wrapper.find('footer .winter-launch__play').trigger('click');await flushPromises()
    expect(mocks.push).toHaveBeenCalledWith('/winter');expect(mocks.post).toHaveBeenCalledWith('/launch-announcements/acknowledge',{kind:'winter'})
  })
  it('waits for other dialogs and closes on logout', async () => {
    const blocker=document.createElement('dialog');blocker.setAttribute('open','');document.body.append(blocker)
    await setup();expect(wrapper.find('dialog').attributes('open')).toBeUndefined()
    blocker.remove();await flushPromises();expect(wrapper.find('dialog').attributes()).toHaveProperty('open')
    mocks.auth.user=null;await flushPromises();expect(wrapper.find('dialog').attributes('open')).toBeUndefined()
  })
  it('does not immediately show winter after entering the feed', async () => {
    await setup();mocks.get.mockResolvedValue({announcement:null})
    await wrapper.find('button').trigger('click');await flushPromises()
    window.dispatchEvent(new Event('focus'));await flushPromises()
    expect(wrapper.find('dialog').attributes('open')).toBeUndefined()
  })
})
