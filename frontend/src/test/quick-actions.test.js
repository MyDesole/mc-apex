import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { mount, flushPromises, RouterLinkStub } from '@vue/test-utils'
import { reactive } from 'vue'
import QuickActionsWidget from '@/components/core/QuickActionsWidget.vue'
import { openQuickActionsSettings, quickActionsSettingsOpen, preferencesKey, defaultPreferences, readQuickActionsPreferences } from '@/composables/core/useQuickActionsPreferences.js'
import { defaultPosition, locate, readPosition, snap, POSITION_KEY } from '@/composables/core/quickActionsPosition.js'

const mocks = vi.hoisted(() => ({ auth: null, chat: vi.fn(), list: vi.fn(), info: vi.fn(), get: vi.fn() }))
vi.mock('@/stores/core/auth.js', () => ({ useAuthStore: () => mocks.auth }))
vi.mock('@/services/tiers/tierChat.js', () => ({ tierChatApi: { active: mocks.chat } }))
vi.mock('@/services/tiers/tierTests.js', () => ({ tierTestsApi: { list: mocks.list } }))
vi.mock('@/services/site/site.js', () => ({ siteApi: { info: mocks.info } }))
vi.mock('@/services/core/api.js', () => ({ api: { get: mocks.get } }))
let wrapper
const initialWidth = window.innerWidth
const setup = () => mount(QuickActionsWidget, { attachTo: document.body, global: { stubs: { teleport: true, RouterLink: RouterLinkStub, AppIcon: true, TierTestChat: { props: ['testId'], template: '<div data-test="thread">{{ testId }}</div>' }, TierTestForm: { props: ['modelValue', 'activeTest'], template: '<div v-if="modelValue" data-test="registration">{{ activeTest?.id }}</div>' } } } })
beforeEach(() => {
  vi.useFakeTimers(); localStorage.clear(); quickActionsSettingsOpen.value = false
  HTMLDialogElement.prototype.showModal = function () { this.open = true }
  HTMLDialogElement.prototype.close = function () { this.open = false; this.dispatchEvent(new Event('close')) }
  mocks.auth = reactive({ user: { id: 8 }, fetchMe: vi.fn() })
  mocks.chat.mockReset().mockResolvedValue({ chats: [{ role: 'player', tier_test_id: 42, status: 'in_progress', unread: 2, other: { username: 'Tester' } }] })
  mocks.info.mockReset().mockResolvedValue({ quick_actions_event: { title: 'Гора', path: '/winter', description: 'Подарки' } })
  mocks.get.mockReset().mockResolvedValue({ quick_actions_event: { title: 'Турнир', path: '/tournaments' } })
  mocks.list.mockReset().mockResolvedValue({ my_tests: [] })
})
afterEach(() => { Object.defineProperty(window, 'innerWidth', { configurable: true, value: initialWidth }); wrapper?.unmount(); document.body.innerHTML = ''; vi.useRealTimers() })
describe('widget position', () => {
  it('handles invalid storage and clamps stored offsets', () => {
    expect(readPosition('broken')).toEqual(defaultPosition())
    expect(readPosition('{"edge":"right","offset":9}').offset).toBe(1)
    expect(readPosition('{"edge":"middle","offset":0}')).toEqual(defaultPosition())
  })
  it('snaps to all four edges and keeps the entire box in view after resizing', () => {
    const viewport = { width: 1000, height: 800 }, box = { width: 224, height: 300 }
    for (const [edge, point] of [['left', { x: 12, y: 220 }], ['right', { x: 764, y: 220 }], ['top', { x: 400, y: 12 }], ['bottom', { x: 400, y: 488 }]]) {
      const position = snap(point, viewport, box)
      expect(position.edge).toBe(edge)
      const result = locate(position, { width: 400, height: 600 }, box)
      expect(result.x).toBeGreaterThanOrEqual(12); expect(result.x + box.width).toBeLessThanOrEqual(388)
      expect(result.y).toBeGreaterThanOrEqual(12); expect(result.y + box.height).toBeLessThanOrEqual(588)
    }
  })
})
describe('quick actions', () => {
  it('starts collapsed on a narrow screen and honors an explicit saved choice', async () => {
    Object.defineProperty(window, 'innerWidth', { configurable: true, value: 390 })
    wrapper = setup(); await flushPromises()
    expect(wrapper.find('nav').exists()).toBe(false)
    wrapper.unmount()
    localStorage.setItem(POSITION_KEY, JSON.stringify({ edge: 'right', offset: 0.3, collapsed: false }))
    wrapper = setup(); await flushPromises()
    expect(wrapper.find('nav').exists()).toBe(true)
  })
  it('keeps tester chat inside widget with unread count and includes all destinations', async () => {
    wrapper = setup(); await flushPromises()
    const links = wrapper.findAllComponents(RouterLinkStub).map(link => link.props('to'))
    expect(links).toEqual(expect.arrayContaining(['/miner', '/messages', '/winter']))
    expect(wrapper.find('[data-test="thread"]').exists()).toBe(false)
    const button = wrapper.findAll('button').find(button => button.text().includes('Чат с тестером'))
    expect(button.text()).toContain('2')
    await button.trigger('click')
    expect(wrapper.find('[data-test="thread"]').text()).toBe('42')
    expect(wrapper.find('.tt-dock').exists()).toBe(false)
  })
  it('persists edge and collapsed state, and exposes keyboard positioning', async () => {
    wrapper = setup(); await flushPromises()
    await wrapper.find('.quick-actions__drag').trigger('keydown', { key: 'ArrowLeft' })
    expect(JSON.parse(localStorage.getItem(POSITION_KEY)).edge).toBe('left')
    await wrapper.find('.quick-actions__collapse').trigger('click')
    expect(JSON.parse(localStorage.getItem(POSITION_KEY)).collapsed).toBe(true)
    expect(wrapper.find('nav').exists()).toBe(false)
  })
  it('opens registration with active request and picks up admin event updates', async () => {
    mocks.list.mockResolvedValue({ my_tests: [{ id: 77, status: 'pending' }] })
    wrapper = setup(); await flushPromises()
    await wrapper.findAll('button').find(button => button.text().includes('Запись на тир-тест')).trigger('click'); await flushPromises()
    expect(wrapper.find('[data-test="registration"]').text()).toBe('77')
    window.dispatchEvent(new Event('apex:site-settings-updated')); await flushPromises()
    expect(wrapper.find('.quick-actions__event').text()).toContain('Турнир')
  })
  it('does not expose previous account chat after logout or a delayed response', async () => {
    let resolve
    mocks.chat.mockImplementationOnce(() => new Promise(r => { resolve = r }))
    wrapper = setup(); await flushPromises()
    mocks.auth.user = null; await flushPromises()
    resolve({ chats: [{ role: 'player', tier_test_id: 42, unread: 10 }] }); await flushPromises()
    expect(wrapper.find('aside').exists()).toBe(false)
    mocks.chat.mockResolvedValue({ chats: [] }); mocks.auth.user = { id: 9 }; await flushPromises()
    expect(wrapper.find('.quick-actions__badge').exists()).toBe(false)
  })
})

describe('personal quick actions', () => {
  it('handles malformed preferences while keeping intentional empty selection', () => {
    expect(readQuickActionsPreferences('broken')).toEqual(defaultPreferences())
    expect(readQuickActionsPreferences('{"buttons":["miner","unknown","miner"],"hidden":true}')).toEqual({ buttons: ['miner'], hidden: true })
    expect(readQuickActionsPreferences('{"buttons":[]}').buttons).toEqual([])
  })

  it('hides the widget, keeps it hidden after reload and restores it through profile settings', async () => {
    wrapper = setup(); await flushPromises()
    await wrapper.find('[aria-label="Скрыть быстрые действия"]').trigger('click')
    expect(wrapper.find('aside').exists()).toBe(false)
    expect(JSON.parse(localStorage.getItem(preferencesKey(8))).hidden).toBe(true)
    wrapper.unmount()
    wrapper = setup(); await flushPromises()
    expect(wrapper.find('aside').exists()).toBe(false)
    openQuickActionsSettings(); await flushPromises()
    expect(wrapper.find('dialog').element.open).toBe(true)
    await wrapper.find('.quick-actions-preferences__visibility input').setValue(true)
    expect(wrapper.find('aside').exists()).toBe(true)
    await wrapper.find('.quick-actions-preferences__done').trigger('click'); await flushPromises()
    expect(wrapper.find('dialog').element.open).toBe(false)
  })

  it('adds and removes chosen buttons and restores the default selection', async () => {
    wrapper = setup(); await flushPromises()
    await wrapper.find('[aria-label="Настроить быстрые действия"]').trigger('click'); await flushPromises()
    await wrapper.find('[data-action="miner"]').setValue(false)
    await wrapper.find('[data-action="feed"]').setValue(true)
    const links = () => wrapper.findAllComponents(RouterLinkStub).map(link => link.props('to'))
    expect(links()).not.toContain('/miner'); expect(links()).toContain('/feed')
    expect(JSON.parse(localStorage.getItem(preferencesKey(8))).buttons).toContain('feed')
    await wrapper.find('dialog footer button').trigger('click')
    expect(links()).toContain('/miner'); expect(links()).not.toContain('/feed')
  })

  it('keeps preferences separate when switching accounts', async () => {
    localStorage.setItem(preferencesKey(8), JSON.stringify({ hidden: true, buttons: ['feed'] }))
    wrapper = setup(); await flushPromises()
    expect(wrapper.find('aside').exists()).toBe(false)
    mocks.auth.user = { id: 9 }; await flushPromises()
    expect(wrapper.find('aside').exists()).toBe(true)
    expect(wrapper.findAllComponents(RouterLinkStub).map(link => link.props('to'))).toContain('/miner')
    mocks.auth.user = { id: 8 }; await flushPromises()
    expect(wrapper.find('aside').exists()).toBe(false)
  })

  it('closes a removed tester chat and stops its polling while the widget is hidden', async () => {
    wrapper = setup(); await flushPromises()
    await wrapper.findAll('button').find(button => button.text().includes('Чат с тестером')).trigger('click')
    expect(wrapper.find('[data-test="thread"]').exists()).toBe(true)
    openQuickActionsSettings(); await flushPromises()
    await wrapper.find('[data-action="tester-chat"]').setValue(false)
    expect(wrapper.find('[data-test="thread"]').exists()).toBe(false)
    const calls = mocks.chat.mock.calls.length
    await wrapper.find('.quick-actions-preferences__visibility input').setValue(false)
    await vi.advanceTimersByTimeAsync(30000)
    expect(mocks.chat.mock.calls).toHaveLength(calls)
  })
})
