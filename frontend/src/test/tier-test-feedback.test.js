import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { reactive } from 'vue'
import TierTestFeedbackDialog from '@/components/tiers/TierTestFeedbackDialog.vue'

const mocks = vi.hoisted(() => ({ auth: null, pending: vi.fn(), feedback: vi.fn(), dismiss: vi.fn(), list: vi.fn(), current: { current: null } }))
vi.mock('@/stores/core/auth.js', () => ({ useAuthStore: () => mocks.auth }))
vi.mock('@/services/tiers/tierTests.js', () => ({ tierTestsApi: { pendingFeedback: mocks.pending, feedback: mocks.feedback, dismissFeedback: mocks.dismiss, list: mocks.list } }))
vi.mock('@/utils/dialog.js', () => ({ dialogState: mocks.current }))
const example = { id: 21, mode: 'pvp', result_tier: 'B', tester: { username: 'Tester' } }
let wrapper
async function setup() {
  wrapper = mount(TierTestFeedbackDialog, { attachTo: document.body, global: { stubs: { teleport: true, TierTestForm: { props: ['modelValue', 'initialMode'], template: '<div v-if="modelValue" data-test="tier-form">{{ initialMode }}</div>' }, BridgeTechniqueForm: { props: ['modelValue'], template: '<div v-if="modelValue" data-test="bridge-form">Бридж</div>' } } } })
  await flushPromises()
}
beforeEach(() => {
  vi.useFakeTimers()
  mocks.auth = reactive({ initialized: true, user: { id: 7 }, fetchMe: vi.fn() })
  mocks.pending.mockReset().mockResolvedValue({ tier_test: example })
  mocks.feedback.mockReset().mockResolvedValue({})
  mocks.dismiss.mockReset().mockResolvedValue({})
  mocks.list.mockReset().mockResolvedValue({ my_tests: [] })
  mocks.current.current = null
  if (!HTMLDialogElement.prototype.showModal) HTMLDialogElement.prototype.showModal = function () {}
  if (!HTMLDialogElement.prototype.close) HTMLDialogElement.prototype.close = function () {}
  vi.spyOn(HTMLDialogElement.prototype, 'showModal').mockImplementation(function () { this.setAttribute('open', '') })
  vi.spyOn(HTMLDialogElement.prototype, 'close').mockImplementation(function () { this.removeAttribute('open') })
})
afterEach(() => { wrapper?.unmount(); document.body.innerHTML = ''; vi.restoreAllMocks(); vi.useRealTimers() })
describe('tier test feedback dialog', () => {
  it('shows the test and tester, with no preselected rating or acknowledgement on display', async () => {
    await setup()
    expect(wrapper.find('dialog').attributes()).toHaveProperty('open')
    expect(wrapper.text()).toContain('Tester')
    expect(wrapper.findAll('input:checked')).toHaveLength(0)
    expect(mocks.dismiss).not.toHaveBeenCalled()
    expect(wrapper.find('button[type="submit"]').attributes('disabled')).toBeDefined()
  })
  it('saves stars and optional comment, then keeps next-test actions visible', async () => {
    await setup()
    await wrapper.findAll('input[type="radio"]')[3].setValue()
    await wrapper.find('textarea').setValue('Спасибо за объяснения')
    await wrapper.find('form').trigger('submit'); await flushPromises()
    expect(mocks.feedback).toHaveBeenCalledWith(21, { rating: 4, comment: 'Спасибо за объяснения' })
    expect(wrapper.text()).toContain('Отзыв отправлен')
    expect(wrapper.text()).toContain('Сдать бридж')
    expect(wrapper.find('dialog').attributes()).toHaveProperty('open')
  })
  it('retains the draft on a submission error and allows retry', async () => {
    mocks.feedback.mockRejectedValueOnce({ message: 'Нет связи' })
    await setup(); await wrapper.findAll('input[type="radio"]')[4].setValue(); await wrapper.find('textarea').setValue('Мой отзыв')
    await wrapper.find('form').trigger('submit'); await flushPromises()
    expect(wrapper.find('[role="alert"]').text()).toBe('Нет связи')
    expect(wrapper.find('textarea').element.value).toBe('Мой отзыв')
    await wrapper.find('form').trigger('submit'); await flushPromises()
    expect(wrapper.text()).toContain('Отзыв отправлен')
  })
  it('cannot skip or cancel with Escape before sending a rating', async () => {
    await setup()
    expect(wrapper.find('footer button').exists()).toBe(false)
    expect(wrapper.text()).not.toContain('Пропустить')
    await wrapper.find('dialog').trigger('cancel'); await flushPromises()
    expect(mocks.dismiss).not.toHaveBeenCalled()
    expect(wrapper.find('dialog').attributes()).toHaveProperty('open')
    await wrapper.findAll('input[type="radio"]')[0].setValue()
    await wrapper.find('form').trigger('submit'); await flushPromises()
    await wrapper.find('footer button').trigger('click'); await flushPromises()
    expect(mocks.dismiss).toHaveBeenCalledWith(21)
    expect(wrapper.find('dialog').attributes('open')).toBeUndefined()
  })
  it('saves a selected rating before opening BedWars registration', async () => {
    await setup(); await wrapper.findAll('input[type="radio"]')[2].setValue()
    await wrapper.find('.test-feedback__actions button').trigger('click'); await flushPromises()
    expect(mocks.feedback).toHaveBeenCalledWith(21, { rating: 3, comment: null })
    expect(wrapper.find('[data-test="tier-form"]').text()).toBe('bedwars')
    expect(wrapper.find('dialog').attributes('open')).toBeUndefined()
  })
  it('requires a rating before opening bridge, then saves it before the transition', async () => {
    await setup()
    const bridge = wrapper.findAll('.test-feedback__actions button')[1]
    expect(bridge.attributes('disabled')).toBeDefined()
    await bridge.trigger('click'); await flushPromises()
    expect(mocks.dismiss).not.toHaveBeenCalled()
    expect(wrapper.find('[data-test="bridge-form"]').exists()).toBe(false)
    await wrapper.findAll('input[type="radio"]')[4].setValue()
    const readyBridge = wrapper.findAll('.test-feedback__actions button')[1]
    expect(readyBridge.attributes('disabled')).toBeUndefined()
    await readyBridge.trigger('click'); await flushPromises()
    expect(mocks.feedback).toHaveBeenCalledWith(21, { rating: 5, comment: null })
    expect(mocks.dismiss).toHaveBeenCalledWith(21)
    expect(wrapper.find('[data-test="bridge-form"]').exists()).toBe(true)
  })
  it('suggests PvP after BedWars and explains ranking instead of repeating BedWars', async () => {
    mocks.pending.mockResolvedValue({ tier_test: { ...example, mode: 'bedwars' } })
    await setup()
    expect(wrapper.text()).toContain('тир-тест по PvP или сдать бридж')
    expect(wrapper.find('.test-feedback__actions button').text()).toBe('Тир-тест по PvP')
    await wrapper.findAll('input[type="radio"]')[4].setValue()
    await wrapper.find('form').trigger('submit'); await flushPromises()
    expect(wrapper.text()).toContain('средняя оценка всех подтверждённых видов')
    expect(wrapper.text()).toContain('Для бридж-топа')
  })
  it('waits for another modal to close', async () => {
    const blocker = document.createElement('dialog'); blocker.setAttribute('open', ''); document.body.append(blocker)
    await setup(); expect(wrapper.find('dialog').attributes('open')).toBeUndefined()
    blocker.remove(); await flushPromises()
    expect(wrapper.find('dialog').attributes()).toHaveProperty('open')
  })
  it('polls for completion and never shows another account’s delayed response', async () => {
    mocks.pending.mockResolvedValueOnce({ tier_test: null })
    await setup(); expect(wrapper.find('dialog').attributes('open')).toBeUndefined()
    await vi.advanceTimersByTimeAsync(15000); await flushPromises()
    expect(wrapper.find('dialog').attributes()).toHaveProperty('open')
    mocks.auth.user = null; await flushPromises()
    expect(wrapper.find('dialog').attributes('open')).toBeUndefined()
    let resolve
    mocks.pending.mockImplementationOnce(() => new Promise(r => { resolve = r }))
    mocks.auth.user = { id: 8 }; await flushPromises()
    mocks.auth.user = null; await flushPromises()
    resolve({ tier_test: example }); await flushPromises()
    expect(wrapper.text()).not.toContain('Tester')
  })
})
