import { describe, it, expect, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import { useAuthStore } from '../stores/core/auth.js'
import WorldAccessView from '../views/pets/WorldAccessView.vue'

vi.mock('../views/pets/ClassicWorldView.vue', () => ({
  __esModule: true,
  default: { template: '<div data-test="classic-world">Классика</div>' },
}))

vi.mock('../views/pets/WorldView.vue', () => ({
  __esModule: true,
  default: { template: '<div data-test="world-game">Игра</div>' },
}))

function mountWorld(role, id) {
  const pinia = createPinia()
  setActivePinia(pinia)
  const auth = useAuthStore()
  auth.user = { id, role }
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/', name: 'world', component: WorldAccessView }, { path: '/login', name: 'login', component: {} }],
  })
  const wrapper = mount(WorldAccessView, { global: { plugins: [pinia, router], stubs: { RouterLink: true } } })
  return { wrapper, auth }
}

describe('World access', () => {
  for (const role of ['user', 'tester', 'admin']) {
    it('opens the saved edition for ' + role + ' and prompts for login on logout', async () => {
      localStorage.setItem('apex.world.edition:12', 'beta')
      const { wrapper, auth } = mountWorld(role, 12)
      await flushPromises()
      expect(wrapper.find('[data-test=world-game]').exists()).toBe(true)
      auth.user = null
      await flushPromises()
      expect(wrapper.find('[data-test=world-game]').exists()).toBe(false)
      expect(wrapper.get('router-link-stub').attributes('to')).toBeDefined()
      wrapper.unmount()
    })
  }

  it('lets a new player select the classic world and keeps the choice on return', async () => {
    localStorage.removeItem('apex.world.edition:13')
    const { wrapper } = mountWorld('user', 13)
    expect(wrapper.find('[data-test=world-game]').exists()).toBe(false)
    expect(wrapper.text()).toContain('Бета')
    await wrapper.findAll('.edition-option')[0].trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-test=classic-world]').exists()).toBe(true)
    expect(localStorage.getItem('apex.world.edition:13')).toBe('classic')
    wrapper.unmount()

    const returned = mountWorld('user', 13).wrapper
    await flushPromises()
    expect(returned.find('[data-test=classic-world]').exists()).toBe(true)
    returned.unmount()
  })
})
