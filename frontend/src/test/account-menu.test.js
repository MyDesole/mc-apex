import { afterEach, describe, expect, it, vi } from 'vitest'
import { shallowMount, flushPromises } from '@vue/test-utils'
import { nextTick } from 'vue'
import { createPinia } from 'pinia'
import { createRouter, createMemoryHistory } from 'vue-router'
import AppLayout from '@/layouts/AppLayout.vue'
import { useAuthStore } from '@/stores/core/auth.js'

vi.mock('@/echo.js', async () => ({ echoGeneration: (await import('vue')).ref(0), onEchoReset: () => () => {} }))
vi.mock('@/composables/chat/presence.js', () => ({ startSitePresence: vi.fn(), stopSitePresence: vi.fn() }))
let wrapper
afterEach(() => { wrapper?.unmount(); document.body.innerHTML = ''; vi.restoreAllMocks() })

async function render() {
  const pinia = createPinia()
  const auth = useAuthStore(pinia)
  auth.user = { id: 1, username: 'Player', role: 'user', apex_coins: 20000 }
  auth.initialized = true
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/:pathMatch(.*)*', component: { template: '<div />' } }] })
  await router.push('/')
  wrapper = shallowMount(AppLayout, { attachTo: document.body, global: { plugins: [pinia, router], stubs: { teleport: false, RouterLink: false } } })
  vi.spyOn(wrapper.get('.user-menu').element, 'getBoundingClientRect').mockReturnValue({ top: 12, bottom: 56, left: 340, right: 384, width: 44, height: 44 })
  await flushPromises()
  return wrapper
}

describe('Account menu touch interaction', () => {
  it('opens from the avatar, renders outside the blurred header and toggles closed', async () => {
    const w = await render()
    await w.get('.user-avatar').trigger('click')
    const menu = document.querySelector('#site-user-menu')
    expect(menu).not.toBeNull()
    expect(menu.closest('.site-header')).toBeNull()
    expect(document.body.contains(menu)).toBe(true)
    expect(menu.style.position).toBe('fixed')
    expect(menu.style.top).toBe('66px')
    expect(w.get('.user-button').attributes('aria-expanded')).toBe('true')
    await w.get('.user-button').trigger('click')
    expect(document.querySelector('#site-user-menu')).toBeNull()
  })
  it('keeps taps inside the teleported panel and closes on an outside pointerdown', async () => {
    const w = await render()
    await w.get('.user-button').trigger('click')
    document.querySelector('#site-user-menu').dispatchEvent(new Event('pointerdown', { bubbles: true }))
    await nextTick()
    expect(document.querySelector('#site-user-menu')).not.toBeNull()
    document.body.dispatchEvent(new Event('pointerdown', { bubbles: true }))
    await nextTick()
    expect(document.querySelector('#site-user-menu')).toBeNull()
  })
  it('closes the mobile navigation when the account menu opens and vice versa', async () => {
    const w = await render()
    await w.get('.burger').trigger('click')
    expect(w.find('#site-mobile-menu').exists()).toBe(true)
    await w.get('.user-button').trigger('click')
    expect(w.find('#site-mobile-menu').exists()).toBe(false)
    expect(document.querySelector('#site-user-menu')).not.toBeNull()
    await w.get('.burger').trigger('click')
    expect(document.querySelector('#site-user-menu')).toBeNull()
    expect(w.find('#site-mobile-menu').exists()).toBe(true)
  })
  it('fits a narrow screen and closes with Escape', async () => {
    vi.spyOn(window, 'innerWidth', 'get').mockReturnValue(320)
    const w = await render()
    await w.get('.user-button').trigger('click')
    const menu = document.querySelector('#site-user-menu')
    expect(menu.style.width).toBe('300px')
    expect(menu.style.left).toBe('10px')
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    await nextTick()
    expect(document.querySelector('#site-user-menu')).toBeNull()
    expect(document.activeElement).toBe(w.get('.user-button').element)
  })
})
