import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import TierTestForm from '@/components/tiers/TierTestForm.vue'

const mocks = vi.hoisted(() => ({ create: vi.fn(), slots: vi.fn(), book: vi.fn(), me: vi.fn() }))
vi.mock('@/services/tiers/tierTests.js', () => ({ tierTestsApi: { create: mocks.create } }))
vi.mock('@/services/testers/cabinet.js', () => ({ testerCabinetApi: { openSlots: mocks.slots, book: mocks.book } }))
vi.mock('@/stores/core/auth.js', () => ({ useAuthStore: () => ({ fetchMe: mocks.me }) }))
let wrapper
const setup = (props = {}) => mount(TierTestForm, { props: { modelValue: true, ...props }, global: { stubs: { teleport: true, TierTestServerPicker: { props: ['modelValue'], template: `<button data-test="pick-server" @click="$emit('update:modelValue', ['ApexPvP'])">Сервер</button>` }, BridgeTechniqueForm: { props: ['modelValue'], emits: ['created', 'update:modelValue'], template: `<div v-if="modelValue" data-test="bridge-form"><button @click="$emit('created')">Отправить бридж</button><button @click="$emit('update:modelValue', false)">Закрыть бридж</button></div>` } } } })
beforeEach(() => { mocks.create.mockReset().mockResolvedValue({ tier_test: { id: 33 } }); mocks.slots.mockReset().mockResolvedValue({ testers: [] }); mocks.book.mockReset().mockResolvedValue({}); mocks.me.mockReset() })
afterEach(() => wrapper?.unmount())
describe('bridge in standard tier-test registration', () => {
  it('offers bridge, explains both rankings and opens the video form without a PvP request', async () => {
    wrapper = setup(); await flushPromises()
    expect(wrapper.find('option[value="bridge"]').text()).toBe('Бридж')
    await wrapper.find('select').setValue('bridge')
    expect(wrapper.text()).toContain('средняя оценка всех подтверждённых видов')
    expect(wrapper.text()).toContain('Для бридж-топа')
    expect(wrapper.find('.field--servers').exists()).toBe(false)
    const next = wrapper.find('.btn-submit')
    expect(next.attributes('disabled')).toBeUndefined()
    await next.trigger('click'); await flushPromises()
    expect(wrapper.find('[data-test="bridge-form"]').exists()).toBe(true)
    expect(wrapper.find('.modal-bg').exists()).toBe(false)
    expect(mocks.create).not.toHaveBeenCalled()
    await wrapper.find('[data-test="bridge-form"] button').trigger('click')
    expect(wrapper.emitted('bridge-created')).toHaveLength(1)
    expect(wrapper.emitted('created')).toBeUndefined()
    expect(mocks.me).toHaveBeenCalled()
    await wrapper.findAll('[data-test="bridge-form"] button')[1].trigger('click')
    expect(wrapper.emitted('update:modelValue')).toEqual([[false]])
  })
  it('keeps normal BedWars registration and loads slots when mounted already open', async () => {
    wrapper = setup({ initialMode: 'bedwars' }); await flushPromises()
    expect(mocks.slots).toHaveBeenCalled()
    expect(wrapper.find('select').element.value).toBe('bedwars')
    await wrapper.find('[data-test="pick-server"]').trigger('click')
    await wrapper.find('input[type="text"]').setValue('@player')
    await wrapper.findAll('input[type="text"]')[1].setValue('вечером')
    await wrapper.find('.btn-submit').trigger('click'); await flushPromises()
    expect(mocks.create).toHaveBeenCalledWith(expect.objectContaining({ mode: 'bedwars', servers: ['ApexPvP'] }))
    expect(wrapper.emitted('created')).toEqual([[{ id: 33 }]])
  })
  it('fills preferred time from the chosen slot and books its exact ID', async () => {
    mocks.slots.mockResolvedValue({ testers: [{ tester: { id: 8, username: 'Tester' }, slots: [
      { id: 71, starts_at: '2026-12-10T12:00:00Z', ends_at: '2026-12-10T16:00:00Z' },
    ] }] })
    wrapper = setup(); await flushPromises()
    await wrapper.find('[data-test="pick-server"]').trigger('click')
    await wrapper.find('input[type="text"]').setValue('@player')
    await wrapper.find('.tester-time__slot').trigger('click')
    expect(wrapper.findAll('input[type="text"]')[1].element.value).toBe('10.12 15:00–19:00')
    expect(wrapper.find('.btn-submit').attributes('disabled')).toBeUndefined()
    await wrapper.find('.btn-submit').trigger('click'); await flushPromises()
    expect(mocks.book).toHaveBeenCalledWith(33, 71)
    expect(mocks.create).toHaveBeenCalledWith(expect.objectContaining({ preferred_time: '10.12 15:00–19:00' }))
  })

})
